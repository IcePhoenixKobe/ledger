from __future__ import annotations

import uuid
from datetime import date, datetime, timezone


def now_utc_iso() -> str:
    """Return current UTC timestamp formatted as YYYY-MM-DDTHH:MM:SS.sssZ."""
    now = datetime.now(timezone.utc)
    ms = now.microsecond // 1000
    return f"{now.strftime('%Y-%m-%dT%H:%M:%S')}.{ms:03d}Z"


def format_utc_iso(dt: datetime) -> str:
    """Format a datetime (naive assumed UTC or tz-aware) as millisecond UTC ISO-8601."""
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    else:
        dt = dt.astimezone(timezone.utc)
    ms = dt.microsecond // 1000
    return f"{dt.strftime('%Y-%m-%dT%H:%M:%S')}.{ms:03d}Z"


def parse_utc_iso(value: str) -> datetime:
    """Parse an ISO-8601 timestamp string into a UTC-aware datetime."""
    if not isinstance(value, str) or not value.strip():
        raise ValueError("Invalid ISO-8601 timestamp")
    normalized = value.strip()
    if normalized.endswith("Z"):
        normalized = normalized[:-1] + "+00:00"
    dt = datetime.fromisoformat(normalized)
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc)


def new_uuid() -> str:
    return str(uuid.uuid4())


def today_local() -> date:
    return datetime.now().date()


def is_date_in_year_month(date_str: str, year: int, month: int) -> bool:
    try:
        parsed = date.fromisoformat(date_str.strip())
    except (ValueError, AttributeError):
        return False
    return parsed.year == year and parsed.month == month


def previous_year_month(year: int, month: int) -> tuple[int, int]:
    if month == 1:
        return year - 1, 12
    return year, month - 1
