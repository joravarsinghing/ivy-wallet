package com.ivy.reports

import com.ivy.design.system.JvySpacing
import android.annotation.SuppressLint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ivy.base.model.TransactionType
import com.ivy.data.model.Category
import com.ivy.data.model.CategoryId
import com.ivy.data.model.Tag
import com.ivy.data.model.TagId
import com.ivy.data.model.primitive.ColorInt
import com.ivy.data.model.primitive.IconAsset
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.design.api.LocalTimeConverter
import com.ivy.design.api.LocalTimeFormatter
import com.ivy.design.api.LocalTimeProvider
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.domain.legacy.ui.theme.components.ListItem
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.ivyWalletCtx
import com.ivy.legacy.ui.component.tags.AddTagButton
import com.ivy.legacy.ui.component.tags.ShowTagModal
import com.ivy.legacy.utils.capitalizeLocal
import com.ivy.legacy.utils.springBounce
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.GradientGreen
import com.ivy.wallet.ui.theme.Green
import com.ivy.wallet.ui.theme.GreenDark
import com.ivy.wallet.ui.theme.GreenLight
import com.ivy.wallet.ui.theme.IvyDark
import com.ivy.wallet.ui.theme.Purple1Dark
import com.ivy.wallet.ui.theme.Red
import com.ivy.wallet.ui.theme.Red3Light
import com.ivy.wallet.ui.theme.components.CloseButton
import com.ivy.wallet.ui.theme.components.GradientCutBottom
import com.ivy.wallet.ui.theme.components.IvyButton
import com.ivy.wallet.ui.theme.components.IvyCheckboxWithText
import com.ivy.wallet.ui.theme.components.IvyDividerLine
import com.ivy.wallet.ui.theme.components.IvyOutlinedButton
import com.ivy.wallet.ui.theme.components.IvyOutlinedButtonFillMaxWidth
import com.ivy.wallet.ui.theme.components.WrapContentRow
import com.ivy.wallet.ui.theme.modal.AddKeywordModal
import com.ivy.wallet.ui.theme.modal.AddModalBackHandling
import com.ivy.wallet.ui.theme.modal.ChoosePeriodModal
import com.ivy.wallet.ui.theme.modal.ChoosePeriodModalData
import com.ivy.wallet.ui.theme.modal.edit.AmountModal
import com.ivy.wallet.ui.theme.toComposeColor
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyTypography
import com.ivy.ui.money.formatDecimalMoney
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.util.UUID
import kotlin.math.roundToInt

