package com.ivy.widget.budget

import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvySpacing
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.layout.*
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.ivy.design.system.ivyDarkColorScheme
import com.ivy.design.system.ivyLightColorScheme
import com.ivy.domain.AppStarter
import com.ivy.ui.money.formatDecimalMoney
import com.ivy.widget.balance.R
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface BudgetWidgetEntryPoint {
    fun budgetWidgetRepository(): BudgetWidgetRepository
    fun appStarter(): AppStarter
}

internal fun budgetWidgetDependencies(context: Context): BudgetWidgetEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, BudgetWidgetEntryPoint::class.java)

class BudgetWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BudgetWidget()

    companion object {
        suspend fun refreshAll(context: Context) {
            val manager = GlanceAppWidgetManager(context)
            val widget = BudgetWidget()
            manager.getGlanceIds(BudgetWidget::class.java).forEach { id ->
                updateAppWidgetState(context, id) { prefs ->
                    prefs[BudgetWidgetSettings.refreshKey] = System.nanoTime()
                }
                widget.update(context, id)
            }
        }
    }
}

class BudgetWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dependencies = budgetWidgetDependencies(context)
        val repository = dependencies.budgetWidgetRepository()
        val configIntent = BudgetWidgetConfigurationActivity.intent(context, GlanceAppWidgetManager(context).getAppWidgetId(id))
        val openWallet = dependencies.appStarter().getRootIntent()
        provideContent {
            val prefs = currentState<Preferences>()
            val settings = BudgetWidgetSettings.from(prefs)
            val revision = prefs[BudgetWidgetSettings.refreshKey]
            val hidden = repository.isHidden()
            var data by remember(settings.budgetId, hidden) {
                mutableStateOf<BudgetWidgetData>(if (hidden) BudgetWidgetData.Hidden else BudgetWidgetData.Loading)
            }
            LaunchedEffect(settings.budgetId, revision, hidden) {
                data = try {
                    repository.read(settings.budgetId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    BudgetWidgetData.Unavailable
                }
            }
            BudgetWidgetContent(settings, if (hidden) BudgetWidgetData.Hidden else data, configIntent, openWallet)
        }
    }
}

@Composable
private fun BudgetWidgetContent(
    settings: BudgetWidgetSettings,
    data: BudgetWidgetData,
    configure: Intent,
    openWallet: Intent,
) {
    val context = LocalContext.current
    val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val colors = when (settings.theme) {
        BudgetWidgetTheme.SYSTEM -> if (Build.VERSION.SDK_INT >= 31) {
            if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else if (systemDark) ivyDarkColorScheme(false) else ivyLightColorScheme()
        BudgetWidgetTheme.LIGHT -> ivyLightColorScheme()
        BudgetWidgetTheme.DARK -> ivyDarkColorScheme(false)
        BudgetWidgetTheme.AMOLED -> ivyDarkColorScheme(true)
    }
    val surface = if (settings.theme == BudgetWidgetTheme.AMOLED) colors.background else colors.surface
    val foreground = ColorProvider(colors.onSurface)
    val size = LocalSize.current
    val compact = size.height < 110.dp
    val tall = size.height >= 170.dp
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground()
            .background(surface.copy(alpha = 1f - settings.transparency / 100f))
            .cornerRadius(R.dimen.budget_widget_corner_radius)
            .padding(horizontal = JvySpacing.ActionInset, vertical = if (compact) JvySpacing.Tight else JvySpacing.Related),
        verticalAlignment = Alignment.Top,
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = (data as? BudgetWidgetData.Summary)?.name ?: context.getString(R.string.budget_widget_name),
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = foreground, fontSize = JvyTypography.Supporting.fontSize, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Box(
                GlanceModifier.size(JvySpacing.TouchTarget).clickable(actionStartActivity(configure)),
                contentAlignment = Alignment.Center,
            ) {
                Image(ImageProvider(R.drawable.budget_widget_settings),
                    context.getString(R.string.budget_widget_configure),
                    modifier = GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(foreground))
            }
        }
        if (data is BudgetWidgetData.Summary) {
            Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(openWallet))) {
                Text(context.getString(if (data.remaining.signum() < 0) R.string.budget_widget_over else R.string.budget_widget_left),
                    style = TextStyle(color = foreground, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
                Text(formatDecimalMoney(data.remaining.abs(), data.currency),
                    style = TextStyle(color = foreground,
                        fontSize = when {
                            tall -> JvyTypography.AmountLarge.fontSize
                            compact -> JvyTypography.AmountSmall.fontSize
                            else -> JvyTypography.Amount.fontSize
                        },
                        fontWeight = FontWeight.Bold), maxLines = 2)
                if (!compact && data.budgetAmount.signum() > 0) {
                    val fraction = data.spent.divide(data.budgetAmount, 4, java.math.RoundingMode.HALF_UP)
                        .toFloat().coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = fraction,
                        modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp),
                        color = ColorProvider(if (data.remaining.signum() < 0) colors.error else colors.secondary),
                        backgroundColor = ColorProvider(colors.outlineVariant),
                    )
                    if (tall) {
                        Row(GlanceModifier.fillMaxWidth().padding(top = JvySpacing.Tight)) {
                            Text(
                                formatDecimalMoney(data.spent, data.currency),
                                modifier = GlanceModifier.defaultWeight(),
                                style = TextStyle(color = foreground, fontSize = JvyTypography.Label.fontSize),
                                maxLines = 1,
                            )
                            Text(
                                formatDecimalMoney(data.budgetAmount, data.currency),
                                style = TextStyle(color = foreground, fontSize = JvyTypography.Label.fontSize),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        } else {
            val message = when (data) {
                BudgetWidgetData.Hidden -> R.string.budget_widget_hidden
                BudgetWidgetData.NoBudget -> R.string.budget_widget_choose
                BudgetWidgetData.Unavailable -> R.string.budget_widget_unavailable
                else -> R.string.budget_widget_loading
            }
            Text(context.getString(message),
                modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity(
                    if (data == BudgetWidgetData.NoBudget) configure else openWallet
                )),
                style = TextStyle(color = foreground, fontSize = JvyTypography.Supporting.fontSize), maxLines = 2)
        }
    }
}
