package com.ivy.importdata.csv

import androidx.compose.material3.MaterialTheme
import com.ivy.design.system.JvyTypography

import com.ivy.design.system.JvySpacing
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import com.ivy.design.system.JvyShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.design.utils.thenIf
import com.ivy.importdata.csvimport.flow.ImportProcessing
import com.ivy.importdata.csvimport.flow.ImportResultUI
import com.ivy.navigation.CSVScreen
import com.ivy.onboarding.viewmodel.OnboardingViewModel
import com.ivy.ui.R
import com.ivy.importdata.R as ImportDataR
import kotlin.math.abs

@Composable
fun CSVScreen(
    screen: CSVScreen,
) {
    val viewModel: CSVViewModel = viewModel()
    val state = viewModel.uiState()
    val onboardingViewModel: OnboardingViewModel = viewModel()

    when (val ui = state.uiState) {
        UIState.Idle -> {
            val nav = com.ivy.navigation.navigation()
            ImportUI(
                state = state,
                launchedFromOnboarding = screen.launchedFromOnboarding,
                onEvent = viewModel::onEvent,
                onBack = { nav.onBackPressed() },
            )
        }

        is UIState.Processing -> ImportProcessing(progressPercent = ui.percent)
        is UIState.Result -> ImportResultUI(
            result = ui.importResult,
            isManualCsvImport = true,
            launchedFromOnboarding = screen.launchedFromOnboarding,
            onTryAgain = null,
            onFinish = {
                viewModel.onEvent(
                    CSVEvent.FinishImport(
                        launchedFromOnboarding = screen.launchedFromOnboarding,
                        onboardingViewModel = onboardingViewModel,
                    )
                )
            }
        )
    }
}

