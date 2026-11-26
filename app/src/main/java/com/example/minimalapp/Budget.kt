package com.example.minimalapp

import java.util.Calendar

/** 周期类型：自然月（每月 1 号起） */
const val PERIOD_MONTH = 0

/** 周期类型：周（起点由用户指定） */
const val PERIOD_WEEK = 1

/** 预算方式：自动恒定（每个周期用同一个金额） */
const val BUDGET_FIXED = 0

/** 预算方式：手动逐期填写 */
const val BUDGET_MANUAL = 1

/**
 * 预算配置。
 *
 * 核心约定：预算只管「这个周期最多花多少」，**与收入无关**。
 * 收入再多也不会放宽预算，超支就是超支。
 *
 * [plan] 的键是「周期起始日」的 yyyyMMdd 字符串。用起始日而不是周期序号，
 * 好处是月、周两种周期可以共用一套存取逻辑，不用为每种周期单独写一套。
 */
data class BudgetConfig(
    val enabled: Boolean = false,
    val periodType: Int = PERIOD_MONTH,
    /** 周起点，取 Calendar.MONDAY 或 Calendar.SUNDAY，仅 PERIOD_WEEK 时有意义 */
    val weekStart: Int = Calendar.MONDAY,
    val mode: Int = BUDGET_MANUAL,
    val fixedAmountCents: Long = 0L,
    val plan: Map<String, Long> = emptyMap(),
    /** 连续未填次数；达到 2 次就自动关闭预算，不再打扰 */
    val skippedCount: Int = 0,
    /** 上次弹窗针对的周期 key，用来避免同一天反复弹 */
    val lastPromptedKey: String = ""
) {
    /** 当前配置下有没有可用的预算（没填就等于没设预算，不能当成 0 元处理） */
    val hasAnyBudget: Boolean
        get() = when (mode) {
            BUDGET_FIXED -> fixedAmountCents > 0
            else -> plan.isNotEmpty()
        }
}

/** 某天所在周期的区间，返回 (起始日, 结束日)，都是 yyyyMMdd */
fun periodRangeOf(dayKey: Int, config: BudgetConfig): Pair<Int, Int> {
    val y = dayKey / 10000
    val m = (dayKey / 100) % 100
    val d = dayKey % 100
    val c = Calendar.getInstance()
    c.set(y, m - 1, d, 12, 0, 0)

    return if (config.periodType == PERIOD_MONTH) {
        val start = y * 10000 + m * 100 + 1
        val lastDay = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        start to (y * 10000 + m * 100 + lastDay)
    } else {
        // Calendar 里周日=1、周一=2…，先算今天离本周起点差几天
        val dow = c.get(Calendar.DAY_OF_WEEK)
        val diff = (dow - config.weekStart + 7) % 7
        c.add(Calendar.DAY_OF_MONTH, -diff)
        val start = c.get(Calendar.YEAR) * 10000 +
            (c.get(Calendar.MONTH) + 1) * 100 +
            c.get(Calendar.DAY_OF_MONTH)
        c.add(Calendar.DAY_OF_MONTH, 6)
        val end = c.get(Calendar.YEAR) * 10000 +
            (c.get(Calendar.MONTH) + 1) * 100 +
            c.get(Calendar.DAY_OF_MONTH)
        start to end
    }
}

/** 周期标识：直接用起始日，月/周通用 */
fun periodKeyOf(dayKey: Int, config: BudgetConfig): String =
    periodRangeOf(dayKey, config).first.toString()

/**
 * 该周期的预算金额（分）。返回 null 表示「未设置」——
 * 未设置和 0 元必须区分，否则会天天判定超支。
 */
fun budgetAmountOf(periodKey: String, config: BudgetConfig): Long? = when (config.mode) {
    BUDGET_FIXED -> config.fixedAmountCents.takeIf { it > 0L }
    else -> config.plan[periodKey]?.takeIf { it > 0L }
}

/** 从某天起往后列 [count] 个周期，用于手动填写列表 */
fun nextPeriods(fromDayKey: Int, config: BudgetConfig, count: Int): List<Pair<Int, Int>> {
    val out = ArrayList<Pair<Int, Int>>(count)
    var cursor = fromDayKey
    repeat(count) {
        val range = periodRangeOf(cursor, config)
        out.add(range)
        cursor = shiftDayKey(range.second, 1)
    }
    return out
}

/** 紧接在 [current] 之后的那个周期 */
fun nextPeriodRange(current: Pair<Int, Int>, config: BudgetConfig): Pair<Int, Int> =
    periodRangeOf(shiftDayKey(current.second, 1), config)

/** 日期加减天数（本文件自用，避免和界面层的同名函数耦合） */
private fun shiftDayKey(dayKey: Int, delta: Int): Int {
    val c = Calendar.getInstance()
    c.set(dayKey / 10000, (dayKey / 100) % 100 - 1, dayKey % 100, 12, 0, 0)
    c.add(Calendar.DAY_OF_MONTH, delta)
    return c.get(Calendar.YEAR) * 10000 +
        (c.get(Calendar.MONTH) + 1) * 100 +
        c.get(Calendar.DAY_OF_MONTH)
}

/** 周期区间的展示文案：11月1日 - 11月30日 / 11月24日 - 11月30日（跨年时带上年份） */
fun periodLabel(range: Pair<Int, Int>): String {
    val (s, e) = range
    val sy = s / 10000
    val sm = (s / 100) % 100
    val sd = s % 100
    val ey = e / 10000
    val em = (e / 100) % 100
    val ed = e % 100
    return if (sy == ey) {
        "${sm}月${sd}日 - ${em}月${ed}日"
    } else {
        "${sy}年${sm}月${sd}日 - ${ey}年${em}月${ed}日"
    }
}
