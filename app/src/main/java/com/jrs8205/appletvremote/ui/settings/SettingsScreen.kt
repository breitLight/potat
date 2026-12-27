package com.jrs8205.appletvremote.ui.settings

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon as SystemIcon
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jrs8205.appletvremote.BuildConfig
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.data.AppButtons
import com.jrs8205.appletvremote.data.AppIcon
import com.jrs8205.appletvremote.data.HapticStrength
import com.jrs8205.appletvremote.data.NavigationMode
import com.jrs8205.appletvremote.nowplaying.NowPlayingLink
import com.jrs8205.appletvremote.quick.PlayPauseTileService
import com.jrs8205.appletvremote.quick.PlayingWidget
import com.jrs8205.appletvremote.quick.RemoteWidget
import com.jrs8205.appletvremote.quick.WidgetSettingsActivity
import com.jrs8205.appletvremote.ui.StrengthHaptics

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenHistory: () -> Unit,
    onPairAnother: () -> Unit,
    onOpenHidProbe: () -> Unit,
) {
    val device by viewModel.device.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var confirmForget by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.setMediaNotification(granted)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back)) }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_connection))
            SettingsCard {
                ListItem(
                    colors = cardRowColors(),
                    headlineContent = { Text(device?.name ?: stringResource(R.string.settings_not_paired), fontWeight = FontWeight.Medium) },
                    supportingContent = { device?.let { Text(it.host) } },
                )
                CardDivider()
                ListItem(
                    colors = cardRowColors(),
                    headlineContent = { Text(stringResource(if (device == null) R.string.settings_pair_another else R.string.settings_pair_replace)) },
                    supportingContent = { device?.let { Text(stringResource(R.string.settings_pair_replace_hint, it.name)) } },
                    modifier = Modifier.clickable(onClick = onPairAnother),
                )
                if (device != null) {
                    CardDivider()
                    ListItem(
                        colors = cardRowColors(),
                        headlineContent = { Text(stringResource(R.string.settings_unpair)) },
                        modifier = Modifier.clickable { confirmForget = true },
                    )
                }
            }

            SectionTitle(stringResource(R.string.settings_look))
            SettingsCard {
                LookPicker(settings.colorWay, { it?.let(viewModel::setColorWay) })
            }

            SectionTitle(stringResource(R.string.settings_icon))
            SettingsCard {
                var icon by remember { mutableStateOf(AppIcon.current(context)) }
                IconPicker(icon) { chosen ->
                    viewModel.setIcon(chosen)
                    icon = chosen
                }
                Text(
                    stringResource(R.string.settings_icon_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                )
            }

            SectionTitle(stringResource(R.string.settings_navigation_mode))
            SettingsCard {
                ModeOption(NavigationMode.TOUCHPAD, settings.navigationMode, R.string.settings_mode_touchpad, R.string.settings_mode_touchpad_hint, viewModel::setNavigationMode)
                CardDivider()
                ModeOption(NavigationMode.SWIPE, settings.navigationMode, R.string.settings_mode_swipe, R.string.settings_mode_swipe_hint, viewModel::setNavigationMode)
                CardDivider()
                ModeOption(NavigationMode.DPAD, settings.navigationMode, R.string.settings_mode_dpad, R.string.settings_mode_dpad_hint, viewModel::setNavigationMode)
            }

            SectionTitle(stringResource(R.string.settings_buttons))
            SettingsCard {
                SkipRow(stringResource(R.string.settings_skip_backward), settings.skipBackwardSeconds, viewModel::setSkipBackward)
                CardDivider()
                SkipRow(stringResource(R.string.settings_skip_forward), settings.skipForwardSeconds, viewModel::setSkipForward)
                CardDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_volume_hardware),
                    subtitle = stringResource(R.string.settings_volume_hardware_hint),
                    checked = settings.useHardwareVolumeButtons,
                    onChange = viewModel::setHardwareVolume,
                )
                CardDivider()
                ListItem(
                    colors = cardRowColors(),
                    headlineContent = { Text(stringResource(R.string.settings_app_buttons)) },
                    supportingContent = {
                        ChoiceChips(AppButtons.entries, settings.appButtons, viewModel::setAppButtons) { which ->
                            stringResource(
                                when (which) {
                                    AppButtons.SUGGESTED -> R.string.app_buttons_suggested
                                    AppButtons.STARRED -> R.string.app_buttons_starred
                                    AppButtons.OFF -> R.string.app_buttons_off
                                },
                            )
                        }
                    },
                )
                CardDivider()
                HapticRow(settings.hapticStrength) { viewModel.setHaptics(it) }
            }

            SectionTitle(stringResource(R.string.now_playing))
            SettingsCard {
                NowPlayingSection(viewModel)
                CardDivider()
                SwitchRow(
                    title = stringResource(R.string.covers_setting),
                    subtitle = stringResource(R.string.covers_setting_hint),
                    checked = settings.coverDownloads == true,
                    onChange = viewModel::setCoverDownloads,
                )
                CardDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_media_controls),
                    subtitle = stringResource(R.string.settings_media_controls_hint),
                    checked = settings.mediaNotificationEnabled,
                    onChange = { enabled ->
                        val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                        if (enabled && !granted) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.setMediaNotification(enabled)
                    },
                )
            }

            SectionTitle(stringResource(R.string.settings_links))
            SettingsCard {
                ListItem(
                    colors = cardRowColors(),
                    headlineContent = { Text(stringResource(R.string.settings_links_how)) },
                    supportingContent = { Text(stringResource(R.string.settings_links_how_hint)) },
                )
                CardDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_answer_prompt),
                    subtitle = stringResource(R.string.settings_answer_prompt_hint),
                    checked = settings.answerPrompt,
                    onChange = { viewModel.setAnswerPrompt(it) },
                )
            }

            SectionTitle(stringResource(R.string.settings_quick))
            SettingsCard {
                QuickAccessSection(settings.readyMinutes, viewModel::setReadyMinutes)
            }

            SectionTitle(stringResource(R.string.settings_information))
            SettingsCard {
                ListItem(colors = cardRowColors(), headlineContent = { Text(stringResource(R.string.settings_privacy)) }, modifier = Modifier.clickable(onClick = onOpenPrivacy))
                CardDivider()
                ListItem(colors = cardRowColors(), headlineContent = { Text(stringResource(R.string.settings_about)) }, modifier = Modifier.clickable(onClick = onOpenAbout))
                CardDivider()
                ListItem(colors = cardRowColors(), headlineContent = { Text(stringResource(R.string.settings_logs)) }, modifier = Modifier.clickable(onClick = onOpenLogs))
                if (BuildConfig.DEBUG) {
                    CardDivider()
                    ListItem(colors = cardRowColors(), headlineContent = { Text(stringResource(R.string.settings_hid_probe)) }, modifier = Modifier.clickable(onClick = onOpenHidProbe))
                    CardDivider()
                    ListItem(
                        colors = cardRowColors(),
                        headlineContent = { Text(stringResource(R.string.board_label)) },
                        // Only the test version has this page, so it is named rather than referred to.
                        modifier = Modifier.clickable { context.startActivity(Intent().setClassName(context, "com.jrs8205.appletvremote.board.BoardActivity")) },
                    )
                }
                CardDivider()
                ListItem(
                    colors = cardRowColors(),
                    headlineContent = { Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) },
                    supportingContent = { Text(stringResource(R.string.settings_history)) },
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenHistory),
                )
                // Left out of builds without an address, such as the one for Google Play.
                if (BuildConfig.DONATE_URL.isNotEmpty()) {
                    CardDivider()
                    ListItem(
                        colors = cardRowColors(),
                        headlineContent = { Text(stringResource(R.string.settings_donate)) },
                        supportingContent = { Text(stringResource(R.string.settings_donate_hint)) },
                        modifier = Modifier.clickable {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, BuildConfig.DONATE_URL.toUri())) }
                                .onFailure { Toast.makeText(context, BuildConfig.DONATE_URL, Toast.LENGTH_LONG).show() }
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(stringResource(R.string.settings_unpair_title, device?.name ?: "")) },
            text = { Text(stringResource(R.string.settings_unpair_message)) },
            confirmButton = {
                TextButton(onClick = { confirmForget = false; viewModel.forgetDevice(); onBack() }) { Text(stringResource(R.string.settings_unpair)) }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    ) {
        content()
    }
}

