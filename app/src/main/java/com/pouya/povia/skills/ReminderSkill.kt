package com.pouya.povia.skills

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.pouya.povia.MainActivity
import com.pouya.povia.PoviaApp
import com.pouya.povia.R
import com.pouya.povia.data.Awaiting
import com.pouya.povia.data.Command
import com.pouya.povia.data.ExecResult
import com.pouya.povia.utils.DateText
import com.pouya.povia.utils.TextUtils
import java.util.Calendar

/** Reminders in natural Persian. Real alarms (AlarmManager.setAlarmClock), they survive closing the app and reboot. */
object ReminderSkill : Skill {
    override val id = "reminder"

    private val noise = setOf(
        "یادم", "بنداز", "بیار", "بیاور", "یادآوری", "یادآور", "کن", "بکن", "بذار", "بگذار", "یه", "یک", "لطفا", "که",
        "برام", "برای", "من", "منو", "یادمون", "بزار", "بساز", "ثبت"
    )

    private fun cmd(vararg p: Pair<String, String>) = Command.Custom(id, mapOf(*p))

    override fun parse(t: String, tokens: List<String>, c: String): Command.Custom? {
        val isReminder = Skills.has(c, "یادآور", "یادآوری", "یادمبنداز", "یادمبیار", "یادمبیاور", "remindme")
        val ctxWord = Skills.has(c, "اونو", "اونرو", "ساعتش", "زمانش") && Store.I.lastReminderId != null
        if (!isReminder && !ctxWord) return null

        val tk = tokens.map { if (it == "ساعتش" || it == "زمانش") "ساعت" else it }
        val time = TimeParser.parse(tk)
        val del = Skills.has(c, "پاککن", "حذفکن", "لغوکن", "کنسلکن", "پاکشکن")
        val list = Skills.has(c, "یادآورهام", "یادآورها", "یادآورهایم", "یادآوریهام", "یادآوریها", "چهیادآوری", "چندیادآور")
        val change = Skills.has(c, "تغییربده", "عوضکن", "منتقلکن", "بذارروی", "ساعتش", "زمانش") && time != null

        return when {
            list && !del -> cmd("op" to "list")
            del -> {
                val q = tokens.filter { it !in noise && it !in setOf("پاک", "حذف", "لغو", "کنسل", "اونو", "رو", "را") }.joinToString(" ")
                if (Skills.has(c, "همه", "تمامی")) cmd("op" to "deleteAll") else cmd("op" to "delete", "query" to q)
            }
            change -> {
                val rest = tk.filterIndexed { i, w -> i !in time!!.used && w !in noise && w !in setOf("تغییر", "بده", "عوض", "ساعت", "اونو", "رو") }
                cmd("op" to "change", "query" to rest.joinToString(" "), "when" to time!!.whenMs.toString())
            }
            isReminder -> {
                val used = time?.used ?: emptySet()
                val text = tk.filterIndexed { i, w -> i !in used && w !in noise }.joinToString(" ")
                cmd("op" to "add", "text" to text, "when" to (time?.whenMs?.toString() ?: ""))
            }
            else -> null
        }
    }

