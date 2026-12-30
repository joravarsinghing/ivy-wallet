package com.ivy.settings

import androidx.compose.material3.MaterialTheme
import com.ivy.design.system.JvySpacing
import com.ivy.ui.R as HelpStrings
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ivy.base.legacy.Theme
import com.ivy.design.system.JvySwitch
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyTypography
import com.ivy.design.l1_buildingBlocks.IconScale
import com.ivy.design.l1_buildingBlocks.IvyIconScaled
import com.ivy.legacy.Constants
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.rootScreen
import com.ivy.navigation.ExchangeRatesScreen
import com.ivy.navigation.FeaturesScreen
import com.ivy.navigation.WalletDataScreen
import com.ivy.navigation.Navigation
import com.ivy.navigation.ReleasesScreen
import com.ivy.navigation.navigation
import com.ivy.navigation.screenScopedViewModel
import com.ivy.ui.R
import com.ivy.wallet.domain.data.IvyCurrency
import com.ivy.wallet.ui.theme.components.IvyToolbar
import com.ivy.wallet.ui.theme.modal.ChooseStartDateOfMonthModal
import com.ivy.wallet.ui.theme.modal.CurrencyModal
import com.ivy.wallet.ui.theme.modal.DeleteModal
import com.ivy.wallet.ui.theme.modal.NameModal
import com.ivy.wallet.ui.theme.modal.ProgressModal
import java.util.Locale

@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.SettingsScreen() {
    val viewModel: SettingsViewModel = screenScopedViewModel()
    val uiState = viewModel.uiState()
    val rootScreen = rootScreen()
    uiState.currencyError?.let { message ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.onEvent(SettingsEvent.DismissCurrencyError) },
            text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { com.ivy.design.system.JvyTextButton({ viewModel.onEvent(SettingsEvent.DismissCurrencyError) }) {
                Text(stringResource(android.R.string.ok))
            } },
        )
    }

    UI(
        rootActivity = rootScreen,
        currencyCode = uiState.currencyCode,
        theme = uiState.currentTheme,
        onSetAccent = viewModel::setAccentColor,
        onSwitchTheme = {
            viewModel.onEvent(SettingsEvent.SwitchTheme)
        },
        lockApp = uiState.lockApp,
        showNotifications = uiState.showNotifications,
        hideCurrentBalance = uiState.hideCurrentBalance,
        hideIncome = uiState.hideIncome,
        progressState = uiState.progressState,
        treatTransfersAsIncomeExpense = uiState.treatTransfersAsIncomeExpense,
        nameLocalAccount = uiState.name,
        startDateOfMonth = uiState.startDateOfMonth.toInt(),
        languageOptionVisible = uiState.languageOptionVisible,
        onSetCurrency = {
            viewModel.onEvent(SettingsEvent.SetCurrency(it))
        },
        onSetName = {
            viewModel.onEvent(SettingsEvent.SetName(it))
        },
        onSetLockApp = {
            viewModel.onEvent(SettingsEvent.SetLockApp(it))
        },
        onSetShowNotifications = {
            viewModel.onEvent(SettingsEvent.SetShowNotifications(it))
        },
        onSetHideCurrentBalance = {
            viewModel.onEvent(SettingsEvent.SetHideCurrentBalance(it))
        },
        onSetHideIncome = {
            viewModel.onEvent(SettingsEvent.SetHideIncome(it))
        },
        onSetStartDateOfMonth = {
            viewModel.onEvent(SettingsEvent.SetStartDateOfMonth(it))
        },
        onSetTreatTransfersAsIncExp = {
            viewModel.onEvent(SettingsEvent.SetTransfersAsIncomeExpense(it))
        },
        onDeleteAllUserData = {
            viewModel.onEvent(SettingsEvent.DeleteAllUserData)
        },
        onDeleteCloudUserData = {
            viewModel.onEvent(SettingsEvent.DeleteCloudUserData)
        },
        onSwitchLanguage = {
            viewModel.onEvent(SettingsEvent.SwitchLanguage)
        }
    )
}

