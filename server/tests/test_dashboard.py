from __future__ import annotations

from datetime import date

import pytest

from app.domain.dashboard import calculate_savings_rate
from app.services import ledger_service


def _create_month(client, year: int, month: int) -> str:
    res = client.post("/api/months", json={"year": year, "month": month})
    assert res.status_code in (200, 201), res.text
    return res.json()["id"]


def test_monthly_trends_default_12_months_and_partial_flag(local_client, monkeypatch):
    # TC-DASH-API-01 & TC-DASH-API-06
    monkeypatch.setattr(ledger_service, "today_taipei", lambda: date(2026, 12, 15))
    res = local_client.get("/api/dashboard/monthly-trends")
    assert res.status_code == 200
    body = res.json()
    assert body["currency"] == "TWD"
    assert body["start_month"] == "2026-01"
    assert body["end_month"] == "2026-12"
    assert len(body["months"]) == 12
    assert [m["month"] for m in body["months"][:2]] == ["2026-01", "2026-02"]
    assert body["months"][-1]["month"] == "2026-12"
    assert all(m["is_partial"] is False for m in body["months"][:-1])
    assert body["months"][-1]["is_partial"] is True
    assert len(body["categories"]) == 9
    assert body["categories"][0]["id"] == "food"


def test_monthly_trends_mixed_months_expense_formula_and_soft_delete(
    local_client, monkeypatch
):
    # TC-DASH-API-02, TC-DASH-API-03, TC-DASH-API-04, TC-DASH-API-07
    monkeypatch.setattr(ledger_service, "today_taipei", lambda: date(2026, 12, 15))

    # 2026-09: income=43,700, daily=28,000 (incl. investment=3,000), fixed budget=5,000 actual=4,000
    # total_expense = 28,000 + 4,000 = 32,000, balance = 11,700, savings_rate = 26.8
    m_sep = _create_month(local_client, 2026, 9)
    local_client.post(
        f"/api/months/{m_sep}/incomes",
        json={"received_on": "2026-09-05", "title": "薪資", "amount": 43700},
    )
    del_inc = local_client.post(
        f"/api/months/{m_sep}/incomes",
        json={"received_on": "2026-09-06", "title": "誤記收入", "amount": 9999},
    ).json()
    local_client.delete(f"/api/incomes/{del_inc['id']}")

    local_client.post(
        f"/api/months/{m_sep}/expenses",
        json={"spent_on": "2026-09-10", "category_id": "food", "title": "餐費", "amount": 25000},
    )
    local_client.post(
        f"/api/months/{m_sep}/expenses",
        json={"spent_on": "2026-09-12", "category_id": "investment", "title": "技術書", "amount": 3000},
    )
    del_exp = local_client.post(
        f"/api/months/{m_sep}/expenses",
        json={"spent_on": "2026-09-13", "category_id": "shopping", "title": "誤記支出", "amount": 5555},
    ).json()
    local_client.delete(f"/api/expenses/{del_exp['id']}")

    fixed_list = local_client.get(f"/api/months/{m_sep}/fixed-expenses").json()
    filial = next(f for f in fixed_list if f["name"] == "孝親費")
    local_client.patch(
        f"/api/fixed-expenses/{filial['id']}",
        json={"budget_amount": 5000, "actual_amount": 4000},
    )
    del_fx = local_client.post(
        f"/api/months/{m_sep}/fixed-expenses",
        json={"name": "誤記固定", "budget_amount": 2000, "actual_amount": 2000},
    ).json()
    local_client.delete(f"/api/fixed-expenses/{del_fx['id']}")

    # 2026-10: created month with zero transactions (clear copied fixed expense to 0)
    m_oct = _create_month(local_client, 2026, 10)
    for fx in local_client.get(f"/api/months/{m_oct}/fixed-expenses").json():
        local_client.patch(
            f"/api/fixed-expenses/{fx['id']}",
            json={"budget_amount": 0, "actual_amount": 0},
        )

    # 2026-11: NOT created at all -> has_month=False, nulls

    res = local_client.get(
        "/api/dashboard/monthly-trends?start_month=2026-09&end_month=2026-11"
    )
    assert res.status_code == 200
    months = res.json()["months"]
    assert len(months) == 3

    sep, oct_, nov = months
    assert sep["has_month"] is True
    assert sep["is_partial"] is False
    assert sep["income"] == 43700
    assert sep["daily_expense"] == 28000
    assert sep["fixed_budget"] == 5000
    assert sep["fixed_actual"] == 4000
    assert sep["total_expense"] == 32000
    assert sep["balance"] == 11700
    assert sep["savings_rate"] == 26.8
    assert sep["category_totals"]["investment"] == 3000
    assert sep["category_totals"]["food"] == 25000
    assert sep["category_totals"]["shopping"] == 0
    assert sum(sep["category_totals"].values()) == sep["daily_expense"]

    assert oct_["has_month"] is True
    assert oct_["income"] == 0
    assert oct_["daily_expense"] == 0
    assert oct_["fixed_actual"] == 0
    assert oct_["total_expense"] == 0
    assert oct_["balance"] == 0
    assert oct_["savings_rate"] is None
    assert sum(oct_["category_totals"].values()) == 0

    assert nov["has_month"] is False
    assert nov["month_id"] is None
    assert nov["income"] is None
    assert nov["total_expense"] is None
    assert nov["balance"] is None
    assert nov["savings_rate"] is None
    assert nov["category_totals"] is None