    override suspend fun run(ctx: Context, cmd: Command.Custom): ExecResult {
        val a = cmd.args
        val st = Store.I
        when (a["op"]) {
            "add" -> {
                val text = a["text"].orEmpty()
                val w = a["when"]?.toLongOrNull()
                if (w == null) return Skills.ask("برای چه زمانی یادت بندازم؟ مثلاً بگو «ساعت ۸ شب» یا «۱۰ دقیقه دیگه».", id, mapOf("op" to "askTime", "text" to text))
                if (text.isBlank()) return Skills.ask("درباره‌ی چه چیزی یادت بندازم؟", id, mapOf("op" to "askText", "when" to w.toString()))
                val r = st.addReminder(text, w)
                ReminderScheduler.schedule(ctx, r)
                return Skills.done("باشه، ${describe(w)} یادت می‌اندازم: $text")
            }
            "list" -> {
                val all = st.reminders.value.filter { !it.fired }.sortedBy { it.whenMs }
                return if (all.isEmpty()) Skills.info("یادآوری فعالی نداری.")
                else Skills.info("یادآورهات: " + all.joinToString("؛ ") { "${describe(it.whenMs)} ${it.text}" })
            }
            "delete" -> {
                val q = a["query"].orEmpty()
                val r = (if (q.isBlank()) st.lastReminderId?.let { id -> st.reminders.value.firstOrNull { it.id == id } } else st.findReminder(q))
                    ?: return Skills.fail("یادآوری با این مشخصات پیدا نشد.")
                ReminderScheduler.cancel(ctx, r.id)
                st.removeReminder(r.id)
                return Skills.done("یادآور «${r.text}» پاک شد.")
            }
            "deleteAll" -> return Skills.ask("همه‌ی یادآورها پاک شوند؟ بگو بله یا لغو.", id, mapOf("op" to "confirmAll"))
            "deleteAllNow" -> {
                st.reminders.value.forEach { ReminderScheduler.cancel(ctx, it.id) }
                st.reminders.value = emptyList()
                st.removeReminder(-1)
                return Skills.done("همه‌ی یادآورها پاک شدند.")
            }
            "change" -> {
                val q = a["query"].orEmpty()
                val w = a["when"]?.toLongOrNull() ?: return Skills.fail("زمان را نفهمیدم.")
                val r = (if (q.isBlank()) st.lastReminderId?.let { id -> st.reminders.value.firstOrNull { it.id == id } } else st.findReminder(q))
                    ?: return Skills.fail("یادآوری با این مشخصات پیدا نشد.")
                val n = st.updateReminder(r.id, whenMs = w) ?: return Skills.fail("تغییر انجام نشد.")
                ReminderScheduler.cancel(ctx, r.id)
                ReminderScheduler.schedule(ctx, n)
                st.lastReminderId = n.id
                return Skills.done("زمان یادآور «${n.text}» شد ${describe(w)}.")
            }
            "cancel" -> return ExecResult("باشه، لغو شد.", true, slot = com.pouya.povia.data.VoiceSlot.CANCELLED)
        }
        return Skills.fail("این درخواست یادآوری را نفهمیدم.")
    }

    override fun continueWith(aw: Awaiting, answer: String): Command.Custom? {
        val d = aw.data
        return when (d["op"]) {
            "askTime" -> TimeParser.parse(TextUtils.normalize(answer).split(" "))?.let {
                cmd("op" to "add", "text" to d["text"].orEmpty(), "when" to it.whenMs.toString())
            }
            "askText" -> answer.trim().takeIf { it.isNotBlank() }?.let { cmd("op" to "add", "text" to it, "when" to d["when"].orEmpty()) }
            "confirmAll" -> if (Skills.isYes(answer)) cmd("op" to "deleteAllNow") else cmd("op" to "cancel")
            else -> null
        }
    }

    /** "امروز ساعت 20:00" / "فردا ساعت 09:30" / Persian date. */
    fun describe(whenMs: Long): String {
        val now = Calendar.getInstance()
        val c = Calendar.getInstance().apply { timeInMillis = whenMs }
        val time = "%02d:%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
        val diffDays = ((c.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis -
            now.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis) / 86_400_000L).toInt()
        val day = when (diffDays) {
            0 -> "امروز"
            1 -> "فردا"
            else -> {
                val g = Calendar.getInstance().apply { timeInMillis = whenMs }
                val (_, jm, jd) = DateText.jalali(g.get(Calendar.YEAR), g.get(Calendar.MONTH) + 1, g.get(Calendar.DAY_OF_MONTH))
                "$jd/$jm"
            }
        }
        return "$day ساعت $time"
    }
}

object ReminderScheduler {
    private const val ACTION = "com.pouya.povia.action.REMINDER"

    private fun pending(ctx: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        ctx, (id % Int.MAX_VALUE).toInt(),
        Intent(ctx, ReminderReceiver::class.java).setAction(ACTION).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun schedule(ctx: Context, r: Reminder) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try {
            // setAlarmClock needs no special "exact alarm" permission and is delivered even in Doze
            am.setAlarmClock(AlarmManager.AlarmClockInfo(r.whenMs, show), pending(ctx, r.id))
        } catch (e: SecurityException) {
            // cannot schedule; the reminder stays in the list
        }
    }

    fun cancel(ctx: Context, id: Long) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, id))
    }

    fun rescheduleAll(ctx: Context) {
        val now = System.currentTimeMillis()
        Store.I.reminders.value.filter { !it.fired && it.whenMs > now }.forEach { schedule(ctx, it) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        val id = intent.getLongExtra("id", -1)
        val r = Store.I.reminders.value.firstOrNull { it.id == id } ?: return
        Store.I.markFired(id)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("povia_reminders", "یادآورهای POVIA", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, "povia_reminders")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("یادآوری POVIA")
            .setContentText(r.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            nm.notify((id % Int.MAX_VALUE).toInt(), n)
        } catch (e: SecurityException) {
            // notification permission missing
        }
        (ctx.applicationContext as? PoviaApp)?.controller?.announce("یادآوری: ${r.text}")
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Store.init(ctx)
            ReminderScheduler.rescheduleAll(ctx)
        }
    }
}