@ExperimentalFoundationApi
@Composable
@Suppress("LongMethod")
private fun BoxWithConstraintsScope.UI(
    rootActivity: com.ivy.domain.RootScreen,
    currencyCode: String,
    theme: Theme,
    onSwitchTheme: () -> Unit,
    lockApp: Boolean,
    nameLocalAccount: String?,
    languageOptionVisible: Boolean,
    onSetCurrency: (String) -> Unit,
    startDateOfMonth: Int = 1,
    showNotifications: Boolean = true,
    hideCurrentBalance: Boolean = false,
    hideIncome: Boolean = false,
    progressState: Boolean = false,
    treatTransfersAsIncomeExpense: Boolean = false,
    onSetName: (String) -> Unit = {},
    onSetLockApp: (Boolean) -> Unit = {},
    onSetShowNotifications: (Boolean) -> Unit = {},
    onSetTreatTransfersAsIncExp: (Boolean) -> Unit = {},
    onSetHideCurrentBalance: (Boolean) -> Unit = {},
    onSetHideIncome: (Boolean) -> Unit = {},
    onSetStartDateOfMonth: (Int) -> Unit = {},
    onDeleteAllUserData: () -> Unit = {},
    onDeleteCloudUserData: () -> Unit = {},
    onSwitchLanguage: () -> Unit = {},
    onSetAccent: (String?) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    var currencyModalVisible by remember { mutableStateOf(false) }
    var nameModalVisible by remember { mutableStateOf(false) }
    var chooseStartDateOfMonthVisible by remember { mutableStateOf(false) }
    var deleteCloudDataModalVisible by remember { mutableStateOf(false) }
    var deleteAllDataModalVisible by remember { mutableStateOf(false) }
    var deleteAllDataModalFinalVisible by remember { mutableStateOf(false) }
    val nav = navigation()
    val showSummarySideBySide = maxWidth >= 320.dp && LocalDensity.current.fontScale <= 1.3f

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_lazy_column")
    ) {
        stickyHeader {
            com.ivy.design.system.JvyScreenHeader(stringResource(R.string.settings),
                onBack = { nav.onBackPressed() },
            ) {
                Text(
                    modifier = Modifier.clickable {
                        nav.navigateTo(ReleasesScreen)
                    },
                    text = "${rootActivity.buildVersionName} (${rootActivity.buildVersionCode})",
                    style = JvyTypography.Label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

            }
            // onboarding toolbar include paddingBottom 16.dp
        }

        item {
            val accountName = nameLocalAccount?.takeIf(String::isNotBlank) ?: stringResource(R.string.anonymous)
            val currencyCard: @Composable (Modifier) -> Unit = { modifier ->
                SettingsSummaryCard(stringResource(R.string.set_currency), currencyCode, modifier) {
                    currencyModalVisible = true
                }
            }
            val profileCard: @Composable (Modifier) -> Unit = { modifier ->
                SettingsSummaryCard(stringResource(R.string.account_uppercase), accountName, modifier.testTag("settings_profile_card"),
                    valueModifier = Modifier.testTag("local_account_name")) { nameModalVisible = true }
            }
            val padding = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter, vertical = JvySpacing.Related)
            if (showSummarySideBySide) {
                Row(padding, horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    currencyCard(Modifier.weight(1f))
                    profileCard(Modifier.weight(1f))
                }
            } else {
                Column(padding, verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    currencyCard(Modifier.fillMaxWidth())
                    profileCard(Modifier.fillMaxWidth())
                }
            }
        }

        item {
            Spacer(Modifier.height(JvySpacing.Related))
            SettingsDefaultButton(
                icon = R.drawable.ic_jvy_export,
                text = stringResource(com.ivy.settings.R.string.wallet_data_title),
                description = stringResource(com.ivy.settings.R.string.wallet_data_summary),
            ) { nav.navigateTo(WalletDataScreen()) }
        }

        item {
            SettingsSectionDivider(text = stringResource(R.string.app_settings))

            Spacer(Modifier.height(JvySpacing.Group))

            AppThemeButton(
                icon = when (theme) {
                    Theme.LIGHT -> R.drawable.home_more_menu_light_mode
                    Theme.DARK -> R.drawable.home_more_menu_dark_mode
                    Theme.AMOLED_DARK -> R.drawable.home_more_menu_amoled_dark_mode
                    Theme.AUTO -> R.drawable.home_more_menu_auto_mode
                },
                label = when (theme) {
                    Theme.LIGHT -> stringResource(R.string.light_mode)
                    Theme.DARK -> stringResource(R.string.dark_mode)
                    Theme.AMOLED_DARK -> stringResource(R.string.amoled_mode)
                    Theme.AUTO -> stringResource(R.string.auto_mode)
                }
            ) {
                onSwitchTheme()
            }

            Spacer(Modifier.height(JvySpacing.Related))

            AccentColorSetting(onSetAccent)

            Spacer(Modifier.height(JvySpacing.Related))

            val nav = navigation()
//            SettingsDefaultButton(
//                icon = R.drawable.ic_custom_atom_m,
//                text = "Features"
//            ) {
//                nav.navigateTo(FeaturesScreen)
//            }
//
//            Spacer(Modifier.height(JvySpacing.Related))

            if (languageOptionVisible) {
                SettingsDefaultButton(
                    icon = R.drawable.ic_vue_location_global,
                    iconPadding = 6.dp,
                    text = stringResource(R.string.language),
                    description = Locale.getDefault().displayName
                ) {
                    onSwitchLanguage()
                }

                Spacer(Modifier.height(JvySpacing.Related))
            }

            SettingsDefaultButton(
                icon = R.drawable.ic_currency,
                text = stringResource(R.string.exchange_rates),
            ) {
                nav.navigateTo(ExchangeRatesScreen)
            }

            Spacer(Modifier.height(JvySpacing.Related))

            SettingsDefaultButton(
                text = "Security & screen capture",
                icon = R.drawable.ic_custom_fingerprint_m,
            ) { nav.navigateTo(com.ivy.navigation.SecurityScreen) }

            Spacer(Modifier.height(JvySpacing.Related))

            AppSwitch(
                lockApp = showNotifications,
                onSetLockApp = onSetShowNotifications,
                text = stringResource(R.string.show_notifications),
                icon = R.drawable.jvy_wallet_notification_white
            )

            Spacer(Modifier.height(JvySpacing.Related))

            AppSwitch(
                lockApp = hideCurrentBalance,
                onSetLockApp = onSetHideCurrentBalance,
                text = stringResource(R.string.hide_balance),
                description = stringResource(R.string.hide_balance_description),
                icon = R.drawable.ic_hide_m
            )

            Spacer(Modifier.height(JvySpacing.Related))

            AppSwitch(
                lockApp = hideIncome,
                onSetLockApp = onSetHideIncome,
                text = stringResource(R.string.hide_income),
                description = stringResource(R.string.hide_income_description),
                icon = R.drawable.ic_hide_m
            )

            Spacer(Modifier.height(JvySpacing.Related))

            AppSwitch(
                lockApp = treatTransfersAsIncomeExpense,
                onSetLockApp = onSetTreatTransfersAsIncExp,
                text = stringResource(R.string.transfers_as_income_expense),
                description = stringResource(R.string.transfers_as_income_expense_description),
                icon = R.drawable.ic_custom_transfer_m
            )

            Spacer(Modifier.height(JvySpacing.Related))

            StartDateOfMonth(
                startDateOfMonth = startDateOfMonth
            ) {
                chooseStartDateOfMonthVisible = true
            }

            Spacer(Modifier.height(JvySpacing.Related))

            CustomFeatures(
                onClick = { nav.navigateTo(FeaturesScreen) }
            )
        }

//        item {
//            SettingsSectionDivider(text = stringResource(R.string.experimental))
//
//            Spacer(Modifier.height(JvySpacing.Group))
//
//            val nav = navigation()
//            SettingsDefaultButton(
//                icon = R.drawable.ic_custom_atom_m,
//                text = stringResource(R.string.experimental_settings)
//            ) {
//                nav.navigateTo(ExperimentalScreen)
//            }
//        }

        item {
            SettingsSectionDivider(text = stringResource(R.string.jvy_wallet))

            Spacer(Modifier.height(JvySpacing.Group))

            SettingsDefaultButton(
                icon = R.drawable.ic_custom_star_m,
                text = stringResource(R.string.jvy_feedback_support),
            ) {
                rootActivity.openUrlInBrowser("https://github.com/joravarsinghing/ivy-wallet/issues")
            }

            Spacer(Modifier.height(JvySpacing.Related))

            SettingsDefaultButton(
                icon = R.drawable.ic_custom_family_m,
                text = stringResource(R.string.share_ivy_wallet),
            ) {
                rootActivity.shareIvyWallet()
            }

            Spacer(Modifier.height(JvySpacing.Related))

            SettingsDefaultButton(
                icon = R.drawable.github_logo,
                iconPadding = 10.dp,
                text = stringResource(R.string.jvy_wallet_open_source),
                description = "github.com/joravarsinghing"
            ) {
                rootActivity.openUrlInBrowser(url = Constants.URL_JVY_WALLET_REPO)
            }
        }

        item {
            SettingsSectionDivider(text = stringResource(R.string.connect_with_jvy))

            Spacer(Modifier.height(JvySpacing.Related))

            JvyLink(
                icon = R.drawable.ic_vue_location_global,
                text = stringResource(R.string.jvy_website),
                description = "joravarsinghing.github.io/portfolio"
            ) {
                rootActivity.openUrlInBrowser(Constants.URL_JVY_WEBSITE)
            }

            Spacer(Modifier.height(JvySpacing.Related))

            JvyLink(
                icon = R.drawable.ic_support,
                text = stringResource(R.string.jvy_linkedin),
                description = "linkedin.com/in/joravarsingh"
            ) {
                rootActivity.openUrlInBrowser(Constants.URL_JVY_LINKEDIN)
            }

            Spacer(Modifier.height(JvySpacing.Related))

            ReportBug()

            Spacer(Modifier.height(JvySpacing.Related))

            RequestFeature {
                rootActivity.openUrlInBrowser(Constants.URL_GITHUB_NEW_ISSUE)
            }

            Spacer(Modifier.height(JvySpacing.Related))

            Releases(nav = nav)

            Spacer(Modifier.height(JvySpacing.Related))

            TCAndPrivacyPolicy()
        }

        item {
            SettingsSectionDivider(
                text = stringResource(R.string.danger_zone),
                color = MaterialTheme.colorScheme.error
            )

            Spacer(Modifier.height(JvySpacing.Group))

            SettingsPrimaryButton(
                icon = R.drawable.ic_delete,
                text = stringResource(R.string.delete_all_user_data),
                containerColor = MaterialTheme.colorScheme.errorContainer,
                textColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                deleteAllDataModalVisible = true
            }
        }

        item {
            Spacer(modifier = Modifier.height(120.dp)) // last item spacer
        }
    }

    CurrencyModal(
        title = stringResource(R.string.set_currency),
        initialCurrency = IvyCurrency.fromCode(currencyCode),
        visible = currencyModalVisible,
        dismiss = { currencyModalVisible = false }
    ) {
        onSetCurrency(it)
    }

    NameModal(
        visible = nameModalVisible,
        name = nameLocalAccount ?: "",
        dismiss = { nameModalVisible = false }
    ) {
        onSetName(it)
    }

    ChooseStartDateOfMonthModal(
        visible = chooseStartDateOfMonthVisible,
        selectedStartDateOfMonth = startDateOfMonth,
        dismiss = { chooseStartDateOfMonthVisible = false }
    ) {
        onSetStartDateOfMonth(it)
    }

    DeleteModal(
        title = stringResource(R.string.delete_all_user_data_question),
        description = stringResource(HelpStrings.string.help_delete_review),
        visible = deleteAllDataModalVisible,
        dismiss = { deleteAllDataModalVisible = false },
        onDelete = {
            deleteAllDataModalVisible = false
            deleteAllDataModalFinalVisible = true
        }
    )

    DeleteModal(
        title = stringResource(
            R.string.confirm_all_userd_data_deletion,
            stringResource(R.string.all_of_your_data)
        ),
        description = stringResource(HelpStrings.string.help_delete_confirm),
        visible = deleteAllDataModalFinalVisible,
        dismiss = { deleteAllDataModalFinalVisible = false },
        onDelete = {
            onDeleteAllUserData()
        }
    )

    DeleteModal(
        title = stringResource(R.string.delete_all_cloud_data_question),
        description = stringResource(
            R.string.delete_all_user_cloud_data_warning,
            stringResource(R.string.your_account)
        ),
        visible = deleteCloudDataModalVisible,
        dismiss = { deleteCloudDataModalVisible = false },
        onDelete = {
            onDeleteCloudUserData()
            deleteCloudDataModalVisible = false
        }
    )

    ProgressModal(
        title = stringResource(R.string.exporting_data),
        description = stringResource(R.string.exporting_data_description),
        visible = progressState
    )
}

