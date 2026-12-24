from __future__ import annotations

import calendar
import re
from collections.abc import Iterable
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal, ROUND_HALF_UP, localcontext

TAIPEI_TZ = timezone(timedelta(hours=8), name="Asia/Taipei")
YEAR_MONTH_RE = re.compile(r"^(\d{4})-(0[1-9]|1[0-2])$")
MAX_RANGE_MONTHS = 120


def today_taipei() -> date:
    """Return today's calendar date in Asia/Taipei (UTC+8)."""
    return datetime.now(TAIPEI_TZ).date()


def format_year_month(year: int, month: int) -> str:
    return f"{year:04d}-{month:02d}"


def parse_year_month(value: str, field_name: str = "month") -> tuple[int, int]:
    raw = (value or "").strip()
    match = YEAR_MONTH_RE.match(raw)
    if not match:
        raise ValueError(f"{field_name} 格式必須為 YYYY-MM（例如 2026-12），收到：{value}")
    year = int(match.group(1))
    month = int(match.group(2))
    if not (1900 <= year <= 2100):
        raise ValueError(f"{field_name} 年份必須介於 1900 到 2100 之間：{year}")
    return year, month


def shift_year_month(year: int, month: int, delta: int) -> tuple[int, int]:
    total = year * 12 + (month - 1) + delta
    return total // 12, (total % 12) + 1


def resolve_month_range(
    start_month: str | None,
    end_month: str | None,
    today: date,
) -> list[tuple[int, int]]:
    """Resolve optional YYYY-MM bounds into an ordered list of (year, month) tuples."""
    if end_month is not None and end_month.strip():
        end_ym = parse_year_month(end_month, "end_month")
    else:
        end_ym = (today.year, today.month)

    if start_month is not None and start_month.strip():
        start_ym = parse_year_month(start_month, "start_month")
    else:
        start_ym = shift_year_month(end_ym[0], end_ym[1], -11)

    if start_ym > end_ym:
        raise ValueError(
            f"start_month（{format_year_month(*start_ym)}）不可晚於 end_month（{format_year_month(*end_ym)}）"
        )

    span = (end_ym[0] * 12 + end_ym[1]) - (start_ym[0] * 12 + start_ym[1]) + 1
    if span > MAX_RANGE_MONTHS:
        raise ValueError(f"查詢月份區間不可超過 {MAX_RANGE_MONTHS} 個月")

    return [shift_year_month(start_ym[0], start_ym[1], offset) for offset in range(span)]


def calculate_savings_rate(income: int, total_expense: int) -> float | None:
    """Compute savings rate (%) rounded HALF_UP to 1 decimal place; None when income == 0."""
    if income == 0:
        return None
    with localcontext() as ctx:
        ctx.prec = 34
        surplus = Decimal(income - total_expense)
        rate = (surplus / Decimal(income)) * Decimal(100)
        rounded = rate.quantize(Decimal("0.1"), rounding=ROUND_HALF_UP)
        return float(rounded)


def build_daily_expenses_series(
    year: int,
    month: int,
    totals_by_date: Iterable[tuple[str, int]],
    today: date,
) -> dict:
    """Fill daily expenses with zeros for past/elapsed days and omit future days in Asia/Taipei."""
    days_in_month = calendar.monthrange(year, month)[1]
    target_ym = (year, month)
    today_ym = (today.year, today.month)

    if target_ym < today_ym:
        is_partial = False
        cutoff_day = days_in_month
        cutoff_date: str | None = f"{year:04d}-{month:02d}-{days_in_month:02d}"
    elif target_ym == today_ym:
        is_partial = True
        cutoff_day = min(today.day, days_in_month)
        cutoff_date = today.isoformat()
    else:
        is_partial = True
        cutoff_day = 0
        cutoff_date = None

    amount_map: dict[str, int] = {}
    for date_str, amount in totals_by_date:
        amount_map[date_str] = amount_map.get(date_str, 0) + int(amount)

    days: list[dict] = []
    running_total = 0
    for day in range(1, cutoff_day + 1):
        d_str = f"{year:04d}-{month:02d}-{day:02d}"
        amt = amount_map.get(d_str, 0)
        running_total += amt
        days.append({"date": d_str, "amount": amt})

    return {
        "year": year,
        "month": month,
        "is_partial": is_partial,
        "cutoff_date": cutoff_date,
        "daily_expense_total": running_total,
        "days": days,
    }
