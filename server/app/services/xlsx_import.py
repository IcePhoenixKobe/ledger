from __future__ import annotations

import io
import math
import re
from collections import Counter
from collections.abc import Callable
from datetime import date, datetime
from pathlib import Path
from typing import Any

from openpyxl import load_workbook

from app.db.database import Database
from app.domain.time_utils import new_uuid, now_utc_iso
from app.errors import ApiError
from app.services.ledger_service import create_or_get_month_in_tx

EXPENSE_SHEET = "支出項目"
INCOME_SHEET = "收入項目"
EXPENSE_HEADERS = ["日期", "類別", "項目", "費用"]
INCOME_HEADERS = ["日期", "項目", "費用"]
SUBTOTAL_KEYWORDS = {"合計", "總計", "小計"}
FILENAME_MONTH_RE = re.compile(r"^(\d{4})(0[1-9]|1[0-2])\.xlsx$", re.IGNORECASE)


def _cell_str(val: Any) -> str:
    if val is None:
        return ""
    return str(val).strip()


def _is_blank(val: Any) -> bool:
    if val is None:
        return True
    if isinstance(val, str) and not val.strip():
        return True
    return False


def _parse_date_cell(val: Any, sheet_name: str, row_idx: int) -> date:
    if isinstance(val, datetime):
        return val.date()
    if isinstance(val, date):
        return val
    if isinstance(val, (bool, int, float)):
        raise ApiError(
            422, f"工作表「{sheet_name}」第 {row_idx} 列日期格式無效：{val}"
        )
    text = str(val).strip()
    for fmt in ("%Y-%m-%d", "%Y/%m/%d"):
        try:
            return datetime.strptime(text, fmt).date()
        except ValueError:
            continue
    # Handle single-digit month/day like 2026/4/1 or 2026-4-1
    m = re.match(r"^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$", text)
    if m:
        try:
            return date(int(m.group(1)), int(m.group(2)), int(m.group(3)))
        except ValueError:
            pass
    raise ApiError(422, f"工作表「{sheet_name}」第 {row_idx} 列日期格式無效：{text}")


def _parse_amount_cell(val: Any, sheet_name: str, row_idx: int) -> int:
    if _is_blank(val) or isinstance(val, bool):
        raise ApiError(
            422, f"工作表「{sheet_name}」第 {row_idx} 列費用不可為空白且必須為正整數"
        )
    if isinstance(val, int):
        amount = val
    elif isinstance(val, float):
        if math.isnan(val) or math.isinf(val) or not val.is_integer():
            raise ApiError(
                422,
                f"工作表「{sheet_name}」第 {row_idx} 列費用不可為小數（{val}）",
            )
        amount = int(val)
    elif isinstance(val, str):
        cleaned = val.strip().replace(",", "")
        if not re.match(r"^\d+$", cleaned):
            raise ApiError(
                422,
                f"工作表「{sheet_name}」第 {row_idx} 列費用必須為正整數：{val}",
            )
        amount = int(cleaned)
    else:
        raise ApiError(
            422, f"工作表「{sheet_name}」第 {row_idx} 列費用格式無效：{val}"
        )

    if amount <= 0:
        raise ApiError(
            422, f"工作表「{sheet_name}」第 {row_idx} 列費用必須大於 0（目前為 {amount}）"
        )
    return amount


def _is_numeric_like(val: Any) -> bool:
    if isinstance(val, bool) or _is_blank(val):
        return False
    if isinstance(val, (int, float)):
        return True
    if isinstance(val, str):
        cleaned = val.strip().replace(",", "")
        return bool(re.match(r"^-?\d+(\.\d+)?$", cleaned))
    return False


def _validate_headers(ws: Any, expected: list[str], sheet_name: str) -> None:
    first_row = list(ws.iter_rows(min_row=1, max_row=1, values_only=True))
    if not first_row:
        raise ApiError(422, f"工作表「{sheet_name}」缺少標題列")
    raw_cells = [_cell_str(c) for c in first_row[0]]
    # Trim trailing empty cells
    while raw_cells and raw_cells[-1] == "":
        raw_cells.pop()
    if raw_cells != expected:
        raise ApiError(
            422,
            f"工作表「{sheet_name}」標題列必須為「{'、'.join(expected)}」，實際為「{'、'.join(raw_cells)}」",
        )


