package com.jrs8205.appletvremote.ui.apps

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.control.AppSearch
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.quick.SearchActivity
import com.jrs8205.appletvremote.quick.Shortcuts
import com.jrs8205.appletvremote.share.ShareActivity

/** The saved titles and every app the Apple TV can open. A tap opens it on the TV; the star puts it on the widget and the icon menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(viewModel: AppsViewModel, onBack: () -> Unit) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.refresh() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.apps_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back)) }
                },
                actions = {
                    IconButton(onClick = { context.startActivity(ShareActivity.intent(context)) }) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.titles_add)) }
                    IconButton(onClick = viewModel::refresh) { Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.apps_refresh)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (status == AppsViewModel.Status.LOADING) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status == AppsViewModel.Status.FAILED) {
                Text(stringResource(R.string.apps_failed), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
                TextButton(onClick = viewModel::refresh, modifier = Modifier.padding(horizontal = 4.dp)) { Text(stringResource(R.string.retry)) }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                item(key = "hint") {
                    Text(
                        stringResource(R.string.apps_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                item(key = "titles") { SectionHeader(stringResource(R.string.titles_heading)) }
                if (library.titles.isEmpty()) item(key = "titles_hint") {
                    Text(
                        stringResource(R.string.titles_hint, stringResource(R.string.app_name)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                items(library.titles, key = { it.id }) { title ->
                    AppRow(
                        title,
                        favorite = library.isFavorite(title),
                        onOpen = { viewModel.launch(title) },
                        onToggleFavorite = { viewModel.toggleFavorite(title) },
                        onEdit = { context.startActivity(ShareActivity.intent(context, title)) },
                        onRemove = { viewModel.remove(title) },
                    )
                }
                item(key = "apps") { SectionHeader(stringResource(R.string.apps_title)) }
                items(library.ordered, key = { it.id }) { app ->
                    AppRow(app, favorite = library.isFavorite(app), onOpen = { viewModel.launch(app) }, onToggleFavorite = { viewModel.toggleFavorite(app) })
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) = Text(
    text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    app: TvApp,
    favorite: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(app.name) },
            leadingContent = {
                Box(
                    modifier = Modifier.size(40.dp).background(Color.hsv(Shortcuts.hue(app.name), 0.55f, 0.55f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) { Text(app.name.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium) }
            },
            trailingContent = {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (favorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = stringResource(if (favorite) R.string.apps_unstar else R.string.apps_star, app.name),
                        tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            modifier = Modifier.combinedClickable(
                onClickLabel = stringResource(R.string.cd_open_app, app.name),
                onLongClickLabel = stringResource(R.string.apps_more),
                onLongClick = { menu = true },
                onClick = onOpen,
            ),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.apps_pin)) },
                onClick = { menu = false; Shortcuts.pin(context, app) },
            )
            if (AppSearch.covers(app)) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.app_search, app.name)) },
                    onClick = { menu = false; context.startActivity(SearchActivity.intent(context, app)) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.app_search_pin)) },
                    onClick = { menu = false; Shortcuts.pinSearch(context, app) },
                )
            }
            onEdit?.let { DropdownMenuItem(text = { Text(stringResource(R.string.titles_rename)) }, onClick = { menu = false; it() }) }
            onRemove?.let { DropdownMenuItem(text = { Text(stringResource(R.string.titles_remove)) }, onClick = { menu = false; it() }) }
        }
    }
}
