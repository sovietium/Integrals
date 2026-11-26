package com.example.minimalapp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 备份文件的固定标识，导入时第一道校验 */
const val BACKUP_FORMAT = "integrals-backup"

/** 当前支持的结构版本；结构发生不兼容变化时才递增 */
const val BACKUP_SCHEMA_VERSION = 1

/** 自动快照最多保留份数 —— 够回退，又不会堆积 */
private const val MAX_SNAPSHOTS = 3

private const val SNAPSHOT_DIR = "autobackups"

/** 备份文件不合法时抛出，message 直接给用户看 */
class BackupException(message: String) : Exception(message)

/** 解析结果 */
data class ParsedBackup(
    val records: List<Record>,
    val methods: List<String>,
    val schemaVersion: Int,
    val exportedAt: Long,
    /** 因字段异常被跳过的条数，导入后要如实告诉用户 */
    val skipped: Int
)

/**
 * 序列化成备份 JSON。
 *
 * 金额一律写「分」的整数，不写 "¥12.50" 这种展示形式 —— 格式化是界面层的事，
 * 备份层一旦掺入格式，读回来就要再解析一遍，白白多一个出错点。
 */
fun encodeBackup(records: List<Record>, methods: List<String>, appVersion: String): String {
    val arr = JSONArray()
    records.forEach { r ->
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

    return JSONObject()
        .put("format", BACKUP_FORMAT)
        .put("schemaVersion", BACKUP_SCHEMA_VERSION)
        .put("appVersion", appVersion)
        .put("exportedAt", System.currentTimeMillis())
        .put("counts", JSONObject().put("records", records.size).put("methods", methods.size))
        .put("methods", JSONArray(methods))
        .put("records", arr)
        .toString(2)
}

/**
 * 解析备份文本。四道校验任一不过就抛 [BackupException]；
 * 单条记录异常则跳过并计入 [ParsedBackup.skipped]，不让整个文件作废。
 */
fun decodeBackup(text: String): ParsedBackup {
    val root = try {
        JSONObject(text)
    } catch (e: Exception) {
        throw BackupException("文件不是合法的 JSON，可能已损坏")
    }

    if (root.optString("format") != BACKUP_FORMAT) {
        throw BackupException("这不是本应用的备份文件")
    }

    val version = root.optInt("schemaVersion", 0)
    if (version > BACKUP_SCHEMA_VERSION) {
        throw BackupException("备份来自更新的版本（结构 v$version），请先升级应用")
    }

    val arr = root.optJSONArray("records") ?: throw BackupException("备份里缺少记录字段")

    val records = ArrayList<Record>(arr.length())
    var skipped = 0
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i)
        if (o == null) {
            skipped++
            continue
        }
        // id 和 cents 是必需项：缺了就无法判重、也无法入账
        val id = o.optLong("id", 0L)
        val cents = o.optLong("cents", -1L)
        if (id == 0L || cents < 0L) {
            skipped++
            continue
        }
        records.add(
            Record(
                id = id,
                cents = cents,
                type = o.optInt("type", TYPE_EXPENSE),
                category = o.optString("category", "其他").ifBlank { "其他" },
                note = o.optString("note", ""),
                ts = o.optLong("ts", id),
                payMethod = o.optString("payMethod", ""),
                toMethod = o.optString("toMethod", "")
            )
        )
    }

    if (records.isEmpty()) {
        throw BackupException("备份里没有任何有效记录")
    }

    val methodsArr = root.optJSONArray("methods")
    val methods = buildList {
        if (methodsArr != null) {
            for (i in 0 until methodsArr.length()) {
                methodsArr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }

    return ParsedBackup(
        records = records,
        methods = methods,
        schemaVersion = version,
        exportedAt = root.optLong("exportedAt", 0L),
        skipped = skipped
    )
}

/**
 * 合并记录：按 id 判重，已有的跳过。
 * 返回「合并后的完整列表」和「实际新增条数」。
 */
fun mergeRecords(existing: List<Record>, incoming: List<Record>): Pair<List<Record>, Int> {
    val existingIds = existing.mapTo(HashSet()) { it.id }
    val added = incoming.filter { it.id !in existingIds }
    return (existing + added).sortedByDescending { it.ts } to added.size
}

/** 合并方式列表：去重并保持「现有在前、新增在后」的顺序 */
fun mergeMethods(existing: List<String>, incoming: List<String>): List<String> =
    (existing + incoming).distinct()

/** 备份文件名：Integrals-backup-20261122-1236.json */
fun backupFileName(now: Long = System.currentTimeMillis()): String =
    "Integrals-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now)) + ".json"

/**
 * 自动快照：每次导入前把当前数据存一份，防止导入把数据搞坏后无处可退。
 *
 * 两条防止堆积的规则：
 * 1. **内容指纹相同就不新建** —— 在空数据上反复试导入，不会产生一摞一模一样的文件
 * 2. **最多保留 [MAX_SNAPSHOTS] 份**，超出按修改时间删最旧的
 */
class SnapshotStore(context: Context) {

    private val dir = File(context.filesDir, SNAPSHOT_DIR).apply { if (!exists()) mkdirs() }

    /** 按时间倒序列出快照 */
    fun list(): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

    /**
     * 内容与最近一份相同时返回 null（不新建）；否则写入并裁剪，返回新文件。
     * 数据完全为空时也不存 —— 存一份空备份没有意义。
     */
    fun snapshotIfChanged(records: List<Record>, methods: List<String>, appVersion: String): File? {
        if (records.isEmpty() && methods.isEmpty()) return null

        val current = fingerprint(records, methods)
        list().firstOrNull()?.let { latest ->
            val latestFp = runCatching {
                decodeBackup(latest.readText()).let { fingerprint(it.records, it.methods) }
            }.getOrNull()
            if (latestFp == current) return null
        }

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val target = File(dir, "autobackup-$stamp.json")
        val tmp = File(dir, "tmp-$stamp.json")

        return runCatching {
            // 先写临时文件再改名，避免写到一半被中断留下半截文件
            tmp.writeText(encodeBackup(records, methods, appVersion))
            if (target.exists()) target.delete()
            tmp.renameTo(target)
            prune()
            target
        }.getOrNull()
    }

    private fun prune() {
        list().drop(MAX_SNAPSHOTS).forEach { runCatching { it.delete() } }
    }
}

/** 数据内容指纹：只看业务字段，不含导出时间等易变项 */
private fun fingerprint(records: List<Record>, methods: List<String>): Int {
    val sb = StringBuilder()
    records.sortedBy { it.id }.forEach {
        sb.append(it.id).append(',')
            .append(it.cents).append(',')
            .append(it.type).append(',')
            .append(it.category).append(',')
            .append(it.note).append(',')
            .append(it.ts).append(',')
            .append(it.payMethod).append(';')
    }
    sb.append('#').append(methods.joinToString(","))
    return sb.toString().hashCode()
}