@SuppressLint("ComposeModifierMissing")
@Suppress("LongMethod")
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BoxWithConstraintsScope.FilterOverlay(
    visible: Boolean,

    baseCurrency: String,
    accounts: List<Account>,
    categories: List<Category>,
    allTags: ImmutableList<Tag>,

    filter: ReportFilter?,
    onClose: () -> Unit,
    onSetFilter: (ReportFilter?) -> Unit,
    onTagSearch: (String) -> Unit
) {
    // A hidden/exiting filter must own neither hit targets nor accessibility nodes.
    // Removing it also discards an uncommitted draft before the next opening.
    if (!visible) return
    val percentVisible by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = springBounce()
    )

    var draftRejected by rememberSaveable { mutableStateOf(false) }
    val draft = rememberSaveable(filter?.id, saver = androidx.compose.runtime.saveable.Saver<ReportFilterDraft, List<String>>(
        save = { ReportFilterState.save(it.value.value) },
        restore = {
            if (ReportFilterState.isCleared(it)) ReportFilterDraft(null)
            else ReportFilterDraft(ReportFilterState.restore(it, accounts, categories, baseCurrency, allowInvalidDraft = true)
                .also { restored -> draftRejected = restored == null } ?: filter)
        },
    )) {
        ReportFilterDraft(filter)
    }
    var localFilter by draft.value
    if (draftRejected) com.ivy.legacy.ui.EditorRestorationNotice { draftRejected = false }
    val setLocalFilter = { newFilter: ReportFilter ->
        localFilter = newFilter
    }
    val baseFilter = remember(baseCurrency) {
        ReportFilter.emptyFilter(baseCurrency = baseCurrency)
    }
    val nonNullFilter = { currentFilter: ReportFilter? ->
        ReportFilter
        currentFilter ?: baseFilter
    }

    var choosePeriodModal: ChoosePeriodModalData? by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<ChoosePeriodModalData?, List<String>>(
        save = { modal -> modal?.let { ReportFilterState.save(ReportFilter.emptyFilter(baseCurrency).copy(id = it.id, period = it.period)) } },
        restore = { saved -> ReportFilterState.restore(saved, emptyList(), emptyList(), baseCurrency)?.let { restored ->
            restored.period?.let { period -> ChoosePeriodModalData(id = restored.id, period = period) }
        } },
    )) {
        mutableStateOf(null)
    }
    var minAmountModalShown by rememberSaveable { mutableStateOf(false) }
    var maxAmountModalShown by rememberSaveable { mutableStateOf(false) }
    var includeKeywordModalShown by rememberSaveable { mutableStateOf(false) }
    var excludeKeywordModalShown by rememberSaveable { mutableStateOf(false) }
    var includedTagModalVisible by rememberSaveable { mutableStateOf(false) }
    var excludedTagModalVisible by rememberSaveable { mutableStateOf(false) }
    val includedTags by remember(localFilter) {
        derivedStateOf {
            localFilter?.includedTags?.toImmutableList() ?: persistentListOf()
        }
    }
    val excludedTags by remember(localFilter) {
        derivedStateOf {
            localFilter?.excludedTags?.toImmutableList() ?: persistentListOf()
        }
    }

    if (percentVisible > 0.01f) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(100f)
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(
                        placeable.width,
                        placeable.height
                    ) {
                        placeable.place(
                            x = 0,
                            y = -(placeable.height * (1f - percentVisible)).roundToInt()
                        )
                    }
                }
                .background(UI.colors.pure)
                .systemBarsPadding(),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.filter), Modifier.weight(1f), style = com.ivy.design.system.JvyTypography.SectionTitle)
                com.ivy.design.system.JvyCloseButton(onClose)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                val modalId = remember {
                    UUID.randomUUID()
                }

                AddModalBackHandling(
                    modalId = modalId,
                    visible = visible
                ) {
                    onClose()
                }

                if (localFilter != null) com.ivy.design.system.JvyTextButton(
                    { localFilter = null }, Modifier.padding(horizontal = JvySpacing.PageGutter),
                ) {
                    Text(stringResource(R.string.clean_filter))
                }

                Spacer(Modifier.height(JvySpacing.Related))

                TypeFilter(
                    filter = localFilter,
                    nonNullFilter = nonNullFilter,
                    onSetFilter = setLocalFilter
                )

                FilterDivider()

                val ivyContext = ivyWalletCtx()
                PeriodFilter(
                    filter = localFilter,
                    onShowPeriodChooserModal = {
                        choosePeriodModal = ChoosePeriodModalData(
                            period = localFilter?.period ?: ivyContext.selectedPeriod
                        )
                    }
                )

                FilterDivider()

                AccountsFilter(
                    allAccounts = accounts,
                    filter = localFilter,
                    nonNullFilter = nonNullFilter,
                    onSetFilter = setLocalFilter
                )

                FilterDivider()

                CategoriesFilter(
                    allCategories = categories,
                    filter = localFilter,
                    nonNullFilter = nonNullFilter,
                    onSetFilter = setLocalFilter
                )

                FilterDivider()

                AmountFilter(
                    baseCurrency = baseCurrency,
                    filter = localFilter,
                    onShowMinAmountModal = {
                        minAmountModalShown = true
                    },
                    onShowMaxAmountModal = {
                        maxAmountModalShown = true
                    }
                )
                if (localFilter?.validate() == false) Text(stringResource(com.ivy.reports.R.string.report_amount_range_error),
                    Modifier.padding(horizontal = JvySpacing.PageGutter).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
                    style = com.ivy.design.system.JvyTypography.Supporting, color = androidx.compose.material3.MaterialTheme.colorScheme.error)

                FilterDivider()

                KeywordsFilter(
                    filter = localFilter,
                    onSetFilter = setLocalFilter,
                    nonNullFilter = nonNullFilter,
                    onShowIncludeKeywordModal = {
                        includeKeywordModalShown = true
                    },
                    onShowExcludeKeywordModal = {
                        excludeKeywordModalShown = true
                    }
                )

                FilterDivider()

                TagsFilter(
                    filter = localFilter,
                    onIncludesTagButtonClick = {
                        includedTagModalVisible = true
                    },
                    onExcludesTagButtonClick = {
                        excludedTagModalVisible = true
                    }
                )

                Spacer(Modifier.height(24.dp))
            }
            com.ivy.design.system.JvyPrimaryAction(stringResource(R.string.apply_filter), {
                onSetFilter(localFilter)
                onClose()
            }, enabled = localFilter?.validate() != false)
        }
    }

    ChoosePeriodModal(
        modal = choosePeriodModal,
        dismiss = { choosePeriodModal = null },
        updateGlobalPeriod = false,
    ) { selectedPeriod ->
        localFilter = nonNullFilter(localFilter).copy(
            period = selectedPeriod
        )
    }

    val minAmountModalId = UUID.fromString(rememberSaveable(
        nonNullFilter(localFilter).id,
        nonNullFilter(localFilter).minAmount
    ) {
        UUID.randomUUID().toString()
    })
    AmountModal(
        id = minAmountModalId,
        visible = minAmountModalShown,
        currency = baseCurrency,
        initialAmount = localFilter?.minAmount?.takeIf { it > 0 },
        dismiss = {
            minAmountModalShown = false
        }
    ) {
        localFilter = nonNullFilter(localFilter).copy(
            minAmount = it.takeIf { it > 0 }
        )
    }

    val maxAmountModalId = UUID.fromString(rememberSaveable(
        nonNullFilter(localFilter).id,
        nonNullFilter(localFilter).maxAmount
    ) {
        UUID.randomUUID().toString()
    })
    AmountModal(
        id = maxAmountModalId,
        visible = maxAmountModalShown,
        currency = baseCurrency,
        initialAmount = localFilter?.maxAmount?.takeIf { it > 0 },
        dismiss = {
            maxAmountModalShown = false
        }
    ) {
        localFilter = nonNullFilter(localFilter).copy(
            maxAmount = it.takeIf { it > 0 }
        )
    }

    AddKeywordModal(
        keyword = "",
        visible = includeKeywordModalShown,
        dismiss = { includeKeywordModalShown = false }
    ) { keyword ->
        localFilter = nonNullFilter(localFilter).copy(
            includeKeywords = nonNullFilter(localFilter)
                .includeKeywords.plus(keyword)
                .toSet().toList() // filter duplicated
        )
    }

    AddKeywordModal(
        keyword = "",
        visible = excludeKeywordModalShown,
        dismiss = { excludeKeywordModalShown = false }
    ) { keyword ->
        localFilter = nonNullFilter(localFilter).copy(
            excludeKeywords = nonNullFilter(localFilter)
                .excludeKeywords.plus(keyword)
                .toSet().toList() // filter duplicated
        )
    }

    ShowTagModal(
        visible = includedTagModalVisible,
        selectOnlyMode = true,
        onDismiss = {
            includedTagModalVisible = false
            // Reset TagList, avoids showing incorrect tag list if user had searched for a tag previously
            onTagSearch("")
        },
        allTagList = allTags,
        selectedTagList = includedTags,
        onTagSelected = { tag, complete ->
            localFilter = nonNullFilter(localFilter).copy(
                includedTags = nonNullFilter(localFilter).includedTags.plus(tag.id)
            )
            complete(Result.success(Unit))
        },
        onTagDeSelected = { tag, complete ->
            localFilter = nonNullFilter(localFilter).copy(
                includedTags = nonNullFilter(localFilter).includedTags.minus(tag.id)
            )
            complete(Result.success(Unit))
        },
        onTagSearch = {
            onTagSearch(it)
        }
    )

    ShowTagModal(
        visible = excludedTagModalVisible,
        selectOnlyMode = true,
        onDismiss = {
            excludedTagModalVisible = false
            // Reset TagList, avoids showing incorrect tag list if user had searched for a tag previously
            onTagSearch("")
        },
        allTagList = allTags,
        selectedTagList = excludedTags,
        onTagSelected = { tag, complete ->
            localFilter = nonNullFilter(localFilter).copy(
                excludedTags = nonNullFilter(localFilter).excludedTags.plus(tag.id)
            )
            complete(Result.success(Unit))
        },
        onTagDeSelected = { tag, complete ->
            localFilter = nonNullFilter(localFilter).copy(
                excludedTags = nonNullFilter(localFilter).excludedTags.minus(tag.id)
            )
            complete(Result.success(Unit))
        },
        onTagSearch = {
            onTagSearch(it)
        }
    )
}

