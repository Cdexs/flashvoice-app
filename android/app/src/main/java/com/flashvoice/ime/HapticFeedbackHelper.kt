package com.flashvoice.ime

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * 统一震动与反馈异步调度工具：
 * - 缓存 Vibrator 实例与预构建 VibrationEffect，消除每次击键的 getSystemService 与查询 IPC；
 * - 将震动与音效派发至单一高优先级反馈线程执行，实现主线程零 Binder IPC 阻塞；
 * - 供键盘按键、Emoji 面板及 RN 设置页滑动条实时预览共用，确保四档震动强度（弱/一般/较强/最强）手感一致。
 */
object HapticFeedbackHelper {

    private val feedbackThread by lazy {
        HandlerThread("fv-feedback", Process.THREAD_PRIORITY_URGENT_AUDIO).apply { start() }
    }
    private val feedbackHandler by lazy { Handler(feedbackThread.looper) }

    private val vibInitLock = Any()
    @Volatile
    private var vibResolved = false
    @Volatile
    private var cachedVibrator: Vibrator? = null
    @Volatile
    private var cachedHasVibrator = false

    @Volatile
    private var weakEffect: VibrationEffect? = null
    @Volatile
    private var normalEffect: VibrationEffect? = null
    @Volatile
    private var highEffect: VibrationEffect? = null
    @Volatile
    private var strongEffect: VibrationEffect? = null

    /** 在高优先级异步线程执行震动/音效等即时反馈动作，避免阻塞 UI 主线程 */
    fun postFeedback(block: () -> Unit) {
        feedbackHandler.post(block)
    }

    fun triggerFromSettings(context: Context, view: View? = null) {
        val prefs = SettingsStore.prefs(context)
        if (!prefs.getBoolean(SettingsStore.KEY_HAPTICS, true)) return
        trigger(context, view, SettingsStore.hapticStrength(context))
    }

    fun trigger(context: Context, view: View? = null, strength: String) {
        val appCtx = context.applicationContext
        ensureVibratorCached(appCtx)
        val vib = cachedVibrator
        if (vib != null && cachedHasVibrator) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = when (strength) {
                    SettingsStore.HAPTIC_WEAK -> weakEffect
                    SettingsStore.HAPTIC_NORMAL, SettingsStore.HAPTIC_MEDIUM -> normalEffect
                    SettingsStore.HAPTIC_HIGH -> highEffect
                    else -> strongEffect
                }
                if (effect != null) {
                    feedbackHandler.post {
                        try {
                            vib.vibrate(effect)
                        } catch (_: Throwable) {
                        }
                    }
                    return
                }
            } else {
                val ms = when (strength) {
                    SettingsStore.HAPTIC_WEAK -> 7L
                    SettingsStore.HAPTIC_NORMAL, SettingsStore.HAPTIC_MEDIUM -> 14L
                    SettingsStore.HAPTIC_HIGH -> 16L
                    else -> 23L
                }
                @Suppress("DEPRECATION")
                feedbackHandler.post {
                    try {
                        vib.vibrate(ms)
                    } catch (_: Throwable) {
                    }
                }
                return
            }
        }
        // 设备无 Vibrator 硬件时兜底走 View 系统触感
        val constant = if (strength == SettingsStore.HAPTIC_WEAK) {
            HapticFeedbackConstants.CLOCK_TICK
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view?.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    @Suppress("DEPRECATION")
    private fun ensureVibratorCached(appContext: Context) {
        if (vibResolved) return
        synchronized(vibInitLock) {
            if (vibResolved) return
            try {
                val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                val hasVib = vib?.hasVibrator() == true
                cachedVibrator = vib
                cachedHasVibrator = hasVib
                if (hasVib && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val hasAmp = vib.hasAmplitudeControl()
                    // 较上一版整体 +15%：弱(7ms/58)、一般(14ms/159)、较强(16ms/187)、最强(23ms/255)
                    weakEffect = VibrationEffect.createOneShot(
                        7L,
                        if (hasAmp) 58 else VibrationEffect.DEFAULT_AMPLITUDE,
                    )
                    normalEffect = VibrationEffect.createOneShot(
                        14L,
                        if (hasAmp) 159 else VibrationEffect.DEFAULT_AMPLITUDE,
                    )
                    highEffect = VibrationEffect.createOneShot(
                        16L,
                        if (hasAmp) 187 else VibrationEffect.DEFAULT_AMPLITUDE,
                    )
                    strongEffect = VibrationEffect.createOneShot(
                        23L,
                        if (hasAmp) 255 else VibrationEffect.DEFAULT_AMPLITUDE,
                    )
                }
            } catch (_: Throwable) {
                cachedVibrator = null
                cachedHasVibrator = false
            } finally {
                vibResolved = true
            }
        }
    }
}
