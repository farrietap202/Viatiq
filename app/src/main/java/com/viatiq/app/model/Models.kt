package com.viatiq.app.model

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ExpenseCategory(
    val label: String,
    val shortLabel: String,
    val excelColumnIndex: Int // Relative to category columns (0..4)
) {
    DESAYUNO("Desayuno", "Desayuno", 0),
    ALMUERZO("Almuerzo", "Almuerzo", 1),
    CENA("Cena", "Cena", 2),
    PARQUEO("Parqueo", "Parqueo", 3),
    ESTADIA("Estadía", "Estadía", 4);

    companion object {
        fun fromNameOrDefault(value: String?): ExpenseCategory =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: ALMUERZO
    }
}

enum class AccountMode {
    ABBOTT,
    MANUAL
}

enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Oscuro")
}

object ViatiqConstants {
    const val DEFAULT_ACCOUNT = "ABBOTT"
    const val ABBOTT_REQUEST_PREFIX = "CR-"
    const val ABBOTT_REQUEST_SUFFIX = "-ABBOTT-BF"
}

object DateFormats {
    private val SPANISH_MONTHS_SHORT = arrayOf(
        "ene", "feb", "mar", "abr", "may", "jun",
        "jul", "ago", "sep", "oct", "nov", "dic"
    )

    private val SPANISH_MONTHS_UPPER = arrayOf(
        "ENE", "FEB", "MAR", "ABR", "MAY", "JUN",
        "JUL", "AGO", "SEP", "OCT", "NOV", "DIC"
    )

    private val ISO_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE

    fun toIso(date: LocalDate): String = date.format(ISO_FORMATTER)

    fun fromIso(iso: String): LocalDate = try {
        LocalDate.parse(iso, ISO_FORMATTER)
    } catch (_: Exception) {
        LocalDate.now()
    }

    /** Matches Excel screenshot format: "20-may", "9-abr", "30-mar" */
    fun toExcelShortDate(date: LocalDate): String {
        val month = SPANISH_MONTHS_SHORT[date.monthValue - 1]
        return "${date.dayOfMonth}-$month"
    }

    /** Matches user-friendly full Spanish format: "20 may 2026" */
    fun toDisplayDate(date: LocalDate): String {
        val month = SPANISH_MONTHS_SHORT[date.monthValue - 1]
        return "${date.dayOfMonth} $month ${date.year}"
    }

    /**
     * Generates the automatic ABBOTT Request code matching the user's spreadsheet:
     * e.g. 2026-04-09 -> "CR-09ABR26-ABBOTT-BF"
     */
    fun toAbbottRequest(date: LocalDate): String {
        val dd = date.dayOfMonth.toString().padStart(2, '0')
        val mmm = SPANISH_MONTHS_UPPER[date.monthValue - 1]
        val yy = (date.year % 100).toString().padStart(2, '0')
        return "${ViatiqConstants.ABBOTT_REQUEST_PREFIX}${dd}${mmm}${yy}${ViatiqConstants.ABBOTT_REQUEST_SUFFIX}"
    }

    /** Formats cleanly for editable text fields without ambiguous thousands separators */
    fun formatAmount(amount: Double, useCommaDecimal: Boolean = true): String {
        val raw = String.format(Locale.US, "%.2f", amount)
        return if (useCommaDecimal) raw.replace('.', ',') else raw
    }

    /** Formats clearly with thousands + decimal separators for visual reading (e.g. 1,869.76 or 1.869,76) */
    fun formatAmountReadable(amount: Double, useCommaDecimal: Boolean = false): String {
        val symbols = java.text.DecimalFormatSymbols(Locale.US).apply {
            if (useCommaDecimal) {
                decimalSeparator = ','
                groupingSeparator = '.'
            } else {
                decimalSeparator = '.'
                groupingSeparator = ','
            }
        }
        val df = java.text.DecimalFormat("#,##0.00", symbols)
        return df.format(amount)
    }

    fun formatAmountWithSymbol(amount: Double, symbol: String, useCommaDecimal: Boolean = true): String {
        val formatted = formatAmountReadable(amount, useCommaDecimal)
        return if (symbol.isBlank()) formatted else "$symbol$formatted"
    }
}

