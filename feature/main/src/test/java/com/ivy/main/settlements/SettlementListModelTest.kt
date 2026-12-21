package com.ivy.main.settlements

import com.ivy.data.settlements.SettlementKind
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettlementListModelTest {
    private val zone = ZoneOffset.UTC
    private val linkedId = UUID.randomUUID().toString()
    private val linked = mapOf(linkedId to LocalDate.parse("2026-12-10"))

    private fun claim(
        title: String,
        date: String? = "2026-12-15",
        payer: String = "Company",
        currency: String = "AED",
        amount: String = "25",
        settled: Boolean = false,
        createdAt: String = "2026-12-15T12:00:00Z",
        linkedId: String? = null,
    ) = createSettlement(
        SettlementKind.REIMBURSEMENT, title, currency, amount, null, emptyList(), null,
        payer, false, "", emptySet(), linkedId,
    ).let { record ->
        record.copy(
            expenseDate = date,
            createdAt = Instant.parse(createdAt).toEpochMilli(),
            balances = if (settled) record.balances.map { it.copy(payments = listOf(com.ivy.data.settlements.SettlementPayment(it.amount))) }
            else record.balances,
        ).also { it.validate() }
    }

    @Test
    fun effectiveDatesUseExplicitThenLinkedThenCreationDate() {
        val explicit = claim("Explicit", date = "2026-12-14")
        val linkedClaim = claim("Linked", date = null, linkedId = linkedId, payer = "Company")
        val undated = claim("Undated", date = null, createdAt = "2026-12-11T23:30:00Z")
        val entries = listOf(explicit, linkedClaim, undated).withEffectiveDates(linked, zone)

        assertEquals(LocalDate.parse("2026-12-14"), entries.first { it.record.id == explicit.id }.effectiveDate)
        assertEquals(LocalDate.parse("2026-12-10"), entries.first { it.record.id == linkedClaim.id }.effectiveDate)
        assertEquals(LocalDate.parse("2026-12-11"), entries.first { it.record.id == undated.id }.effectiveDate)
    }

    @Test
    fun filtersComposeMonthStatusPayerAndQuery() {
        val first = claim("Toll", date = "2026-12-01")
        val second = claim("Lunch", date = "2026-12-15", payer = "Dad")
        val january = claim("Toll January", date = "2027-01-02")
        val paid = claim("Toll paid", date = "2026-12-03", settled = true)
        val entries = listOf(first, second, january, paid).withEffectiveDates(emptyMap(), zone)

        val decemberOpen = filterSettlementEntries(
            entries, SettlementKind.REIMBURSEMENT, "", null, null, null,
            YearMonth.of(2026, 12), settled = false,
        )
        assertEquals(setOf(first.id, second.id), decemberOpen.map { it.record.id }.toSet())

        val dad = filterSettlementEntries(
            entries, SettlementKind.REIMBURSEMENT, "", null, "dad", null,
            YearMonth.of(2026, 12), settled = false,
        )
        assertEquals(listOf(second.id), dad.map { it.record.id })

        val tollOnly = filterSettlementEntries(
            entries, SettlementKind.REIMBURSEMENT, "tol", null, null, null, null, settled = null,
        )
        assertEquals(setOf(first.id, january.id, paid.id), tollOnly.map { it.record.id }.toSet())

        assertEquals(listOf(YearMonth.of(2027, 1), YearMonth.of(2026, 12)),
            availableMonths(entries, SettlementKind.REIMBURSEMENT))
    }

    @Test
    fun sortsByNameDateAndCreationTimeWithDeterministicTies() {
        val fuel = claim("fuel", date = "2026-12-10", createdAt = "2026-12-10T10:00:00Z")
        val lunch = claim("Lunch", date = "2026-12-12", createdAt = "2026-12-12T10:00:00Z")
        val toll = claim("Toll", date = "2026-12-11", createdAt = "2026-12-11T10:00:00Z")
        val newerFuel = claim("Fuel", date = "2026-12-13", createdAt = "2026-12-13T10:00:00Z")
        val entries = listOf(fuel, lunch, toll, newerFuel).withEffectiveDates(emptyMap(), zone)

        val az = sortSettlementEntries(entries, SettlementSort.NAME_AZ, Locale.US).map { it.record.id }
        assertEquals(listOf(newerFuel.id, fuel.id, lunch.id, toll.id), az)
        // Z–A reverses names, but equal names keep the newest date first.
        assertEquals(listOf(toll.id, lunch.id, newerFuel.id, fuel.id),
            sortSettlementEntries(entries, SettlementSort.NAME_ZA, Locale.US).map { it.record.id })

        val newest = sortSettlementEntries(entries, SettlementSort.DATE_NEWEST, Locale.US).map { it.record.id }
        assertEquals(listOf(newerFuel.id, lunch.id, toll.id, fuel.id), newest)
        assertEquals(newest.reversed(), sortSettlementEntries(entries, SettlementSort.DATE_OLDEST, Locale.US).map { it.record.id })

        val recent = sortSettlementEntries(entries, SettlementSort.RECENTLY_ADDED, Locale.US).map { it.record.id }
        assertEquals(listOf(newerFuel.id, lunch.id, toll.id, fuel.id), recent)
    }

    @Test
    fun monthAndWeekGroupsKeepCurrencyTotalsSeparate() {
        val decFirst = claim("First", date = "2026-12-01", amount = "10")
        val decSecond = claim("Second", date = "2026-12-02", amount = "20")
        val usd = claim("Dollar", date = "2026-12-03", amount = "7", currency = "USD")
        val january = claim("January", date = "2027-01-01", amount = "5")
        val entries = listOf(decFirst, decSecond, usd, january).withEffectiveDates(emptyMap(), zone)
            .let { sortSettlementEntries(it, SettlementSort.DATE_NEWEST, Locale.US) }

        val months = groupSettlementEntries(entries, SettlementGroup.MONTH, SettlementSort.DATE_NEWEST, claim = true, Locale.US)
        assertEquals(listOf("month:2027-01", "month:2026-12"), months.map { it.key })
        val december = months.first { it.key == "month:2026-12" }
        assertEquals(setOf("AED" to 3000L, "USD" to 700L), december.totals.map { it.currency to it.amount }.toSet())
        assertEquals(3, december.entries.size)

        val oldest = groupSettlementEntries(entries, SettlementGroup.MONTH, SettlementSort.DATE_OLDEST, claim = true, Locale.US)
        assertEquals(listOf("month:2026-12", "month:2027-01"), oldest.map { it.key })

        val firstDay = java.time.temporal.WeekFields.of(Locale.US).firstDayOfWeek
        val weeks = groupSettlementEntries(entries, SettlementGroup.WEEK, SettlementSort.DATE_NEWEST, claim = true, Locale.US)
        val decWeek = weeks.first { section -> section.entries.any { it.record.id == decFirst.id } }
        assertEquals(weekStart(LocalDate.parse("2026-12-01"), firstDay), decWeek.entries.first().effectiveDate.let {
            weekStart(it, firstDay)
        })
        assertTrue(weeks.all { section -> section.entries.all { weekStart(it.effectiveDate, firstDay).toString() == section.key.removePrefix("week:") } })
    }

    @Test
    fun customOrderPlacesArrangedRecordsFirstAndUnarrangedByDate() {
        val first = claim("First", date = "2026-12-01").copy(orderNum = 2.0)
        val second = claim("Second", date = "2026-12-02").copy(orderNum = 0.0)
        val third = claim("Third", date = "2026-12-03").copy(orderNum = 1.0)
        val newerUnarranged = claim("Newer unarranged", date = "2026-12-05")
        val olderUnarranged = claim("Older unarranged", date = "2026-12-04")
        val entries = listOf(first, second, third, olderUnarranged, newerUnarranged)
            .withEffectiveDates(emptyMap(), zone)

        val ordered = sortSettlementEntries(entries, SettlementSort.CUSTOM, Locale.US).map { it.record.id }
        assertEquals(listOf(second.id, third.id, first.id, newerUnarranged.id, olderUnarranged.id), ordered)
    }

    @Test
    fun reorderingFilteredSubsetKeepsOtherRecordsInTheirPositions() {
        val base = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("c", "b", "a", "d", "e"), mergeCustomOrder(base, listOf("c", "a")))
        assertEquals(base, mergeCustomOrder(base, emptyList()))
        assertEquals(listOf("b", "a", "c", "d", "e"), mergeCustomOrder(base, listOf("b", "a")))
        assertTrue(runCatching { mergeCustomOrder(base, listOf("a", "a")) }.isFailure)
        assertTrue(runCatching { mergeCustomOrder(base, listOf("missing")) }.isFailure)
    }

    @Test
    fun savedViewRoundTripsAndSanitizesStaleReferences() {
        val view = SettlementListView(
            id = UUID.randomUUID().toString(), name = "Tolls this month", claim = true,
            query = "  Toll  ", tag = "gone-tag", payer = "Company", category = "gone-category",
            month = "2026-12", group = SettlementGroup.PAYER, sort = SettlementSort.CUSTOM, showSettled = true,
        )
        assertEquals(view, Json.decodeFromString<SettlementListView>(Json.encodeToString(view)))

        val clean = view.sanitized(
            claim = true,
            tagIds = setOf("kept-tag"),
            categoryIds = setOf("kept-category"),
            months = setOf(YearMonth.of(2026, 12)),
        )
        assertEquals("Toll", clean.query)
        assertNull(clean.tag)
        assertNull(clean.category)
        assertEquals("2026-12", clean.month)
        assertEquals(SettlementGroup.NONE, clean.group)
        assertEquals(SettlementSort.CUSTOM, clean.sort)
        assertTrue(clean.matches(true, "Toll", null, "Company", null, "2026-12",
            SettlementGroup.NONE, SettlementSort.CUSTOM, true))
        assertTrue(!clean.matches(true, "Toll", null, "Company", null, "2026-12",
            SettlementGroup.NONE, SettlementSort.CUSTOM, false))

        val splits = view.copy(claim = false, group = SettlementGroup.PAYER, month = "2025-01", sort = SettlementSort.NAME_AZ)
            .sanitized(false, emptySet(), emptySet(), setOf(YearMonth.of(2026, 12)))
        assertEquals(SettlementGroup.NONE, splits.group)
        assertNull(splits.payer)
        assertNull(splits.month)
        assertEquals(SettlementSort.NAME_AZ, splits.sort)
    }

    @Test
    fun payerGroupsPutUnassignedLastAndKeepSelectedSortInsideGroups() {
        val beta = claim("Beta", payer = "Beta", date = "2026-12-03")
        val alphaLater = claim("Alpha", payer = "Alpha", date = "2026-12-01")
        val alphaToll = claim("Toll", payer = "Alpha", date = "2026-12-04")
        val entries = sortSettlementEntries(
            listOf(beta, alphaLater, alphaToll).withEffectiveDates(emptyMap(), zone),
            SettlementSort.NAME_AZ, Locale.US,
        )
        val groups = groupSettlementEntries(entries, SettlementGroup.PAYER, SettlementSort.NAME_AZ, claim = true, Locale.US)
        assertEquals(listOf("Alpha", "Beta"), groups.map { it.title })
        assertEquals(listOf("Alpha", "Toll"), groups.first().entries.map { it.record.title })
        assertEquals(listOf("Payer"), availableGroups(claim = true).filter { it == SettlementGroup.PAYER }.map { it.label })
        assertTrue(availableGroups(claim = false).none { it == SettlementGroup.PAYER })
    }
}
