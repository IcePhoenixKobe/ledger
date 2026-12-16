from __future__ import annotations

import io
from datetime import date

from openpyxl import Workbook


def _wb_bytes(sheets: dict[str, list[list]]) -> bytes:
    wb = Workbook()
    # Remove default sheet
    wb.remove(wb.active)
    for name, rows in sheets.items():
        ws = wb.create_sheet(title=name)
        for r in rows:
            ws.append(r)
    buf = io.BytesIO()
    wb.save(buf)
    return buf.getvalue()


def test_import_dry_run_and_write_and_replace(local_client) -> None:
    content = _wb_bytes(
        {
            "支出項目": [
                ["日期", "類別", "項目", "費用"],
                [date(2026, 4, 1), "餐飲", "早餐", 65],
                [None, "餐飲", "午餐", "1,200"],
                [None, None, None, None],  # blank row
                [date(2026, 4, 2), "交通", "捷運", 40.0],
                [None, None, None, 1305],  # Excel auto-sum subtotal row
                [None, None, "合計", 1305],  # keyword subtotal row
            ],
            "收入項目": [
                ["日期", "項目", "費用"],
                ["2026/04/05", "薪資", "50,000"],
                [None, "小計", 50000],
            ],
        }
    )

    preview = local_client.post(
        "/api/import/xlsx?dry_run=true",
        files={
            "file": (
                "202604.xlsx",
                content,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            )
        },
    )
    assert preview.status_code == 200
    p = preview.json()
    assert p["dry_run"] is True
    assert p["year"] == 2026
    assert p["month"] == 4
    assert p["resolved_month"] == "2026-04"
    assert p["month_exists"] is False
    assert p["expense_count"] == 3
    assert p["expense_total"] == 1305
    assert p["income_count"] == 1
    assert p["income_total"] == 50000
    assert len(p["skipped_rows"]) == 4
    # Dry run must NOT create the month
    assert local_client.get("/api/months").json() == []

    # Actual write
    written = local_client.post(
        "/api/import/xlsx?dry_run=false",
        files={
            "file": (
                "202604.xlsx",
                content,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            )
        },
    )
    assert written.status_code == 200
    mid = written.json()["month_id"]

    # Customize dream_actual and fixed expenses to verify replace=true preserves them
    local_client.patch(f"/api/months/{mid}", json={"dream_actual": 777})
    fe_list = local_client.get(f"/api/months/{mid}/fixed-expenses").json()
    assert len(fe_list) == 2

    # Import again with replace=true (via form field) and only 支出項目 sheet
    content_replace = _wb_bytes(
        {
            "支出項目": [
                ["日期", "類別", "項目", "費用"],
                ["2026-04-10", "學習", "買書", 500],
            ]
        }
    )
    replaced = local_client.post(
        "/api/import/xlsx",
        data={"dry_run": "false", "replace": "true"},
        files={
            "file": (
                "任意檔名.xlsx",
                content_replace,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            )
        },
    )
    assert replaced.status_code == 200
    rj = replaced.json()
    assert rj["resolved_month"] == "2026-04"
    assert rj["month_source"] == "first_valid_date"
    assert rj["expense_count"] == 1
    assert rj["income_count"] == 0

    exps = local_client.get(f"/api/months/{mid}/expenses").json()
    assert len(exps) == 1
    assert exps[0]["title"] == "買書"
    assert local_client.get(f"/api/months/{mid}/incomes").json() == []
    # Fixed expenses & dream_actual preserved
    assert len(local_client.get(f"/api/months/{mid}/fixed-expenses").json()) == 2
    assert local_client.get(f"/api/months/{mid}").json()["dream_actual"] == 777