def test_savings_rate_boundaries_and_half_up(local_client, monkeypatch):
    # TC-DASH-API-04 (ROUND_HALF_UP) & TC-DASH-API-05 (negative & zero income)
    assert calculate_savings_rate(0, 500) is None
    assert calculate_savings_rate(1000, 1100) == -10.0
    # 5 / 2000 * 100 = 0.25 -> ROUND_HALF_UP = 0.3 (not banker's 0.2)
    assert calculate_savings_rate(2000, 1995) == 0.3
    # 43700 - 32000 = 11700 -> 26.7734... -> 26.8
    assert calculate_savings_rate(43700, 32000) == 26.8

    monkeypatch.setattr(ledger_service, "today_taipei", lambda: date(2026, 12, 15))
    m_dec = _create_month(local_client, 2026, 12)
    for fx in local_client.get(f"/api/months/{m_dec}/fixed-expenses").json():
        local_client.patch(
            f"/api/fixed-expenses/{fx['id']}",
            json={"budget_amount": 0, "actual_amount": 0},
        )
    local_client.post(
        f"/api/months/{m_dec}/incomes",
        json={"received_on": "2026-12-01", "title": "收入", "amount": 1000},
    )
    local_client.post(
        f"/api/months/{m_dec}/expenses",
        json={"spent_on": "2026-12-02", "category_id": "food", "title": "超支", "amount": 1100},
    )
    res = local_client.get(
        "/api/dashboard/monthly-trends?start_month=2026-12&end_month=2027-01"
    )
    assert res.status_code == 200
    dec, jan = res.json()["months"]
    assert dec["savings_rate"] == -10.0
    assert dec["is_partial"] is True
    assert jan["is_partial"] is True
    assert jan["has_month"] is False


@pytest.mark.parametrize(
    "query",
    [
        "start_month=2026-12&end_month=2026-01",
        "start_month=2026-13&end_month=2026-12",
        "start_month=2026-00&end_month=2026-01",
        "start_month=2026/01&end_month=2026-02",
        "start_month=invalid",
    ],
)
def test_monthly_trends_rejects_invalid_query_params(local_client, query):
    # TC-DASH-API-08
    res = local_client.get(f"/api/dashboard/monthly-trends?{query}")
    assert res.status_code == 422
    assert "error" in res.json()