@Composable
internal fun ImportUI(
    state: CSVState,
    launchedFromOnboarding: Boolean,
    onEvent: (CSVEvent) -> Unit,
    onBack: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        contentPadding = PaddingValues(
            horizontal = JvySpacing.PageGutter,
            vertical = JvySpacing.Related,
        )
    ) {
        item(key = "navigation_header") {
            com.ivy.design.system.JvyScreenHeader(
                stringResource(R.string.jvy_import_csv_title), onBack,
                titleStyle = JvyTypography.SectionTitle.copy(
                    fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold,
                ),
            )
        }
        item(key = "intro") {
            Text(
                stringResource(R.string.jvy_import_csv_intro),
                Modifier.padding(vertical = JvySpacing.Related),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "import_btn") {
            ImportButton(
                rowCount = state.csv?.size?.minus(1)?.takeIf { it >= 0 },
                onFilePick = {
                    onEvent(CSVEvent.FilePicked(it))
                }
            )
            if (launchedFromOnboarding) {
                Text(
                    modifier = Modifier.padding(top = JvySpacing.Related),
                    text = stringResource(R.string.import_a_csv_file_to_continue),
                    style = JvyTypography.Body,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (state.columns != null && state.important != null) {
            importantFields(state.columns, importantFields = state.important, onEvent = onEvent)
        }
        if (state.columns != null && state.transfer != null) {
            transferFields(state.columns, state.transfer, onEvent = onEvent)
        }
        if (state.columns != null && state.optional != null) {
            optionalFields(state.columns, state.optional, onEvent = onEvent)
        }
        if (!launchedFromOnboarding) {
            item(key = "review-warning") {
                val warnings = com.ivy.design.system.LocalJvyWarningPalette.current
                Row(
                    Modifier.fillMaxWidth().padding(top = JvySpacing.Group)
                        .clip(JvyShapes.Card).background(warnings.warningContainer)
                        .padding(JvySpacing.ActionInset),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("!", style = JvyTypography.SectionTitle, color = warnings.onWarningContainer)
                    Spacer(Modifier.width(JvySpacing.Related))
                    Text(
                        stringResource(R.string.jvy_import_csv_review_warning),
                        style = JvyTypography.Supporting,
                        color = warnings.onWarningContainer,
                    )
                }
            }
        }
        continueButton(state.continueEnabled, onEvent)
    }
}

@Composable
private fun ImportButton(
    rowCount: Int?,
    onFilePick: (Uri) -> Unit,
) {
    val ivyContext = com.ivy.legacy.ivyWalletCtx()
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(JvyShapes.Card)
            .background(colors.surface)
            .border(1.dp, colors.outlineVariant, JvyShapes.Card)
            .clickable {
                ivyContext.openFile {
                    onFilePick(it)
                }
            }
            .heightIn(min = 64.dp)
            .padding(JvySpacing.ActionInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(JvySpacing.ActionInset),
    ) {
        Icon(
            Icons.Outlined.UploadFile,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(28.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
            Text(
                if (rowCount != null) stringResource(R.string.jvy_import_csv_file) else stringResource(R.string.import_csv_file),
                style = JvyTypography.StrongRow,
            )
            Text(
                if (rowCount != null) stringResource(R.string.jvy_import_csv_file_meta, rowCount)
                else stringResource(ImportDataR.string.import_data_csv_hint),
                style = JvyTypography.Supporting,
                color = colors.onSurfaceVariant,
            )
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
    }
}

fun LazyListScope.spacer8() {
    item {
        Spacer8()
    }
}

@Composable
fun Spacer8(horizontal: Boolean = false) {
    if (horizontal) {
        Spacer(modifier = Modifier.width(8.dp))
    } else {
        Spacer(modifier = Modifier.height(8.dp))
    }
}

private fun LazyListScope.csvTable(
    csv: List<CSVRow>,
) {
    item {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            val visibleRows = remember(csv) { csv.take(10) }
            visibleRows.forEachIndexed { index, row ->
                CSVRow(row = row, header = index == 0, even = index % 2 == 0)
            }
        }
    }
}

@Composable
private fun CSVRow(
    row: CSVRow,
    header: Boolean,
    even: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
    ) {
        row.values.forEach { value ->
            CSVCell(text = value, header = header, even = even)
        }
    }
}

@Composable
private fun CSVCell(
    text: String,
    header: Boolean,
    even: Boolean,
) {
    val medium = MaterialTheme.colorScheme.surfaceVariant
    Text(
        modifier = Modifier
            .width(140.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            .thenIf(even) {
                this.background(medium)
            }
            .padding(all = JvySpacing.Tight),
        text = text.ifEmpty { " " },
        style = JvyTypography.Body,
        fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
    )
}

private fun <M> LazyListScope.mappingRow(
    columns: CSVRow,
    mapping: ColumnMapping<M>,
    status: MappingStatus,
    onMapTo: (Int, String) -> Unit,
    metadataContent: (@Composable (M) -> Unit)? = null,
) {
    item {
        var expanded by remember(mapping.ivyColumn) { mutableStateOf(false) }
        val colors = MaterialTheme.colorScheme
        val borderColor = when {
            mapping.required && !status.success -> colors.error
            status.success -> colors.secondary
            else -> colors.outlineVariant
        }
        Spacer8()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(JvyShapes.Card)
                .background(colors.surfaceVariant)
                .border(1.dp, borderColor, JvyShapes.Card)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(JvySpacing.ActionInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
                    Text(
                        text = mapping.ivyColumn + if (mapping.required) " *" else "",
                        style = JvyTypography.Label,
                        color = colors.onSurfaceVariant,
                    )
                    Text(text = mapping.name, style = JvyTypography.Body)
                }
                Icon(
                    if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                )
            }
            if (expanded) {
                Column(Modifier.padding(horizontal = JvySpacing.ActionInset).padding(bottom = JvySpacing.ActionInset)) {
                    Text(text = mapping.helpInfo, style = JvyTypography.Supporting,
                        color = colors.onSurfaceVariant)
                    Spacer8()
                    Text(text = "Choose a matching CSV column:", style = JvyTypography.Body)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        columns.values.forEachIndexed { index, column ->
                            EnabledButton(
                                text = column,
                                enabled = column == mapping.name
                            ) {
                                onMapTo(index, column)
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                    }

                    if (metadataContent != null) {
                        Spacer8()
                        metadataContent(mapping.metadata)
                    }

                    if (status.sampleValues.isNotEmpty()) {
                        Spacer8()
                        CSVRow(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            row = CSVRow(status.sampleValues),
                            header = false,
                            even = true
                        )
                    }
                }
            }
        }
    }
}

fun LazyListScope.sectionDivider(text: String) {
    item {
        Spacer(modifier = Modifier.height(JvySpacing.Group))
        Text(text = text, style = JvyTypography.SectionTitle)
    }
}

// region Important
fun LazyListScope.importantFields(
    columns: CSVRow,
    importantFields: ImportantFields,
    onEvent: (CSVEvent) -> Unit,
) {
    sectionDivider("Column mapping")
    mappingRow(
        columns = columns,
        mapping = importantFields.amount,
        status = importantFields.amountStatus,
        onMapTo = { index, name ->
            onEvent(
                CSVEvent.MapAmount(
                    index,
                    name
                )
            )
        },
        metadataContent = { multiplier ->
            AmountMetadata(multiplier = multiplier, onMetaChange = {
                onEvent(CSVEvent.AmountMultiplier(it))
            })
        }
    )
    mappingRow(
        columns = columns,
        mapping = importantFields.type,
        status = importantFields.typeStatus,
        onMapTo = { index, name -> onEvent(CSVEvent.MapType(index, name)) },
        metadataContent = {
            TypeMetadata(metadata = it, onEvent = onEvent)
        }
    )
    mappingRow(
        columns = columns,
        mapping = importantFields.date,
        status = importantFields.dateStatus,
        onMapTo = { index, name -> onEvent(CSVEvent.MapDate(index, name)) },
        metadataContent = {
            DateMetadataUI(metadata = it, onEvent = onEvent)
        }
    )
    mappingRow(
        columns = columns,
        mapping = importantFields.account,
        status = importantFields.accountStatus,
        onMapTo = { index, name ->
            onEvent(
                CSVEvent.MapAccount(
                    index,
                    name
                )
            )
        },
    )
    mappingRow(
        columns = columns,
        mapping = importantFields.accountCurrency,
        status = importantFields.accountCurrencyStatus,
        onMapTo = { index, name ->
            onEvent(
                CSVEvent.MapAccountCurrency(
                    index,
                    name
                )
            )
        },
    )
}

@Composable
private fun AmountMetadata(
    multiplier: Int,
    onMetaChange: (Int) -> Unit,
) {
    Text(text = "Multiplier", style = JvyTypography.Body)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(shape = com.ivy.design.system.JvyShapes.Control, onClick = {
            onMetaChange(
                when {
                    multiplier < 0 -> multiplier * 10
                    multiplier == 1 -> -10
                    else -> multiplier / 10
                }
            )
        }) {
            Text(text = "/10")
        }
        Spacer8(horizontal = true)
        Text(
            text = when {
                multiplier < 0 -> "/${abs(multiplier)}"
                multiplier > 1 -> "*${abs(multiplier)}"
                else -> "None"
            },
            style = JvyTypography.AmountSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer8(horizontal = true)
        Button(shape = com.ivy.design.system.JvyShapes.Control, onClick = {
            onMetaChange(
                when {
                    multiplier == -10 -> 1
                    multiplier == -1 -> 10
                    multiplier > 0 -> multiplier * 10
                    else -> multiplier / 10
                }
            )
        }) {
            Text(text = "*10")
        }
    }
}

// region Type Metadata
@Composable
private fun TypeMetadata(
    metadata: TrnTypeMetadata,
    onEvent: (CSVEvent) -> Unit,
) {
    val onTypeMetaEvent = { newMeta: TrnTypeMetadata ->
        onEvent(CSVEvent.TypeMetaChange(newMeta))
    }

    LabelContainsField(
        label = "Income",
        value = metadata.income,
        onValueChange = {
            onTypeMetaEvent(metadata.copy(income = it))
        }
    )
    Spacer8()
    LabelContainsField(
        label = "Expense",
        value = metadata.expense,
        onValueChange = {
            onTypeMetaEvent(metadata.copy(expense = it))
        }
    )
    Spacer8()
    Text(text = "(optional)", style = JvyTypography.Supporting)
    LabelContainsField(
        label = "Transfer",
        value = metadata.transfer ?: "",
        onValueChange = {
            onTypeMetaEvent(metadata.copy(transfer = it))
        }
    )
}

@Composable
fun LabelContainsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, color = MaterialTheme.colorScheme.primary, style = JvyTypography.StrongRow)
        Text(text = " contains ", style = JvyTypography.Supporting)
        Spacer8(horizontal = true)
        var textField by remember {
            // move the cursor at the end of the text
            mutableStateOf(TextFieldValue(value, TextRange(value.length)))
        }
        TextField(
            value = textField,
            onValueChange = {
                textField = it
                onValueChange(it.text)
            },
            singleLine = true
        )
    }
}
// endregion

