from __future__ import annotations

import hashlib
import json
import sqlite3
from datetime import date, datetime, timedelta, timezone

from app.db.database import Database
from app.domain.dashboard import (
    build_daily_expenses_series,
    calculate_savings_rate,
    format_year_month,
    resolve_month_range,
    today_taipei,
)
from app.domain.summary import (
    CategoryMetaInput,
    ExpenseInput,
    FixedExpenseInput,
    IncomeInput,
    JarAllocationInput,
    JarMetaInput,
    MonthlySummaryInput,
    TOTAL_BASIS_POINTS,
    calculate_monthly_summary,
)
from app.domain.time_utils import (
    format_utc_iso,
    is_date_in_year_month,
    new_uuid,
    now_utc_iso,
    previous_year_month,
    today_local,
)
from app.errors import ApiError
from app.schemas import (
    CreateExpenseRequest,
    CreateFixedExpenseRequest,
    CreateIncomeRequest,
    CreateMonthRequest,
    CreateTemplateRequest,
    UpdateDefaultJarsRequest,
    UpdateExpenseRequest,
    UpdateFixedExpenseRequest,
    UpdateIncomeRequest,
    UpdateMonthRequest,
    UpdateTemplateRequest,
)


def _row_to_dict(row: sqlite3.Row) -> dict:
    return dict(row)


def _get_active_month_or_404(conn: sqlite3.Connection, month_id: str) -> dict:
    row = conn.execute(
        "SELECT * FROM months WHERE id = ? AND deleted_at IS NULL LIMIT 1",
        (month_id,),
    ).fetchone()
    if row is None:
        raise ApiError(404, "找不到指定月份")
    return dict(row)


def compute_summary_in_conn(conn: sqlite3.Connection, month_row: dict) -> dict:
    month_id = month_row["id"]
    jars = [
        JarMetaInput(
            id=r["id"],
            name=r["name"],
            actual_mode=r["actual_mode"],
            sort_order=r["sort_order"],
        )
        for r in conn.execute("SELECT * FROM jars ORDER BY sort_order ASC").fetchall()
    ]
    categories = [
        CategoryMetaInput(
            id=r["id"],
            name=r["name"],
            jar_id=r["jar_id"],
            sort_order=r["sort_order"],
        )
        for r in conn.execute(
            "SELECT * FROM categories ORDER BY sort_order ASC"
        ).fetchall()
    ]
    allocations = [
        JarAllocationInput(jar_id=r["jar_id"], ratio_bp=r["ratio_bp"])
        for r in conn.execute(
            "SELECT * FROM jar_allocations WHERE month_id = ? AND deleted_at IS NULL",
            (month_id,),
        ).fetchall()
    ]
    fixed_expenses = [
        FixedExpenseInput(
            id=r["id"],
            name=r["name"],
            budget_amount=r["budget_amount"],
            actual_amount=r["actual_amount"],
            sort_order=r["sort_order"],
            deleted=r["deleted_at"] is not None,
        )
        for r in conn.execute(
            "SELECT * FROM month_fixed_expenses WHERE month_id = ? AND deleted_at IS NULL ORDER BY sort_order ASC, name ASC",
            (month_id,),
        ).fetchall()
    ]
    incomes = [
        IncomeInput(amount=r["amount"], deleted=r["deleted_at"] is not None)
        for r in conn.execute(
            "SELECT amount, deleted_at FROM income_entries WHERE month_id = ? AND deleted_at IS NULL",
            (month_id,),
        ).fetchall()
    ]
    expenses = [
        ExpenseInput(
            category_id=r["category_id"],
            amount=r["amount"],
            deleted=r["deleted_at"] is not None,
        )
        for r in conn.execute(
            "SELECT category_id, amount, deleted_at FROM expense_entries WHERE month_id = ? AND deleted_at IS NULL",
            (month_id,),
        ).fetchall()
    ]

    return calculate_monthly_summary(
        MonthlySummaryInput(
            year=month_row["year"],
            month=month_row["month"],
            dream_actual=month_row["dream_actual"],
            jars=jars,
            categories=categories,
            jar_allocations=allocations,
            fixed_expenses=fixed_expenses,
            incomes=incomes,
            expenses=expenses,
        )
    )


