package com.ivy.main.settlements

import com.ivy.base.file.spreadsheetSafeText
import com.ivy.data.settlements.ClaimReceipt
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.settlementCurrencyScale
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal enum class ClaimExportFormat(val mime: String, val extension: String) {
    EXCEL("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
    CSV("text/csv", "csv"),
    BUNDLE("application/zip", "zip"),
}

internal data class ExportClaim(
    val record: Settlement,
    val category: String,
    val tags: String,
    val receipts: List<ClaimReceipt>,
) {
    val payer: String get() = record.balances.first().from.orEmpty()
    val claimed get() = amount(record.total)
    val outstanding get() = amount(record.balances.first().outstanding)
    val received get() = claimed - outstanding

    private fun amount(minor: Long) = BigDecimal.valueOf(minor, settlementCurrencyScale(record.currency))
}

/**
 * Produces the compact two-sheet expense report and dated evidence tree used by Jvy claims:
 *
 * Root/
 *   <Payer> Expenses <dates>.xlsx
 *   Evidence <dates>/<DD Mon Day>/<Category>/<P## - DD Mon - Category - proof type>.<ext>
 *
 * Values come from the saved claim fields. Proof numbers are assigned in report order so the
 * workbook, proof register and ZIP always reference the same evidence files.
 */
internal class ReimbursementExport(
    private val claims: List<ExportClaim>,
    ownerName: String = "You",
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val sortedClaims = claims.sortedWith(
        compareBy<ExportClaim>({ it.expenseDate(zone) }, { it.record.createdAt }, { it.record.id }),
    )
    private val lines: List<ExpenseLine> = buildLines()
    private val proofs: List<AssignedProof> = assignProofs()
    private val proofIdByDraft: Map<ProofDraft, String> = proofs.associate { it.draft to it.id }
    private val currencies: List<String> = lines.map { it.currency }.distinct().sorted()
    private val mixedCurrencies: Boolean = currencies.size > 1
    private val range: ReportRange = reportRange()
    private val payerLabel: String = cleanFolderPart(reportPayer())
    private val ownerLabel: String = ownerName.trim().ifBlank { "You" }.let(::cleanFolderPart)
    private val rootFolder: String = cleanFolderPart("$ownerLabel x $payerLabel") + " " + range.short
    private val evidenceFolder: String = "Evidence ${range.short}"
    private val workbookName: String = cleanFolderPart("$payerLabel Expenses ${range.file}") + ".xlsx"
    private val expenseTitle: String = "$payerLabel expenses · ${range.display}"
    private val proofTitle: String = "Evidence ${range.short}"

    internal val archiveRootFolder: String get() = rootFolder
    internal val workbookFileName: String get() = workbookName

    internal fun suggestedFileName(format: ClaimExportFormat): String = when (format) {
        ClaimExportFormat.EXCEL -> workbookName
        ClaimExportFormat.CSV -> cleanFolderPart("$payerLabel Expenses ${range.file}") + ".csv"
        ClaimExportFormat.BUNDLE -> "$rootFolder.zip"
    }

    fun writeCsv(output: OutputStream) {
        val writer = output.writer(Charsets.UTF_8)
        writer.write("\uFEFF")
        val header = if (mixedCurrencies) {
            listOf("Date", "Day", "Category", "Vendor", "Description", "Amount", "Currency", "Proof IDs")
        } else {
            val amountHeading = currencies.singleOrNull()?.let { "Amount ($it)" } ?: "Amount"
            listOf("Date", "Day", "Category", "Vendor", "Description", amountHeading, "Proof IDs")
        }
        writer.write(header.joinToString(",") { csvCell(it) })
        writer.write("\r\n")
        lines.forEach { line ->
            val proofIds = line.drafts.mapNotNull(proofIdByDraft::get).joinToString(", ")
            val row = if (mixedCurrencies) {
                listOf(line.date.toString(), line.day, line.category, line.vendor, line.description,
                    amountText(line.amountMinor, line.currency), line.currency, proofIds)
            } else {
                listOf(line.date.toString(), line.day, line.category, line.vendor, line.description,
                    amountText(line.amountMinor, line.currency), proofIds)
            }
            writer.write(row.joinToString(",") { csvCell(it) })
            writer.write("\r\n")
        }
        writer.flush()
    }

    fun writeExcel(output: OutputStream) {
        ZipOutputStream(output).use { zip ->
            zip.textEntry("[Content_Types].xml", contentTypes())
            zip.textEntry("_rels/.rels", """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="$OFFICE/officeDocument" Target="xl/workbook.xml"/>
                <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
                <Relationship Id="rId3" Type="$OFFICE/extended-properties" Target="docProps/app.xml"/>
                </Relationships>
            """.trimIndent())
            zip.textEntry("docProps/core.xml", coreProps())
            zip.textEntry("docProps/app.xml", """<Properties xmlns="$OFFICE/extended-properties"><Application>Jvy Wallet</Application><AppVersion>1.0</AppVersion></Properties>""")
            zip.textEntry("xl/workbook.xml", """<workbook xmlns="$SPREADSHEET" xmlns:r="$OFFICE"><sheets><sheet name="Expenses" sheetId="1" r:id="rId1"/><sheet name="Proof register" sheetId="2" r:id="rId2"/></sheets></workbook>""")
            zip.textEntry("xl/_rels/workbook.xml.rels", """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="$OFFICE/worksheet" Target="worksheets/sheet1.xml"/>
                <Relationship Id="rId2" Type="$OFFICE/worksheet" Target="worksheets/sheet2.xml"/>
                <Relationship Id="rId3" Type="$OFFICE/styles" Target="styles.xml"/>
                </Relationships>
            """.trimIndent())
            zip.textEntry("xl/styles.xml", STYLES)
            zip.textEntry("xl/worksheets/sheet1.xml", expensesSheetXml())
            zip.textEntry("xl/worksheets/sheet2.xml", proofSheetXml())
        }
    }

    suspend fun writeBundle(output: OutputStream, copyReceipt: suspend (String, ClaimReceipt, OutputStream) -> Unit) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("$rootFolder/$workbookName"))
            ByteArrayOutputStream().apply(::writeExcel).writeTo(zip)
            zip.closeEntry()
            proofs.forEach { proof ->
                val path = "$rootFolder/$evidenceFolder/${proof.subfolder}/${proof.fileName}"
                zip.putNextEntry(ZipEntry(path))
                copyReceipt(proof.draft.claim.record.id, proof.draft.receipt, zip)
                zip.closeEntry()
            }
        }
    }

    private fun buildLines(): List<ExpenseLine> = buildList {
        data class PendingLine(
            val slot: Int,
            val claimOrder: Int,
            val lineOrder: Int,
            val claimCreatedAt: Long,
            val line: ExpenseLine,
        )

        val byDate = sortedClaims.groupBy { it.expenseDate(zone) }
        byDate.toSortedMap().forEach { (date, dayClaims) ->
            val day = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
            val categories = dayClaims.associateWith(::categoryLabel)
            val hasFood = categories.values.any { it.equals("Food", true) }
            val hasFuel = categories.values.any { it.equals("Fuel", true) }
            val hasGift = categories.values.any { it.equals("Gift", true) }
            val pending = mutableListOf<PendingLine>()
            dayClaims.forEachIndexed { claimIndex, claim ->
                val category = categories.getValue(claim)
                val vendor = vendorLabel(claim, category)
                val title = claim.record.title.trim()
                // Documents come first inside a claim, then receipt images in attachment order.
                val drafts = claim.receipts
                    .sortedBy { if (it.isPdf) 0 else 1 }
                    .map { ProofDraft(claim, it, date, day, category, vendor) }
                fun add(slot: Int, lineOrder: Int, description: String, amount: Long, lineDrafts: List<ProofDraft>) {
                    pending += PendingLine(slot, claimIndex, lineOrder, claim.record.createdAt,
                        ExpenseLine(date, day, category, vendor, description, amount, claim.record.currency, lineDrafts))
                }
                when {
                    category.equals("Toll", true) && drafts.size > 1 -> {
                        // A toll claim bundling several passes is split into morning/evening lines.
                        val amounts = splitMinorUnits(claim.record.total, drafts.size)
                        drafts.forEachIndexed { index, draft ->
                            val slot = when (index) {
                                0 -> 10
                                drafts.lastIndex -> 30
                                else -> 20
                            }
                            val description = if (drafts.size == 2) {
                                if (index == 0) "Toll pass 1 (morning)" else "Toll pass 2 (evening)"
                            } else {
                                "${title.ifBlank { "Toll" }} pass ${index + 1}"
                            }
                            add(slot, index, description, amounts[index], listOf(draft))
                        }
                    }
                    category.equals("Toll", true) -> {
                        val morning = hasFuel || (!hasFood && !hasGift)
                        val description = if (drafts.isEmpty()) title else {
                            if (morning) "Toll pass (morning)" else "Toll pass (evening)"
                        }
                        add(if (morning) 10 else 40, 0, description, claim.record.total, drafts)
                    }
                    else -> {
                        val slot = when {
                            category.equals("Food", true) -> 20
                            category.equals("Gift", true) -> 25
                            category.equals("Fuel", true) -> 40
                            else -> 20
                        }
                        add(slot, 0, descriptionFor(claim, category, vendor, title), claim.record.total, drafts)
                    }
                }
            }
            pending.sortedWith(
                compareBy<PendingLine> { it.slot }
                    .thenBy { it.claimCreatedAt }
                    .thenBy { it.claimOrder }
                    .thenBy { it.lineOrder },
            ).forEach { add(it.line) }
        }
    }

    private fun descriptionFor(claim: ExportClaim, category: String, vendor: String, title: String): String = when {
        category.equals("Food", true) &&
            Regex("\\b(lunch|breakfast|dinner|food)\\b", RegexOption.IGNORE_CASE).containsMatchIn(title) -> "Food"
        category.equals("Fuel", true) && vendor.isNotBlank() -> "Fuel - $vendor"
        category.equals("Gift", true) -> {
            val cleaned = Regex("secret\\s+santa", RegexOption.IGNORE_CASE).replace(title, "Secret Santa").trim()
            if (cleaned.lowercase(Locale.ENGLISH).contains("gift")) cleaned else "$cleaned gift".trim()
        }
        else -> title
    }

    private fun assignProofs(): List<AssignedProof> {
        val drafts = lines.flatMap { it.drafts }
        val width = maxOf(2, drafts.size.toString().length)
        return drafts.mapIndexed { index, draft ->
            val id = "P" + (index + 1).toString().padStart(width, '0')
            val proofType = proofType(draft)
            val extension = exportExtension(draft.receipt)
            val shortDate = draft.date.format(SHORT_DAY_MONTH)
            val category = cleanFilePart(draft.category)
            val file = "${id} - $shortDate - $category - ${cleanFilePart(proofType)}.$extension"
            val subfolder = "$shortDate ${draft.day}/${cleanFolderPart(draft.category)}"
            AssignedProof(id, draft, proofType, subfolder, file)
        }
    }

    private fun categoryLabel(claim: ExportClaim): String {
        val raw = claim.category.trim()
        val title = claim.record.title.trim()
        val lowerTitle = title.lowercase(Locale.ENGLISH)
        val unnamed = raw.isBlank() || raw.equals("Uncategorized", true) || raw.equals("Uncategorised", true)
        val base = if (unnamed) {
            when {
                "toll" in lowerTitle -> "Toll"
                lowerTitle.startsWith("fuel") -> "Fuel"
                "gift" in lowerTitle || "secret santa" in lowerTitle -> "Gift"
                title.isNotEmpty() && title.split(Regex("\\s+")).size == 1 -> title
                else -> "Uncategorized"
            }
        } else {
            raw.replace(Regex("\\s*&\\s*(Drinks|Dining)$", RegexOption.IGNORE_CASE), "").trim()
        }
        return if ((base.equals("Transport", true) || base.equals("Travel", true)) &&
            lowerTitle.startsWith("fuel")
        ) "Fuel" else base
    }

    private fun vendorLabel(claim: ExportClaim, category: String): String {
        claim.record.merchant?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val receiptNames = claim.receipts.joinToString(" ") { it.filenameStem }.lowercase(Locale.ENGLISH)
        return when {
            "noon" in receiptNames -> "noon"
            "enoc" in receiptNames -> "ENOC"
            "darb" in receiptNames -> "DARB"
            "rattan" in receiptNames -> "Rattan Art & Design"
            category.equals("Toll", true) -> "DARB"
            category.equals("Fuel", true) -> "ENOC"
            else -> ""
        }
    }

    private fun proofType(draft: ProofDraft): String {
        val receipt = draft.receipt
        val stem = receipt.filenameStem.lowercase(Locale.ENGLISH)
        val vendor = draft.vendor
        return when {
            receipt.isPdf && "noon" in stem -> "noon PDF"
            receipt.isPdf && vendor.isNotBlank() -> "$vendor paid invoice"
            receipt.isPdf -> "PDF proof"
            "tabby" in stem -> "Tabby screenshot"
            "samsung" in stem && "wallet" in stem -> "Samsung Wallet receipt"
            vendor.equals("ENOC", true) && "enoc" in stem -> "ENOC app screenshot"
            vendor.equals("ENOC", true) -> "ENOC card terminal slip"
            vendor.isNotBlank() -> "$vendor screenshot"
            else -> "Image proof"
        }
    }

    private fun expensesSheetXml(): String {
        val headers = if (mixedCurrencies) {
            listOf("Date", "Day", "Category", "Vendor", "Description", "Amount", "Currency", "Proof IDs")
        } else {
            val amountHeading = currencies.singleOrNull()?.let { "Amount ($it)" } ?: "Amount"
            listOf("Date", "Day", "Category", "Vendor", "Description", amountHeading, "Proof IDs")
        }
        val widths = if (mixedCurrencies) {
            listOf(13.0, 7.25, 10.63000011444092, 20.0, 23.75, 13.13000011444092, 12.75, 22.0)
        } else {
            listOf(13.0, 7.25, 10.63000011444092, 20.0, 23.75, 13.13000011444092, 12.75)
        }
        val lastColumn = columnName(headers.lastIndex)
        val totalStart = 4 + lines.size
        val totalRows = if (mixedCurrencies) currencies.size else 1
        val lastRow = totalStart + totalRows - 1
        val xml = StringBuilder()
        xml.append(worksheetOpen("A1:$lastColumn$lastRow", widths))
        xml.append("""<row r="1" ht="25" customHeight="1">""")
        xml.append(inlineCell("A1", 2, expenseTitle))
        xml.append("</row>")
        xml.append("""<row r="3" ht="24" customHeight="1">""")
        headers.forEachIndexed { index, heading ->
            xml.append(inlineCell("${columnName(index)}3", 5, heading))
        }
        xml.append("</row>")
        lines.forEachIndexed { index, line ->
            val row = 4 + index
            val shaded = row % 2 == 0
            val textStyle = if (shaded) 6 else 0
            val dateStyle = if (shaded) 12 else 14
            val amountStyle = if (shaded) 13 else 15
            xml.append("""<row r="$row" ht="20" customHeight="1">""")
            xml.append(numberCell("A$row", dateStyle, excelDate(line.date).toString()))
            xml.append(inlineCell("B$row", textStyle, line.day))
            xml.append(inlineCell("C$row", textStyle, line.category))
            xml.append(inlineCell("D$row", textStyle, line.vendor))
            xml.append(inlineCell("E$row", textStyle, line.description))
            xml.append(numberCell("F$row", amountStyle, amountText(line.amountMinor, line.currency)))
            if (mixedCurrencies) {
                xml.append(inlineCell("G$row", textStyle, line.currency))
                xml.append(inlineCell("H$row", textStyle, line.drafts.mapNotNull(proofIdByDraft::get).joinToString(", ")))
            } else {
                xml.append(inlineCell("G$row", textStyle, line.drafts.mapNotNull(proofIdByDraft::get).joinToString(", ")))
            }
            xml.append("</row>")
        }
        if (mixedCurrencies) {
            currencies.forEachIndexed { index, currency ->
                val row = totalStart + index
                val minor = lines.filter { it.currency == currency }.sumOf { it.amountMinor }
                xml.append("""<row r="$row">""")
                xml.append(inlineCell("E$row", 1, "Total claimed ($currency)"))
                xml.append(numberCell("F$row", 16, amountText(minor, currency)))
                xml.append("</row>")
            }
        } else {
            val currency = currencies.singleOrNull()
            val lastDataRow = 3 + lines.size
            val total = currency?.let { c -> lines.sumOf { it.amountMinor }.let { minorToDecimal(it, c) } } ?: BigDecimal.ZERO
            xml.append("""<row r="$totalStart">""")
            xml.append(inlineCell("E$totalStart", 1, "Total claimed"))
            xml.append(formulaCell("F$totalStart", 16, "SUM(F4:F$lastDataRow)", total.toPlainString()))
            xml.append("</row>")
        }
        xml.append("</sheetData><pageMargins left=\"0.7\" right=\"0.7\" top=\"0.75\" bottom=\"0.75\" header=\"0.3\" footer=\"0.3\"/></worksheet>")
        return xml.toString()
    }

    private fun proofSheetXml(): String {
        val lastRow = 3 + proofs.size
        val xml = StringBuilder()
        xml.append(worksheetOpen("A1:D$lastRow", listOf(10.0, 24.0, 18.75, 54.0)))
        xml.append("""<row r="1" ht="25" customHeight="1">""")
        xml.append(inlineCell("A1", 2, proofTitle))
        xml.append("</row>")
        xml.append("""<row r="3" ht="24" customHeight="1">""")
        listOf("Proof ID", "Proof type", "Evidence subfolder", "File name").forEachIndexed { index, heading ->
            xml.append(inlineCell("${columnName(index)}3", 5, heading))
        }
        xml.append("</row>")
        proofs.forEachIndexed { index, proof ->
            val row = 4 + index
            val style = if (row % 2 == 0) 6 else 0
            xml.append("""<row r="$row" ht="20" customHeight="1">""")
            xml.append(inlineCell("A$row", style, proof.id))
            xml.append(inlineCell("B$row", style, proof.proofType))
            xml.append(inlineCell("C$row", style, proof.subfolder))
            xml.append(inlineCell("D$row", style, proof.fileName))
            xml.append("</row>")
        }
        xml.append("</sheetData><pageMargins left=\"0.7\" right=\"0.7\" top=\"0.75\" bottom=\"0.75\" header=\"0.3\" footer=\"0.3\"/></worksheet>")
        return xml.toString()
    }

    private fun worksheetOpen(dimension: String, widths: List<Double>): String = buildString {
        append("""<worksheet xmlns="$SPREADSHEET"><sheetPr><outlinePr summaryBelow="1" summaryRight="1"/><pageSetUpPr/></sheetPr>""")
        append("""<dimension ref="$dimension"/>""")
        append("""<sheetViews><sheetView showGridLines="0" workbookViewId="0"><pane ySplit="3" topLeftCell="A4" activePane="bottomLeft" state="frozen"/><selection activeCell="A1" sqref="A1"/></sheetView></sheetViews>""")
        append("""<sheetFormatPr baseColWidth="8" defaultRowHeight="15"/><cols>""")
        widths.forEachIndexed { index, width ->
            append("""<col width="$width" customWidth="1" min="${index + 1}" max="${index + 1}"/>""")
        }
        append("</cols><sheetData>")
    }

    private fun contentTypes(): String = buildString {
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("""<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
        append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
        append("</Types>")
    }

    private fun coreProps(): String {
        val now = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()
        return """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:creator>Jvy Wallet</dc:creator><dc:title>${expenseTitle.xmlText()}</dc:title><dcterms:created xsi:type="dcterms:W3CDTF">$now</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">$now</dcterms:modified></cp:coreProperties>"""
    }

    private fun reportPayer(): String {
        val payers = claims.map { it.payer.trim() }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ENGLISH) }
        return when (payers.size) {
            0 -> "Reimbursements"
            1 -> payers.single()
            else -> "Multiple payers"
        }
    }

    private fun reportRange(): ReportRange {
        val dates = sortedClaims.map { it.expenseDate(zone) }.ifEmpty { listOf(LocalDate.now(zone)) }
        val start = dates.first()
        val end = dates.last()
        val shortStart = start.format(DAY_MONTH)
        val shortEnd = end.format(DAY_MONTH)
        val sameYear = start.year == end.year
        val sameDate = start == end
        return when {
            sameDate -> ReportRange(shortStart, "${shortStart} ${start.year}", shortStart)
            sameYear -> ReportRange("$shortStart - $shortEnd", "$shortStart-$shortEnd ${start.year}",
                "$shortStart – $shortEnd ${start.year}")
            else -> {
                val longStart = start.format(DAY_MONTH_YEAR)
                val longEnd = end.format(DAY_MONTH_YEAR)
                ReportRange("$longStart - $longEnd", "$longStart-$longEnd", "$longStart – $longEnd")
            }
        }
    }

    private fun ExportClaim.expenseDate(zone: ZoneId): LocalDate =
        record.expenseDate?.let(LocalDate::parse)
            ?: Instant.ofEpochMilli(record.createdAt).atZone(zone).toLocalDate()

    private data class ProofDraft(
        val claim: ExportClaim,
        val receipt: ClaimReceipt,
        val date: LocalDate,
        val day: String,
        val category: String,
        val vendor: String,
    )

    private data class ExpenseLine(
        val date: LocalDate,
        val day: String,
        val category: String,
        val vendor: String,
        val description: String,
        val amountMinor: Long,
        val currency: String,
        val drafts: List<ProofDraft>,
    )

    private data class AssignedProof(
        val id: String,
        val draft: ProofDraft,
        val proofType: String,
        val subfolder: String,
        val fileName: String,
    )

    private data class ReportRange(val short: String, val file: String, val display: String)

    private companion object {
        const val SPREADSHEET = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        const val OFFICE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

        val DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)
        val SHORT_DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)
        val DAY_MONTH_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)


        val STYLES = """
            <styleSheet xmlns="$SPREADSHEET">
            <numFmts count="2"><numFmt numFmtId="164" formatCode="dd-mmm-yyyy"/><numFmt numFmtId="165" formatCode="yyyy-mm-dd h:mm:ss"/></numFmts>
            <fonts count="5">
            <font><name val="Carlito"/><sz val="11"/></font>
            <font><name val="Carlito"/><b val="1"/><sz val="11"/></font>
            <font><name val="Carlito"/><b val="1"/><sz val="15"/></font>
            <font><name val="Carlito"/><color rgb="FFFFFFFF"/><sz val="11"/></font>
            <font><name val="Carlito"/><b val="1"/><color rgb="FFFFFFFF"/><sz val="11"/></font>
            </fonts>
            <fills count="4">
            <fill><patternFill/></fill>
            <fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FF19324B"/></patternFill></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFEEF3F8"/></patternFill></fill>
            </fills>
            <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
            <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
            <cellXfs count="17">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="0" fontId="1" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="0" fontId="2" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="0" fontId="0" fillId="2" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="0" fontId="3" fillId="2" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="0" fontId="4" fillId="2" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="0" fontId="0" fillId="3" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="164" fontId="0" fillId="3" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="164" fontId="0" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="4" fontId="0" fillId="3" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="4" fontId="0" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="4" fontId="1" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="164" fontId="0" fillId="3" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="4" fontId="0" fillId="3" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="164" fontId="0" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="4" fontId="0" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            <xf numFmtId="4" fontId="1" fillId="0" borderId="0" pivotButton="0" quotePrefix="0" xfId="0"/>
            </cellXfs>
            <cellStyles count="1"><cellStyle name="Normal" xfId="0"/></cellStyles>
            </styleSheet>
        """.trimIndent()

        fun splitMinorUnits(total: Long, count: Int): List<Long> {
            require(count > 0)
            val base = total / count
            val remainder = (total % count).toInt()
            return List(count) { index -> base + if (index < remainder) 1 else 0 }
        }

        fun minorToDecimal(minor: Long, currency: String): BigDecimal =
            BigDecimal.valueOf(minor, settlementCurrencyScale(currency))

        fun amountText(minor: Long, currency: String): String =
            minorToDecimal(minor, currency).stripTrailingZeros().toPlainString()

        fun exportExtension(receipt: ClaimReceipt): String =
            if (receipt.isImage) "jpeg" else receipt.extension.lowercase(Locale.ENGLISH)

        fun excelDate(date: LocalDate): Long =
            ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), date)

        fun cleanFolderPart(value: String): String =
            value.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
                .replace(Regex("\\s+"), " ").trim().trimEnd('.').ifBlank { "_" }

        fun cleanFilePart(value: String): String =
            cleanFolderPart(value).take(80).trim().ifBlank { "_" }

        fun columnName(index: Int): String {
            var value = index
            val result = StringBuilder()
            while (true) {
                result.insert(0, ('A' + value % 26))
                value = value / 26 - 1
                if (value < 0) break
            }
            return result.toString()
        }

        fun inlineCell(ref: String, style: Int, value: String): String {
            val styleAttr = if (style != 0) " s=\"$style\"" else ""
            return if (value.isEmpty()) {
                """<c r="$ref"$styleAttr/>"""
            } else {
                """<c r="$ref"$styleAttr t="inlineStr"><is><t xml:space="preserve">${value.xmlText()}</t></is></c>"""
            }
        }

        fun numberCell(ref: String, style: Int, value: String): String =
            """<c r="$ref" s="$style"><v>${value.xmlText()}</v></c>"""

        fun formulaCell(ref: String, style: Int, formula: String, cached: String): String =
            """<c r="$ref" s="$style"><f>${formula.xmlText()}</f><v>${cached.xmlText()}</v></c>"""

        fun csvCell(value: Any): String {
            val raw = value.toString()
            val neutral = if (value is String) spreadsheetSafeText(raw) else raw
            return '"' + neutral.replace("\"", "\"\"") + '"'
        }

        fun String.xmlText(): String = filter { it == '\t' || it == '\n' || it == '\r' || it >= ' ' }
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    }
}

/** File-picker suggestion for the current selection; keeps report name, owner/payer and date range in sync. */
internal fun reimbursementExportFileName(
    ids: List<String>,
    format: ClaimExportFormat,
    records: List<Settlement>,
    categories: Map<String, String>,
    ownerName: String,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val selectedIds = ids.toSet()
    val selected = records.filter { it.kind == SettlementKind.REIMBURSEMENT && it.id in selectedIds }
        .map { ExportClaim(it, it.categoryId?.let(categories::get) ?: "Uncategorized", "", emptyList()) }
    if (selected.isEmpty()) return "JvyReimbursements_${LocalDate.now(zone)}.${format.extension}"
    return ReimbursementExport(selected, ownerName, zone).suggestedFileName(format)
}

private fun ZipOutputStream.textEntry(name: String, content: String) {
    putNextEntry(ZipEntry(name))
    write(content.toByteArray(Charsets.UTF_8))
    closeEntry()
}
