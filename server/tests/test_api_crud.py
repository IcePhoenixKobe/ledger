from __future__ import annotations

from datetime import date


def test_seed_master_data_and_jars_validation(local_client) -> None:
    cats = local_client.get("/api/categories")
    assert cats.status_code == 200
    assert len(cats.json()) == 9
    assert cats.json()[0]["name"] == "餐飲"

    jars = local_client.get("/api/jars")
    assert jars.status_code == 200
    assert len(jars.json()) == 6
    assert sum(j["default_ratio_bp"] for j in jars.json()) == 10_000

    # Sum != 10000 -> 422
    bad_put = local_client.put(
        "/api/jars",
        json={
            "ratios": {
                "freedom": 5000,
                "education": 500,
                "dream": 300,
                "play": 200,
                "living": 3900,
                "charity": 200,
            }
        },
    )
    assert bad_put.status_code == 422
    assert "error" in bad_put.json()

    # Valid update
    ok_put = local_client.put(
        "/api/jars",
        json={
            "ratios": {
                "freedom": 5500,
                "education": 500,
                "dream": 300,
                "play": 200,
                "living": 3400,
                "charity": 100,
            }
        },
    )
    assert ok_put.status_code == 200
    by_id = {j["id"]: j["default_ratio_bp"] for j in ok_put.json()}
    assert by_id["freedom"] == 5500
    assert by_id["living"] == 3400


def test_templates_and_month_creation_inheritance(local_client) -> None:
    tpls = local_client.get("/api/fixed-expense-templates").json()
    assert [t["name"] for t in tpls] == ["孝親費", "就學貸款"]
    assert tpls[0]["default_budget"] == 5000
    assert tpls[1]["default_budget"] == 0

    # Duplicate template name -> 409
    dup = local_client.post(
        "/api/fixed-expense-templates",
        json={"name": "孝親費", "default_budget": 6000},
    )
    assert dup.status_code == 409

    # Create 2026-04 (no previous month -> uses enabled templates)
    r1 = local_client.post("/api/months", json={"year": 2026, "month": 4})
    assert r1.status_code == 201
    m4 = r1.json()

    # Idempotent POST /api/months returns 200 with same id
    r1_again = local_client.post("/api/months", json={"year": 2026, "month": 4})
    assert r1_again.status_code == 200
    assert r1_again.json()["id"] == m4["id"]

    fe4 = local_client.get(f"/api/months/{m4['id']}/fixed-expenses").json()
    assert [(f["name"], f["budget_amount"], f["actual_amount"]) for f in fe4] == [
        ("孝親費", 5000, 5000),
        ("就學貸款", 0, 0),
    ]

    # Modify April's fixed expenses & add a custom one
    loan_id = fe4[1]["id"]
    upd_fe = local_client.patch(
        f"/api/fixed-expenses/{loan_id}",
        json={"budget_amount": 3000, "actual_amount": 3200, "sort_order": 0},
    )
    assert upd_fe.status_code == 200
    assert upd_fe.json()["balance"] == -200

    # Duplicate fixed expense name in same month -> 409
    dup_fe = local_client.post(
        f"/api/months/{m4['id']}/fixed-expenses",
        json={"name": "孝親費", "budget_amount": 1000},
    )
    assert dup_fe.status_code == 409

    # Add custom fixed expense in April
    custom_fe = local_client.post(
        f"/api/months/{m4['id']}/fixed-expenses",
        json={"name": "房租", "budget_amount": 12000, "actual_amount": 12000},
    )
    assert custom_fe.status_code == 201

    # Create 2026-05 -> should copy April's fixed expenses (including updated loan & 房租)
    r2 = local_client.post("/api/months", json={"year": 2026, "month": 5})
    assert r2.status_code == 201
    m5 = r2.json()
    fe5 = local_client.get(f"/api/months/{m5['id']}/fixed-expenses").json()
    assert [(f["name"], f["budget_amount"], f["actual_amount"], f["sort_order"]) for f in fe5] == [
        ("就學貸款", 3000, 3200, 0),
        ("孝親費", 5000, 5000, 1),
        ("房租", 12000, 12000, 2),
    ]


