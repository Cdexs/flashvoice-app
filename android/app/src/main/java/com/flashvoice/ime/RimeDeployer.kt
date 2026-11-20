package com.flashvoice.ime

import android.content.Context
import android.util.Log
import java.io.File

/**
 * RIME 数据部署器：
 * 1. assets/ime-data（rime-ice 快照 + predict.db）首次复制到 filesDir/rime/data（版本号变化时重复制）
 * 2. 用户覆盖（user 目录优先于 shared 目录，不改 vendor 原文件避免与上游漂移）：
 *    - rime_ice.schema.yaml 覆盖：模糊音（algebra 插行）+ 智能联想（predictor/predict_translator/
 *      prediction 开关插行 + predictor 配置块）
 *    - rime_ice.dict.yaml 覆盖：在 8105 字表之后启用 cn_dicts/41448 大字表（生僻字/异体字）
 *    - 联想关闭时去掉联想插行即回到原生行为
 *
 * 进程模型：部署只发生在 IME 服务进程（避免与主应用进程并发打开 leveldb 冲突）；
 * RN 主应用改设置只 bump configVersion，键盘 onStartInputView 时检测并应用。
 */
object RimeDeployer {
    private const val TAG = "FlashVoiceDeploy"
    private const val VERSION_FILE = "rime-version.txt"

    fun sharedDataDir(context: Context) = File(context.filesDir, "rime/data")
    fun userDataDir(context: Context) = File(context.filesDir, "rime/user")
    fun logDir(context: Context) = File(context.cacheDir, "rime/log")

    /** assets 内随包的 rime-ice 版本（由 gradle syncRimeIceData 任务生成） */
    fun bundledDataVersion(context: Context): String = try {
        context.assets.open("ime-data/$VERSION_FILE").bufferedReader().use { it.readText().trim() }
    } catch (e: Exception) {
        "unknown"
    }

    /** 已部署版本（无则空串） */
    private fun deployedVersion(context: Context): String {
        val f = File(sharedDataDir(context), VERSION_FILE)
        return if (f.exists()) f.readText().trim() else ""
    }

    /** 数据就绪（版本一致且已复制） */
    fun isDataReady(context: Context): Boolean =
        sharedDataDir(context).resolve("rime_ice.schema.yaml").exists() &&
            deployedVersion(context) == bundledDataVersion(context)

    /** 全量同步 assets -> data 目录（幂等：版本一致则跳过） */
    fun syncFromAssets(context: Context) {
        val bundled = bundledDataVersion(context)
        if (deployedVersion(context) == bundled &&
            sharedDataDir(context).resolve("default.yaml").exists()
        ) {
            Log.i(TAG, "data up-to-date: $bundled")
            return
        }
        val dest = sharedDataDir(context)
        dest.mkdirs()
        copyAssetsRecursive(context, "ime-data", dest)
        File(dest, VERSION_FILE).writeText(bundled)
        Log.i(TAG, "deployed rime-ice $bundled -> ${dest.absolutePath}")
    }

    /**
     * 应用用户覆盖（模糊音 + 智能联想 + 41448 大字表）。返回是否有变更需要重部署。
     * predict.db 放在 shared 目录（deployer 不再单独复制，插件会自行查找）。
     */
    fun applyUserOverrides(context: Context): Boolean {
        val fuzzyRules = SettingsStore.enabledFuzzyRules(context)
        val predictEnabled = SettingsStore.prefs(context)
            .getBoolean(SettingsStore.KEY_PREDICT, true)
        val schemaOverride = buildOverrideSchema(context, fuzzyRules, predictEnabled)
        val schemaChanged = writeIfChanged(File(userDataDir(context), "rime_ice.schema.yaml"), schemaOverride)
        val dictOverride = buildOverrideDict(context)
        val dictChanged = writeIfChanged(File(userDataDir(context), "rime_ice.dict.yaml"), dictOverride)
        return schemaChanged || dictChanged
    }

    private fun writeIfChanged(file: File, content: String?): Boolean {
        if (content == null) {
            if (file.exists()) {
                file.delete()
                Log.i(TAG, "${file.name} override removed")
                return true
            }
            return false
        }
        if (!file.exists() || file.readText() != content) {
            file.parentFile?.mkdirs()
            file.writeText(content)
            Log.i(TAG, "${file.name} written (${content.length} bytes)")
            return true
        }
        return false
    }

