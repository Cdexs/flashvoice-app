package com.flashvoice.ime

import android.content.Context
import android.util.Log
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.RoomOptions
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 语音输入控制器（第二阶段）：LiveKit 连接后端 ASR 语音服务网关。
 *
 * 流程：connect(url, token) → 发布麦克风流 → 收网关 DataChannel JSON 消息（契约见
 * docs/phase2-plan.md §2）→ partial 交由键盘展示 / final 立即上屏。
 * 连接生命周期 = 一次语音会话（按需连接，停止即断开）。
 */
class VoiceInputController(private val appContext: Context) {

    enum class State { IDLE, CONNECTING, LISTENING }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var room: Room? = null
    private var state = State.IDLE

    /** 中间结果（频繁，仅展示） */
    var onPartial: ((String) -> Unit)? = null

    /** 最终结果（键盘立即上屏） */
    var onFinal: ((String) -> Unit)? = null

    /** 状态变化：LISTENING / IDLE / 错误信息（非空 msg = 异常结束） */
    var onStateChanged: ((State, String?) -> Unit)? = null

    val isBusy: Boolean get() = state != State.IDLE

    fun start(gatewayUrl: String, token: String) {
        if (state != State.IDLE) return
        setState(State.CONNECTING, null)
        scope.launch {
            try {
                val r = LiveKit.create(appContext)
                room = r
                scope.launch {
                    r.events.collect { event -> handleEvent(event) }
                }
                r.connect(gatewayUrl, token, ConnectOptions(autoSubscribe = false))
                r.localParticipant.setMicrophoneEnabled(true)
                setState(State.LISTENING, null)
                Log.i(TAG, "voice connected & mic published")
            } catch (e: Throwable) {
                Log.e(TAG, "voice connect failed", e)
                teardown()
                setState(State.IDLE, "语音连接失败：${e.message}")
            }
        }
    }

    fun stop() {
        if (state == State.IDLE) return
        scope.launch {
            teardown()
            setState(State.IDLE, null)
        }
    }

    private suspend fun teardown() {
        runCatching { room?.localParticipant?.setMicrophoneEnabled(false) }
        runCatching { room?.disconnect() }
        runCatching { room?.release() }
        room = null
    }

    private fun handleEvent(event: RoomEvent) {
        when (event) {
            is RoomEvent.DataReceived -> {
                val text = String(event.data, Charsets.UTF_8)
                handleMessage(text)
            }
            is RoomEvent.Disconnected -> {
                if (state != State.IDLE) {
                    scope.launch { teardown() }
                    setState(State.IDLE, null)
                }
            }
            else -> {}
        }
    }

    private fun handleMessage(raw: String) {
        val obj = try {
            JSONObject(raw)
        } catch (e: Exception) {
            // 不打印原文：网关消息可能包含识别文本（隐私）
            Log.w(TAG, "bad gateway message (${raw.length} chars, invalid json)")
            return
        }
        when (obj.optString("type")) {
            "asr.partial" -> onPartial?.invoke(obj.optString("text"))
            "asr.final" -> {
                val text = obj.optString("text")
                if (text.isNotEmpty()) onFinal?.invoke(text)
            }
            "asr.error" -> {
                scope.launch { teardown() }
                setState(State.IDLE, "网关错误：${obj.optString("message")}")
            }
        }
    }

    private fun setState(s: State, error: String?) {
        state = s
        onStateChanged?.invoke(s, error)
    }

    fun release() {
        scope.launch { teardown() }
        scope.cancel()
    }

    companion object {
        private const val TAG = "FlashVoiceInput"
    }
}
