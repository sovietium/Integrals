package com.example.minimalapp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Calendar

/**
 * 详细信息：按区间看各分类的收支累计。
 *
 * 刻意只给累计，不复述逐条流水——逐条在首页已经能看，这里再列一遍没有信息增量。
 * 转账不计入任何一栏，它不是消费也不是收入。
 */
@Composable
fun DetailScreen(
    records: List<Record>,
    initialDay: Int,
    onDismiss: () -> Unit
) {
    var monthly by remember { mutableStateOf(true) }
    var monthKey by remember { mutableIntStateOf(initialDay / 100) }
    var customStart by remember { mutableIntStateOf(initialDay) }
    var customEnd by remember { mutableIntStateOf(initialDay) }
    // 0 = 没在选；1 = 选开始日；2 = 选结束日
    var picking by remember { mutableIntStateOf(0) }

    val range = if (monthly) monthRange(monthKey) else customStart to customEnd
    val inRange = remember(records, range) {
        records.filter { dayOf(it.ts) in range.first..range.second }
    }

    val expenseTotal = inRange.filter { it.isExpense }.sumOf { it.cents }
    val incomeTotal = inRange.filter { it.isIncome }.sumOf { it.cents }
    val net = incomeTotal - expenseTotal

    var byMethod by remember { mutableStateOf(false) }

    val expenseGroups = remember(inRange, byMethod) {
        if (byMethod) groupByMethod(inRange, TYPE_EXPENSE) else groupByCategory(inRange, TYPE_EXPENSE)
    }
    val incomeGroups = remember(inRange, byMethod) {
        if (byMethod) groupByMethod(inRange, TYPE_INCOME) else groupByCategory(inRange, TYPE_INCOME)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回"
                    )
                }
                Text(
                    text = "详细信息",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = monthly,
                        onClick = { monthly = true },
                        label = { Text("自然月") }
                    )
                    FilterChip(
                        selected = !monthly,
                        onClick = { monthly = false },
                        label = { Text("自定义区间") }
                    )
                }

                Spacer(Modifier.height(12.dp))

                if (monthly) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { monthKey = shiftMonthKey(monthKey, -1) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "上一月"
                            )
                        }
                        Text(
                            text = "${monthKey / 100}年${monthKey % 100}月",
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(
                            onClick = { monthKey = shiftMonthKey(monthKey, 1) },
                            enabled = monthKey < todayDayKey() / 100
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "下一月",
                                tint = if (monthKey < todayDayKey() / 100) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RangeButton(
                            text = shortDayLabel(customStart),
                            modifier = Modifier.weight(1f)
                        ) { picking = 1 }
                        Text("-", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RangeButton(
                            text = shortDayLabel(customEnd),
                            modifier = Modifier.weight(1f)
                        ) { picking = 2 }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // 区间汇总
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = "${shortDayLabel(range.first)} - ${shortDayLabel(range.second)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            SummaryItem("支出", formatYuan(expenseTotal))
                            SummaryItem("收入", formatYuan(incomeTotal), INCOME_GREEN)
                            SummaryItem(
                                "结余",
                                formatSigned(net),
                                if (net < 0L) MaterialTheme.colorScheme.onSurface else INCOME_GREEN
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                // 切换汇总维度：按分类，还是按付款方式
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !byMethod,
                        onClick = { byMethod = false },
                        label = { Text("按分类") }
                    )
                    FilterChip(
                        selected = byMethod,
                        onClick = { byMethod = true },
                        label = { Text("按方式") }
                    )
                }

                Spacer(Modifier.height(16.dp))

                if (expenseGroups.isEmpty() && incomeGroups.isEmpty()) {
                    Text(
                        text = "这个区间没有记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    if (expenseGroups.isNotEmpty()) {
                        CategorySection(
                            title = if (byMethod) "支出 · 按方式" else "支出构成",
                            items = expenseGroups,
                            total = expenseTotal
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                    if (incomeGroups.isNotEmpty()) {
                        CategorySection(
                            title = if (byMethod) "收入 · 按方式" else "收入构成",
                            items = incomeGroups,
                            total = incomeTotal
                        )
                    }
                }
            }
        }
    }

    if (picking != 0) {
        CalendarSheet(
            initialDay = if (picking == 1) customStart else customEnd,
            todayKey = todayDayKey(),
            daysWithRecords = remember(records) { records.mapTo(HashSet()) { dayOf(it.ts) } },
            onPick = {
                if (picking == 1) {
                    customStart = it
                    if (customEnd < it) customEnd = it
                } else {
                    customEnd = it
                    if (it < customStart) customStart = it
                }
                picking = 0
            },
            onDismiss = { picking = 0 }
        )
    }
}

