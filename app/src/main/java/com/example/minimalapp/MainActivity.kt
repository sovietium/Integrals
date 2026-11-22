package com.example.minimalapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val EXPENSE_CATEGORIES =
    listOf("餐饮", "交通", "购物", "居住", "娱乐", "医疗", "学习", "其他")

private val INCOME_CATEGORIES =
    listOf("生活费", "工资", "兼职", "其他")

private val TIME_FMT = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

private val INCOME_GREEN = Color(0xFF2E7D32)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = RecordStore(this)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    LedgerScreen(store)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedgerScreen(store: RecordStore) {
    var records by remember { mutableStateOf(store.load()) }
    var showAddSheet by remember { mutableStateOf(false) }

    // 当前查看的年月，用「年*12 + 月(0-11)」这一个整数表示，比较和加减都最省事
    var selectedYm by remember { mutableIntStateOf(currentYm()) }
    val thisMonthYm = remember { currentYm() }

    fun update(newList: List<Record>) {
        records = newList
        store.save(newList)
    }

    // 只显示选中月份的记录；records 或 selectedYm 变化时重算
    val monthRecords = remember(records, selectedYm) {
        records.filter { ymOf(it.ts) == selectedYm }
    }
    val monthExpense = remember(monthRecords) {
        monthRecords.filter { it.isExpense }.sumOf { it.cents }
    }
    val monthIncome = remember(monthRecords) {
        monthRecords.filterNot { it.isExpense }.sumOf { it.cents }
    }

    Scaffold(
        topBar = {
            MonthHeader(
                ym = selectedYm,
                expense = monthExpense,
                income = monthIncome,
                canGoNext = selectedYm < thisMonthYm,
                onPrev = { selectedYm-- },
                onNext = { if (selectedYm < thisMonthYm) selectedYm++ }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddSheet = true }) {
                Icon(Icons.Default.Add, contentDescription = "记一笔")
            }
        }
    ) { innerPadding ->
        if (monthRecords.isEmpty()) {
            EmptyState(ym = selectedYm, modifier = Modifier.padding(innerPadding))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(monthRecords, key = { it.id }) { record ->
                    RecordRow(
                        record = record,
                        onDelete = { update(records.filterNot { it.id == record.id }) }
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        AddRecordSheet(
            onDismiss = { showAddSheet = false },
            onSave = { cents, type, category, note ->
                val now = System.currentTimeMillis()
                val newRecord = Record(
                    id = now,
                    cents = cents,
                    type = type,
                    category = category,
                    note = note,
                    ts = now
                )
                update((records + newRecord).sortedByDescending { it.ts })
                // 翻在历史月份时记账，新记录其实落在当月，跳过去才能看见
                selectedYm = ymOf(now)
                showAddSheet = false
            }
        )
    }
}

/**
 * 顶部月份切换栏：箭头切换上下月 + 该月支出/收入合计。
 * 不用 TopAppBar 是因为它高度固定 64dp，塞不下两行内容。
 */
@Composable
private fun MonthHeader(
    ym: Int,
    expense: Long,
    income: Long,
    canGoNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            // Scaffold 不会自动给自定义 topBar 加状态栏留白，必须自己加，否则被状态栏压住
            .statusBarsPadding(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrev) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "上一月"
                    )
                }

                Text(
                    text = ymLabel(ym),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )

                IconButton(onClick = onNext, enabled = canGoNext) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "下一月",
                        tint = if (canGoNext) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "支出 ${formatYuan(expense)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "收入 ${formatYuan(income)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = INCOME_GREEN
                )
            }
        }
    }
}

@Composable
private fun EmptyState(ym: Int, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "${ymLabel(ym)}\n还没有记录\n点右下角 + 记第一笔",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RecordRow(record: Record, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(record.category, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                val subtitle = buildString {
                    append(TIME_FMT.format(Date(record.ts)))
                    if (record.note.isNotBlank()) {
                        append("  ")
                        append(record.note)
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            Spacer(Modifier.width(8.dp))

            Text(
                text = (if (record.isExpense) "-" else "+") + formatYuan(record.cents),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (record.isExpense) MaterialTheme.colorScheme.onSurface else INCOME_GREEN
            )

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddRecordSheet(
    onDismiss: () -> Unit,
    onSave: (cents: Long, type: Int, category: String, note: String) -> Unit
) {
    var type by remember { mutableIntStateOf(TYPE_EXPENSE) }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(EXPENSE_CATEGORIES.first()) }
    var note by remember { mutableStateOf("") }

    val cents = parseYuanToCents(amount)
    val canSave = cents > 0

    // skipPartiallyExpanded = true：跳过「半屏」这个中间态，一弹出就是完全展开，
    // 金额/分类/备注/保存按钮一次全部露出，不用再手动往上拖。
    // 拖拽手柄和滚动都保留：内容比屏幕高时（比如键盘弹出）仍可滚动。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 弹窗固定全展开，拖拽手柄没有实际用途，去掉它腾出顶部空间
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                // 顶部 20dp 是补上拖拽手柄删掉后留下的空白，避免收支按钮贴住弹窗圆角
                .padding(top = 20.dp, bottom = 28.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == TYPE_EXPENSE,
                    onClick = {
                        type = TYPE_EXPENSE
                        category = EXPENSE_CATEGORIES.first()
                    },
                    label = { Text("支出") }
                )
                FilterChip(
                    selected = type == TYPE_INCOME,
                    onClick = {
                        type = TYPE_INCOME
                        category = INCOME_CATEGORIES.first()
                    },
                    label = { Text("收入") }
                )
            }

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = amount,
                onValueChange = { s ->
                    if (s.isEmpty() || s.matches(Regex("^\\d{0,7}(\\.\\d{0,2})?$"))) {
                        amount = s
                    }
                },
                label = { Text("金额") },
                prefix = { Text("¥") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(20.dp))

            Text("分类", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))

            val cats = if (type == TYPE_EXPENSE) EXPENSE_CATEGORIES else INCOME_CATEGORIES
            // 用 FlowRow 让每个 chip 宽度随文字自适应：文字左右留白相等 → 视觉居中，
            // 「生活费」这类三字分类也不会被挤成两行。若用 weight 等分，chip 会被撑宽而文字仍左对齐。
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cats.forEach { c ->
                    FilterChip(
                        selected = c == category,
                        onClick = { category = c },
                        label = {
                            Text(
                                text = c,
                                maxLines = 1,
                                softWrap = false,
                                textAlign = TextAlign.Center
                            )
                        }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("备注（可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = { onSave(cents, type, category, note.trim()) },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (canSave) "保存 ${formatYuan(cents)}" else "请输入金额")
            }
        }
    }
}

/* ---------------- 年月的整数表示：year * 12 + month(0-11) ---------------- */

/** 当前年月 */
private fun currentYm(): Int {
    val c = Calendar.getInstance()
    return c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH)
}

/** 某个时间戳落在哪一年哪一月 */
private fun ymOf(ts: Long): Int {
    val c = Calendar.getInstance()
    c.timeInMillis = ts
    return c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH)
}

/** 2026年11月 */
private fun ymLabel(ym: Int): String = "${ym / 12}年${ym % 12 + 1}月"
