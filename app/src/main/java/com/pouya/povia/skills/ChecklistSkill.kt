package com.pouya.povia.skills

import android.content.Context
import com.pouya.povia.data.Awaiting
import com.pouya.povia.data.Command
import com.pouya.povia.data.ExecResult

/** Several named checklists: create, add/remove items, tick items, read aloud, delete. Saved on the phone. */
object ChecklistSkill : Skill {
    override val id = "checklist"

    private const val L = "(?:چکلیست|لیست|فهرست)"
    private val rCreate1 = Regex("^(?:یه |یک )?$L (?:جدید )?(?:بساز|درست کن|ایجاد کن) (?:به اسم |با اسم |بنام |برای )?(.+)$")
    private val rCreate2 = Regex("^(?:یه |یک )?$L (?:جدید )?(?:به اسم |با اسم |بنام |برای )?(.+?) (?:بساز|درست کن|ایجاد کن)$")
    private val rAdd1 = Regex("^(.+?) (?:رو |را )?(?:به|توی|تو|در) $L (.+?) (?:اضافه کن|اضافه بکن|بنویس|بذار|اد کن)$")
    private val rAdd2 = Regex("^(?:به|توی|تو|در) $L (\\S+) (.+?) (?:رو |را )?(?:اضافه کن|اضافه بکن|بنویس|بذار|اد کن)$")
    private val rRemove = Regex("^(.+?) (?:رو |را )?از $L (.+?) (?:حذف کن|پاک کن|بردار|خط بزن)$")
    private val rUncheck = Regex("^(.+?) (?:رو |را )?(?:توی|تو|در|از) $L (.+?) (?:تیک رو بردار|تیکش رو بردار)$")
    private val rCheck = Regex("^(.+?) (?:رو |را )?(?:توی|تو|در|از) $L (.+?) (?:تیک بزن|علامت بزن|انجام شد|انجام دادم|انجام شده)$")
    private val rShow1 = Regex("^$L (.+?) (?:رو |را )?(?:نشون بده|نشان بده|بخون|بخوان|چیه|ببینم|بگو)$")
    private val rShow2 = Regex("^(?:توی|تو|در) $L (.+?) چی (?:هست|دارم|داریم)$")
    private val rDelete = Regex("^$L (.+?) (?:رو |را )?(?:پاک کن|حذف کن)$")
    private val rCheckCtx = Regex("^(.+?) (?:رو |را )?(?:تیک بزن|علامت بزن)$")

    private fun cmd(vararg p: Pair<String, String>) = Command.Custom(id, mapOf(*p))
    private fun items(s: String) = s.split(" و ").map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")

    override fun parse(t: String, tokens: List<String>, c: String): Command.Custom? {
        if (!(c.contains("لیست") || c.contains("فهرست") || c.contains("تیکبزن") || c.contains("علامتبزن"))) return null
        val s = t.replace("چک لیست", "چکلیست")
        rCreate1.find(s)?.let { return cmd("op" to "create", "list" to it.groupValues[1].trim()) }
        rCreate2.find(s)?.let { return cmd("op" to "create", "list" to it.groupValues[1].trim()) }
        rAdd1.find(s)?.let { return cmd("op" to "add", "item" to items(it.groupValues[1]), "list" to it.groupValues[2].trim()) }
        rAdd2.find(s)?.let { return cmd("op" to "add", "list" to it.groupValues[1].trim(), "item" to items(it.groupValues[2])) }
        rRemove.find(s)?.let { return cmd("op" to "remove", "item" to it.groupValues[1].trim(), "list" to it.groupValues[2].trim()) }
        rUncheck.find(s)?.let { return cmd("op" to "uncheck", "item" to it.groupValues[1].trim(), "list" to it.groupValues[2].trim()) }
        rCheck.find(s)?.let { return cmd("op" to "check", "item" to it.groupValues[1].trim(), "list" to it.groupValues[2].trim()) }
        rShow1.find(s)?.let { return cmd("op" to "show", "list" to it.groupValues[1].trim()) }
        rShow2.find(s)?.let { return cmd("op" to "show", "list" to it.groupValues[1].trim()) }
        rDelete.find(s)?.let { return cmd("op" to "delete", "list" to it.groupValues[1].trim()) }
        rCheckCtx.find(s)?.let { return cmd("op" to "check", "item" to it.groupValues[1].trim(), "list" to "") }
        if (Skills.has(c, "لیستهام", "لیستهایم", "چکلیستهام", "چکلیستها", "لیستهایی", "فهرستهام", "چهلیست")) return cmd("op" to "all")
        return null
    }

