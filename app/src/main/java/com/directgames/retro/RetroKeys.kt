package com.directgames.retro

import android.view.KeyEvent

/** Android's keys by the numbers engines give them. */
object RetroKeys {
    fun of(code: Int): Int? = when (code) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 97 + code - KeyEvent.KEYCODE_A
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> 48 + code - KeyEvent.KEYCODE_0
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> 282 + code - KeyEvent.KEYCODE_F1
        KeyEvent.KEYCODE_ENTER -> 13; KeyEvent.KEYCODE_ESCAPE -> 27; KeyEvent.KEYCODE_SPACE -> 32; KeyEvent.KEYCODE_DEL -> 8; KeyEvent.KEYCODE_TAB -> 9; KeyEvent.KEYCODE_FORWARD_DEL -> 127; KeyEvent.KEYCODE_INSERT -> 277
        KeyEvent.KEYCODE_SHIFT_RIGHT -> 303; KeyEvent.KEYCODE_SHIFT_LEFT -> 304; KeyEvent.KEYCODE_CTRL_RIGHT -> 305; KeyEvent.KEYCODE_CTRL_LEFT -> 306; KeyEvent.KEYCODE_ALT_RIGHT -> 307; KeyEvent.KEYCODE_ALT_LEFT -> 308
        KeyEvent.KEYCODE_MINUS -> 45; KeyEvent.KEYCODE_EQUALS -> 61; KeyEvent.KEYCODE_COMMA -> 44; KeyEvent.KEYCODE_PERIOD -> 46; KeyEvent.KEYCODE_SLASH -> 47
        KeyEvent.KEYCODE_SEMICOLON -> 59; KeyEvent.KEYCODE_APOSTROPHE -> 39; KeyEvent.KEYCODE_LEFT_BRACKET -> 91; KeyEvent.KEYCODE_RIGHT_BRACKET -> 93; KeyEvent.KEYCODE_BACKSLASH -> 92; KeyEvent.KEYCODE_GRAVE -> 96
        else -> null
    }
}