def _find_last_non_blank_row(rows: list[tuple[Any, ...]], width: int) -> int:
    last_idx = -1
    for idx, row in enumerate(rows):
        sliced = row[:width]
        if any(not _is_blank(c) for c in sliced):
            last_idx = idx
    return last_idx


def _dedupe_against_existing(
    parsed_items: list[dict],
    existing_counts: Counter[tuple],
    key_fn: Callable[[dict], tuple],
    sheet_name: str,
    skipped_rows: list[dict],
) -> tuple[list[dict], int]:
    """Filter out rows already present in active DB records (multiset match)."""
    to_insert: list[dict] = []
    skipped_count = 0
    for item in parsed_items:
        k = key_fn(item)
        if existing_counts[k] > 0:
            existing_counts[k] -= 1
            skipped_count += 1
            skipped_rows.append(
                {"sheet": sheet_name, "row": item["row"], "reason": "duplicate"}
            )
        else:
            to_insert.append(item)
    return to_insert, skipped_count


def _load_existing_counters(
    conn: Any, month_id: str
) -> tuple[Counter[tuple], Counter[tuple]]:
    exp_rows = conn.execute(
        """
        SELECT spent_on, category_id, title, amount
        FROM expense_entries
        WHERE month_id = ? AND deleted_at IS NULL
        """,
        (month_id,),
    ).fetchall()
    inc_rows = conn.execute(
        """
        SELECT received_on, title, amount
        FROM income_entries
        WHERE month_id = ? AND deleted_at IS NULL
        """,
        (month_id,),
    ).fetchall()
    exp_counter = Counter(
        (r["spent_on"], r["category_id"], r["title"], r["amount"]) for r in exp_rows
    )
    inc_counter = Counter(
        (r["received_on"], r["title"], r["amount"]) for r in inc_rows
    )
    return exp_counter, inc_counter


