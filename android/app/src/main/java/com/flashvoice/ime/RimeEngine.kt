package com.flashvoice.ime

import android.content.Context
import android.util.Log

/** 键盘一次按键后的完整状态快照 */
data class ImeState(
    val input: String,
    val candidates: List<String>,
    val highlighted: Int,
    val pageNo: Int,
    val isLastPage: Boolean,
    val composing: Boolean,
)

/**
 * RIME 引擎单例。同步调用模型（D2）：
 * 按键 -> processKey -> 取 context/commit -> 渲染，全程 < 30ms。
 * 线程模型：所有引擎调用经 [lock] 串行化；部署/维护走 [initIfNeeded] 的后台流程。
 */
object RimeEngine {
    private const val TAG = "FlashVoiceRime"

    private val lock = Any()
    private var initialized = false
    private var session: Long = 0

    var ready = false
        private set

    /** 初始化引擎（含数据部署后的维护流程）。应在后台线程调用。 */
    fun initIfNeeded(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val shared = RimeDeployer.sharedDataDir(context).absolutePath
            val user = RimeDeployer.userDataDir(context).absolutePath
            val log = RimeDeployer.logDir(context).absolutePath
            // prebuilt 目录与 shared 相同：暂无离线预编译产物（rime-ice build/ 为空），
            // 后续引入预编译 bin 时改指独立目录即可加速首启。
            RimeNative.nativeSetup(shared, user, log, shared)
            RimeNative.nativeStartMaintenance(true)
            RimeNative.nativeJoinMaintenanceThread()
            initialized = true
            ready = true
            Log.i(TAG, "RimeEngine initialized (schema deployed)")
        }
    }

    /** 部署/设置变更后重建会话（maintenance 已在 initIfNeeded 内 join 完成） */
    fun resetSession() {
        synchronized(lock) {
            if (session != 0L) RimeNative.nativeDestroySession(session)
            session = RimeNative.nativeCreateSession()
        }
    }

    /** 设置变更（如模糊音）后：全量维护 + 重建会话。在后台线程调用。 */
    fun applyConfigChange() {
        synchronized(lock) {
            RimeNative.nativeStartMaintenance(true)
            RimeNative.nativeJoinMaintenanceThread()
            if (session != 0L) RimeNative.nativeDestroySession(session)
            session = RimeNative.nativeCreateSession()
        }
    }

    fun ensureSession(): Long =
        synchronized(lock) {
            if (session == 0L) session = RimeNative.nativeCreateSession()
            session
        }

    fun processKey(keysym: Int, mask: Int = 0): Boolean {
        val s = ensureSession()
        return synchronized(lock) { RimeNative.nativeProcessKey(s, keysym, mask) }
    }

    /** 取走 commit buffer（有则返回上屏文本并清空，无则 null） */
    fun consumeCommit(): String? {
        val s = ensureSession()
        return synchronized(lock) { RimeNative.nativePeekCommit(s) }
    }

    fun clearComposition() {
        val s = ensureSession()
        synchronized(lock) { RimeNative.nativeClearComposition(s) }
    }

    fun selectCandidate(index: Int): Boolean {
        val s = ensureSession()
        return synchronized(lock) { RimeNative.nativeSelectCandidate(s, index) }
    }

    fun pageBackward(): Boolean {
        val s = ensureSession()
        return synchronized(lock) { RimeNative.nativeChangePage(s, true) }
    }

    fun pageForward(): Boolean {
        val s = ensureSession()
        return synchronized(lock) { RimeNative.nativeChangePage(s, false) }
    }

    fun setOption(name: String, value: Boolean) {
        val s = ensureSession()
        synchronized(lock) { RimeNative.nativeSetOption(s, name, value) }
    }

    fun getOption(name: String): Boolean {
        val s = ensureSession()
        return synchronized(lock) { RimeNative.nativeGetOption(s, name) }
    }

    /** 当前状态快照（无组合时 composing=false, candidates 空） */
    fun snapshot(): ImeState {
        val s = ensureSession()
        return synchronized(lock) {
            val ctx = RimeNative.nativeGetContext(s)
            val st = RimeNative.nativeGetStatus(s)
            ImeState(
                input = ctx?.input ?: "",
                candidates = ctx?.candidates?.toList() ?: emptyList(),
                highlighted = ctx?.highlighted ?: 0,
                pageNo = ctx?.pageNo ?: 0,
                isLastPage = ctx?.isLastPage ?: true,
                composing = st?.isComposing ?: false,
            )
        }
    }
}
