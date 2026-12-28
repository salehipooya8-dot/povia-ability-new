package com.pouya.povia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pouya.povia.skills.Checklist
import com.pouya.povia.skills.MemoryItem
import com.pouya.povia.skills.Reminder
import com.pouya.povia.skills.ReminderSkill
import com.pouya.povia.skills.Routine
import com.pouya.povia.ui.components.PoviaCard
import com.pouya.povia.ui.theme.PoviaColors

/** Everything the screen can change; the view model wires these to the local store. */
class SkillActions(
    val addChecklist: (String) -> Unit,
    val deleteChecklist: (String) -> Unit,
    val addItem: (String, String) -> Unit,
    val toggleItem: (String, Int) -> Unit,
    val editItem: (String, Int, String) -> Unit,
    val removeItem: (String, Int) -> Unit,
    val addReminder: (String, Int) -> Unit,
    val editReminder: (Long, String) -> Unit,
    val deleteReminder: (Long) -> Unit,
    val addMemory: (String) -> Unit,
    val editMemory: (Long, String) -> Unit,
    val deleteMemory: (Long) -> Unit,
    val addRoutine: (String, String) -> Unit,
    val editRoutine: (Long, String, String) -> Unit,
    val deleteRoutine: (Long) -> Unit
)

@Composable
fun SkillsScreen(
    checklists: List<Checklist>,
    reminders: List<Reminder>,
    memories: List<MemoryItem>,
    routines: List<Routine>,
    actions: SkillActions,
    onBack: () -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var dialog by remember { mutableStateOf<DialogSpec?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PoviaColors.BgTop, PoviaColors.Bg)))
            .systemBarsPadding()
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت", tint = PoviaColors.Mint)
            }
            Text("چک‌لیست، یادآور، حافظه و روتین", color = PoviaColors.Text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("چک‌لیست‌ها", "یادآورها", "حافظه", "روتین‌ها").forEachIndexed { i, label ->
                FilterChip(
                    selected = tab == i, onClick = { tab = i }, label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PoviaColors.Mint, selectedLabelColor = PoviaColors.Bg, labelColor = PoviaColors.Text
                    )
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (tab) {
                0 -> {
                    item { AddRow("اسم چک‌لیست جدید") { actions.addChecklist(it) } }
                    if (checklists.isEmpty()) item { Hint("هنوز چک‌لیستی نداری. می‌توانی بگویی: «یه چک‌لیست بساز به اسم خرید».") }
                    itemsIndexed(checklists) { _, cl ->
                        PoviaCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(cl.name, color = PoviaColors.Mint, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { actions.deleteChecklist(cl.name) }) { Text("حذف لیست", color = PoviaColors.Warn) }
                            }
                            cl.items.forEachIndexed { i, item ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = item.done, onCheckedChange = { actions.toggleItem(cl.name, i) },
                                        colors = CheckboxDefaults.colors(checkedColor = PoviaColors.Mint, uncheckedColor = PoviaColors.TextDim, checkmarkColor = PoviaColors.Bg)
                                    )
                                    Text(
                                        item.text,
                                        color = if (item.done) PoviaColors.TextDim else PoviaColors.Text,
                                        modifier = Modifier.weight(1f).clickable {
                                            dialog = DialogSpec("ویرایش مورد", listOf(item.text)) { actions.editItem(cl.name, i, it[0]) }
                                        }
                                    )
                                    TextButton(onClick = { actions.removeItem(cl.name, i) }) { Text("حذف", color = PoviaColors.TextDim) }
                                }
                            }
                            AddRow("مورد جدید") { actions.addItem(cl.name, it) }
                        }
                    }
                }
                1 -> {
                    item { ReminderAdd(actions.addReminder) }
                    if (reminders.isEmpty()) item { Hint("یادآوری نداری. بگو: «یادم بنداز ساعت ۸ شب به امید زنگ بزنم».") }
                    itemsIndexed(reminders.sortedBy { it.whenMs }) { _, r ->
                        PoviaCard {
                            Text(r.text, color = PoviaColors.Text, fontWeight = FontWeight.SemiBold)
                            Text(
                                ReminderSkill.describe(r.whenMs) + if (r.fired) " (انجام شد)" else "",
                                color = PoviaColors.TextDim, style = MaterialTheme.typography.bodySmall
                            )
                            Row {
                                TextButton(onClick = { dialog = DialogSpec("ویرایش متن یادآور", listOf(r.text)) { actions.editReminder(r.id, it[0]) } }) {
                                    Text("ویرایش متن", color = PoviaColors.Mint)
                                }
                                TextButton(onClick = { actions.deleteReminder(r.id) }) { Text("حذف", color = PoviaColors.Warn) }
                            }
                        }
                    }
                }
                2 -> {
                    item { AddRow("چیزی که باید یادم بماند") { actions.addMemory(it) } }
                    if (memories.isEmpty()) item { Hint("حافظه خالی است. بگو: «یادت باشه که اسم دخترم سارا است».") }
                    itemsIndexed(memories) { _, m ->
                        PoviaCard {
                            Text(m.text, color = PoviaColors.Text)
                            Row {
                                TextButton(onClick = { dialog = DialogSpec("ویرایش حافظه", listOf(m.text)) { actions.editMemory(m.id, it[0]) } }) {
                                    Text("ویرایش", color = PoviaColors.Mint)
                                }
                                TextButton(onClick = { actions.deleteMemory(m.id) }) { Text("حذف", color = PoviaColors.Warn) }
                            }
                        }
                    }
                }
                else -> {
                    item {
                        Hint("روتین: یک عبارت و چند کار. مثلاً عبارت «میرم مدرسه» و کارها: «وای‌فای رو خاموش کن، گوشی رو بی‌صدا کن». با گفتن عبارت، کارها به ترتیب انجام می‌شوند. هر خط یک کار.")
                    }
                    item {
                        RoutineAdd(actions.addRoutine)
                    }
                    itemsIndexed(routines) { _, r ->
                        PoviaCard {
                            Text("«${r.trigger}»", color = PoviaColors.Mint, fontWeight = FontWeight.Bold)
                            r.steps.forEachIndexed { i, s -> Text("${i + 1}) $s", color = PoviaColors.Text, style = MaterialTheme.typography.bodyMedium) }
                            Row {
                                TextButton(onClick = {
                                    dialog = DialogSpec("ویرایش روتین", listOf(r.trigger, r.steps.joinToString("\n"))) { actions.editRoutine(r.id, it[0], it[1]) }
                                }) { Text("ویرایش", color = PoviaColors.Mint) }
                                TextButton(onClick = { actions.deleteRoutine(r.id) }) { Text("حذف", color = PoviaColors.Warn) }
                            }
                        }
                    }
                }
            }
        }
    }

    dialog?.let { d ->
        var values by remember(d) { mutableStateOf(d.initial) }
        AlertDialog(
            onDismissRequest = { dialog = null },
            containerColor = PoviaColors.Surface,
            title = { Text(d.title, color = PoviaColors.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    values.forEachIndexed { i, v ->
                        OutlinedTextField(
                            value = v, onValueChange = { nv -> values = values.toMutableList().also { it[i] = nv } },
                            colors = fieldColors(), shape = RoundedCornerShape(16.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { d.onSave(values); dialog = null }) { Text("ذخیره", color = PoviaColors.Mint) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("بستن", color = PoviaColors.TextDim) } }
        )
    }
}

private class DialogSpec(val title: String, val initial: List<String>, val onSave: (List<String>) -> Unit)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = PoviaColors.Mint, unfocusedBorderColor = PoviaColors.Mint.copy(alpha = 0.25f),
    cursorColor = PoviaColors.Mint, focusedTextColor = PoviaColors.Text, unfocusedTextColor = PoviaColors.Text
)

@Composable
private fun Hint(text: String) {
    Text(text, color = PoviaColors.TextDim, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun AddRow(hint: String, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text, onValueChange = { text = it }, modifier = Modifier.weight(1f), singleLine = true,
            placeholder = { Text(hint, color = PoviaColors.TextDim) }, colors = fieldColors(), shape = RoundedCornerShape(24.dp)
        )
        Button(
            onClick = { if (text.isNotBlank()) { onAdd(text.trim()); text = "" } },
            colors = ButtonDefaults.buttonColors(containerColor = PoviaColors.Mint, contentColor = PoviaColors.Bg)
        ) { Text("افزودن") }
    }
}

@Composable
private fun ReminderAdd(onAdd: (String, Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("10") }
    PoviaCard {
        OutlinedTextField(
            value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("درباره‌ی چه چیزی یادآوری کنم؟", color = PoviaColors.TextDim) }, colors = fieldColors(), shape = RoundedCornerShape(24.dp)
        )
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("بعد از", color = PoviaColors.TextDim)
            OutlinedTextField(
                value = minutes, onValueChange = { minutes = it.filter { c -> c.isDigit() }.take(4) }, modifier = Modifier.weight(1f), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors(), shape = RoundedCornerShape(24.dp)
            )
            Text("دقیقه", color = PoviaColors.TextDim)
            Button(
                onClick = { val m = minutes.toIntOrNull() ?: 0; if (text.isNotBlank() && m > 0) { onAdd(text.trim(), m); text = "" } },
                colors = ButtonDefaults.buttonColors(containerColor = PoviaColors.Mint, contentColor = PoviaColors.Bg)
            ) { Text("افزودن") }
        }
        Hint("برای زمان دقیق‌تر با صدا بگو: «یادم بنداز فردا ساعت ۹ ...».")
    }
}

@Composable
private fun RoutineAdd(onAdd: (String, String) -> Unit) {
    var trigger by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    PoviaCard {
        OutlinedTextField(
            value = trigger, onValueChange = { trigger = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("عبارت (مثلاً میرم مدرسه)", color = PoviaColors.TextDim) }, colors = fieldColors(), shape = RoundedCornerShape(24.dp)
        )
        OutlinedTextField(
            value = steps, onValueChange = { steps = it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 3,
            placeholder = { Text("هر خط یک کار", color = PoviaColors.TextDim) }, colors = fieldColors(), shape = RoundedCornerShape(20.dp)
        )
        Button(
            onClick = { if (trigger.isNotBlank() && steps.isNotBlank()) { onAdd(trigger.trim(), steps); trigger = ""; steps = "" } },
            modifier = Modifier.padding(top = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PoviaColors.Mint, contentColor = PoviaColors.Bg)
        ) { Text("ذخیره‌ی روتین") }
    }
}
