package com.flashvoice

import android.content.Intent
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultNewArchitectureEntryPoint.fabricEnabled
import com.facebook.react.defaults.DefaultReactActivityDelegate

class MainActivity : ReactActivity() {

  /**
   * Returns the name of the main component registered from JavaScript. This is used to schedule
   * rendering of the component.
   */
  override fun getMainComponentName(): String = "FlashVoice"

  /**
   * Returns the instance of the [ReactActivityDelegate]. We use [DefaultReactActivityDelegate]
   * which allows you to enable New Architecture with a single boolean flags [fabricEnabled]
   */
  override fun createReactActivityDelegate(): ReactActivityDelegate =
      DefaultReactActivityDelegate(this, mainComponentName, fabricEnabled)

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    consumeLaunchScreen(intent)
  }

  override fun onCreate(savedInstanceState: android.os.Bundle?) {
    super.onCreate(savedInstanceState)
    consumeLaunchScreen(intent)
  }

  /** 工具栏设置键跳入：读取初始屏标记供 RN 读取（getLaunchTarget） */
  private fun consumeLaunchScreen(intent: Intent?) {
    val target = intent?.getStringExtra(EXTRA_LAUNCH_SCREEN)
    if (!target.isNullOrBlank()) {
      launchTarget = target
    }
  }

  companion object {
    const val EXTRA_LAUNCH_SCREEN = "launch_screen"

    /** RN 一次性读取；由 MainActivity 从 intent extra 写入 */
    @Volatile
    var launchTarget: String? = null
  }
}
