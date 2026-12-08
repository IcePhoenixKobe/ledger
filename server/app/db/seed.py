from __future__ import annotations

SEED_UPDATED_AT = "1970-01-01T00:00:00.000Z"

JAR_FREEDOM = "freedom"
JAR_EDUCATION = "education"
JAR_DREAM = "dream"
JAR_PLAY = "play"
JAR_LIVING = "living"
JAR_CHARITY = "charity"

TEMPLATE_FILIAL_UUID = "00000000-0000-4000-8000-000000000001"
TEMPLATE_LOAN_UUID = "00000000-0000-4000-8000-000000000002"

DEFAULT_JARS = [
    {
        "id": JAR_FREEDOM,
        "name": "財務自由罐",
        "default_ratio_bp": 5000,
        "actual_mode": "categories",
        "sort_order": 1,
        "updated_at": SEED_UPDATED_AT,
        "revision": 1,
    },
    {
        "id": JAR_EDUCATION,
        "name": "教育罐",
        "default_ratio_bp": 500,
        "actual_mode": "categories",
        "sort_order": 2,
        "updated_at": SEED_UPDATED_AT,
        "revision": 1,
    },
    {
        "id": JAR_DREAM,
        "name": "夢想基金罐",
        "default_ratio_bp": 300,
        "actual_mode": "manual",
        "sort_order": 3,
        "updated_at": SEED_UPDATED_AT,
        "revision": 1,
    },
    {
        "id": JAR_PLAY,
        "name": "玩樂罐",
        "default_ratio_bp": 200,
        "actual_mode": "categories",
        "sort_order": 4,
        "updated_at": SEED_UPDATED_AT,
        "revision": 1,
    },
    {
        "id": JAR_LIVING,
        "name": "生活費罐",
        "default_ratio_bp": 3900,
        "actual_mode": "categories",
        "sort_order": 5,
        "updated_at": SEED_UPDATED_AT,
        "revision": 1,
    },
    {
        "id": JAR_CHARITY,
        "name": "慈善捐贈罐",
        "default_ratio_bp": 100,
        "actual_mode": "categories",
        "sort_order": 6,
        "updated_at": SEED_UPDATED_AT,
        "revision": 1,
    },
]

DEFAULT_CATEGORIES = [
    {"id": "food", "name": "餐飲", "jar_id": JAR_LIVING, "sort_order": 1},
    {"id": "shopping", "name": "購物", "jar_id": JAR_LIVING, "sort_order": 2},
    {"id": "living", "name": "生活", "jar_id": JAR_LIVING, "sort_order": 3},
    {"id": "transport", "name": "交通", "jar_id": JAR_LIVING, "sort_order": 4},
    {"id": "entertainment", "name": "娛樂", "jar_id": JAR_PLAY, "sort_order": 5},
    {"id": "medical", "name": "醫療", "jar_id": JAR_LIVING, "sort_order": 6},
    {"id": "investment", "name": "投資", "jar_id": JAR_FREEDOM, "sort_order": 7},
    {"id": "learning", "name": "學習", "jar_id": JAR_EDUCATION, "sort_order": 8},
    {"id": "charity", "name": "慈善", "jar_id": JAR_CHARITY, "sort_order": 9},
]

DEFAULT_FIXED_EXPENSE_TEMPLATES = [
    {
        "id": TEMPLATE_FILIAL_UUID,
        "name": "孝親費",
        "default_budget": 5000,
        "sort_order": 1,
        "active": 1,
        "updated_at": SEED_UPDATED_AT,
        "deleted_at": None,
        "revision": 1,
    },
    {
        "id": TEMPLATE_LOAN_UUID,
        "name": "就學貸款",
        "default_budget": 0,
        "sort_order": 2,
        "active": 1,
        "updated_at": SEED_UPDATED_AT,
        "deleted_at": None,
        "revision": 1,
    },
]