@Composable
fun ColumnScope.TagsFilter(
    filter: ReportFilter?,
    onIncludesTagButtonClick: () -> Unit,
    onExcludesTagButtonClick: () -> Unit,
    @Suppress("UnusedParameter") modifier: Modifier = Modifier
) {
    FilterTitleText(
        text = stringResource(R.string.tags_optional),
        active = false
    )

    Spacer(Modifier.height(12.dp))

    Text(
        modifier = Modifier.padding(start = JvySpacing.PageGutter),
        text = stringResource(R.string.includes_uppercase),
        style = UI.typo.b2.style(
            fontWeight = FontWeight.ExtraBold
        )
    )

    TagFilter(
        selectedTags = filter?.includedTags?.toImmutableList() ?: persistentListOf(),
        onTagButtonClick = onIncludesTagButtonClick,
    )

    Spacer(Modifier.height(20.dp))

    Text(
        modifier = Modifier.padding(start = JvySpacing.PageGutter),
        text = stringResource(R.string.excludes_uppercase),
        style = UI.typo.b2.style(
            fontWeight = FontWeight.ExtraBold
        )
    )

    TagFilter(
        selectedTags = filter?.excludedTags?.toImmutableList() ?: persistentListOf(),
        onTagButtonClick = onExcludesTagButtonClick,
    )
}