    /**
     * 生成覆盖版 rime_ice.schema.yaml（基于 assets 原件做行级插入）：
     * - 模糊音：在 "  algebra:" 行后插入 derive 规则
     * - 联想（predictEnabled）：
     *     processors 头部插 "  - predictor"（README: 需在 key_binder 之前）
     *     translators 头部插 "  - predict_translator"
     *     switches 头部插 prediction 开关（reset: 1 默认开启）
     *     文件尾追加 predictor 配置块（db 在 shared 目录）
     * 无模糊音且联想关闭时返回 null（删除覆盖文件 = 雾凇原生行为）。
     */
    private fun buildOverrideSchema(
        context: Context,
        fuzzyRules: List<String>,
        predictEnabled: Boolean,
    ): String? {
        if (fuzzyRules.isEmpty() && !predictEnabled) return null
        val original = context.assets.open("ime-data/rime_ice.schema.yaml")
            .bufferedReader().use { it.readText() }
        val lines = original.split("\n").toMutableList()

        fun indexOfLine(prefix: String): Int =
            lines.indexOfFirst { it.startsWith(prefix) }

        if (fuzzyRules.isNotEmpty()) {
            val algebraIdx = indexOfLine("  algebra:")
            if (algebraIdx < 0) {
                Log.e(TAG, "algebra marker not found")
                return null
            }
            val block = mutableListOf("    # === FlashVoice 模糊音（由设置生成，请勿手改） ===")
            fuzzyRules.forEach { block.add("    $it") }
            lines.addAll(algebraIdx + 1, block)
        }

        if (predictEnabled) {
            val processorsIdx = indexOfLine("  processors:")
            if (processorsIdx < 0) {
                Log.e(TAG, "processors marker not found")
                return null
            }
            lines.add(processorsIdx + 1, "    - predictor  # FlashVoice 智能联想")

            val translatorsIdx = indexOfLine("  translators:")
            if (translatorsIdx < 0) {
                Log.e(TAG, "translators marker not found")
                return null
            }
            lines.add(translatorsIdx + 1, "    - predict_translator  # FlashVoice 智能联想")

            val switchesIdx = indexOfLine("switches:")
            if (switchesIdx >= 0) {
                lines.addAll(
                    switchesIdx + 1,
                    listOf(
                        "  - name: prediction  # FlashVoice 智能联想开关",
                        "    states: [ 关, 开 ]",
                        "    reset: 1",
                    ),
                )
            }
        }

        val sb = StringBuilder(lines.joinToString("\n"))
        if (predictEnabled) {
            sb.append("\n")
                .append("# === FlashVoice 智能联想配置 ===\n")
                .append("predictor:\n")
                .append("  db: predict.db\n")
                .append("  max_candidates: 5\n")
                .append("  max_iterations: 0  # 连续联想不限轮次\n")
        }
        return sb.toString()
    }

    /**
     * 生成覆盖版 rime_ice.dict.yaml（基于 assets 原件）：
     * 紧跟在 8105 之后启用 cn_dicts/41448 大字表（常用字按 8105 权重靠前，生僻字/异体字由 41448 殿后）。
     */
    private fun buildOverrideDict(context: Context): String? {
        val original = context.assets.open("ime-data/rime_ice.dict.yaml")
            .bufferedReader().use { it.readText() }
            .replace("\r\n", "\n")
        val lines = original.split("\n").toMutableList()
        val enableLine = "  - cn_dicts/41448  # 大字表（FlashVoice 启用，置于 8105 之后）"

        val commentedIdx = lines.indexOfFirst {
            it.trimStart().startsWith("#") && it.contains("cn_dicts/41448")
        }
        if (commentedIdx >= 0) {
            lines[commentedIdx] = enableLine
            return lines.joinToString("\n")
        }

        val alreadyEnabled = lines.any {
            !it.trimStart().startsWith("#") && it.contains("cn_dicts/41448")
        }
        if (alreadyEnabled) {
            return original
        }

        val idx8105 = lines.indexOfFirst { it.contains("cn_dicts/8105") }
        if (idx8105 < 0) {
            Log.e(TAG, "cn_dicts/8105 marker not found")
            return null
        }
        lines.add(idx8105 + 1, enableLine)
        return lines.joinToString("\n")
    }

    private fun copyAssetsRecursive(context: Context, assetPath: String, destDir: File) {
        val children = context.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            destDir.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                destDir.outputStream().use { output -> input.copyTo(output) }
            }
            return
        }
        destDir.mkdirs()
        for (child in children) {
            copyAssetsRecursive(context, "$assetPath/$child", File(destDir, child))
        }
    }
}
