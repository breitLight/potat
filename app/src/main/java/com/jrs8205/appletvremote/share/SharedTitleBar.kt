package com.jrs8205.appletvremote.share

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jrs8205.appletvremote.AppContainer
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.control.LinkResult
import com.jrs8205.appletvremote.control.TvApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Long enough to choose a profile on the TV and see whether the title came up. */
private const val SHOWN_MS = 45_000L

/**
 * What became of a shared link, over the top of the remote so the pad and the buttons stay free. It offers to
 * send the link again, since a TV app that stops at its choice of profiles can forget it, and to save it.
 */
@Composable
fun SharedTitleBar(container: AppContainer, shared: AppContainer.SharedTitle) {
    val context = LocalContext.current
    val library by container.appsRepository.library.collectAsStateWithLifecycle(null)
    val close = { container.offerShared(null) }
    LaunchedEffect(shared) {
        delay(SHOWN_MS)
        close()
    }
    // The screen hands its own size down, and only this box may take it.
    Box(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shape = MaterialTheme.shapes.large,
            shadowElevation = 6.dp,
            modifier = Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 4.dp)) {
                Row {
                    Column(Modifier.weight(1f).padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                        Text(shared.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            stringResource(
                                when (shared.result) {
                                    LinkResult.OPENED -> R.string.share_opened
                                    LinkResult.REFUSED -> R.string.link_refused_short
                                    LinkResult.UNREACHABLE -> R.string.widget_unreachable
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    IconButton(onClick = close) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.share_close)) }
                }
                FlowRow(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.End) {
                    // The full sheet: another name, or another form of the link when the wrong title came up.
                    BarButton(R.string.share_more) {
                        close()
                        context.startActivity(ShareActivity.intent(context, TvApp(shared.link.id, shared.name)))
                    }
                    BarButton(R.string.share_open_again) { container.open(shared.link.id) }
                    if (library?.titles?.none { it.id == shared.link.id } == true) {
                        BarButton(R.string.share_save) {
                            close()
                            container.appScope.launch { container.appsRepository.saveTitle(TvApp(shared.link.id, shared.name)) }
                            Toast.makeText(context, R.string.share_saved, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BarButton(text: Int, onClick: () -> Unit) {
    val color = LocalContentColor.current
    TextButton(onClick = onClick) { Text(stringResource(text), color = color) }
}