    private fun names(st: Store) = st.checklists.value.joinToString("، ") { it.name }

    override suspend fun run(ctx: Context, cmd: Command.Custom): ExecResult {
        val a = cmd.args
        val st = Store.I
        val op = a["op"]
        when (op) {
            "create" -> {
                val n = a["list"].orEmpty()
                if (n.isBlank()) return Skills.ask("اسم چک‌لیست را بگو.", id, mapOf("op" to "create"))
                st.createChecklist(n)
                st.lastChecklist = st.findChecklist(n)?.name
                return Skills.done("چک‌لیست «$n» ساخته شد.")
            }
            "all" -> {
                val all = st.checklists.value
                return if (all.isEmpty()) Skills.info("هنوز چک‌لیستی نداری.")
                else Skills.info("چک‌لیست‌هات: " + all.joinToString("، ") { "${it.name} (${it.items.size} مورد)" })
            }
            "deleteNow" -> {
                val cl = st.findChecklist(a["list"]) ?: return Skills.fail("چنین چک‌لیستی پیدا نشد.")
                st.deleteChecklist(cl.name)
                return Skills.done("چک‌لیست «${cl.name}» پاک شد.")
            }
            "cancel" -> return ExecResult("باشه، لغو شد.", true, slot = com.pouya.povia.data.VoiceSlot.CANCELLED)
        }

        val listName = a["list"]
        val cl: Checklist = st.findChecklist(listName) ?: when {
            op == "add" && !listName.isNullOrBlank() -> st.createChecklist(listName)
            st.checklists.value.isEmpty() -> return Skills.fail("هنوز چک‌لیستی نداری. بگو: یه چک‌لیست بساز به اسم خرید.")
            else -> return Skills.ask("کدام چک‌لیست؟ " + names(st), id, a)
        }
        st.lastChecklist = cl.name
        val item = a["item"].orEmpty()
        return when (op) {
            "add" -> {
                val list = item.split("\n").filter { it.isNotBlank() }
                if (list.isEmpty()) Skills.ask("چه چیزی اضافه کنم؟", id, a)
                else { st.addItems(cl.name, list); Skills.done("${list.joinToString("، ")} به چک‌لیست «${cl.name}» اضافه شد.") }
            }
            "remove" -> if (st.removeItem(cl.name, item)) Skills.done("«$item» از چک‌لیست «${cl.name}» حذف شد.")
                else Skills.fail("«$item» در چک‌لیست «${cl.name}» نبود.")
            "check" -> if (st.setDone(cl.name, item, true)) Skills.done("«$item» تیک خورد.")
                else Skills.fail("«$item» در چک‌لیست «${cl.name}» نبود.")
            "uncheck" -> if (st.setDone(cl.name, item, false)) Skills.done("تیک «$item» برداشته شد.")
                else Skills.fail("«$item» در چک‌لیست «${cl.name}» نبود.")
            "show" -> {
                if (cl.items.isEmpty()) Skills.info("چک‌لیست «${cl.name}» خالی است.")
                else Skills.info("چک‌لیست ${cl.name}: " + cl.items.mapIndexed { i, x -> "${i + 1}) ${x.text}" + if (x.done) " (انجام شده)" else "" }.joinToString("، "))
            }
            "delete" -> Skills.ask("چک‌لیست «${cl.name}» با همه‌ی موردهایش پاک شود؟ بگو بله یا لغو.", id, mapOf("op" to "confirmDelete", "list" to cl.name))
            else -> Skills.fail("این درخواست چک‌لیست را نفهمیدم.")
        }
    }

    override fun continueWith(aw: Awaiting, answer: String): Command.Custom? {
        val d = aw.data
        if (d["op"] == "confirmDelete") {
            return if (Skills.isYes(answer)) Command.Custom(id, mapOf("op" to "deleteNow", "list" to d["list"].orEmpty()))
            else Command.Custom(id, mapOf("op" to "cancel"))
        }
        val text = answer.trim()
        if (text.isBlank()) return null
        return when (d["op"]) {
            "create" -> Command.Custom(id, d + ("list" to text))
            "add" -> if (d["item"].isNullOrBlank()) Command.Custom(id, d + ("item" to items(text)))
                else Command.Custom(id, d + ("list" to text))
            else -> Command.Custom(id, d + ("list" to text))
        }
    }
}
