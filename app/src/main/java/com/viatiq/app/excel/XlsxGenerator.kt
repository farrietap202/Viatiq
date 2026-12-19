package com.viatiq.app.excel

import com.viatiq.app.model.DateFormats
import com.viatiq.app.model.ExcelReportData
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** JPEG image bytes + pixel dimensions for embedding inside sheet 3 ("Fotos facturas"). */
data class EmbeddedExcelImage(
    val jpegBytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int
)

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
 * Sheet 2 ("Detalle Facturas"): Individual captured invoice audit log.
 *
 * Sheet 3 ("Fotos facturas"): Receipt metadata + real embedded JPEG photographs
 *   anchored cleanly inside column G with preserved aspect ratio.
 */
object XlsxGenerator {

    private const val EMU_PER_POINT = 12_700L
    private const val PHOTO_MAX_WIDTH_PT = 260.0
    private const val PHOTO_MAX_HEIGHT_PT = 240.0
    private const val PHOTO_PADDING_PT = 10L
    private const val PHOTO_COL_INDEX_ZERO_BASED = 6 // Column G

    fun generateToFile(
        report: ExcelReportData,
        outputFile: File,
        imagesByRecordId: Map<Long, EmbeddedExcelImage> = emptyMap()
    ): File {
        outputFile.parentFile?.mkdirs()
        val bytes = generateBytes(report, imagesByRecordId)
        FileOutputStream(outputFile).use { it.write(bytes) }
        return outputFile
    }