@Composable
private fun StartDateOfMonth(
    startDateOfMonth: Int,
    onClick: () -> Unit
) {
    SettingsButtonRow(
        onClick = onClick
    ) {
        Spacer(Modifier.width(12.dp))

        IvyIconScaled(
            icon = R.drawable.ic_custom_calendar_m,
            tint = MaterialTheme.colorScheme.onSurface,
            iconScale = IconScale.M,
            padding = 2.dp
        )

        Spacer(Modifier.width(8.dp))

        Text(
            modifier = Modifier.padding(vertical = JvySpacing.Group),
            text = stringResource(R.string.start_date_of_month),
            style = JvyTypography.StrongRow,
        )

        Spacer(Modifier.weight(1f))

        Text(
            text = startDateOfMonth.toString(),
            style = JvyTypography.AmountSmall,
        )

        Spacer(Modifier.width(32.dp))
    }
}

@Composable
private fun CustomFeatures(
    onClick: () -> Unit
) {
    SettingsButtonRow(
        onClick = onClick
    ) {
        Spacer(Modifier.width(12.dp))

        IvyIconScaled(
            icon = R.drawable.ic_custom_programming_m,
            tint = MaterialTheme.colorScheme.onSurface,
            iconScale = IconScale.M,
            padding = 0.dp
        )

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            modifier = Modifier.padding(vertical = JvySpacing.Group),
            text = stringResource(R.string.advanced_features),
            style = JvyTypography.StrongRow,
        )
    }
}

