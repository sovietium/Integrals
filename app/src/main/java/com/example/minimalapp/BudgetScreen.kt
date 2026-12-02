package com.example.minimalapp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Calendar

/**
 * 预算页（全屏）。
 *
 * 预算只约束支出，和收入没有任何关系——收入再多也不会放宽额度。
 * 转账不计入消耗，因为它不是消费。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetScreen(
    config: BudgetConfig,
    records: List<Record>,
    viewDay: Int,
    onConfigChange: (BudgetConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val range = remember(viewDay, config) { periodRangeOf(viewDay, config) }
    val periodKey = range.first.toString()
    val budget = budgetAmountOf(periodKey, config)
    val spent = remember(records, range) {
        records.filter { it.isExpense && dayOf(it.ts) in range.first..range.second }
            .sumOf { it.cents }
    }

    var editingPeriod by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var editingText by remember { mutableStateOf("") }
    var pickingAnchor by remember { mutableStateOf(false) }
    // 临时追加当期预算
    var addingBudget by remember { mutableStateOf(false) }
    var addText by remember { mutableStateOf("") }

    // 周期基础一改（类型或周起点），已填的一切立即作废
    fun apply(newConfig: BudgetConfig) {
        // 周期基础（类型、周起点、自定义长度/锚点）任一变化，已填的一切立即作废
        val periodChanged = newConfig.periodType != config.periodType ||
            (newConfig.periodType == PERIOD_WEEK && newConfig.weekStart != config.weekStart) ||
            (newConfig.periodType == PERIOD_CUSTOM &&
                (newConfig.customLengthDays != config.customLengthDays ||
                    newConfig.customAnchorDay != config.customAnchorDay))
        onConfigChange(
            if (periodChanged) {
                newConfig.copy(plan = emptyMap(), fixedAmountCents = 0L)
            } else {
                newConfig
            }
        )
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
            // 顶栏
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
                    text = "预算",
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
                // ---------- 当前周期概览 ----------
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = periodLabel(range),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))

                        if (budget == null) {
                            Text(
                                text = "本周期未设置预算",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val remaining = budget - spent
                            val over = remaining < 0L
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = if (over) "超支 ${formatYuan(-remaining)}" else "剩 ${formatYuan(remaining)}",
                                    style = MaterialTheme.typography.headlineSmall,
                                    // 超支是硬指标，用红但不用加粗
                                    color = if (over) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "已花 ${formatYuan(spent)} / 预算 ${formatYuan(budget)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = {
                                    if (budget <= 0L) 0f
                                    else (spent.toFloat() / budget.toFloat()).coerceIn(0f, 1f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = if (over) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                trackColor = MaterialTheme.colorScheme.surface
                            )

                            Spacer(Modifier.height(12.dp))

                            // 只给这一期加，不改规则：写进 plan，下一期自动回到原额度
                            OutlinedButton(
                                onClick = {
                                    addText = ""
                                    addingBudget = true
                                }
                            ) {
                                Text("追加预算")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                // ---------- 周期 ----------
                SectionTitle("周期")
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = config.periodType == PERIOD_MONTH,
                        onClick = { apply(config.copy(periodType = PERIOD_MONTH)) },
                        label = { Text("自然月") }
                    )
                    FilterChip(
                        selected = config.periodType == PERIOD_WEEK,
                        onClick = { apply(config.copy(periodType = PERIOD_WEEK)) },
                        label = { Text("每周") }
                    )
                    FilterChip(
                        selected = config.periodType == PERIOD_CUSTOM,
                        onClick = {
                            apply(
                                config.copy(
                                    periodType = PERIOD_CUSTOM,
                                    // 第一次切过来时把锚点定在今天，避免绕到很远的过去
                                    customAnchorDay = if (config.customAnchorDay > 0) {
                                        config.customAnchorDay
                                    } else {
                                        todayDayKey()
                                    }
                                )
                            )
                        },
                        label = { Text("自定义") }
                    )
                }

                if (config.periodType == PERIOD_WEEK) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "周起点",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = config.weekStart == Calendar.MONDAY,
                            onClick = { apply(config.copy(weekStart = Calendar.MONDAY)) },
                            label = { Text("周一") }
                        )
                        FilterChip(
                            selected = config.weekStart == Calendar.SUNDAY,
                            onClick = { apply(config.copy(weekStart = Calendar.SUNDAY)) },
                            label = { Text("周日") }
                        )
                    }
                }

                if (config.periodType == PERIOD_CUSTOM) {
                    Spacer(Modifier.height(12.dp))

                    var lengthText by remember(config.customLengthDays) {
                        mutableStateOf(config.customLengthDays.toString())
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "区间长度",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.weight(1f))
                        OutlinedTextField(
                            value = lengthText,
                            onValueChange = { s ->
                                val n = s.toIntOrNull()
                                if (s.isEmpty() || (n != null && n in 1..365)) {
                                    lengthText = s
                                    if (n != null) apply(config.copy(customLengthDays = n))
                                }
                            },
                            suffix = { Text("天") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(130.dp)
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { pickingAnchor = true }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "开始日期",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = shortDayLabel(
                                if (config.customAnchorDay > 0) config.customAnchorDay else todayDayKey()
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "选择起始日",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "切换周期会清空已填的金额。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(24.dp))

                // ---------- 方式 ----------
                SectionTitle("预算方式")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = config.mode == BUDGET_FIXED,
                        onClick = { apply(config.copy(mode = BUDGET_FIXED)) },
                        label = { Text("自动恒定") }
                    )
                    FilterChip(
                        selected = config.mode == BUDGET_MANUAL,
                        onClick = { apply(config.copy(mode = BUDGET_MANUAL)) },
                        label = { Text("手动填写") }
                    )
                }

                Spacer(Modifier.height(16.dp))

                if (config.mode == BUDGET_FIXED) {
                    FixedAmountEditor(
                        amountCents = config.fixedAmountCents,
                        onChange = {
                            // 填了金额才算启用；清空即关闭
                            onConfigChange(config.copy(fixedAmountCents = it, enabled = it > 0L))
                        }
                    )
                } else {
                    ManualPlanEditor(
                        config = config,
                        viewDay = viewDay,
                        onEdit = { p ->
                            editingPeriod = p
                            editingText = config.plan[p.first.toString()]?.let { centsToInput(it) } ?: ""
                        }
                    )
                }
            }
        }
    }

    // 追加当期预算：只写进这一期的 plan，不动 fixedAmount，也不影响别的周期
    if (addingBudget && budget != null) {
        val delta = parseYuanToCents(addText)
        AlertDialog(
            onDismissRequest = { addingBudget = false },
            title = { Text("追加本周期预算") },
            text = {
                Column {
                    Text(
                        text = "当前 ${formatYuan(budget)}。追加只作用于这一期，下一期仍按原额度。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = addText,
                        onValueChange = { s ->
                            if (s.isEmpty() || s.matches(Regex("^\\d{0,7}(\\.\\d{0,2})?$"))) {
                                addText = s
                            }
                        },
                        label = { Text("增加金额") },
                        prefix = { Text("¥") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (delta > 0L) {
                            onConfigChange(
                                config.copy(plan = config.plan + (periodKey to budget + delta))
                            )
                        }
                        addingBudget = false
                    },
                    enabled = delta > 0L
                ) { Text("增加") }
            },
            dismissButton = {
                TextButton(onClick = { addingBudget = false }) { Text("取消") }
            }
        )
    }

    // 自定义周期的起始锚点
    if (pickingAnchor) {
        CalendarSheet(
            initialDay = if (config.customAnchorDay > 0) config.customAnchorDay else todayDayKey(),
            todayKey = todayDayKey(),
            daysWithRecords = emptySet(),
            onPick = {
                apply(config.copy(customAnchorDay = it))
                pickingAnchor = false
            },
            onDismiss = { pickingAnchor = false }
        )
    }

    // 手动填写某个周期的金额
    editingPeriod?.let { p ->
        val key = p.first.toString()
        val cents = parseYuanToCents(editingText)
        AlertDialog(
            onDismissRequest = { editingPeriod = null },
            title = { Text("预算 · ${periodLabel(p)}") },
            text = {
                Column {
                    OutlinedTextField(
                        value = editingText,
                        onValueChange = { s ->
                            if (s.isEmpty() || s.matches(Regex("^\\d{0,7}(\\.\\d{0,2})?$"))) {
                                editingText = s
                            }
                        },
                        label = { Text("金额") },
                        prefix = { Text("¥") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "留空即「未设置」，不会当成 0 元。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val newPlan = config.plan.toMutableMap()
                        if (cents > 0L) newPlan[key] = cents else newPlan.remove(key)
                        onConfigChange(
                            config.copy(
                                plan = newPlan,
                                // 有任何一期填了金额就算启用；全空则关闭
                                enabled = newPlan.isNotEmpty()
                            )
                        )
                        editingPeriod = null
                    },
                    enabled = editingText.isBlank() || cents > 0L
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingPeriod = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface
    )
}

/** 自动恒定：只填一个数，每个周期都按它算 */
@Composable
private fun FixedAmountEditor(amountCents: Long, onChange: (Long) -> Unit) {
    var text by remember(amountCents) {
        mutableStateOf(if (amountCents > 0L) centsToInput(amountCents) else "")
    }
    val cents = parseYuanToCents(text)

    Column {
        OutlinedTextField(
            value = text,
            onValueChange = { s ->
                if (s.isEmpty() || s.matches(Regex("^\\d{0,7}(\\.\\d{0,2})?$"))) {
                    text = s
                    onChange(if (s.isBlank()) 0L else parseYuanToCents(s))
                }
            },
            label = { Text("每个周期的预算") },
            prefix = { Text("¥") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (cents > 0L) {
                "每个周期自动沿用 ${formatYuan(cents)}，不需要再填。"
            } else {
                "填了金额才会生效；留空等于没设预算。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 手动填写：列出当前及之后几个周期，逐个填 */
@Composable
private fun ManualPlanEditor(
    config: BudgetConfig,
    viewDay: Int,
    onEdit: (Pair<Int, Int>) -> Unit
) {
    val periods = remember(viewDay, config.periodType, config.weekStart) {
        nextPeriods(viewDay, config, 6)
    }

    Column {
        Text(
            text = "点任意一期待填写或修改，可以一次填好几期。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))

        periods.forEach { p ->
            val amount = config.plan[p.first.toString()]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onEdit(p) }
                    .padding(vertical = 12.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = periodLabel(p),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = if (amount != null) formatYuan(amount) else "未设置",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (amount != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "填写",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}
