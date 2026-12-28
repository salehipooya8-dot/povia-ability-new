package com.pouya.povia.skills

import android.content.Context
import com.pouya.povia.data.Awaiting
import com.pouya.povia.data.Command
import com.pouya.povia.data.ExecResult
import com.pouya.povia.utils.TextUtils

/** Things you explicitly ask POVIA to remember. Stored only on the phone; viewable, editable, deletable. */
object MemorySkill : Skill {
    override val id = "memory"

    private val rRemember = Regex("^(?:یادت باشه|یادت نره|به خاطر بسپار|یاد بگیر|حفظ کن|ذخیره کن)(?: که)? (.+)$")
    private val rRemember2 = Regex("^(.+?) (?:رو |را )?(?:یادت باشه|به خاطر بسپار|حفظ کن)$")
    private val rForget = Regex("^(?:فراموش کن|از حافظه پاک کن|از حافظه حذف کن)(?: که)? ?(.*)$")
    private val stop = setOf(
        "چیه", "چنده", "چی", "بود", "هست", "کیه", "کجاست", "کجا", "من", "ما", "رو", "را", "که", "تو", "اسم", "ساعت",
        "تاریخ", "امروز", "باتری", "صدا", "یادته", "یادت", "هست", "برام", "بگو", "به", "از", "در", "با", "این", "اون"
    )
    private val questionEnd = setOf("چیه", "چنده", "بود", "کجاست", "کیه", "هست", "چیست", "کیست")

    private fun meaningful(text: String) =
        TextUtils.normalize(text).split(" ").filter { it.length >= 3 && it !in stop }

    private fun score(query: String, mem: String): Int {
        val m = TextUtils.phonetic(mem)
        return meaningful(query).count { m.contains(TextUtils.phonetic(it)) }
    }

    private fun best(query: String): List<MemoryItem> =
        Store.I.memories.value.map { it to score(query, it.text) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.map { it.first }

    override fun parse(t: String, tokens: List<String>, c: String): Command.Custom? {
        rRemember.find(t)?.let { return Command.Custom(id, mapOf("op" to "remember", "text" to it.groupValues[1].trim())) }
        rRemember2.find(t)?.let { return Command.Custom(id, mapOf("op" to "remember", "text" to it.groupValues[1].trim())) }
        rForget.find(t)?.let { return Command.Custom(id, mapOf("op" to "forget", "query" to it.groupValues[1].trim())) }
        if (Skills.has(c, "حافظههام", "حافظهمو", "چیزهاییکهیادته", "چییادته", "چهچیزییادته", "چیزییادته")) {
            val q = tokens.filter { it !in stop && it !in setOf("حافظه", "یادته") }.joinToString(" ")
            return Command.Custom(id, mapOf("op" to "recall", "query" to q))
        }
        if (tokens.size >= 2 && tokens.last() in questionEnd && Store.I.memories.value.isNotEmpty() && best(t).isNotEmpty()) {
            return Command.Custom(id, mapOf("op" to "recall", "query" to t))
        }
        return null
    }

    override suspend fun run(ctx: Context, cmd: Command.Custom): ExecResult {
        val a = cmd.args
        val st = Store.I
        return when (a["op"]) {
            "remember" -> {
                st.addMemory(a["text"].orEmpty())
                Skills.done("باشه، یادم می‌مونه: ${a["text"]}")
            }
            "recall" -> {
                val q = a["query"].orEmpty()
                val found = if (q.isBlank()) st.memories.value else best(q).take(3)
                when {
                    st.memories.value.isEmpty() -> Skills.info("هنوز چیزی در حافظه‌ام نیست.")
                    found.isEmpty() -> Skills.info("چیزی درباره‌ی این یادم نیست.")
                    else -> Skills.info("یادمه: " + found.take(5).joinToString("؛ ") { it.text })
                }
            }
            "forget" -> {
                val q = a["query"].orEmpty()
                val low = TextUtils.normalize(q)
                if (low == "همه" || low == "همه چی" || low == "همه چیز" || low == "همش") {
                    Skills.ask("همه‌ی چیزهایی که یادم هست پاک شود؟ بگو بله یا لغو.", id, mapOf("op" to "confirmClear"))
                } else if (q.isBlank()) {
                    Skills.ask("کدام را فراموش کنم؟ یک کلمه از آن را بگو.", id, mapOf("op" to "forget"))
                } else {
                    val hit = best(q).firstOrNull()
                    if (hit == null) Skills.fail("چنین چیزی در حافظه‌ام پیدا نکردم.")
                    else { st.removeMemory(hit.id); Skills.done("فراموش شد: ${hit.text}") }
                }
            }
            "clearNow" -> { st.clearMemories(); Skills.done("همه‌ی حافظه پاک شد.") }
            "cancel" -> ExecResult("باشه، لغو شد.", true, slot = com.pouya.povia.data.VoiceSlot.CANCELLED)
            else -> Skills.fail("این درخواست حافظه را نفهمیدم.")
        }
    }

    override fun continueWith(aw: Awaiting, answer: String): Command.Custom? = when (aw.data["op"]) {
        "confirmClear" -> if (Skills.isYes(answer)) Command.Custom(id, mapOf("op" to "clearNow")) else Command.Custom(id, mapOf("op" to "cancel"))
        "forget" -> answer.trim().takeIf { it.isNotBlank() }?.let { Command.Custom(id, mapOf("op" to "forget", "query" to it)) }
        else -> null
    }
}
