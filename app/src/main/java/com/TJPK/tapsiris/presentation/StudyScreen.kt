package com.TJPK.tapsiris.presentation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.TJPK.tapsiris.R
import com.TJPK.tapsiris.data.repository.StudyConflict
import com.TJPK.tapsiris.domain.model.*
import com.TJPK.tapsiris.domain.model.StudyAction.*
import com.TJPK.tapsiris.domain.repository.StudyRepository
import kotlinx.coroutines.launch

@Composable
fun StudyScreen(group: String, repository: StudyRepository, back: () -> Unit) {
    var section by remember { mutableStateOf(Section.JOURNAL) }
    var revision by remember { mutableIntStateOf(0) }
    val sections = stringArrayResource(R.array.study_sections)
    val actions = stringArrayResource(R.array.study_actions)
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var query by remember(section) { mutableStateOf("") }
    var rows by remember(section, group) { mutableStateOf(emptyList<StudyItem>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf<StudyCommand?>(null) }

    LaunchedEffect(group, section, revision) {
        busy = true
        error = null
        rows = emptyList()
        runCatching { repository.list(group, section) }
            .onSuccess { rows = it }
            .onFailure { error = R.string.study_error }
        busy = false
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            TextButton(back) { Text("‹ " + stringResource(R.string.study_title)) }
            Spacer(Modifier.weight(1f))
            TextButton({ revision++ }, enabled = !busy) { Text(stringResource(R.string.study_refresh)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Section.entries.forEach {
                FilterChip(section == it, { section = it }, { Text(sections[it.ordinal]) }, enabled = !busy)
            }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.study_search)) })
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        val visible = rows.filter { (it.title + " " + it.details).contains(query, ignoreCase = true) }
        if (!busy && error == null && visible.isEmpty()) Text(stringResource(R.string.study_empty))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 12.dp)) {
            items(visible, key = { it.id }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.status, color = MaterialTheme.colorScheme.primary)
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        Text(item.details)
                        if (item.link.startsWith("https://")) {
                            TextButton({
                                runCatching { uri.openUri(item.link) }.onFailure { error = R.string.study_error }
                            }) { Text(stringResource(R.string.study_open)) }
                        }
                        var value by remember(item) { mutableStateOf("") }
                        var note by remember(item) { mutableStateOf("") }
                        if (item.actions.any { it in listOf(DRAFT, CONFIRM, CORRECT, COMPLETE, PUBLISH, IMPORT) }) {
                            OutlinedTextField(value, { value = it }, label = { Text(stringResource(R.string.study_value)) })
                        }
                        if (CORRECT in item.actions || PUBLISH in item.actions) {
                            OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.study_note)) })
                        }
                        if (ANSWER in item.actions) {
                            item.choices.forEachIndexed { i, choice ->
                                FilterChip(value == i.toString(), { value = i.toString() }, { Text(choice) })
                            }
                        }
                        val preview = remember(value, item) {
                            if (IMPORT in item.actions && value.isNotBlank()) runCatching { previewExam(value) } else null
                        }
                        preview?.exceptionOrNull()?.let {
                            Text(stringResource(R.string.study_invalid) + " " + it.message, color = MaterialTheme.colorScheme.error)
                        }
                        preview?.getOrNull()?.forEach { q ->
                            Text(q.title + "\n" + q.answers.mapIndexed { i, a ->
                                if (i == q.correct) "✓ $a" else a
                            }.joinToString("\n"))
                        }
                        item.actions.forEach { action ->
                            val valid = when (action) {
                                IMPORT -> preview?.isSuccess == true
                                DRAFT, CONFIRM -> value.toIntOrNull() != null
                                CORRECT -> value.toIntOrNull() != null && note.isNotBlank()
                                COMPLETE -> (value.toIntOrNull() ?: 0) > 0
                                PUBLISH -> value.isNotBlank() && (note.isBlank() || note.startsWith("https://"))
                                ANSWER -> value.toIntOrNull() in item.choices.indices
                                else -> true
                            }
                            OutlinedButton({ pending = StudyCommand(item, action, value, note) }, enabled = !busy && valid) {
                                Text(actions[action.ordinal])
                            }
                        }
                    }
                }
            }
        }
    }
    pending?.let { cmd ->
        AlertDialog(
            onDismissRequest = { if (!busy) pending = null },
            title = { Text(actions[cmd.action.ordinal]) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val answer = if (cmd.action == ANSWER) cmd.item.choices[cmd.value.toInt()] else cmd.value
                    Text(listOf(cmd.item.title, cmd.item.details, answer, cmd.note).joinToString("\n"))
                    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = {
                TextButton({ pending = null }, enabled = !busy) { Text(stringResource(R.string.study_cancel)) }
            },
            confirmButton = {
                Button({
                    busy = true
                    error = null
                    scope.launch {
                        runCatching { repository.submit(group, cmd) }
                            .onSuccess { pending = null; revision++ }
                            .onFailure {
                                if (it is StudyConflict) {
                                    pending = null
                                    error = R.string.study_conflict
                                } else error = R.string.study_error
                            }
                        busy = false
                    }
                }, enabled = !busy) { Text(stringResource(R.string.study_confirm)) }
            }
        )
    }
}