@Composable
private fun SummaryItem(label: String, value: String, color: androidx.compose.ui.graphics.Color? = null) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = color ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun RangeButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}

/** 一个分类的构成：名称 + 金额 + 占比条；extra 用于显示转账附加信息 */
@Composable
private fun CategorySection(
    title: String,
    items: List<GroupItem>,
    total: Long
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(10.dp))

        items.forEach { item ->
            val ratio = if (total > 0L) item.amount.toFloat() / total.toFloat() else 0f
            Column(Modifier.padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name.ifBlank { "未分类" },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = formatYuan(item.amount),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (item.extra != null) {
                            Text(
                                text = item.extra,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${(ratio * 100).toInt()}%",
                        modifier = Modifier.width(38.dp),
                        textAlign = TextAlign.End,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}

/** 汇总列表里的一行：名称、真实消费/收入金额、以及可选的附加说明 */
private data class GroupItem(
    val name: String,
    val amount: Long,
    val extra: String? = null
)

/** 按分类汇总某一类型（支出/收入）的金额，降序 */
private fun groupByCategory(records: List<Record>, type: Int): List<GroupItem> =
    records.filter { it.type == type }
        .groupBy { it.category }
        .map { (c, list) -> GroupItem(c, list.sumOf { it.cents }) }
        .sortedByDescending { it.amount }

/**
 * 按付款方式汇总。没选方式的归到「未指定」，不让它们消失。
 *
 * 转账单独处理：它不计入消费金额（条形和占比只看真实消费，与上面的汇总卡片对得上），
 * 但会以「转出 / 转入」的形式附在对应方式后面，这样能看出钱在方式之间的流动。
 */
private fun groupByMethod(records: List<Record>, type: Int): List<GroupItem> {
    val consumed = records.filter { it.type == type }
        .groupBy { it.payMethod.ifBlank { METHOD_UNSPECIFIED } }
        .mapValues { (_, list) -> list.sumOf { it.cents } }

    // 支出维度看「从哪个方式转出」，收入维度看「转入哪个方式」
    val transferName: (Record) -> String = if (type == TYPE_EXPENSE) {
        { it.payMethod.ifBlank { METHOD_UNSPECIFIED } }
    } else {
        { it.toMethod.ifBlank { METHOD_UNSPECIFIED } }
    }
    val transferred = records.filter { it.isTransfer }
        .groupBy(transferName)
        .mapValues { (_, list) -> list.sumOf { it.cents } }

    return (consumed.keys + transferred.keys).map { name ->
        val extra = transferred[name]?.let {
            if (type == TYPE_EXPENSE) "转出 ${formatYuan(it)}" else "转入 ${formatYuan(it)}"
        }
        GroupItem(name, consumed[name] ?: 0L, extra)
    }.sortedByDescending { it.amount }
}

/** 某个月的区间 */
private fun monthRange(monthKey: Int): Pair<Int, Int> {
    val y = monthKey / 100
    val m = monthKey % 100
    val c = Calendar.getInstance()
    c.set(y, m - 1, 1, 12, 0, 0)
    val last = c.getActualMaximum(Calendar.DAY_OF_MONTH)
    return (y * 10000 + m * 100 + 1) to (y * 10000 + m * 100 + last)
}

private fun shiftMonthKey(monthKey: Int, delta: Int): Int {
    val c = Calendar.getInstance()
    c.set(monthKey / 100, monthKey % 100 - 1, 1, 12, 0, 0)
    c.add(Calendar.MONTH, delta)
    return c.get(Calendar.YEAR) * 100 + (c.get(Calendar.MONTH) + 1)
}