@Composable
fun ColumnScope.TagFilter(
    selectedTags: ImmutableList<TagId>,
    onTagButtonClick: () -> Unit,
    @Suppress("UnusedParameter") modifier: Modifier = Modifier
) {
    Spacer(Modifier.height(12.dp))

    if (selectedTags.isEmpty()) {
        AddKeywordButton(
            modifier = Modifier.padding(start = JvySpacing.PageGutter),
            text = stringResource(R.string.select_tags)
        ) {
            onTagButtonClick()
        }
    } else {
        AddTagButton(transactionAssociatedTags = selectedTags) {
            onTagButtonClick()
        }
    }
}

@SuppressLint("ComposeContentEmitterReturningValues", "ComposeMultipleContentEmitters")
@Composable
private fun TypeFilter(
    filter: ReportFilter?,
    nonNullFilter: (ReportFilter?) -> ReportFilter,
    onSetFilter: (ReportFilter) -> Unit
) {
    FilterTitleText(
        text = stringResource(R.string.by_type),
        active = filter != null && filter.trnTypes.isNotEmpty(),
        inactiveColor = Red
    )

    Spacer(Modifier.height(12.dp))

    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(20.dp))

        TypeFilterCheckbox(
            trnType = TransactionType.INCOME,
            filter = filter,
            nonFilter = nonNullFilter,
            onSetFilter = onSetFilter
        )

        Spacer(Modifier.width(20.dp))

        TypeFilterCheckbox(
            trnType = TransactionType.EXPENSE,
            filter = filter,
            nonFilter = nonNullFilter,
            onSetFilter = onSetFilter
        )
    }

    Spacer(Modifier.height(4.dp))

    TypeFilterCheckbox(
        modifier = Modifier.padding(start = JvySpacing.PageGutter),
        trnType = TransactionType.TRANSFER,
        filter = filter,
        nonFilter = nonNullFilter,
        onSetFilter = onSetFilter
    )
}