def create_or_get_month_in_tx(
    conn: sqlite3.Connection, year: int, month: int
) -> tuple[dict, bool]:
    """Create or fetch an active month inside an active transaction. Returns (row_dict, created)."""
    if not (1900 <= year <= 2100):
        raise ApiError(422, "年份必須介於 1900 到 2100 之間")
    if not (1 <= month <= 12):
        raise ApiError(422, "月份必須介於 1 到 12 之間")

    existing = conn.execute(
        "SELECT * FROM months WHERE year = ? AND month = ? AND deleted_at IS NULL LIMIT 1",
        (year, month),
    ).fetchone()
    if existing is not None:
        return dict(existing), False

    now = now_utc_iso()
    month_id = new_uuid()
    conn.execute(
        """
        INSERT INTO months (id, year, month, dream_actual, created_at, updated_at, deleted_at, revision)
        VALUES (?, ?, ?, 0, ?, ?, NULL, 1)
        """,
        (month_id, year, month, now, now),
    )

    jars = conn.execute("SELECT * FROM jars ORDER BY sort_order ASC").fetchall()
    for jar in jars:
        conn.execute(
            """
            INSERT INTO jar_allocations (id, month_id, jar_id, ratio_bp, updated_at, deleted_at, revision)
            VALUES (?, ?, ?, ?, ?, NULL, 1)
            """,
            (new_uuid(), month_id, jar["id"], jar["default_ratio_bp"], now),
        )

    prev_year, prev_month = previous_year_month(year, month)
    prev_row = conn.execute(
        "SELECT * FROM months WHERE year = ? AND month = ? AND deleted_at IS NULL LIMIT 1",
        (prev_year, prev_month),
    ).fetchone()

    if prev_row is not None:
        prev_fixed = conn.execute(
            """
            SELECT * FROM month_fixed_expenses
            WHERE month_id = ? AND deleted_at IS NULL
            ORDER BY sort_order ASC, name ASC
            """,
            (prev_row["id"],),
        ).fetchall()
        for item in prev_fixed:
            conn.execute(
                """
                INSERT INTO month_fixed_expenses (
                    id, month_id, template_id, name, budget_amount, actual_amount, sort_order, updated_at, deleted_at, revision
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, 1)
                """,
                (
                    new_uuid(),
                    month_id,
                    item["template_id"],
                    item["name"],
                    item["budget_amount"],
                    item["actual_amount"],
                    item["sort_order"],
                    now,
                ),
            )
    else:
        templates = conn.execute(
            """
            SELECT * FROM fixed_expense_templates
            WHERE deleted_at IS NULL AND active = 1
            ORDER BY sort_order ASC, name ASC
            """
        ).fetchall()
        for tpl in templates:
            conn.execute(
                """
                INSERT INTO month_fixed_expenses (
                    id, month_id, template_id, name, budget_amount, actual_amount, sort_order, updated_at, deleted_at, revision
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, 1)
                """,
                (
                    new_uuid(),
                    month_id,
                    tpl["id"],
                    tpl["name"],
                    tpl["default_budget"],
                    tpl["default_budget"],
                    tpl["sort_order"],
                    now,
                ),
            )

    created_row = conn.execute(
        "SELECT * FROM months WHERE id = ?", (month_id,)
    ).fetchone()
    return dict(created_row), True


