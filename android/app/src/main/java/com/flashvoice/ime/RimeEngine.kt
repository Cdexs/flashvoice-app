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

/** 增量候选切片：entries 为全局序号条目，hasMore 经 +1 探测精准判定 */
data class CandidateSlice(
    val entries: List<CandidateEntry>,
    val hasMore: Boolean,
)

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
    private const val CAND_TAG = "FlashVoiceCand"
    private const val CANDIDATE_CHUNK_SIZE = 12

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
     * 收集当前组合的跨页候选（只读迭代器，不翻页、不改动 Compose/selected_index）。
     * 供展开候选面板使用；上限 [limit] 防止异常状态下列表无限增长。
     */
    fun allCandidates(limit: Int = 200): List<CandidateEntry> =
        collectCandidates(limit)

    /**
     * 通过 librime 只读迭代器按段收集 [0, limit) 全局候选。
     */
    fun collectCandidates(
        limit: Int = 200,
        shouldAbort: () -> Boolean = { false },
    ): List<CandidateEntry> = candidatesFrom(0, limit, shouldAbort).entries

    /**
     * 从全局序号 [start] 起分段读取最多 [count] 条候选：
     * - 底层调用 candidate_list_from_index 只读迭代，不翻页、不改 selected_index、不触发 Compose；
     * - 按 [CANDIDATE_CHUNK_SIZE] 分段并释放 [lock]，使主线程按键在任一分段边界可即时插队让路；
     * - 末段额外多读 1 条作为 EOF 探测位，精准判定是否还有更多候选。
     */
    fun candidatesFrom(
        start: Int,
        count: Int,
        shouldAbort: () -> Boolean = { false },
    ): CandidateSlice {
        if (!ready || start < 0 || count <= 0 || shouldAbort()) {
            return CandidateSlice(emptyList(), false)
        }
        val out = ArrayList<CandidateEntry>(count.coerceAtMost(64))
        var cursor = start
        var hasMore = false
        while (out.size < count) {
            if (!ready || shouldAbort()) return CandidateSlice(emptyList(), false)
            val remaining = count - out.size
            val isFinalChunk = remaining <= CANDIDATE_CHUNK_SIZE
            val chunkTarget = minOf(remaining, CANDIDATE_CHUNK_SIZE)
            val req = if (isFinalChunk) chunkTarget + 1 else chunkTarget
            var aborted = false
            var hitEnd = false
            synchronized(lock) {
                if (!ready || shouldAbort()) {
                    aborted = true
                } else {
                    if (session == 0L) session = RimeNative.nativeCreateSession()
                    val batch = RimeNative.nativeGetCandidates(session, cursor, req)
                    if (batch == null || batch.isEmpty()) {
                        hasMore = false
                        hitEnd = true
                    } else if (isFinalChunk) {
                        hasMore = batch.size > chunkTarget
                        val take = minOf(batch.size, chunkTarget)
                        for (i in 0 until take) {
                            out.add(CandidateEntry(cursor + i, batch[i]))
                        }
                        cursor += take
                        hitEnd = !hasMore
                    } else {
                        for (i in batch.indices) {
                            out.add(CandidateEntry(cursor + i, batch[i]))
                        }
                        cursor += batch.size
                        if (batch.size < req) {
                            hasMore = false
                            hitEnd = true
                        }
                    }
                }
            }
            if (aborted || shouldAbort()) return CandidateSlice(emptyList(), false)
            if (hitEnd) break
        }
        Log.d(
            CAND_TAG,
            "candidatesFrom thread=${Thread.currentThread().name} start=$start req=$count got=${out.size} hasMore=$hasMore",
        )
        return CandidateSlice(out, hasMore)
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
