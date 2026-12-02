package com.example.minimalapp

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val EXPENSE_CATEGORIES =
    listOf("餐饮", "交通", "购物", "居住", "娱乐", "医疗", "学习", "其他")

private val INCOME_CATEGORIES =
    listOf("生活费", "工资", "兼职", "其他")

/** 列表只显示时分 —— 日期已经在顶部导航里了，不必每条重复 */
private val HOUR_FMT = SimpleDateFormat("HH:mm", Locale.getDefault())

internal val INCOME_GREEN = Color(0xFF2E7D32)

/** 预算吃紧时的提示色（橙），剩余低于 20% 时使用 */
internal val WARN_ORANGE = Color(0xFFEF6C00)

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
    var methods by remember { mutableStateOf(store.loadMethods()) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showManageSheet by remember { mutableStateOf(false) }
    // 非 null 表示这次弹层是「修改已有记录」，null 表示「新增」
    var editingRecord by remember { mutableStateOf<Record?>(null) }

    // 预算：配置单独存，首页只负责展示当前查看周期的余额
    var budgetConfig by remember { mutableStateOf(store.loadBudget()) }
    var showBudget by remember { mutableStateOf(false) }
    var showDetail by remember { mutableStateOf(false) }
    // 续期弹窗：待填的下一期区间，以及输入内容
    var promptRange by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var promptText by remember { mutableStateOf("") }

    fun persistBudget(newConfig: BudgetConfig) {
        budgetConfig = newConfig
        store.saveBudget(newConfig)
    }

    /** 续期弹窗被跳过：记一次，连续两次就把预算关掉，不再打扰 */
    fun skipBudgetPrompt(nextKey: String) {
        val skipped = budgetConfig.skippedCount + 1
        persistBudget(
            budgetConfig.copy(
                skippedCount = skipped,
                lastPromptedKey = nextKey,
                enabled = skipped < 2 && budgetConfig.enabled
            )
        )
        promptRange = null
    }

    // 手动计划的续期：只在「某个周期的最后一天」问下一期。
    // 下一期已经填过、或今天已经问过这一期，就不再打扰。
    val todayKey = remember { todayDayKey() }
    LaunchedEffect(budgetConfig, todayKey) {
        val cfg = budgetConfig
        if (!cfg.enabled || cfg.mode != BUDGET_MANUAL) return@LaunchedEffect

        val current = periodRangeOf(todayKey, cfg)
        if (todayKey != current.second) return@LaunchedEffect

        val next = nextPeriodRange(current, cfg)
        val nextKey = next.first.toString()

        if (cfg.plan.containsKey(nextKey)) return@LaunchedEffect
        if (cfg.lastPromptedKey == nextKey) return@LaunchedEffect

        promptRange = next
        // 预填上一期的金额：多数时候只是微调
        promptText = cfg.plan[current.first.toString()]?.let { centsToInput(it) } ?: ""
    }

    // 当前查看的日期，编码为 yyyyMMdd 整数（如 20261122），比较和排序都直接
    var selectedDay by remember { mutableIntStateOf(todayDayKey()) }
    val today = remember { todayDayKey() }
    var showDatePicker by remember { mutableStateOf(false) }
    var deletingRecord by remember { mutableStateOf<Record?>(null) }

    fun update(newList: List<Record>) {
        records = newList
        store.save(newList)
    }

    fun updateMethods(newList: List<String>) {
        methods = newList
        store.saveMethods(newList)
    }

    // ---------------- 数据备份 / 导入 ----------------

    val context = LocalContext.current
    val appVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "unknown"
    }
    val snapshots = remember { SnapshotStore(context) }

    var showDataSheet by remember { mutableStateOf(false) }
    var showSnapshotSheet by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<ParsedBackup?>(null) }

    fun applyImport(parsed: ParsedBackup, merge: Boolean) {
        // 先给当前数据留一份快照：导入搞坏了还有退路
        snapshots.snapshotIfChanged(records, methods, appVersion)

        val finalRecords: List<Record>
        val addedCount: Int
        if (merge) {
            val (list, added) = mergeRecords(records, parsed.records)
            finalRecords = list
            addedCount = added
        } else {
            finalRecords = parsed.records.sortedByDescending { it.ts }
            addedCount = parsed.records.size
        }
        // 备份里出现、本地没有的方式要补进列表，否则那些账会指向一个不存在的标签
        val finalMethods = mergeMethods(methods, parsed.methods)

        update(finalRecords)
        updateMethods(finalMethods)
        pendingImport = null

        Toast.makeText(
            context,
            if (merge) {
                "已合并：新增 $addedCount 条，跳过 ${parsed.records.size - addedCount} 条重复"
            } else {
                "已替换为 $addedCount 条记录"
            },
            Toast.LENGTH_LONG
        ).show()
    }
    
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(encodeBackup(records, methods, appVersion).toByteArray(Charsets.UTF_8))
                } ?: error("无法写入目标文件")
            }.isSuccess
            Toast.makeText(
                context,
                if (ok) "备份已导出" else "导出失败，请换个位置重试",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text == null) {
                Toast.makeText(context, "读不到这个文件", Toast.LENGTH_SHORT).show()
            } else {
                runCatching { decodeBackup(text) }
                    .onSuccess { pendingImport = it }
                    .onFailure {
                        Toast.makeText(
                            context,
                            (it as? BackupException)?.message ?: "导入失败：${it.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }
    }

    // 只显示选中那一天的记录
    val dayRecords = remember(records, selectedDay) {
        records.filter { dayOf(it.ts) == selectedDay }
    }
    // 选中日所在整月的记录，用于顶栏「本月」那行的汇总
    val monthRecords = remember(records, selectedDay) {
        val ym = selectedDay / 100
        records.filter { monthOf(it.ts) == ym }
    }
    // 日历里要标出「有记账的日子」
    val daysWithRecords = remember(records) {
        records.mapTo(HashSet()) { dayOf(it.ts) }
    }

    // 预算只在「查看日与今天同属一个周期」时显示；翻到过去的周期不再显示
    val budgetInfo = remember(budgetConfig, records, selectedDay, today) {
        val samePeriod = periodKeyOf(selectedDay, budgetConfig) == periodKeyOf(today, budgetConfig)
        val range = periodRangeOf(selectedDay, budgetConfig)
        val amount = if (!budgetConfig.enabled || !samePeriod) {
            null
        } else {
            budgetAmountOf(range.first.toString(), budgetConfig)
        }
        if (amount == null) {
            null
        } else {
            val spent = records
                .filter { it.isExpense && dayOf(it.ts) in range.first..range.second }
                .sumOf { it.cents }
            BudgetDisplay(
                amount = amount,
                remaining = amount - spent,
                daysLeft = daysBetween(selectedDay, range.second)
            )
        }
    }

    Scaffold(
        topBar = {
            DayHeader(
                dayKey = selectedDay,
                dayRecords = dayRecords,
                monthRecords = monthRecords,
                budgetInfo = budgetInfo,
                canGoNext = selectedDay < today,
                onPrev = { selectedDay = shiftDay(selectedDay, -1) },
                onNext = { if (selectedDay < today) selectedDay = shiftDay(selectedDay, 1) },
                onPickDate = { showDatePicker = true },
                onMore = { showDataSheet = true }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddSheet = true }) {
                Icon(Icons.Default.Add, contentDescription = "记一笔")
            }
        }
    ) { innerPadding ->
        if (dayRecords.isEmpty()) {
            EmptyState(dayKey = selectedDay, modifier = Modifier.padding(innerPadding))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(dayRecords, key = { it.id }) { record ->
                    RecordRow(
                        record = record,
                        onDelete = { deletingRecord = record },
                        onLongPress = {
                            editingRecord = record
                            showAddSheet = true
                        }
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        AddRecordSheet(
            initial = editingRecord,
            defaultDay = selectedDay,
            todayKey = today,
            methods = methods,
            daysWithRecords = daysWithRecords,
            onManageMethods = { showManageSheet = true },
            onDismiss = {
                showAddSheet = false
                editingRecord = null
            },
            onSave = { cents, type, category, note, payMethod, toMethod, day ->
                val editing = editingRecord
                if (editing != null) {
                    // 修改：按 id 替换，时分沿用原记录，只有日期可能变
                    val newTs = combineDayWithTime(day, editing.ts)
                    update(
                        records.map {
                            if (it.id == editing.id) {
                                it.copy(
                                    cents = cents,
                                    type = type,
                                    category = category,
                                    note = note,
                                    payMethod = payMethod,
                                    toMethod = toMethod,
                                    ts = newTs
                                )
                            } else {
                                it
                            }
                        }.sortedByDescending { it.ts }
                    )
                } else {
                    // 新增：记在弹层里选定的那一天，时分取现在
                    val ts = combineDayWithTime(day, System.currentTimeMillis())
                    val newRecord = Record(
                        id = newRecordId(),
                        cents = cents,
                        type = type,
                        category = category,
                        note = note,
                        ts = ts,
                        payMethod = payMethod,
                        toMethod = toMethod
                    )
                    update((records + newRecord).sortedByDescending { it.ts })
                }
                // 记完/改完停在目标日期上，用户能立刻看到这条
                selectedDay = day
                showAddSheet = false
                editingRecord = null
            }
        )
    }

    if (showManageSheet) {
        ManageMethodsSheet(
            methods = methods,
            usageCount = { name -> records.count { it.payMethod == name } },
            onDismiss = { showManageSheet = false },
            onAdd = { name -> if (name !in methods) updateMethods(methods + name) },
            onRename = { old, new ->
                if (new.isNotBlank() && new != old && new !in methods) {
                    updateMethods(methods.map { if (it == old) new else it })
                    // 同步历史记录里的方式名，否则旧账会指向一个不存在的方式
                    update(records.map { if (it.payMethod == old) it.copy(payMethod = new) else it })
                }
            },
            onDelete = { name ->
                updateMethods(methods - name)
                // 删掉方式后，原本指向它的记录退回「未指定」，不丢账
                update(records.map { if (it.payMethod == name) it.copy(payMethod = "") else it })
            }
        )
    }

    if (showDataSheet) {
        DataSheet(
            snapshotCount = snapshots.list().size,
            onOpenDetail = {
                showDataSheet = false
                showDetail = true
            },
            onOpenBudget = {
                showDataSheet = false
                showBudget = true
            },
            onExport = {
                showDataSheet = false
                exportLauncher.launch(backupFileName())
            },
            onImport = {
                showDataSheet = false
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onRestoreSnapshot = {
                showDataSheet = false
                showSnapshotSheet = true
            },
            onDismiss = { showDataSheet = false }
        )
    }

    if (showSnapshotSheet) {
        val items = remember(showSnapshotSheet) {
            snapshots.list().map { f ->
                val parsed = runCatching { decodeBackup(f.readText()) }.getOrNull()
                SnapshotItem(
                    file = f,
                    count = parsed?.records?.size ?: 0,
                    modified = f.lastModified()
                )
            }
        }
        SnapshotSheet(
            items = items,
            onPick = { item ->
                val parsed = runCatching { decodeBackup(item.file.readText()) }.getOrNull()
                showSnapshotSheet = false
                if (parsed == null) {
                    Toast.makeText(context, "这份快照读不出来", Toast.LENGTH_SHORT).show()
                } else {
                    // 快照是「恢复」语义，直接整体替换
                    applyImport(parsed, merge = false)
                }
            },
            onDismiss = { showSnapshotSheet = false }
        )
    }

    if (showDatePicker) {
        CalendarSheet(
            initialDay = selectedDay,
            todayKey = today,
            daysWithRecords = daysWithRecords,
            onPick = {
                selectedDay = it
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }

    // 删除要先确认：金额和备注都摆出来，防手滑
    deletingRecord?.let { r ->
        AlertDialog(
            onDismissRequest = { deletingRecord = null },
            title = { Text("删除这笔记录") },
            text = {
                Column {
                    Text(
                        text = "${r.category}   ${HOUR_FMT.format(Date(r.ts))}   " +
                            (if (r.isExpense) "-" else "+") + formatYuan(r.cents)
                    )
                    if (r.note.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = r.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "删除后无法恢复。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    update(records.filterNot { it.id == r.id })
                    deletingRecord = null
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRecord = null }) { Text("取消") }
            }
        )
    }

    pendingImport?.let { parsed ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("导入备份") },
            text = {
                Column {
                    Text("文件包含 ${parsed.records.size} 条记录、${parsed.methods.size} 种方式。")
                    if (parsed.skipped > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "其中 ${parsed.skipped} 条格式异常，会被忽略。",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("当前已有 ${records.size} 条记录。")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "「合并」按 id 去重，两边都保留；「替换」会清空现有数据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { applyImport(parsed, merge = false) }) {
                        Text("替换", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { applyImport(parsed, merge = true) }) {
                        Text("合并")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) { Text("取消") }
            }
        )
    }

    // 预算页用全屏 Dialog：这样底下的首页状态（选中的日期、滚动位置）不会被销毁
    if (showBudget) {
        Dialog(
            onDismissRequest = { showBudget = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BudgetScreen(
                config = budgetConfig,
                records = records,
                viewDay = selectedDay,
                onConfigChange = { persistBudget(it) },
                onDismiss = { showBudget = false }
            )
        }
    }

    if (showDetail) {
        Dialog(
            onDismissRequest = { showDetail = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            DetailScreen(
                records = records,
                initialDay = todayKey,
                onDismiss = { showDetail = false }
            )
        }
    }

    // 续期弹窗：某个周期的最后一天问下一期多少
    promptRange?.let { range ->
        val nextKey = range.first.toString()
        val cents = parseYuanToCents(promptText)

        AlertDialog(
            onDismissRequest = { skipBudgetPrompt(nextKey) },
            title = { Text("下一期预算") },
            text = {
                Column {
                    Text(
                        text = periodLabel(range),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { s ->
                            if (s.isEmpty() || s.matches(Regex("^\\d{0,7}(\\.\\d{0,2})?$"))) {
                                promptText = s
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
                        text = "不填则这一期不设预算；连续两期不填，预算会自动关闭。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        persistBudget(
                            budgetConfig.copy(
                                plan = budgetConfig.plan + (nextKey to cents),
                                skippedCount = 0,
                                lastPromptedKey = nextKey,
                                enabled = true
                            )
                        )
                        promptRange = null
                    },
                    enabled = cents > 0L
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { skipBudgetPrompt(nextKey) }) { Text("暂不设置") }
            }
        )
    }
}

/**
 * 顶部：日期导航 + 当日三项（支出 / 收入 / 结余）+ 方式明细。
 *
 * 月度收支已从顶栏移走（新位置待定），但 monthRecords 的传递链路原样保留，
 * 以后定了地方直接接上即可，不用再改上游。
 *
 * 左右箭头切上一天/下一天，点中间的日期弹出日历，可跳到任意一天。
 * 不用 TopAppBar 是因为它高度固定 64dp，塞不下多行内容。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
private fun DayHeader(
    dayKey: Int,
    dayRecords: List<Record>,
    monthRecords: List<Record>,
    /** (预算额度, 剩余, 距重置天数)；null 表示这个周期没设预算 */
    budgetInfo: BudgetDisplay?,
    canGoNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPickDate: () -> Unit,
    onMore: () -> Unit
) {
    var expandedType by remember { mutableStateOf<Int?>(null) }

    val expense = remember(dayRecords) {
        dayRecords.filter { it.isExpense }.sumOf { it.cents }
    }
    // 只统计真正的收入：转账既不算支出也不算收入，否则充卡会被算成收入
    val income = remember(dayRecords) {
        dayRecords.filter { it.isIncome }.sumOf { it.cents }
    }
    val net = income - expense

    // 结余为正说明还有富余，用收入色；为负就是超支，保持常规色不加红，免得天天焦虑
    val netColor = when {
        net > 0L -> INCOME_GREEN
        net < 0L -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    // 该类是否有带方式的记录 —— 没有就不显示箭头，避免点了没内容的空入口
    fun hasMethodOf(type: Int) = dayRecords.any { it.type == type && it.payMethod.isNotBlank() }

    // 按方式汇总，金额降序，「未指定」始终排最后
    fun breakdownOf(type: Int): List<Pair<String, Long>> =
        dayRecords.filter { it.type == type }
            .groupBy { it.payMethod }
            .map { (m, list) -> m to list.sumOf { it.cents } }
            .sortedWith(
                compareBy<Pair<String, Long>> { it.first.isBlank() }
                    .thenByDescending { it.second }
            )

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
                        contentDescription = "前一天"
                    )
                }

                // 点中间这一段弹日历，左右箭头只是切相邻的一天
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onPickDate)
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dayLabel(dayKey),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "选择日期",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                }

                IconButton(onClick = onNext, enabled = canGoNext) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "后一天",
                        tint = if (canGoNext) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                }

                // 更多菜单挪到日期行，这样预算行可以整行不渲染，不留空
                IconButton(onClick = onMore) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "更多",
                        tint = MaterialTheme.colorScheme.outline
                    )
                }
            }

            // 当日三项：支出 / 收入 / 结余
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AmountToggle(
                    label = "支出",
                    amount = expense,
                    color = MaterialTheme.colorScheme.onSurface,
                    expandable = hasMethodOf(TYPE_EXPENSE),
                    expanded = expandedType == TYPE_EXPENSE,
                    onClick = {
                        expandedType = if (expandedType == TYPE_EXPENSE) null else TYPE_EXPENSE
                    }
                )
                Spacer(Modifier.width(6.dp))
                AmountToggle(
                    label = "收入",
                    amount = income,
                    color = INCOME_GREEN,
                    expandable = hasMethodOf(TYPE_INCOME),
                    expanded = expandedType == TYPE_INCOME,
                    onClick = {
                        expandedType = if (expandedType == TYPE_INCOME) null else TYPE_INCOME
                    }
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "结余 ${formatSigned(net)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = netColor
                )
            }

            // 当日的方式明细：必须紧跟当日三项，不能落到「本月」下面去
            AnimatedVisibility(visible = expandedType != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val list = expandedType?.let { breakdownOf(it) }.orEmpty()
                    list.forEach { (method, amount) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${method.ifBlank { METHOD_UNSPECIFIED }} ${formatYuan(amount)}",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 预算剩余：只在今天所在周期显示；翻到历史周期时整行不出现，不留白
            if (budgetInfo != null) {
                val info = budgetInfo
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 百分比：剩余时是「还剩多少比例」，超支时是「超了多少比例」
                    val ratio = if (info.amount > 0L) {
                        info.remaining.toFloat() / info.amount.toFloat()
                    } else {
                        0f
                    }
                    val over = info.remaining < 0L
                    val tight = !over && ratio < 0.2f
                    val percent = (kotlin.math.abs(ratio) * 100).toInt()
                    Text(
                        text = if (over) {
                            "预算超 ${formatYuan(-info.remaining)} $percent%"
                        } else {
                            "预算剩 ${formatYuan(info.remaining)} $percent%"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        // 字重始终常规：颜色承担提示，不加粗
                        color = when {
                            over -> MaterialTheme.colorScheme.error
                            tight -> WARN_ORANGE
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    if (info.daysLeft >= 0) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (info.daysLeft == 0) {
                                "已用预算今天重置"
                            } else {
                                "已用预算将于 ${info.daysLeft} 天后重置"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** 顶栏里「支出 ¥x ▾」这种可展开的金额块；没有任何方式记录时不显示箭头且不可点 */
@Composable
private fun AmountToggle(
    label: String,
    amount: Long,
    color: Color,
    expandable: Boolean,
    expanded: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = expandable, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label ${formatYuan(amount)}",
            style = MaterialTheme.typography.bodyMedium,
            color = color
        )
        if (expandable) {
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = if (expanded) {
                    Icons.Default.KeyboardArrowUp
                } else {
                    Icons.Default.KeyboardArrowDown
                },
                contentDescription = if (expanded) "收起明细" else "展开明细",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
private fun EmptyState(dayKey: Int, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "${dayLabel(dayKey)}\n这天没有记录\n点右下角 + 记一笔",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * 一行账目。拆成三层，避免时间 / 方式 / 备注挤在同一行互相抢宽度：
 *   第一行：分类 + 金额 + 删除
 *   第二行：时间 · 方式
 *   第三行：备注（非空才显示，最多两行后省略）
 *
 * 顶部已经显示当前日期，所以这里不再重复日期，只留时分 —— 这一改能省出
 * 好几个字符的宽度，方式名才不会被挤掉。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordRow(record: Record, onDelete: () -> Unit, onLongPress: () -> Unit) {
    val haptic = LocalHapticFeedback.current

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                // 点击暂无行为，长按进入编辑（onClick 这个重载要求非空）
                onClick = { },
                onLongClick = {
                    // 长按是隐藏交互，没有震动反馈用户会怀疑按没按到
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (record.isTransfer) "转账" else record.category,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = when {
                        record.isTransfer -> formatYuan(record.cents)
                        record.isExpense -> "-" + formatYuan(record.cents)
                        else -> "+" + formatYuan(record.cents)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    // 转账既不是花掉也不是赚到，用中性色，不给正负号
                    color = when {
                        record.isTransfer -> MaterialTheme.colorScheme.onSurfaceVariant
                        record.isExpense -> MaterialTheme.colorScheme.onSurface
                        else -> INCOME_GREEN
                    }
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "删除",
                        tint = MaterialTheme.colorScheme.outline
                    )
                }
            }

            val subtitle = buildString {
                append(HOUR_FMT.format(Date(record.ts)))
                if (record.isTransfer) {
                    append(" · ")
                    append(record.payMethod.ifBlank { METHOD_UNSPECIFIED })
                    append(" → ")
                    append(record.toMethod.ifBlank { METHOD_UNSPECIFIED })
                } else if (record.payMethod.isNotBlank()) {
                    append(" · ")
                    append(record.payMethod)
                }
            }
            Text(
                text = subtitle,
                modifier = Modifier.padding(end = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            if (record.note.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = record.note,
                    modifier = Modifier.padding(end = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddRecordSheet(
    initial: Record?,
    defaultDay: Int,
    todayKey: Int,
    methods: List<String>,
    daysWithRecords: Set<Int>,
    onManageMethods: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        cents: Long,
        type: Int,
        category: String,
        note: String,
        payMethod: String,
        toMethod: String,
        day: Int
    ) -> Unit
) {
    var type by remember { mutableIntStateOf(initial?.type ?: TYPE_EXPENSE) }
    var amount by remember { mutableStateOf(initial?.let { centsToInput(it.cents) } ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: EXPENSE_CATEGORIES.first()) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var payMethod by remember { mutableStateOf(initial?.payMethod ?: "") }
    var toMethod by remember { mutableStateOf(initial?.toMethod ?: "") }
    var day by remember { mutableIntStateOf(initial?.let { dayOf(it.ts) } ?: defaultDay) }
    var showCalendar by remember { mutableStateOf(false) }

    val cents = parseYuanToCents(amount)
    val isEditing = initial != null
    // 转账必须有明确的「从」和「到」，而且不能是同一个
    val transferReady = payMethod.isNotBlank() && toMethod.isNotBlank() && payMethod != toMethod
    val canSave = cents > 0 && (type != TYPE_TRANSFER || transferReady)

    // skipPartiallyExpanded = true：跳过「半屏」这个中间态，一弹出就是完全展开。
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
            Text(
                text = if (isEditing) "修改记录" else "记一笔",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(Modifier.height(12.dp))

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
                FilterChip(
                    selected = type == TYPE_TRANSFER,
                    onClick = {
                        type = TYPE_TRANSFER
                        // 转账没有分类概念，清空避免残留上一次的选择
                        category = ""
                    },
                    label = { Text("转账") }
                )
            }

            // 日期：新增时默认取当前查看的那天，修改时取原记录那天；点开可改
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showCalendar = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("日期", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (day == todayKey) "今天 · ${dayLabel(day)}" else dayLabel(day),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "选择日期",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.outline
                )
            }

            Spacer(Modifier.height(8.dp))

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

            if (type == TYPE_TRANSFER) {
                // 转账没有分类，只需要「从哪 → 到哪」
                Text("从", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                MethodChips(
                    methods = methods,
                    selected = payMethod,
                    onSelect = { payMethod = if (payMethod == it) "" else it },
                    onManage = onManageMethods
                )

                Spacer(Modifier.height(16.dp))

                Text("到", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                MethodChips(
                    methods = methods,
                    selected = toMethod,
                    onSelect = { toMethod = if (toMethod == it) "" else it },
                    onManage = onManageMethods
                )

                if (methods.size < 2) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "转账需要至少两个方式，先在「＋」里添加。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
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

                Spacer(Modifier.height(20.dp))

                // 支出叫「付款方式」，收入叫「收入方式」，但两者共用同一组标签
                Text(
                    text = if (type == TYPE_EXPENSE) "付款方式（可选）" else "收入方式（可选）",
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(Modifier.height(8.dp))

                MethodChips(
                    methods = methods,
                    selected = payMethod,
                    onSelect = { payMethod = if (payMethod == it) "" else it },
                    onManage = onManageMethods
                )
            }

            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("备注（可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = {
                    onSave(cents, type, category, note.trim(), payMethod, toMethod, day)
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    when {
                        type == TYPE_TRANSFER && !transferReady -> "请选择转出与转入方式"
                        !canSave -> "请输入金额"
                        type == TYPE_TRANSFER -> "转账 ${formatYuan(cents)}"
                        isEditing -> "保存修改 ${formatYuan(cents)}"
                        else -> "保存 ${formatYuan(cents)}"
                    }
                )
            }
        }
    }

    if (showCalendar) {
        CalendarSheet(
            initialDay = day,
            todayKey = todayKey,
            daysWithRecords = daysWithRecords,
            onPick = {
                day = it
                showCalendar = false
            },
            onDismiss = { showCalendar = false }
        )
    }
}

/**
 * 付款方式 / 收入方式的统一管理：新增、改名、删除。
 * 改名和删除都会同步历史记录，避免旧账指向一个不存在的方式。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageMethodsSheet(
    methods: List<String>,
    usageCount: (String) -> Int,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onRename: (old: String, new: String) -> Unit,
    onDelete: (String) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 28.dp)
        ) {
            Text("管理付款方式", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "支出和收入共用这一组标签。不选也可以记账，记为「未指定」。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))

            if (methods.isEmpty()) {
                Text(
                    text = "还没有任何方式，在下面输入一个名字开始。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                methods.forEach { m ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = m,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "${usageCount(m)} 笔",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        IconButton(onClick = {
                            renaming = m
                            renameText = m
                        }) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "重命名",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                        IconButton(onClick = { deleting = m }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "删除",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("新建方式") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = {
                        val n = newName.trim()
                        if (n.isNotEmpty() && n !in methods) {
                            onAdd(n)
                            newName = ""
                        }
                    },
                    enabled = newName.isNotBlank() && newName.trim() !in methods
                ) {
                    Text("添加")
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }

    // 重命名
    renaming?.let { old ->
        val trimmed = renameText.trim()
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("重命名") },
            text = {
                Column {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true,
                        label = { Text("新名称") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "已记录的账目会一起改成新名字。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(old, trimmed)
                        renaming = null
                    },
                    enabled = trimmed.isNotEmpty() && trimmed != old && trimmed !in methods
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text("取消") }
            }
        )
    }

    // 删除确认：把「有多少笔在用」摆明，避免悄悄丢信息
    deleting?.let { name ->
        val n = usageCount(name)
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除「$name」") },
            text = {
                Text(
                    if (n > 0) {
                        "有 $n 笔记录在使用它，删除后这些记录会变为「未指定」，金额不受影响。"
                    } else {
                        "目前没有记录使用它，可以安全删除。"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(name)
                    deleting = null
                }) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            }
        )
    }
}

/* ---------------- 日期：用 yyyyMMdd 的整数表示 ---------------- */

/** 结余这类金额：正数显式带 +，负数沿用 formatYuan 自带的 - */
internal fun formatSigned(cents: Long): String =
    if (cents > 0L) "+" + formatYuan(cents) else formatYuan(cents)

/** 分 -> 输入框里的元字符串，去掉无意义的尾零（1500 -> "15"，1550 -> "15.5"） */
internal fun centsToInput(cents: Long): String {
    val yuan = cents / 100
    val frac = (cents % 100).toInt()
    return when {
        frac == 0 -> "$yuan"
        frac % 10 == 0 -> "$yuan.${frac / 10}"
        else -> "%d.%02d".format(yuan, frac)
    }
}

/** 今天 */
internal fun todayDayKey(): Int = dayOf(System.currentTimeMillis())

/** 某个时间戳落在哪一天，返回 20261122 这种形式 */
internal fun dayOf(ts: Long): Int {
    val c = Calendar.getInstance()
    c.timeInMillis = ts
    return c.get(Calendar.YEAR) * 10000 +
        (c.get(Calendar.MONTH) + 1) * 100 +
        c.get(Calendar.DAY_OF_MONTH)
}

/** 某个时间戳落在哪一月，返回 202611 这种形式 */
private fun monthOf(ts: Long): Int {
    val c = Calendar.getInstance()
    c.timeInMillis = ts
    return c.get(Calendar.YEAR) * 100 + (c.get(Calendar.MONTH) + 1)
}

/**
 * 把「某一天」和「某个时刻」拼成一个时间戳：日期取 dayKey，时分秒取 sourceTs。
 * 补记历史账时这样处理，同一天内依然能按时间正确排序。
 */
private fun combineDayWithTime(dayKey: Int, sourceTs: Long): Long {
    val src = Calendar.getInstance()
    src.timeInMillis = sourceTs
    val c = Calendar.getInstance()
    c.set(
        dayKey / 10000,
        (dayKey / 100) % 100 - 1,
        dayKey % 100,
        src.get(Calendar.HOUR_OF_DAY),
        src.get(Calendar.MINUTE),
        src.get(Calendar.SECOND)
    )
    c.set(Calendar.MILLISECOND, src.get(Calendar.MILLISECOND))
    return c.timeInMillis
}

/**
 * 新记录的 id。用「毫秒 × 1000 + 三位随机」而不是裸时间戳，
 * 避免补记时连续保存撞上同一毫秒，导致两条记录 id 相同而互相干扰。
 */
private fun newRecordId(): Long =
    System.currentTimeMillis() * 1000 + (0..999).random()

/**
 * 日期加减天数。取当天中午 12 点作为基准，避开夏令时切换导致的边界偏移。
 */
private fun shiftDay(dayKey: Int, delta: Int): Int {
    val c = Calendar.getInstance()
    c.set(dayKey / 10000, (dayKey / 100) % 100 - 1, dayKey % 100, 12, 0, 0)
    c.add(Calendar.DAY_OF_MONTH, delta)
    return c.get(Calendar.YEAR) * 10000 +
        (c.get(Calendar.MONTH) + 1) * 100 +
        c.get(Calendar.DAY_OF_MONTH)
}

/** 11月22日 周六 */
private fun dayLabel(dayKey: Int): String =
    "${(dayKey / 100) % 100}月${dayKey % 100}日 ${weekdayLabel(dayKey)}"

private fun weekdayLabel(dayKey: Int): String {
    val c = Calendar.getInstance()
    c.set(dayKey / 10000, (dayKey / 100) % 100 - 1, dayKey % 100, 12, 0, 0)
    return when (c.get(Calendar.DAY_OF_WEEK)) {
        Calendar.SUNDAY -> "周日"
        Calendar.MONDAY -> "周一"
        Calendar.TUESDAY -> "周二"
        Calendar.WEDNESDAY -> "周三"
        Calendar.THURSDAY -> "周四"
        Calendar.FRIDAY -> "周五"
        else -> "周六"
    }
}

/** 月份加减，ym 形如 202611 */
private fun shiftMonth(ym: Int, delta: Int): Int {
    val c = Calendar.getInstance()
    c.set(ym / 100, ym % 100 - 1, 1, 12, 0, 0)
    c.add(Calendar.MONTH, delta)
    return c.get(Calendar.YEAR) * 100 + (c.get(Calendar.MONTH) + 1)
}

/** 生成一个月的日历格子：null 表示空位，末尾补到整周 */
private fun monthCells(ym: Int): List<Int?> {
    val year = ym / 100
    val month = ym % 100
    val c = Calendar.getInstance()
    c.set(year, month - 1, 1, 12, 0, 0)
    val leading = c.get(Calendar.DAY_OF_WEEK) - 1   // Calendar 里周日 = 1，转成从 0 开始
    val days = c.getActualMaximum(Calendar.DAY_OF_MONTH)
    return buildList {
        repeat(leading) { add(null) }
        for (d in 1..days) add(year * 10000 + month * 100 + d)
        while (size % 7 != 0) add(null)
    }
}

/** 一组方式标签 + 末尾的「＋」管理入口；列表为空时退化成「添加付款方式」按钮 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MethodChips(
    methods: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    onManage: () -> Unit
) {
    if (methods.isEmpty()) {
        OutlinedButton(onClick = onManage, modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("添加付款方式")
        }
    } else {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            methods.forEach { m ->
                FilterChip(
                    selected = m == selected,
                    onClick = { onSelect(m) },
                    label = {
                        Text(
                            text = m,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center
                        )
                    }
                )
            }
            FilterChip(
                selected = false,
                onClick = onManage,
                label = { Text("＋") }
            )
        }
    }
}

/* ---------------- 日历选择 ---------------- */

/**
 * 自定义月历弹窗。
 *
 * 为什么不用 Material3 的 DatePicker：它的日期格子完全不开放定制（没有 dayContent 之类的入口），
 * 没法把「有记账的日子」标出来，而快速找到哪天有账正是这里最需要的。
 * 自己画一个 7 列的网格反而更简单，还能随意加标记。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarSheet(
    initialDay: Int,
    todayKey: Int,
    daysWithRecords: Set<Int>,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var shownMonth by remember { mutableIntStateOf(initialDay / 100) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val todayMonth = todayKey / 100

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 16.dp, bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { shownMonth = shiftMonth(shownMonth, -1) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "上一月"
                    )
                }
                Text(
                    text = "${shownMonth / 100}年${shownMonth % 100}月",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = { shownMonth = shiftMonth(shownMonth, 1) },
                    enabled = shownMonth < todayMonth
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "下一月",
                        tint = if (shownMonth < todayMonth) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("日", "一", "二", "三", "四", "五", "六").forEach { w ->
                    Text(
                        text = w,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            monthCells(shownMonth).chunked(7).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    week.forEach { key ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (key != null) {
                                CalendarDayCell(
                                    dayKey = key,
                                    selected = key == initialDay,
                                    isToday = key == todayKey,
                                    hasRecord = key in daysWithRecords,
                                    enabled = key <= todayKey,
                                    onClick = { onPick(key) }
                                )
                            } else {
                                Spacer(Modifier.size(42.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "数字下方的圆点表示那天有记录",
                modifier = Modifier.padding(start = 6.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 日历里的一天：选中实心圆、今天用主色加粗、有记录带圆点、未来置灰。
 */
@Composable
private fun CalendarDayCell(
    dayKey: Int,
    selected: Boolean,
    isToday: Boolean,
    hasRecord: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val background = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val textColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        !enabled -> MaterialTheme.colorScheme.outlineVariant
        isToday -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val dotColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        !enabled -> MaterialTheme.colorScheme.outlineVariant
        else -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "${dayKey % 100}",
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            fontWeight = if (isToday || selected) FontWeight.SemiBold else FontWeight.Normal
        )
        Spacer(Modifier.height(2.dp))
        if (hasRecord) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        } else {
            // 占位：没有圆点也留出同样高度，数字基线才不会跳
            Spacer(Modifier.size(4.dp))
        }
    }
}

/* ---------------- 数据备份界面 ---------------- */

/** 快照列表项 */
private data class SnapshotItem(val file: File, val count: Int, val modified: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DataSheet(
    snapshotCount: Int,
    onOpenDetail: () -> Unit,
    onOpenBudget: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onRestoreSnapshot: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 28.dp)
        ) {
            Text("更多", style = MaterialTheme.typography.titleMedium)

            Spacer(Modifier.height(12.dp))

            DataRow(
                title = "详细信息",
                subtitle = "按区间查看各分类的收支累计"
            ) { onOpenDetail() }

            DataRow(
                title = "预算",
                subtitle = "设置周期与额度，首页显示本周期剩余"
            ) { onOpenBudget() }

            DataRow(
                title = "导出备份",
                subtitle = "存成一个 JSON 文件，位置自己选"
            ) { onExport() }

            DataRow(
                title = "导入备份",
                subtitle = "从 JSON 恢复，默认合并，不覆盖现有记录"
            ) { onImport() }

            DataRow(
                title = "恢复自动备份",
                subtitle = if (snapshotCount > 0) {
                    "导入前自动生成，当前保留 $snapshotCount 份"
                } else {
                    "还没有自动备份（首次导入时会生成）"
                },
                enabled = snapshotCount > 0
            ) { onRestoreSnapshot() }
        }
    }
}

@Composable
private fun DataRow(
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.outline
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnapshotSheet(
    items: List<SnapshotItem>,
    onPick: (SnapshotItem) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 28.dp)
        ) {
            Text("自动备份", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "每次导入前自动生成，最多保留 3 份，内容相同的不会重复存。选一份即整体恢复。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))

            items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onPick(item) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = fmt.format(Date(item.modified)),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "${item.count} 条记录",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "恢复",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
