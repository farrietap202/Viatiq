package com.viatiq.app

import com.viatiq.app.model.DateFormats
import com.viatiq.app.ocr.InvoiceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class InvoiceParserTest {

    private val today = LocalDate.of(2026, 12, 18)

    @Test
    fun abbottRequestFormatMatchesTemplate() {
        assertEquals("CR-09ABR26-ABBOTT-BF", DateFormats.toAbbottRequest(LocalDate.of(2026, 4, 9)))
        assertEquals("CR-20MAY26-ABBOTT-BF", DateFormats.toAbbottRequest(LocalDate.of(2026, 5, 20)))
        assertEquals("CR-30MAR26-ABBOTT-BF", DateFormats.toAbbottRequest(LocalDate.of(2026, 3, 30)))
    }

    @Test
    fun excelShortDateMatchesTemplate() {
        assertEquals("9-abr", DateFormats.toExcelShortDate(LocalDate.of(2026, 4, 9)))
        assertEquals("20-may", DateFormats.toExcelShortDate(LocalDate.of(2026, 5, 20)))
        assertEquals("30-mar", DateFormats.toExcelShortDate(LocalDate.of(2026, 3, 30)))
    }

    @Test
    fun detectsSpanishReceiptDateNearKeyword() {
        val text = """
            RESTAURANTE EL PATIO
            Factura Electronica
            Fecha: 20/05/2026 12:34
            Almuerzo ejecutivo   2.112,83
            TOTAL A PAGAR:       2.112,83
        """.trimIndent()
        val result = InvoiceParser.parse(text, today)
        assertEquals(LocalDate.of(2026, 5, 20), result.detectedDate)
        assertNotNull(result.detectedAmount)
        assertEquals(2112.83, result.detectedAmount!!, 0.001)
    }

    @Test
    fun detectsTextualSpanishMonthDate() {
        val text = "Emisión: 09 abr 2026\nTotal: 756,38"
        val result = InvoiceParser.parse(text, today)
        assertEquals(LocalDate.of(2026, 4, 9), result.detectedDate)
        assertEquals(756.38, result.detectedAmount!!, 0.001)
    }

    @Test
    fun returnsNullDateWhenNoValidDatePresent() {
        val text = "Parqueo Central\nTicket 99/99/9999\nGracias por su visita"
        val result = InvoiceParser.parse(text, today)
        assertNull(result.detectedDate)
    }

    @Test
    fun parsesFlexibleAmountsInLatAmAndUsFormats() {
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1,869.76")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1.869,76")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1.869.76")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1,869,76")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("₡1,869.76")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1869,76")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1869.76")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1 869.76")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1,869.760")!!, 0.001)
        assertEquals(1869.76, InvoiceParser.parseFlexibleAmount("1.869,760")!!, 0.001)
        assertEquals(1869.00, InvoiceParser.parseFlexibleAmount("1,869")!!, 0.001)
        assertEquals(1869.00, InvoiceParser.parseFlexibleAmount("1.869")!!, 0.001)
        assertEquals(18697.00, InvoiceParser.parseFlexibleAmount("18,697.00")!!, 0.001)
        assertEquals(1294.75, InvoiceParser.parseFlexibleAmount("1.294,75")!!, 0.001)
        assertEquals(1294.75, InvoiceParser.parseFlexibleAmount("1,294.75")!!, 0.001)
        assertEquals(2112.83, InvoiceParser.parseFlexibleAmount("2112,83")!!, 0.001)
        assertEquals(756.38, InvoiceParser.parseFlexibleAmount("₡756,38")!!, 0.001)
        assertEquals(1537.87, InvoiceParser.parseFlexibleAmount("$1,537.87")!!, 0.001)
    }

    @Test
    fun extractsExactAmountFromNoisyThermalReceipts() {
        val usReceipt = """
            RESTAURANTE CENTRAL
            Fecha: 18/12/2026
            Subtotal       1,654.65
            IVA 13%          215.11
            TOTAL A PAGAR: ₡ 1,869.76
        """.trimIndent()
        val r1 = InvoiceParser.parse(usReceipt, today)
        assertEquals(1869.76, r1.detectedAmount!!, 0.001)
        assertEquals("1,869.76", r1.detectedAmountRaw)

        val ocrSpacedReceipt = """
            CAFETERIA
            TOTAL:  1,869 . 76
        """.trimIndent()
        assertEquals(1869.76, InvoiceParser.parse(ocrSpacedReceipt, today).detectedAmount!!, 0.001)

        val thermalDoubleDot = """
            PARQUEO
            TOTAL:  1.869.76
        """.trimIndent()
        assertEquals(1869.76, InvoiceParser.parse(thermalDoubleDot, today).detectedAmount!!, 0.001)

        val thermalDoubleComma = """
            HOTEL
            TOTAL:  1,869,76
        """.trimIndent()
        assertEquals(1869.76, InvoiceParser.parse(thermalDoubleComma, today).detectedAmount!!, 0.001)

        val readableUs = DateFormats.formatAmountReadable(1869.76, useCommaDecimal = false)
        assertEquals("1,869.76", readableUs)
        val readableEu = DateFormats.formatAmountReadable(1869.76, useCommaDecimal = true)
        assertEquals("1.869,76", readableEu)
    }
}