@Composable
private fun CardDivider() = HorizontalDivider(
    modifier = Modifier.padding(horizontal = 16.dp),
    color = MaterialTheme.colorScheme.outlineVariant,
)

@Composable
private fun cardRowColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun NowPlayingSection(viewModel: SettingsViewModel) {
    val state by viewModel.nowPlaying.collectAsStateWithLifecycle()
    var confirmOff by remember { mutableStateOf(false) }
    val needsSetup = state.link == NowPlayingLink.NOT_SET_UP || state.link == NowPlayingLink.REJECTED
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(stringResource(if (needsSetup) R.string.now_playing_setup else R.string.now_playing_turn_off)) },
        supportingContent = {
            Text(
                stringResource(
                    when (state.link) {
                        NowPlayingLink.NOT_SET_UP -> R.string.now_playing_offer_hint
                        NowPlayingLink.REJECTED -> R.string.now_playing_rejected
                        NowPlayingLink.CONNECTED -> R.string.state_connected
                        NowPlayingLink.CONNECTING -> R.string.state_connecting
                        NowPlayingLink.FAILED -> R.string.now_playing_unreachable
                        NowPlayingLink.IDLE -> R.string.state_disconnected
                    },
                ),
            )
        },
        modifier = Modifier.clickable { if (needsSetup) viewModel.setUpNowPlaying() else confirmOff = true },
    )
    // Turning it off forgets the second pairing, so a stray tap must not do it.
    if (confirmOff) {
        AlertDialog(
            onDismissRequest = { confirmOff = false },
            title = { Text(stringResource(R.string.now_playing_turn_off_title)) },
            text = { Text(stringResource(R.string.now_playing_turn_off_message)) },
            confirmButton = {
                TextButton(onClick = { confirmOff = false; viewModel.turnOffNowPlaying() }) { Text(stringResource(R.string.now_playing_turn_off_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmOff = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun QuickAccessSection(readyMinutes: Int, onReadyMinutes: (Int) -> Unit) {
    val context = LocalContext.current
    val tileLabel = stringResource(R.string.tile_play_pause)
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(stringResource(R.string.settings_add_widget)) },
        supportingContent = { Text(stringResource(R.string.settings_add_widget_hint)) },
        modifier = Modifier.clickable { if (!RemoteWidget.requestPin(context)) Toast.makeText(context, R.string.settings_add_widget_manual, Toast.LENGTH_LONG).show() },
    )
    CardDivider()
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(stringResource(R.string.settings_add_playing_widget)) },
        supportingContent = { Text(stringResource(R.string.settings_add_playing_widget_hint)) },
        modifier = Modifier.clickable { if (!RemoteWidget.requestPin(context, PlayingWidget::class.java)) Toast.makeText(context, R.string.settings_add_widget_manual, Toast.LENGTH_LONG).show() },
    )
    CardDivider()
    // The same page the home screen opens from the widget itself.
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(stringResource(R.string.widget_customize)) },
        supportingContent = { Text(stringResource(R.string.widget_customize_hint)) },
        modifier = Modifier.clickable { context.startActivity(Intent(context, WidgetSettingsActivity::class.java)) },
    )
    CardDivider()
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(stringResource(R.string.settings_add_tile)) },
        supportingContent = { Text(stringResource(R.string.settings_add_tile_hint)) },
        modifier = Modifier.clickable {
            context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                ComponentName(context, PlayPauseTileService::class.java),
                tileLabel,
                SystemIcon.createWithResource(context, R.drawable.ic_play_pause),
                context.mainExecutor,
            ) { }
        },
    )
    CardDivider()
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(stringResource(R.string.settings_ready)) },
        supportingContent = {
            Column {
                Text(stringResource(R.string.settings_ready_hint))
                ChoiceChips(listOf(1, 10, 30, 60), readyMinutes, onReadyMinutes) { minutes -> stringResource(R.string.settings_minutes, minutes) }
            }
        },
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun ModeOption(mode: NavigationMode, selected: NavigationMode, title: Int, hint: Int, onSelect: (NavigationMode) -> Unit) {
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(hint)) },
        leadingContent = { RadioButton(selected = mode == selected, onClick = null) },
        modifier = Modifier.selectable(selected = mode == selected, role = Role.RadioButton) { onSelect(mode) },
    )
}

