from __future__ import annotations

import json
import sqlite3
from datetime import datetime, timedelta, timezone

from app.db.database import Database
from app.db.seed import SEED_UPDATED_AT
from app.domain.time_utils import format_utc_iso, parse_utc_iso
from app.errors import ApiError
from app.schemas import SyncRequest

MAX_CLOCK_SKEW_MS = 300_000  # 5 minutes


def _is_incoming_newer(
    inc_updated_at: str,
    inc_revision: int,
    cur_updated_at: str,
    cur_revision: int,
) -> bool:
    inc_dt = parse_utc_iso(inc_updated_at)
    cur_dt = parse_utc_iso(cur_updated_at)
    if inc_dt != cur_dt:
        return inc_dt > cur_dt
    return inc_revision > cur_revision


def _is_seed_timestamp(updated_at: str) -> bool:
    return parse_utc_iso(updated_at) <= parse_utc_iso(SEED_UPDATED_AT)


class SyncService:
    def __init__(self, db: Database) -> None:
        self.db = db

    def process_sync(self, req: SyncRequest) -> dict:
        # 1. Idempotency check
        with self.db.readonly() as conn:
            cached = conn.execute(
                "SELECT response_json FROM sync_cache WHERE sync_id = ? LIMIT 1",
                (req.sync_id,),
            ).fetchone()
            if cached is not None:
                return json.loads(cached["response_json"])

        # 2. Clock skew check (5 minutes = 300,000 ms)
        try:
            client_dt = parse_utc_iso(req.client_time)
        except ValueError as exc:
            raise ApiError(422, f"client_time 格式無效：{req.client_time}") from exc

        server_dt = datetime.now(timezone.utc)
        clock_skew_ms = int((server_dt - client_dt).total_seconds() * 1000)
        if abs(clock_skew_ms) > MAX_CLOCK_SKEW_MS:
            raise ApiError(
                409,
                "雙端系統時間誤差超過 5 分鐘，請先校正手機或電腦時間",
            )

        server_now = format_utc_iso(server_dt)

        safe_since: str | None = None
        if req.last_synced_at and req.last_synced_at.strip():
            try:
                last_dt = parse_utc_iso(req.last_synced_at)
                safe_since = format_utc_iso(last_dt - timedelta(minutes=10))
            except ValueError:
                safe_since = None

        touched: dict[str, set[str]] = {
            "jars": set(),
            "fixed_expense_templates": set(),
            "months": set(),
            "jar_allocations": set(),
            "month_fixed_expenses": set(),
            "expense_entries": set(),
            "income_entries": set(),
        }

        with self.db.transaction() as conn:
            # Re-check idempotency inside write transaction against concurrent retries
            cached_tx = conn.execute(
                "SELECT response_json FROM sync_cache WHERE sync_id = ? LIMIT 1",
                (req.sync_id,),
            ).fetchone()
            if cached_tx is not None:
                return json.loads(cached_tx["response_json"])

            # 3. Master data: jars (client wins unconditionally when client modified or server is seed)
            self._merge_jars(conn, req.changes.jars, server_now, touched["jars"])

            # 4. Master data: fixed_expense_templates (client wins unconditionally when client modified or server is seed)
            self._merge_templates(
                conn,
                req.changes.fixed_expense_templates,
                server_now,
                touched["fixed_expense_templates"],
            )

            # 5. LWW: months
            client_month_ids = {m.id for m in req.changes.months}
            self._merge_months_lww(
                conn, req.changes.months, touched["months"]
            )

            # 6. LWW: jar_allocations
            self._merge_jar_allocations_lww(
                conn, req.changes.jar_allocations, touched["jar_allocations"]
            )

            # 7. LWW: month_fixed_expenses
            self._merge_month_fixed_expenses_lww(
                conn,
                req.changes.month_fixed_expenses,
                touched["month_fixed_expenses"],
            )

            # 8. LWW: expense_entries
            self._merge_expense_entries_lww(
                conn, req.changes.expense_entries, touched["expense_entries"]
            )

            # 9. LWW: income_entries
            self._merge_income_entries_lww(
                conn, req.changes.income_entries, touched["income_entries"]
            )

            # 10. Natural key deduplication for active (year, month)
            self._deduplicate_active_months(
                conn, client_month_ids, server_now, touched
            )

            # 10b. Natural key deduplication for active expense/income entries in touched months
            self._deduplicate_active_entries(conn, server_now, touched)

            # 11. Assemble merged_records
            merged_records = self._collect_merged_records(
                conn, safe_since, touched
            )

            response_payload = {
                "server_time": server_now,
                "clock_skew_ms": clock_skew_ms,
                "merged_records": merged_records,
            }

            conn.execute(
                """
                INSERT INTO sync_cache (sync_id, device_id, response_json, created_at)
                VALUES (?, ?, ?, ?)
                """,
                (
                    req.sync_id,
                    req.device_id,
                    json.dumps(response_payload, ensure_ascii=False),
                    server_now,
                ),
            )

        return response_payload

    def _merge_jars(
        self,
        conn: sqlite3.Connection,
        incoming_jars: list,
        server_now: str,
        touched_ids: set[str],
    ) -> None:
        for jar in incoming_jars:
            existing = conn.execute(
                "SELECT * FROM jars WHERE id = ? LIMIT 1", (jar.id,)
            ).fetchone()
            if existing is None:
                conn.execute(
                    """
                    INSERT INTO jars (id, name, default_ratio_bp, actual_mode, sort_order, updated_at, revision)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        jar.id,
                        jar.name,
                        jar.default_ratio_bp,
                        jar.actual_mode,
                        jar.sort_order,
                        server_now,
                        jar.revision,
                    ),
                )
                touched_ids.add(jar.id)
                continue

            # Keep customized server seed if client still has untouched 1970 seed
            if _is_seed_timestamp(jar.updated_at) and not _is_seed_timestamp(
                existing["updated_at"]
            ):
                touched_ids.add(jar.id)
                continue

            new_rev = max(existing["revision"], jar.revision) + 1
            conn.execute(
                """
                UPDATE jars
                SET name = ?, default_ratio_bp = ?, actual_mode = ?, sort_order = ?, updated_at = ?, revision = ?
                WHERE id = ?
                """,
                (
                    jar.name,
                    jar.default_ratio_bp,
                    jar.actual_mode,
                    jar.sort_order,
                    server_now,
                    new_rev,
                    jar.id,
                ),
            )
            touched_ids.add(jar.id)

    def _merge_templates(
        self,
        conn: sqlite3.Connection,
        incoming_templates: list,
        server_now: str,
        touched_ids: set[str],
    ) -> None:
        for tpl in incoming_templates:
            existing = conn.execute(
                "SELECT * FROM fixed_expense_templates WHERE id = ? LIMIT 1",
                (tpl.id,),
            ).fetchone()

            if existing is not None and _is_seed_timestamp(
                tpl.updated_at
            ) and not _is_seed_timestamp(existing["updated_at"]):
                touched_ids.add(tpl.id)
                continue

            if existing is None:
                new_rev = tpl.revision
                conn.execute(
                    """
                    INSERT INTO fixed_expense_templates (
                        id, name, default_budget, sort_order, active, updated_at, deleted_at, revision
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        tpl.id,
                        tpl.name,
                        tpl.default_budget,
                        tpl.sort_order,
                        tpl.active,
                        server_now,
                        tpl.deleted_at,
                        new_rev,
                    ),
                )
            else:
                new_rev = max(existing["revision"], tpl.revision) + 1
                conn.execute(
                    """
                    UPDATE fixed_expense_templates
                    SET name = ?, default_budget = ?, sort_order = ?, active = ?, updated_at = ?, deleted_at = ?, revision = ?
                    WHERE id = ?
                    """,
                    (
                        tpl.name,
                        tpl.default_budget,
                        tpl.sort_order,
                        tpl.active,
                        server_now,
                        tpl.deleted_at,
                        new_rev,
                        tpl.id,
                    ),
                )
            touched_ids.add(tpl.id)

            # If client active template collides by name with another server-created active template, soft-delete server one
            if tpl.deleted_at is None:
                dups = conn.execute(
                    """
                    SELECT id, revision FROM fixed_expense_templates
                    WHERE deleted_at IS NULL AND name = ? AND id != ?
                    """,
                    (tpl.name, tpl.id),
                ).fetchall()
                for dup in dups:
                    conn.execute(
                        """
                        UPDATE fixed_expense_templates
                        SET deleted_at = ?, updated_at = ?, revision = ?
                        WHERE id = ?
                        """,
                        (server_now, server_now, dup["revision"] + 1, dup["id"]),
                    )
                    touched_ids.add(dup["id"])

    def _merge_months_lww(
        self,
        conn: sqlite3.Connection,
        incoming_months: list,
        touched_ids: set[str],
    ) -> None:
        for m in incoming_months:
            existing = conn.execute(
                "SELECT * FROM months WHERE id = ? LIMIT 1", (m.id,)
            ).fetchone()
            if existing is None:
                conn.execute(
                    """
                    INSERT INTO months (
                        id, year, month, dream_actual, created_at, updated_at, deleted_at, revision
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        m.id,
                        m.year,
                        m.month,
                        m.dream_actual,
                        m.created_at,
                        m.updated_at,
                        m.deleted_at,
                        m.revision,
                    ),
                )
                touched_ids.add(m.id)
            elif _is_incoming_newer(
                m.updated_at, m.revision, existing["updated_at"], existing["revision"]
            ):
                conn.execute(
                    """
                    UPDATE months
                    SET year = ?, month = ?, dream_actual = ?, created_at = ?, updated_at = ?, deleted_at = ?, revision = ?
                    WHERE id = ?
                    """,
                    (
                        m.year,
                        m.month,
                        m.dream_actual,
                        m.created_at,
                        m.updated_at,
                        m.deleted_at,
                        m.revision,
                        m.id,
                    ),
                )
                touched_ids.add(m.id)
            else:
                touched_ids.add(m.id)

    def _merge_jar_allocations_lww(
        self,
        conn: sqlite3.Connection,
        incoming_allocs: list,
        touched_ids: set[str],
    ) -> None:
        for alloc in incoming_allocs:
            existing = conn.execute(
                "SELECT * FROM jar_allocations WHERE id = ? LIMIT 1", (alloc.id,)
            ).fetchone()
            if existing is None:
                # Check if (month_id, jar_id) already exists with a different id
                by_pair = conn.execute(
                    "SELECT * FROM jar_allocations WHERE month_id = ? AND jar_id = ? LIMIT 1",
                    (alloc.month_id, alloc.jar_id),
                ).fetchone()
                if by_pair is not None:
                    if _is_incoming_newer(
                        alloc.updated_at,
                        alloc.revision,
                        by_pair["updated_at"],
                        by_pair["revision"],
                    ):
                        conn.execute(
                            """
                            UPDATE jar_allocations
                            SET ratio_bp = ?, updated_at = ?, deleted_at = ?, revision = ?
                            WHERE id = ?
                            """,
                            (
                                alloc.ratio_bp,
                                alloc.updated_at,
                                alloc.deleted_at,
                                alloc.revision,
                                by_pair["id"],
                            ),
                        )
                    touched_ids.add(by_pair["id"])
                    continue

                conn.execute(
                    """
                    INSERT INTO jar_allocations (
                        id, month_id, jar_id, ratio_bp, updated_at, deleted_at, revision
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        alloc.id,
                        alloc.month_id,
                        alloc.jar_id,
                        alloc.ratio_bp,
                        alloc.updated_at,
                        alloc.deleted_at,
                        alloc.revision,
                    ),
                )
                touched_ids.add(alloc.id)
            elif _is_incoming_newer(
                alloc.updated_at,
                alloc.revision,
                existing["updated_at"],
                existing["revision"],
            ):
                conn.execute(
                    """
                    UPDATE jar_allocations
                    SET month_id = ?, jar_id = ?, ratio_bp = ?, updated_at = ?, deleted_at = ?, revision = ?
                    WHERE id = ?
                    """,
                    (
                        alloc.month_id,
                        alloc.jar_id,
                        alloc.ratio_bp,
                        alloc.updated_at,
                        alloc.deleted_at,
                        alloc.revision,
                        alloc.id,
                    ),
                )
                touched_ids.add(alloc.id)
            else:
                touched_ids.add(alloc.id)

    def _merge_month_fixed_expenses_lww(
        self,
        conn: sqlite3.Connection,
        incoming_items: list,
        touched_ids: set[str],
    ) -> None:
        for item in incoming_items:
            existing = conn.execute(
                "SELECT * FROM month_fixed_expenses WHERE id = ? LIMIT 1",
                (item.id,),
            ).fetchone()
            if existing is None:
                conn.execute(
                    """
                    INSERT INTO month_fixed_expenses (
                        id, month_id, template_id, name, budget_amount, actual_amount, sort_order, updated_at, deleted_at, revision
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        item.id,
                        item.month_id,
                        item.template_id,
                        item.name,
                        item.budget_amount,
                        item.actual_amount,
                        item.sort_order,
                        item.updated_at,
                        item.deleted_at,
                        item.revision,
                    ),
                )
                touched_ids.add(item.id)
            elif _is_incoming_newer(
                item.updated_at,
                item.revision,
                existing["updated_at"],
                existing["revision"],
            ):
                conn.execute(
                    """
                    UPDATE month_fixed_expenses
                    SET month_id = ?, template_id = ?, name = ?, budget_amount = ?, actual_amount = ?,
                        sort_order = ?, updated_at = ?, deleted_at = ?, revision = ?
                    WHERE id = ?
                    """,
                    (
                        item.month_id,
                        item.template_id,
                        item.name,
                        item.budget_amount,
                        item.actual_amount,
                        item.sort_order,
                        item.updated_at,
                        item.deleted_at,
                        item.revision,
                        item.id,
                    ),
                )
                touched_ids.add(item.id)
            else:
                touched_ids.add(item.id)

    def _merge_expense_entries_lww(
        self,
        conn: sqlite3.Connection,
        incoming_items: list,
        touched_ids: set[str],
    ) -> None:
        for item in incoming_items:
            existing = conn.execute(
                "SELECT * FROM expense_entries WHERE id = ? LIMIT 1", (item.id,)
            ).fetchone()
            if existing is None:
                conn.execute(
                    """
                    INSERT INTO expense_entries (
                        id, month_id, spent_on, category_id, title, amount, sort_order, updated_at, deleted_at, revision
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        item.id,
                        item.month_id,
                        item.spent_on,
                        item.category_id,
                        item.title,
                        item.amount,
                        item.sort_order,
                        item.updated_at,
                        item.deleted_at,
                        item.revision,
                    ),
                )
                touched_ids.add(item.id)
            elif _is_incoming_newer(
                item.updated_at,
                item.revision,
                existing["updated_at"],
                existing["revision"],
            ):
                conn.execute(
                    """
                    UPDATE expense_entries
                    SET month_id = ?, spent_on = ?, category_id = ?, title = ?, amount = ?,
                        sort_order = ?, updated_at = ?, deleted_at = ?, revision = ?
                    WHERE id = ?
                    """,
                    (
                        item.month_id,
                        item.spent_on,
                        item.category_id,
                        item.title,
                        item.amount,
                        item.sort_order,
                        item.updated_at,
                        item.deleted_at,
                        item.revision,
                        item.id,
                    ),
                )
                touched_ids.add(item.id)
            else:
                touched_ids.add(item.id)

    def _merge_income_entries_lww(
        self,
        conn: sqlite3.Connection,
        incoming_items: list,
        touched_ids: set[str],
    ) -> None:
        for item in incoming_items:
            existing = conn.execute(
                "SELECT * FROM income_entries WHERE id = ? LIMIT 1", (item.id,)
            ).fetchone()
            if existing is None:
                conn.execute(
                    """
                    INSERT INTO income_entries (
                        id, month_id, received_on, title, amount, sort_order, updated_at, deleted_at, revision
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        item.id,
                        item.month_id,
                        item.received_on,
                        item.title,
                        item.amount,
                        item.sort_order,
                        item.updated_at,
                        item.deleted_at,
                        item.revision,
                    ),
                )
                touched_ids.add(item.id)
            elif _is_incoming_newer(
                item.updated_at,
                item.revision,
                existing["updated_at"],
                existing["revision"],
            ):
                conn.execute(
                    """
                    UPDATE income_entries
                    SET month_id = ?, received_on = ?, title = ?, amount = ?,
                        sort_order = ?, updated_at = ?, deleted_at = ?, revision = ?
                    WHERE id = ?
                    """,
                    (
                        item.month_id,
                        item.received_on,
                        item.title,
                        item.amount,
                        item.sort_order,
                        item.updated_at,
                        item.deleted_at,
                        item.revision,
                        item.id,
                    ),
                )
                touched_ids.add(item.id)
            else:
                touched_ids.add(item.id)

    def _deduplicate_active_months(
        self,
        conn: sqlite3.Connection,
        client_month_ids: set[str],
        server_now: str,
        touched: dict[str, set[str]],
    ) -> None:
        active_months = conn.execute(
            "SELECT * FROM months WHERE deleted_at IS NULL"
        ).fetchall()
        by_ym: dict[tuple[int, int], list[dict]] = {}
        for row in active_months:
            r = dict(row)
            by_ym.setdefault((r["year"], r["month"]), []).append(r)

        for (_year, _month), group in by_ym.items():
            if len(group) <= 1:
                continue

            # Primary month: earliest created_at; tie-breaker prefers client month id, then lexicographical id
            group.sort(
                key=lambda m: (
                    parse_utc_iso(m["created_at"]),
                    0 if m["id"] in client_month_ids else 1,
                    m["id"],
                )
            )
            primary = group[0]
            primary_id = primary["id"]
            touched["months"].add(primary_id)

            for dup in group[1:]:
                dup_id = dup["id"]

                # Re-point expense_entries
                exp_rows = conn.execute(
                    "SELECT id, revision FROM expense_entries WHERE month_id = ?",
                    (dup_id,),
                ).fetchall()
                for exp in exp_rows:
                    conn.execute(
                        """
                        UPDATE expense_entries
                        SET month_id = ?, updated_at = ?, revision = ?
                        WHERE id = ?
                        """,
                        (primary_id, server_now, exp["revision"] + 1, exp["id"]),
                    )
                    touched["expense_entries"].add(exp["id"])

                # Re-point income_entries
                inc_rows = conn.execute(
                    "SELECT id, revision FROM income_entries WHERE month_id = ?",
                    (dup_id,),
                ).fetchall()
                for inc in inc_rows:
                    conn.execute(
                        """
                        UPDATE income_entries
                        SET month_id = ?, updated_at = ?, revision = ?
                        WHERE id = ?
                        """,
                        (primary_id, server_now, inc["revision"] + 1, inc["id"]),
                    )
                    touched["income_entries"].add(inc["id"])

                # Reconcile dream_actual (LWW)
                if _is_incoming_newer(
                    dup["updated_at"],
                    dup["revision"],
                    primary["updated_at"],
                    primary["revision"],
                ):
                    primary["dream_actual"] = dup["dream_actual"]
                    primary["updated_at"] = server_now
                    primary["revision"] += 1
                    conn.execute(
                        """
                        UPDATE months
                        SET dream_actual = ?, updated_at = ?, revision = ?
                        WHERE id = ?
                        """,
                        (
                            primary["dream_actual"],
                            server_now,
                            primary["revision"],
                            primary_id,
                        ),
                    )

                # Reconcile jar_allocations by jar_id (LWW per jar or latest)
                primary_allocs = {
                    r["jar_id"]: dict(r)
                    for r in conn.execute(
                        "SELECT * FROM jar_allocations WHERE month_id = ? AND deleted_at IS NULL",
                        (primary_id,),
                    ).fetchall()
                }
                dup_allocs = conn.execute(
                    "SELECT * FROM jar_allocations WHERE month_id = ?", (dup_id,)
                ).fetchall()
                for d_alloc in dup_allocs:
                    p_alloc = primary_allocs.get(d_alloc["jar_id"])
                    if p_alloc is not None:
                        if d_alloc["deleted_at"] is None and _is_incoming_newer(
                            d_alloc["updated_at"],
                            d_alloc["revision"],
                            p_alloc["updated_at"],
                            p_alloc["revision"],
                        ):
                            conn.execute(
                                """
                                UPDATE jar_allocations
                                SET ratio_bp = ?, updated_at = ?, revision = ?
                                WHERE id = ?
                                """,
                                (
                                    d_alloc["ratio_bp"],
                                    server_now,
                                    p_alloc["revision"] + 1,
                                    p_alloc["id"],
                                ),
                            )
                            touched["jar_allocations"].add(p_alloc["id"])
                        if d_alloc["deleted_at"] is None:
                            conn.execute(
                                """
                                UPDATE jar_allocations
                                SET deleted_at = ?, updated_at = ?, revision = ?
                                WHERE id = ?
                                """,
                                (
                                    server_now,
                                    server_now,
                                    d_alloc["revision"] + 1,
                                    d_alloc["id"],
                                ),
                            )
                            touched["jar_allocations"].add(d_alloc["id"])

                # Reconcile month_fixed_expenses by name
                primary_fixed = {
                    r["name"]: dict(r)
                    for r in conn.execute(
                        "SELECT * FROM month_fixed_expenses WHERE month_id = ? AND deleted_at IS NULL",
                        (primary_id,),
                    ).fetchall()
                }
                dup_fixed = conn.execute(
                    "SELECT * FROM month_fixed_expenses WHERE month_id = ?",
                    (dup_id,),
                ).fetchall()
                for d_fe in dup_fixed:
                    if d_fe["deleted_at"] is not None:
                        continue
                    p_fe = primary_fixed.get(d_fe["name"])
                    if p_fe is None:
                        conn.execute(
                            """
                            UPDATE month_fixed_expenses
                            SET month_id = ?, updated_at = ?, revision = ?
                            WHERE id = ?
                            """,
                            (
                                primary_id,
                                server_now,
                                d_fe["revision"] + 1,
                                d_fe["id"],
                            ),
                        )
                        touched["month_fixed_expenses"].add(d_fe["id"])
                        primary_fixed[d_fe["name"]] = dict(d_fe)
                    else:
                        if _is_incoming_newer(
                            d_fe["updated_at"],
                            d_fe["revision"],
                            p_fe["updated_at"],
                            p_fe["revision"],
                        ):
                            conn.execute(
                                """
                                UPDATE month_fixed_expenses
                                SET template_id = ?, budget_amount = ?, actual_amount = ?, sort_order = ?, updated_at = ?, revision = ?
                                WHERE id = ?
                                """,
                                (
                                    d_fe["template_id"],
                                    d_fe["budget_amount"],
                                    d_fe["actual_amount"],
                                    d_fe["sort_order"],
                                    server_now,
                                    p_fe["revision"] + 1,
                                    p_fe["id"],
                                ),
                            )
                            touched["month_fixed_expenses"].add(p_fe["id"])
                        conn.execute(
                            """
                            UPDATE month_fixed_expenses
                            SET deleted_at = ?, updated_at = ?, revision = ?
                            WHERE id = ?
                            """,
                            (
                                server_now,
                                server_now,
                                d_fe["revision"] + 1,
                                d_fe["id"],
                            ),
                        )
                        touched["month_fixed_expenses"].add(d_fe["id"])

                # Soft-delete duplicate month
                conn.execute(
                    """
                    UPDATE months
                    SET deleted_at = ?, updated_at = ?, revision = ?
                    WHERE id = ?
                    """,
                    (server_now, server_now, dup["revision"] + 1, dup_id),
                )
                touched["months"].add(dup_id)

    def _deduplicate_active_entries(
        self,
        conn: sqlite3.Connection,
        server_now: str,
        touched: dict[str, set[str]],
    ) -> None:
        month_ids: set[str] = set(touched["months"])
        for table, key_name in (
            ("expense_entries", "expense_entries"),
            ("income_entries", "income_entries"),
        ):
            ids = touched[key_name]
            if ids:
                placeholders = ",".join("?" for _ in ids)
                rows = conn.execute(
                    f"SELECT DISTINCT month_id FROM {table} WHERE id IN ({placeholders})",
                    list(ids),
                ).fetchall()
                month_ids.update(r["month_id"] for r in rows)

        if not month_ids:
            return

        self._deduplicate_entry_table(
            conn,
            "expense_entries",
            month_ids,
            ("month_id", "spent_on", "category_id", "title", "amount"),
            server_now,
            touched["expense_entries"],
        )
        self._deduplicate_entry_table(
            conn,
            "income_entries",
            month_ids,
            ("month_id", "received_on", "title", "amount"),
            server_now,
            touched["income_entries"],
        )

    def _deduplicate_entry_table(
        self,
        conn: sqlite3.Connection,
        table: str,
        month_ids: set[str],
        key_cols: tuple[str, ...],
        server_now: str,
        touched_ids: set[str],
    ) -> None:
        placeholders = ",".join("?" for _ in month_ids)
        rows = conn.execute(
            f"SELECT * FROM {table} WHERE month_id IN ({placeholders}) AND deleted_at IS NULL",
            list(month_ids),
        ).fetchall()

        groups: dict[tuple, list[dict]] = {}
        for row in rows:
            r = dict(row)
            k = tuple(r[c] for c in key_cols)
            groups.setdefault(k, []).append(r)

        for group in groups.values():
            if len(group) <= 1:
                continue
            group.sort(
                key=lambda r: (
                    parse_utc_iso(r["updated_at"]),
                    r["sort_order"],
                    r["id"],
                )
            )
            touched_ids.add(group[0]["id"])
            for dup in group[1:]:
                conn.execute(
                    f"""
                    UPDATE {table}
                    SET deleted_at = ?, updated_at = ?, revision = ?
                    WHERE id = ?
                    """,
                    (server_now, server_now, dup["revision"] + 1, dup["id"]),
                )
                touched_ids.add(dup["id"])

    def _query_for_sync(
        self,
        conn: sqlite3.Connection,
        table: str,
        safe_since: str | None,
        touched_ids: set[str],
        order_by: str = "",
    ) -> list[dict]:
        order_clause = f" ORDER BY {order_by}" if order_by else ""
        if safe_since is None:
            rows = conn.execute(f"SELECT * FROM {table}{order_clause}").fetchall()
            return [dict(r) for r in rows]

        if touched_ids:
            placeholders = ",".join("?" for _ in touched_ids)
            rows = conn.execute(
                f"SELECT * FROM {table} WHERE updated_at > ? OR id IN ({placeholders}){order_clause}",
                [safe_since, *touched_ids],
            ).fetchall()
        else:
            rows = conn.execute(
                f"SELECT * FROM {table} WHERE updated_at > ?{order_clause}",
                (safe_since,),
            ).fetchall()
        return [dict(r) for r in rows]

    def _collect_merged_records(
        self,
        conn: sqlite3.Connection,
        safe_since: str | None,
        touched: dict[str, set[str]],
    ) -> dict:
        jars = self._query_for_sync(
            conn, "jars", safe_since, touched["jars"], "sort_order ASC"
        )
        templates = self._query_for_sync(
            conn,
            "fixed_expense_templates",
            safe_since,
            touched["fixed_expense_templates"],
            "sort_order ASC",
        )
        jar_allocations = self._query_for_sync(
            conn, "jar_allocations", safe_since, touched["jar_allocations"]
        )
        month_fixed_expenses = self._query_for_sync(
            conn,
            "month_fixed_expenses",
            safe_since,
            touched["month_fixed_expenses"],
        )
        expense_entries = self._query_for_sync(
            conn, "expense_entries", safe_since, touched["expense_entries"]
        )
        income_entries = self._query_for_sync(
            conn, "income_entries", safe_since, touched["income_entries"]
        )

        # Ensure all parent months referenced by returned child rows are present in merged_records.months
        referenced_month_ids = set(touched["months"])
        for child_list in (
            jar_allocations,
            month_fixed_expenses,
            expense_entries,
            income_entries,
        ):
            for row in child_list:
                referenced_month_ids.add(row["month_id"])

        months = self._query_for_sync(
            conn, "months", safe_since, referenced_month_ids
        )

        return {
            "jars": jars,
            "fixed_expense_templates": templates,
            "months": months,
            "jar_allocations": jar_allocations,
            "month_fixed_expenses": month_fixed_expenses,
            "expense_entries": expense_entries,
            "income_entries": income_entries,
        }
