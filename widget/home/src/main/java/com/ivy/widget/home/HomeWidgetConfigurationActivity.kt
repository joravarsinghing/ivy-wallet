package com.ivy.widget.home

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.core.view.WindowCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.ivy.design.system.IvyMaterial3Theme
import com.ivy.design.system.JvyPrimaryAction
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvySubsectionScaffold
import com.ivy.design.system.JvyTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class HomeWidgetConfigurationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val providerName = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className
        val defaultCard = HomeWidgetProviderDefaults.defaultCard(providerName)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val glanceId = GlanceAppWidgetManager(this).getGlanceIdBy(id)
        setContent {
            IvyMaterial3Theme(isTrueBlack = false) {
                val scope = rememberCoroutineScope()
                val context = LocalContext.current
                var loaded by remember { mutableStateOf(false) }
                var cardOptions by remember { mutableStateOf(HomeWidgetCardId.entries.toList()) }
                var card by rememberSaveable { mutableStateOf(defaultCard) }
                var layout by rememberSaveable { mutableStateOf(HomeWidgetLayout.AUTO) }
                var range by rememberSaveable { mutableStateOf(HomeWidgetRange.MONTH) }
                var theme by rememberSaveable { mutableStateOf(HomeWidgetTheme.SYSTEM) }
                var transparency by rememberSaveable { mutableIntStateOf(0) }
                var saving by remember { mutableStateOf(false) }
                var failed by remember { mutableStateOf(false) }
                var initialized by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(glanceId) {
                    try {
                        if (!initialized) {
                            val dataStore = homeWidgetDependencies(this@HomeWidgetConfigurationActivity).ivyDataStore()
                            val order = HomeWidgetSharedPreferences.order(dataStore)
                            cardOptions = (order.mapNotNull { id ->
                                HomeWidgetCardId.entries.firstOrNull { it.stableId == id }
                            } + HomeWidgetCatalog.defaultOrder + HomeWidgetCardId.entries).distinct()
                            val prefs = getAppWidgetState(
                                this@HomeWidgetConfigurationActivity,
                                PreferencesGlanceStateDefinition,
                                glanceId,
                            )
                            val settings = HomeWidgetSettings.from(prefs)
                            card = settings.cardId ?: defaultCard
                            layout = settings.layout
                            range = settings.range
                            theme = settings.theme
                            transparency = settings.transparency
                            initialized = true
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        loaded = true
                    }
                }

                JvySubsectionScaffold(
                    title = stringResource(R.string.home_widget_config_title),
                    onBack = ::finish,
                    backEnabled = !saving,
                    footer = {
                        if (loaded) {
                            JvyPrimaryAction(
                                stringResource(R.string.home_widget_autosave),
                                onClick = {
                                    saving = true
                                    failed = false
                                    scope.launch {
                                        try {
                                            updateAppWidgetState(context, glanceId) { prefs ->
                                                prefs[HomeWidgetSettings.cardKey] = card.stableId
                                                prefs[HomeWidgetSettings.layoutKey] = layout.name
                                                prefs[HomeWidgetSettings.rangeKey] = range.name
                                                prefs[HomeWidgetSettings.themeKey] = theme.name
                                                prefs[HomeWidgetSettings.transparencyKey] = transparency
                                                prefs[HomeWidgetSettings.refreshKey] = System.nanoTime()
                                            }
                                            JvyHomeWidget(card).update(context, glanceId)
                                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                                            finish()
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            failed = true
                                        } finally {
                                            saving = false
                                        }
                                    }
                                },
                                enabled = !saving,
                            )
                        }
                    },
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(JvySpacing.PageGutter),
                        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                    ) {
                        if (!loaded) CircularProgressIndicator()
                        else {
                            SectionLabel(stringResource(R.string.home_widget_config_card))
                            cardOptions.forEach { option ->
                                ChoiceRow(option.title, card == option, !saving) { card = option }
                            }
                            SectionLabel(stringResource(R.string.home_widget_config_layout))
                            HomeWidgetLayout.entries.forEach { option ->
                                ChoiceRow(option.label, layout == option, !saving) { layout = option }
                            }
                            SectionLabel(stringResource(R.string.home_widget_config_range))
                            HomeWidgetRange.entries.forEach { option ->
                                ChoiceRow(option.label, range == option, !saving) { range = option }
                            }
                            SectionLabel(stringResource(R.string.home_widget_config_theme))
                            HomeWidgetTheme.entries.forEach { option ->
                                val label = stringResource(
                                    when (option) {
                                        HomeWidgetTheme.SYSTEM -> R.string.home_widget_theme_system
                                        HomeWidgetTheme.LIGHT -> R.string.home_widget_theme_light
                                        HomeWidgetTheme.DARK -> R.string.home_widget_theme_dark
                                        HomeWidgetTheme.AMOLED -> R.string.home_widget_theme_amoled
                                    },
                                )
                                ChoiceRow(label, theme == option, !saving) { theme = option }
                            }
                            Text(
                                stringResource(R.string.home_widget_config_transparency, transparency),
                                style = JvyTypography.SectionTitle,
                            )
                            Slider(
                                value = transparency.toFloat(),
                                onValueChange = { transparency = it.roundToInt() },
                                valueRange = 0f..HomeWidgetSettings.MAX_TRANSPARENCY.toFloat(),
                                steps = 19,
                                enabled = !saving,
                            )
                            Text(
                                stringResource(R.string.home_widget_config_sync_note),
                                style = JvyTypography.Supporting,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (failed) Text(
                                stringResource(R.string.home_widget_config_save_error),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        internal fun intent(context: Context, id: Int): Intent =
            Intent(context, HomeWidgetConfigurationActivity::class.java)
                .setData(Uri.fromParts("jvy-home-widget", id.toString(), null))
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = JvyTypography.SectionTitle, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, enabled: Boolean, choose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = JvySpacing.TouchTarget)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = choose),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
