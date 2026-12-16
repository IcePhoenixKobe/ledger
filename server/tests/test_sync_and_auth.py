from __future__ import annotations

import uuid
from datetime import datetime, timedelta, timezone
from unittest.mock import MagicMock, patch

from app.db.seed import SEED_UPDATED_AT, TEMPLATE_FILIAL_UUID
from app.domain.time_utils import format_utc_iso, now_utc_iso
from app.services.mdns_service import MdnsBroadcaster, SERVICE_TYPE


def test_pairing_token_auth_and_system_info(local_client, remote_client, pairing_token) -> None:
    assert len(pairing_token) == 6 and pairing_token.isdigit()

    # Localhost can access /api/system-info and /api/months without token
    sys_info = local_client.get("/api/system-info")
    assert sys_info.status_code == 200
    assert sys_info.json()["pairing_token"] == pairing_token
    assert sys_info.json()["service_type"] == SERVICE_TYPE

    # Remote client without token -> 401
    assert remote_client.get("/api/months").status_code == 401
    assert remote_client.get("/api/months", headers={"X-Ledger-Token": "000000"}).status_code == 401
    assert remote_client.get("/api/months", headers={"X-Ledger-Token": pairing_token}).status_code == 200

    # /api/sync ALWAYS requires token even from localhost
    sync_body = {
        "device_id": "android-1",
        "sync_id": str(uuid.uuid4()),
        "client_time": now_utc_iso(),
        "last_synced_at": None,
        "changes": {},
    }
    assert local_client.post("/api/sync", json=sync_body).status_code == 401
    assert (
        local_client.post(
            "/api/sync",
            json=sync_body,
            headers={"X-Ledger-Token": "999999"},
        ).status_code
        == 401
    )


def test_sync_clock_skew_and_idempotency(remote_client, pairing_token) -> None:
    headers = {"X-Ledger-Token": pairing_token}

    # > 5 min skew -> 409
    skewed_time = format_utc_iso(datetime.now(timezone.utc) - timedelta(minutes=6))
    r_skew = remote_client.post(
        "/api/sync",
        headers=headers,
        json={
            "device_id": "android-1",
            "sync_id": str(uuid.uuid4()),
            "client_time": skewed_time,
            "last_synced_at": None,
            "changes": {},
        },
    )
    assert r_skew.status_code == 409
    assert "error" in r_skew.json()

    # Valid sync + idempotency cache on retry
    sync_id = str(uuid.uuid4())
    payload = {
        "device_id": "android-1",
        "sync_id": sync_id,
        "client_time": now_utc_iso(),
        "last_synced_at": None,
        "changes": {},
    }
    first = remote_client.post("/api/sync", headers=headers, json=payload)
    assert first.status_code == 200
    second = remote_client.post("/api/sync", headers=headers, json=payload)
    assert second.status_code == 200
    assert first.json() == second.json()


