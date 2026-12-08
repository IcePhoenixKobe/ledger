from __future__ import annotations

import uvicorn

from app.factory import DEFAULT_CONFIG_PATH
from app.services.config_service import load_or_create_config


def main() -> None:
    config = load_or_create_config(DEFAULT_CONFIG_PATH)
    port = int(config.get("port", 8000))
    uvicorn.run("app.main:app", host="0.0.0.0", port=port, reload=False)


if __name__ == "__main__":
    main()
