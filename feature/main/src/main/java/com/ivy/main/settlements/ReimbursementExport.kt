package com.ivy.main.settlements

import com.ivy.data.settlements.ClaimReceipt
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.settlementCurrencyScale
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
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
    val recipient get() = record.balances.first().to ?: "You"
    val owedToOriginalPayer get() = amount(record.balances.drop(1).sumOf { it.outstanding })

    private fun amount(minor: Long) = BigDecimal.valueOf(minor, settlementCurrencyScale(record.currency))
}

internal class ReimbursementExport(private val claims: List<ExportClaim>) {
    private val expenses = listOf(listOf("Date", "Category", "Vendor", "Description", "Payer", "Currency",
        "Claimed", "Received", "Outstanding", "Status", "Tags", "Proof IDs", "Notes", "Claim ID",
        "Reimbursement recipient", "Still owed to original payer")) +
        claims.map { claim ->
            val record = claim.record
            listOf(record.expenseDate ?: Instant.ofEpochMilli(record.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toString(),
                claim.category, record.merchant.orEmpty(), record.title, claim.payer, record.currency,
                claim.claimed, claim.received, claim.outstanding,
                when {
                    record.settled -> "Settled"
                    claim.outstanding.signum() == 0 -> "Reimbursed"
                    record.submitted -> "Submitted"
                    else -> "To submit"
                }, claim.tags, claim.receipts.joinToString { it.proofId }, record.notes, record.id, claim.recipient, claim.owedToOriginalPayer)
        }

    private val proof = listOf(listOf("Proof ID", "Claim ID", "Description", "Evidence file")) +
        claims.flatMap { claim ->
            claim.receipts.map { listOf(it.proofId, claim.record.id, claim.record.title, "evidence/${it.exportName}") }
        }

    private val summary = listOf(listOf("Payer", "Category", "Currency", "Claims", "Claimed", "Received", "Outstanding")) +
        claims.groupBy { Triple(it.payer.lowercase(), it.category, it.record.currency) }
            .toList().sortedWith(compareBy({ it.first.first.lowercase() }, { it.first.second.lowercase() }, { it.first.third }))
            .map { (key, group) ->
                listOf(group.first().payer, key.second, key.third, group.size,
                    group.sumOf { it.claimed }, group.sumOf { it.received }, group.sumOf { it.outstanding })
            }

    fun writeCsv(output: OutputStream) {
        val writer = output.writer(Charsets.UTF_8)
        writer.write("\uFEFF")
        expenses.forEach { row ->
            writer.write(row.joinToString(",") { cell ->
                val value = cell.toString()
                val neutral = if (cell is String && (value.firstOrNull() in listOf('\t', '\r', '\n') ||
                        value.trimStart().firstOrNull() in listOf('=', '+', '-', '@', '＝', '＋', '－', '＠'))) "'$value" else value
                '"' + neutral.replace("\"", "\"\"") + '"'
            })
            writer.write("\r\n")
        }
        writer.flush()
    }

    fun writeExcel(output: OutputStream) {
        val sheets = linkedMapOf("Expenses" to expenses, "Proof register" to proof, "By payer and category" to summary)
        ZipOutputStream(output).use { zip ->
            zip.textEntry("[Content_Types].xml", """
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                ${sheets.keys.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" }}
                </Types>
            """.trimIndent())
            val office = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
            val packageRelationships = "http://schemas.openxmlformats.org/package/2006/relationships"
            zip.textEntry("_rels/.rels", """<Relationships xmlns="$packageRelationships"><Relationship Id="rId1" Type="$office/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            zip.textEntry("xl/workbook.xml", """<workbook xmlns="$SPREADSHEET" xmlns:r="$office"><sheets>""" +
                sheets.keys.mapIndexed { index, name -> """<sheet name="$name" sheetId="${index + 1}" r:id="rId${index + 1}"/>""" }
                    .joinToString("") + "</sheets></workbook>")
            zip.textEntry("xl/_rels/workbook.xml.rels", """<Relationships xmlns="$packageRelationships">""" +
                sheets.keys.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="$office/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" } +
                "</Relationships>")
            sheets.values.forEachIndexed { index, rows ->
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet${index + 1}.xml"))
                val writer = zip.writer(Charsets.UTF_8)
                writer.write("""<worksheet xmlns="$SPREADSHEET"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" state="frozen"/></sheetView></sheetViews><cols>""")
                rows.first().forEachIndexed { i, heading ->
                    val width = when (heading) {
                        "Evidence file", "Proof IDs", "Claim ID" -> 44
                        "Description", "Notes" -> 34
                        "Category", "Vendor", "Payer", "Tags" -> 22
                        else -> 15
                    }
                    writer.write("""<col min="${i + 1}" max="${i + 1}" width="$width" customWidth="1"/>""")
                }
                writer.write("</cols><sheetData>")
                rows.forEachIndexed { rowIndex, row ->
                    writer.write("""<row r="${rowIndex + 1}">""")
                    row.forEachIndexed { columnIndex, cell ->
                        val ref = "${'A' + columnIndex}${rowIndex + 1}"
                        if (cell is Number) writer.write("""<c r="$ref"><v>$cell</v></c>""")
                        else writer.write("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${cell.toString().xmlText()}</t></is></c>""")
                    }
                    writer.write("</row>")
                }
                writer.write("""</sheetData><autoFilter ref="A1:${'A' + rows.first().lastIndex}${rows.size}"/></worksheet>""")
                writer.flush()
                zip.closeEntry()
            }
        }
    }

    suspend fun writeBundle(output: OutputStream, copyReceipt: suspend (String, ClaimReceipt, OutputStream) -> Unit) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("Reimbursements.xlsx"))
            ByteArrayOutputStream().apply(::writeExcel).writeTo(zip)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("Reimbursements.csv"))
            writeCsv(zip)
            zip.closeEntry()
            claims.forEach { claim ->
                claim.receipts.forEach { receipt ->
                    zip.putNextEntry(ZipEntry("evidence/${receipt.exportName}"))
                    copyReceipt(claim.record.id, receipt, zip)
                    zip.closeEntry()
                }
            }
        }
    }

    private fun String.xmlText() = filter { it >= ' ' || it in "\t\n\r" }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun ZipOutputStream.textEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private companion object {
        const val SPREADSHEET = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    }
}
