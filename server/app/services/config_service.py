from __future__ import annotations

import json
import secrets
from pathlib import Path


def generate_pairing_token() -> str:
    return f"{secrets.randbelow(1_000_000):06d}"


def load_or_create_config(config_path: Path) -> dict:
    config_path.parent.mkdir(parents=True, exist_ok=True)
    data: dict = {}
    if config_path.exists():
        try:
            data = json.loads(config_path.read_text(encoding="utf-8"))
        except (json.JSONDecodeError, OSError):
            data = {}

    token = str(data.get("pairing_token", "")).strip()
    changed = False
    if len(token) != 6 or not token.isdigit():
        token = generate_pairing_token()
        data["pairing_token"] = token
        changed = True

    if "port" not in data or not isinstance(data["port"], int):
        data["port"] = 8000
        changed = True

    if changed or not config_path.exists():
        config_path.write_text(
            json.dumps(data, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )

    return data