def test_sync_bidirectional_lww_master_client_wins_and_month_dedup(
    local_client, remote_client, pairing_token
) -> None:
    headers = {"X-Ledger-Token": pairing_token}

    # 1. Server creates 2026-06 offline (created_at = T1) and adds a server expense + server income
    m_srv = local_client.post("/api/months", json={"year": 2026, "month": 6}).json()
    srv_month_id = m_srv["id"]
    srv_exp1 = local_client.post(
        f"/api/months/{srv_month_id}/expenses",
        json={"spent_on": "2026-06-02", "category_id": "food", "title": "電腦記餐飲", "amount": 200},
    ).json()
    srv_exp_to_delete = local_client.post(
        f"/api/months/{srv_month_id}/expenses",
        json={"spent_on": "2026-06-03", "category_id": "living", "title": "待會手機刪", "amount": 100},
    ).json()
    # Server modifies jars & template at earlier time
    local_client.put(
        "/api/jars",
        json={
            "ratios": {
                "freedom": 4000,
                "education": 1000,
                "dream": 1000,
                "play": 1000,
                "living": 2000,
                "charity": 1000,
            }
        },
    )
    local_client.patch(
        f"/api/fixed-expense-templates/{TEMPLATE_FILIAL_UUID}",
        json={"default_budget": 9999},
    )

    # 2. Phone creates its own 2026-06 offline (later created_at so server's month_id wins as primary),
    #    adds an expense, deletes srv_exp_to_delete (newer timestamp), and updates jars & template (older than server's update, yet phone MUST win!).
    t_now = datetime.now(timezone.utc)
    t_client_master = format_utc_iso(t_now - timedelta(seconds=30))
    t_later = format_utc_iso(t_now + timedelta(seconds=2))
    t_dup_created = format_utc_iso(t_now + timedelta(seconds=1))
    client_month_id = str(uuid.uuid4())
    client_exp_id = str(uuid.uuid4())

    client_jars = [
        {"id": "freedom", "name": "財務自由罐", "default_ratio_bp": 6000, "actual_mode": "categories", "sort_order": 1, "updated_at": t_client_master, "revision": 2},
        {"id": "education", "name": "教育罐", "default_ratio_bp": 500, "actual_mode": "categories", "sort_order": 2, "updated_at": t_client_master, "revision": 2},
        {"id": "dream", "name": "夢想基金罐", "default_ratio_bp": 300, "actual_mode": "manual", "sort_order": 3, "updated_at": t_client_master, "revision": 2},
        {"id": "play", "name": "玩樂罐", "default_ratio_bp": 200, "actual_mode": "categories", "sort_order": 4, "updated_at": t_client_master, "revision": 2},
        {"id": "living", "name": "生活費罐", "default_ratio_bp": 2900, "actual_mode": "categories", "sort_order": 5, "updated_at": t_client_master, "revision": 2},
        {"id": "charity", "name": "慈善捐贈罐", "default_ratio_bp": 100, "actual_mode": "categories", "sort_order": 6, "updated_at": t_client_master, "revision": 2},
    ]
    client_tpl = [
        {
            "id": TEMPLATE_FILIAL_UUID,
            "name": "孝親費",
            "default_budget": 7500,
            "sort_order": 1,
            "active": 1,
            "updated_at": t_client_master,
            "deleted_at": None,
            "revision": 2,
        }
    ]
    client_month = {
        "id": client_month_id,
        "year": 2026,
        "month": 6,
        "dream_actual": 888,
        "created_at": t_dup_created,
        "updated_at": t_later,
        "deleted_at": None,
        "revision": 2,
    }
    client_allocs = [
        {
            "id": str(uuid.uuid4()),
            "month_id": client_month_id,
            "jar_id": j["id"],
            "ratio_bp": j["default_ratio_bp"],
            "updated_at": t_later,
            "deleted_at": None,
            "revision": 1,
        }
        for j in client_jars
    ]
    client_fixed = [
        {
            "id": str(uuid.uuid4()),
            "month_id": client_month_id,
            "template_id": TEMPLATE_FILIAL_UUID,
            "name": "孝親費",
            "budget_amount": 7500,
            "actual_amount": 7500,
            "sort_order": 1,
            "updated_at": t_later,
            "deleted_at": None,
            "revision": 2,
        },
        {
            "id": str(uuid.uuid4()),
            "month_id": client_month_id,
            "template_id": None,
            "name": "電話費",
            "budget_amount": 600,
            "actual_amount": 600,
            "sort_order": 3,
            "updated_at": t_later,
            "deleted_at": None,
            "revision": 1,
        },
    ]
    client_expenses = [
        {
            "id": client_exp_id,
            "month_id": client_month_id,
            "spent_on": "2026-06-05",
            "category_id": "food",
            "title": "手機記餐飲",
            "amount": 350,
            "sort_order": 1,
            "updated_at": t_later,
            "deleted_at": None,
            "revision": 1,
        },
        {
            "id": srv_exp_to_delete["id"],
            "month_id": srv_month_id,
            "spent_on": "2026-06-03",
            "category_id": "living",
            "title": "待會手機刪",
            "amount": 100,
            "sort_order": 1,
            "updated_at": t_later,
            "deleted_at": t_later,
            "revision": 2,
        },
    ]

    sync_resp = remote_client.post(
        "/api/sync",
        headers=headers,
        json={
            "device_id": "pixel-8a",
            "sync_id": str(uuid.uuid4()),
            "client_time": format_utc_iso(t_now),
            "last_synced_at": None,
            "changes": {
                "jars": client_jars,
                "fixed_expense_templates": client_tpl,
                "months": [client_month],
                "jar_allocations": client_allocs,
                "month_fixed_expenses": client_fixed,
                "expense_entries": client_expenses,
                "income_entries": [],
            },
        },
    )
    assert sync_resp.status_code == 200
    merged = sync_resp.json()["merged_records"]

    # Verify master data: phone won even with earlier timestamp!
    srv_jars = {j["id"]: j["default_ratio_bp"] for j in local_client.get("/api/jars").json()}
    assert srv_jars["freedom"] == 6000
    srv_tpls = {t["id"]: t["default_budget"] for t in local_client.get("/api/fixed-expense-templates").json()}
    assert srv_tpls[TEMPLATE_FILIAL_UUID] == 7500

    # Verify duplicate month deduplication: only 1 active 2026-06 month remains (srv_month_id)
    active_months = local_client.get("/api/months").json()
    assert len(active_months) == 1
    assert active_months[0]["id"] == srv_month_id
    assert active_months[0]["dream_actual"] == 888

    # Duplicate month appears as deleted in merged_records.months
    merged_month_map = {m["id"]: m for m in merged["months"]}
    assert merged_month_map[srv_month_id]["deleted_at"] is None
    assert merged_month_map[client_month_id]["deleted_at"] is not None

    # Both expenses survived under primary month, and deleted tombstone stayed deleted
    exps = local_client.get(f"/api/months/{srv_month_id}/expenses").json()
    assert {(e["id"], e["title"], e["amount"]) for e in exps} == {
        (srv_exp1["id"], "電腦記餐飲", 200),
        (client_exp_id, "手機記餐飲", 350),
    }

    # Fixed expenses merged by name: 孝親費 updated to 7500, 就學貸款 kept, 電話費 moved to primary
    fes = local_client.get(f"/api/months/{srv_month_id}/fixed-expenses").json()
    fe_by_name = {f["name"]: f for f in fes}
    assert set(fe_by_name.keys()) == {"孝親費", "就學貸款", "電話費"}
    assert fe_by_name["孝親費"]["budget_amount"] == 7500
    assert fe_by_name["電話費"]["budget_amount"] == 600


