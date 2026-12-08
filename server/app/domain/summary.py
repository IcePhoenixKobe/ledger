from __future__ import annotations

import calendar
import math
from dataclasses import dataclass
from decimal import Decimal, ROUND_HALF_UP, localcontext
from typing import Iterable

TOTAL_BASIS_POINTS = 10_000
THOUSAND = 1_000


@dataclass(frozen=True)
class JarMetaInput:
    id: str
    name: str
    actual_mode: str
    sort_order: int


@dataclass(frozen=True)
class CategoryMetaInput:
    id: str
    name: str
    jar_id: str
    sort_order: int


@dataclass(frozen=True)
class JarAllocationInput:
    jar_id: str
    ratio_bp: int


@dataclass(frozen=True)
class FixedExpenseInput:
    id: str
    name: str
    budget_amount: int
    actual_amount: int
    sort_order: int
    deleted: bool = False


@dataclass(frozen=True)
class IncomeInput:
    amount: int
    deleted: bool = False


@dataclass(frozen=True)
class ExpenseInput:
    category_id: str
    amount: int
    deleted: bool = False


@dataclass(frozen=True)
class MonthlySummaryInput:
    year: int
    month: int
    dream_actual: int
    jars: Iterable[JarMetaInput]
    categories: Iterable[CategoryMetaInput]
    jar_allocations: Iterable[JarAllocationInput]
    fixed_expenses: Iterable[FixedExpenseInput]
    incomes: Iterable[IncomeInput]
    expenses: Iterable[ExpenseInput]


