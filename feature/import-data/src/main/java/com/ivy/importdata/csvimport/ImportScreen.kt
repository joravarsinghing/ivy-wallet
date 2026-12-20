package com.ivy.importdata.csvimport

import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ivy.importdata.R
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.importdata.csvimport.flow.ImportFrom
import com.ivy.importdata.csvimport.flow.ImportProcessing
import com.ivy.importdata.csvimport.flow.ImportResultUI
import com.ivy.importdata.csvimport.flow.instructions.ImportInstructions
import com.ivy.legacy.domain.deprecated.logic.csv.model.ImportType
import com.ivy.navigation.ImportScreen
import com.ivy.onboarding.viewmodel.OnboardingViewModel
import com.ivy.data.backup.ImportResult

@OptIn(ExperimentalStdlibApi::class)
@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.ImportCSVScreen(screen: ImportScreen, onGoogleDrive: (() -> Unit)? = null) {
    val viewModel: ImportViewModel = viewModel()

    val importStep by viewModel.importStep.observeAsState(ImportStep.IMPORT_FROM)
    val importType by viewModel.importType.observeAsState()
    val importProgressPercent by viewModel.importProgressPercent.observeAsState(0)
    val importResult by viewModel.importResult.observeAsState()
    val isWalletBackup by viewModel.isWalletBackup.observeAsState(false)
    val aiPreview by viewModel.aiPreview.observeAsState()
    val backupPreview by viewModel.backupPreview.observeAsState()
    val aiError by viewModel.aiError.observeAsState()
    val driveBackupName by viewModel.driveBackupName.observeAsState()
    val unavailableMessage = stringResource(R.string.backup_drive_review_expired)
    LaunchedEffect(screen.driveReviewId) {
        screen.driveReviewId?.let { viewModel.openDriveReview(it, unavailableMessage) }
    }

    val onboardingViewModel: OnboardingViewModel = viewModel()

    DisposableEffect(screen, viewModel, onboardingViewModel) {
        val unregister = viewModel.registerBackHandler(screen, onboardingViewModel)
        onDispose { unregister() }
    }
    val context = LocalContext.current

    UI(
        screen = screen,
        importStep = importStep,
        importType = importType,
        importProgressPercent = importProgressPercent,
        importResult = importResult,
        isWalletBackup = isWalletBackup,
        aiPreview = aiPreview,
        backupPreview = backupPreview,
        driveBackupName = driveBackupName,
        onCancelBackup = viewModel::cancelBackupPreview,
        onConfirmBackup = viewModel::confirmBackupRestore,
        aiError = aiError,
        onChooseBackupFile = viewModel::selectBackupFile,
        onGoogleDrive = onGoogleDrive,
        onAiGuide = viewModel::openAiGuide,
        onChooseAiFile = viewModel::selectAiFile,
        onConfirmAiImport = viewModel::confirmAiImport,

        onChooseImportType = viewModel::setImportType,
        onUploadCSVFile = { viewModel.uploadFile(context) },
        onSkip = {
            viewModel.skip(
                screen = screen,
                onboardingViewModel = onboardingViewModel
            )
        },
        onFinish = {
            viewModel.finish(
                screen = screen,
                onboardingViewModel = onboardingViewModel
            )
        }
    )
}

