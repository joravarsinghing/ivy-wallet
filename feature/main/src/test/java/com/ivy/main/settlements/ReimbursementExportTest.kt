package com.ivy.main.settlements

import com.ivy.data.settlements.ClaimReceipt
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementBalance
import com.ivy.data.settlements.SettlementKind
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReimbursementExportTest {
    private val tollReceipts = listOf(ClaimReceipt("r01", "IMG-20261130-WA0001.jpeg"), ClaimReceipt("r02", "IMG-20261130-WA0002.jpeg"))
    // Attachments may be stored image-first; reports put documents (PDFs) before images.
    private val foodReceipts = listOf(ClaimReceipt("r04", "Tabby_screenshot.webp"), ClaimReceipt("r03", "Noon_receipt.pdf"))
    private val fuelReceipts = listOf(ClaimReceipt("r05", "Enoc_receipt.webp"), ClaimReceipt("r06", "Samsung_Wallet_screenshot.webp"))
    private val giftReceipt = listOf(ClaimReceipt("r07", "Invoice_paid.pdf"))

    private fun claim(
        title: String,
        amountMinor: Long,
        date: String,
        currency: String = "AED",
        merchant: String? = null,
        payer: String = "Gebal",
        createdAt: Long = 1L,
    ) = Settlement(
        id = UUID.nameUUIDFromBytes("$title-$date-$currency".toByteArray()).toString(),
        kind = SettlementKind.REIMBURSEMENT,
        title = title,
        currency = currency,
        total = amountMinor,
        payer = null,
        balances = listOf(SettlementBalance(payer, null, amountMinor)),
        createdAt = createdAt,
        merchant = merchant,
        expenseDate = date,
    )

    private fun referenceClaims() = listOf(
        ExportClaim(claim("Gebal secret santa", 5_000L, "2026-12-23", merchant = "Rattan Art & Design"), "Uncategorized", "", giftReceipt),
        ExportClaim(claim("Toll", 800L, "2026-11-30", createdAt = 2L), "Uncategorized", "", tollReceipts),
        ExportClaim(claim("Lunch - Reimbursement", 3_690L, "2026-12-07", createdAt = 3L), "Food & Drinks", "", foodReceipts),
        ExportClaim(claim("Fuel - Enoc", 12_311L, "2026-12-07", createdAt = 4L), "Transport", "", fuelReceipts),
    )

    private val export = ReimbursementExport(referenceClaims(), ownerName = "Joravar")

    @Test fun workbookMatchesTheReferenceExpenseReportLayout() {
        val bytes = ByteArrayOutputStream().apply { export.writeExcel(this) }.toByteArray()
        File("build/test-artifacts/reimbursement-export").apply { mkdirs() }
            .resolve("reference-shape.xlsx").writeBytes(bytes)
        val files = zip(bytes)
        files.filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }.values.forEach { content ->
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(content))
        }
        val workbook = files.getValue("xl/workbook.xml").decodeToString()
        assertTrue(workbook.contains("name=\"Expenses\""))
        assertTrue(workbook.contains("name=\"Proof register\""))
        assertFalse(workbook.contains("By payer and category"))

        val expenses = files.getValue("xl/worksheets/sheet1.xml").decodeToString()
        assertTrue(expenses.contains("ref=\"A1:G9\""))
        assertTrue(expenses.contains("showGridLines=\"0\""))
        assertTrue(expenses.contains("ySplit=\"3\" topLeftCell=\"A4\""))
        assertTrue(expenses.contains("Gebal expenses · 30 Nov – 23 Dec 2026"))
        assertTrue(expenses.contains("Amount (AED)"))
        assertTrue(expenses.contains("Proof IDs"))
        // Title/header styles, frozen table and reference column widths.
        assertTrue(expenses.contains("<col width=\"13.0\" customWidth=\"1\" min=\"1\" max=\"1\"/>"))
        assertTrue(expenses.contains("s=\"2\" t=\"inlineStr\""))
        assertTrue(expenses.contains("s=\"5\" t=\"inlineStr\""))
        // 30 Nov 2026 is Excel day 46356; even data rows use the shaded style.
        assertTrue(expenses.contains("<c r=\"A4\" s=\"12\"><v>46356</v></c>"))
        assertTrue(expenses.contains("<c r=\"A5\" s=\"14\"><v>46356</v></c>"))
        assertTrue(expenses.contains("<c r=\"F4\" s=\"13\"><v>4</v></c>"))
        assertFalse(expenses.contains("<c r=\"E49\""))
        assertTrue(expenses.contains("<c r=\"E9\" s=\"1\" t=\"inlineStr\"><is><t xml:space=\"preserve\">Total claimed</t></is></c>"))
        assertTrue(expenses.contains("<c r=\"F9\" s=\"16\"><f>SUM(F4:F8)</f><v>218.01</v></c>"))

        val proof = files.getValue("xl/worksheets/sheet2.xml").decodeToString()
        assertTrue(proof.contains("Evidence 30 Nov - 23 Dec"))
        assertTrue(proof.contains("Proof type"))
        assertTrue(proof.contains("Evidence subfolder"))
        assertTrue(proof.contains("<col width=\"54.0\" customWidth=\"1\" min=\"4\" max=\"4\"/>"))
        val styles = files.getValue("xl/styles.xml").decodeToString()
        assertTrue(styles.contains("FF19324B") && styles.contains("FFEEF3F8"))
        assertTrue(styles.contains("formatCode=\"dd-mmm-yyyy\"") && styles.contains("numFmtId=\"4\""))
    }

    @Test fun bundleMatchesReferenceFolderEvidenceNamingAndProofRegister() = runBlocking {
        val output = ByteArrayOutputStream()
        export.writeBundle(output) { claimId, receipt, sink ->
            assertTrue(claimId.isNotBlank())
            sink.write("bytes:${receipt.id}".encodeToByteArray())
        }
        val bytes = output.toByteArray()
        File("build/test-artifacts/reimbursement-export").apply { mkdirs() }
            .resolve("reference-shape.zip").writeBytes(bytes)
        val files = zip(bytes)
        val root = "Joravar x Gebal 30 Nov - 23 Dec"
        val work = "$root/Gebal Expenses 30 Nov-23 Dec 2026.xlsx"
        val evidence = "$root/Evidence 30 Nov - 23 Dec"

        assertEquals(setOf(
            work,
            "$evidence/30 Nov Mon/Toll/P01 - 30 Nov - Toll - DARB screenshot.jpeg",
            "$evidence/30 Nov Mon/Toll/P02 - 30 Nov - Toll - DARB screenshot.jpeg",
            "$evidence/07 Dec Mon/Food/P03 - 07 Dec - Food - noon PDF.pdf",
            "$evidence/07 Dec Mon/Food/P04 - 07 Dec - Food - Tabby screenshot.jpeg",
            "$evidence/07 Dec Mon/Fuel/P05 - 07 Dec - Fuel - ENOC app screenshot.jpeg",
            "$evidence/07 Dec Mon/Fuel/P06 - 07 Dec - Fuel - Samsung Wallet receipt.jpeg",
            "$evidence/23 Dec Wed/Gift/P07 - 23 Dec - Gift - Rattan Art & Design paid invoice.pdf",
        ), files.keys)
        assertTrue(files.keys.none { it.endsWith(".csv") })
        assertEquals("bytes:r01", files.getValue("$evidence/30 Nov Mon/Toll/P01 - 30 Nov - Toll - DARB screenshot.jpeg").decodeToString())
        assertEquals("bytes:r07", files.getValue("$evidence/23 Dec Wed/Gift/P07 - 23 Dec - Gift - Rattan Art & Design paid invoice.pdf").decodeToString())

        val proofSheet = zip(files.getValue(work))["xl/worksheets/sheet2.xml"]!!.decodeToString()
        assertTrue(proofSheet.contains("P01"))
        assertTrue(proofSheet.contains("DARB screenshot"))
        assertTrue(proofSheet.contains("30 Nov Mon/Toll"))
        assertTrue(proofSheet.contains("P07 - 23 Dec - Gift - Rattan Art &amp; Design paid invoice.pdf"))
    }

    @Test fun csvUsesTheExpenseColumnsAndSplitsTollPasses() {
        val csv = ByteArrayOutputStream().apply { export.writeCsv(this) }.toString("UTF-8")
        File("build/test-artifacts/reimbursement-export").apply { mkdirs() }.resolve("reference-shape.csv").writeText(csv)
        assertTrue(csv.startsWith("\uFEFF\"Date\",\"Day\",\"Category\",\"Vendor\",\"Description\",\"Amount (AED)\",\"Proof IDs\"\r\n"))
        assertTrue(csv.contains("\"2026-11-30\",\"Mon\",\"Toll\",\"DARB\",\"Toll pass 1 (morning)\",\"4\",\"P01\""))
        assertTrue(csv.contains("\"2026-11-30\",\"Mon\",\"Toll\",\"DARB\",\"Toll pass 2 (evening)\",\"4\",\"P02\""))
        assertTrue(csv.contains("\"2026-12-07\",\"Mon\",\"Food\",\"noon\",\"Food\",\"36.9\",\"P03, P04\""))
        assertTrue(csv.contains("\"2026-12-07\",\"Mon\",\"Fuel\",\"ENOC\",\"Fuel - ENOC\",\"123.11\",\"P05, P06\""))
        assertTrue(csv.indexOf("\"Food\",\"noon\"") < csv.indexOf("\"Fuel\",\"ENOC\""))
        assertFalse(csv.contains("Total claimed"))
        assertFalse(csv.contains("Claim ID"))
    }

    @Test fun spreadsheetFormulaLikeTitlesStayLiteralInCsvAndExcel() {
        val risky = claim("=SUM(1,2)", 17_000L, "2026-11-23", merchant = "A & B")
        val report = ReimbursementExport(listOf(ExportClaim(risky, "Other", "", listOf(
            ClaimReceipt("receipt-1", "Slip.jpg"), ClaimReceipt("receipt-2", "Payment.pdf"),
        ))))
        val csv = ByteArrayOutputStream().apply { report.writeCsv(this) }.toString("UTF-8")
        val xlsx = zip(ByteArrayOutputStream().apply { report.writeExcel(this) }.toByteArray())
        val sheet = xlsx.getValue("xl/worksheets/sheet1.xml").decodeToString()
        // Text cells in XML are inline strings, never formulas; the only formula is the total.
        assertFalse(sheet.contains("&lt;"))
        assertTrue(sheet.contains("=SUM(1,2)"))
        assertEquals(1, Regex("<f>").findAll(sheet).count())
        assertTrue(sheet.contains("A &amp; B"))
        // CSV still neutralizes formula-like text and quotes commas.
        assertTrue(csv.contains("\"'=SUM(1,2)\""))
        assertTrue(csv.contains("\"A & B\""))
    }

    @Test fun suggestedFileNamesUsePayerOwnerTagAndRange() {
        assertEquals("Gebal Expenses 30 Nov-23 Dec 2026.xlsx", export.suggestedFileName(ClaimExportFormat.EXCEL))
        assertEquals("Gebal Expenses 30 Nov-23 Dec 2026.csv", export.suggestedFileName(ClaimExportFormat.CSV))
        assertEquals("Joravar x Gebal 30 Nov - 23 Dec.zip", export.suggestedFileName(ClaimExportFormat.BUNDLE))
        val records = referenceClaims().map { it.record }
        assertEquals(
            "Gebal Expenses 23 Dec 2026.xlsx",
            reimbursementExportFileName(listOf(records.first().id), ClaimExportFormat.EXCEL, records, emptyMap(), "Joravar"),
        )
    }

    @Test fun mixedCurrenciesKeepSeparateTotals() {
        val claims = listOf(
            ExportClaim(claim("Hotel", 10_000L, "2026-12-01", currency = "AED", createdAt = 1L), "Travel", "", emptyList()),
            ExportClaim(claim("Taxi", 5_000L, "2026-12-02", currency = "EUR", createdAt = 2L), "Travel", "", emptyList()),
            ExportClaim(claim("Train", 2_500L, "2026-12-03", currency = "EUR", createdAt = 3L), "Travel", "", emptyList()),
        )
        val report = ReimbursementExport(claims, ownerName = "Joravar")
        val sheet = zip(ByteArrayOutputStream().apply { report.writeExcel(this) }.toByteArray())
            .getValue("xl/worksheets/sheet1.xml").decodeToString()
        assertTrue(sheet.contains("Amount") && sheet.contains("Currency") && sheet.contains("Proof IDs"))
        assertTrue(sheet.contains("Total claimed (AED)"))
        assertTrue(sheet.contains("<c r=\"F7\" s=\"16\"><v>100</v></c>"))
        assertTrue(sheet.contains("Total claimed (EUR)"))
        assertTrue(sheet.contains("<c r=\"F8\" s=\"16\"><v>75</v></c>"))
        val csv = ByteArrayOutputStream().apply { report.writeCsv(this) }.toString("UTF-8")
        assertTrue(csv.contains("\"Amount\",\"Currency\",\"Proof IDs\""))
        assertTrue(csv.contains("\"100\",\"AED\""))
        assertTrue(csv.contains("\"50\",\"EUR\""))
    }

    @Test fun rangeAndFilenamesAreSanitizedAndCrossYearRangesKeepTheirYears() = runBlocking {
        val claims = listOf(
            ExportClaim(claim("A/B: toll?", 400L, "2026-12-30", payer = "A/B:C", createdAt = 1L), "Toll", "", emptyList()),
            ExportClaim(claim("New year", 600L, "2027-01-02", payer = "A/B:C", createdAt = 2L), "Food & Drinks", "", emptyList()),
        )
        val report = ReimbursementExport(claims, ownerName = "Joravar")
        assertEquals("Joravar x A_B_C 30 Dec 2026 - 02 Jan 2027", report.archiveRootFolder)
        assertEquals("A_B_C Expenses 30 Dec 2026-02 Jan 2027.xlsx", report.workbookFileName)
        val files = zip(ByteArrayOutputStream().apply { report.writeExcel(this) }.toByteArray())
        val sheet = files.getValue("xl/worksheets/sheet1.xml").decodeToString()
        assertTrue(sheet.contains("A_B_C expenses · 30 Dec 2026 – 02 Jan 2027"))
        assertTrue(sheet.contains("Food"))
        val evidence = zip(ByteArrayOutputStream().apply { report.writeBundle(this) { _, _, _ -> } }.toByteArray())
        assertTrue(evidence.keys.toString(), evidence.containsKey("Joravar x A_B_C 30 Dec 2026 - 02 Jan 2027/A_B_C Expenses 30 Dec 2026-02 Jan 2027.xlsx"))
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
