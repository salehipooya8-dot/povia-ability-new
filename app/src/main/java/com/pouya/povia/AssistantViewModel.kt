package com.pouya.povia

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pouya.povia.data.AppSettings
import com.pouya.povia.data.AssistantState
import com.pouya.povia.data.VoiceGender
import com.pouya.povia.data.VoiceSlot
import com.pouya.povia.services.OverlayService
import com.pouya.povia.services.ServiceState
import com.pouya.povia.services.VoiceService
import com.pouya.povia.skills.FileStore
import com.pouya.povia.skills.ReminderScheduler
import com.pouya.povia.skills.Store
import com.pouya.povia.ui.SkillActions
import com.pouya.povia.utils.Diagnostics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class AssistantViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as PoviaApp).controller

    val ui = c.ui
    val settings: StateFlow<AppSettings> = c.prefs.settings
    val ttsAvailable: StateFlow<Boolean> = c.ttsAvailable
    val permissionRequests: SharedFlow<String> = c.permissionRequests
    val bubbleOn: StateFlow<Boolean> = ServiceState.bubble
    val standbyOn: StateFlow<Boolean> = ServiceState.standby
    val autoListen = MutableStateFlow(false)

    // offline engine + diagnostics
    val modelStatus: StateFlow<Map<String, com.pouya.povia.services.ModelStatus>> =
        combine(c.vosk.models.status, c.whisper.models.status) { a, b -> a + b }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val diagLines = MutableStateFlow<List<String>>(emptyList())
    val diagRunning = MutableStateFlow(false)

    fun downloadModel(lang: String) =
        if (lang.startsWith("w")) c.whisper.models.download(lang) else c.vosk.models.download(lang)
    fun autoDownloadModels() = c.vosk.models.downloadMissing()

    fun runDiagnostics() {
        if (diagRunning.value) return
        viewModelScope.launch {
            diagRunning.value = true
            diagLines.value = listOf("در حال بررسی… در پایان ۳ ثانیه نزدیک میکروفون حرف بزن (مثلاً «یک دو سه»).")
            diagLines.value = Diagnostics.run(getApplication(), c.vosk.models)
            diagRunning.value = false
        }
    }

    // skills: checklists, reminders, memory, routines (local only)
    val checklists = Store.I.checklists
    val reminders = Store.I.reminders
    val memories = Store.I.memories
    val routines = Store.I.routines
    fun folderName(): String? = FileStore.folderName(getApplication())

    val skillActions = SkillActions(
        addChecklist = { Store.I.createChecklist(it) },
        deleteChecklist = { Store.I.deleteChecklist(it) },
        addItem = { l, t -> Store.I.addItems(l, t.split(" و ")) },
        toggleItem = { l, i -> Store.I.toggleAt(l, i) },
        editItem = { l, i, t -> Store.I.editItem(l, i, t) },
        removeItem = { l, i -> Store.I.removeAt(l, i) },
        addReminder = { t, min ->
            val r = Store.I.addReminder(t, System.currentTimeMillis() + min * 60_000L)
            ReminderScheduler.schedule(getApplication(), r)
        },
        editReminder = { id, t -> Store.I.updateReminder(id, text = t)?.let { ReminderScheduler.schedule(getApplication(), it) } },
        deleteReminder = { id -> ReminderScheduler.cancel(getApplication(), id); Store.I.removeReminder(id) },
        addMemory = { Store.I.addMemory(it) },
        editMemory = { id, t -> Store.I.updateMemory(id, t) },
        deleteMemory = { Store.I.removeMemory(it) },
        addRoutine = { g, steps -> Store.I.addRoutine(g, steps.split("\n")) },
        editRoutine = { id, g, steps -> Store.I.updateRoutine(id, g, steps.split("\n")) },
        deleteRoutine = { Store.I.removeRoutine(it) }
    )

    // wake word training
    val wakeLines = c.wakeLines
    val wakeTraining = c.wakeTraining
    fun trainWake() = c.trainWake()
    fun clearWake() = c.clearWakeTraining()

    // own voice clips (woman / man)
    val voiceVersion = c.bank.version
    val recording = c.bank.recording
    fun clipsOf(slot: VoiceSlot, g: VoiceGender): List<File> = c.bank.clips(slot, g)
    fun recordedCount(g: VoiceGender): Int = c.bank.recordedCount(g)
    fun toggleRecording(slot: VoiceSlot, g: VoiceGender): Boolean = c.toggleRecording(slot, g)
    fun importClip(slot: VoiceSlot, g: VoiceGender, uri: Uri): Boolean = c.bank.importClip(slot, g, uri)
    fun playClip(f: File) = c.bank.play(f) {}
    fun deleteClip(f: File) = c.bank.deleteClip(f)

    fun toggleMic() {
        if (ui.value.state == AssistantState.LISTENING) c.stopListening() else c.startListening()
    }

    fun startListening() = c.startListening()
    fun submit(text: String) = c.submitText(text, fromVoice = false)
    fun confirm() = c.confirmPending()
    fun cancel() = c.cancelPending()
    fun clearHistory() = c.clearHistory()
    fun testVoice() = c.testVoice()
    fun dismissError() = c.dismissError()
    fun updateSettings(transform: (AppSettings) -> AppSettings) = c.prefs.update(transform)

    fun setStandby(on: Boolean) {
        val ctx = getApplication<Application>()
        try {
            if (on) VoiceService.start(ctx) else VoiceService.stop(ctx)
        } catch (e: Exception) {
            c.report("شروع یا توقف حالت آماده‌باش ممکن نشد.")
        }
    }

    fun setBubble(on: Boolean) {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, OverlayService::class.java)
        try {
            if (on) ctx.startService(intent) else ctx.stopService(intent)
        } catch (e: Exception) {
            c.report("نمایش حباب شناور ممکن نشد.")
        }
    }
}
