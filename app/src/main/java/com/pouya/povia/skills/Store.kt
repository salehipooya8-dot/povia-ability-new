package com.pouya.povia.skills

import android.content.Context
import com.pouya.povia.utils.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class CheckItem(val text: String, val done: Boolean = false)
data class Checklist(val name: String, val items: List<CheckItem> = emptyList())
data class Reminder(val id: Long, val text: String, val whenMs: Long, val fired: Boolean = false)
data class MemoryItem(val id: Long, val text: String)
data class Routine(val id: Long, val trigger: String, val steps: List<String>)

/** All skill data, stored only on this phone (SharedPreferences, JSON). Survives closing the app. */
class Store private constructor(ctx: Context) {
    private val sp = ctx.getSharedPreferences("povia_data", Context.MODE_PRIVATE)

    val checklists = MutableStateFlow(loadChecklists())
    val reminders = MutableStateFlow(loadReminders())
    val memories = MutableStateFlow(loadMemories())
    val routines = MutableStateFlow(loadRoutines())

    /** Conversation context: what "it" / "that one" refers to. */
    @Volatile var lastChecklist: String? = null
    @Volatile var lastReminderId: Long? = null

    fun same(a: String, b: String): Boolean {
        val x = TextUtils.phonetic(a)
        val y = TextUtils.phonetic(b)
        return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
    }

    // ---------------- checklists ----------------

    fun findChecklist(name: String?): Checklist? {
        val all = checklists.value
        if (name.isNullOrBlank()) return lastChecklist?.let { n -> all.firstOrNull { it.name == n } } ?: all.singleOrNull()
        return all.firstOrNull { same(it.name, name) }
    }

    fun createChecklist(name: String): Checklist {
        findChecklist(name)?.let { if (name.isNotBlank()) return it }
        val c = Checklist(name.trim())
        checklists.value = checklists.value + c
        commit()
        return c
    }

    private fun updateList(name: String, f: (Checklist) -> Checklist) {
        checklists.value = checklists.value.map { if (it.name == name) f(it) else it }
        commit()
    }

    fun addItems(list: String, items: List<String>) =
        updateList(list) { c -> c.copy(items = c.items + items.filter { it.isNotBlank() }.map { CheckItem(it.trim()) }) }

    fun removeItem(list: String, query: String): Boolean {
        val c = checklists.value.firstOrNull { it.name == list } ?: return false
        val idx = c.items.indexOfFirst { same(it.text, query) }
        if (idx < 0) return false
        updateList(list) { it.copy(items = it.items.filterIndexed { i, _ -> i != idx }) }
        return true
    }

    fun setDone(list: String, query: String, done: Boolean): Boolean {
        val c = checklists.value.firstOrNull { it.name == list } ?: return false
        val idx = c.items.indexOfFirst { same(it.text, query) }
        if (idx < 0) return false
        updateList(list) { it.copy(items = it.items.mapIndexed { i, x -> if (i == idx) x.copy(done = done) else x }) }
        return true
    }

    fun toggleAt(list: String, index: Int) =
        updateList(list) { it.copy(items = it.items.mapIndexed { i, x -> if (i == index) x.copy(done = !x.done) else x }) }

    fun editItem(list: String, index: Int, text: String) =
        updateList(list) { it.copy(items = it.items.mapIndexed { i, x -> if (i == index) x.copy(text = text.trim()) else x }) }

    fun removeAt(list: String, index: Int) =
        updateList(list) { it.copy(items = it.items.filterIndexed { i, _ -> i != index }) }

    fun deleteChecklist(name: String) {
        checklists.value = checklists.value.filter { it.name != name }
        if (lastChecklist == name) lastChecklist = null
        commit()
    }

    // ---------------- reminders ----------------

    fun addReminder(text: String, whenMs: Long): Reminder {
        val r = Reminder(System.currentTimeMillis(), text.trim(), whenMs)
        reminders.value = reminders.value + r
        lastReminderId = r.id
        commit()
        return r
    }

