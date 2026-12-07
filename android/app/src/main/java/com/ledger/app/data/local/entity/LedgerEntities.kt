package com.ledger.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "jars")
data class JarEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    @SerialName("default_ratio_bp")
    @ColumnInfo(name = "default_ratio_bp")
    val defaultRatioBp: Int,
    @SerialName("actual_mode")
    @ColumnInfo(name = "actual_mode")
    val actualMode: String,
    @SerialName("sort_order")
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @SerialName("updated_at")
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    val revision: Int = 1
)

@Serializable
@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = JarEntity::class,
            parentColumns = ["id"],
            childColumns = ["jar_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["name"], unique = true),
        Index(value = ["jar_id"])
    ]
)
data class CategoryEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    @SerialName("jar_id")
    @ColumnInfo(name = "jar_id")
    val jarId: String,
    @SerialName("sort_order")
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int
)

@Serializable
@Entity(tableName = "fixed_expense_templates")
data class FixedExpenseTemplateEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    @SerialName("default_budget")
    @ColumnInfo(name = "default_budget")
    val defaultBudget: Int,
    @SerialName("sort_order")
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    val active: Int = 1,
    @SerialName("updated_at")
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @SerialName("deleted_at")
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    val revision: Int = 1
)

@Serializable
@Entity(
    tableName = "months",
    indices = [Index(value = ["year", "month"])]
)
data class MonthEntity(
    @PrimaryKey
    val id: String,
    val year: Int,
    val month: Int,
    @SerialName("dream_actual")
    @ColumnInfo(name = "dream_actual")
    val dreamActual: Int = 0,
    @SerialName("created_at")
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @SerialName("updated_at")
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @SerialName("deleted_at")
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    val revision: Int = 1
)

@Serializable
@Entity(
    tableName = "jar_allocations",
    foreignKeys = [
        ForeignKey(
            entity = MonthEntity::class,
            parentColumns = ["id"],
            childColumns = ["month_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = JarEntity::class,
            parentColumns = ["id"],
            childColumns = ["jar_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["month_id", "jar_id"], unique = true),
        Index(value = ["jar_id"])
    ]
)
data class JarAllocationEntity(
    @PrimaryKey
    val id: String,
    @SerialName("month_id")
    @ColumnInfo(name = "month_id")
    val monthId: String,
    @SerialName("jar_id")
    @ColumnInfo(name = "jar_id")
    val jarId: String,
    @SerialName("ratio_bp")
    @ColumnInfo(name = "ratio_bp")
    val ratioBp: Int,
    @SerialName("updated_at")
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @SerialName("deleted_at")
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    val revision: Int = 1
)

@Serializable
@Entity(
    tableName = "month_fixed_expenses",
    foreignKeys = [
        ForeignKey(
            entity = MonthEntity::class,
            parentColumns = ["id"],
            childColumns = ["month_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = FixedExpenseTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["template_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["month_id"]),
        Index(value = ["template_id"])
    ]
)
data class MonthFixedExpenseEntity(
    @PrimaryKey
    val id: String,
    @SerialName("month_id")
    @ColumnInfo(name = "month_id")
    val monthId: String,
    @SerialName("template_id")
    @ColumnInfo(name = "template_id")
    val templateId: String? = null,
    val name: String,
    @SerialName("budget_amount")
    @ColumnInfo(name = "budget_amount")
    val budgetAmount: Int,
    @SerialName("actual_amount")
    @ColumnInfo(name = "actual_amount")
    val actualAmount: Int,
    @SerialName("sort_order")
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @SerialName("updated_at")
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @SerialName("deleted_at")
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    val revision: Int = 1
)

@Serializable
@Entity(
    tableName = "expense_entries",
    foreignKeys = [
        ForeignKey(
            entity = MonthEntity::class,
            parentColumns = ["id"],
            childColumns = ["month_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["month_id", "spent_on"]),
        Index(value = ["category_id"])
    ]
)
data class ExpenseEntryEntity(
    @PrimaryKey
    val id: String,
    @SerialName("month_id")
    @ColumnInfo(name = "month_id")
    val monthId: String,
    @SerialName("spent_on")
    @ColumnInfo(name = "spent_on")
    val spentOn: String,
    @SerialName("category_id")
    @ColumnInfo(name = "category_id")
    val categoryId: String,
    val title: String,
    val amount: Int,
    @SerialName("sort_order")
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @SerialName("updated_at")
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @SerialName("deleted_at")
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    val revision: Int = 1
)

@Serializable
@Entity(
    tableName = "income_entries",
    foreignKeys = [
        ForeignKey(
            entity = MonthEntity::class,
            parentColumns = ["id"],
            childColumns = ["month_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["month_id", "received_on"])
    ]
)
data class IncomeEntryEntity(
    @PrimaryKey
    val id: String,
    @SerialName("month_id")
    @ColumnInfo(name = "month_id")
    val monthId: String,
    @SerialName("received_on")
    @ColumnInfo(name = "received_on")
    val receivedOn: String,
    val title: String,
    val amount: Int,
    @SerialName("sort_order")
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @SerialName("updated_at")
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @SerialName("deleted_at")
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    val revision: Int = 1
)