def _trunc_div(numerator: int, denominator: int) -> int:
    """Exact integer division truncating toward zero (matches Kotlin/Java /)."""
    if denominator == 0:
        raise ZeroDivisionError("division by zero")
    sign = -1 if (numerator < 0) ^ (denominator < 0) else 1
    return sign * (abs(numerator) // abs(denominator))


def calculate_monthly_summary(data: MonthlySummaryInput) -> dict:
    """Pure-function 12-step monthly summary calculator matching spec Sections 4.4 and 4.5."""
    if not (1 <= data.month <= 12):
        raise ValueError("月份必須在 1 到 12 之間")
    if data.dream_actual < 0:
        raise ValueError("夢想基金實際花費不可為負數")

    jars = sorted(data.jars, key=lambda j: j.sort_order)
    categories = sorted(data.categories, key=lambda c: c.sort_order)

    ratio_by_jar = {alloc.jar_id: alloc.ratio_bp for alloc in data.jar_allocations}
    for jar in jars:
        ratio = ratio_by_jar.get(jar.id, 0)
        if not (0 <= ratio <= TOTAL_BASIS_POINTS):
            raise ValueError(f"罐子比例必須介於 0 到 10,000 基點之間: {jar.id}={ratio}")
    ratio_sum = sum(ratio_by_jar.get(jar.id, 0) for jar in jars)
    if ratio_sum != TOTAL_BASIS_POINTS:
        raise ValueError(
            f"六個罐子比例總和必須為 10,000 基點 (100%)，目前為 {ratio_sum}"
        )

    # 1. 收入合計
    income_total = sum(inc.amount for inc in data.incomes if not inc.deleted)

    # 2-4. 固定支出預計合計、實際合計、結餘合計
    active_fixed = sorted(
        (fe for fe in data.fixed_expenses if not fe.deleted),
        key=lambda fe: (fe.sort_order, fe.name),
    )
    fixed_expense_items = [
        {
            "id": fe.id,
            "name": fe.name,
            "budget_amount": fe.budget_amount,
            "actual_amount": fe.actual_amount,
            "balance": fe.budget_amount - fe.actual_amount,
            "sort_order": fe.sort_order,
        }
        for fe in active_fixed
    ]
    fixed_budget_total = sum(item["budget_amount"] for item in fixed_expense_items)
    fixed_actual_total = sum(item["actual_amount"] for item in fixed_expense_items)
    fixed_balance_total = sum(item["balance"] for item in fixed_expense_items)

    # 5. 可分配金額 = 收入合計 - 固定支出預計合計
    allocatable = income_total - fixed_budget_total

    # 6. 千元取整：朝負無窮方向取整到 1,000 的倍數
    floor_thousand = math.floor(allocatable / THOUSAND) * THOUSAND

    # 7. 千元零頭
    remainder = allocatable - floor_thousand

    # 類別與罐子日常支出統計
    category_sum_map: dict[str, int] = {}
    for exp in data.expenses:
        if not exp.deleted:
            category_sum_map[exp.category_id] = (
                category_sum_map.get(exp.category_id, 0) + exp.amount
            )

    category_totals = [
        {
            "category_id": cat.id,
            "name": cat.name,
            "jar_id": cat.jar_id,
            "total": category_sum_map.get(cat.id, 0),
            "sort_order": cat.sort_order,
        }
        for cat in categories
    ]
    expense_total = sum(item["total"] for item in category_totals)

    jar_category_sum_map: dict[str, int] = {}
    for item in category_totals:
        jar_id = item["jar_id"]
        jar_category_sum_map[jar_id] = jar_category_sum_map.get(jar_id, 0) + item["total"]

    # 8-10. 六罐分配額、實際花費、結餘
    jar_summaries = []
    for jar in jars:
        ratio_bp = ratio_by_jar.get(jar.id, 0)
        allocated = _trunc_div(floor_thousand * ratio_bp, TOTAL_BASIS_POINTS)
        if jar.actual_mode == "manual":
            actual = data.dream_actual
        else:
            actual = jar_category_sum_map.get(jar.id, 0)
        balance = allocated - actual
        jar_summaries.append(
            {
                "jar_id": jar.id,
                "name": jar.name,
                "actual_mode": jar.actual_mode,
                "ratio_bp": ratio_bp,
                "allocated": allocated,
                "actual": actual,
                "balance": balance,
                "sort_order": jar.sort_order,
            }
        )

    jar_balance_total = sum(item["balance"] for item in jar_summaries)

    # 11. 總餘 = 千元零頭 + 六個罐子結餘的加總
    total_remainder = remainder + jar_balance_total

    # 12. 多存 = 固定支出結餘合計 + 總餘
    extra_savings = fixed_balance_total + total_remainder

    # 4.5 三餐每日平均與每餐平均（ROUND_HALF_UP 至小數第一位，DECIMAL128 精度 34 位）
    days_in_month = calendar.monthrange(data.year, data.month)[1]
    food_total = category_sum_map.get("food", 0)
    if food_total == 0:
        daily_meal_avg = "0.0"
        per_meal_avg = "0.0"
    else:
        with localcontext() as ctx:
            ctx.prec = 34
            food_dec = Decimal(food_total)
            days_dec = Decimal(days_in_month)
            daily_exact = food_dec / days_dec
            daily_meal_avg = str(
                daily_exact.quantize(Decimal("0.1"), rounding=ROUND_HALF_UP)
            )
            per_meal_avg = str(
                (daily_exact / Decimal(3)).quantize(
                    Decimal("0.1"), rounding=ROUND_HALF_UP
                )
            )

    return {
        "year": data.year,
        "month": data.month,
        "dream_actual": data.dream_actual,
        "income_total": income_total,
        "fixed_expenses": fixed_expense_items,
        "fixed_budget_total": fixed_budget_total,
        "fixed_actual_total": fixed_actual_total,
        "fixed_balance_total": fixed_balance_total,
        "allocatable": allocatable,
        "floor_thousand": floor_thousand,
        "remainder": remainder,
        "jars": jar_summaries,
        "jar_balance_total": jar_balance_total,
        "total_remainder": total_remainder,
        "extra_savings": extra_savings,
        "expense_total": expense_total,
        "category_totals": category_totals,
        "days_in_month": days_in_month,
        "food_total": food_total,
        "daily_meal_avg": daily_meal_avg,
        "per_meal_avg": per_meal_avg,
    }
