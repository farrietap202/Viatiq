package com.viatiq.app

import com.viatiq.app.excel.EmbeddedExcelImage
import com.viatiq.app.excel.XlsxGenerator
import com.viatiq.app.model.ExcelReportData
import com.viatiq.app.model.ExpenseCategory
import com.viatiq.app.model.InvoiceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream

class XlsxGeneratorTest {

    @Test
    fun groupsSameDayAccountAndRequestIntoSingleSummaryRow() {
        val may20 = LocalDate.of(2026, 5, 20)
        val invoices = listOf(
            InvoiceRecord(
                id = 1,
                date = may20,
                category = ExpenseCategory.DESAYUNO,
                account = "ABBOTT",
                requestCode = "CR-20MAY26-ABBOTT-BF",
                amount = 1294.75
            ),
            InvoiceRecord(
                id = 2,
                date = may20,
                category = ExpenseCategory.ALMUERZO,
                account = "ABBOTT",
                requestCode = "CR-20MAY26-ABBOTT-BF",
                amount = 2112.83
            ),
            InvoiceRecord(
                id = 3,
                date = LocalDate.of(2026, 4, 7),
                category = ExpenseCategory.CENA,
                account = "ABBOTT",
                requestCode = "CR-07ABR26-ABBOTT-BF",
                amount = 2112.83
            )
        )

        val report = ExcelReportData.fromInvoices(invoices)
        assertEquals(2, report.summaryRows.size)
        assertEquals(1294.75, report.totalDesayuno, 0.001)
        assertEquals(2112.83, report.totalAlmuerzo, 0.001)
        assertEquals(2112.83, report.totalCena, 0.001)
        assertEquals(5520.41, report.grandTotal, 0.001)
    }

    @Test
    fun generatesValidThreeSheetOpenXmlZipWithEmbeddedPhotos() {
        val invoices = listOf(
            InvoiceRecord(
                id = 42,
                date = LocalDate.of(2026, 3, 30),
                category = ExpenseCategory.DESAYUNO,
                account = "ABBOTT & CO",
                requestCode = "CR-30MAR26-ABBOTT-BF",
                amount = 1537.87,
                imagePath = "/fake/path.jpg"
            )
        )
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val report = ExcelReportData.fromInvoices(invoices)
        val bytes = XlsxGenerator.generateBytes(
            report = report,
            imagesByRecordId = mapOf(
                42L to EmbeddedExcelImage(jpegBytes = fakeJpeg, widthPx = 800, heightPx = 1200)
            )
        )

        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes()
                entry = zis.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/styles.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet2.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet3.xml"))
        assertTrue(entries.containsKey("xl/worksheets/_rels/sheet3.xml.rels"))
        assertTrue(entries.containsKey("xl/drawings/drawing1.xml"))
        assertTrue(entries.containsKey("xl/drawings/_rels/drawing1.xml.rels"))
        assertTrue(entries.containsKey("xl/media/image1.jpeg"))
        assertEquals(fakeJpeg.size, entries["xl/media/image1.jpeg"]!!.size)

        val contentTypes = entries["[Content_Types].xml"]!!.toString(Charsets.UTF_8)
        assertTrue(contentTypes.contains("Extension=\"jpeg\""))
        assertTrue(contentTypes.contains("/xl/drawings/drawing1.xml"))

        val workbook = entries["xl/workbook.xml"]!!.toString(Charsets.UTF_8)
        assertTrue(workbook.contains("name=\"Fotos facturas\""))

        val sheet1 = entries["xl/worksheets/sheet1.xml"]!!.toString(Charsets.UTF_8)
        assertTrue(sheet1.contains("ABBOTT &amp; CO"))
        assertTrue(sheet1.contains("SUM(D2:D2)"))
        assertTrue(sheet1.contains("SUM(D3:H3)"))
        assertTrue(sheet1.contains("<c r=\"A4\" s=\"10\" t=\"inlineStr\"><is><t xml:space=\"preserve\">Total a pagar</t></is></c>"))

        val sheet3 = entries["xl/worksheets/sheet3.xml"]!!.toString(Charsets.UTF_8)
        assertTrue(sheet3.contains("<drawing r:id=\"rId1\"/>"))

        val drawing1 = entries["xl/drawings/drawing1.xml"]!!.toString(Charsets.UTF_8)
        assertTrue(drawing1.contains("<xdr:oneCellAnchor>"))
        assertTrue(drawing1.contains("r:embed=\"rId1\""))
    }
}
