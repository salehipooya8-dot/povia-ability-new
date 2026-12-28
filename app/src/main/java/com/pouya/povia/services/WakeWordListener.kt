package com.pouya.povia.services

import android.content.Context
import com.pouya.povia.AssistantController
import com.pouya.povia.utils.TextUtils

/**
 * Always-on "پویا" detection with the offline Vosk engine (no beeps, no Google).
 * Words taught in "آموزش صدا" count as "پویا" too. Needs the offline model downloaded.
 */
class WakeWordListener(
    @Suppress("UNUSED_PARAMETER") context: Context,
    private val controller: AssistantController,
    @Suppress("unused") private val language: () -> String
) {
    private var running = false
    private var warned = false
    private val defaults = listOf("پویا", "پوویا", "پوییا", "povia", "poya", "pouya", "پوی یا", "پو یا")

    private fun words(): List<String> =
        (defaults + controller.prefs.settings.value.wakeVariants).map { TextUtils.normalize(it) }.filter { it.isNotBlank() }.distinct()

    fun setActive(on: Boolean) {
        if (on == running) return
        if (on && !controller.vosk.anyInstalled()) {
            if (!warned) {
                warned = true
                controller.report("برای کار کردن «پویا»، مدل آفلاین Vosk را از تنظیمات دانلود کن.")
            }
            return
        }
        running = on
        if (on) {
            controller.vosk.startWake(
                words(),
                onHit = { controller.onWake(it) },
                onError = { msg -> running = false; controller.report(msg) }
            )
        } else {
            controller.vosk.stopWake()
        }
    }
}