    fun generateBytes(
        report: ExcelReportData,
        imagesByRecordId: Map<Long, EmbeddedExcelImage> = emptyMap()
    ): ByteArray {
        // Assign sequential drawing IDs ONLY to records that actually have image bytes
        data class PlacedImage(
            val picId: Int,
            val rowZeroBased: Int,
            val image: EmbeddedExcelImage,
            val widthPt: Double,
            val heightPt: Double
        )

        val placedImages = mutableListOf<PlacedImage>()
        val rowHeightsPt = mutableMapOf<Int, Int>() // 1-based Excel row -> height in pt
        var nextPicId = 1

        report.detailRecords.forEachIndexed { idx, rec ->
            val excelRow1Based = idx + 2
            val img = imagesByRecordId[rec.id]
            if (img != null && img.jpegBytes.isNotEmpty() && img.widthPx > 0 && img.heightPx > 0) {
                val scale = minOf(
                    PHOTO_MAX_WIDTH_PT / img.widthPx.toDouble(),
                    PHOTO_MAX_HEIGHT_PT / img.heightPx.toDouble()
                )
                val wPt = (img.widthPx * scale).coerceAtLeast(40.0)
                val hPt = (img.heightPx * scale).coerceAtLeast(40.0)
                placedImages += PlacedImage(
                    picId = nextPicId++,
                    rowZeroBased = excelRow1Based - 1,
                    image = img,
                    widthPt = wPt,
                    heightPt = hPt
                )
                rowHeightsPt[excelRow1Based] = maxOf(88, (hPt + PHOTO_PADDING_PT * 2).toInt())
            } else {
                rowHeightsPt[excelRow1Based] = 28
            }
        }

        val hasDrawings = placedImages.isNotEmpty()
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.writeTextEntry("[Content_Types].xml", contentTypesXml(hasDrawings))
            zip.writeTextEntry("_rels/.rels", rootRelsXml())
            zip.writeTextEntry("xl/workbook.xml", workbookXml())
            zip.writeTextEntry("xl/_rels/workbook.xml.rels", workbookRelsXml())
            zip.writeTextEntry("xl/styles.xml", stylesXml())
            zip.writeTextEntry("xl/worksheets/sheet1.xml", summarySheetXml(report))
            zip.writeTextEntry("xl/worksheets/sheet2.xml", detailSheetXml(report))
            zip.writeTextEntry("xl/worksheets/sheet3.xml", photosSheetXml(report, rowHeightsPt, hasDrawings))

            if (hasDrawings) {
                zip.writeTextEntry("xl/worksheets/_rels/sheet3.xml.rels", sheet3RelsXml())
                zip.writeTextEntry(
                    "xl/drawings/drawing1.xml",
                    buildDrawingXml(placedImages.map {
                        DrawingAnchorSpec(
                            picId = it.picId,
                            rowZeroBased = it.rowZeroBased,
                            cxEmu = (it.widthPt * EMU_PER_POINT).toLong(),
                            cyEmu = (it.heightPt * EMU_PER_POINT).toLong()
                        )
                    })
                )
                zip.writeTextEntry(
                    "xl/drawings/_rels/drawing1.xml.rels",
                    buildDrawingRelsXml(placedImages.map { it.picId })
                )
                placedImages.forEach { item ->
                    zip.writeBinaryEntry("xl/media/image${item.picId}.jpeg", item.image.jpegBytes)
                }
            }
        }
        return baos.toByteArray()
    }

    private data class DrawingAnchorSpec(
        val picId: Int,
        val rowZeroBased: Int,
        val cxEmu: Long,
        val cyEmu: Long
    )

    private fun ZipOutputStream.writeTextEntry(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipOutputStream.writeBinaryEntry(path: String, data: ByteArray) {
        putNextEntry(ZipEntry(path))
        write(data)
        closeEntry()
    }

    private fun contentTypesXml(hasDrawings: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>""")
        if (hasDrawings) {
            append("\n  <Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>")
        }
        append("""
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        if (hasDrawings) {
            append("\n  <Override PartName=\"/xl/drawings/drawing1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>")
        }
        append("\n</Types>")
    }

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
    <sheet name="Fotos facturas" sheetId="3" r:id="rId3"/>
  </sheets>
</workbook>"""

    private fun workbookRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet3.xml"/>
  <Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private fun sheet3RelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/>
</Relationships>"""

    private fun buildDrawingXml(anchors: List<DrawingAnchorSpec>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
          xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        val padEmu = PHOTO_PADDING_PT * EMU_PER_POINT
        for (a in anchors) {
            append("""
  <xdr:oneCellAnchor>
    <xdr:from>
      <xdr:col>$PHOTO_COL_INDEX_ZERO_BASED</xdr:col>
      <xdr:colOff>$padEmu</xdr:colOff>
      <xdr:row>${a.rowZeroBased}</xdr:row>
      <xdr:rowOff>$padEmu</xdr:rowOff>
    </xdr:from>
    <xdr:ext cx="${a.cxEmu}" cy="${a.cyEmu}"/>
    <xdr:pic>
      <xdr:nvPicPr>
        <xdr:cNvPr id="${a.picId}" name="Factura_${a.picId}"/>
        <xdr:cNvPicPr>
          <a:picLocks noChangeAspect="1"/>
        </xdr:cNvPicPr>
      </xdr:nvPicPr>
      <xdr:blipFill>
        <a:blip r:embed="rId${a.picId}"/>
        <a:stretch><a:fillRect/></a:stretch>
      </xdr:blipFill>
      <xdr:spPr>
        <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
      </xdr:spPr>
    </xdr:pic>
    <xdr:clientData/>
  </xdr:oneCellAnchor>""")
        }
        append("\n</xdr:wsDr>")
    }

    private fun buildDrawingRelsXml(picIds: List<Int>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (id in picIds) {
            append("\n  <Relationship Id=\"rId$id\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/image$id.jpeg\"/>")
        }
        append("\n</Relationships>")
    }

    /**
     * Style indices (cellXfs):
     *  0 = Default
     *  1 = Header (Navy #0B1F3A fill, bold white, thin border, left)
     *  2 = Body text left (white, thin border)
     *  3 = Body text left zebra (#F3F7FA, thin border)
     *  4 = Body date right (white, thin border)
     *  5 = Body date right zebra (#F3F7FA, thin border)
     *  6 = Body amount #,##0.00 (white, thin border, right)
     *  7 = Body amount #,##0.00 zebra (#F3F7FA, thin border, right)
     *  8 = Totales label (#E2EDF2, bold navy, right, thin border)
     *  9 = Totales amount #,##0.00 (#E2EDF2, bold navy, right, thin border)
     * 10 = Total a pagar label (#0D6B68, bold white, right, thin border)
     * 11 = Total a pagar amount #,##0.00 (#0B1F3A, bold white, right, thin border)
     * 12 = Body text top-aligned (for Fotos facturas metadata)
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
  <cellXfs count="13">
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
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="left" vertical="top" wrapText="1"/>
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

        sb.append("\n    <row r=\"1\" ht=\"26\" customHeight=\"1\">")
        val headers = listOf("Cuenta", "Request", "fecha", "Desayuno", "Almuerzo", "Cena", "Parqueo", "Estadía")
        headers.forEachIndexed { idx, label ->
            sb.append(inlineStrCell("${colLetter(idx)}1", 1, label))
        }
        sb.append("</row>")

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

    private fun photosSheetXml(
        report: ExcelReportData,
        rowHeightsPt: Map<Int, Int>,
        hasDrawings: Boolean
    ): String {
        val sb = StringBuilder()

        sb.append(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
           xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheetViews>
    <sheetView workbookViewId="0">
      <pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>
    </sheetView>
  </sheetViews>
  <cols>
    <col min="1" max="1" width="6" customWidth="1"/>
    <col min="2" max="2" width="14" customWidth="1"/>
    <col min="3" max="3" width="14" customWidth="1"/>
    <col min="4" max="4" width="15" customWidth="1"/>
    <col min="5" max="5" width="26" customWidth="1"/>
    <col min="6" max="6" width="15" customWidth="1"/>
    <col min="7" max="7" width="54" customWidth="1"/>
  </cols>
  <sheetData>"""
        )

        sb.append("\n    <row r=\"1\" ht=\"26\" customHeight=\"1\">")
        listOf("#", "Fecha", "Categoría", "Cuenta", "Request", "Monto", "Fotografía factura").forEachIndexed { idx, label ->
            sb.append(inlineStrCell("${colLetter(idx)}1", 1, label))
        }
        sb.append("</row>")

        report.detailRecords.forEachIndexed { idx, rec ->
            val r = idx + 2
            val height = rowHeightsPt[r] ?: 28
            val hasImg = height > 40
            sb.append("\n    <row r=\"$r\" ht=\"$height\" customHeight=\"1\">")
            sb.append(inlineStrCell("A$r", 12, "${idx + 1}"))
            sb.append(inlineStrCell("B$r", 12, DateFormats.toDisplayDate(rec.date)))
            sb.append(inlineStrCell("C$r", 12, rec.category.label))
            sb.append(inlineStrCell("D$r", 12, rec.account))
            sb.append(inlineStrCell("E$r", 12, rec.requestCode))
            sb.append(numberCell("F$r", 6, rec.amount))
            sb.append(inlineStrCell("G$r", 12, if (hasImg) "" else "Sin fotografía adjunta"))
            sb.append("</row>")
        }

        sb.append("\n  </sheetData>")
        sb.append("\n  <pageSetup orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
        if (hasDrawings) {
            sb.append("\n  <drawing r:id=\"rId1\"/>")
        }
        sb.append("\n</worksheet>")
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