/** A tap plays the strength it chooses. */
@Composable
private fun HapticRow(selected: HapticStrength, onSelect: (HapticStrength) -> Unit) {
    val context = LocalContext.current
    val phone = LocalHapticFeedback.current
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(stringResource(R.string.settings_haptics)) },
        supportingContent = {
            ChoiceChips(
                options = HapticStrength.entries,
                selected = selected,
                onSelect = { strength ->
                    StrengthHaptics(context, strength, phone).performHapticFeedback(HapticFeedbackType.ContextClick)
                    onSelect(strength)
                },
            ) { strength ->
                stringResource(
                    when (strength) {
                        HapticStrength.OFF -> R.string.haptic_off
                        HapticStrength.LIGHT -> R.string.haptic_light
                        HapticStrength.MEDIUM -> R.string.haptic_medium
                        HapticStrength.STRONG -> R.string.haptic_strong
                        HapticStrength.MAX -> R.string.haptic_max
                    },
                )
            }
        },
    )
}

@Composable
private fun SkipRow(title: String, selected: Int, onSelect: (Int) -> Unit) {
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(title) },
        supportingContent = {
            ChoiceChips(listOf(5, 10, 15, 30), selected, onSelect) { seconds -> stringResource(R.string.settings_seconds, seconds) }
        },
    )
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        colors = cardRowColors(),
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    )
}
