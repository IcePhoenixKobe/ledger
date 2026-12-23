from __future__ import annotations

import os
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles

from app.api.router import router
from app.db.database import Database
from app.errors import ApiError
from app.services.config_service import load_or_create_config
from app.services.ledger_service import LedgerService
from app.services.mdns_service import MdnsBroadcaster, detect_lan_ipv4
from app.services.sync_service import SyncService

SERVER_ROOT = Path(__file__).resolve().parent.parent
STATIC_DIR = SERVER_ROOT / "static"
DEFAULT_DB_PATH = SERVER_ROOT / "data" / "ledger.sqlite"
DEFAULT_CONFIG_PATH = SERVER_ROOT / "data" / "config.json"


def create_app(
    db_path: Path | None = None,
    config_path: Path | None = None,
    enable_mdns: bool | None = None,
    port: int | None = None,
) -> FastAPI:
    resolved_db = db_path or Path(os.environ.get("LEDGER_DB_PATH", str(DEFAULT_DB_PATH)))
    resolved_cfg = config_path or Path(
        os.environ.get("LEDGER_CONFIG_PATH", str(DEFAULT_CONFIG_PATH))
    )
    if enable_mdns is None:
        enable_mdns = os.environ.get("LEDGER_ENABLE_MDNS", "1") != "0"

    config = load_or_create_config(resolved_cfg)
    resolved_port = port or int(os.environ.get("LEDGER_PORT", config.get("port", 8000)))
    db = Database(resolved_db)

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        broadcaster: MdnsBroadcaster | None = None
        lan_ip = detect_lan_ipv4()
        print(
            f"[Ledger Server] URL: http://{lan_ip}:{resolved_port} | "
            f"Pairing Token: {config['pairing_token']}"
        )
        if enable_mdns:
            try:
                broadcaster = MdnsBroadcaster(port=resolved_port)
                broadcaster.start()
                print(
                    f"[Ledger mDNS] Broadcasting _ledger._tcp.local. at {broadcaster.ip}:{resolved_port}"
                )
            except Exception as exc:
                print(f"[Ledger mDNS] Broadcast skipped due to error: {exc}")
                broadcaster = None
        try:
            yield
        finally:
            if broadcaster is not None:
                broadcaster.stop()

    app = FastAPI(title="Ledger Server", version="0.4.0", lifespan=lifespan)
    app.state.db = db
    app.state.config = config
    app.state.pairing_token = config["pairing_token"]
    app.state.port = resolved_port
    app.state.ledger_service = LedgerService(db)
    app.state.sync_service = SyncService(db)

    @app.exception_handler(ApiError)
    async def api_error_handler(_request: Request, exc: ApiError) -> JSONResponse:
        return JSONResponse(status_code=exc.status_code, content={"error": exc.message})

    @app.exception_handler(RequestValidationError)
    async def validation_error_handler(
        _request: Request, exc: RequestValidationError
    ) -> JSONResponse:
        errors = exc.errors()
        first = errors[0] if errors else {}
        loc = ".".join(str(part) for part in first.get("loc", []))
        msg = first.get("msg", "請求參數格式錯誤")
        readable = f"{loc}: {msg}" if loc else msg
        return JSONResponse(status_code=422, content={"error": readable})

    @app.exception_handler(HTTPException)
    async def http_exception_handler(
        _request: Request, exc: HTTPException
    ) -> JSONResponse:
        return JSONResponse(
            status_code=exc.status_code, content={"error": str(exc.detail)}
        )

    app.include_router(router)

    if STATIC_DIR.exists():
        app.mount("/static", StaticFiles(directory=str(STATIC_DIR)), name="static")

        @app.get("/", include_in_schema=False)
        async def serve_index() -> FileResponse:
            return FileResponse(STATIC_DIR / "index.html")

    return app
