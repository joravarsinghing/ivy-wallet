package com.ivy.importdata.csvimport.flow

import com.ivy.design.system.JvySpacing
import com.ivy.ui.R as HelpStrings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvyIcons
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyTypography
import com.ivy.legacy.domain.deprecated.logic.csv.model.ImportType
import com.ivy.importdata.R as ImportDataR
import com.ivy.design.system.JvyTextButton
import com.ivy.navigation.CSVScreen
import com.ivy.navigation.navigation
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.components.IvyIcon

@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.ImportFrom(
    hasSkip: Boolean,
    launchedFromOnboarding: Boolean,

    onSkip: () -> Unit = {},
    onChooseBackupFile: () -> Unit = {},
    onGoogleDrive: (() -> Unit)? = null,
    onImportFrom: (ImportType) -> Unit = {},
    onAiGuide: () -> Unit = {},
) {
    val importTypes = ImportType.values()
    var showBackupPickerInstructions by rememberSaveable { mutableStateOf(false) }
    val closeBackupPickerInstructions = { showBackupPickerInstructions = false }
    if (showBackupPickerInstructions) {
        AlertDialog(
            onDismissRequest = closeBackupPickerInstructions,
            title = { Text(stringResource(ImportDataR.string.wallet_backup_picker_title)) },
            text = {
                Text(stringResource(ImportDataR.string.wallet_backup_picker_help),
                    Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                JvyTextButton({
                    closeBackupPickerInstructions()
                    onChooseBackupFile()
                }) { Text(stringResource(ImportDataR.string.wallet_backup_picker_choose)) }
            },
            dismissButton = {
                JvyTextButton(closeBackupPickerInstructions) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        stickyHeader {
            val nav = navigation()
            com.ivy.design.system.JvyScreenHeader(stringResource(ImportDataR.string.import_data_title), { nav.onBackPressed() }) {
                com.ivy.design.system.JvySectionHelp(
                    HelpStrings.string.help_import_title,
                    HelpStrings.string.help_import_body,
                    null,
                    HelpStrings.string.help_import_why,
                )
                if (hasSkip) com.ivy.design.system.JvyTextButton(onSkip) { Text(stringResource(R.string.skip)) }
            }
        }

        item(key = "import-intro") {
            Text(
                stringResource(ImportDataR.string.import_data_intro),
                Modifier.padding(horizontal = JvySpacing.PageGutter, vertical = JvySpacing.Related),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "jvy-wallet-backup") {
            ImportOption(
                stringResource(ImportDataR.string.backup_review_confirm),
                { showBackupPickerInstructions = true },
                stringResource(ImportDataR.string.import_data_backup_hint),
            ) {
                com.ivy.design.system.JvyLogo(Modifier.size(32.dp))
            }
        }
        item(key = "manual-csv") {
            val nav = navigation()
            ImportOption(
                stringResource(R.string.jvy_import_csv_title),
                { nav.navigateTo(CSVScreen(launchedFromOnboarding)) },
                stringResource(ImportDataR.string.import_data_csv_hint),
            ) {
                Icon(JvyIcons.Upload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        item(key = "ai-conversion") {
            ImportOption(
                stringResource(ImportDataR.string.ai_import_open),
                onAiGuide,
                stringResource(ImportDataR.string.import_data_ai_hint),
            ) {
                Icon(JvyIcons.EditPencil, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        onGoogleDrive?.let { openDrive ->
            item(key = "google-drive") {
                ImportOption(
                    stringResource(ImportDataR.string.import_google_drive), openDrive,
                    stringResource(ImportDataR.string.import_data_drive_hint),
                ) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item(key = "external-imports-heading") {
            Text(
                stringResource(ImportDataR.string.import_data_other_apps),
                Modifier.padding(horizontal = JvySpacing.PageGutter)
                    .padding(top = JvySpacing.Related, bottom = JvySpacing.Group),
                style = JvyTypography.SectionTitle,
            )
        }
        items(importTypes) { type ->
            ImportOption(type.listName(), { onImportFrom(type) }) {
                IvyIcon(Modifier.size(32.dp).clip(com.ivy.design.system.JvyShapes.Logo),
                    icon = type.logo(), tint = Color.Unspecified)
            }
        }
        item(key = "review-warning") {
            val warnings = com.ivy.design.system.LocalJvyWarningPalette.current
            Row(
                Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter)
                    .clip(JvyShapes.Card).background(warnings.warningContainer)
                    .padding(JvySpacing.ActionInset),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(JvySpacing.Related),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("!", style = JvyTypography.SectionTitle, color = warnings.onWarningContainer)
                Column {
                    Text(stringResource(ImportDataR.string.import_data_review_title),
                        style = JvyTypography.Label, color = warnings.onWarningContainer)
                    Text(stringResource(ImportDataR.string.import_data_review_body),
                        style = JvyTypography.Supporting, color = warnings.onWarningContainer)
                }
            }
            Spacer(Modifier.height(JvySpacing.Section))
        }
    }
}

@Composable
private fun ImportOption(
    label: String,
    onClick: () -> Unit,
    description: String? = null,
    logo: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter)
            .clip(JvyShapes.Card)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = JvySpacing.TouchTarget)
            .padding(JvySpacing.ActionInset),
        verticalAlignment = Alignment.CenterVertically
    ) {
        logo()

        Spacer(Modifier.width(JvySpacing.ActionInset))
        Column(Modifier.weight(1f)) {
            Text(label, style = JvyTypography.Label)
            if (description != null) {
                Text(description, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    Spacer(Modifier.height(JvySpacing.Group))
}

@ExperimentalFoundationApi
@Preview
@Composable
private fun Preview() {
    com.ivy.legacy.IvyWalletPreview {
        ImportFrom(
            hasSkip = true,
            launchedFromOnboarding = false,
        )
    }
}