class LedgerService:
    def __init__(self, db: Database) -> None:
        self.db = db

    # --- Master Data ---

    def list_categories(self) -> list[dict]:
        with self.db.readonly() as conn:
            rows = conn.execute(
                "SELECT id, name, jar_id, sort_order FROM categories ORDER BY sort_order ASC"
            ).fetchall()
            return [_row_to_dict(r) for r in rows]

    def list_jars(self) -> list[dict]:
        with self.db.readonly() as conn:
            rows = conn.execute(
                "SELECT * FROM jars ORDER BY sort_order ASC"
            ).fetchall()
            return [_row_to_dict(r) for r in rows]

    def update_default_jars(self, payload: UpdateDefaultJarsRequest) -> list[dict]:
        with self.db.transaction() as conn:
            jars = conn.execute("SELECT * FROM jars ORDER BY sort_order ASC").fetchall()
            jar_ids = {j["id"] for j in jars}

            if payload.jars is not None:
                ratio_map: dict[str, int] = {}
                for item in payload.jars:
                    if item.id not in jar_ids:
                        raise ApiError(422, f"無效的罐子代碼：{item.id}")
                    if item.id in ratio_map:
                        raise ApiError(422, f"重複的罐子代碼：{item.id}")
                    ratio_map[item.id] = item.default_ratio_bp
            else:
                ratio_map = dict(payload.ratios or {})
                for k in ratio_map:
                    if k not in jar_ids:
                        raise ApiError(422, f"無效的罐子代碼：{k}")

            if set(ratio_map.keys()) != jar_ids:
                missing = sorted(jar_ids - set(ratio_map.keys()))
                raise ApiError(422, f"必須提供全部六個罐子的比例，缺少：{', '.join(missing)}")

            for jar_id, ratio in ratio_map.items():
                if not (0 <= ratio <= TOTAL_BASIS_POINTS):
                    raise ApiError(422, f"罐子比例必須介於 0 至 10,000 基點之間 ({jar_id})")

            total = sum(ratio_map.values())
            if total != TOTAL_BASIS_POINTS:
                raise ApiError(
                    422,
                    f"六個罐子預設比例總和必須為 10,000 基點 (100%)，目前為 {total}",
                )

            now = now_utc_iso()
            for jar in jars:
                new_ratio = ratio_map[jar["id"]]
                conn.execute(
                    """
                    UPDATE jars
                    SET default_ratio_bp = ?, updated_at = ?, revision = revision + 1
                    WHERE id = ?
                    """,
                    (new_ratio, now, jar["id"]),
                )

            rows = conn.execute("SELECT * FROM jars ORDER BY sort_order ASC").fetchall()
            return [_row_to_dict(r) for r in rows]

    def list_templates(self) -> list[dict]:
        with self.db.readonly() as conn:
            rows = conn.execute(
                """
                SELECT * FROM fixed_expense_templates
                WHERE deleted_at IS NULL
                ORDER BY sort_order ASC, name ASC
                """
            ).fetchall()
            return [_row_to_dict(r) for r in rows]

    def create_template(self, payload: CreateTemplateRequest) -> dict:
        name = payload.name.strip()
        if not name:
            raise ApiError(422, "範本名稱不可為空白")
        if payload.default_budget < 0:
            raise ApiError(422, "預設預計金額不可為負數")

        active_int = 1 if bool(payload.active) else 0
        if not isinstance(payload.active, bool) and payload.active not in (0, 1):
            raise ApiError(422, "active 必須為 0 或 1")

        with self.db.transaction() as conn:
            dup = conn.execute(
                "SELECT id FROM fixed_expense_templates WHERE deleted_at IS NULL AND name = ? LIMIT 1",
                (name,),
            ).fetchone()
            if dup is not None:
                raise ApiError(409, f"已存在同名固定支出範本「{name}」")

            sort_order = payload.sort_order
            if sort_order is None:
                max_order = conn.execute(
                    "SELECT COALESCE(MAX(sort_order), 0) FROM fixed_expense_templates WHERE deleted_at IS NULL"
                ).fetchone()[0]
                sort_order = max_order + 1

            tpl_id = new_uuid()
            now = now_utc_iso()
            conn.execute(
                """
                INSERT INTO fixed_expense_templates (
                    id, name, default_budget, sort_order, active, updated_at, deleted_at, revision
                ) VALUES (?, ?, ?, ?, ?, ?, NULL, 1)
                """,
                (tpl_id, name, payload.default_budget, sort_order, active_int, now),
            )
            row = conn.execute(
                "SELECT * FROM fixed_expense_templates WHERE id = ?", (tpl_id,)
            ).fetchone()
            return _row_to_dict(row)

    def update_template(self, template_id: str, payload: UpdateTemplateRequest) -> dict:
        with self.db.transaction() as conn:
            existing = conn.execute(
                "SELECT * FROM fixed_expense_templates WHERE id = ? AND deleted_at IS NULL LIMIT 1",
                (template_id,),
            ).fetchone()
            if existing is None:
                raise ApiError(404, "找不到指定固定支出範本")

            name = existing["name"]
            if payload.name is not None:
                name = payload.name.strip()
                if not name:
                    raise ApiError(422, "範本名稱不可為空白")
                dup = conn.execute(
                    """
                    SELECT id FROM fixed_expense_templates
                    WHERE deleted_at IS NULL AND name = ? AND id != ? LIMIT 1
                    """,
                    (name, template_id),
                ).fetchone()
                if dup is not None:
                    raise ApiError(409, f"已存在同名固定支出範本「{name}」")

            default_budget = existing["default_budget"]
            if payload.default_budget is not None:
                if payload.default_budget < 0:
                    raise ApiError(422, "預設預計金額不可為負數")
                default_budget = payload.default_budget

            sort_order = (
                payload.sort_order
                if payload.sort_order is not None
                else existing["sort_order"]
            )

            active_val = existing["active"]
            if payload.active is not None:
                if isinstance(payload.active, bool):
                    active_val = 1 if payload.active else 0
                elif payload.active in (0, 1):
                    active_val = payload.active
                else:
                    raise ApiError(422, "active 必須為 0 或 1")

            now = now_utc_iso()
            conn.execute(
                """
                UPDATE fixed_expense_templates
                SET name = ?, default_budget = ?, sort_order = ?, active = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (name, default_budget, sort_order, active_val, now, template_id),
            )
            row = conn.execute(
                "SELECT * FROM fixed_expense_templates WHERE id = ?", (template_id,)
            ).fetchone()
            return _row_to_dict(row)

    def delete_template(self, template_id: str) -> dict:
        with self.db.transaction() as conn:
            existing = conn.execute(
                "SELECT * FROM fixed_expense_templates WHERE id = ? AND deleted_at IS NULL LIMIT 1",
                (template_id,),
            ).fetchone()
            if existing is None:
                raise ApiError(404, "找不到指定固定支出範本")
            now = now_utc_iso()
            conn.execute(
                """
                UPDATE fixed_expense_templates
                SET deleted_at = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (now, now, template_id),
            )
            return {"deleted": True, "id": template_id}

    # --- Months ---

    def list_months(self) -> list[dict]:
        with self.db.readonly() as conn:
            rows = conn.execute(
                "SELECT * FROM months WHERE deleted_at IS NULL ORDER BY year DESC, month DESC"
            ).fetchall()
            results = []
            for r in rows:
                m = dict(r)
                summary = compute_summary_in_conn(conn, m)
                results.append(
                    {
                        "id": m["id"],
                        "year": m["year"],
                        "month": m["month"],
                        "dream_actual": m["dream_actual"],
                        "income_total": summary["income_total"],
                        "expense_total": summary["expense_total"],
                        "fixed_budget_total": summary["fixed_budget_total"],
                        "extra_savings": summary["extra_savings"],
                        "created_at": m["created_at"],
                        "updated_at": m["updated_at"],
                    }
                )
            return results

    def create_or_get_month(self, payload: CreateMonthRequest) -> tuple[dict, bool]:
        with self.db.transaction() as conn:
            return create_or_get_month_in_tx(conn, payload.year, payload.month)

    def get_month_detail(self, month_id: str) -> dict:
        with self.db.readonly() as conn:
            m = _get_active_month_or_404(conn, month_id)
            allocs = conn.execute(
                """
                SELECT ja.id, ja.month_id, ja.jar_id, j.name AS jar_name, j.actual_mode,
                       j.sort_order, ja.ratio_bp, ja.updated_at, ja.revision
                FROM jar_allocations ja
                JOIN jars j ON j.id = ja.jar_id
                WHERE ja.month_id = ? AND ja.deleted_at IS NULL
                ORDER BY j.sort_order ASC
                """,
                (month_id,),
            ).fetchall()
            fixed = conn.execute(
                """
                SELECT * FROM month_fixed_expenses
                WHERE month_id = ? AND deleted_at IS NULL
                ORDER BY sort_order ASC, name ASC
                """,
                (month_id,),
            ).fetchall()
            expense_count = conn.execute(
                "SELECT COUNT(*) FROM expense_entries WHERE month_id = ? AND deleted_at IS NULL",
                (month_id,),
            ).fetchone()[0]
            income_count = conn.execute(
                "SELECT COUNT(*) FROM income_entries WHERE month_id = ? AND deleted_at IS NULL",
                (month_id,),
            ).fetchone()[0]

            return {
                **m,
                "jar_allocations": [_row_to_dict(a) for a in allocs],
                "fixed_expenses": [_row_to_dict(f) for f in fixed],
                "expense_count": expense_count,
                "income_count": income_count,
            }

    def update_month(self, month_id: str, payload: UpdateMonthRequest) -> dict:
        with self.db.transaction() as conn:
            m = _get_active_month_or_404(conn, month_id)
            now = now_utc_iso()

            new_dream_actual = m["dream_actual"]
            if payload.dream_actual is not None:
                if payload.dream_actual < 0:
                    raise ApiError(422, "夢想基金實際花費不可為負數")
                new_dream_actual = payload.dream_actual

            if payload.jar_allocations is not None:
                jars = conn.execute("SELECT id FROM jars").fetchall()
                jar_ids = {j["id"] for j in jars}

                if isinstance(payload.jar_allocations, dict):
                    ratio_map = dict(payload.jar_allocations)
                    for k in ratio_map:
                        if k not in jar_ids:
                            raise ApiError(422, f"無效的罐子代碼：{k}")
                else:
                    ratio_map = {}
                    for item in payload.jar_allocations:
                        if item.jar_id not in jar_ids:
                            raise ApiError(422, f"無效的罐子代碼：{item.jar_id}")
                        if item.jar_id in ratio_map:
                            raise ApiError(422, f"重複的罐子代碼：{item.jar_id}")
                        ratio_map[item.jar_id] = item.ratio_bp

                if set(ratio_map.keys()) != jar_ids:
                    missing = sorted(jar_ids - set(ratio_map.keys()))
                    raise ApiError(
                        422, f"必須提供全部六個罐子的比例，缺少：{', '.join(missing)}"
                    )
                for jar_id, ratio in ratio_map.items():
                    if not (0 <= ratio <= TOTAL_BASIS_POINTS):
                        raise ApiError(
                            422, f"罐子比例必須介於 0 至 10,000 基點之間 ({jar_id})"
                        )
                total = sum(ratio_map.values())
                if total != TOTAL_BASIS_POINTS:
                    raise ApiError(
                        422,
                        f"六個罐子比例總和必須為 10,000 基點 (100%)，目前為 {total}",
                    )

                existing_allocs = conn.execute(
                    "SELECT * FROM jar_allocations WHERE month_id = ? AND deleted_at IS NULL",
                    (month_id,),
                ).fetchall()
                existing_by_jar = {a["jar_id"]: a for a in existing_allocs}
                for jar_id, new_ratio in ratio_map.items():
                    if jar_id in existing_by_jar:
                        alloc = existing_by_jar[jar_id]
                        if alloc["ratio_bp"] != new_ratio:
                            conn.execute(
                                """
                                UPDATE jar_allocations
                                SET ratio_bp = ?, updated_at = ?, revision = revision + 1
                                WHERE id = ?
                                """,
                                (new_ratio, now, alloc["id"]),
                            )
                    else:
                        conn.execute(
                            """
                            INSERT INTO jar_allocations (id, month_id, jar_id, ratio_bp, updated_at, deleted_at, revision)
                            VALUES (?, ?, ?, ?, ?, NULL, 1)
                            """,
                            (new_uuid(), month_id, jar_id, new_ratio, now),
                        )

            conn.execute(
                """
                UPDATE months
                SET dream_actual = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (new_dream_actual, now, month_id),
            )

        return self.get_month_detail(month_id)

    def delete_month(self, month_id: str) -> dict:
        with self.db.transaction() as conn:
            _get_active_month_or_404(conn, month_id)
            now = now_utc_iso()
            conn.execute(
                """
                UPDATE months SET deleted_at = ?, updated_at = ?, revision = revision + 1
                WHERE id = ? AND deleted_at IS NULL
                """,
                (now, now, month_id),
            )
            for table in (
                "jar_allocations",
                "month_fixed_expenses",
                "expense_entries",
                "income_entries",
            ):
                conn.execute(
                    f"""
                    UPDATE {table} SET deleted_at = ?, updated_at = ?, revision = revision + 1
                    WHERE month_id = ? AND deleted_at IS NULL
                    """,
                    (now, now, month_id),
                )
            return {"deleted": True, "id": month_id}

    def get_month_summary(self, month_id: str) -> dict:
        with self.db.readonly() as conn:
            m = _get_active_month_or_404(conn, month_id)
            return compute_summary_in_conn(conn, m)

    # --- Expenses ---

    def list_expenses(self, month_id: str) -> list[dict]:
        with self.db.readonly() as conn:
            _get_active_month_or_404(conn, month_id)
            rows = conn.execute(
                """
                SELECT * FROM expense_entries
                WHERE month_id = ? AND deleted_at IS NULL
                ORDER BY spent_on ASC, sort_order ASC, id ASC
                """,
                (month_id,),
            ).fetchall()
            return [_row_to_dict(r) for r in rows]

    def _resolve_default_date(
        self, conn: sqlite3.Connection, table: str, date_col: str, month_row: dict
    ) -> str:
        last_row = conn.execute(
            f"""
            SELECT {date_col} FROM {table}
            WHERE month_id = ? AND deleted_at IS NULL
            ORDER BY {date_col} DESC, sort_order DESC, id DESC
            LIMIT 1
            """,
            (month_row["id"],),
        ).fetchone()
        if last_row is not None:
            return last_row[0]
        today = today_local()
        if today.year == month_row["year"] and today.month == month_row["month"]:
            return today.isoformat()
        return date(month_row["year"], month_row["month"], 1).isoformat()

    DUPLICATE_GUARD_SECONDS = 5

    @staticmethod
    def _hash_request(payload_dict: dict) -> str:
        raw = json.dumps(payload_dict, sort_keys=True, ensure_ascii=False)
        return hashlib.sha256(raw.encode("utf-8")).hexdigest()

    def _lookup_idempotency(
        self,
        conn: sqlite3.Connection,
        idempotency_key: str | None,
        endpoint: str,
        request_hash: str,
    ) -> dict | None:
        if not idempotency_key or not idempotency_key.strip():
            return None
        row = conn.execute(
            "SELECT endpoint, request_hash, response_json FROM api_idempotency WHERE idempotency_key = ? LIMIT 1",
            (idempotency_key.strip(),),
        ).fetchone()
        if row is None:
            return None
        if row["endpoint"] != endpoint or row["request_hash"] != request_hash:
            raise ApiError(409, "Idempotency-Key 已被用於不同的請求內容")
        return json.loads(row["response_json"])

    def _save_idempotency(
        self,
        conn: sqlite3.Connection,
        idempotency_key: str | None,
        endpoint: str,
        request_hash: str,
        response: dict,
        now: str,
    ) -> None:
        if not idempotency_key or not idempotency_key.strip():
            return
        conn.execute(
            """
            INSERT INTO api_idempotency (idempotency_key, endpoint, request_hash, response_json, created_at)
            VALUES (?, ?, ?, ?, ?)
            """,
            (
                idempotency_key.strip(),
                endpoint,
                request_hash,
                json.dumps(response, ensure_ascii=False),
                now,
            ),
        )

    def create_expense(
        self,
        month_id: str,
        payload: CreateExpenseRequest,
        idempotency_key: str | None = None,
    ) -> dict:
        title = payload.title.strip()
        if not title:
            raise ApiError(422, "項目不可為空白")
        if payload.amount <= 0:
            raise ApiError(422, "金額必須為大於 0 的整數")

        req_hash = self._hash_request(
            {
                "month_id": month_id,
                "spent_on": payload.spent_on,
                "category_id": payload.category_id,
                "title": title,
                "amount": payload.amount,
            }
        )
        endpoint = f"POST /months/{month_id}/expenses"

        with self.db.transaction() as conn:
            cached = self._lookup_idempotency(conn, idempotency_key, endpoint, req_hash)
            if cached is not None:
                return cached

            m = _get_active_month_or_404(conn, month_id)
            cat = conn.execute(
                "SELECT id FROM categories WHERE id = ? LIMIT 1",
                (payload.category_id,),
            ).fetchone()
            if cat is None:
                raise ApiError(422, f"無效的支出類別：{payload.category_id}")

            if payload.spent_on is None or not payload.spent_on.strip():
                spent_on = self._resolve_default_date(
                    conn, "expense_entries", "spent_on", m
                )
            else:
                spent_on = payload.spent_on.strip()
                if not is_date_in_year_month(spent_on, m["year"], m["month"]):
                    raise ApiError(
                        422,
                        f"日期必須為有效的 YYYY-MM-DD 格式且屬於 {m['year']} 年 {m['month']} 月",
                    )

            now_dt = datetime.now(timezone.utc)
            now = format_utc_iso(now_dt)

            if not idempotency_key or not idempotency_key.strip():
                cutoff = format_utc_iso(
                    now_dt - timedelta(seconds=self.DUPLICATE_GUARD_SECONDS)
                )
                recent_dup = conn.execute(
                    """
                    SELECT * FROM expense_entries
                    WHERE month_id = ? AND spent_on = ? AND category_id = ?
                      AND title = ? AND amount = ?
                      AND deleted_at IS NULL AND revision = 1 AND updated_at >= ?
                    ORDER BY updated_at DESC, id DESC
                    LIMIT 1
                    """,
                    (month_id, spent_on, payload.category_id, title, payload.amount, cutoff),
                ).fetchone()
                if recent_dup is not None:
                    return _row_to_dict(recent_dup)

            max_sort = conn.execute(
                "SELECT COALESCE(MAX(sort_order), 0) FROM expense_entries WHERE month_id = ? AND spent_on = ?",
                (month_id, spent_on),
            ).fetchone()[0]

            entry_id = new_uuid()
            conn.execute(
                """
                INSERT INTO expense_entries (
                    id, month_id, spent_on, category_id, title, amount, sort_order, updated_at, deleted_at, revision
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, 1)
                """,
                (
                    entry_id,
                    month_id,
                    spent_on,
                    payload.category_id,
                    title,
                    payload.amount,
                    max_sort + 1,
                    now,
                ),
            )
            row = conn.execute(
                "SELECT * FROM expense_entries WHERE id = ?", (entry_id,)
            ).fetchone()
            result = _row_to_dict(row)
            self._save_idempotency(conn, idempotency_key, endpoint, req_hash, result, now)
            return result

    def update_expense(self, expense_id: str, payload: UpdateExpenseRequest) -> dict:
        with self.db.transaction() as conn:
            existing = conn.execute(
                "SELECT * FROM expense_entries WHERE id = ? AND deleted_at IS NULL LIMIT 1",
                (expense_id,),
            ).fetchone()
            if existing is None:
                raise ApiError(404, "找不到該筆日常支出")
            m = _get_active_month_or_404(conn, existing["month_id"])

            spent_on = existing["spent_on"]
            if payload.spent_on is not None:
                candidate = payload.spent_on.strip()
                try:
                    parsed = date.fromisoformat(candidate)
                except ValueError as exc:
                    raise ApiError(422, "日期格式無效，須為 YYYY-MM-DD") from exc
                if parsed.year != m["year"] or parsed.month != m["month"]:
                    raise ApiError(
                        422,
                        "日期已超出所屬月份，請在目標月份重新建立或使用移動功能",
                    )
                spent_on = candidate

            category_id = existing["category_id"]
            if payload.category_id is not None:
                cat = conn.execute(
                    "SELECT id FROM categories WHERE id = ? LIMIT 1",
                    (payload.category_id,),
                ).fetchone()
                if cat is None:
                    raise ApiError(422, f"無效的支出類別：{payload.category_id}")
                category_id = payload.category_id

            title = existing["title"]
            if payload.title is not None:
                title = payload.title.strip()
                if not title:
                    raise ApiError(422, "項目不可為空白")

            amount = existing["amount"]
            if payload.amount is not None:
                if payload.amount <= 0:
                    raise ApiError(422, "金額必須為大於 0 的整數")
                amount = payload.amount

            now = now_utc_iso()
            conn.execute(
                """
                UPDATE expense_entries
                SET spent_on = ?, category_id = ?, title = ?, amount = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (spent_on, category_id, title, amount, now, expense_id),
            )
            row = conn.execute(
                "SELECT * FROM expense_entries WHERE id = ?", (expense_id,)
            ).fetchone()
            return _row_to_dict(row)

    def delete_expense(self, expense_id: str) -> dict:
        with self.db.transaction() as conn:
            existing = conn.execute(
                "SELECT * FROM expense_entries WHERE id = ? AND deleted_at IS NULL LIMIT 1",
                (expense_id,),
            ).fetchone()
            if existing is None:
                raise ApiError(404, "找不到該筆日常支出")
            now = now_utc_iso()
            conn.execute(
                """
                UPDATE expense_entries
                SET deleted_at = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (now, now, expense_id),
            )
            return {"deleted": True, "id": expense_id}

    # --- Incomes ---

    def list_incomes(self, month_id: str) -> list[dict]:
        with self.db.readonly() as conn:
            _get_active_month_or_404(conn, month_id)
            rows = conn.execute(
                """
                SELECT * FROM income_entries
                WHERE month_id = ? AND deleted_at IS NULL
                ORDER BY received_on ASC, sort_order ASC, id ASC
                """,
                (month_id,),
            ).fetchall()
            return [_row_to_dict(r) for r in rows]

    def create_income(
        self,
        month_id: str,
        payload: CreateIncomeRequest,
        idempotency_key: str | None = None,
    ) -> dict:
        title = payload.title.strip()
        if not title:
            raise ApiError(422, "項目不可為空白")
        if payload.amount <= 0:
            raise ApiError(422, "金額必須為大於 0 的整數")

        req_hash = self._hash_request(
            {
                "month_id": month_id,
                "received_on": payload.received_on,
                "title": title,
                "amount": payload.amount,
            }
        )
        endpoint = f"POST /months/{month_id}/incomes"

        with self.db.transaction() as conn:
            cached = self._lookup_idempotency(conn, idempotency_key, endpoint, req_hash)
            if cached is not None:
                return cached

            m = _get_active_month_or_404(conn, month_id)

            if payload.received_on is None or not payload.received_on.strip():
                received_on = self._resolve_default_date(
                    conn, "income_entries", "received_on", m
                )
            else:
                received_on = payload.received_on.strip()
                if not is_date_in_year_month(received_on, m["year"], m["month"]):
                    raise ApiError(
                        422,
                        f"日期必須為有效的 YYYY-MM-DD 格式且屬於 {m['year']} 年 {m['month']} 月",
                    )

            now_dt = datetime.now(timezone.utc)
            now = format_utc_iso(now_dt)

            if not idempotency_key or not idempotency_key.strip():
                cutoff = format_utc_iso(
                    now_dt - timedelta(seconds=self.DUPLICATE_GUARD_SECONDS)
                )
                recent_dup = conn.execute(
                    """
                    SELECT * FROM income_entries
                    WHERE month_id = ? AND received_on = ?
                      AND title = ? AND amount = ?
                      AND deleted_at IS NULL AND revision = 1 AND updated_at >= ?
                    ORDER BY updated_at DESC, id DESC
                    LIMIT 1
                    """,
                    (month_id, received_on, title, payload.amount, cutoff),
                ).fetchone()
                if recent_dup is not None:
                    return _row_to_dict(recent_dup)

            max_sort = conn.execute(
                "SELECT COALESCE(MAX(sort_order), 0) FROM income_entries WHERE month_id = ? AND received_on = ?",
                (month_id, received_on),
            ).fetchone()[0]

            entry_id = new_uuid()
            conn.execute(
                """
                INSERT INTO income_entries (
                    id, month_id, received_on, title, amount, sort_order, updated_at, deleted_at, revision
                ) VALUES (?, ?, ?, ?, ?, ?, ?, NULL, 1)
                """,
                (
                    entry_id,
                    month_id,
                    received_on,
                    title,
                    payload.amount,
                    max_sort + 1,
                    now,
                ),
            )
            row = conn.execute(
                "SELECT * FROM income_entries WHERE id = ?", (entry_id,)
            ).fetchone()
            result = _row_to_dict(row)
            self._save_idempotency(conn, idempotency_key, endpoint, req_hash, result, now)
            return result

    def update_income(self, income_id: str, payload: UpdateIncomeRequest) -> dict:
        with self.db.transaction() as conn:
            existing = conn.execute(
                "SELECT * FROM income_entries WHERE id = ? AND deleted_at IS NULL LIMIT 1",
                (income_id,),
            ).fetchone()
            if existing is None:
                raise ApiError(404, "找不到該筆收入")
            m = _get_active_month_or_404(conn, existing["month_id"])

            received_on = existing["received_on"]
            if payload.received_on is not None:
                candidate = payload.received_on.strip()
                try:
                    parsed = date.fromisoformat(candidate)
                except ValueError as exc:
                    raise ApiError(422, "日期格式無效，須為 YYYY-MM-DD") from exc
                if parsed.year != m["year"] or parsed.month != m["month"]:
                    raise ApiError(
                        422,
                        "日期已超出所屬月份，請在目標月份重新建立或使用移動功能",
                    )
                received_on = candidate

            title = existing["title"]
            if payload.title is not None:
                title = payload.title.strip()
                if not title:
                    raise ApiError(422, "項目不可為空白")

            amount = existing["amount"]
            if payload.amount is not None:
                if payload.amount <= 0:
                    raise ApiError(422, "金額必須為大於 0 的整數")
                amount = payload.amount

            now = now_utc_iso()
            conn.execute(
                """
                UPDATE income_entries
                SET received_on = ?, title = ?, amount = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (received_on, title, amount, now, income_id),
            )
            row = conn.execute(
                "SELECT * FROM income_entries WHERE id = ?", (income_id,)
            ).fetchone()
            return _row_to_dict(row)

    def delete_income(self, income_id: str) -> dict:
        with self.db.transaction() as conn:
            existing = conn.execute(
                "SELECT * FROM income_entries WHERE id = ? AND deleted_at IS NULL LIMIT 1",
                (income_id,),
            ).fetchone()
            if existing is None:
                raise ApiError(404, "找不到該筆收入")
            now = now_utc_iso()
            conn.execute(
                """
                UPDATE income_entries
                SET deleted_at = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (now, now, income_id),
            )
            return {"deleted": True, "id": income_id}

    # --- Month Fixed Expenses ---

    def list_fixed_expenses(self, month_id: str) -> list[dict]:
        with self.db.readonly() as conn:
            _get_active_month_or_404(conn, month_id)
            rows = conn.execute(
                """
                SELECT * FROM month_fixed_expenses
                WHERE month_id = ? AND deleted_at IS NULL
                ORDER BY sort_order ASC, name ASC
                """,
                (month_id,),
            ).fetchall()
            return [
                {
                    **_row_to_dict(r),
                    "balance": r["budget_amount"] - r["actual_amount"],
                }
                for r in rows
            ]

    def create_fixed_expense(
        self, month_id: str, payload: CreateFixedExpenseRequest
    ) -> dict:
        name = payload.name.strip()
        if not name:
            raise ApiError(422, "固定支出名稱不可為空白")
        actual = (
            payload.actual_amount
            if payload.actual_amount is not None
            else payload.budget_amount
        )
        if payload.budget_amount < 0 or actual < 0:
            raise ApiError(422, "預計與實際金額不可為負數")

        with self.db.transaction() as conn:
            _get_active_month_or_404(conn, month_id)
            dup = conn.execute(
                """
                SELECT id FROM month_fixed_expenses
                WHERE month_id = ? AND deleted_at IS NULL AND name = ? LIMIT 1
                """,
                (month_id, name),
            ).fetchone()
            if dup is not None:
                raise ApiError(409, f"該月已存在同名固定支出「{name}」")

            sort_order = payload.sort_order
            if sort_order is None:
                max_order = conn.execute(
                    "SELECT COALESCE(MAX(sort_order), 0) FROM month_fixed_expenses WHERE month_id = ? AND deleted_at IS NULL",
                    (month_id,),
                ).fetchone()[0]
                sort_order = max_order + 1

            item_id = new_uuid()
            now = now_utc_iso()
            conn.execute(
                """
                INSERT INTO month_fixed_expenses (
                    id, month_id, template_id, name, budget_amount, actual_amount, sort_order, updated_at, deleted_at, revision
                ) VALUES (?, ?, NULL, ?, ?, ?, ?, ?, NULL, 1)
                """,
                (item_id, month_id, name, payload.budget_amount, actual, sort_order, now),
            )
            row = conn.execute(
                "SELECT * FROM month_fixed_expenses WHERE id = ?", (item_id,)
            ).fetchone()
            return {
                **_row_to_dict(row),
                "balance": row["budget_amount"] - row["actual_amount"],
            }

    def update_fixed_expense(
        self, fixed_id: str, payload: UpdateFixedExpenseRequest
    ) -> dict:
        with self.db.transaction() as conn:
            existing = conn.execute(
                "SELECT * FROM month_fixed_expenses WHERE id = ? AND deleted_at IS NULL LIMIT 1",
                (fixed_id,),
            ).fetchone()
            if existing is None:
                raise ApiError(404, "找不到該項固定支出")

            name = existing["name"]
            if payload.name is not None:
                name = payload.name.strip()
                if not name:
                    raise ApiError(422, "固定支出名稱不可為空白")
                dup = conn.execute(
                    """
                    SELECT id FROM month_fixed_expenses
                    WHERE month_id = ? AND deleted_at IS NULL AND name = ? AND id != ? LIMIT 1
                    """,
                    (existing["month_id"], name, fixed_id),
                ).fetchone()
                if dup is not None:
                    raise ApiError(409, f"該月已存在同名固定支出「{name}」")

            budget_amount = (
                payload.budget_amount
                if payload.budget_amount is not None
                else existing["budget_amount"]
            )
            actual_amount = (
                payload.actual_amount
                if payload.actual_amount is not None
                else existing["actual_amount"]
            )
            if budget_amount < 0 or actual_amount < 0:
                raise ApiError(422, "預計與實際金額不可為負數")

            sort_order = (
                payload.sort_order
                if payload.sort_order is not None
                else existing["sort_order"]
            )

            now = now_utc_iso()
            conn.execute(
                """
                UPDATE month_fixed_expenses
                SET name = ?, budget_amount = ?, actual_amount = ?, sort_order = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (name, budget_amount, actual_amount, sort_order, now, fixed_id),
            )
            row = conn.execute(
                "SELECT * FROM month_fixed_expenses WHERE id = ?", (fixed_id,)
            ).fetchone()
            return {
                **_row_to_dict(row),
                "balance": row["budget_amount"] - row["actual_amount"],
            }

    def delete_fixed_expense(self, fixed_id: str) -> dict:
        with self.db.transaction() as conn:
            existing = conn.execute(
                "SELECT * FROM month_fixed_expenses WHERE id = ? AND deleted_at IS NULL LIMIT 1",
                (fixed_id,),
            ).fetchone()
            if existing is None:
                raise ApiError(404, "找不到該項固定支出")
            now = now_utc_iso()
            conn.execute(
                """
                UPDATE month_fixed_expenses
                SET deleted_at = ?, updated_at = ?, revision = revision + 1
                WHERE id = ?
                """,
                (now, now, fixed_id),
            )
            return {"deleted": True, "id": fixed_id}

    # --- Dashboard Analytics ---

    def get_dashboard_monthly_trends(
        self,
        start_month: str | None = None,
        end_month: str | None = None,
        today: date | None = None,
    ) -> dict:
        today_val = today or today_taipei()
        try:
            month_tuples = resolve_month_range(start_month, end_month, today_val)
        except ValueError as exc:
            raise ApiError(422, str(exc)) from exc

        start_ym = month_tuples[0]
        end_ym = month_tuples[-1]
        start_key = start_ym[0] * 100 + start_ym[1]
        end_key = end_ym[0] * 100 + end_ym[1]
        today_ym = (today_val.year, today_val.month)

        with self.db.readonly() as conn:
            categories = [
                _row_to_dict(r)
                for r in conn.execute(
                    "SELECT id, name, sort_order FROM categories ORDER BY sort_order ASC"
                ).fetchall()
            ]
            month_rows = conn.execute(
                """
                SELECT id, year, month
                FROM months
                WHERE deleted_at IS NULL
                  AND (year * 100 + month) BETWEEN ? AND ?
                """,
                (start_key, end_key),
            ).fetchall()

            month_by_ym = {(r["year"], r["month"]): r["id"] for r in month_rows}
            month_ids = [r["id"] for r in month_rows]

            income_by_month: dict[str, int] = {}
            fixed_budget_by_month: dict[str, int] = {}
            fixed_actual_by_month: dict[str, int] = {}
            cat_by_month: dict[str, dict[str, int]] = {}

            if month_ids:
                placeholders = ",".join("?" for _ in month_ids)
                for r in conn.execute(
                    f"""
                    SELECT month_id, COALESCE(SUM(amount), 0) AS total
                    FROM income_entries
                    WHERE deleted_at IS NULL AND month_id IN ({placeholders})
                    GROUP BY month_id
                    """,
                    month_ids,
                ).fetchall():
                    income_by_month[r["month_id"]] = int(r["total"])

                for r in conn.execute(
                    f"""
                    SELECT month_id,
                           COALESCE(SUM(budget_amount), 0) AS budget_total,
                           COALESCE(SUM(actual_amount), 0) AS actual_total
                    FROM month_fixed_expenses
                    WHERE deleted_at IS NULL AND month_id IN ({placeholders})
                    GROUP BY month_id
                    """,
                    month_ids,
                ).fetchall():
                    fixed_budget_by_month[r["month_id"]] = int(r["budget_total"])
                    fixed_actual_by_month[r["month_id"]] = int(r["actual_total"])

                for r in conn.execute(
                    f"""
                    SELECT month_id, category_id, COALESCE(SUM(amount), 0) AS total
                    FROM expense_entries
                    WHERE deleted_at IS NULL AND month_id IN ({placeholders})
                    GROUP BY month_id, category_id
                    """,
                    month_ids,
                ).fetchall():
                    bucket = cat_by_month.setdefault(r["month_id"], {})
                    bucket[r["category_id"]] = int(r["total"])

        cat_ids = [c["id"] for c in categories]
        months_payload: list[dict] = []
        for y, m in month_tuples:
            ym_str = format_year_month(y, m)
            is_partial = (y, m) >= today_ym
            month_id = month_by_ym.get((y, m))
            if month_id is None:
                months_payload.append(
                    {
                        "month": ym_str,
                        "month_id": None,
                        "has_month": False,
                        "is_partial": is_partial,
                        "income": None,
                        "daily_expense": None,
                        "fixed_budget": None,
                        "fixed_actual": None,
                        "total_expense": None,
                        "balance": None,
                        "savings_rate": None,
                        "category_totals": None,
                    }
                )
                continue

            income = income_by_month.get(month_id, 0)
            fixed_budget = fixed_budget_by_month.get(month_id, 0)
            fixed_actual = fixed_actual_by_month.get(month_id, 0)
            raw_cats = cat_by_month.get(month_id, {})
            category_totals = {cid: raw_cats.get(cid, 0) for cid in cat_ids}
            daily_expense = sum(category_totals.values())
            total_expense = daily_expense + fixed_actual
            balance = income - total_expense
            savings_rate = calculate_savings_rate(income, total_expense)

            months_payload.append(
                {
                    "month": ym_str,
                    "month_id": month_id,
                    "has_month": True,
                    "is_partial": is_partial,
                    "income": income,
                    "daily_expense": daily_expense,
                    "fixed_budget": fixed_budget,
                    "fixed_actual": fixed_actual,
                    "total_expense": total_expense,
                    "balance": balance,
                    "savings_rate": savings_rate,
                    "category_totals": category_totals,
                }
            )

        return {
            "currency": "TWD",
            "start_month": format_year_month(*start_ym),
            "end_month": format_year_month(*end_ym),
            "categories": categories,
            "months": months_payload,
        }

    def get_month_daily_expenses(
        self, month_id: str, today: date | None = None
    ) -> dict:
        today_val = today or today_taipei()
        with self.db.readonly() as conn:
            month_row = _get_active_month_or_404(conn, month_id)
            rows = conn.execute(
                """
                SELECT spent_on, COALESCE(SUM(amount), 0) AS total
                FROM expense_entries
                WHERE month_id = ? AND deleted_at IS NULL
                GROUP BY spent_on
                ORDER BY spent_on ASC
                """,
                (month_id,),
            ).fetchall()
            series = build_daily_expenses_series(
                year=month_row["year"],
                month=month_row["month"],
                totals_by_date=[(r["spent_on"], int(r["total"])) for r in rows],
                today=today_val,
            )
            return {
                "currency": "TWD",
                "month_id": month_id,
                **series,
            }