@SuppressLint("ComposeParameterOrder")
@Composable
private fun TypeFilterCheckbox(
    modifier: Modifier = Modifier,
    trnType: TransactionType,
    filter: ReportFilter?,
    nonFilter: (ReportFilter?) -> ReportFilter,
    onSetFilter: (ReportFilter) -> Unit
) {
    IvyCheckboxWithText(
        modifier = modifier,
        text = when (trnType) {
            TransactionType.INCOME -> stringResource(R.string.incomes)
            TransactionType.EXPENSE -> stringResource(R.string.expenses)
            TransactionType.TRANSFER -> stringResource(R.string.account_transfers)
        },
        checked = filter != null && filter.trnTypes.contains(trnType),
    ) { checked ->
        val currentTypes = nonFilter(filter).trnTypes
        if (checked) {
            // The default report includes every type. Tapping one of those
            // chips is the quick path to an only-this-type report.
            val nextTypes = if (currentTypes.size == ReportFilter.allTransactionTypes().size) {
                listOf(trnType)
            } else {
                currentTypes.filter { it != trnType }
            }
            onSetFilter(
                nonFilter(filter).copy(
                    trnTypes = nextTypes
                )
            )
        } else {
            onSetFilter(
                nonFilter(filter).copy(
                    trnTypes = currentTypes.plus(trnType).distinct()
                )
            )
        }
    }
}

@SuppressLint("ComposeContentEmitterReturningValues", "ComposeMultipleContentEmitters")
@Composable
private fun PeriodFilter(
    filter: ReportFilter?,
    onShowPeriodChooserModal: () -> Unit
) {
    FilterTitleText(
        text = stringResource(R.string.time_period),
        active = filter?.period != null,
        inactiveColor = Red
    )

    Spacer(Modifier.height(16.dp))

    IvyOutlinedButtonFillMaxWidth(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter),
        iconStart = R.drawable.ic_calendar,
        text = filter?.period?.toDisplayLong(
            startDateOfMonth = ivyWalletCtx().startDayOfMonth,
            timeProvider = LocalTimeProvider.current,
            timeConverter = LocalTimeConverter.current,
            timeFormatter = LocalTimeFormatter.current,
        )
            ?.capitalizeLocal()
            ?: stringResource(R.string.select_time_range),
        padding = 12.dp,
    ) {
        onShowPeriodChooserModal()
    }
}

