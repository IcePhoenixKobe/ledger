from __future__ import annotations

STATIC_ASSETS = [
    "/static/styles.css",
    "/static/api.js",
    "/static/views-months.js",
    "/static/views-entries.js",
    "/static/views-summary.js",
    "/static/views-settings.js",
    "/static/app.js",
]


def test_index_html_served(local_client):
    res = local_client.get("/")
    assert res.status_code == 200
    assert "text/html" in res.headers.get("content-type", "")
    assert "Ledger 個人記帳系統" in res.text
    for asset in STATIC_ASSETS:
        assert asset in res.text


def test_static_assets_served(local_client):
    for asset in STATIC_ASSETS:
        res = local_client.get(asset)
        assert res.status_code == 200, f"Failed to serve {asset}"
        assert len(res.content) > 0


def test_api_routes_still_take_precedence(local_client):
    health = local_client.get("/api/health")
    assert health.status_code == 200
    assert health.json() == {"status": "ok"}

    info = local_client.get("/api/system-info")
    assert info.status_code == 200
    body = info.json()
    assert "lan_ip" in body and "port" in body and "pairing_token" in body
