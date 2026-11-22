package com.example.minimalapp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 支出 */
const val TYPE_EXPENSE = 0

/** 收入 */
const val TYPE_INCOME = 1

/**
 * 一条账目。
 *
 * [cents] 用「分」为单位存 Long，不用 Double —— 浮点数做金额累加会出现
 * 0.1 + 0.2 = 0.30000000000000004 这类误差，记账软件里必须避免。
 */
data class Record(
    val id: Long,
    val cents: Long,
    val type: Int,
    val category: String,
    val note: String,
    val ts: Long
) {
    val isExpense: Boolean get() = type == TYPE_EXPENSE
}

/**
 * 本地存储：SharedPreferences + JSON。
 *
 * 刻意不用 Room：记账数据量极小（一年几百条），几百条 JSON 全量读写耗时在毫秒级，
 * 而 Room 要引入 ksp 插件 + 三个依赖。极简目标下不值得。
 * 如果将来要按分类/月份做复杂查询，再迁移到 Room。
 */
class RecordStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("ledger", Context.MODE_PRIVATE)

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
                            ts = o.optLong("ts")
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
            )
        }
        prefs.edit().putString(KEY_RECORDS, arr.toString()).apply()
    }

    private companion object {
        const val KEY_RECORDS = "records"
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