@Composable
private fun JvyLink(
    @DrawableRes icon: Int,
    text: String,
    description: String,
    onClick: () -> Unit
) {
    SettingsDefaultButton(
        icon = icon,
        text = text,
        description = description,
        iconPadding = if (icon == R.drawable.github_logo) 10.dp else 6.dp,
        onClick = onClick
    )
}

@Composable
private fun ReportBug() {
    val uriHandler = LocalUriHandler.current
    SettingsDefaultButton(
        icon = R.drawable.ic_vue_dev_arrow,
        text = stringResource(R.string.report_bug),
        iconPadding = 10.dp,
    ) {
        uriHandler.openUri(Constants.URL_GITHUB_NEW_ISSUE)
    }
}

@Composable
private fun RequestFeature(
    onClick: () -> Unit
) {
    SettingsDefaultButton(
        icon = R.drawable.ic_custom_programming_m,
        text = stringResource(R.string.request_a_feature),
    ) {
        onClick()
    }
}

@Composable
private fun Releases(nav: Navigation) {
    SettingsDefaultButton(
        icon = R.drawable.ic_vue_money_tag,
        text = stringResource(R.string.releases),
        iconPadding = 8.dp
    ) {
        nav.navigateTo(ReleasesScreen)
    }
}

@Composable
private fun AppThemeButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit
) {
    SettingsPrimaryButton(
        icon = icon,
        text = label,
        iconPadding = 6.dp,
        description = stringResource(R.string.tap_to_switch_theme),
        onClick = onClick
    )
}