@Composable
private fun DateMetadataUI(
    metadata: DateMetadata,
    onEvent: (CSVEvent) -> Unit,
) {
    Text(text = "Which is first in the format?")
    Row {
        EnabledButton(
            enabled = metadata == DateMetadata.DateFirst,
            text = "Date/Day (1,2,3...31)",
            onClick = {
                onEvent(CSVEvent.DataMetaChange(DateMetadata.DateFirst))
            }
        )
        Spacer8(horizontal = true)
        EnabledButton(
            enabled = metadata == DateMetadata.MonthFirst,
            text = "Month (1,2..12 / Jan, Feb..Dec)",
            onClick = {
                onEvent(CSVEvent.DataMetaChange(DateMetadata.MonthFirst))
            }
        )
    }
}

@Composable
private fun EnabledButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Button(
        shape = com.ivy.design.system.JvyShapes.Control,
        colors = if (enabled) {
            ButtonDefaults.buttonColors()
        } else {
            ButtonDefaults.outlinedButtonColors()
        },
        onClick = onClick
    ) {
        Text(text = text)
    }
}
// endregion

fun LazyListScope.transferFields(
    columns: CSVRow,
    transferFields: TransferFields,
    onEvent: (CSVEvent) -> Unit,
) {
    sectionDivider("Transfer fields")
    mappingRow(
        columns = columns,
        mapping = transferFields.toAccount,
        status = transferFields.toAccountStatus,
        onMapTo = { index, name ->
            onEvent(
                CSVEvent.MapToAccount(
                    index,
                    name
                )
            )
        },
    )
    mappingRow(
        columns = columns,
        mapping = transferFields.toAccountCurrency,
        status = transferFields.toAccountCurrencyStatus,
        onMapTo = { index, name ->
            onEvent(
                CSVEvent.MapToAccountCurrency(
                    index,
                    name
                )
            )
        },
    )
    mappingRow(
        columns = columns,
        mapping = transferFields.toAmount,
        status = transferFields.toAmountStatus,
        onMapTo = { index, name ->
            onEvent(
                CSVEvent.MapToAmount(
                    index,
                    name
                )
            )
        },
        metadataContent = { multiplier ->
            AmountMetadata(
                multiplier = multiplier,
                onMetaChange = {
                    onEvent(CSVEvent.ToAmountMetaChange(it))
                }
            )
        }
    )
}