def test_initial_sync_untouched_seed_does_not_overwrite_server_master(
    local_client, remote_client, pairing_token
) -> None:
    # Server customizes living jar
    local_client.put(
        "/api/jars",
        json={
            "ratios": {
                "freedom": 4500,
                "education": 500,
                "dream": 300,
                "play": 200,
                "living": 4400,
                "charity": 100,
            }
        },
    )
    untouched_jars = [
        {"id": "freedom", "name": "財務自由罐", "default_ratio_bp": 5000, "actual_mode": "categories", "sort_order": 1, "updated_at": SEED_UPDATED_AT, "revision": 1},
        {"id": "education", "name": "教育罐", "default_ratio_bp": 500, "actual_mode": "categories", "sort_order": 2, "updated_at": SEED_UPDATED_AT, "revision": 1},
        {"id": "dream", "name": "夢想基金罐", "default_ratio_bp": 300, "actual_mode": "manual", "sort_order": 3, "updated_at": SEED_UPDATED_AT, "revision": 1},
        {"id": "play", "name": "玩樂罐", "default_ratio_bp": 200, "actual_mode": "categories", "sort_order": 4, "updated_at": SEED_UPDATED_AT, "revision": 1},
        {"id": "living", "name": "生活費罐", "default_ratio_bp": 3900, "actual_mode": "categories", "sort_order": 5, "updated_at": SEED_UPDATED_AT, "revision": 1},
        {"id": "charity", "name": "慈善捐贈罐", "default_ratio_bp": 100, "actual_mode": "categories", "sort_order": 6, "updated_at": SEED_UPDATED_AT, "revision": 1},
    ]
    resp = remote_client.post(
        "/api/sync",
        headers={"X-Ledger-Token": pairing_token},
        json={
            "device_id": "new-phone",
            "sync_id": str(uuid.uuid4()),
            "client_time": now_utc_iso(),
            "last_synced_at": None,
            "changes": {"jars": untouched_jars},
        },
    )
    assert resp.status_code == 200
    merged_jars = {j["id"]: j["default_ratio_bp"] for j in resp.json()["merged_records"]["jars"]}
    assert merged_jars["freedom"] == 4500
    assert merged_jars["living"] == 4400


def test_mdns_broadcaster_registers_service() -> None:
    with patch("app.services.mdns_service.Zeroconf") as mock_zc_cls:
        mock_zc = MagicMock()
        mock_zc_cls.return_value = mock_zc
        broadcaster = MdnsBroadcaster(port=8000, instance_name="LedgerTest")
        broadcaster.start()
        assert mock_zc.register_service.called
        info = mock_zc.register_service.call_args[0][0]
        assert info.type == "_ledger._tcp.local."
        assert info.port == 8000
        broadcaster.stop()
        assert mock_zc.unregister_service.called
        assert mock_zc.close.called