@Composable
private fun AppSwitch(
    lockApp: Boolean,
    onSetLockApp: (Boolean) -> Unit,
    text: String,
    icon: Int,
    description: String = "",
) {
    SettingsButtonRow(
        onClick = null,
        toggleState = lockApp,
        onToggle = onSetLockApp,
    ) {
        Spacer(Modifier.width(12.dp))

        IvyIconScaled(
            icon = icon,
            tint = MaterialTheme.colorScheme.onSurface,
            iconScale = IconScale.M,
            padding = 0.dp
        )

        Spacer(Modifier.width(8.dp))

        Column(
            Modifier
                .weight(1f)
                .padding(vertical = JvySpacing.Tight).padding(end = JvySpacing.Related)
        ) {
            Text(
                text = text,
                style = JvyTypography.StrongRow,
            )
            if (description.isNotEmpty()) {
                Text(
                    modifier = Modifier.padding(end = JvySpacing.Related),
                    text = description,
                    style = com.ivy.design.system.JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Spacer(Modifier.weight(1f))

        JvySwitch(
            checked = lockApp,
            onCheckedChange = null,
            modifier = Modifier.clearAndSetSemantics {},
        )

        Spacer(Modifier.width(16.dp))
    }
}

@Composable
private fun SettingsSummaryCard(
    label: String,
    value: String,
    modifier: Modifier,
    valueModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(JvyShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = JvySpacing.TouchTarget)
            .padding(JvySpacing.ActionInset),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
    ) {
        Text(label, style = JvyTypography.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, valueModifier, style = JvyTypography.StrongRow)
    }
}

@Composable
private fun TCAndPrivacyPolicy() {
    com.ivy.design.system.JvyLegalLinks(Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter))
}

@Composable
private fun SettingsPrimaryButton(
    @DrawableRes icon: Int,
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    iconPadding: Dp = 0.dp,
    description: String? = null,
    onClick: () -> Unit
) {
    SettingsButtonRow(
        containerColor = containerColor,
        onClick = onClick
    ) {
        Spacer(Modifier.width(12.dp))

        IvyIconScaled(
            icon = icon,
            tint = textColor,
            iconScale = IconScale.M,
            padding = iconPadding
        )

        Spacer(Modifier.width(8.dp))

        Column(
            Modifier
                .weight(1f)
                .padding(vertical = JvySpacing.Tight).padding(end = JvySpacing.Related)
        ) {
            Text(
                text = text,
                style = JvyTypography.StrongRow,
                color = textColor,
            )
            if (!description.isNullOrEmpty()) {
                Text(
                    modifier = Modifier.padding(end = JvySpacing.Related),
                    text = description,
                    style = com.ivy.design.system.JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsButtonRow(
    onClick: (() -> Unit)?,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    toggleState: Boolean? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .padding(horizontal = JvySpacing.PageGutter)
            .fillMaxWidth()
            .clip(JvyShapes.Control)
            .background(containerColor)
            .then(
                if (toggleState != null && onToggle != null) {
                    Modifier.toggleable(value = toggleState, role = Role.Switch, onValueChange = onToggle)
                } else if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else Modifier
            )
            .heightIn(min = JvySpacing.TouchTarget),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}

@Composable
private fun AccountCardButton(
    @DrawableRes icon: Int,
    text: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(JvyShapes.Control)
            .background(MaterialTheme.colorScheme.surface)
            .clickable {
                onClick()
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(12.dp))

        IvyIconScaled(
            icon = icon,
            iconScale = IconScale.M
        )

        Spacer(Modifier.width(4.dp))

        Text(
            modifier = Modifier
                .padding(vertical = JvySpacing.Related),
            text = text,
            style = JvyTypography.StrongRow,
        )

        Spacer(Modifier.width(24.dp))
    }
}

@Composable
private fun CurrencyButton(
    currency: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.Group)
            .clip(JvyShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable {
                onClick()
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(12.dp))

        IvyIconScaled(
            icon = R.drawable.ic_currency,
            iconScale = IconScale.M,
            padding = 0.dp
        )

        Spacer(Modifier.width(8.dp))

        Text(
            modifier = Modifier.padding(vertical = JvySpacing.Group),
            text = stringResource(R.string.set_currency),
            style = JvyTypography.StrongRow,
        )

        Spacer(Modifier.weight(1f))

        Text(
            text = currency,
            style = JvyTypography.SectionTitle,
        )

        Spacer(Modifier.height(4.dp))

        IvyIconScaled(
            icon = R.drawable.ic_arrow_right,
            iconScale = IconScale.M
        )

        Spacer(Modifier.width(24.dp))
    }
}

@Composable
private fun SettingsSectionDivider(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Column {
        Spacer(Modifier.height(JvySpacing.Group))

        Text(
            modifier = Modifier.padding(start = JvySpacing.PageGutter),
            text = text,
            style = JvyTypography.SectionTitle,
            color = color,
        )
    }
}

@Composable
private fun SettingsDefaultButton(
    @DrawableRes icon: Int,
    text: String,
    iconPadding: Dp = 0.dp,
    description: String? = null,
    onClick: () -> Unit,
) {
    SettingsPrimaryButton(
        icon = icon,
        text = text,
        iconPadding = iconPadding,
        description = description
    ) {
        onClick()
    }
}

@ExperimentalFoundationApi
@Preview
@Composable
private fun Preview(theme: Theme = Theme.LIGHT, initialSection: Int = 0) {
    IvyWalletPreview(theme) {
        UI(
            rootActivity = SettingsPreviewRoot,
            nameLocalAccount = null,
            theme = Theme.AUTO,
            onSwitchTheme = {},
            lockApp = false,
            currencyCode = "BGN",
            onSetCurrency = {},
            languageOptionVisible = true,
            listState = rememberLazyListState(initialFirstVisibleItemIndex = initialSection),
        )
    }
}

private object SettingsPreviewRoot : com.ivy.domain.RootScreen {
    override val isDebug = false
    override val buildVersionName = "0.9.8"
    override val buildVersionCode = 98
    override fun reviewIvyWallet(dismissReviewCard: Boolean) = Unit
    override fun shareIvyWallet() = Unit
    override fun openUrlInBrowser(url: String) = Unit
    override fun openGooglePlayAppPage(appId: String) = Unit
    override fun <T> pinWidget(widget: Class<T>) = Unit
}

/** For screenshot testing */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsUiTest(isDark: Boolean, showSupport: Boolean = false) {
    val theme = when (isDark) {
        true -> Theme.DARK
        false -> Theme.LIGHT
    }
    // The support section follows the sticky header, wallet, backup, and app settings.
    Preview(theme, initialSection = if (showSupport) 4 else 0)
}