@ExperimentalFoundationApi
@Composable
private fun BoxWithConstraintsScope.UI(
    screen: ImportScreen,

    importStep: ImportStep,
    importType: ImportType?,
    importProgressPercent: Int,
    importResult: ImportResult?,
    isWalletBackup: Boolean = false,
    aiPreview: com.ivy.data.backup.AiImportPreview? = null,
    backupPreview: com.ivy.data.backup.WalletBackupPreview? = null,
    driveBackupName: String? = null,
    onCancelBackup: () -> Unit = {},
    onConfirmBackup: () -> Unit = {},
    aiError: String? = null,
    onChooseBackupFile: () -> Unit = {},
    onGoogleDrive: (() -> Unit)? = null,
    onAiGuide: () -> Unit = {},
    onChooseAiFile: () -> Unit = {},
    onConfirmAiImport: () -> Unit = {},

    onChooseImportType: (ImportType) -> Unit = {},
    onUploadCSVFile: () -> Unit = {},
    onSkip: () -> Unit = {},
    onFinish: () -> Unit = {},
) {
    when (importStep) {
        ImportStep.IMPORT_FROM -> {
            ImportFrom(
                hasSkip = screen.launchedFromOnboarding,
                launchedFromOnboarding = screen.launchedFromOnboarding,
                onSkip = onSkip,
                onChooseBackupFile = onChooseBackupFile,
                onGoogleDrive = onGoogleDrive,
                onAiGuide = onAiGuide,
                onImportFrom = onChooseImportType
            )
        }

        ImportStep.INSTRUCTIONS -> {
            ImportInstructions(
                hasSkip = screen.launchedFromOnboarding,
                importType = importType!!,
                onSkip = onSkip,
                onUploadClick = onUploadCSVFile
            )
        }

        ImportStep.AI_GUIDE, ImportStep.AI_REVIEW -> {
            val nav = com.ivy.navigation.navigation()
            AiImportScreenContent(
                preview = aiPreview.takeIf { importStep == ImportStep.AI_REVIEW },
                error = aiError,
                onboarding = screen.launchedFromOnboarding,
                onBack = { nav.onBackPressed() },
                onChooseFile = onChooseAiFile,
                onConfirm = onConfirmAiImport,
            )
        }

        ImportStep.BACKUP_REVIEW -> backupPreview?.let { preview ->
            androidx.compose.ui.window.Dialog(onDismissRequest = onCancelBackup,
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                com.ivy.design.system.JvyFormDialogFrame(
                    title = stringResource(R.string.backup_review_title),
                    onClose = onCancelBackup,
                    footer = {
                        com.ivy.design.system.JvyButton(onConfirmBackup) {
                            androidx.compose.material3.Text(stringResource(R.string.backup_review_confirm))
                        }
                    },
                ) {
                    androidx.compose.material3.Text(stringResource(R.string.backup_review_contents),
                        style = com.ivy.design.system.JvyTypography.SectionTitle)
                    driveBackupName?.let { name ->
                        androidx.compose.material3.Text(name, style = com.ivy.design.system.JvyTypography.Supporting)
                    }
                    androidx.compose.material3.Text(stringResource(R.string.backup_review_format, preview.format.name))
                    androidx.compose.material3.Text(stringResource(R.string.backup_review_counts, preview.transactions, preview.accounts, preview.categories))
                    androidx.compose.material3.Text(stringResource(R.string.backup_review_planning,
                        preview.plannedPayments, preview.budgets, preview.goals, preview.loans))
                    androidx.compose.material3.Text(stringResource(R.string.backup_review_other,
                        preview.settlements, preview.netWorthItems, preview.tags, preview.savedReports))
                    androidx.compose.material3.Text(preview.currency?.let { stringResource(R.string.backup_review_currency, it) }
                        ?: stringResource(R.string.backup_review_no_currency))
                    androidx.compose.material3.Text(stringResource(R.string.backup_review_effect),
                        style = com.ivy.design.system.JvyTypography.SectionTitle)
                    androidx.compose.material3.Text(stringResource(R.string.backup_review_merge))
                    if (preview.reimbursementReceipts > 0) {
                        androidx.compose.material3.Text(
                            stringResource(
                                R.string.backup_review_receipts,
                                preview.reimbursementReceipts,
                                Formatter.formatShortFileSize(
                                    LocalContext.current,
                                    preview.reimbursementReceiptBytes,
                                ),
                            )
                        )
                    }
                }
            }
        }

        ImportStep.LOADING -> {
            ImportProcessing(
                progressPercent = importProgressPercent,
                isWalletBackup = isWalletBackup,
            )
        }

        ImportStep.RESULT -> {
            ImportResultUI(
                result = importResult!!,
                launchedFromOnboarding = screen.launchedFromOnboarding,
                isWalletBackup = isWalletBackup,
                onTryAgain = onChooseBackupFile.takeIf { screen.driveReviewId == null && isWalletBackup && importResult.errorMessage != null },
            ) {
                onFinish()
            }
        }
    }
}

@ExperimentalFoundationApi
@Preview
@Composable
private fun Preview() {
    com.ivy.legacy.IvyWalletPreview {
        UI(
            screen = ImportScreen(launchedFromOnboarding = true),
            importStep = ImportStep.IMPORT_FROM,
            importType = null,
            importProgressPercent = 0,
            importResult = null
        )
    }
}
