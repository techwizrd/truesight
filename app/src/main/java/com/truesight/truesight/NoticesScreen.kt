package com.truesight.truesight

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun NoticesScreen() {
    val context = LocalContext.current
    val full = remember(context) { context.assets.open("notices.txt").bufferedReader().use { it.readText() } }
    val all = stringResource(R.string.full_notices)
    val sections = remember(full, all) { noticeSections(full) + (all to full) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    sections[selected]?.let { document ->
        NoticeDocument(document, onClose = { selected = null })
    }
    val matches = sections.filter { (name, body) ->
        name != all && (name.contains(query.trim(), true) || body.contains(query.trim(), true))
    }
    Column(Modifier.imePadding().padding(horizontal = 20.dp).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(Icons.Default.Search, null) },
            label = { Text(stringResource(R.string.search_notices)) },
            singleLine = true,
            shape = MaterialTheme.shapes.large
        )
        Text(stringResource(R.string.attributions), Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (matches.isEmpty()) Text(stringResource(R.string.no_matches))
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column {
                matches.keys.forEach { name ->
                    NoticeRow(name) { selected = name }
                }
            }
        }
        NoticeRow(all) { selected = all }
    }
}

// Keep the index mounted beneath its own document window so TalkBack can restore the invoking row.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoticeDocument(document: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSystemBars()
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.open_source_notices), Modifier.semantics { heading() }) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back_to_notices))
                        }
                    }
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(20.dp).verticalScroll(rememberScrollState())) {
                SelectionContainer { Text(document, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun NoticeRow(name: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

internal fun noticeSections(full: String): Map<String, String> {
    val headings = listOf("Icon attribution:", "Apache License 2.0\nApache License", "SLF4J license", "Skia license")
    val names = listOf("Truesight · Dependencies", "Google Material Symbols · undereye", "Apache License 2.0", "SLF4J · MIT", "Skia · BSD")
    val starts = listOf(0) + headings.map { full.indexOf(it) } + full.length
    if (starts.zipWithNext().any { (start, end) -> start >= end }) return mapOf("Truesight" to full)
    return names.mapIndexed { index, name -> name to full.substring(starts[index], starts[index + 1]) }.toMap()
}
