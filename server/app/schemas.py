from __future__ import annotations

from typing import Literal
from pydantic import BaseModel, Field, StrictInt, model_validator


class JarRatioItem(BaseModel):
    id: str
    default_ratio_bp: StrictInt


class UpdateDefaultJarsRequest(BaseModel):
    jars: list[JarRatioItem] | None = None
    ratios: dict[str, StrictInt] | None = None

    @model_validator(mode="after")
    def validate_one_provided(self) -> UpdateDefaultJarsRequest:
        if self.jars is None and self.ratios is None:
            raise ValueError("請提供 jars 或 ratios 欄位")
        return self


class CreateTemplateRequest(BaseModel):
    name: str
    default_budget: StrictInt
    sort_order: StrictInt | None = None
    active: StrictInt | bool = 1


class UpdateTemplateRequest(BaseModel):
    name: str | None = None
    default_budget: StrictInt | None = None
    sort_order: StrictInt | None = None
    active: StrictInt | bool | None = None


class CreateMonthRequest(BaseModel):
    year: StrictInt
    month: StrictInt


class JarAllocationPatchItem(BaseModel):
    jar_id: str
    ratio_bp: StrictInt


class UpdateMonthRequest(BaseModel):
    dream_actual: StrictInt | None = None
    jar_allocations: list[JarAllocationPatchItem] | dict[str, StrictInt] | None = None


class CreateExpenseRequest(BaseModel):
    spent_on: str | None = None
    category_id: str
    title: str
    amount: StrictInt


class UpdateExpenseRequest(BaseModel):
    spent_on: str | None = None
    category_id: str | None = None
    title: str | None = None
    amount: StrictInt | None = None


class CreateIncomeRequest(BaseModel):
    received_on: str | None = None
    title: str
    amount: StrictInt


class UpdateIncomeRequest(BaseModel):
    received_on: str | None = None
    title: str | None = None
    amount: StrictInt | None = None


class CreateFixedExpenseRequest(BaseModel):
    name: str
    budget_amount: StrictInt
    actual_amount: StrictInt | None = None
    sort_order: StrictInt | None = None


class UpdateFixedExpenseRequest(BaseModel):
    name: str | None = None
    budget_amount: StrictInt | None = None
    actual_amount: StrictInt | None = None
    sort_order: StrictInt | None = None


# --- Sync Schemas (matching Android SyncModels.kt 1:1) ---


class JarSyncRecord(BaseModel):
    id: str
    name: str
    default_ratio_bp: StrictInt
    actual_mode: Literal["categories", "manual"]
    sort_order: StrictInt
    updated_at: str
    revision: StrictInt = 1


class FixedExpenseTemplateSyncRecord(BaseModel):
    id: str
    name: str
    default_budget: StrictInt
    sort_order: StrictInt
    active: StrictInt = 1
    updated_at: str
    deleted_at: str | None = None
    revision: StrictInt = 1


class MonthSyncRecord(BaseModel):
    id: str
    year: StrictInt
    month: StrictInt
    dream_actual: StrictInt = 0
    created_at: str
    updated_at: str
    deleted_at: str | None = None
    revision: StrictInt = 1


class JarAllocationSyncRecord(BaseModel):
    id: str
    month_id: str
    jar_id: str
    ratio_bp: StrictInt
    updated_at: str
    deleted_at: str | None = None
    revision: StrictInt = 1


class MonthFixedExpenseSyncRecord(BaseModel):
    id: str
    month_id: str
    template_id: str | None = None
    name: str
    budget_amount: StrictInt
    actual_amount: StrictInt
    sort_order: StrictInt
    updated_at: str
    deleted_at: str | None = None
    revision: StrictInt = 1


class ExpenseEntrySyncRecord(BaseModel):
    id: str
    month_id: str
    spent_on: str
    category_id: str
    title: str
    amount: StrictInt
    sort_order: StrictInt
    updated_at: str
    deleted_at: str | None = None
    revision: StrictInt = 1


class IncomeEntrySyncRecord(BaseModel):
    id: str
    month_id: str
    received_on: str
    title: str
    amount: StrictInt
    sort_order: StrictInt
    updated_at: str
    deleted_at: str | None = None
    revision: StrictInt = 1


class SyncChangesPayload(BaseModel):
    jars: list[JarSyncRecord] = Field(default_factory=list)
    fixed_expense_templates: list[FixedExpenseTemplateSyncRecord] = Field(
        default_factory=list
    )
    months: list[MonthSyncRecord] = Field(default_factory=list)
    jar_allocations: list[JarAllocationSyncRecord] = Field(default_factory=list)
    month_fixed_expenses: list[MonthFixedExpenseSyncRecord] = Field(
        default_factory=list
    )
    expense_entries: list[ExpenseEntrySyncRecord] = Field(default_factory=list)
    income_entries: list[IncomeEntrySyncRecord] = Field(default_factory=list)


class SyncRequest(BaseModel):
    device_id: str
    sync_id: str
    client_time: str
    last_synced_at: str | None = None
    changes: SyncChangesPayload


class SyncResponse(BaseModel):
    server_time: str
    clock_skew_ms: int
    merged_records: SyncChangesPayload
