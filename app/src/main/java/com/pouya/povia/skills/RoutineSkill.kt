package com.pouya.povia.skills

import android.content.Context
import com.pouya.povia.data.Awaiting
import com.pouya.povia.data.Command
import com.pouya.povia.data.ExecResult
import com.pouya.povia.utils.TextUtils

/**
 * Your own multi-step routines. Teach one by voice:
 * «وقتی گفتم میرم مدرسه، این کارها رو بکن: وای‌فای رو خاموش کن، گوشی رو بی‌صدا کن، ...»
 * Later, saying «میرم مدرسه» runs all the steps in order. (Steps are expanded by the assistant controller.)
 */
object RoutineSkill : Skill {
    override val id = "routine"

    private val teach = Regex(
        "(?:وقتی|هر ?وقت) (?:که )?گفتم[:، ]*(.+?)[،,: ]+(?:این کارها رو|این کارها را|این کارو|این کار رو|اینا رو|کارهای زیر رو|این کارهارو)[ ]*(?:بکن|انجام بده|اجرا کن|بکنی)?[:،, ]*(.+)$",
        RegexOption.DOT_MATCHES_ALL
    )
    private val rCreate = Regex("^(?:یه |یک )?روتین (.+?) (?:بساز|درست کن|تعریف کن)$")
    private val rDelete = Regex("^روتین (.+?) (?:رو |را )?(?:پاک کن|حذف کن)$")

    override fun parseWhole(raw: String): Command.Custom? {
        val r = raw.replace('\u200c', ' ').replace('ي', 'ی').replace('ك', 'ک').replace('آ', 'ا')
        val m = teach.find(r) ?: return null
        val trigger = m.groupValues[1].trim().trim('«', '»', '"', '\'', ' ', '،', ',')
        val steps = Skills.splitSteps(m.groupValues[2])
        if (trigger.isBlank() || steps.isEmpty()) return null
        return Command.Custom(id, mapOf("op" to "add", "trigger" to trigger, "steps" to steps.joinToString("\n")))
    }

    override fun parse(t: String, tokens: List<String>, c: String): Command.Custom? {
        rDelete.find(t)?.let { return Command.Custom(id, mapOf("op" to "delete", "trigger" to it.groupValues[1].trim())) }
        rCreate.find(t)?.let { return Command.Custom(id, mapOf("op" to "add", "trigger" to it.groupValues[1].trim(), "steps" to "")) }
        if (Skills.has(c, "روتینهام", "روتینها", "روتینهایم", "چهروتینی")) return Command.Custom(id, mapOf("op" to "list"))
        val noise = Skills.has(c, "بساز", "پاککن", "حذفکن")
        if (noise) return null
        val text = TextUtils.phonetic(t)
        val hit = Store.I.routines.value.firstOrNull { r ->
            val tr = TextUtils.phonetic(r.trigger)
            tr.length >= 3 && text.contains(tr)
        }
        return hit?.let { Command.Custom(id, mapOf("op" to "run", "id" to it.id.toString())) }
    }

    override suspend fun run(ctx: Context, cmd: Command.Custom): ExecResult {
        val a = cmd.args
        val st = Store.I
        return when (a["op"]) {
            "add" -> {
                val steps = a["steps"].orEmpty().split("\n").filter { it.isNotBlank() }
                if (steps.isEmpty()) {
                    Skills.ask("کارهای روتین «${a["trigger"]}» چیست؟ همه را در یک جمله بگو.", id, mapOf("op" to "addSteps", "trigger" to a["trigger"].orEmpty()))
                } else {
                    st.addRoutine(a["trigger"].orEmpty(), steps)
                    Skills.done("روتین «${a["trigger"]}» ذخیره شد؛ با گفتن همین عبارت، ${steps.size} کار را به ترتیب انجام می‌دهم.")
                }
            }
            "list" -> {
                val all = st.routines.value
                if (all.isEmpty()) Skills.info("هنوز روتینی نداری.")
                else Skills.info("روتین‌هات: " + all.joinToString("؛ ") { "«${it.trigger}» با ${it.steps.size} کار" })
            }
            "delete" -> {
                val r = st.routines.value.firstOrNull { st.same(it.trigger, a["trigger"].orEmpty()) }
                if (r == null) Skills.fail("چنین روتینی پیدا نشد.") else { st.removeRoutine(r.id); Skills.done("روتین «${r.trigger}» پاک شد.") }
            }
            "run" -> Skills.done("روتین اجرا شد.")   // normally expanded by the controller before reaching here
            else -> Skills.fail("این درخواست روتین را نفهمیدم.")
        }
    }

    override fun continueWith(aw: Awaiting, answer: String): Command.Custom? {
        if (aw.data["op"] != "addSteps") return null
        val steps = Skills.splitSteps(answer)
        if (steps.isEmpty()) return null
        return Command.Custom(id, mapOf("op" to "add", "trigger" to aw.data["trigger"].orEmpty(), "steps" to steps.joinToString("\n")))
    }
}