data class InvoiceRecord(
    val id: Long = 0L,
    val date: LocalDate,
    val category: ExpenseCategory,
    val account: String,
    val requestCode: String,
    val amount: Double,
    val note: String = "",
    val imagePath: String = "",
    val dateAutoDetected: Boolean = false,
    val amountAutoDetected: Boolean = false,
    val batchId: Long? = null, // null = active draft; >0 = archived in a created report
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class ReportBatch(
    val id: Long = 0L,
    val title: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val invoiceCount: Int,
    val grandTotal: Double,
    val excelFileName: String = "",
    val pdfFileName: String = "",
    val excelDisplayPath: String = "",
    val pdfDisplayPath: String = ""
)

data class OcrResult(
    val rawText: String,
    val detectedDate: LocalDate?,
    val detectedAmount: Double?,
    val detectedAmountRaw: String? = null,
    val merchantHint: String?,
    val dateConfidenceNote: String
)

/** One consolidated row in the Excel summary sheet (grouped by Cuenta + Request + Fecha) */
data class ExcelSummaryRow(
    val account: String,
    val requestCode: String,
    val date: LocalDate,
    val desayuno: Double = 0.0,
    val almuerzo: Double = 0.0,
    val cena: Double = 0.0,
    val parqueo: Double = 0.0,
    val estadia: Double = 0.0
) {
    val rowTotal: Double
        get() = desayuno + almuerzo + cena + parqueo + estadia

    fun amountFor(category: ExpenseCategory): Double = when (category) {
        ExpenseCategory.DESAYUNO -> desayuno
        ExpenseCategory.ALMUERZO -> almuerzo
        ExpenseCategory.CENA -> cena
        ExpenseCategory.PARQUEO -> parqueo
        ExpenseCategory.ESTADIA -> estadia
    }
}

data class ExcelReportData(
    val summaryRows: List<ExcelSummaryRow>,
    val detailRecords: List<InvoiceRecord>,
    val totalDesayuno: Double,
    val totalAlmuerzo: Double,
    val totalCena: Double,
    val totalParqueo: Double,
    val totalEstadia: Double,
    val grandTotal: Double
) {
    companion object {
        fun fromInvoices(invoices: List<InvoiceRecord>): ExcelReportData {
            val grouped = invoices
                .groupBy { Triple(it.account.trim().uppercase(Locale.ROOT), it.requestCode.trim(), it.date) }
                .values
                .map { group ->
                    val first = group.first()
                    ExcelSummaryRow(
                        account = first.account.trim(),
                        requestCode = first.requestCode.trim(),
                        date = first.date,
                        desayuno = round2(group.filter { it.category == ExpenseCategory.DESAYUNO }.sumOf { it.amount }),
                        almuerzo = round2(group.filter { it.category == ExpenseCategory.ALMUERZO }.sumOf { it.amount }),
                        cena = round2(group.filter { it.category == ExpenseCategory.CENA }.sumOf { it.amount }),
                        parqueo = round2(group.filter { it.category == ExpenseCategory.PARQUEO }.sumOf { it.amount }),
                        estadia = round2(group.filter { it.category == ExpenseCategory.ESTADIA }.sumOf { it.amount })
                    )
                }
                .sortedWith(compareBy({ it.date }, { it.account }, { it.requestCode }))

            val tDes = round2(grouped.sumOf { it.desayuno })
            val tAlm = round2(grouped.sumOf { it.almuerzo })
            val tCen = round2(grouped.sumOf { it.cena })
            val tPar = round2(grouped.sumOf { it.parqueo })
            val tEst = round2(grouped.sumOf { it.estadia })
            val grand = round2(tDes + tAlm + tCen + tPar + tEst)

            return ExcelReportData(
                summaryRows = grouped,
                detailRecords = invoices.sortedWith(compareBy({ it.date }, { it.createdAtMillis })),
                totalDesayuno = tDes,
                totalAlmuerzo = tAlm,
                totalCena = tCen,
                totalParqueo = tPar,
                totalEstadia = tEst,
                grandTotal = grand
            )
        }

        private fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
    }
}
