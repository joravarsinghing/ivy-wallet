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
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.legacy.domain.deprecated.logic.csv.model.ImportType
import com.ivy.importdata.R as ImportDataR
import com.ivy.design.system.JvyTextButton
import com.ivy.navigation.CSVScreen
import com.ivy.navigation.navigation
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.components.GradientCutBottom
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
            com.ivy.design.system.JvyScreenHeader(stringResource(R.string.import_from), { nav.onBackPressed() }) {
                com.ivy.design.system.JvySectionHelp(
                    HelpStrings.string.help_import_title,
                    HelpStrings.string.help_import_body,
                    null,
                    HelpStrings.string.help_import_why,
                )
                if (hasSkip) com.ivy.design.system.JvyTextButton(onSkip) { Text(stringResource(R.string.skip)) }
            }
        }

        item(key = "jvy-wallet-backup") {
            ImportOption("Jvy Wallet", { showBackupPickerInstructions = true }) {
                com.ivy.design.system.JvyLogo(Modifier.size(32.dp))
            }
        }
        onGoogleDrive?.let { openDrive ->
            item(key = "google-drive") {
                ImportOption(stringResource(ImportDataR.string.import_google_drive), openDrive) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        items(importTypes) { type ->
            ImportOption(type.listName(), { onImportFrom(type) }) {
                IvyIcon(Modifier.size(32.dp).clip(com.ivy.design.system.JvyShapes.Logo),
                    icon = type.logo(), tint = Color.Unspecified)
            }
        }

        item(key = "ai-conversion") {
            com.ivy.importdata.csvimport.AiImportEntryCard(onAiGuide)
        }

        item {
            Spacer(Modifier.height(8.dp))
            val nav = navigation()
            Button(
                shape = com.ivy.design.system.JvyShapes.Control,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = JvySpacing.TouchTarget)
                    .padding(horizontal = JvySpacing.Group),
                onClick = {
                    nav.navigateTo(CSVScreen(launchedFromOnboarding))
                }
            ) {
                Text(
                    text = stringResource(id = R.string.manual_csv_import),
                    style = UI.typo.b2.style(
                        fontWeight = FontWeight.Bold,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onPrimary
                    )
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        item {
            // last spacer
            Spacer(Modifier.height(96.dp))
        }
    }

    GradientCutBottom(
        height = 96.dp
    )
}

@Composable
private fun ImportOption(
    label: String,
    onClick: () -> Unit,
    logo: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.Group)
            .clip(UI.shapes.r3)
            .background(UI.colors.medium, UI.shapes.r3)
            .clickable(onClick = onClick)
            .padding(vertical = JvySpacing.Section),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(20.dp))

        logo()

        Text(
            modifier = Modifier.padding(start = JvySpacing.Group, end = 32.dp),
            text = label,
            style = UI.typo.b2.style(
                fontWeight = FontWeight.Bold,
                color = UI.colors.pureInverse
            )
        )
    }

    Spacer(Modifier.height(8.dp))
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
