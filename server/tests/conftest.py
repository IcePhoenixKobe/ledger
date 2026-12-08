from __future__ import annotations

import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

SERVER_DIR = Path(__file__).resolve().parent.parent
if str(SERVER_DIR) not in sys.path:
    sys.path.insert(0, str(SERVER_DIR))

from app.factory import create_app  # noqa: E402


@pytest.fixture()
def app_instance(tmp_path: Path):
    db_path = tmp_path / "ledger.sqlite"
    config_path = tmp_path / "config.json"
    return create_app(
        db_path=db_path,
        config_path=config_path,
        enable_mdns=False,
        port=8000,
    )


@pytest.fixture()
def local_client(app_instance):
    with TestClient(app_instance, client=("127.0.0.1", 50000)) as client:
        yield client


@pytest.fixture()
def remote_client(app_instance):
    with TestClient(app_instance, client=("192.168.1.88", 50000)) as client:
        yield client


@pytest.fixture()
def pairing_token(app_instance) -> str:
    return app_instance.state.pairing_token
