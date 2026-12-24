from __future__ import annotations

import hmac
from fastapi import APIRouter, Depends, File, Form, Header, Query, Request, Response, UploadFile
from fastapi.responses import JSONResponse

from app.errors import ApiError
from app.schemas import (
    CreateExpenseRequest,
    CreateFixedExpenseRequest,
    CreateIncomeRequest,
    CreateMonthRequest,
    CreateTemplateRequest,
    SyncRequest,
    UpdateDefaultJarsRequest,
    UpdateExpenseRequest,
    UpdateFixedExpenseRequest,
    UpdateIncomeRequest,
    UpdateMonthRequest,
    UpdateTemplateRequest,
)
from app.services.ledger_service import LedgerService
from app.services.mdns_service import SERVICE_TYPE, detect_lan_ipv4
from app.services.sync_service import SyncService
from app.services.xlsx_import import import_xlsx_bytes

LOCALHOST_HOSTS = {"127.0.0.1", "::1"}


def _is_localhost(request: Request) -> bool:
    client = request.client
    if client is None:
        return False
    return client.host in LOCALHOST_HOSTS


def _verify_token(request: Request, always_require: bool = False) -> None:
    if not always_require and _is_localhost(request):
        return
    expected = request.app.state.pairing_token
    provided = request.headers.get("X-Ledger-Token", "").strip()
    if not provided or not hmac.compare_digest(provided, expected):
        raise ApiError(401, "配對碼錯誤或缺少 X-Ledger-Token（401 Unauthorized）")


def require_local_or_token(request: Request) -> None:
    _verify_token(request, always_require=False)


def require_sync_token(request: Request) -> None:
    _verify_token(request, always_require=True)


def get_ledger_service(request: Request) -> LedgerService:
    return request.app.state.ledger_service


def get_sync_service(request: Request) -> SyncService:
    return request.app.state.sync_service


def _parse_bool(raw: str | bool | None, default: bool = False) -> bool:
    if raw is None:
        return default
    if isinstance(raw, bool):
        return raw
    val = raw.strip().lower()
    if val in {"1", "true", "yes", "on"}:
        return True
    if val in {"0", "false", "no", "off", ""}:
        return False
    raise ApiError(422, f"布林參數格式無效：{raw}")


router = APIRouter(prefix="/api")


@router.get("/health", dependencies=[Depends(require_local_or_token)])
def health() -> dict:
    return {"status": "ok"}


@router.get("/system-info", dependencies=[Depends(require_local_or_token)])
def system_info(request: Request) -> dict:
    return {
        "lan_ip": detect_lan_ipv4(),
        "port": request.app.state.port,
        "pairing_token": request.app.state.pairing_token,
        "service_type": SERVICE_TYPE,
    }


# --- Categories & Jars ---


@router.get("/categories", dependencies=[Depends(require_local_or_token)])
def list_categories(svc: LedgerService = Depends(get_ledger_service)) -> list[dict]:
    return svc.list_categories()


@router.get("/jars", dependencies=[Depends(require_local_or_token)])
def list_jars(svc: LedgerService = Depends(get_ledger_service)) -> list[dict]:
    return svc.list_jars()


@router.put("/jars", dependencies=[Depends(require_local_or_token)])
def update_jars(
    payload: UpdateDefaultJarsRequest,
    svc: LedgerService = Depends(get_ledger_service),
) -> list[dict]:
    return svc.update_default_jars(payload)


# --- Fixed Expense Templates ---


@router.get(
    "/fixed-expense-templates", dependencies=[Depends(require_local_or_token)]
)
def list_templates(svc: LedgerService = Depends(get_ledger_service)) -> list[dict]:
    return svc.list_templates()


