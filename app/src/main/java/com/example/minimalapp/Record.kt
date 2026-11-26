package com.example.minimalapp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 支出 */
const val TYPE_EXPENSE = 0

/** 收入 */
const val TYPE_INCOME = 1

/** 转账：钱在方式之间搬运，既不是消费也不是收入，不计入任何收支合计 */
const val TYPE_TRANSFER = 2

/** 未指定付款方式时在界面上显示的文案（不可作为用户自建的标签） */
const val METHOD_UNSPECIFIED = "未指定"

/**
 * 一条账目。
 *
 * [cents] 用「分」为单位存 Long，不用 Double —— 浮点数做金额累加会出现
 * 0.1 + 0.2 = 0.30000000000000004 这类误差，记账软件里必须避免。
 *
 * [payMethod] 存方式名称本身而不是 ID：它只是一个标签，不需要跨表关联。
 * 空串表示「未指定」，用户在记账时可以不选。
 */
data class Record(
    val id: Long,
    val cents: Long,
    val type: Int,
    val category: String,
    val note: String,
    val ts: Long,
    val payMethod: String = "",
    /** 仅转账使用：钱转到的那个方式 */
    val toMethod: String = ""
) {
    val isExpense: Boolean get() = type == TYPE_EXPENSE
    val isIncome: Boolean get() = type == TYPE_INCOME
    val isTransfer: Boolean get() = type == TYPE_TRANSFER

    /** 用于界面展示：空串显示为「未指定」 */
    val methodLabel: String get() = payMethod.ifBlank { METHOD_UNSPECIFIED }
}

/**
 * 本地存储：SharedPreferences + JSON。
 *
 * 刻意不用 Room：记账数据量极小（一年几百条），几百条 JSON 全量读写耗时在毫秒级，
 * 而 Room 要引入 ksp 插件 + 三个依赖。极简目标下不值得。
 * 如果将来要按分类/月份做复杂查询，再迁移到 Room。
 *
 * 记录和付款方式分别存在两个 key 下，互不干扰。
 */
class RecordStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("integrals", Context.MODE_PRIVATE)

    // ---------------- 账目 ----------------

    /** 读取全部记录，按时间倒序（最新在最上面） */
    fun load(): List<Record> {
        val raw = prefs.getString(KEY_RECORDS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        Record(
                            id = o.optLong("id"),
                            cents = o.optLong("cents"),
                            type = o.optInt("type", TYPE_EXPENSE),
                            category = o.optString("category", "其他"),
                            note = o.optString("note", ""),
                            ts = o.optLong("ts"),
                            // 旧数据没有这些字段，读出来是空串
                            payMethod = o.optString("payMethod", ""),
                            toMethod = o.optString("toMethod", "")
                        )
                    )
                }
            }.sortedByDescending { it.ts }
        }.getOrDefault(emptyList())
    }

    /** 全量覆盖写入 */
    fun save(list: List<Record>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("cents", r.cents)
                    .put("type", r.type)
                    .put("category", r.category)
                    .put("note", r.note)
                    .put("ts", r.ts)
                    .put("payMethod", r.payMethod)
                    .put("toMethod", r.toMethod)
            )
        }
        prefs.edit().putString(KEY_RECORDS, arr.toString()).apply()
    }

    // ---------------- 付款方式 / 收入方式 ----------------

    /** 读取用户自建的方式列表；初始为空，用户不建也能正常记账 */
    fun loadMethods(): List<String> {
        val raw = prefs.getString(KEY_METHODS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveMethods(list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString(KEY_METHODS, arr.toString()).apply()
    }

    // ---------------- 预算 ----------------

    fun loadBudget(): BudgetConfig {
        val raw = prefs.getString(KEY_BUDGET, null) ?: return BudgetConfig()
        return runCatching {
            val o = JSONObject(raw)
            val planObj = o.optJSONObject("plan")
            val plan = LinkedHashMap<String, Long>()
            if (planObj != null) {
                planObj.keys().forEach { k ->
                    val v = planObj.optLong(k, -1L)
                    if (v > 0L) plan[k] = v
                }
            }
            BudgetConfig(
                enabled = o.optBoolean("enabled", false),
                periodType = o.optInt("periodType", PERIOD_MONTH),
                weekStart = o.optInt("weekStart", java.util.Calendar.MONDAY),
                mode = o.optInt("mode", BUDGET_MANUAL),
                fixedAmountCents = o.optLong("fixedAmountCents", 0L),
                plan = plan,
                customLengthDays = o.optInt("customLengthDays", 30),
                customAnchorDay = o.optInt("customAnchorDay", 0),
                skippedCount = o.optInt("skippedCount", 0),
                lastPromptedKey = o.optString("lastPromptedKey", "")
            )
        }.getOrDefault(BudgetConfig())
    }

    fun saveBudget(config: BudgetConfig) {
        val planObj = JSONObject()
        config.plan.forEach { (k, v) -> planObj.put(k, v) }
        val o = JSONObject()
            .put("enabled", config.enabled)
            .put("periodType", config.periodType)
            .put("weekStart", config.weekStart)
            .put("mode", config.mode)
            .put("fixedAmountCents", config.fixedAmountCents)
            .put("plan", planObj)
            .put("customLengthDays", config.customLengthDays)
            .put("customAnchorDay", config.customAnchorDay)
            .put("skippedCount", config.skippedCount)
            .put("lastPromptedKey", config.lastPromptedKey)
        prefs.edit().putString(KEY_BUDGET, o.toString()).apply()
    }

    private companion object {
        const val KEY_RECORDS = "records"
        const val KEY_METHODS = "payMethods"
        const val KEY_BUDGET = "budget"
    }
}

/** 金额格式化：1234 -> "¥12.34" */
fun formatYuan(cents: Long): String {
    val negative = cents < 0
    val abs = if (negative) -cents else cents
    val s = "¥%d.%02d".format(abs / 100, abs % 100)
    return if (negative) "-$s" else s
}

/**
 * 把用户输入的元字符串解析成分，不经过 Double，杜绝精度误差。
 * 输入已被界面正则限制为 `数字.最多两位`，这里只做防御性处理。
 */
fun parseYuanToCents(input: String): Long {
    if (input.isEmpty()) return 0L
    val parts = input.split(".")
    val yuan = parts[0].toLongOrNull() ?: 0L
    val frac = parts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0L
    return yuan * 100 + frac
}