    fun updateReminder(id: Long, text: String? = null, whenMs: Long? = null): Reminder? {
        var out: Reminder? = null
        reminders.value = reminders.value.map {
            if (it.id == id) it.copy(text = text ?: it.text, whenMs = whenMs ?: it.whenMs, fired = false).also { n -> out = n } else it
        }
        commit()
        return out
    }

    fun markFired(id: Long) {
        reminders.value = reminders.value.map { if (it.id == id) it.copy(fired = true) else it }
        commit()
    }

    fun removeReminder(id: Long) {
        reminders.value = reminders.value.filter { it.id != id }
        if (lastReminderId == id) lastReminderId = null
        commit()
    }

    fun findReminder(query: String): Reminder? = reminders.value.firstOrNull { same(it.text, query) }

    // ---------------- memory ----------------

    fun addMemory(text: String): MemoryItem {
        val m = MemoryItem(System.currentTimeMillis(), text.trim())
        memories.value = memories.value + m
        commit()
        return m
    }

    fun updateMemory(id: Long, text: String) {
        memories.value = memories.value.map { if (it.id == id) it.copy(text = text.trim()) else it }
        commit()
    }

    fun removeMemory(id: Long) {
        memories.value = memories.value.filter { it.id != id }
        commit()
    }

    fun clearMemories() {
        memories.value = emptyList()
        commit()
    }

    // ---------------- routines ----------------

    fun addRoutine(trigger: String, steps: List<String>): Routine {
        val r = Routine(System.currentTimeMillis(), trigger.trim(), steps.map { it.trim() }.filter { it.isNotBlank() })
        routines.value = routines.value + r
        commit()
        return r
    }

    fun updateRoutine(id: Long, trigger: String, steps: List<String>) {
        routines.value = routines.value.map {
            if (it.id == id) it.copy(trigger = trigger.trim(), steps = steps.map { s -> s.trim() }.filter { s -> s.isNotBlank() }) else it
        }
        commit()
    }

    fun removeRoutine(id: Long) {
        routines.value = routines.value.filter { it.id != id }
        commit()
    }

    // ---------------- persistence ----------------

    private fun commit() {
        val cl = JSONArray()
        checklists.value.forEach { c ->
            val items = JSONArray()
            c.items.forEach { items.put(JSONObject().put("t", it.text).put("d", it.done)) }
            cl.put(JSONObject().put("n", c.name).put("i", items))
        }
        val rm = JSONArray()
        reminders.value.forEach { rm.put(JSONObject().put("id", it.id).put("t", it.text).put("w", it.whenMs).put("f", it.fired)) }
        val mm = JSONArray()
        memories.value.forEach { mm.put(JSONObject().put("id", it.id).put("t", it.text)) }
        val rt = JSONArray()
        routines.value.forEach { r ->
            val steps = JSONArray()
            r.steps.forEach { steps.put(it) }
            rt.put(JSONObject().put("id", r.id).put("g", r.trigger).put("s", steps))
        }
        sp.edit().putString("checklists", cl.toString()).putString("reminders", rm.toString())
            .putString("memories", mm.toString()).putString("routines", rt.toString()).apply()
    }

    private fun <T> read(key: String, f: (JSONObject) -> T): List<T> = try {
        val a = JSONArray(sp.getString(key, "[]") ?: "[]")
        (0 until a.length()).map { f(a.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun loadChecklists() = read("checklists") { o ->
        val a = o.getJSONArray("i")
        Checklist(o.getString("n"), (0 until a.length()).map { CheckItem(a.getJSONObject(it).getString("t"), a.getJSONObject(it).getBoolean("d")) })
    }

    private fun loadReminders() = read("reminders") { Reminder(it.getLong("id"), it.getString("t"), it.getLong("w"), it.optBoolean("f")) }
    private fun loadMemories() = read("memories") { MemoryItem(it.getLong("id"), it.getString("t")) }
    private fun loadRoutines() = read("routines") { o ->
        val a = o.getJSONArray("s")
        Routine(o.getLong("id"), o.getString("g"), (0 until a.length()).map { a.getString(it) })
    }

    companion object {
        lateinit var I: Store
            private set

        fun init(ctx: Context) {
            if (!::I.isInitialized) I = Store(ctx.applicationContext)
        }
    }
}