def test_import_xlsx_rejects_invalid_cases(local_client) -> None:
    cases = [
        # Missing both sheets
        ("202604.xlsx", {"其他": [["A", "B"]]}),
        # Wrong header
        ("202604.xlsx", {"支出項目": [["日期", "項目", "類別", "費用"], ["2026-04-01", "早", "餐飲", 50]]}),
        # First valid row missing date
        ("202604.xlsx", {"支出項目": [["日期", "類別", "項目", "費用"], [None, "餐飲", "早餐", 50]]}),
        # Date month mismatch
        ("202604.xlsx", {"支出項目": [["日期", "類別", "項目", "費用"], ["2026-05-01", "餐飲", "早餐", 50]]}),
        # Invalid category
        ("202604.xlsx", {"支出項目": [["日期", "類別", "項目", "費用"], ["2026-04-01", "不存在類別", "早餐", 50]]}),
        # Decimal amount
        ("202604.xlsx", {"支出項目": [["日期", "類別", "項目", "費用"], ["2026-04-01", "餐飲", "早餐", 50.5]]}),
        # Non-positive amount
        ("202604.xlsx", {"支出項目": [["日期", "類別", "項目", "費用"], ["2026-04-01", "餐飲", "早餐", 0]]}),
        # No valid data rows
        ("202604.xlsx", {"支出項目": [["日期", "類別", "項目", "費用"]]}),
    ]
    for fname, sheets in cases:
        resp = local_client.post(
            "/api/import/xlsx?dry_run=true",
            files={
                "file": (
                    fname,
                    _wb_bytes(sheets),
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                )
            },
        )
        assert resp.status_code == 422, f"Expected 422 for {fname} / {sheets}"
        assert "error" in resp.json()


def test_import_xlsx_append_deduplicates_existing_entries(local_client) -> None:
    # Seed 1 expense and 1 income first
    m = local_client.post("/api/months", json={"year": 2026, "month": 12}).json()
    mid = m["id"]
    local_client.post(
        f"/api/months/{mid}/expenses",
        json={"spent_on": "2026-12-01", "category_id": "food", "title": "早餐", "amount": 28},
    )
    local_client.post(
        f"/api/months/{mid}/incomes",
        json={"received_on": "2026-12-01", "title": "當沖-00631L", "amount": 580},
    )

    # Import Excel containing the same 早餐 28 + a new 晚餐 80, and same income + a new income
    content = _wb_bytes(
        {
            "支出項目": [
                ["日期", "類別", "項目", "費用"],
                ["2026-12-01", "餐飲", "早餐", 28],
                ["2026-12-01", "餐飲", "晚餐", 80],
            ],
            "收入項目": [
                ["日期", "項目", "費用"],
                ["2026-12-01", "當沖-00631L", 580],
                ["2026-12-02", "薪資", 50000],
            ],
        }
    )

    # Dry-run preview with replace=false should only count non-duplicate rows
    dry = local_client.post(
        "/api/import/xlsx?dry_run=true&replace=false",
        files={"file": ("202612.xlsx", content, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")},
    )
    assert dry.status_code == 200
    dj = dry.json()
    assert dj["expense_count"] == 1
    assert dj["expense_total"] == 80
    assert dj["income_count"] == 1
    assert dj["income_total"] == 50000
    assert dj["skipped_duplicate_count"] == 2

    # Actual import with replace=false should skip duplicates
    res = local_client.post(
        "/api/import/xlsx?dry_run=false&replace=false",
        files={"file": ("202612.xlsx", content, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")},
    )
    assert res.status_code == 200
    rj = res.json()
    assert rj["expense_count"] == 1
    assert rj["income_count"] == 1
    assert rj["skipped_duplicate_count"] == 2

    exps = local_client.get(f"/api/months/{mid}/expenses").json()
    incs = local_client.get(f"/api/months/{mid}/incomes").json()
    assert len(exps) == 2
    assert len(incs) == 2

    # Re-importing the exact same file again with replace=false inserts 0
    res2 = local_client.post(
        "/api/import/xlsx?dry_run=false&replace=false",
        files={"file": ("202612.xlsx", content, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")},
    )
    assert res2.status_code == 200
    assert res2.json()["expense_count"] == 0
    assert res2.json()["income_count"] == 0
    assert res2.json()["skipped_duplicate_count"] == 4
    assert len(local_client.get(f"/api/months/{mid}/expenses").json()) == 2
