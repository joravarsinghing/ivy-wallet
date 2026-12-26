package com.ivy.widget.budget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import com.ivy.design.system.*
import com.ivy.widget.balance.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class BudgetWidgetConfigurationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider
        if (provider != ComponentName(this, BudgetWidgetReceiver::class.java)) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val repository = budgetWidgetDependencies(this).budgetWidgetRepository()
        val glanceId = GlanceAppWidgetManager(this).getGlanceIdBy(id)
        setContent {
            IvyMaterial3Theme(isTrueBlack = false) {
                val scope = rememberCoroutineScope()
                var loaded by remember { mutableStateOf(false) }
                var choices by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
                var budgetId by rememberSaveable { mutableStateOf<String?>(null) }
                var themeName by rememberSaveable { mutableStateOf(BudgetWidgetTheme.SYSTEM.name) }
                var transparency by rememberSaveable { mutableIntStateOf(0) }
                var draftInitialized by rememberSaveable { mutableStateOf(false) }
                var saving by remember { mutableStateOf(false) }
                var failed by remember { mutableStateOf(false) }
                LaunchedEffect(glanceId) {
                    try {
                        choices = repository.choices()
                        if (!draftInitialized) {
                            val prefs = getAppWidgetState(this@BudgetWidgetConfigurationActivity,
                                androidx.glance.state.PreferencesGlanceStateDefinition, glanceId)
                            val settings = BudgetWidgetSettings.from(prefs)
                            budgetId = settings.budgetId ?: choices.singleOrNull()?.first
                            themeName = settings.theme.name
                            transparency = settings.transparency
                            draftInitialized = true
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
                    title = stringResource(R.string.budget_widget_configure), onBack = ::finish,
                    backEnabled = !saving,
                    footer = {
                        if (loaded && choices.isNotEmpty()) {
                            JvyPrimaryAction(
                                stringResource(com.ivy.ui.R.string.save),
                                onClick = {
                                    saving = true
                                    failed = false
                                    scope.launch {
                                        try {
                                            val selected = checkNotNull(budgetId)
                                            check(repository.choices().any { it.first == selected })
                                            updateAppWidgetState(this@BudgetWidgetConfigurationActivity, glanceId) {
                                                it[BudgetWidgetSettings.budgetKey] = selected
                                                it[BudgetWidgetSettings.themeKey] = themeName
                                                it[BudgetWidgetSettings.transparencyKey] = transparency
                                            }
                                            BudgetWidget().update(this@BudgetWidgetConfigurationActivity, glanceId)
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
                                enabled = !saving && choices.any { it.first == budgetId },
                            )
                        }
                    },
                ) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(JvySpacing.PageGutter), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                        if (!loaded) CircularProgressIndicator()
                        else if (failed && choices.isEmpty()) {
                            Text(stringResource(R.string.budget_widget_unavailable), color = MaterialTheme.colorScheme.error)
                        } else if (choices.isEmpty()) {
                            Text(stringResource(if (repository.isHidden()) R.string.budget_widget_privacy_note else R.string.budget_widget_empty))
                            JvyTextButton({ budgetWidgetDependencies(this@BudgetWidgetConfigurationActivity).appStarter().defaultStart() }) {
                                Text(stringResource(R.string.budget_widget_open))
                            }
                        } else {
                            Text(stringResource(R.string.budget_widget_period_note), style = JvyTypography.Supporting)
                            choices.forEach { (value, name) ->
                                BudgetWidgetOption(name, budgetId == value, !saving) { budgetId = value }
                            }
                            HorizontalDivider()
                            Text(stringResource(R.string.budget_widget_theme), style = JvyTypography.SectionTitle)
                            BudgetWidgetTheme.entries.forEach { theme ->
                                val label = stringResource(when (theme) {
                                    BudgetWidgetTheme.SYSTEM -> R.string.budget_widget_system
                                    BudgetWidgetTheme.LIGHT -> R.string.budget_widget_light
                                    BudgetWidgetTheme.DARK -> R.string.budget_widget_dark
                                    BudgetWidgetTheme.AMOLED -> R.string.budget_widget_amoled
                                })
                                BudgetWidgetOption(label, themeName == theme.name, !saving) { themeName = theme.name }
                            }
                            Text(stringResource(R.string.budget_widget_transparency, transparency), style = JvyTypography.SectionTitle)
                            Slider(value = transparency.toFloat(), onValueChange = { transparency = it.roundToInt() },
                                valueRange = 0f..BudgetWidgetSettings.MAX_TRANSPARENCY.toFloat(), steps = 19, enabled = !saving)
                            Text(stringResource(R.string.budget_widget_privacy_note), style = JvyTypography.Supporting)
                        }
                        if (failed && choices.isNotEmpty()) Text(stringResource(R.string.budget_widget_save_error), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    companion object {
        internal fun intent(context: Context, id: Int) =
            Intent(context, BudgetWidgetConfigurationActivity::class.java)
                .setData(Uri.fromParts("jvy-budget-widget", id.toString(), null))
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    }
}

@Composable
private fun BudgetWidgetOption(label: String, selected: Boolean, enabled: Boolean, choose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = JvySpacing.TouchTarget)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = choose),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