def test_incremental_sync_tombstone_vs_newer_edit(
    local_client, remote_client, pairing_token
) -> None:
    headers = {"X-Ledger-Token": pairing_token}
    m = local_client.post("/api/months", json={"year": 2026, "month": 8}).json()
    mid = m["id"]
    e1 = local_client.post(
        f"/api/months/{mid}/expenses",
        json={"spent_on": "2026-08-01", "category_id": "food", "title": "舊早餐", "amount": 50},
    ).json()

    # Initial sync
    r1 = remote_client.post(
        "/api/sync",
        headers=headers,
        json={
            "device_id": "pixel-8a",
            "sync_id": str(uuid.uuid4()),
            "client_time": now_utc_iso(),
            "last_synced_at": None,
            "changes": {},
        },
    )
    assert r1.status_code == 200
    last_synced = r1.json()["server_time"]

    # Server deletes e1 at t+1s
    # Client edits e1 at t+3s -> newer edit must resurrect/win over earlier delete!
    t_now = datetime.now(timezone.utc)
    t_del = format_utc_iso(t_now + timedelta(seconds=1))
    t_edit = format_utc_iso(t_now + timedelta(seconds=3))

    local_client.delete(f"/api/expenses/{e1['id']}")
    # Force server's deleted_at/updated_at to t_del for deterministic ordering
    with local_client.app.state.db.transaction() as conn:
        conn.execute(
            "UPDATE expense_entries SET deleted_at = ?, updated_at = ? WHERE id = ?",
            (t_del, t_del, e1["id"]),
        )

    # Server also adds a new income after last_synced
    srv_inc = local_client.post(
        f"/api/months/{mid}/incomes",
        json={"received_on": "2026-08-05", "title": "獎金", "amount": 3000},
    ).json()

    r2 = remote_client.post(
        "/api/sync",
        headers=headers,
        json={
            "device_id": "pixel-8a",
            "sync_id": str(uuid.uuid4()),
            "client_time": format_utc_iso(t_now),
            "last_synced_at": last_synced,
            "changes": {
                "expense_entries": [
                    {
                        **e1,
                        "title": "修改後早餐",
                        "amount": 75,
                        "updated_at": t_edit,
                        "deleted_at": None,
                        "revision": 2,
                    }
                ]
            },
        },
    )
    assert r2.status_code == 200
    merged = r2.json()["merged_records"]
    assert any(i["id"] == srv_inc["id"] for i in merged["income_entries"])
    exps = local_client.get(f"/api/months/{mid}/expenses").json()
    assert len(exps) == 1
    assert exps[0]["title"] == "修改後早餐"
    assert exps[0]["amount"] == 75
    assert exps[0]["deleted_at"] is None


def test_sync_deduplicates_matching_entries_with_different_ids(
    local_client, remote_client, pairing_token
) -> None:
    headers = {"X-Ledger-Token": pairing_token}
    m = local_client.post("/api/months", json={"year": 2026, "month": 12}).json()
    mid = m["id"]

    srv_exp = local_client.post(
        f"/api/months/{mid}/expenses",
        json={"spent_on": "2026-12-01", "category_id": "food", "title": "早餐", "amount": 28},
    ).json()
    srv_inc = local_client.post(
        f"/api/months/{mid}/incomes",
        json={"received_on": "2026-12-01", "title": "當沖-00631L", "amount": 580},
    ).json()

    t_now = datetime.now(timezone.utc)
    dup_exp_id = str(uuid.uuid4())
    dup_inc_id = str(uuid.uuid4())
    r = remote_client.post(
        "/api/sync",
        headers=headers,
        json={
            "device_id": "pixel-8a",
            "sync_id": str(uuid.uuid4()),
            "client_time": format_utc_iso(t_now),
            "last_synced_at": None,
            "changes": {
                "expense_entries": [
                    {
                        "id": dup_exp_id,
                        "month_id": mid,
                        "spent_on": "2026-12-01",
                        "category_id": "food",
                        "title": "早餐",
                        "amount": 28,
                        "sort_order": 99,
                        "updated_at": format_utc_iso(t_now),
                        "deleted_at": None,
                        "revision": 1,
                    }
                ],
                "income_entries": [
                    {
                        "id": dup_inc_id,
                        "month_id": mid,
                        "received_on": "2026-12-01",
                        "title": "當沖-00631L",
                        "amount": 580,
                        "sort_order": 99,
                        "updated_at": format_utc_iso(t_now),
                        "deleted_at": None,
                        "revision": 1,
                    }
                ],
            },
        },
    )
    assert r.status_code == 200
    merged = r.json()["merged_records"]

    exps = local_client.get(f"/api/months/{mid}/expenses").json()
    incs = local_client.get(f"/api/months/{mid}/incomes").json()
    assert len(exps) == 1
    assert exps[0]["id"] == srv_exp["id"]
    assert len(incs) == 1
    assert incs[0]["id"] == srv_inc["id"]

    # Tombstones for duplicates must be returned to the syncing client
    dup_exp_merged = next(e for e in merged["expense_entries"] if e["id"] == dup_exp_id)
    assert dup_exp_merged["deleted_at"] is not None
    dup_inc_merged = next(i for i in merged["income_entries"] if i["id"] == dup_inc_id)
    assert dup_inc_merged["deleted_at"] is not None

