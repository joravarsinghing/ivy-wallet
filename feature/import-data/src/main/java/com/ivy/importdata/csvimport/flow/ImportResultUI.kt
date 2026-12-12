package com.ivy.importdata.csvimport.flow

import com.ivy.design.system.JvySpacing
import android.annotation.SuppressLint
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ivy.data.backup.ImportResult
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.design.system.JvyPrimaryAction
import com.ivy.importdata.csv.Spacer8
import com.ivy.importdata.R as ImportDataR
import com.ivy.legacy.utils.format
import com.ivy.navigation.CSVScreen
import com.ivy.navigation.navigation
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.GradientIvy
import com.ivy.wallet.ui.theme.Gray
import com.ivy.wallet.ui.theme.Green
import com.ivy.wallet.ui.theme.Red
import com.ivy.wallet.ui.theme.White
import com.ivy.wallet.ui.theme.components.BackButton
import com.ivy.wallet.ui.theme.components.IvyDividerLine
import com.ivy.wallet.ui.theme.components.OnboardingButton
import kotlinx.collections.immutable.persistentListOf

@SuppressLint("ComposeModifierMissing")
@Composable
fun ImportResultUI(
    result: ImportResult,
    launchedFromOnboarding: Boolean,
    isManualCsvImport: Boolean = false,
    isWalletBackup: Boolean = false,
    onTryAgain: (() -> Unit)? = null,
    onFinish: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        Spacer(Modifier.height(16.dp))

        val nav = navigation()
        val title = if (isWalletBackup) ImportDataR.string.jvy_wallet_backup else R.string.import_csv_file
        com.ivy.design.system.JvyScreenHeader(stringResource(title), { nav.onBackPressed() })

        Spacer(Modifier.height(24.dp))

        val importSuccess = result.errorMessage == null &&
            (result.transactionsImported > 0 ||
                result.accountsImported > 0 ||
                result.categoriesImported > 0 ||
                result.duplicatesSkipped > 0 || isWalletBackup)
        val outcome = when {
            isWalletBackup && importSuccess -> ImportDataR.string.jvy_wallet_backup_restored
            isWalletBackup -> ImportDataR.string.jvy_wallet_backup_restore_failed
            importSuccess -> R.string.success
            else -> R.string.failure
        }
        val errorColor = if (isWalletBackup) MaterialTheme.colorScheme.error else Red
        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(outcome),
            style = UI.typo.h2.style(
                fontWeight = FontWeight.Black,
                color = if (importSuccess) UI.colors.pureInverse else errorColor
            )
        )

        Spacer(Modifier.height(32.dp))

        val successPercent = if (result.rowsFound > 0) {
            (result.transactionsImported / result.rowsFound.toDouble()) * 100
        } else {
            0.0
        }

        val errorMessage = result.errorMessage
        if (errorMessage != null) {
            Text(
                modifier = Modifier.padding(horizontal = 32.dp),
                text = stringResource(
                    R.string.import_error_details,
                    errorMessage
                ),
                color = errorColor,
                style = UI.typo.b2.style(fontWeight = FontWeight.Bold)
            )
        } else {
            SuccessSectionUI(
                result = result,
                successPercent = successPercent.takeUnless { isWalletBackup },
            )

            if (!isWalletBackup) {
                IvyDividerLine(
                    modifier = Modifier.padding(horizontal = JvySpacing.PageGutter)
                )

                FailedSectionUI(
                    result = result,
                    successPercent = successPercent,
                )
            }
        }

        if (result.failedRows.isNotEmpty()) {
            var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            com.ivy.design.system.JvyTextButton({ expanded = !expanded }, Modifier.padding(horizontal = JvySpacing.PageGutter)) {
                Text(if (expanded) "Hide failed rows" else "Review ${result.failedRows.size} failed rows")
            }
            if (expanded) result.failedRows.take(100).forEach { row ->
                Text(failedImportRowText(row, com.ivy.design.system.LocalFinancialVisibility.current),
                    Modifier.padding(horizontal = JvySpacing.PageGutter, vertical = JvySpacing.Tight),
                    style = com.ivy.design.system.JvyTypography.Supporting)
            }
            if (expanded && result.failedRows.size > 100) Text("Showing the first 100 failed rows. Check the original file for the remaining rows.",
                Modifier.padding(horizontal = JvySpacing.PageGutter))
        }

        if (!isManualCsvImport && !isWalletBackup) {
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                text = stringResource(R.string.csv_import_failed),
                color = UI.colors.pureInverse,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                shape = com.ivy.design.system.JvyShapes.Control,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = JvySpacing.TouchTarget)
                    .padding(horizontal = JvySpacing.Group),
                onClick = {
                    nav.navigateTo(CSVScreen(launchedFromOnboarding = launchedFromOnboarding))
                }
            ) {
                Text(
                    text = stringResource(id = R.string.manual_csv_import),
                    style = UI.typo.b2.style(
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )
            }
        }

        Spacer(Modifier.weight(1f))

        Spacer8()

        if (isWalletBackup) {
            JvyPrimaryAction(
                label = stringResource(if (onTryAgain == null) R.string.finish else R.string.try_again),
                onClick = onTryAgain ?: onFinish,
            )
        } else {
            OnboardingButton(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = JvySpacing.Group),
                text = stringResource(R.string.finish),
                textColor = White,
                backgroundGradient = GradientIvy,
                hasNext = true,
                enabled = true
            ) {
                onFinish()
            }

            if (onTryAgain != null) {
                Spacer(Modifier.height(12.dp))

                Button(
                    shape = com.ivy.design.system.JvyShapes.Control,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = JvySpacing.PageGutter),
                    onClick = onTryAgain,
                    enabled = true
                ) {
                    Text(text = stringResource(R.string.try_again))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SuccessSectionUI(
    result: ImportResult,
    successPercent: Double?,
) {
    val countColor = if (successPercent == null) MaterialTheme.colorScheme.onSurface else Gray
    Column {
        if (successPercent != null) {
            Text(
                modifier = Modifier.padding(horizontal = 32.dp),
                text = stringResource(R.string.imported),
                style = UI.typo.b1.style(
                    color = Green,
                    fontWeight = FontWeight.Black
                )
            )

            Spacer(Modifier.height(8.dp))

            Text(
                modifier = Modifier.padding(horizontal = 32.dp),
                text = "${successPercent.format(2)}%",
                style = UI.typo.nH2.style(
                    fontWeight = FontWeight.Normal
                )
            )
        }

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.transactions_imported, result.transactionsImported),
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Bold,
                color = countColor
            )
        )

        Spacer(Modifier.height(4.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.accounts_imported, result.accountsImported),
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Bold,
                color = countColor
            )
        )

        Spacer(Modifier.height(4.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.categories_imported, result.categoriesImported),
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Bold,
                color = countColor
            )
        )

        if (result.duplicatesSkipped > 0) {
            Spacer(Modifier.height(4.dp))

            Text(
                modifier = Modifier.padding(horizontal = 32.dp),
                text = stringResource(
                    R.string.duplicate_transactions_skipped,
                    result.duplicatesSkipped
                ),
                style = UI.typo.nB2.style(
                    fontWeight = FontWeight.Bold,
                    color = countColor
                )
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun FailedSectionUI(
    result: ImportResult,
    successPercent: Double,
) {
    Column {
        Spacer(Modifier.height(32.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.failed),
            style = UI.typo.b1.style(
                fontWeight = FontWeight.Black,
                color = Red
            )
        )

        Spacer(Modifier.height(8.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = "${(100 - successPercent).format(2)}%",
            style = UI.typo.nH2.style(
                fontWeight = FontWeight.Normal
            )
        )

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(
                R.string.rows_from_csv_not_recognized,
                result.rowsFound - result.transactionsImported
            ),
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Bold,
                color = Gray
            )
        )
    }
}

@Preview(device = "id:pixel_3", showBackground = true, showSystemUi = true)
@Composable
private fun Preview() {
    com.ivy.legacy.IvyWalletPreview {
        ImportResultUI(
            result = ImportResult(
                rowsFound = 356,
                transactionsImported = 320,
                accountsImported = 4,
                categoriesImported = 13,
                failedRows = persistentListOf()
            ),
            launchedFromOnboarding = false,
        ) {
        }
    }
}