def test_entries_cross_month_and_default_date_rules(local_client) -> None:
    m = local_client.post("/api/months", json={"year": 2026, "month": 4}).json()
    mid = m["id"]

    # Omitted date when empty -> today if in 2026-04, else 2026-04-01
    today = date.today()
    expected_first = (
        today.isoformat() if (today.year == 2026 and today.month == 4) else "2026-04-01"
    )
    e1 = local_client.post(
        f"/api/months/{mid}/expenses",
        json={"category_id": "food", "title": "早餐", "amount": 80},
    )
    assert e1.status_code == 201
    assert e1.json()["spent_on"] == expected_first

    # Explicit date in month
    e2 = local_client.post(
        f"/api/months/{mid}/expenses",
        json={
            "spent_on": "2026-04-15",
            "category_id": "food",
            "title": "午餐",
            "amount": 120,
        },
    )
    assert e2.status_code == 201

    # Omitted date again -> inherits last date (2026-04-15)
    e3 = local_client.post(
        f"/api/months/{mid}/expenses",
        json={"category_id": "food", "title": "晚餐", "amount": 150},
    )
    assert e3.status_code == 201
    assert e3.json()["spent_on"] == "2026-04-15"

    # Cross-month POST -> 422
    cross_post = local_client.post(
        f"/api/months/{mid}/expenses",
        json={
            "spent_on": "2026-05-01",
            "category_id": "food",
            "title": "跨月",
            "amount": 50,
        },
    )
    assert cross_post.status_code == 422

    # Cross-month PATCH -> 422
    cross_patch = local_client.patch(
        f"/api/expenses/{e2.json()['id']}",
        json={"spent_on": "2026-03-31"},
    )
    assert cross_patch.status_code == 422

    # Zero / negative / decimal amount -> 422
    assert (
        local_client.post(
            f"/api/months/{mid}/expenses",
            json={"category_id": "food", "title": "零元", "amount": 0},
        ).status_code
        == 422
    )
    assert (
        local_client.post(
            f"/api/months/{mid}/expenses",
            json={"category_id": "food", "title": "小數", "amount": 12.5},
        ).status_code
        == 422
    )

    # Income CRUD + cross-month PATCH 422
    inc = local_client.post(
        f"/api/months/{mid}/incomes",
        json={"received_on": "2026-04-05", "title": "薪資", "amount": 50000},
    )
    assert inc.status_code == 201
    assert (
        local_client.patch(
            f"/api/incomes/{inc.json()['id']}",
            json={"received_on": "2026-05-05"},
        ).status_code
        == 422
    )

    # Summary & list months extra_savings
    summary = local_client.get(f"/api/months/{mid}/summary").json()
    assert summary["income_total"] == 50000
    assert summary["expense_total"] == 350
    assert summary["food_total"] == 350

    months_list = local_client.get("/api/months").json()
    assert len(months_list) == 1
    assert months_list[0]["extra_savings"] == summary["extra_savings"]

    # Soft delete expense updates summary
    del_resp = local_client.delete(f"/api/expenses/{e3.json()['id']}")
    assert del_resp.status_code == 200
    summary_after = local_client.get(f"/api/months/{mid}/summary").json()
    assert summary_after["expense_total"] == 200

    # Update month dream_actual and jar_allocations
    bad_month_patch = local_client.patch(
        f"/api/months/{mid}",
        json={"dream_actual": -10},
    )
    assert bad_month_patch.status_code == 422

    ok_month_patch = local_client.patch(
        f"/api/months/{mid}",
        json={
            "dream_actual": 300,
            "jar_allocations": {
                "freedom": 4000,
                "education": 1000,
                "dream": 500,
                "play": 500,
                "living": 3900,
                "charity": 100,
            },
        },
    )
    assert ok_month_patch.status_code == 200
    assert ok_month_patch.json()["dream_actual"] == 300

    # Delete month soft-deletes everything
    assert local_client.delete(f"/api/months/{mid}").status_code == 200
    assert local_client.get("/api/months").json() == []
    assert local_client.get(f"/api/months/{mid}").status_code == 404


def test_create_expense_and_income_idempotency_and_double_click_guard(local_client) -> None:
    m = local_client.post("/api/months", json={"year": 2026, "month": 12}).json()
    mid = m["id"]

    # 1. With Idempotency-Key: same key returns same record, conflict on different payload
    key_exp = "req-exp-001"
    e1 = local_client.post(
        f"/api/months/{mid}/expenses",
        headers={"Idempotency-Key": key_exp},
        json={"spent_on": "2026-12-01", "category_id": "food", "title": "早餐", "amount": 28},
    )
    assert e1.status_code == 201
    e1_retry = local_client.post(
        f"/api/months/{mid}/expenses",
        headers={"Idempotency-Key": key_exp},
        json={"spent_on": "2026-12-01", "category_id": "food", "title": "早餐", "amount": 28},
    )
    assert e1_retry.status_code == 201
    assert e1_retry.json()["id"] == e1.json()["id"]

    e1_conflict = local_client.post(
        f"/api/months/{mid}/expenses",
        headers={"Idempotency-Key": key_exp},
        json={"spent_on": "2026-12-01", "category_id": "food", "title": "早餐", "amount": 99},
    )
    assert e1_conflict.status_code == 409

    # 2. Without Idempotency-Key: immediate double-click within guard window returns existing record
    e2 = local_client.post(
        f"/api/months/{mid}/expenses",
        json={"spent_on": "2026-12-02", "category_id": "food", "title": "晚餐", "amount": 125},
    )
    assert e2.status_code == 201
    e2_double = local_client.post(
        f"/api/months/{mid}/expenses",
        json={"spent_on": "2026-12-02", "category_id": "food", "title": "晚餐", "amount": 125},
    )
    assert e2_double.status_code == 201
    assert e2_double.json()["id"] == e2.json()["id"]
    assert len(local_client.get(f"/api/months/{mid}/expenses").json()) == 2

    # 3. Same for income
    i1 = local_client.post(
        f"/api/months/{mid}/incomes",
        headers={"Idempotency-Key": "req-inc-001"},
        json={"received_on": "2026-12-01", "title": "薪資", "amount": 50000},
    )
    assert i1.status_code == 201
    i1_retry = local_client.post(
        f"/api/months/{mid}/incomes",
        headers={"Idempotency-Key": "req-inc-001"},
        json={"received_on": "2026-12-01", "title": "薪資", "amount": 50000},
    )
    assert i1_retry.json()["id"] == i1.json()["id"]

    i2 = local_client.post(
        f"/api/months/{mid}/incomes",
        json={"received_on": "2026-12-02", "title": "獎金", "amount": 1000},
    )
    i2_double = local_client.post(
        f"/api/months/{mid}/incomes",
        json={"received_on": "2026-12-02", "title": "獎金", "amount": 1000},
    )
    assert i2_double.json()["id"] == i2.json()["id"]
    assert len(local_client.get(f"/api/months/{mid}/incomes").json()) == 2