def test_daily_expenses_historical_leap_and_current_month(local_client, monkeypatch):
    # TC-DASH-DAY-01, TC-DASH-DAY-02, TC-DASH-DAY-03, TC-DASH-DAY-04
    monkeypatch.setattr(ledger_service, "today_taipei", lambda: date(2026, 12, 15))

    # Non-leap Feb 2026 -> 28 days
    m_feb26 = _create_month(local_client, 2026, 2)
    feb26 = local_client.get(f"/api/months/{m_feb26}/daily-expenses").json()
    assert len(feb26["days"]) == 28
    assert feb26["is_partial"] is False
    assert feb26["cutoff_date"] == "2026-02-28"
    assert feb26["daily_expense_total"] == 0

    # Leap Feb 2024 -> 29 days
    m_feb24 = _create_month(local_client, 2024, 2)
    feb24 = local_client.get(f"/api/months/{m_feb24}/daily-expenses").json()
    assert len(feb24["days"]) == 29
    assert feb24["cutoff_date"] == "2024-02-29"

    # Current month 2026-12 -> truncated to 2026-12-15
    m_dec = _create_month(local_client, 2026, 12)
    local_client.post(
        f"/api/months/{m_dec}/expenses",
        json={"spent_on": "2026-12-01", "category_id": "food", "title": "早餐", "amount": 100},
    )
    local_client.post(
        f"/api/months/{m_dec}/expenses",
        json={"spent_on": "2026-12-01", "category_id": "food", "title": "午餐", "amount": 400},
    )
    local_client.post(
        f"/api/months/{m_dec}/expenses",
        json={"spent_on": "2026-12-03", "category_id": "transport", "title": "捷運", "amount": 80},
    )
    del_exp = local_client.post(
        f"/api/months/{m_dec}/expenses",
        json={"spent_on": "2026-12-04", "category_id": "shopping", "title": "誤記", "amount": 999},
    ).json()
    local_client.delete(f"/api/expenses/{del_exp['id']}")

    dec = local_client.get(f"/api/months/{m_dec}/daily-expenses").json()
    summary = local_client.get(f"/api/months/{m_dec}/summary").json()

    assert dec["is_partial"] is True
    assert dec["cutoff_date"] == "2026-12-15"
    assert len(dec["days"]) == 15
    assert dec["days"][0] == {"date": "2026-12-01", "amount": 500}
    assert dec["days"][1] == {"date": "2026-12-02", "amount": 0}
    assert dec["days"][2] == {"date": "2026-12-03", "amount": 80}
    assert dec["days"][3] == {"date": "2026-12-04", "amount": 0}
    assert dec["daily_expense_total"] == sum(d["amount"] for d in dec["days"])
    assert dec["daily_expense_total"] == summary["expense_total"]

    # Future month -> empty days list
    m_fut = _create_month(local_client, 2027, 1)
    fut = local_client.get(f"/api/months/{m_fut}/daily-expenses").json()
    assert fut["is_partial"] is True
    assert fut["cutoff_date"] is None
    assert fut["days"] == []
    assert fut["daily_expense_total"] == 0


def test_dashboard_endpoints_404_and_lan_auth(local_client, remote_client, pairing_token):
    # TC-DASH-API-09 & TC-DASH-DAY-05
    assert local_client.get("/api/months/nonexistent-id/daily-expenses").status_code == 404

    m_id = _create_month(local_client, 2026, 8)

    assert remote_client.get("/api/dashboard/monthly-trends").status_code == 401
    assert (
        remote_client.get(
            "/api/dashboard/monthly-trends", headers={"X-Ledger-Token": "000000"}
        ).status_code
        == 401
    )
    assert (
        remote_client.get(
            "/api/dashboard/monthly-trends", headers={"X-Ledger-Token": pairing_token}
        ).status_code
        == 200
    )

    assert remote_client.get(f"/api/months/{m_id}/daily-expenses").status_code == 401
    assert (
        remote_client.get(
            f"/api/months/{m_id}/daily-expenses",
            headers={"X-Ledger-Token": pairing_token},
        ).status_code
        == 200
    )
