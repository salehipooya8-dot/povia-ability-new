package com.pouya.povia.skills

import android.content.Context
import com.pouya.povia.data.Awaiting
import com.pouya.povia.data.Command
import com.pouya.povia.data.ExecResult
import com.pouya.povia.data.VoiceSlot
import com.pouya.povia.utils.TextUtils

/**
 * A skill is one independent ability (checklist, reminder, memory, routine, files...).
 * To add a new ability: write an object implementing [Skill] and list it in [Skills.all].
 */
interface Skill {
    val id: String

    /** Looks at the whole raw sentence (punctuation intact). Most skills do not need this. */
    fun parseWhole(raw: String): Command.Custom? = null

    /** [t] is the normalized sentence, [tokens] its words, [c] the sentence without spaces. */
    fun parse(t: String, tokens: List<String>, c: String): Command.Custom?

    suspend fun run(ctx: Context, cmd: Command.Custom): ExecResult

    /** The user answered a question this skill asked; return the completed request or null. */
    fun continueWith(aw: Awaiting, answer: String): Command.Custom? = null
}

object Skills {
    val all: List<Skill> = listOf(RoutineSkill, ReminderSkill, ChecklistSkill, MemorySkill, FileSkill)

    fun parseWhole(raw: String): Command.Custom? = all.firstNotNullOfOrNull { it.parseWhole(raw) }

    fun parse(t: String, tokens: List<String>, c: String): Command.Custom? =
        all.firstNotNullOfOrNull { it.parse(t, tokens, c) }

    suspend fun run(ctx: Context, cmd: Command.Custom): ExecResult =
        all.firstOrNull { it.id == cmd.skill }?.run(ctx, cmd) ?: ExecResult("این مهارت پیدا نشد.", false, slot = VoiceSlot.FAILED)

    fun continueWith(aw: Awaiting, answer: String): Command? =
        all.firstOrNull { it.id == aw.skill }?.continueWith(aw, answer)

    // ---- helpers shared by skills ----

    fun has(c: String, vararg keys: String) = keys.any { c.contains(TextUtils.key(it)) }

    private val yes = setOf("بله", "اره", "آره", "باشه", "تایید", "تأیید", "yes", "ok", "okay", "بزن", "حتما")
    private val no = setOf("نه", "نخیر", "لغو", "نکن", "بیخیال", "no", "cancel", "کنسل")
    fun isYes(a: String) = TextUtils.normalize(a).split(" ").any { it in yes.map { y -> TextUtils.normalize(y) } }
    fun isNo(a: String) = TextUtils.normalize(a).split(" ").any { it in no.map { y -> TextUtils.normalize(y) } }

    /** Splits "do A, then B and then C" into steps (also used for routines). */
    private val stepSplit = Regex("[،,;؛\\n]+|\\s(?:و\\s)?(?:بعد از (?:اون|آن|ان)|بعدش|سپس|بعد(?!\\s+از\\s+ظهر))\\s")
    fun splitSteps(raw: String): List<String> =
        stepSplit.split(raw.replace('\u200c', ' ')).map { it.trim() }.filter { it.isNotBlank() }

    fun done(msg: String) = ExecResult(msg, true, slot = VoiceSlot.DONE)
    fun info(msg: String) = ExecResult(msg, true, slot = null)
    fun fail(msg: String) = ExecResult(msg, false, slot = VoiceSlot.FAILED)
    fun ask(msg: String, skill: String, data: Map<String, String>) =
        ExecResult(msg, true, awaiting = Awaiting(skill, data), slot = null)
}
