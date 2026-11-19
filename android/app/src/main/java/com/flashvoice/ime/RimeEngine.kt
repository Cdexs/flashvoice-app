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

/** 展开面板里的候选项：index 为 librime 全局序号（跨页） */
data class CandidateEntry(val index: Int, val text: String)

/**
 * RIME 引擎单例。同步调用模型（D2）：
 * 按键 -> processKey -> 取 context/commit -> 渲染，全程 < 30ms。
 *
 * 线程模型（重要）：
 * - [lock] 串行化所有 librime 调用（librime 的 session 不是线程安全的）。
 * - 部署/维护（首次全量部署可达数十秒）**仍在锁内**执行，但执行前先把 [ready] 置 false；
 *   所有输入路径在进入锁之前做一次 [ready] 快检，未就绪时立即返回 fallback，
 *   不会排队等锁 —— 部署期间按键降级为直出字母，不会卡住 IME/ANR。
 * - 进入锁后再查一次 [ready]，消除"检查通过后部署恰好开始"的竞态。
 */
object RimeEngine {
    private const val TAG = "FlashVoiceRime"

    private val lock = Any()
    private var initialized = false
    private var session: Long = 0

    /** 引擎可接受输入（部署/维护期间为 false）。跨线程读取，必须 volatile。 */
    @Volatile
    var ready = false
        private set

    private val emptyState = ImeState(
        input = "",
        candidates = emptyList(),
        highlighted = 0,
        pageNo = 0,
        isLastPage = true,
        composing = false,
    )

    /** 初始化引擎（含数据部署后的维护流程）。应在后台线程调用。 */
    fun initIfNeeded(context: Context) {
        synchronized(lock) {
            if (initialized) return
            ready = false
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

    /** 部署/设置变更后重建会话（maintenance 已在调用方所在线程 join 完成） */
    fun resetSession() {
        synchronized(lock) {
            if (!ready) return
            if (session != 0L) RimeNative.nativeDestroySession(session)
            session = RimeNative.nativeCreateSession()
        }
    }

    /** 设置变更（如模糊音）后：全量维护 + 重建会话。在后台线程调用。 */
    fun applyConfigChange() {
        synchronized(lock) {
            if (!initialized) return
            ready = false
            try {
                RimeNative.nativeStartMaintenance(true)
                RimeNative.nativeJoinMaintenanceThread()
                if (session != 0L) RimeNative.nativeDestroySession(session)
                session = RimeNative.nativeCreateSession()
            } finally {
                ready = true
            }
        }
    }

    fun processKey(keysym: Int, mask: Int = 0): Boolean =
        withSession(false) { RimeNative.nativeProcessKey(it, keysym, mask) }

    /** 取走 commit buffer（有则返回上屏文本并清空，无则 null） */
    fun consumeCommit(): String? =
        withSession(null) { RimeNative.nativePeekCommit(it) }

    fun clearComposition() {
        withSession(Unit) { RimeNative.nativeClearComposition(it) }
    }

    fun selectCandidate(index: Int): Boolean =
        withSession(false) { RimeNative.nativeSelectCandidate(it, index) }

    /** 按全局序号选词（展开面板跨页候选用） */
    fun selectCandidateGlobal(index: Int): Boolean =
        withSession(false) { RimeNative.nativeSelectCandidateGlobal(it, index) }

    /**
     * 收集当前组合的跨页候选，收集完恢复到原页，不改变用户看到的分页状态。
     * 供展开候选面板使用；上限 [limit] 防止异常状态下列表无限增长。
     */
    fun allCandidates(limit: Int = 200): List<CandidateEntry> =
        collectCandidates(limit)

    /**
     * 支持可中断的跨页候选收集（用于后台异步预取，避免与主线程下一次按键争锁）。
     * 一旦 [shouldAbort] 返回 true，立刻中止翻页并恢复原页码后退出。
     */
    fun collectCandidates(
        limit: Int = 200,
        shouldAbort: () -> Boolean = { false },
    ): List<CandidateEntry> {
        if (!ready || shouldAbort()) return emptyList()
        synchronized(lock) {
            if (!ready || shouldAbort()) return emptyList()
            if (session == 0L) session = RimeNative.nativeCreateSession()
            var ctx = RimeNative.nativeGetContext(session) ?: return emptyList()
            if (ctx.candidates.isEmpty()) return emptyList()
            val out = ArrayList<CandidateEntry>(limit.coerceAtMost(64))
            var advances = 0
            var aborted = false
            while (true) {
                for (c in ctx.candidates) {
                    if (out.size >= limit) break
                    out.add(CandidateEntry(out.size, c))
                }
                if (out.size >= limit || ctx.isLastPage) break
                if (shouldAbort()) {
                    aborted = true
                    break
                }
                if (!RimeNative.nativeChangePage(session, false)) break
                advances++
                if (shouldAbort()) {
                    aborted = true
                    break
                }
                ctx = RimeNative.nativeGetContext(session) ?: break
            }
            // 恢复原页，保证中断或展开均不改变用户可见的当前页码
            repeat(advances) { RimeNative.nativeChangePage(session, true) }
            return if (aborted) emptyList() else out
        }
    }

    fun pageBackward(): Boolean =
        withSession(false) { RimeNative.nativeChangePage(it, true) }

    fun pageForward(): Boolean =
        withSession(false) { RimeNative.nativeChangePage(it, false) }

    fun setOption(name: String, value: Boolean) {
        withSession(Unit) { RimeNative.nativeSetOption(it, name, value) }
    }

    fun getOption(name: String): Boolean =
        withSession(false) { RimeNative.nativeGetOption(it, name) }

    /** 当前状态快照（无组合时 composing=false, candidates 空） */
    fun snapshot(): ImeState = withSession(emptyState) { s ->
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

    /**
     * 若引擎未就绪，立即返回 [fallback]（不阻塞）；否则在锁内复用/创建 session 执行 [block]。
     * 未就绪时按键降级为直出，部署完成后再自动恢复。
     */
    private fun <T> withSession(fallback: T, block: (Long) -> T): T {
        if (!ready) return fallback
        synchronized(lock) {
            if (!ready) return fallback
            if (session == 0L) session = RimeNative.nativeCreateSession()
            return block(session)
        }
    }
}
