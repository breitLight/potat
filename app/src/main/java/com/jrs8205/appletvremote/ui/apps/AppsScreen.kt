package com.jrs8205.appletvremote.ui.apps

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.control.AppSearch
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.quick.AppPage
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
                title = { Text(stringResource(R.string.apps_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back)) }
                },
                actions = {
                    IconButton(onClick = { context.startActivity(ShareActivity.intent(context)) }) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.titles_add)) }
                    IconButton(onClick = viewModel::refresh) { Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.apps_refresh)) }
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
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item(key = "hint") {
                    Text(
                        stringResource(R.string.apps_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                item(key = "titles_header") { SectionHeader(stringResource(R.string.titles_heading)) }
                if (library.titles.isEmpty()) {
                    item(key = "titles_hint") {
                        SectionCard {
                            Text(
                                stringResource(R.string.titles_hint, stringResource(R.string.app_name)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    item(key = "titles_card") {
                        SectionCard {
                            library.titles.forEachIndexed { index, title ->
                                if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                AppRow(
                                    title,
                                    favorite = library.isFavorite(title),
                                    onOpen = { viewModel.launch(title) },
                                    onToggleFavorite = { viewModel.toggleFavorite(title) },
                                    onEdit = { context.startActivity(ShareActivity.intent(context, title)) },
                                    onRemove = { viewModel.remove(title) },
                                )
                            }
                        }
                    }
                }
                item(key = "apps_header") { SectionHeader(stringResource(R.string.apps_title)) }
                if (library.ordered.isNotEmpty()) {
                    item(key = "apps_card") {
                        SectionCard {
                            library.ordered.forEachIndexed { index, app ->
                                if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                AppRow(
                                    app,
                                    favorite = library.isFavorite(app),
                                    onOpen = { viewModel.launch(app) },
                                    onToggleFavorite = { viewModel.toggleFavorite(app) },
                                    onOpenPage = { page -> viewModel.launch(TvApp(page.link, app.name)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
)

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val fill = MaterialTheme.colorScheme.surfaceContainerLow
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    ) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    app: TvApp,
    favorite: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    onOpenPage: (AppPage) -> Unit = {},
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var pinning by remember { mutableStateOf(false) }
    val pages = AppPage.of(app)
    val searchable = AppSearch.covers(app)
    if (pinning) PinDialog(app, pages, searchable, onDismiss = { pinning = false })
    val (topColor, bottomColor) = Shortcuts.badgeColors(app.name)
    Box {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { Text(app.name, fontWeight = FontWeight.Medium) },
            leadingContent = {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(Color(topColor), Color(bottomColor)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        app.name.take(1).uppercase(),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            trailingContent = {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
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
            for (page in pages) {
                DropdownMenuItem(text = { Text(stringResource(page.title)) }, onClick = { menu = false; onOpenPage(page) })
            }
            if (searchable) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.app_search, app.name)) },
                    onClick = { menu = false; context.startActivity(SearchActivity.intent(context, app)) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.apps_pin)) },
                onClick = { menu = false; if (pages.isEmpty() && !searchable) Shortcuts.pin(context, app) else pinning = true },
            )
            onEdit?.let { DropdownMenuItem(text = { Text(stringResource(R.string.titles_rename)) }, onClick = { menu = false; it() }) }
            onRemove?.let { DropdownMenuItem(text = { Text(stringResource(R.string.titles_remove)) }, onClick = { menu = false; it() }) }
        }
    }
}

/** Asks what the new icon should open. */
@Composable
private fun PinDialog(app: TvApp, pages: List<AppPage>, searchable: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.apps_pin)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                @Composable
                fun choice(name: String, pin: () -> Unit) = Text(
                    name,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { onDismiss(); pin() }.padding(vertical = 14.dp),
                )
                choice(app.name) { Shortcuts.pin(context, app) }
                for (page in pages) choice(stringResource(page.title)) { Shortcuts.pin(context, app, page) }
                if (searchable) choice(stringResource(R.string.app_search, app.name)) { Shortcuts.pinSearch(context, app) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