@router.post(
    "/fixed-expense-templates",
    status_code=201,
    dependencies=[Depends(require_local_or_token)],
)
def create_template(
    payload: CreateTemplateRequest,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.create_template(payload)


@router.patch(
    "/fixed-expense-templates/{template_id}",
    dependencies=[Depends(require_local_or_token)],
)
def update_template(
    template_id: str,
    payload: UpdateTemplateRequest,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.update_template(template_id, payload)


@router.delete(
    "/fixed-expense-templates/{template_id}",
    dependencies=[Depends(require_local_or_token)],
)
def delete_template(
    template_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.delete_template(template_id)


# --- Months ---


@router.get("/months", dependencies=[Depends(require_local_or_token)])
def list_months(svc: LedgerService = Depends(get_ledger_service)) -> list[dict]:
    return svc.list_months()


@router.post("/months", dependencies=[Depends(require_local_or_token)])
def create_month(
    payload: CreateMonthRequest,
    response: Response,
    svc: LedgerService = Depends(get_ledger_service),
) -> JSONResponse:
    month_row, created = svc.create_or_get_month(payload)
    status_code = 201 if created else 200
    return JSONResponse(status_code=status_code, content=month_row)


@router.get("/months/{month_id}", dependencies=[Depends(require_local_or_token)])
def get_month(
    month_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.get_month_detail(month_id)


@router.patch("/months/{month_id}", dependencies=[Depends(require_local_or_token)])
def update_month(
    month_id: str,
    payload: UpdateMonthRequest,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.update_month(month_id, payload)


@router.delete("/months/{month_id}", dependencies=[Depends(require_local_or_token)])
def delete_month(
    month_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.delete_month(month_id)


@router.get(
    "/months/{month_id}/summary", dependencies=[Depends(require_local_or_token)]
)
def get_month_summary(
    month_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.get_month_summary(month_id)


@router.get(
    "/months/{month_id}/daily-expenses",
    dependencies=[Depends(require_local_or_token)],
)
def get_month_daily_expenses(
    month_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.get_month_daily_expenses(month_id)


@router.get(
    "/dashboard/monthly-trends",
    dependencies=[Depends(require_local_or_token)],
)
def get_dashboard_monthly_trends(
    start_month: str | None = Query(default=None),
    end_month: str | None = Query(default=None),
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.get_dashboard_monthly_trends(
        start_month=start_month,
        end_month=end_month,
    )


# --- Expenses ---


@router.get(
    "/months/{month_id}/expenses", dependencies=[Depends(require_local_or_token)]
)
def list_expenses(
    month_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> list[dict]:
    return svc.list_expenses(month_id)


@router.post(
    "/months/{month_id}/expenses",
    status_code=201,
    dependencies=[Depends(require_local_or_token)],
)
def create_expense(
    month_id: str,
    payload: CreateExpenseRequest,
    idempotency_key: str | None = Header(default=None, alias="Idempotency-Key"),
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.create_expense(month_id, payload, idempotency_key=idempotency_key)


@router.patch("/expenses/{expense_id}", dependencies=[Depends(require_local_or_token)])
def update_expense(
    expense_id: str,
    payload: UpdateExpenseRequest,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.update_expense(expense_id, payload)


@router.delete(
    "/expenses/{expense_id}", dependencies=[Depends(require_local_or_token)]
)
def delete_expense(
    expense_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.delete_expense(expense_id)


# --- Incomes ---


@router.get(
    "/months/{month_id}/incomes", dependencies=[Depends(require_local_or_token)]
)
def list_incomes(
    month_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> list[dict]:
    return svc.list_incomes(month_id)


@router.post(
    "/months/{month_id}/incomes",
    status_code=201,
    dependencies=[Depends(require_local_or_token)],
)
def create_income(
    month_id: str,
    payload: CreateIncomeRequest,
    idempotency_key: str | None = Header(default=None, alias="Idempotency-Key"),
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.create_income(month_id, payload, idempotency_key=idempotency_key)


@router.patch("/incomes/{income_id}", dependencies=[Depends(require_local_or_token)])
def update_income(
    income_id: str,
    payload: UpdateIncomeRequest,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.update_income(income_id, payload)


@router.delete("/incomes/{income_id}", dependencies=[Depends(require_local_or_token)])
def delete_income(
    income_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.delete_income(income_id)


# --- Month Fixed Expenses ---


@router.get(
    "/months/{month_id}/fixed-expenses", dependencies=[Depends(require_local_or_token)]
)
def list_fixed_expenses(
    month_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> list[dict]:
    return svc.list_fixed_expenses(month_id)


@router.post(
    "/months/{month_id}/fixed-expenses",
    status_code=201,
    dependencies=[Depends(require_local_or_token)],
)
def create_fixed_expense(
    month_id: str,
    payload: CreateFixedExpenseRequest,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.create_fixed_expense(month_id, payload)


@router.patch(
    "/fixed-expenses/{fixed_id}", dependencies=[Depends(require_local_or_token)]
)
def update_fixed_expense(
    fixed_id: str,
    payload: UpdateFixedExpenseRequest,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.update_fixed_expense(fixed_id, payload)


@router.delete(
    "/fixed-expenses/{fixed_id}", dependencies=[Depends(require_local_or_token)]
)
def delete_fixed_expense(
    fixed_id: str,
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    return svc.delete_fixed_expense(fixed_id)


# --- Excel Import ---


@router.post("/import/xlsx", dependencies=[Depends(require_local_or_token)])
async def import_xlsx(
    request: Request,
    file: UploadFile = File(...),
    dry_run_q: str | None = Query(default=None, alias="dry_run"),
    replace_q: str | None = Query(default=None, alias="replace"),
    dry_run_f: str | None = Form(default=None, alias="dry_run"),
    replace_f: str | None = Form(default=None, alias="replace"),
    svc: LedgerService = Depends(get_ledger_service),
) -> dict:
    dry_run = _parse_bool(dry_run_q if dry_run_q is not None else dry_run_f, False)
    replace = _parse_bool(replace_q if replace_q is not None else replace_f, False)
    file_bytes = await file.read()
    return import_xlsx_bytes(
        db=svc.db,
        file_bytes=file_bytes,
        filename=file.filename or "",
        dry_run=dry_run,
        replace=replace,
    )


# --- LAN Two-Way Sync ---


@router.post("/sync", dependencies=[Depends(require_sync_token)])
def sync_endpoint(
    payload: SyncRequest,
    sync_svc: SyncService = Depends(get_sync_service),
) -> dict:
    return sync_svc.process_sync(payload)
