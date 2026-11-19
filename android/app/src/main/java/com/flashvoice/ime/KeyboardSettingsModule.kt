package com.flashvoice.ime

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.WritableNativeMap

/**
 * RN 主应用 ↔ 键盘设置的桥接模块。
 * 注意：RIME 数据部署只发生在 IME 服务进程（避免跨进程 leveldb 冲突），
 * 本模块改设置只 bump configVersion，键盘面板下次唤起时自动应用。
 */
class KeyboardSettingsModule(private val reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    override fun getName() = "KeyboardSettings"

    @ReactMethod
    fun getSettings(promise: Promise) {
        val map = WritableNativeMap()
        SettingsStore.snapshot(reactContext).forEach { (k, v) ->
            when (v) {
                is String -> map.putString(k, v as String)
                is Boolean -> map.putBoolean(k, v)
                is Int -> map.putInt(k, v)
                is Set<*> -> map.putArray(
                    k,
                    com.facebook.react.bridge.Arguments.createArray().apply {
                        v.forEach { pushString(it as String) }
                    },
                )
                else -> map.putNull(k)
            }
        }
        promise.resolve(map)
    }

    @ReactMethod
    fun setThemeMode(mode: String) = SettingsStore.setThemeMode(reactContext, mode)

    @ReactMethod
    fun setFuzzyEnabled(ids: com.facebook.react.bridge.ReadableArray) {
        val set = mutableSetOf<String>()
        for (i in 0 until ids.size()) {
            val id = ids.getString(i) ?: continue
            set.add(id)
        }
        SettingsStore.setFuzzyEnabled(reactContext, set)
    }

    @ReactMethod
    fun setPredict(value: Boolean) = SettingsStore.setPredict(reactContext, value)

    @ReactMethod
    fun setKeyboardHeight(dp: Int) = SettingsStore.setKeyboardHeight(reactContext, dp)

    @ReactMethod
    fun setKeyboardWidth(pct: Int) = SettingsStore.setKeyboardWidth(reactContext, pct)

    @ReactMethod
    fun setLetterCase(mode: String) = SettingsStore.setLetterCase(reactContext, mode)

    @ReactMethod
    fun setVoiceGateway(url: String) = SettingsStore.setVoiceGateway(reactContext, url)

    @ReactMethod
    fun setVoiceToken(token: String) = SettingsStore.setVoiceToken(reactContext, token)

    /** 语音配置状态（Token 不回传明文，只回是否已设置） */
    @ReactMethod
    fun getVoiceConfig(promise: Promise) {
        val map = WritableNativeMap()
        map.putString("gatewayUrl", SettingsStore.voiceGateway(reactContext))
        map.putBoolean("hasToken", SettingsStore.voiceToken(reactContext).isNotEmpty())
        promise.resolve(map)
    }

    /** 工具栏设置键跳转标记（一次性读取后清除） */
    @ReactMethod
    fun getLaunchTarget(promise: Promise) {
        val target = com.flashvoice.MainActivity.launchTarget
        com.flashvoice.MainActivity.launchTarget = null
        promise.resolve(target)
    }

    @ReactMethod
    fun setHaptics(value: Boolean) {
        SettingsStore.setHaptics(reactContext, value)
        if (value) {
            HapticFeedbackHelper.triggerFromSettings(reactContext)
        }
    }

    @ReactMethod
    fun setHapticStrength(strength: String) {
        SettingsStore.setHapticStrength(reactContext, strength)
        HapticFeedbackHelper.trigger(reactContext, null, strength)
    }

    @ReactMethod
    fun setSound(value: Boolean) = SettingsStore.setSound(reactContext, value)

    /** 本输入法是否为系统当前默认输入法 */
    @ReactMethod
    fun isDefaultIme(promise: Promise) {
        val def = Settings.Secure.getString(
            reactContext.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD
        ) ?: ""
        promise.resolve(def.startsWith(reactContext.packageName + "/"))
    }

    /** 跳转系统输入法设置页（启用/切换） */
    @ReactMethod
    fun openImeSettings() {
        val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        reactContext.startActivity(intent)
    }

    /** 部署状态（版本/是否就绪），供设置页诊断展示 */
    @ReactMethod
    fun getDeployStatus(promise: Promise) {
        val map = WritableNativeMap()
        map.putString("bundledVersion", RimeDeployer.bundledDataVersion(reactContext))
        map.putBoolean("dataReady", RimeDeployer.isDataReady(reactContext))
        promise.resolve(map)
    }

    /** 当前 Android 应用版本号（读取 PackageInfo.versionName，兜底 "0.1"） */
    @ReactMethod
    fun getAppVersion(promise: Promise) {
        val version = try {
            val pm = reactContext.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(reactContext.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(reactContext.packageName, 0)
            }
            info.versionName?.takeIf { it.isNotBlank() } ?: "0.1"
        } catch (_: Throwable) {
            "0.1"
        }
        promise.resolve(version)
    }
}
