package com.pouya.povia.skills

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.pouya.povia.data.Command
import com.pouya.povia.data.ExecResult
import com.pouya.povia.data.PendingAction
import com.pouya.povia.data.VoiceSlot
import com.pouya.povia.utils.TextUtils
import com.pouya.povia.utils.startSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The one folder you let POVIA search (Android's official "pick a folder" permission). */
object FileStore {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("povia_files", Context.MODE_PRIVATE)
    fun tree(ctx: Context): Uri? = sp(ctx).getString("tree", null)?.let { Uri.parse(it) }
    fun save(ctx: Context, uri: Uri) = sp(ctx).edit().putString("tree", uri.toString()).apply()
    fun folderName(ctx: Context): String? = tree(ctx)?.let { DocumentFile.fromTreeUri(ctx, it)?.name }
}

/**
 * Find, open and delete files inside the chosen folder. Android 11+ does not let apps browse all files,
 * so POVIA only sees the folder you picked. Deleting always asks for confirmation.
 */
object FileSkill : Skill {
    override val id = "file"
    const val PICK_FOLDER = "povia.PICK_FOLDER"

    data class Found(val name: String, val uri: Uri, val mime: String)
    @Volatile private var last: List<Found> = emptyList()

    private val rFind = Regex("^(?:فایل|فایلی) (.+?) (?:رو |را )?(?:پیدا کن|جستجو کن|سرچ کن|کجاست)$")
    private val rOpen = Regex("^(?:فایل) (.+?) (?:رو |را )?باز کن$")
    private val rDelete = Regex("^(?:فایل) (.+?) (?:رو |را )?(?:پاک کن|حذف کن)$")
    private val rOpenLast = Regex("^(?:اولی|اولیش|همون|اونو|اون فایل رو|اولین فایل رو) ?(?:رو )?باز کن$")

    private fun cmd(vararg p: Pair<String, String>) = Command.Custom(id, mapOf(*p))

    override fun parse(t: String, tokens: List<String>, c: String): Command.Custom? {
        rFind.find(t)?.let { return cmd("op" to "find", "q" to it.groupValues[1].trim()) }
        rDelete.find(t)?.let { return cmd("op" to "delete", "q" to it.groupValues[1].trim()) }
        rOpen.find(t)?.let { return cmd("op" to "open", "q" to it.groupValues[1].trim()) }
        if (last.isNotEmpty() && rOpenLast.containsMatchIn(t)) return cmd("op" to "openLast")
        return null
    }

    private fun search(ctx: Context, query: String): List<Found> {
        val root = FileStore.tree(ctx)?.let { DocumentFile.fromTreeUri(ctx, it) } ?: return emptyList()
        val words = TextUtils.normalize(query).split(" ").filter { it.isNotBlank() }
        val out = ArrayList<Found>()
        var visited = 0
        fun walk(d: DocumentFile, depth: Int) {
            if (out.size >= 20 || visited > 4000 || depth > 6) return
            for (f in d.listFiles()) {
                visited++
                if (f.isDirectory) { walk(f, depth + 1); continue }
                val n = f.name ?: continue
                val norm = TextUtils.normalize(n)
                val ph = TextUtils.phonetic(n)
                if (words.all { norm.contains(it) || ph.contains(TextUtils.phonetic(it)) }) out += Found(n, f.uri, f.type ?: "*/*")
            }
        }
        walk(root, 0)
        return out
    }

    private fun open(ctx: Context, f: Found): Boolean {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(f.uri, f.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return ctx.startSafely(i)
    }

    override suspend fun run(ctx: Context, cmd: Command.Custom): ExecResult {
        val op = cmd.args["op"]
        if (op == "openLast") {
            val f = last.firstOrNull() ?: return Skills.fail("فایلی در نتیجه‌ی آخر نیست.")
            return if (open(ctx, f)) Skills.done("«${f.name}» باز شد.") else Skills.fail("برنامه‌ای برای باز کردن این فایل پیدا نشد.")
        }
        if (FileStore.tree(ctx) == null) {
            return ExecResult(
                "برای کار با فایل‌ها اول از تنظیمات یک پوشه انتخاب کن؛ اندروید فقط به پوشه‌ای که تو بدهی اجازه‌ی دسترسی می‌دهد.",
                false, needsPermission = PICK_FOLDER, slot = VoiceSlot.NEED_PERM
            )
        }
        val q = cmd.args["q"].orEmpty()
        val found = withContext(Dispatchers.IO) { search(ctx, q) }
        last = found
        if (found.isEmpty()) return Skills.fail("فایلی با اسم «$q» در پوشه‌ی انتخاب‌شده پیدا نشد.")
        return when (op) {
            "find" -> Skills.info("${found.size} فایل پیدا شد: " + found.take(5).joinToString("؛ ") { it.name } + ". برای باز کردن بگو «اولی رو باز کن».")
            "open" -> if (open(ctx, found.first())) Skills.done("«${found.first().name}» باز شد.") else Skills.fail("برنامه‌ای برای باز کردن این فایل پیدا نشد.")
            "delete" -> ExecResult(
                "فایل «${found.first().name}» پاک شود؟ این کار برگشت ندارد.", true,
                pending = PendingAction.DeleteFile(found.first().name, found.first().uri.toString()), slot = VoiceSlot.CONFIRM
            )
            else -> Skills.fail("این درخواست فایل را نفهمیدم.")
        }
    }

    /** Called by the engine after the user confirmed. */
    fun delete(ctx: Context, a: PendingAction.DeleteFile): ExecResult = try {
        if (DocumentsContract.deleteDocument(ctx.contentResolver, Uri.parse(a.uri))) Skills.done("«${a.name}» پاک شد.")
        else Skills.fail("پاک کردن انجام نشد.")
    } catch (e: Exception) {
        Skills.fail("پاک کردن انجام نشد: ${e.message}")
    }
}
