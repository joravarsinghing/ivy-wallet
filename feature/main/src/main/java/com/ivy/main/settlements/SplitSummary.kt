package com.ivy.main.settlements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.SplitTransfer
import com.ivy.data.settlements.settlementCurrencyScale
import com.ivy.data.settlements.simplifySplitBalances
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvyTypography
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal
import java.math.BigInteger

internal data class SplitCurrencySummary(
    val pending: List<SplitTransfer>,
    val recorded: List<SplitTransfer>,
)

internal fun summarizeSplits(records: List<Settlement>): Map<String, SplitCurrencySummary> =
    records.filter { it.kind == SettlementKind.SHARED_BILL }.groupBy { it.currency }.toSortedMap()
        .mapValues { (_, splits) ->
            val names = mutableMapOf<String, String>()
            fun person(name: String?): String? = name?.trim()?.let { names.getOrPut(it.lowercase()) { it } }
            val net = mutableMapOf<String?, BigInteger>()
            val paid = mutableMapOf<Pair<String?, String?>, BigInteger>()
            splits.forEach { split ->
                split.balances.forEach { balance ->
                    val from = person(balance.from)
                    val to = person(balance.to)
                    val outstanding = balance.outstanding.toBigInteger()
                    net[from] = net.getOrDefault(from, BigInteger.ZERO) - outstanding
                    net[to] = net.getOrDefault(to, BigInteger.ZERO) + outstanding
                    val recorded = (balance.amount - balance.outstanding).toBigInteger()
                    if (recorded.signum() > 0) {
                        val pair = Pair(from, to)
                        paid[pair] = paid.getOrDefault(pair, BigInteger.ZERO) + recorded
                    }
                }
            }
            SplitCurrencySummary(
                pending = simplifySplitBalances(net),
                recorded = paid.map { (people, amount) -> SplitTransfer(people.first, people.second, amount) },
            )
        }

internal fun Settlement.splitPayerLabel(): String {
    val payers = effectiveSplitContributions().filter { it.amount > 0L }
    return if (payers.size == 1) "Paid by ${splitPersonLabel(payers.single().person)}"
        else "${payers.size} people paid"
}

internal fun Settlement.splitPersonLabel(person: String?): String =
    person ?: selfName?.let { "$it (me)" } ?: "You"

internal fun Settlement.asSplitShareText(): String = buildString {
    check(kind == SettlementKind.SHARED_BILL)
    fun shareName(person: String?): String = person ?: selfName ?: "Bill creator"
    appendLine(title)
    appendLine("Bill total: ${splitMoney(total.toBigInteger(), currency)}")
    appendLine()
    appendLine("Paid toward the bill")
    effectiveSplitContributions().filter { it.amount > 0L }.forEach {
        appendLine("${shareName(it.person)}: ${splitMoney(it.amount.toBigInteger(), currency)}")
    }
    appendLine()
    appendLine("Shares owed")
    editableSplitShares().forEach {
        appendLine("${shareName(it.person)}: ${splitMoney(it.amount.toBigInteger(), currency)}")
    }
    appendLine()
    appendLine("Still to pay")
    if (settled) appendLine("Nothing left to pay.")
    balances.filter { it.outstanding > 0L }.forEach {
        appendLine("${shareName(it.from)} → ${shareName(it.to)}: " +
            splitMoney(it.outstanding.toBigInteger(), currency))
    }
    val recorded = balances.filter { it.payments.isNotEmpty() }
    if (recorded.isNotEmpty()) {
        appendLine()
        appendLine("Payments recorded")
        recorded.forEach {
            appendLine("${shareName(it.from)} → ${shareName(it.to)}: " +
                splitMoney((it.amount - it.outstanding).toBigInteger(), currency))
        }
    }
}.trimEnd()

private fun splitMoney(amount: BigInteger, currency: String, hidden: Boolean = false): String =
    if (hidden) "•••• $currency" else {
        val scale = settlementCurrencyScale(currency)
        formatDecimalMoney(BigDecimal(amount, scale), currency, maxOf(2, scale))
    }

@Composable
internal fun SplitSummaryCard(records: List<Settlement>, hidden: Boolean) {
    val summary = remember(records) { summarizeSplits(records) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val pending = summary.flatMap { (currency, amounts) -> amounts.pending.map { currency to it } }
    val recorded = summary.flatMap { (currency, amounts) -> amounts.recorded.map { currency to it } }
    OutlinedCard(Modifier.fillMaxWidth(), shape = JvyShapes.Card) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Text("Across all bill splits", style = JvyTypography.SectionTitle)
            Text("Who still needs to pay", style = JvyTypography.Label)
            if (pending.isEmpty()) Text("Everyone is even overall.", style = JvyTypography.Supporting)
            (if (expanded) pending else pending.take(4)).forEach { (currency, payment) ->
                SplitTransferLine(payment, currency, hidden)
            }
            if (expanded && recorded.isNotEmpty()) {
                Text("Payments recorded", style = JvyTypography.Label, color = MaterialTheme.colorScheme.primary)
                recorded.forEach { (currency, payment) -> SplitTransferLine(payment, currency, hidden) }
            }
            if (recorded.isNotEmpty() || pending.size > 4) {
                JvyTextButton({ expanded = !expanded }) {
                    Text(when {
                        expanded -> "Show less"
                        pending.size > 4 -> "See all balances and payments"
                        else -> "See recorded payments"
                    })
                }
            }
        }
    }
}

@Composable
private fun SplitTransferLine(transfer: SplitTransfer, currency: String, hidden: Boolean) {
    val amount = splitMoney(transfer.amount, currency, hidden).replace(" $currency", "\u00a0$currency")
    Text("${transfer.from ?: "You"} → ${transfer.to ?: "You"} · $amount", style = JvyTypography.Supporting)
}