fun LazyListScope.optionalFields(
    columns: CSVRow,
    optionalFields: OptionalFields,
    onEvent: (CSVEvent) -> Unit,
) {
    sectionDivider("Optional fields")
    mappingRow(
        columns = columns,
        mapping = optionalFields.category,
        status = optionalFields.categoryStatus,
        onMapTo = { index, name ->
            onEvent(
                CSVEvent.MapCategory(
                    index,
                    name
                )
            )
        },
    )
    mappingRow(
        columns = columns,
        mapping = optionalFields.title,
        status = optionalFields.titleStatus,
        onMapTo = { index, name -> onEvent(CSVEvent.MapTitle(index, name)) },
    )
    mappingRow(
        columns = columns,
        mapping = optionalFields.description,
        status = optionalFields.descriptionStatus,
        onMapTo = { index, name ->
            onEvent(
                CSVEvent.MapDescription(
                    index,
                    name
                )
            )
        },
    )
}

private fun LazyListScope.continueButton(
    enabled: Boolean,
    onEvent: (CSVEvent) -> Unit,
) {
    item {
        Spacer8()
        Spacer8()
        Button(
            shape = com.ivy.design.system.JvyShapes.Control,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = JvySpacing.TouchTarget),
            enabled = enabled,
            onClick = {
                onEvent(CSVEvent.Continue)
            }
        ) {
            Text(
                text = stringResource(R.string.jvy_review_import),
                style = JvyTypography.Button,
            )
        }
        Spacer8()
        Spacer8()
    }
}