@SuppressLint("ComposeContentEmitterReturningValues", "ComposeMultipleContentEmitters")
@Composable
private fun AccountsFilter(
    allAccounts: List<Account>,
    filter: ReportFilter?,
    nonNullFilter: (ReportFilter?) -> ReportFilter,
    onSetFilter: (ReportFilter) -> Unit
) {
    ListFilterTitle(
        text = stringResource(R.string.accounts_number, filter?.accounts?.size ?: 0),
        active = filter != null && filter.accounts.isNotEmpty(),
        itemsSelected = filter?.accounts?.size ?: 0,
        onClearAll = {
            onSetFilter(
                nonNullFilter(filter).copy(
                    accounts = emptyList()
                )
            )
        },
        onSelectAll = {
            onSetFilter(
                nonNullFilter(filter).copy(
                    accounts = allAccounts
                )
            )
        }
    )

    Spacer(Modifier.height(16.dp))

    LazyRow {
        item {
            Spacer(Modifier.width(24.dp))
        }

        items(items = allAccounts) { account ->
            ListItem(
                icon = account.icon,
                defaultIcon = R.drawable.ic_custom_account_s,
                text = account.name,
                selectedColor = account.color.toComposeColor().takeIf {
                    filter?.accounts?.contains(account) == true
                }
            ) { selected ->
                val currentAccounts = nonNullFilter(filter).accounts
                if (selected) {
                    val nextAccounts = if (currentAccounts.size == allAccounts.size) {
                        listOf(account)
                    } else {
                        currentAccounts.filter { it != account }
                    }
                    onSetFilter(
                        nonNullFilter(filter).copy(
                            accounts = nextAccounts
                        )
                    )
                } else {
                    onSetFilter(
                        nonNullFilter(filter).copy(
                            accounts = currentAccounts
                                .plus(account).sortedBy { it.orderNum }
                        )
                    )
                }
            }
        }

        item {
            Spacer(Modifier.width(24.dp))
        }
    }
}

@SuppressLint("ComposeContentEmitterReturningValues", "ComposeMultipleContentEmitters")
@Composable
private fun CategoriesFilter(
    allCategories: List<Category>,
    filter: ReportFilter?,
    nonNullFilter: (ReportFilter?) -> ReportFilter,
    onSetFilter: (ReportFilter) -> Unit
) {
    val myNonNullFilter = nonNullFilter(filter)
    val selectedItemsCount = filter?.categories?.size ?: 0

    ListFilterTitle(
        text = stringResource(R.string.categories_number, selectedItemsCount),
        active = filter != null && filter.categories.isNotEmpty(),
        itemsSelected = selectedItemsCount,
        onClearAll = {
            onSetFilter(
                myNonNullFilter.copy(
                    categories = emptyList()
                )
            )
        },
        onSelectAll = {
            onSetFilter(
                myNonNullFilter.copy(
                    categories = allCategories
                )
            )
        }
    )

    Spacer(Modifier.height(16.dp))

    LazyRow {
        item {
            Spacer(Modifier.width(24.dp))
        }

        items(items = allCategories) { category ->
            ListItem(
                icon = category.icon?.id,
                defaultIcon = R.drawable.ic_custom_category_s,
                text = category.name.value,
                selectedColor = category.color.value.toComposeColor().takeIf {
                    filter?.categories?.contains(category) == true
                }
            ) { selected ->
                val currentCategories = myNonNullFilter.categories
                if (selected) {
                    val nextCategories = if (currentCategories.size == allCategories.size) {
                        listOf(category)
                    } else {
                        currentCategories.filter { it != category }
                    }
                    onSetFilter(
                        myNonNullFilter.copy(
                            categories = nextCategories
                        )
                    )
                } else {
                    onSetFilter(
                        myNonNullFilter.copy(
                            categories = currentCategories
                                .plus(category).sortedBy { it.orderNum }
                        )
                    )
                }
            }
        }

        item {
            Spacer(Modifier.width(24.dp))
        }
    }
}

@Composable
private fun ListFilterTitle(
    text: String,
    active: Boolean,
    itemsSelected: Int,
    onClearAll: () -> Unit,
    onSelectAll: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterTitleText(
            text = text,
            active = active,
            inactiveColor = Red
        )

        Spacer(Modifier.weight(1f))

        Text(
            modifier = Modifier
                .clickable {
                    if (itemsSelected > 0) {
                        onClearAll()
                    } else {
                        onSelectAll()
                    }
                }
                .padding(all = JvySpacing.Tight), // expand click area
            text = if (itemsSelected > 0) stringResource(R.string.clear_all) else stringResource(R.string.select_all),
            style = UI.typo.b2.style(
                fontWeight = FontWeight.Bold,
                color = Color.Gray
            )
        )

        Spacer(modifier = Modifier.width(32.dp))
    }
}

