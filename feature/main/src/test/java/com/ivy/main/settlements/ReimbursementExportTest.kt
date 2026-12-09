package com.ivy.main.settlements

import com.ivy.data.settlements.ClaimReceipt
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementBalance
import com.ivy.data.settlements.SettlementKind
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReimbursementExportTest {
    private val receipts = listOf(ClaimReceipt("receipt-1", "Fuel & car.jpg"), ClaimReceipt("receipt-2", "Payment.pdf"))
    private val claim = Settlement(UUID.randomUUID().toString(), SettlementKind.REIMBURSEMENT, "=SUM(1,2)",
        "AED", 17_000L, null, listOf(SettlementBalance("Company", null, 17_000L)), 1L,
        merchant = "A & B", expenseDate = "2026-11-23")
    private val export = ReimbursementExport(listOf(
        ExportClaim(claim, "Fuel", "Work", receipts),
        ExportClaim(claim.copy(id = UUID.randomUUID().toString(), currency = "EUR"), "Fuel", "", emptyList()),
    ))

    @Test fun workbookLinksBothProofsAndKeepsCurrencyTotalsSeparate() {
        val files = zip(ByteArrayOutputStream().apply { export.writeExcel(this) }.toByteArray())
        files.filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }.values.forEach { content ->
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(content))
        }
        val expenses = files.getValue("xl/worksheets/sheet1.xml").decodeToString()
        val proof = files.getValue("xl/worksheets/sheet2.xml").decodeToString()
        val totals = files.getValue("xl/worksheets/sheet3.xml").decodeToString()
        receipts.forEach {
            assertTrue(expenses.contains(it.proofId))
            assertTrue(proof.contains(it.exportName.replace("&", "&amp;")))
        }
        assertTrue(expenses.contains("<v>170.00</v>"))
        assertTrue(totals.contains("AED") && totals.contains("EUR"))
        assertEquals(4, Regex("<v>170\\.00</v>").findAll(totals).count())
    }

    @Test fun spreadsheetFormulaLikeTitlesAreLiteralInCsv() {
        val csv = ByteArrayOutputStream().apply { export.writeCsv(this) }.toString("UTF-8")
        assertTrue(csv.contains("\"'=SUM(1,2)\""))
        assertTrue(csv.contains("P-receipt-1, P-receipt-2"))
    }

    @Test fun bundleIncludesAWorkbookCsvAndEachReferencedAttachment() = runBlocking {
        val output = ByteArrayOutputStream()
        export.writeBundle(output) { id, receipt, sink ->
            assertEquals(claim.id, id)
            sink.write(receipt.id.encodeToByteArray())
        }
        val files = zip(output.toByteArray())
        assertTrue(files.containsKey("Reimbursements.xlsx"))
        assertTrue(files.containsKey("Reimbursements.csv"))
        receipts.forEach { assertEquals(it.id, files.getValue("evidence/${it.exportName}").decodeToString()) }
    }

    @Test fun exportsRecipientAndMoneyStillOwedToOriginalPayer() {
        val passThrough = claim.copy(payer = "Dad", balances = listOf(
            SettlementBalance("Company", null, 17_000L),
            SettlementBalance(null, "Dad", 17_000L),
        ))
        val direct = passThrough.copy(balances = listOf(SettlementBalance("Company", "Dad", 17_000L)))
        val report = ReimbursementExport(listOf(passThrough, direct).map { ExportClaim(it, "Fuel", "", emptyList()) })
        val csv = ByteArrayOutputStream().apply { report.writeCsv(this) }.toString("UTF-8")
        assertTrue(csv.contains("Reimbursement recipient"))
        assertTrue(csv.contains("\"You\",\"170.00\""))
        assertTrue(csv.contains("\"Dad\",\"0.00\""))
    }

    private fun zip(bytes: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(ByteArrayInputStream(bytes)).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                put(entry.name, input.readBytes())
                input.closeEntry()
            }
        }
    }
}
