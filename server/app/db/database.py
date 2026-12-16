from __future__ import annotations

import sqlite3
from contextlib import contextmanager
from pathlib import Path
from typing import Iterator

from app.db.seed import (
    DEFAULT_CATEGORIES,
    DEFAULT_FIXED_EXPENSE_TEMPLATES,
    DEFAULT_JARS,
)

SCHEMA_SQL = """
CREATE TABLE IF NOT EXISTS jars (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    default_ratio_bp INTEGER NOT NULL CHECK(default_ratio_bp >= 0 AND default_ratio_bp <= 10000),
    actual_mode TEXT NOT NULL CHECK(actual_mode IN ('categories', 'manual')),
    sort_order INTEGER NOT NULL,
    updated_at TEXT NOT NULL,
    revision INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS categories (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL UNIQUE,
    jar_id TEXT NOT NULL REFERENCES jars(id) ON DELETE RESTRICT,
    sort_order INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_categories_jar_id ON categories(jar_id);

CREATE TABLE IF NOT EXISTS fixed_expense_templates (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    default_budget INTEGER NOT NULL CHECK(default_budget >= 0),
    sort_order INTEGER NOT NULL,
    active INTEGER NOT NULL DEFAULT 1 CHECK(active IN (0, 1)),
    updated_at TEXT NOT NULL,
    deleted_at TEXT,
    revision INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS months (
    id TEXT PRIMARY KEY,
    year INTEGER NOT NULL,
    month INTEGER NOT NULL CHECK(month >= 1 AND month <= 12),
    dream_actual INTEGER NOT NULL DEFAULT 0 CHECK(dream_actual >= 0),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    deleted_at TEXT,
    revision INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_months_year_month ON months(year, month);

CREATE TABLE IF NOT EXISTS jar_allocations (
    id TEXT PRIMARY KEY,
    month_id TEXT NOT NULL REFERENCES months(id) ON DELETE CASCADE,
    jar_id TEXT NOT NULL REFERENCES jars(id) ON DELETE RESTRICT,
    ratio_bp INTEGER NOT NULL CHECK(ratio_bp >= 0 AND ratio_bp <= 10000),
    updated_at TEXT NOT NULL,
    deleted_at TEXT,
    revision INTEGER NOT NULL DEFAULT 1
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_jar_allocations_month_jar ON jar_allocations(month_id, jar_id);
CREATE INDEX IF NOT EXISTS idx_jar_allocations_jar_id ON jar_allocations(jar_id);

CREATE TABLE IF NOT EXISTS month_fixed_expenses (
    id TEXT PRIMARY KEY,
    month_id TEXT NOT NULL REFERENCES months(id) ON DELETE CASCADE,
    template_id TEXT REFERENCES fixed_expense_templates(id) ON DELETE SET NULL,
    name TEXT NOT NULL,
    budget_amount INTEGER NOT NULL CHECK(budget_amount >= 0),
    actual_amount INTEGER NOT NULL CHECK(actual_amount >= 0),
    sort_order INTEGER NOT NULL,
    updated_at TEXT NOT NULL,
    deleted_at TEXT,
    revision INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_month_fixed_expenses_month_id ON month_fixed_expenses(month_id);
CREATE INDEX IF NOT EXISTS idx_month_fixed_expenses_template_id ON month_fixed_expenses(template_id);

CREATE TABLE IF NOT EXISTS expense_entries (
    id TEXT PRIMARY KEY,
    month_id TEXT NOT NULL REFERENCES months(id) ON DELETE CASCADE,
    spent_on TEXT NOT NULL,
    category_id TEXT NOT NULL REFERENCES categories(id) ON DELETE RESTRICT,
    title TEXT NOT NULL,
    amount INTEGER NOT NULL CHECK(amount > 0),
    sort_order INTEGER NOT NULL,
    updated_at TEXT NOT NULL,
    deleted_at TEXT,
    revision INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_expense_entries_month_spent_on ON expense_entries(month_id, spent_on);
CREATE INDEX IF NOT EXISTS idx_expense_entries_category_id ON expense_entries(category_id);

CREATE TABLE IF NOT EXISTS income_entries (
    id TEXT PRIMARY KEY,
    month_id TEXT NOT NULL REFERENCES months(id) ON DELETE CASCADE,
    received_on TEXT NOT NULL,
    title TEXT NOT NULL,
    amount INTEGER NOT NULL CHECK(amount > 0),
    sort_order INTEGER NOT NULL,
    updated_at TEXT NOT NULL,
    deleted_at TEXT,
    revision INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_income_entries_month_received_on ON income_entries(month_id, received_on);

CREATE TABLE IF NOT EXISTS sync_cache (
    sync_id TEXT PRIMARY KEY,
    device_id TEXT NOT NULL,
    response_json TEXT NOT NULL,
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS api_idempotency (
    idempotency_key TEXT PRIMARY KEY,
    endpoint TEXT NOT NULL,
    request_hash TEXT NOT NULL,
    response_json TEXT NOT NULL,
    created_at TEXT NOT NULL
);
"""


class Database:
    """Thread-safe SQLite helper managing schema initialization and seed data."""

    def __init__(self, db_path: Path) -> None:
        self.db_path = db_path
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self.init_schema_and_seed()

    def connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(
            str(self.db_path),
            timeout=15.0,
            check_same_thread=False,
            isolation_level=None,
        )
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA foreign_keys = ON;")
        conn.execute("PRAGMA journal_mode = WAL;")
        return conn

    @contextmanager
    def transaction(self) -> Iterator[sqlite3.Connection]:
        conn = self.connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            yield conn
            conn.execute("COMMIT;")
        except Exception:
            if conn.in_transaction:
                conn.execute("ROLLBACK;")
            raise
        finally:
            conn.close()

    @contextmanager
    def readonly(self) -> Iterator[sqlite3.Connection]:
        conn = self.connect()
        try:
            yield conn
        finally:
            conn.close()

    def init_schema_and_seed(self) -> None:
        conn = self.connect()
        try:
            conn.executescript(SCHEMA_SQL)
            conn.execute("BEGIN IMMEDIATE;")
            existing_jars = conn.execute("SELECT COUNT(*) FROM jars").fetchone()[0]
            if existing_jars == 0:
                conn.executemany(
                    """
                    INSERT INTO jars (id, name, default_ratio_bp, actual_mode, sort_order, updated_at, revision)
                    VALUES (:id, :name, :default_ratio_bp, :actual_mode, :sort_order, :updated_at, :revision)
                    """,
                    DEFAULT_JARS,
                )

            existing_cats = conn.execute("SELECT COUNT(*) FROM categories").fetchone()[0]
            if existing_cats == 0:
                conn.executemany(
                    """
                    INSERT INTO categories (id, name, jar_id, sort_order)
                    VALUES (:id, :name, :jar_id, :sort_order)
                    """,
                    DEFAULT_CATEGORIES,
                )

            existing_tpls = conn.execute(
                "SELECT COUNT(*) FROM fixed_expense_templates"
            ).fetchone()[0]
            if existing_tpls == 0:
                conn.executemany(
                    """
                    INSERT INTO fixed_expense_templates (
                        id, name, default_budget, sort_order, active, updated_at, deleted_at, revision
                    )
                    VALUES (
                        :id, :name, :default_budget, :sort_order, :active, :updated_at, :deleted_at, :revision
                    )
                    """,
                    DEFAULT_FIXED_EXPENSE_TEMPLATES,
                )
            conn.execute("COMMIT;")
        except Exception:
            if conn.in_transaction:
                conn.execute("ROLLBACK;")
            raise
        finally:
            conn.close()
