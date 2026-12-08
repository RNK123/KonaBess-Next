package com.ireddragonicy.konabessnext.ui.compose

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ireddragonicy.konabessnext.BuildConfig
import com.ireddragonicy.konabessnext.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import com.ireddragonicy.konabessnext.viewmodel.UpdateStatus
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape

enum class SettingId {
    THEME, AMOLED, PALETTE, LANGUAGE, FREQ_UNIT,
    AUTO_SAVE, DIM_BRIGHTNESS, EXPORT_LOCATION, ROOT_MODE,
    UPDATE_CHANNEL, AUTO_CHECK_UPDATE, CHECK_UPDATES, HELP, LICENSES
}

@Immutable
sealed class SettingItem {
    @Immutable
    data class Clickable(
        val id: SettingId,
        val icon: ImageVector,
        val title: String,
        val subtitle: String,
        val currentValue: String = ""
    ) : SettingItem()
    
    @Immutable
    data class Toggle(
        val id: SettingId,
        val icon: ImageVector,
        val title: String,
        val subtitle: String,
        val isChecked: Boolean
    ) : SettingItem()
}

@Immutable
data class SettingsSection(
    val id: String,
    val title: String,
    val items: List<SettingItem>
)

@Composable
fun SettingsScreen(
    currentTheme: String,
    currentColorPalette: String,
    currentLanguage: String,
    currentFreqUnit: String,
    isAutoSave: Boolean,
    onThemeClick: () -> Unit,
    onColorPaletteClick: () -> Unit,
    onLanguageClick: () -> Unit,
    onFreqUnitClick: () -> Unit,
    onAutoSaveToggle: () -> Unit,
    onHelpClick: () -> Unit,

    isAmoledMode: Boolean,
    onAmoledModeToggle: () -> Unit,
    // Dim screen brightness during stress tests
    isDimBrightnessDuringStress: Boolean,
    onDimBrightnessDuringStressToggle: () -> Unit,
    // Root Mode
    isRootMode: Boolean,
    onRootModeToggle: () -> Unit,
    // Updater Params
    updateChannel: String,
    isAutoCheckUpdate: Boolean,
    updateStatus: UpdateStatus,
    onUpdateChannelChange: (String) -> Unit,
    onAutoCheckUpdateToggle: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onClearUpdateStatus: () -> Unit,

    // Export Location
    exportPath: String,
    onSetExportLocation: () -> Unit,
    onOpenSourceLicensesClick: () -> Unit,

    modifier: Modifier = Modifier
) {
    val themeTitle = androidx.compose.ui.res.stringResource(R.string.settings_theme)
    val themeDesc = androidx.compose.ui.res.stringResource(R.string.settings_theme_desc)
    val paletteTitle = androidx.compose.ui.res.stringResource(R.string.settings_color_palette)
    val paletteDesc = androidx.compose.ui.res.stringResource(R.string.settings_color_palette_desc)
    val langTitle = androidx.compose.ui.res.stringResource(R.string.settings_language)
    val langDesc = androidx.compose.ui.res.stringResource(R.string.settings_language_desc)
    val freqTitle = androidx.compose.ui.res.stringResource(R.string.gpu_freq_unit)
    val freqDesc = androidx.compose.ui.res.stringResource(R.string.settings_freq_unit_desc)
    val autoSaveTitle = androidx.compose.ui.res.stringResource(R.string.settings_auto_save)
    val autoSaveDesc = androidx.compose.ui.res.stringResource(R.string.settings_auto_save_desc)
    val helpTitle = androidx.compose.ui.res.stringResource(R.string.settings_help_about)
    val versionTitle = androidx.compose.ui.res.stringResource(R.string.settings_version_format, BuildConfig.VERSION_NAME)
    val amoledTitle = androidx.compose.ui.res.stringResource(R.string.palette_amoled)
    val amoledDesc = stringResource(R.string.settings_amoled_desc)

    val dimBrightnessTitle = stringResource(R.string.settings_dim_brightness_during_stress)
    val dimBrightnessDesc = stringResource(R.string.settings_dim_brightness_during_stress_desc)

    val currentThemeDisplay = when (currentTheme.uppercase()) {
        "LIGHT" -> stringResource(R.string.theme_light)
        "DARK" -> stringResource(R.string.theme_dark)
        else -> stringResource(R.string.theme_system)
    }

    val currentLanguageDisplay = when (currentLanguage) {
        "en" -> stringResource(R.string.english)
        "de" -> stringResource(R.string.german)
        "zh-rCN" -> stringResource(R.string.chinese)
        "in" -> stringResource(R.string.indonesian)
        "pl" -> stringResource(R.string.polish)
        else -> currentLanguage
    }

    // Updater Strings
    val headerAppearance = stringResource(R.string.header_appearance)
    val headerLocalization = stringResource(R.string.header_localization)
    val headerBehavior = stringResource(R.string.header_behavior)
    val headerAbout = stringResource(R.string.header_about)
    
    val channelTitle = stringResource(R.string.update_channel)
    val channelStable = stringResource(R.string.channel_stable)
    val channelPrerelease = stringResource(R.string.channel_prerelease)
    val channelDesc = if (updateChannel == "prerelease") stringResource(R.string.channel_desc_prerelease) else stringResource(R.string.channel_desc_stable)
    val checkUpdatesTitle = stringResource(R.string.check_updates)
    val checkUpdatesDesc = if (updateStatus is UpdateStatus.Checking) stringResource(R.string.checking_updates) else stringResource(R.string.check_updates_desc)
    val autoCheckUpdateTitle = stringResource(R.string.auto_check_updates)
    val autoCheckUpdateDesc = stringResource(R.string.auto_check_updates_desc)

    val context = LocalContext.current

    val rootModeTitle = stringResource(R.string.settings_root_mode)
    val rootModeDesc = if (isRootMode) stringResource(R.string.settings_root_mode_desc_on) else stringResource(R.string.settings_root_mode_desc_off)

    val exportLocationTitle = stringResource(R.string.settings_export_location)
    val exportLocationDesc = if (exportPath.isNotEmpty()) exportPath else stringResource(R.string.settings_export_location_not_set)

    val openSourceLicensesTitle = stringResource(R.string.settings_open_source_licenses)
    val openSourceLicensesDesc = stringResource(R.string.settings_open_source_licenses_desc)

    val isCheckingUpdates = updateStatus is UpdateStatus.Checking
    val settingsSections = remember(currentThemeDisplay, currentColorPalette, currentLanguageDisplay, currentFreqUnit, isAutoSave, isAmoledMode, isDimBrightnessDuringStress, themeTitle, updateChannel, isAutoCheckUpdate, isCheckingUpdates, isRootMode, rootModeDesc, amoledDesc, dimBrightnessTitle, exportLocationDesc) {
        listOf(
            SettingsSection(
                id = "appearance",
                title = headerAppearance,
                items = listOf(
                    SettingItem.Clickable(SettingId.THEME, Icons.Rounded.DarkMode, themeTitle, themeDesc, currentThemeDisplay),
                    SettingItem.Toggle(SettingId.AMOLED, Icons.Rounded.Contrast, amoledTitle, amoledDesc, isAmoledMode),
                    SettingItem.Clickable(SettingId.PALETTE, Icons.Rounded.Palette, paletteTitle, paletteDesc, currentColorPalette)
                )
            ),
            SettingsSection(
                id = "localization",
                title = headerLocalization,
                items = listOf(
                    SettingItem.Clickable(SettingId.LANGUAGE, Icons.Rounded.Translate, langTitle, langDesc, currentLanguageDisplay),
                    SettingItem.Clickable(SettingId.FREQ_UNIT, Icons.Rounded.Speed, freqTitle, freqDesc, currentFreqUnit)
                )
            ),
            SettingsSection(
                id = "behavior",
                title = headerBehavior,
                items = listOf(
                    SettingItem.Toggle(SettingId.AUTO_SAVE, Icons.Rounded.Save, autoSaveTitle, autoSaveDesc, isAutoSave),
                    SettingItem.Toggle(SettingId.DIM_BRIGHTNESS, Icons.Rounded.Brightness6, dimBrightnessTitle, dimBrightnessDesc, isDimBrightnessDuringStress),
                    SettingItem.Clickable(SettingId.EXPORT_LOCATION, Icons.Rounded.Save, exportLocationTitle, exportLocationDesc, ""),
                    SettingItem.Toggle(SettingId.ROOT_MODE, Icons.Rounded.Security, rootModeTitle, rootModeDesc, isRootMode)
                )
            ),
            SettingsSection(
                id = "about",
                title = headerAbout,
                items = listOf(
                    SettingItem.Clickable(SettingId.UPDATE_CHANNEL, Icons.Rounded.SystemUpdate, channelTitle, channelDesc, if (updateChannel == "prerelease") channelPrerelease else channelStable),
                    SettingItem.Toggle(SettingId.AUTO_CHECK_UPDATE, Icons.Rounded.SystemUpdate, autoCheckUpdateTitle, autoCheckUpdateDesc, isAutoCheckUpdate),
                    SettingItem.Clickable(SettingId.CHECK_UPDATES, Icons.Rounded.SystemUpdate, checkUpdatesTitle, checkUpdatesDesc, ""),
                    SettingItem.Clickable(SettingId.HELP, Icons.Rounded.Info, helpTitle, versionTitle, ""),
                    SettingItem.Clickable(SettingId.LICENSES, Icons.Rounded.Code, openSourceLicensesTitle, openSourceLicensesDesc, "")
                )
            )
        )
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp)
        ) {
            item(key = "screen_title", contentType = "screen_title") {
                Text(
                    text = stringResource(R.string.settings),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
            items(
                items = settingsSections,
                key = { it.id },
                contentType = { "section_card" }
            ) { section ->
                SettingsSectionHeader(title = section.title)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        section.items.forEachIndexed { idx, item ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 68.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                            }
                            when (item) {
                                is SettingItem.Clickable -> {
                                    SettingsClickableItem(
                                        icon = item.icon,
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        currentValue = item.currentValue,
                                        onClick = {
                                            when (item.id) {
                                                SettingId.THEME -> onThemeClick()
                                                SettingId.PALETTE -> onColorPaletteClick()
                                                SettingId.LANGUAGE -> onLanguageClick()
                                                SettingId.FREQ_UNIT -> onFreqUnitClick()
                                                SettingId.HELP -> onHelpClick()
                                                SettingId.UPDATE_CHANNEL -> onUpdateChannelChange(if (updateChannel == "stable") "prerelease" else "stable")
                                                SettingId.CHECK_UPDATES -> onCheckForUpdates()
                                                SettingId.EXPORT_LOCATION -> onSetExportLocation()
                                                SettingId.LICENSES -> onOpenSourceLicensesClick()
                                                else -> Unit
                                            }
                                        }
                                    )
                                }
                                is SettingItem.Toggle -> {
                                    SettingsToggleItem(
                                        icon = item.icon,
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        isChecked = item.isChecked,
                                        onToggle = {
                                            when (item.id) {
                                                SettingId.AMOLED -> onAmoledModeToggle()
                                                SettingId.AUTO_SAVE -> onAutoSaveToggle()
                                                SettingId.AUTO_CHECK_UPDATE -> onAutoCheckUpdateToggle()
                                                SettingId.DIM_BRIGHTNESS -> onDimBrightnessDuringStressToggle()
                                                SettingId.ROOT_MODE -> onRootModeToggle()
                                                else -> Unit
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }


    // Update Dialog Handling
    if (updateStatus is UpdateStatus.Available) {
        val release = updateStatus.release
        val scrollState = androidx.compose.foundation.rememberScrollState()
        
        Dialog(onDismissRequest = { onClearUpdateStatus() }) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 600.dp) // Limit height
            ) {
                Column(
                    modifier = Modifier.padding(24.dp)
                ) {
                    // Header
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.update_available_title, release.tagName),
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    
                    // Markdown Content
                    Box(modifier = Modifier.weight(1f).padding(vertical = 16.dp)) {
                         Column(modifier = Modifier.verticalScroll(scrollState)) {
                             MarkdownText(
                                 markdown = release.body,
                                 style = MaterialTheme.typography.bodyMedium
                             )
                         }
                    }
                    
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Actions
                    Row(
                         modifier = Modifier
                             .fillMaxWidth()
                             .padding(top = 16.dp),
                         horizontalArrangement = Arrangement.End,
                         verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onClearUpdateStatus() }
                        ) {
                            Text(stringResource(R.string.btn_later))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onClearUpdateStatus()
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl))
                                context.startActivity(intent)
                            }
                        ) {
                            Text(stringResource(R.string.btn_download))
                        }
                    }
                }
            }
        }
    }

    // Error Snackbar/Toast Handling
    if (updateStatus is UpdateStatus.Error) {
        val msg = updateStatus.message
        val toastMsg = stringResource(R.string.toast_update_error, msg)
        LaunchedEffect(msg) {
            android.widget.Toast.makeText(context, toastMsg, android.widget.Toast.LENGTH_LONG).show()
            onClearUpdateStatus()
        }
    }

    if (updateStatus is UpdateStatus.NoUpdate) {
        val toastMsg = stringResource(R.string.toast_no_updates)
        LaunchedEffect(updateStatus) { // Key on UpdateStatus
            android.widget.Toast.makeText(context, toastMsg, android.widget.Toast.LENGTH_SHORT).show()
            onClearUpdateStatus()
        }
    }
}

@Composable
private fun SettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)
    )
}

@Composable
fun SettingsClickableItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    currentValue: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        color = androidx.compose.ui.graphics.Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (currentValue.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = currentValue,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun SettingsToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isChecked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onToggle,
        modifier = modifier.fillMaxWidth(),
        color = androidx.compose.ui.graphics.Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = isChecked,
                onCheckedChange = { onToggle() }
            )
        }
    }
}
