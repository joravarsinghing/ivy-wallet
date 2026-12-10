package com.ivy.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.design.system.*
import com.ivy.legacy.data.model.MainTab

internal const val MAX_MAIN_TABS = 5
internal val requiredMainTabs = setOf(MainTab.HOME, MainTab.MORE)
internal val defaultMainTabs = listOf(MainTab.HOME, MainTab.ACCOUNTS, MainTab.PLAN, MainTab.NET_WORTH, MainTab.MORE)
internal val mainDestinationByTab = mainDestinations.associateBy { it.tab }

internal fun readMainTabs(saved: String?): List<MainTab> {
    val tabs = saved?.split(',')?.map { name -> MainTab.entries.firstOrNull { it.name == name } }
        ?: return defaultMainTabs
    return tabs.filterNotNull().takeIf { it.size == tabs.size && validMainTabs(it) } ?: defaultMainTabs
}

internal fun validMainTabs(tabs: List<MainTab>): Boolean =
    tabs.size <= MAX_MAIN_TABS && tabs.distinct().size == tabs.size && tabs.containsAll(requiredMainTabs)

internal fun moveMainTab(tabs: List<MainTab>, tab: MainTab, offset: Int): List<MainTab> {
    val from = tabs.indexOf(tab)
    val to = from + offset
    if (from < 0 || to !in tabs.indices) return tabs
    return tabs.toMutableList().apply { add(to, removeAt(from)) }
}

internal fun removeMainTab(tabs: List<MainTab>, tab: MainTab): List<MainTab> =
    if (tab in requiredMainTabs) tabs else tabs - tab

internal fun addMainTab(tabs: List<MainTab>, tab: MainTab, replace: MainTab? = null): List<MainTab> {
    if (tab in tabs) return tabs
    if (replace != null) {
        if (replace in requiredMainTabs || replace !in tabs) return tabs
        return tabs.map { if (it == replace) tab else it }
    }
    if (tabs.size >= MAX_MAIN_TABS) return tabs
    return tabs.toMutableList().apply {
        add(if (lastOrNull() == MainTab.MORE) lastIndex else size, tab)
    }
}

internal fun selectedMainTab(tab: MainTab, tabs: List<MainTab>): MainTab =
    if (tab in tabs) tab else MainTab.MORE

internal fun restoredMainTab(tab: MainTab, tabs: List<MainTab>): MainTab =
    if (tab == MainTab.ACCOUNTS) tab else selectedMainTab(tab, tabs)

internal val MainDestination.editorLabel: String
    get() = when (tab) {
        MainTab.TRANSACTIONS -> "Transactions"
        MainTab.PLANNED_PAYMENTS -> "Upcoming payments"
        MainTab.BILL_SPLITS -> "Bill splits"
        MainTab.REIMBURSEMENTS -> "Reimbursements"
        MainTab.GOALS -> "Savings goals"
        else -> label
    }

@Composable
internal fun EditMainNavigation(layout: List<MainTab>, close: () -> Unit, save: (List<MainTab>) -> Unit) {
    var draft by rememberSaveable {
        mutableStateOf(ArrayList(layout.map { it.name }))
    }
    val tabs = readMainTabs(draft.joinToString(","))
    var replaceWith by rememberSaveable { mutableStateOf<String?>(null) }
    val update: (List<MainTab>) -> Unit = { next -> draft = ArrayList(next.map { it.name }) }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyReorderFrame("Edit navigation", close, { save(tabs); close() }, secondaryAction = {
            JvyTextButton({ update(defaultMainTabs) }) { Text("Restore defaults") }
        }) {
            Column(Modifier.padding(horizontal = JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text("Choose up to five tabs. Home and More always stay visible and can move.", style = JvyTypography.Supporting)
                Text("On your navigation bar", style = JvyTypography.SectionTitle)
            }
            tabs.forEachIndexed { index, tab ->
                val item = mainDestinationByTab.getValue(tab)
                val name = item.editorLabel
                JvyReorderRow(name, index > 0, index < tabs.lastIndex, { offset ->
                    update(moveMainTab(tabs, tab, offset))
                }) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleSmall)
                        if (tab in requiredMainTabs) Text("Required", style = JvyTypography.Supporting)
                    }
                    if (tab !in requiredMainTabs) IconButton({ update(removeMainTab(tabs, tab)) }) {
                        Icon(Icons.Outlined.Remove, "Remove $name from navigation")
                    }
                }
            }
            HorizontalDivider()
            Column(Modifier.padding(horizontal = JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text("Available tabs", style = JvyTypography.SectionTitle)
                if (tabs.size == MAX_MAIN_TABS) Text("Choose an available tab to replace one of yours.", style = JvyTypography.Supporting)
                mainDestinations.filter { it.tab !in tabs }.forEach { item ->
                    Row(Modifier.fillMaxWidth().heightIn(min = JvySpacing.TouchTarget),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(item.editorLabel, Modifier.weight(1f))
                        IconButton({
                            if (tabs.size == MAX_MAIN_TABS) replaceWith = item.tab.name
                            else update(addMainTab(tabs, item.tab))
                        }) {
                            Icon(Icons.Outlined.Add, if (tabs.size == MAX_MAIN_TABS) "Replace a tab with ${item.editorLabel}"
                                else "Add ${item.editorLabel} to navigation")
                        }
                    }
                }
            }
        }
    }
    val replacement = mainDestinations.firstOrNull { it.tab.name == replaceWith }
    if (replacement != null) {
        val dismiss = { replaceWith = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Add ${replacement.editorLabel}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Choose the tab to replace. You can still find it in More.")
                    tabs.filterNot { it in requiredMainTabs }.forEach { tab ->
                        JvyTextButton({
                            update(addMainTab(tabs, replacement.tab, replace = tab))
                            dismiss()
                        }) { Text(mainDestinationByTab.getValue(tab).editorLabel) }
                    }
                }
            },
            confirmButton = { TextButton(dismiss) { Text("Cancel") } },
        )
    }
}
