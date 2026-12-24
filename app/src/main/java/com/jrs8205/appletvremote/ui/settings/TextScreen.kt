package com.jrs8205.appletvremote.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.jrs8205.appletvremote.R

private const val LONGEST_HEADING = 40

/** Texts kept in the app itself, so they can be read without a connection. A short first line of a paragraph is its heading. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextScreen(@StringRes title: Int, texts: List<Int>, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val paragraphs = remember(texts) {
        texts.flatMap { id -> resources.openRawResource(id).bufferedReader().use { it.readText() }.split("\n\n") }.map(String::trim).filter(String::isNotEmpty)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back)) }
                },
            )
        },
    ) { padding ->
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(paragraphs) { paragraph ->
                    val heading = paragraph.substringBefore('\n').takeIf { it.length in 1 until minOf(paragraph.length, LONGEST_HEADING) }
                    Text(
                        buildAnnotatedString {
                            if (heading != null) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)) { append(heading) }
                            append(paragraph.substring(heading?.length ?: 0))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