@SuppressLint("ComposeContentEmitterReturningValues", "ComposeMultipleContentEmitters")
@Composable
private fun AmountFilter(
    baseCurrency: String,
    filter: ReportFilter?,

    onShowMinAmountModal: () -> Unit,
    onShowMaxAmountModal: () -> Unit,
) {
    FilterTitleText(
        text = stringResource(R.string.amount_optional),
        active = filter?.minAmount != null || filter?.maxAmount != null
    )

    Spacer(Modifier.height(JvySpacing.Related))

    val minimum = stringResource(R.string.jvy_filter_minimum)
    val maximum = stringResource(R.string.jvy_filter_maximum)
    val minButton: @Composable (Modifier) -> Unit = {
        AmountBoundButton(minimum, filter?.minAmount, baseCurrency, it, onShowMinAmountModal)
    }
    val maxButton: @Composable (Modifier) -> Unit = {
        AmountBoundButton(maximum, filter?.maxAmount, baseCurrency, it, onShowMaxAmountModal)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter)) {
        if (maxWidth < 240.dp || LocalDensity.current.fontScale > 1.5f) {
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                minButton(Modifier.fillMaxWidth())
                maxButton(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                minButton(Modifier.weight(1f))
                maxButton(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AmountBoundButton(label: String, amount: Double?, currency: String, modifier: Modifier, onClick: () -> Unit) {
    val value = amount?.takeIf(Double::isFinite)?.let { formatDecimalMoney(it.toBigDecimal(), currency) }
    val description = value?.let { stringResource(R.string.jvy_range_bound_description, label, it) } ?: label
    JvyOutlinedButton(onClick, modifier.semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = JvySpacing.Related)) {
        Text(value ?: label, Modifier.clearAndSetSemantics {}, style = JvyTypography.Supporting,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@SuppressLint("ComposeContentEmitterReturningValues", "ComposeMultipleContentEmitters")
@Composable
private fun KeywordsFilter(
    filter: ReportFilter?,
    nonNullFilter: (ReportFilter?) -> ReportFilter,
    onSetFilter: (ReportFilter) -> Unit,

    onShowIncludeKeywordModal: () -> Unit,
    onShowExcludeKeywordModal: () -> Unit,
) {
    FilterTitleText(
        text = stringResource(R.string.keywords_optional),
        active = filter != null &&
                (filter.includeKeywords.isNotEmpty() || filter.excludeKeywords.isNotEmpty())
    )

    Spacer(Modifier.height(12.dp))

    Text(
        modifier = Modifier.padding(start = JvySpacing.PageGutter),
        text = stringResource(R.string.includes_uppercase),
        style = UI.typo.b2.style(
            fontWeight = FontWeight.ExtraBold
        )
    )

    Spacer(Modifier.height(12.dp))

    val includes = nonNullFilter(filter).includeKeywords + listOf(AddKeywordButton())
    WrapContentRow(
        modifier = Modifier.padding(horizontal = JvySpacing.PageGutter),
        items = includes
    ) { item ->
        when (item) {
            is String -> {
                Keyword(
                    keyword = item,
                    borderColor = UI.colors.pureInverse
                ) {
                    // Remove keyword
                    onSetFilter(
                        nonNullFilter(filter).copy(
                            includeKeywords = nonNullFilter(filter)
                                .includeKeywords.filter { it != item }
                        )
                    )
                }
            }

            is AddKeywordButton -> {
                AddKeywordButton(text = stringResource(R.string.add_keyword)) {
                    onShowIncludeKeywordModal()
                }
            }
        }
    }

    Spacer(Modifier.height(20.dp))

    Text(
        modifier = Modifier.padding(start = JvySpacing.PageGutter),
        text = stringResource(R.string.excludes_uppercase),
        style = UI.typo.b2.style(
            fontWeight = FontWeight.ExtraBold
        )
    )

    Spacer(Modifier.height(12.dp))

    val excludes = nonNullFilter(filter).excludeKeywords + listOf(AddKeywordButton())
    WrapContentRow(
        modifier = Modifier.padding(horizontal = JvySpacing.PageGutter),
        items = excludes
    ) { item ->
        when (item) {
            is String -> {
                Keyword(
                    keyword = item,
                    borderColor = UI.colors.pureInverse
                ) {
                    // Remove keyword
                    onSetFilter(
                        nonNullFilter(filter).copy(
                            excludeKeywords = nonNullFilter(filter)
                                .excludeKeywords.filter { it != item }
                        )
                    )
                }
            }

            is AddKeywordButton -> {
                AddKeywordButton(text = stringResource(R.string.add_keyword)) {
                    onShowExcludeKeywordModal()
                }
            }
        }
    }
}

@Composable
private fun Keyword(
    keyword: String,
    borderColor: Color,
    onClick: () -> Unit,
) {
    IvyOutlinedButton(
        text = keyword,
        iconStart = R.drawable.ic_remove,
        iconTint = Red,
        borderColor = borderColor,
        padding = 10.dp,
    ) {
        onClick()
    }
}

@Composable
private fun AddKeywordButton(text: String, modifier: Modifier = Modifier, onCLick: () -> Unit) {
    IvyOutlinedButton(
        modifier = modifier,
        text = text,
        iconStart = R.drawable.ic_plus,
        padding = 10.dp,
    ) {
        onCLick()
    }
}

private class AddKeywordButton

@SuppressLint("ComposeContentEmitterReturningValues", "ComposeMultipleContentEmitters")
@Composable
private fun FilterDivider() {
    Spacer(modifier = Modifier.height(JvySpacing.Related))

    IvyDividerLine(
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(JvySpacing.Related))
}

@Composable
private fun FilterTitleText(
    text: String,
    active: Boolean,
    inactiveColor: Color = Color.Gray
) {
    Text(
        modifier = Modifier.padding(start = JvySpacing.PageGutter),
        text = text,
        style = UI.typo.b1.style(
            fontWeight = FontWeight.Medium,
            color = if (active) UI.colors.pureInverse else inactiveColor
        )
    )
}

@Preview
@Composable
private fun Preview() {
    IvyWalletPreview {
        val acc1 = Account("Cash", color = Green.toArgb())
        val acc2 = Account("DSK", color = GreenDark.toArgb())
        val cat1 = Category(
            name = NotBlankTrimmedString.unsafe("Science"),
            color = ColorInt(Purple1Dark.toArgb()),
            icon = IconAsset.unsafe("atom"),
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )

        FilterOverlay(
            visible = true,

            baseCurrency = "BGN",
            accounts = listOf(
                acc1,
                acc2,
                Account("phyre", color = GreenLight.toArgb(), icon = "cash"),
                Account("Revolut", color = IvyDark.toArgb()),
            ),
            categories = listOf(
                cat1,
                Category(
                    name = NotBlankTrimmedString.unsafe("Pet"),
                    color = ColorInt(Red3Light.toArgb()),
                    icon = IconAsset.unsafe("pet"),
                    id = CategoryId(UUID.randomUUID()),
                    orderNum = 0.0,
                ),
                Category(
                    name = NotBlankTrimmedString.unsafe("Home"),
                    color = ColorInt(Green.toArgb()),
                    icon = null,
                    id = CategoryId(UUID.randomUUID()),
                    orderNum = 0.0,
                ),
            ),

            filter = ReportFilter.emptyFilter("BGN").copy(
                accounts = listOf(
                    acc1,
                    acc2
                ),
                categories = listOf(
                    cat1
                ),
                minAmount = null,
                maxAmount = 13256.27,
            ),
            onClose = { },
            allTags = persistentListOf(),
            onSetFilter = {
            },
            onTagSearch = { }
        )
    }
}
