package com.jrs8205.appletvremote.quick

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.data.Settings
import com.jrs8205.appletvremote.ui.settings.LookPicker
import com.jrs8205.appletvremote.ui.settings.SwitchRow
import com.jrs8205.appletvremote.ui.settings.WidgetOpacityRow
import com.jrs8205.appletvremote.ui.theme.AppTheme
import kotlinx.coroutines.launch

/** Opens from the widget itself: hold it on the home screen and tap its settings button. */
class WidgetSettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Whatever is chosen here is already saved, so leaving in any way keeps the widget.
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        // Opened from a widget, it leaves out what only the other one has; from the app it shows everything.
        val kind = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className
        val repository = appContainer.settingsRepository
        setContent {
            val settings by repository.settings.collectAsStateWithLifecycle(Settings())
            val library by appContainer.appsRepository.library.collectAsStateWithLifecycle(null)
            AppTheme(settings.colorWay) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
                        Text(stringResource(R.string.widget_settings), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(16.dp))
                        LookPicker(settings.widgetColorWay, { lifecycleScope.launch { repository.setWidgetColorWay(it) } }, sameAs = settings.colorWay)
                        Text(stringResource(R.string.widget_background), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
                        WidgetOpacityRow(settings.widgetOpacity) { lifecycleScope.launch { repository.setWidgetOpacity(it) } }
                        library?.let { library ->
                            WidgetAppsPicker(
                                choices = AppPage.choices(library) { getString(it.title) },
                                chosen = settings.widgetApps,
                                shown = AppPage.onWidgets(library, settings) { getString(it.title) },
                            ) { lifecycleScope.launch { repository.setWidgetApps(it) } }
                        }
                        if (kind != PlayingWidget::class.java.name) {
                            SwitchRow(stringResource(R.string.widget_playing), stringResource(R.string.widget_playing_hint), settings.widgetShowsPlaying) { lifecycleScope.launch { repository.setWidgetShowsPlaying(it) } }
                        }
                        if (kind != RemoteWidget::class.java.name) {
                            SwitchRow(stringResource(R.string.widget_art_tint), stringResource(R.string.widget_art_tint_hint), settings.widgetArtTint) { lifecycleScope.launch { repository.setWidgetArtTint(it) } }
                        }
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = ::finish, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text(stringResource(R.string.done)) }
                    }
                }
            }
        }
    }
}
