package com.ivy.main.settlements

import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.SettlementPayment
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaimBatchTest {
    private fun directClaim(
        title: String = "Toll",
        payer: String = "Company",
        transactionId: String? = null,
        submitted: Boolean = false,
        paid: Long = 0L,
    ): Settlement {
        val id = UUID.randomUUID().toString()
        val paymentId = UUID.randomUUID().toString()
        val base = Settlement(
            id = id,
            kind = SettlementKind.REIMBURSEMENT,
            title = title,
            currency = "AED",
            total = 1000L,
            payer = null,
            balances = listOf(com.ivy.data.settlements.SettlementBalance("Company", null, 1000L)),
            createdAt = 1L,
            submitted = submitted,
            transactionId = transactionId,
            expenseDate = "2026-12-01",
        )
        val withPayment = if (paid > 0) base.copy(
            balances = base.balances.map { it.copy(payments = listOf(SettlementPayment(paid, paymentId))) },
        ) else base
        // A linked legacy expense has no explicit expense date until the link is resolved.
        return (if (transactionId != null) withPayment.copy(expenseDate = null) else withPayment).also { it.validate() }
    }

    @Test
    fun newClaimStripsPaymentsLinksAndSubmissionButKeepsDetails() {
        val expenseId = UUID.randomUUID().toString()
        val paymentId = UUID.randomUUID().toString()
        val source = directClaim(transactionId = expenseId, submitted = true, paid = 300L).let { record ->
            record.copy(
                notes = "Client visit",
                categoryId = UUID.randomUUID().toString(),
                merchant = "Salik",
                balances = record.balances.map { it.copy(payments = listOf(SettlementPayment(300L, paymentId))) },
            )
        }.also { it.validate() }
        val before = System.currentTimeMillis()
        val copy = source.asNewClaim("2026-12-02", createdAt = 1234L)

        assertNotEquals(source.id, copy.id)
        assertEquals(UUID.fromString(copy.id).toString(), copy.id)
        assertEquals(1234L, copy.createdAt)
        assertEquals("2026-12-02", copy.expenseDate)
        assertEquals(source.title, copy.title)
        assertEquals(source.total, copy.total)
        assertEquals(source.currency, copy.currency)
        assertEquals(source.notes, copy.notes)
        assertEquals(source.categoryId, copy.categoryId)
        assertEquals(source.merchant, copy.merchant)
        assertNull(copy.transactionId)
        assertNull(copy.orderNum)
        assertFalse(copy.submitted)
        assertTrue(copy.balances.all { it.payments.isEmpty() && it.dueOn == null })
        assertFalse(copy.settled)
        copy.validate()
        assertTrue(before <= System.currentTimeMillis())
    }

    @Test
    fun passThroughShapeAndPayerDirectionSurviveCopy() {
        val passThrough = createSettlement(
            SettlementKind.REIMBURSEMENT, "Supplies", "AED", "600", "Dad", emptyList(), null,
            "Company", false, "", emptySet(), null,
        )
        val copy = passThrough.asNewClaim("2026-12-05", createdAt = 50L)
        assertEquals(listOf("Company" to null, null to "Dad"), copy.balances.map { it.from to it.to })
        assertEquals(60_000L, copy.total)
        assertEquals("Dad", copy.payer)
        copy.validate()

        val direct = createSettlement(
            SettlementKind.REIMBURSEMENT, "Supplies", "AED", "600", "Dad", emptyList(), null,
            "Company", true, "", emptySet(), null,
        )
        val directCopy = direct.asNewClaim("2026-12-05", createdAt = 50L)
        assertEquals(listOf("Company" to "Dad"), directCopy.balances.map { it.from to it.to })
        directCopy.validate()
    }

    @Test
    fun repeatDatesCoverDailyWeekdaysWeeklyAndMonthEnds() {
        val start = LocalDate.of(2026, 12, 1)
        val end = LocalDate.of(2026, 12, 31)
        assertEquals(31, repeatDates(start, end, RepeatFrequency.DAILY).size)
        val weekdays = repeatDates(start, end, RepeatFrequency.SELECTED_DAYS, selectedDays = WEEKDAY_PRESET)
        assertEquals(23, weekdays.size)
        assertTrue(weekdays.none { it.dayOfWeek.value >= 6 })
        assertEquals(
            listOf(1, 8, 15, 22, 29).map { LocalDate.of(2026, 12, it) },
            repeatDates(start, end, RepeatFrequency.WEEKLY),
        )

        val january = LocalDate.of(2027, 1, 31)
        assertEquals(
            listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30", "2027-05-31").map(LocalDate::parse),
            repeatDates(january, LocalDate.of(2027, 5, 31), RepeatFrequency.MONTHLY),
        )
        val leap = LocalDate.of(2028, 1, 31)
        assertEquals(
            listOf("2028-01-31", "2028-02-29", "2028-03-31").map(LocalDate::parse),
            repeatDates(leap, LocalDate.of(2028, 3, 31), RepeatFrequency.MONTHLY),
        )
        val february = LocalDate.of(2027, 2, 28)
        assertEquals(
            listOf("2027-02-28", "2027-03-28", "2027-04-28").map(LocalDate::parse),
            repeatDates(february, LocalDate.of(2027, 4, 28), RepeatFrequency.MONTHLY),
        )
    }

    @Test
    fun editingClaimDetailsUpdatesTagsWithoutTouchingPaymentsLinksOrOrder() {
        val source = directClaim(submitted = true, paid = 300L).copy(orderNum = 4.0)
        val tag = UUID.randomUUID().toString()
        val category = UUID.randomUUID().toString()
        val edited = ClaimDetails(
            title = "  Updated title  ",
            notes = "  Updated note  ",
            categoryId = category,
            merchant = "  Vendor  ",
            date = "2026-12-05",
            tagIds = setOf(tag),
        ).applyTo(source)

        assertEquals("Updated title", edited.title)
        assertEquals("Updated note", edited.notes)
        assertEquals(category, edited.categoryId)
        assertEquals("Vendor", edited.merchant)
        assertEquals("2026-12-05", edited.expenseDate)
        assertEquals(setOf(tag), edited.tagIds)
        assertEquals(source.balances, edited.balances)
        assertEquals(source.transactionId, edited.transactionId)
        assertEquals(source.submitted, edited.submitted)
        assertEquals(source.orderNum, edited.orderNum)
        edited.validate()

        val legacyStyle = ClaimDetails("Title", "", null, "", null, tagIds = null).applyTo(source)
        assertEquals(source.tagIds, legacyStyle.tagIds)
        assertEquals(source.balances, legacyStyle.balances)
    }

    @Test
    fun repeatSkipsTheOriginalClaimDateAndStillCountsTheCapAfterSkipping() {
        val start = LocalDate.of(2026, 12, 1)
        val end = LocalDate.of(2026, 12, 31)
        val daily = repeatDates(start, end, RepeatFrequency.DAILY, excludeDate = start)
        assertEquals(30, daily.size)
        assertEquals(LocalDate.of(2026, 12, 2), daily.first())
        val weekdays = repeatDates(start, end, RepeatFrequency.SELECTED_DAYS,
            excludeDate = start, selectedDays = WEEKDAY_PRESET)
        assertEquals(22, weekdays.size)
        assertTrue(start !in weekdays)
        val selected = repeatDates(start, end, RepeatFrequency.SELECTED_DAYS, selectedDays = WEEKEND_PRESET)
        assertTrue(selected.all { it.dayOfWeek in WEEKEND_PRESET })
        assertEquals(8, selected.size)
        val custom = repeatDates(start, end, RepeatFrequency.SELECTED_DAYS,
            selectedDays = setOf(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.WEDNESDAY, java.time.DayOfWeek.FRIDAY))
        assertEquals(listOf(2, 4, 7, 9, 11, 14, 16, 18, 21, 23, 25, 28, 30).map { LocalDate.of(2026, 12, it) }, custom)

        val monthly = repeatDates(
            LocalDate.of(2027, 1, 31), LocalDate.of(2027, 4, 30),
            RepeatFrequency.MONTHLY, excludeDate = LocalDate.of(2027, 1, 31),
        )
        assertEquals(listOf("2027-02-28", "2027-03-31", "2027-04-30").map(LocalDate::parse), monthly)

        val source = directClaim().copy(expenseDate = "2026-12-01")
        val existing = listOf(
            SettlementEntry(source, LocalDate.of(2026, 12, 1)),
            SettlementEntry(source.copy(id = UUID.randomUUID().toString()), LocalDate.of(2026, 12, 3)),
        )
        val plan = repeatPlan(source, start, LocalDate.of(2026, 12, 3), RepeatFrequency.DAILY,
            existing, excludeDate = start)
        assertTrue(plan.isValid)
        assertEquals(listOf("2026-12-02", "2026-12-03").map(LocalDate::parse), plan.dates)
        assertEquals(listOf(LocalDate.of(2026, 12, 3)), plan.duplicateDates)

        val onlySourceDate = repeatPlan(source, start, start, RepeatFrequency.DAILY, existing, excludeDate = start)
        assertFalse(onlySourceDate.isValid)
        assertTrue(onlySourceDate.error?.contains("original claim") == true)

        // 367 calendar days from Jan 1 2027 through Jan 2 2028; skipping the source date leaves 366.
        val capped = repeatPlan(
            source, LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 2),
            RepeatFrequency.DAILY, emptyList(), excludeDate = LocalDate.of(2027, 1, 1),
        )
        assertTrue(capped.isValid)
        assertEquals(366, capped.dates.size)
    }

    @Test
    fun repeatPlanValidatesRangeCapEmptySchedulesAndDuplicateWarnings() {
        val source = directClaim()
        val existing = listOf(
            SettlementEntry(source.copy(id = UUID.randomUUID().toString(), title = "toll", expenseDate = "2026-12-02"), LocalDate.of(2026, 12, 2)),
        )
        val valid = repeatPlan(source, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3),
            RepeatFrequency.DAILY, existing)
        assertTrue(valid.isValid)
        assertEquals(listOf(LocalDate.of(2026, 12, 2)), valid.duplicateDates)

        val reversed = repeatPlan(source, LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 1),
            RepeatFrequency.DAILY, emptyList())
        assertFalse(reversed.isValid)
        assertNotNull(reversed.error)

        // 2026-12-05 and 2026-12-06 are a Saturday and Sunday.
        val weekend = repeatPlan(source, LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 6),
            RepeatFrequency.SELECTED_DAYS, emptyList(), selectedDays = WEEKDAY_PRESET)
        assertFalse(weekend.isValid)
        assertTrue(weekend.dates.isEmpty())

        val tooMany = repeatPlan(source, LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 2),
            RepeatFrequency.DAILY, emptyList())
        assertFalse(tooMany.isValid)
        assertTrue(tooMany.dates.isEmpty())

        val limit = repeatPlan(source, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31),
            RepeatFrequency.DAILY, emptyList())
        assertTrue(limit.isValid)
        assertEquals(365, limit.dates.size)

        val noDays = repeatPlan(source, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
            RepeatFrequency.SELECTED_DAYS, emptyList(), selectedDays = emptySet())
        assertFalse(noDays.isValid)
        assertTrue(noDays.error?.contains("at least one day") == true)
    }

    @Test
    fun repeatBuildsIndependentValidClaimsInOrder() {
        val source = directClaim(submitted = true, paid = 300L)
        val dates = listOf("2026-12-01", "2026-12-02", "2026-12-03").map(LocalDate::parse)
        val claims = buildRepeatClaims(source, dates, now = 10_000L)

        assertEquals(3, claims.size)
        assertEquals(3, claims.map { it.id }.toSet().size)
        assertEquals(dates, claims.map { LocalDate.parse(it.expenseDate) })
        assertEquals(listOf(10_000L, 10_001L, 10_002L), claims.map { it.createdAt })
        claims.forEach { claim ->
            claim.validate()
            assertNotEquals(source.id, claim.id)
            assertNull(claim.transactionId)
            assertFalse(claim.submitted)
            assertTrue(claim.balances.all { it.payments.isEmpty() && it.dueOn == null })
        }
    }

    @Test
    fun bulkTagHelpersNormalizeNamesAndAddOrRemoveSets() {
        assertEquals("reimbursement", normalizeTagName("  ReIMBURSEMENT  "))
        assertEquals(MAX_TAG_NAME_LENGTH, normalizeTagName("x".repeat(MAX_TAG_NAME_LENGTH + 10)).length)
        assertEquals("", normalizeTagName("   "))

        val a = UUID.randomUUID().toString()
        val b = UUID.randomUUID().toString()
        val c = UUID.randomUUID().toString()
        val current = setOf(a, b)
        assertEquals(setOf(a, b, c), updateClaimTagIds(current, setOf(c), add = true))
        assertEquals(setOf(a), updateClaimTagIds(current, setOf(b, c), add = false))
        assertEquals(current, updateClaimTagIds(current, emptySet(), add = true))
    }

    @Test
    fun bulkSubmittedStateLeavesCompletedClaimsAlone() {
        val open = directClaim(submitted = false)
        val changed = open.withSubmittedState(true)
        assertTrue(changed.submitted)
        assertFalse(changed.withSubmittedState(false).submitted)
        assertEquals("Submitted", changed.statusLabel())
        assertEquals("To submit", open.statusLabel())

        val completed = directClaim(submitted = true, paid = 1000L)
        assertEquals("Reimbursed", completed.statusLabel())
        assertEquals(completed, completed.withSubmittedState(false))
    }

    @Test
    fun fullReimbursementRecordsOnlyTheIncomingClaimBalance() {
        val passThrough = createSettlement(
            SettlementKind.REIMBURSEMENT, "Supplies", "AED", "600", "Dad", emptyList(), null,
            "Company", false, "", emptySet(), null,
        ).copy(
            balances = listOf(
                com.ivy.data.settlements.SettlementBalance("Company", null, 60_000L,
                    payments = listOf(SettlementPayment(10_000L))),
                com.ivy.data.settlements.SettlementBalance(null, "Dad", 60_000L),
            ),
        ).also { it.validate() }
        assertEquals("To submit", passThrough.statusLabel())

        val settledIncoming = passThrough.withFullReimbursementRecorded()
        settledIncoming.validate()
        assertTrue(settledIncoming.submitted)
        assertEquals(0L, settledIncoming.balances[0].outstanding)
        assertEquals(listOf(10_000L, 50_000L), settledIncoming.balances[0].payments.map { it.amount })
        assertTrue(settledIncoming.balances[0].payments.all { it.transactionId == null })
        assertEquals(60_000L, settledIncoming.balances[1].outstanding)
        assertEquals("Reimbursed", settledIncoming.statusLabel())
        assertFalse(settledIncoming.settled)

        val direct = createSettlement(
            SettlementKind.REIMBURSEMENT, "Supplies", "AED", "600", "Dad", emptyList(), null,
            "Company", true, "", emptySet(), null,
        )
        val completed = direct.withFullReimbursementRecorded()
        completed.validate()
        assertTrue(completed.settled)
        assertEquals("Reimbursed", completed.statusLabel())
        assertEquals(completed, completed.withFullReimbursementRecorded())
    }

    @Test
    fun sharedBillStatusStaysOpenOrSettled() {
        val bill = createSettlement(SettlementKind.SHARED_BILL, "Dinner", "AED", "250", "Jalaj",
            listOf("Jyoti", "Jalaj"), null, "", false, "", emptySet(), null)
        assertEquals("Open", bill.statusLabel())
        val paid = bill.copy(balances = bill.balances.map { it.copy(payments = listOf(SettlementPayment(it.outstanding))) })
        assertEquals("Settled", paid.statusLabel())
    }

    @Test
    fun repeatRejectsEmptyDuplicateDatesAndInvalidSource() {
        val source = directClaim()
        listOf(emptyList(), listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1))).forEach { dates ->
            try {
                buildRepeatClaims(source, dates, now = 1L)
                throw AssertionError("Expected invalid repeat dates to be rejected")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertEquals(2000L, repeatTotalMinor(source, 2))
        assertNull(repeatTotalMinor(source.copy(total = Long.MAX_VALUE), 2))
    }
}
