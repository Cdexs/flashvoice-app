package com.flashvoice.ime

import android.content.Context
import android.util.Log
import java.io.File

/**
 * RIME 数据部署器：
 * 1. assets/ime-data（rime-ice 快照）首次复制到 filesDir/rime/data（版本号变化时增量重复制）
 * 2. 模糊音等用户覆盖：写 filesDir/rime/user/rime_ice.schema.yaml（user 目录优先于 shared 目录），
 *    关闭时删除覆盖文件即回到雾凇原生行为——不改 vendor 原文件，避免与上游漂移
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

    /** 应用模糊音覆盖（返回是否有变更需要重部署） */
    fun applyFuzzyOverride(context: Context): Boolean {
        val rules = SettingsStore.enabledFuzzyRules(context)
        val override = File(userDataDir(context), "rime_ice.schema.yaml")
        val want = buildOverrideSchema(context, rules)
        if (want == null) {
            if (override.exists()) {
                override.delete()
                Log.i(TAG, "fuzzy override removed")
                return true
            }
            return false
        }
        if (!override.exists() || override.readText() != want) {
            override.parentFile?.mkdirs()
            override.writeText(want)
            Log.i(TAG, "fuzzy override written (${rules.size} rules)")
            return true
        }
        return false
    }

    /**
     * 生成覆盖版 schema：在 assets 原件的基础上，
     * 于 "  algebra:" 行后插入模糊音 derive 规则。
     * 其余内容与雾凇原文件逐字节一致（规则来自 settings-defaults.json）。
     */
    private fun buildOverrideSchema(context: Context, rules: List<String>): String? {
        if (rules.isEmpty()) return null
        val original = context.assets.open("ime-data/rime_ice.schema.yaml")
            .bufferedReader().use { it.readText() }
        val marker = "  algebra:"
        val idx = original.indexOf(marker)
        if (idx < 0) {
            Log.e(TAG, "algebra marker not found in rime_ice.schema.yaml")
            return null
        }
        val insertAt = idx + marker.length
        val block = buildString {
            append("\n")
            append("    # === FlashVoice 模糊音（由设置生成，请勿手改） ===\n")
            for (r in rules) append("    $r\n")
        }
        return original.substring(0, insertAt) + block + original.substring(insertAt)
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
