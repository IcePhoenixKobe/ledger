from __future__ import annotations

import json
from pathlib import Path

import pytest

from app.domain.summary import (
    CategoryMetaInput,
    ExpenseInput,
    FixedExpenseInput,
    IncomeInput,
    JarAllocationInput,
    JarMetaInput,
    MonthlySummaryInput,
    calculate_monthly_summary,
)

VECTORS_PATH = (
    Path(__file__).resolve().parents[2]
    / "shared"
    / "test_vectors"
    / "monthly_summary_cases.json"
)


def _load_vectors() -> dict:
    return json.loads(VECTORS_PATH.read_text(encoding="utf-8"))


VECTORS = _load_vectors()
JAR_META = [JarMetaInput(**j) for j in VECTORS["jars"]]
CAT_META = [CategoryMetaInput(**c) for c in VECTORS["categories"]]


@pytest.mark.parametrize("case", VECTORS["cases"], ids=lambda c: c["name"])
def test_shared_monthly_summary_vectors(case: dict) -> None:
    inp = case["input"]
    exp = case["expected"]

    result = calculate_monthly_summary(
        MonthlySummaryInput(
            year=inp["year"],
            month=inp["month"],
            dream_actual=inp["dream_actual"],
            jars=JAR_META,
            categories=CAT_META,
            jar_allocations=[JarAllocationInput(**a) for a in inp["jar_allocations"]],
            fixed_expenses=[
                FixedExpenseInput(
                    id=f"fx-{idx}",
                    name=fe["name"],
                    budget_amount=fe["budget_amount"],
                    actual_amount=fe["actual_amount"],
                    sort_order=fe["sort_order"],
                    deleted=fe.get("deleted", False),
                )
                for idx, fe in enumerate(inp["fixed_expenses"])
            ],
            incomes=[
                IncomeInput(amount=i["amount"], deleted=i.get("deleted", False))
                for i in inp["incomes"]
            ],
            expenses=[
                ExpenseInput(
                    category_id=e["category_id"],
                    amount=e["amount"],
                    deleted=e.get("deleted", False),
                )
                for e in inp["expenses"]
            ],
        )
    )

    for key in (
        "income_total",
        "fixed_budget_total",
        "fixed_actual_total",
        "fixed_balance_total",
        "allocatable",
        "floor_thousand",
        "remainder",
        "jar_balance_total",
        "total_remainder",
        "extra_savings",
        "expense_total",
        "days_in_month",
        "food_total",
        "daily_meal_avg",
        "per_meal_avg",
    ):
        assert result[key] == exp[key], f"{case['name']} mismatch on {key}"

    actual_jars = [
        {
            "jar_id": j["jar_id"],
            "ratio_bp": j["ratio_bp"],
            "allocated": j["allocated"],
            "actual": j["actual"],
            "balance": j["balance"],
        }
        for j in result["jars"]
    ]
    assert actual_jars == exp["jars"]

    actual_cat_map = {c["category_id"]: c["total"] for c in result["category_totals"]}
    assert actual_cat_map == exp["category_totals"]


def test_half_up_rounding_boundary() -> None:
    # 30 days, food = 45 -> daily = 1.5, per_meal = 0.5
    # food = 30 -> daily = 1.0; food = 315 -> 315/30 = 10.5, /3 = 3.5
    # food = 75 in 30 days -> 75/30 = 2.5 (ROUND_HALF_UP -> 2.5);
    # test exact .x5 tie: 30 days, food = 30 * 2.05? use integers:
    # 20 days? Month always 28..31. With 28 days: 7 / 28 = 0.25 -> HALF_UP = "0.3" (banker's would give "0.2")
    result = calculate_monthly_summary(
        MonthlySummaryInput(
            year=2026,
            month=2,
            dream_actual=0,
            jars=JAR_META,
            categories=CAT_META,
            jar_allocations=[
                JarAllocationInput("freedom", 5000),
                JarAllocationInput("education", 500),
                JarAllocationInput("dream", 300),
                JarAllocationInput("play", 200),
                JarAllocationInput("living", 3900),
                JarAllocationInput("charity", 100),
            ],
            fixed_expenses=[],
            incomes=[],
            expenses=[ExpenseInput(category_id="food", amount=7)],
        )
    )
    assert result["daily_meal_avg"] == "0.3"


def test_rejects_invalid_ratio_sum_and_negative_dream() -> None:
    bad_allocs = [
        JarAllocationInput("freedom", 5000),
        JarAllocationInput("education", 500),
        JarAllocationInput("dream", 300),
        JarAllocationInput("play", 200),
        JarAllocationInput("living", 3900),
        JarAllocationInput("charity", 99),
    ]
    with pytest.raises(ValueError):
        calculate_monthly_summary(
            MonthlySummaryInput(
                year=2026,
                month=4,
                dream_actual=0,
                jars=JAR_META,
                categories=CAT_META,
                jar_allocations=bad_allocs,
                fixed_expenses=[],
                incomes=[],
                expenses=[],
            )
        )

    with pytest.raises(ValueError):
        calculate_monthly_summary(
            MonthlySummaryInput(
                year=2026,
                month=4,
                dream_actual=-1,
                jars=JAR_META,
                categories=CAT_META,
                jar_allocations=[
                    JarAllocationInput("freedom", 5000),
                    JarAllocationInput("education", 500),
                    JarAllocationInput("dream", 300),
                    JarAllocationInput("play", 200),
                    JarAllocationInput("living", 3900),
                    JarAllocationInput("charity", 100),
                ],
                fixed_expenses=[],
                incomes=[],
                expenses=[],
            )
        )
