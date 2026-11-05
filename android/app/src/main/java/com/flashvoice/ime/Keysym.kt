package com.flashvoice.ime

/**
 * X11 keysym 常量（与 librime include/X11/keysymdef.h 一致）。
 * 可打印 ASCII 直接取 char.code；这里只列控制类。
 */
object Keysym {
    const val BACK_SPACE = 0xFF08
    const val TAB = 0xFF09
    const val RETURN = 0xFF0D
    const val ESCAPE = 0xFF1B
    const val SHIFT_L = 0xFFE1
    const val CONTROL_L = 0xFFE3
    const val ALT_L = 0xFFE9
    const val SPACE = 0x0020

    /** rime_api.h 中的修饰掩码 */
    object Mask {
        const val SHIFT = 1
        const val LOCK = 2
        const val CONTROL = 4
        const val ALT = 8
        const val RELEASE = 16
    }

    fun fromAscii(c: Char): Int = c.code
}
