package com.viatiq.app.excel

import com.viatiq.app.model.DateFormats
import com.viatiq.app.model.ExcelReportData
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin OpenXML (.xlsx) generator — zero heavy POI dependency, tiny APK size,
 * 100% compatible with Microsoft Excel, Google Sheets, WPS Office, and LibreOffice.
 *
 * Sheet 1 ("Reporte Viáticos"): Exact match to the user's spreadsheet template:
 *   Cuenta | Request | fecha | Desayuno | Almuerzo | Cena | Parqueo | Estadía
 *   ...grouped rows sorted by date...
 *   Totales       | =SUM(...) for each column
 *   Total a pagar | =SUM(D_tot:H_tot)
 *
 * Sheet 2 ("Detalle"): Individual captured invoice audit log.
 */
object XlsxGenerator {

    fun generateToFile(report: ExcelReportData, outputFile: File): File {
        outputFile.parentFile?.mkdirs()
        val bytes = generateBytes(report)
        FileOutputStream(outputFile).use { it.write(bytes) }
        return outputFile
    }

    fun generateBytes(report: ExcelReportData): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.writeTextEntry("[Content_Types].xml", contentTypesXml())
            zip.writeTextEntry("_rels/.rels", rootRelsXml())
            zip.writeTextEntry("xl/workbook.xml", workbookXml())
            zip.writeTextEntry("xl/_rels/workbook.xml.rels", workbookRelsXml())
            zip.writeTextEntry("xl/styles.xml", stylesXml())
            zip.writeTextEntry("xl/worksheets/sheet1.xml", summarySheetXml(report))
            zip.writeTextEntry("xl/worksheets/sheet2.xml", detailSheetXml(report))
        }
        return baos.toByteArray()
    }

    private fun ZipOutputStream.writeTextEntry(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun contentTypesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbookXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Reporte Viáticos" sheetId="1" r:id="rId1"/>
    <sheet name="Detalle Facturas" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>"""

    private fun workbookRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    /**
     * Style indices (cellXfs):
     *  0 = Default
     *  1 = Header (Navy #0B1F3A fill, bold white, thin border, left/center)
     *  2 = Body text left (white, thin border)
     *  3 = Body text left zebra (#F3F7FA, thin border)
     *  4 = Body date right (white, thin border)
     *  5 = Body date right zebra (#F3F7FA, thin border)
     *  6 = Body amount #,##0.00 (white, thin border, right)
     *  7 = Body amount #,##0.00 zebra (#F3F7FA, thin border, right)
     *  8 = Totales label (soft teal-gray #E2EDF2, bold navy, right, thin border)
     *  9 = Totales amount #,##0.00 (#E2EDF2, bold navy, right, thin border)
     * 10 = Total a pagar label (deep teal #0D6B68, bold white, right, thin border)
     * 11 = Total a pagar amount #,##0.00 (#0B1F3A, bold white, right, thin border)
     */
    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="1">
    <numFmt numFmtId="164" formatCode="#,##0.00"/>
  </numFmts>
  <fonts count="4">
    <font><sz val="11"/><name val="Calibri"/><color rgb="FF1E293B"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/><color rgb="FF0B1F3A"/></font>
    <font><b/><sz val="12"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font>
  </fonts>
  <fills count="6">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0B1F3A"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF3F7FA"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE2EDF2"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0D6B68"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFCBD5E1"/></left>
      <right style="thin"><color rgb="FFCBD5E1"/></right>
      <top style="thin"><color rgb="FFCBD5E1"/></top>
      <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="12">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="left" vertical="center"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="left" vertical="center"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="left" vertical="center"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center"/>
    </xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center"/>
    </xf>
    <xf numFmtId="164" fontId="0" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center"/>
    </xf>
    <xf numFmtId="0" fontId="2" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center"/>
    </xf>
    <xf numFmtId="164" fontId="2" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center"/>
    </xf>
    <xf numFmtId="0" fontId="3" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center"/>
    </xf>
    <xf numFmtId="164" fontId="3" fillId="2" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="right" vertical="center"/>
    </xf>
  </cellXfs>
</styleSheet>"""

    private fun summarySheetXml(report: ExcelReportData): String {
        val sb = StringBuilder()
        val dataCount = report.summaryRows.size
        val lastDataRow = 1 + dataCount
        val totalsRow = lastDataRow + 1
        val grandTotalRow = totalsRow + 1

        sb.append(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetViews>
    <sheetView workbookViewId="0">
      <pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>
    </sheetView>
  </sheetViews>
  <cols>
    <col min="1" max="1" width="16" customWidth="1"/>
    <col min="2" max="2" width="28" customWidth="1"/>
    <col min="3" max="3" width="14" customWidth="1"/>
    <col min="4" max="8" width="15" customWidth="1"/>
  </cols>
  <sheetData>"""
        )

        // Header row (matches screenshot exact order + Parqueo + Estadía)
        sb.append("\n    <row r=\"1\" ht=\"26\" customHeight=\"1\">")
        val headers = listOf("Cuenta", "Request", "fecha", "Desayuno", "Almuerzo", "Cena", "Parqueo", "Estadía")
        headers.forEachIndexed { idx, label ->
            val col = colLetter(idx)
            sb.append(inlineStrCell("${col}1", 1, label))
        }
        sb.append("</row>")

        // Data rows
        report.summaryRows.forEachIndexed { i, row ->
            val r = i + 2
            val zebra = i % 2 == 1
            val textStyle = if (zebra) 3 else 2
            val dateStyle = if (zebra) 5 else 4
            val numStyle = if (zebra) 7 else 6

            sb.append("\n    <row r=\"$r\" ht=\"21\" customHeight=\"1\">")
            sb.append(inlineStrCell("A$r", textStyle, row.account))
            sb.append(inlineStrCell("B$r", textStyle, row.requestCode))
            sb.append(inlineStrCell("C$r", dateStyle, DateFormats.toExcelShortDate(row.date)))
            sb.append(optionalNumberCell("D$r", numStyle, row.desayuno))
            sb.append(optionalNumberCell("E$r", numStyle, row.almuerzo))
            sb.append(optionalNumberCell("F$r", numStyle, row.cena))
            sb.append(optionalNumberCell("G$r", numStyle, row.parqueo))
            sb.append(optionalNumberCell("H$r", numStyle, row.estadia))
            sb.append("</row>")
        }

        // Totales row with dynamic Excel SUM formulas + cached values
        sb.append("\n    <row r=\"$totalsRow\" ht=\"23\" customHeight=\"1\">")
        sb.append(inlineStrCell("A$totalsRow", 8, ""))
        sb.append(inlineStrCell("B$totalsRow", 8, ""))
        sb.append(inlineStrCell("C$totalsRow", 8, "Totales"))

        val categoryCols = listOf(
            "D" to report.totalDesayuno,
            "E" to report.totalAlmuerzo,
            "F" to report.totalCena,
            "G" to report.totalParqueo,
            "H" to report.totalEstadia
        )
        categoryCols.forEach { (col, cachedTotal) ->
            if (dataCount > 0) {
                sb.append(formulaCell("$col$totalsRow", 9, "SUM(${col}2:${col}$lastDataRow)", cachedTotal))
            } else {
                sb.append(numberCell("$col$totalsRow", 9, 0.0))
            }
        }
        sb.append("</row>")

        // Total a pagar row (merged A..C -> value MUST live in top-left cell A per OOXML spec)
        sb.append("\n    <row r=\"$grandTotalRow\" ht=\"26\" customHeight=\"1\">")
        sb.append(inlineStrCell("A$grandTotalRow", 10, "Total a pagar"))
        sb.append(inlineStrCell("B$grandTotalRow", 10, ""))
        sb.append(inlineStrCell("C$grandTotalRow", 10, ""))
        sb.append(formulaCell("D$grandTotalRow", 11, "SUM(D$totalsRow:H$totalsRow)", report.grandTotal))
        sb.append(inlineStrCell("E$grandTotalRow", 10, ""))
        sb.append(inlineStrCell("F$grandTotalRow", 10, ""))
        sb.append(inlineStrCell("G$grandTotalRow", 10, ""))
        sb.append(inlineStrCell("H$grandTotalRow", 10, ""))
        sb.append("</row>")

        sb.append(
            """
  </sheetData>
  <mergeCells count="2">
    <mergeCell ref="A$grandTotalRow:C$grandTotalRow"/>
    <mergeCell ref="A$totalsRow:B$totalsRow"/>
  </mergeCells>
  <pageSetup orientation="landscape" fitToWidth="1" fitToHeight="0"/>
</worksheet>"""
        )
        return sb.toString()
    }

    private fun detailSheetXml(report: ExcelReportData): String {
        val sb = StringBuilder()
        val dataCount = report.detailRecords.size
        val totalsRow = 2 + dataCount

        sb.append(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetViews>
    <sheetView workbookViewId="0">
      <pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>
    </sheetView>
  </sheetViews>
  <cols>
    <col min="1" max="1" width="14" customWidth="1"/>
    <col min="2" max="2" width="16" customWidth="1"/>
    <col min="3" max="3" width="28" customWidth="1"/>
    <col min="4" max="4" width="15" customWidth="1"/>
    <col min="5" max="5" width="15" customWidth="1"/>
    <col min="6" max="6" width="32" customWidth="1"/>
    <col min="7" max="7" width="16" customWidth="1"/>
  </cols>
  <sheetData>"""
        )

        sb.append("\n    <row r=\"1\" ht=\"26\" customHeight=\"1\">")
        listOf("Fecha", "Cuenta", "Request", "Categoría", "Monto", "Nota / Comercio", "Origen Fecha").forEachIndexed { idx, label ->
            sb.append(inlineStrCell("${colLetter(idx)}1", 1, label))
        }
        sb.append("</row>")

        report.detailRecords.forEachIndexed { i, rec ->
            val r = i + 2
            val zebra = i % 2 == 1
            val textStyle = if (zebra) 3 else 2
            val dateStyle = if (zebra) 5 else 4
            val numStyle = if (zebra) 7 else 6

            sb.append("\n    <row r=\"$r\" ht=\"21\" customHeight=\"1\">")
            sb.append(inlineStrCell("A$r", dateStyle, DateFormats.toDisplayDate(rec.date)))
            sb.append(inlineStrCell("B$r", textStyle, rec.account))
            sb.append(inlineStrCell("C$r", textStyle, rec.requestCode))
            sb.append(inlineStrCell("D$r", textStyle, rec.category.label))
            sb.append(numberCell("E$r", numStyle, rec.amount))
            sb.append(inlineStrCell("F$r", textStyle, rec.note))
            sb.append(inlineStrCell("G$r", textStyle, if (rec.dateAutoDetected) "OCR Auto" else "Manual / Hoy"))
            sb.append("</row>")
        }

        sb.append("\n    <row r=\"$totalsRow\" ht=\"24\" customHeight=\"1\">")
        sb.append(inlineStrCell("A$totalsRow", 10, ""))
        sb.append(inlineStrCell("B$totalsRow", 10, ""))
        sb.append(inlineStrCell("C$totalsRow", 10, ""))
        sb.append(inlineStrCell("D$totalsRow", 10, "Total"))
        if (dataCount > 0) {
            sb.append(formulaCell("E$totalsRow", 11, "SUM(E2:E${totalsRow - 1})", report.grandTotal))
        } else {
            sb.append(numberCell("E$totalsRow", 11, 0.0))
        }
        sb.append(inlineStrCell("F$totalsRow", 10, ""))
        sb.append(inlineStrCell("G$totalsRow", 10, ""))
        sb.append("</row>")

        sb.append(
            """
  </sheetData>
  <pageSetup orientation="landscape" fitToWidth="1" fitToHeight="0"/>
</worksheet>"""
        )
        return sb.toString()
    }

    private fun inlineStrCell(ref: String, style: Int, value: String): String =
        "<c r=\"$ref\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${escapeXml(value)}</t></is></c>"

    private fun optionalNumberCell(ref: String, style: Int, value: Double): String =
        if (value == 0.0) {
            "<c r=\"$ref\" s=\"$style\"/>"
        } else {
            numberCell(ref, style, value)
        }

    private fun numberCell(ref: String, style: Int, value: Double): String =
        "<c r=\"$ref\" s=\"$style\"><v>${formatXmlDouble(value)}</v></c>"

    private fun formulaCell(ref: String, style: Int, formula: String, cachedValue: Double): String =
        "<c r=\"$ref\" s=\"$style\"><f>$formula</f><v>${formatXmlDouble(cachedValue)}</v></c>"

    private fun formatXmlDouble(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun colLetter(index: Int): String = ('A'.code + index).toChar().toString()

    internal fun escapeXml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                '\t', '\n', '\r' -> append(' ')
                else -> if (ch.code >= 0x20) append(ch)
            }
        }
    }
}