def import_xlsx_bytes(
    db: Database,
    file_bytes: bytes,
    filename: str,
    dry_run: bool = False,
    replace: bool = False,
) -> dict:
    try:
        wb = load_workbook(filename=io.BytesIO(file_bytes), data_only=True)
    except Exception as exc:
        raise ApiError(422, f"無法解析 Excel 檔案：{exc}") from exc

    has_expense_sheet = EXPENSE_SHEET in wb.sheetnames
    has_income_sheet = INCOME_SHEET in wb.sheetnames
    if not has_expense_sheet and not has_income_sheet:
        raise ApiError(
            422, f"Excel 檔案必須包含「{EXPENSE_SHEET}」或「{INCOME_SHEET}」工作表"
        )

    with db.readonly() as conn:
        categories_rows = conn.execute(
            "SELECT id, name FROM categories"
        ).fetchall()
        category_by_name = {r["name"]: r["id"] for r in categories_rows}

    if has_expense_sheet:
        _validate_headers(wb[EXPENSE_SHEET], EXPENSE_HEADERS, EXPENSE_SHEET)
    if has_income_sheet:
        _validate_headers(wb[INCOME_SHEET], INCOME_HEADERS, INCOME_SHEET)

    skipped_rows: list[dict] = []
    parsed_expenses: list[dict] = []
    parsed_incomes: list[dict] = []

    if has_expense_sheet:
        ws = wb[EXPENSE_SHEET]
        all_rows = list(ws.iter_rows(min_row=2, values_only=True))
        last_non_blank = _find_last_non_blank_row(all_rows, 4)
        last_date: date | None = None

        for offset, row in enumerate(all_rows[: last_non_blank + 1]):
            row_idx = offset + 2
            padded = tuple(list(row) + [None] * max(0, 4 - len(row)))[:4]
            date_val, cat_val, title_val, amount_val = padded

            if all(_is_blank(c) for c in padded):
                skipped_rows.append(
                    {"sheet": EXPENSE_SHEET, "row": row_idx, "reason": "blank"}
                )
                continue

            title_str = _cell_str(title_val)
            if (
                _is_blank(date_val)
                and _is_blank(cat_val)
                and _is_blank(title_val)
                and _is_numeric_like(amount_val)
            ) or title_str in SUBTOTAL_KEYWORDS:
                skipped_rows.append(
                    {"sheet": EXPENSE_SHEET, "row": row_idx, "reason": "subtotal"}
                )
                continue

            if _is_blank(date_val):
                if last_date is None:
                    raise ApiError(
                        422,
                        f"工作表「{EXPENSE_SHEET}」第 {row_idx} 列為第一筆有效資料，日期不可為空白",
                    )
                spent_date = last_date
            else:
                spent_date = _parse_date_cell(date_val, EXPENSE_SHEET, row_idx)
                last_date = spent_date

            cat_name = _cell_str(cat_val)
            if cat_name not in category_by_name:
                raise ApiError(
                    422,
                    f"工作表「{EXPENSE_SHEET}」第 {row_idx} 列類別「{cat_name}」不在系統允許的九大類別內",
                )

            if not title_str:
                raise ApiError(
                    422,
                    f"工作表「{EXPENSE_SHEET}」第 {row_idx} 列項目不可為空白",
                )

            amount = _parse_amount_cell(amount_val, EXPENSE_SHEET, row_idx)
            parsed_expenses.append(
                {
                    "row": row_idx,
                    "spent_on": spent_date,
                    "category_id": category_by_name[cat_name],
                    "category_name": cat_name,
                    "title": title_str,
                    "amount": amount,
                }
            )

    if has_income_sheet:
        ws = wb[INCOME_SHEET]
        all_rows = list(ws.iter_rows(min_row=2, values_only=True))
        last_non_blank = _find_last_non_blank_row(all_rows, 3)
        last_date = None

        for offset, row in enumerate(all_rows[: last_non_blank + 1]):
            row_idx = offset + 2
            padded = tuple(list(row) + [None] * max(0, 3 - len(row)))[:3]
            date_val, title_val, amount_val = padded

            if all(_is_blank(c) for c in padded):
                skipped_rows.append(
                    {"sheet": INCOME_SHEET, "row": row_idx, "reason": "blank"}
                )
                continue

            title_str = _cell_str(title_val)
            if (
                _is_blank(date_val)
                and _is_blank(title_val)
                and _is_numeric_like(amount_val)
            ) or title_str in SUBTOTAL_KEYWORDS:
                skipped_rows.append(
                    {"sheet": INCOME_SHEET, "row": row_idx, "reason": "subtotal"}
                )
                continue

            if _is_blank(date_val):
                if last_date is None:
                    raise ApiError(
                        422,
                        f"工作表「{INCOME_SHEET}」第 {row_idx} 列為第一筆有效資料，日期不可為空白",
                    )
                received_date = last_date
            else:
                received_date = _parse_date_cell(date_val, INCOME_SHEET, row_idx)
                last_date = received_date

            if not title_str:
                raise ApiError(
                    422,
                    f"工作表「{INCOME_SHEET}」第 {row_idx} 列項目不可為空白",
                )

            amount = _parse_amount_cell(amount_val, INCOME_SHEET, row_idx)
            parsed_incomes.append(
                {
                    "row": row_idx,
                    "received_on": received_date,
                    "title": title_str,
                    "amount": amount,
                }
            )

    if not parsed_expenses and not parsed_incomes:
        raise ApiError(422, "工作表中沒有任何有效收支日期與明細可匯入")

    base_name = Path(filename or "").name
    fn_match = FILENAME_MONTH_RE.match(base_name)
    if fn_match:
        target_year = int(fn_match.group(1))
        target_month = int(fn_match.group(2))
        month_source = "filename"
    else:
        first_date = (
            parsed_expenses[0]["spent_on"]
            if parsed_expenses
            else parsed_incomes[0]["received_on"]
        )
        target_year = first_date.year
        target_month = first_date.month
        month_source = "first_valid_date"

    resolved_month = f"{target_year:04d}-{target_month:02d}"

    for item in parsed_expenses:
        d = item["spent_on"]
        if d.year != target_year or d.month != target_month:
            raise ApiError(
                422,
                f"工作表「{EXPENSE_SHEET}」第 {item['row']} 列日期 {d.isoformat()} 與目標月份 {resolved_month} 不一致",
            )

    for item in parsed_incomes:
        d = item["received_on"]
        if d.year != target_year or d.month != target_month:
            raise ApiError(
                422,
                f"工作表「{INCOME_SHEET}」第 {item['row']} 列日期 {d.isoformat()} 與目標月份 {resolved_month} 不一致",
            )

    expense_total = sum(item["amount"] for item in parsed_expenses)
    income_total = sum(item["amount"] for item in parsed_incomes)
    sample_expenses = [
        {
            "spent_on": item["spent_on"].isoformat(),
            "category_id": item["category_id"],
            "category_name": item["category_name"],
            "title": item["title"],
            "amount": item["amount"],
        }
        for item in parsed_expenses[:5]
    ]
    sample_incomes = [
        {
            "received_on": item["received_on"].isoformat(),
            "title": item["title"],
            "amount": item["amount"],
        }
        for item in parsed_incomes[:5]
    ]

    if dry_run:
        expenses_preview = parsed_expenses
        incomes_preview = parsed_incomes
        skipped_dup_exp = 0
        skipped_dup_inc = 0
        with db.readonly() as conn:
            existing_month = conn.execute(
                "SELECT id FROM months WHERE year = ? AND month = ? AND deleted_at IS NULL LIMIT 1",
                (target_year, target_month),
            ).fetchone()
            month_exists = existing_month is not None
            has_existing_entries = False
            if existing_month is not None:
                mid = existing_month["id"]
                exp_cnt = conn.execute(
                    "SELECT COUNT(*) FROM expense_entries WHERE month_id = ? AND deleted_at IS NULL",
                    (mid,),
                ).fetchone()[0]
                inc_cnt = conn.execute(
                    "SELECT COUNT(*) FROM income_entries WHERE month_id = ? AND deleted_at IS NULL",
                    (mid,),
                ).fetchone()[0]
                has_existing_entries = (exp_cnt + inc_cnt) > 0
                if not replace and has_existing_entries:
                    exp_counter, inc_counter = _load_existing_counters(conn, mid)
                    expenses_preview, skipped_dup_exp = _dedupe_against_existing(
                        parsed_expenses,
                        exp_counter,
                        lambda i: (
                            i["spent_on"].isoformat(),
                            i["category_id"],
                            i["title"],
                            i["amount"],
                        ),
                        EXPENSE_SHEET,
                        skipped_rows,
                    )
                    incomes_preview, skipped_dup_inc = _dedupe_against_existing(
                        parsed_incomes,
                        inc_counter,
                        lambda i: (
                            i["received_on"].isoformat(),
                            i["title"],
                            i["amount"],
                        ),
                        INCOME_SHEET,
                        skipped_rows,
                    )

        return {
            "dry_run": True,
            "replace": replace,
            "year": target_year,
            "month": target_month,
            "resolved_month": resolved_month,
            "month_source": month_source,
            "month_exists": month_exists,
            "has_existing_entries": has_existing_entries,
            "expense_count": len(expenses_preview),
            "expense_total": sum(item["amount"] for item in expenses_preview),
            "income_count": len(incomes_preview),
            "income_total": sum(item["amount"] for item in incomes_preview),
            "skipped_duplicate_count": skipped_dup_exp + skipped_dup_inc,
            "skipped_rows": skipped_rows,
            "sample_expenses": [
                {
                    "spent_on": item["spent_on"].isoformat(),
                    "category_id": item["category_id"],
                    "category_name": item["category_name"],
                    "title": item["title"],
                    "amount": item["amount"],
                }
                for item in expenses_preview[:5]
            ],
            "sample_incomes": [
                {
                    "received_on": item["received_on"].isoformat(),
                    "title": item["title"],
                    "amount": item["amount"],
                }
                for item in incomes_preview[:5]
            ],
        }

    with db.transaction() as conn:
        existing_before = conn.execute(
            "SELECT id FROM months WHERE year = ? AND month = ? AND deleted_at IS NULL LIMIT 1",
            (target_year, target_month),
        ).fetchone()
        month_existed = existing_before is not None

        month_row, _ = create_or_get_month_in_tx(conn, target_year, target_month)
        month_id = month_row["id"]
        now = now_utc_iso()

        skipped_dup_exp = 0
        skipped_dup_inc = 0
        if replace:
            conn.execute(
                """
                UPDATE expense_entries
                SET deleted_at = ?, updated_at = ?, revision = revision + 1
                WHERE month_id = ? AND deleted_at IS NULL
                """,
                (now, now, month_id),
            )
            conn.execute(
                """
                UPDATE income_entries
                SET deleted_at = ?, updated_at = ?, revision = revision + 1
                WHERE month_id = ? AND deleted_at IS NULL
                """,
                (now, now, month_id),
            )
            expenses_to_insert = parsed_expenses
            incomes_to_insert = parsed_incomes
        else:
            exp_counter, inc_counter = _load_existing_counters(conn, month_id)
            expenses_to_insert, skipped_dup_exp = _dedupe_against_existing(
                parsed_expenses,
                exp_counter,
                lambda i: (
                    i["spent_on"].isoformat(),
                    i["category_id"],
                    i["title"],
                    i["amount"],
                ),
                EXPENSE_SHEET,
                skipped_rows,
            )
            incomes_to_insert, skipped_dup_inc = _dedupe_against_existing(
                parsed_incomes,
                inc_counter,
                lambda i: (
                    i["received_on"].isoformat(),
                    i["title"],
                    i["amount"],
                ),
                INCOME_SHEET,
                skipped_rows,
            )

        sort_cache_exp: dict[str, int] = {}
        for item in expenses_to_insert:
            spent_str = item["spent_on"].isoformat()
            if spent_str not in sort_cache_exp:
                max_sort = conn.execute(
                    "SELECT COALESCE(MAX(sort_order), 0) FROM expense_entries WHERE month_id = ? AND spent_on = ?",
                    (month_id, spent_str),
                ).fetchone()[0]
                sort_cache_exp[spent_str] = max_sort
            sort_cache_exp[spent_str] += 1
            conn.execute(
                """
                INSERT INTO expense_entries (
                    id, month_id, spent_on, category_id, title, amount, sort_order, updated_at, deleted_at, revision
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, 1)
                """,
                (
                    new_uuid(),
                    month_id,
                    spent_str,
                    item["category_id"],
                    item["title"],
                    item["amount"],
                    sort_cache_exp[spent_str],
                    now,
                ),
            )

        sort_cache_inc: dict[str, int] = {}
        for item in incomes_to_insert:
            rec_str = item["received_on"].isoformat()
            if rec_str not in sort_cache_inc:
                max_sort = conn.execute(
                    "SELECT COALESCE(MAX(sort_order), 0) FROM income_entries WHERE month_id = ? AND received_on = ?",
                    (month_id, rec_str),
                ).fetchone()[0]
                sort_cache_inc[rec_str] = max_sort
            sort_cache_inc[rec_str] += 1
            conn.execute(
                """
                INSERT INTO income_entries (
                    id, month_id, received_on, title, amount, sort_order, updated_at, deleted_at, revision
                ) VALUES (?, ?, ?, ?, ?, ?, ?, NULL, 1)
                """,
                (
                    new_uuid(),
                    month_id,
                    rec_str,
                    item["title"],
                    item["amount"],
                    sort_cache_inc[rec_str],
                    now,
                ),
            )

    return {
        "dry_run": False,
        "replace": replace,
        "imported": True,
        "month_id": month_id,
        "year": target_year,
        "month": target_month,
        "resolved_month": resolved_month,
        "month_source": month_source,
        "month_exists": month_existed,
        "expense_count": len(expenses_to_insert),
        "expense_total": sum(item["amount"] for item in expenses_to_insert),
        "income_count": len(incomes_to_insert),
        "income_total": sum(item["amount"] for item in incomes_to_insert),
        "skipped_duplicate_count": skipped_dup_exp + skipped_dup_inc,
        "skipped_rows": skipped_rows,
        "sample_expenses": [
            {
                "spent_on": item["spent_on"].isoformat(),
                "category_id": item["category_id"],
                "category_name": item["category_name"],
                "title": item["title"],
                "amount": item["amount"],
            }
            for item in expenses_to_insert[:5]
        ],
        "sample_incomes": [
            {
                "received_on": item["received_on"].isoformat(),
                "title": item["title"],
                "amount": item["amount"],
            }
            for item in incomes_to_insert[:5]
        ],
    }
