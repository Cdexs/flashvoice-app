package com.flashvoice.ime

/**
 * librime C API 的 JNI 边界（实现在 native-core/android/jni/rime_jni.cc）。
 * 与 iOS 的 RimeBridge（Obj-C++）保持同语义桥协议。
 */
object RimeNative {
    init {
        System.loadLibrary("flashvoice_rime")
    }

    // ---- 初始化 ----
    external fun nativeSetup(
        sharedDataDir: String,
        userDataDir: String,
        logDir: String,
        prebuiltDir: String,
    ): Boolean

    external fun nativeStartMaintenance(fullCheck: Boolean): Boolean
    external fun nativeJoinMaintenanceThread(): Boolean
    external fun nativeFinalize()

    // ---- 会话 ----
    external fun nativeCreateSession(): Long
    external fun nativeDestroySession(session: Long)

    // ---- 输入 ----
    external fun nativeProcessKey(session: Long, keysym: Int, mask: Int): Boolean
    external fun nativeClearComposition(session: Long)
    external fun nativeSelectCandidate(session: Long, index: Int): Boolean
    external fun nativeSelectCandidateGlobal(session: Long, index: Int): Boolean
    external fun nativeChangePage(session: Long, backward: Boolean): Boolean

    // ---- 状态 ----
    external fun nativePeekCommit(session: Long): String?
    external fun nativeGetContext(session: Long): RimeContextData?
    external fun nativeGetStatus(session: Long): RimeStatusData?
    external fun nativeGetCandidates(session: Long, start: Int, limit: Int): Array<String>?

    // ---- 选项 ----
    external fun nativeSetOption(session: Long, option: String, value: Boolean)
    external fun nativeGetOption(session: Long, option: String): Boolean
}

/** 组句上下文：拼音回显 + 当前页候选 */
class RimeContextData(
    val input: String,
    val candidates: Array<String>,
    val highlighted: Int,
    val pageNo: Int,
    val isLastPage: Boolean,
    val pageSize: Int,
)

/** 会话状态 */
class RimeStatusData(
    val schemaId: String,
    val isAsciiMode: Boolean,
    val isComposing: Boolean,
    val isDisabled: Boolean,
)
