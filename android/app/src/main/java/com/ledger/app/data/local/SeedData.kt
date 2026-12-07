package com.ledger.app.data.local

import com.ledger.app.data.local.entity.CategoryEntity
import com.ledger.app.data.local.entity.FixedExpenseTemplateEntity
import com.ledger.app.data.local.entity.JarEntity

object SeedData {
    const val SEED_UPDATED_AT = "1970-01-01T00:00:00.000Z"

    const val JAR_FREEDOM = "freedom"
    const val JAR_EDUCATION = "education"
    const val JAR_DREAM = "dream"
    const val JAR_PLAY = "play"
    const val JAR_LIVING = "living"
    const val JAR_CHARITY = "charity"

    const val CATEGORY_FOOD = "food"

    const val TEMPLATE_FILIAL_UUID = "00000000-0000-4000-8000-000000000001"
    const val TEMPLATE_LOAN_UUID = "00000000-0000-4000-8000-000000000002"

    val defaultJars = listOf(
        JarEntity(
            id = JAR_FREEDOM,
            name = "財務自由罐",
            defaultRatioBp = 5000,
            actualMode = "categories",
            sortOrder = 1,
            updatedAt = SEED_UPDATED_AT,
            revision = 1
        ),
        JarEntity(
            id = JAR_EDUCATION,
            name = "教育罐",
            defaultRatioBp = 500,
            actualMode = "categories",
            sortOrder = 2,
            updatedAt = SEED_UPDATED_AT,
            revision = 1
        ),
        JarEntity(
            id = JAR_DREAM,
            name = "夢想基金罐",
            defaultRatioBp = 300,
            actualMode = "manual",
            sortOrder = 3,
            updatedAt = SEED_UPDATED_AT,
            revision = 1
        ),
        JarEntity(
            id = JAR_PLAY,
            name = "玩樂罐",
            defaultRatioBp = 200,
            actualMode = "categories",
            sortOrder = 4,
            updatedAt = SEED_UPDATED_AT,
            revision = 1
        ),
        JarEntity(
            id = JAR_LIVING,
            name = "生活費罐",
            defaultRatioBp = 3900,
            actualMode = "categories",
            sortOrder = 5,
            updatedAt = SEED_UPDATED_AT,
            revision = 1
        ),
        JarEntity(
            id = JAR_CHARITY,
            name = "慈善捐贈罐",
            defaultRatioBp = 100,
            actualMode = "categories",
            sortOrder = 6,
            updatedAt = SEED_UPDATED_AT,
            revision = 1
        )
    )

    val defaultCategories = listOf(
        CategoryEntity(id = "food", name = "餐飲", jarId = JAR_LIVING, sortOrder = 1),
        CategoryEntity(id = "shopping", name = "購物", jarId = JAR_LIVING, sortOrder = 2),
        CategoryEntity(id = "living", name = "生活", jarId = JAR_LIVING, sortOrder = 3),
        CategoryEntity(id = "transport", name = "交通", jarId = JAR_LIVING, sortOrder = 4),
        CategoryEntity(id = "entertainment", name = "娛樂", jarId = JAR_PLAY, sortOrder = 5),
        CategoryEntity(id = "medical", name = "醫療", jarId = JAR_LIVING, sortOrder = 6),
        CategoryEntity(id = "investment", name = "投資", jarId = JAR_FREEDOM, sortOrder = 7),
        CategoryEntity(id = "learning", name = "學習", jarId = JAR_EDUCATION, sortOrder = 8),
        CategoryEntity(id = "charity", name = "慈善", jarId = JAR_CHARITY, sortOrder = 9)
    )

    val defaultFixedExpenseTemplates = listOf(
        FixedExpenseTemplateEntity(
            id = TEMPLATE_FILIAL_UUID,
            name = "孝親費",
            defaultBudget = 5000,
            sortOrder = 1,
            active = 1,
            updatedAt = SEED_UPDATED_AT,
            deletedAt = null,
            revision = 1
        ),
        FixedExpenseTemplateEntity(
            id = TEMPLATE_LOAN_UUID,
            name = "就學貸款",
            defaultBudget = 0,
            sortOrder = 2,
            active = 1,
            updatedAt = SEED_UPDATED_AT,
            deletedAt = null,
            revision = 1
        )
    )
}
