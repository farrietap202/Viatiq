package com.viatiq.app.ocr

import com.viatiq.app.model.OcrResult
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale

/**
 * Pure Kotlin, unit-testable invoice text parser optimized for Spanish & English
 * receipts (Costa Rica / LatAm / US). Extracts:
 *  - Invoice issue date (with smart priority near "Fecha" / "Date" / "Emisión")
 *  - Total payable amount (handles 1.294,75, 1,294.75, 1294,75, 1294.75)
 *  - Merchant hint (clean first non-noise line)
 */
object InvoiceParser {

    private val MONTH_MAP = mapOf(
        "ene" to 1, "enero" to 1, "jan" to 1, "january" to 1,
        "feb" to 2, "febrero" to 2, "february" to 2,
        "mar" to 3, "marzo" to 3, "march" to 3,
        "abr" to 4, "abri" to 4, "abril" to 4, "apr" to 4, "april" to 4,
        "may" to 5, "mayo" to 5,
        "jun" to 6, "junio" to 6, "june" to 6,
        "jul" to 7, "julio" to 7, "july" to 7,
        "ago" to 8, "agosto" to 8, "aug" to 8, "august" to 8,
        "sep" to 9, "sept" to 9, "set" to 9, "septiembre" to 9, "setiembre" to 9, "september" to 9,
        "oct" to 10, "octubre" to 10, "october" to 10,
        "nov" to 11, "noviembre" to 11, "november" to 11,
        "dic" to 12, "diciembre" to 12, "dec" to 12, "december" to 12
    )

    private val DATE_KEYWORD_REGEX = Regex(
        """\b(fecha|fec|date|emisi[oó]n|emitid[ao]|issued|factura\s+del|hora)\b""",
        RegexOption.IGNORE_CASE
    )

    // dd/mm/yyyy, dd-mm-yy, dd.mm.yyyy
    private val NUMERIC_DMY_REGEX = Regex(
        """\b(\d{1,2})\s*[/\-.]\s*(\d{1,2})\s*[/\-.]\s*(\d{2,4})\b"""
    )

    // yyyy-mm-dd or yyyy/mm/dd
    private val NUMERIC_YMD_REGEX = Regex(
        """\b(20\d{2})\s*[/\-.]\s*(\d{1,2})\s*[/\-.]\s*(\d{1,2})\b"""
    )

    // "20 de mayo de 2026", "09 ABR 26", "9-abr-2026"
    private val TEXT_DMY_REGEX = Regex(
        """\b(\d{1,2})\s*(?:de\s+|[/\-.,]\s*|\s+)([a-zA-Z]{3,10})\.?\s*(?:de\s+|del\s+|[/\-.,]\s*|\s+)?(\d{2,4})\b""",
        RegexOption.IGNORE_CASE
    )

    // "May 20, 2026" or "Abr 9 2026"
    private val TEXT_MDY_REGEX = Regex(
        """\b([a-zA-Z]{3,10})\.?\s+(\d{1,2}),?\s+(20\d{2}|\d{2})\b""",
        RegexOption.IGNORE_CASE
    )

    private val TOTAL_KEYWORDS_HIGH = Regex(
        """\b(total\s*a\s*pagar|gran\s*total|monto\s*total|total\s*factura|total\s*general|total\s*neto|amount\s*due|balance\s*due)\b""",
        RegexOption.IGNORE_CASE
    )
    private val TOTAL_KEYWORD_NORMAL = Regex(
        """\b(total|importe|pagar|cobrar)\b""",
        RegexOption.IGNORE_CASE
    )
    private val TOTAL_EXCLUDE = Regex(
        """\b(sub\s*-?\s*total|subtotal|iva|impuesto|tax|descuento|discount|propina|tip|vuelto|cambio|change|efectivo|cash|tarjeta|card|art[ií]culos|items|cantidad|cant|qty|cedula|c[eé]dula|tel[eé]fono|telefono|clave|consecutivo)\b""",
        RegexOption.IGNORE_CASE
    )

    private val AMOUNT_TOKEN_REGEX = Regex(
        """(?:₡|CRC|USD|\$|€|EUR|US\$)?\s*(\d{1,3}(?:[.,\s]\d{3})*(?:[.,]\d{2})|\d+(?:[.,]\d{1,2}))""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawText: String, today: LocalDate = LocalDate.now()): OcrResult {
        val lines = rawText
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val detectedDate = detectDate(lines, today)
        val detectedAmount = detectAmount(lines)
        val merchant = detectMerchant(lines)

        val dateNote = when {
            detectedDate != null -> "Fecha detectada automáticamente"
            else -> "No se detectó fecha; se usó hoy"
        }

        return OcrResult(
            rawText = rawText,
            detectedDate = detectedDate,
            detectedAmount = detectedAmount,
            merchantHint = merchant,
            dateConfidenceNote = dateNote
        )
    }

    fun detectDate(lines: List<String>, today: LocalDate = LocalDate.now()): LocalDate? {
        data class Candidate(val date: LocalDate, val score: Int)

        val candidates = mutableListOf<Candidate>()

        lines.forEachIndexed { index, line ->
            val hasKeyword = DATE_KEYWORD_REGEX.containsMatchIn(line)
            val prevHasKeyword = index > 0 && DATE_KEYWORD_REGEX.containsMatchIn(lines[index - 1])
            val baseBonus = when {
                hasKeyword -> 100
                prevHasKeyword -> 45
                index < 12 -> 15 // Header region of receipts usually holds the date
                else -> 0
            }

            // 1. Text Spanish/English DMY (highest clarity — unambiguous month!)
            TEXT_DMY_REGEX.findAll(line).forEach { match ->
                val day = match.groupValues[1].toIntOrNull() ?: return@forEach
                val monthKey = match.groupValues[2].lowercase(Locale.ROOT).trimEnd('.')
                val month = MONTH_MAP[monthKey] ?: return@forEach
                val year = normalizeYear(match.groupValues[3].toIntOrNull() ?: return@forEach)
                safeDate(year, month, day)?.takeIf { isPlausibleDate(it, today) }?.let {
                    candidates += Candidate(it, baseBonus + 60)
                }
            }

            // 2. Text English/Spanish MDY ("May 20, 2026")
            TEXT_MDY_REGEX.findAll(line).forEach { match ->
                val monthKey = match.groupValues[1].lowercase(Locale.ROOT).trimEnd('.')
                val month = MONTH_MAP[monthKey] ?: return@forEach
                val day = match.groupValues[2].toIntOrNull() ?: return@forEach
                val year = normalizeYear(match.groupValues[3].toIntOrNull() ?: return@forEach)
                safeDate(year, month, day)?.takeIf { isPlausibleDate(it, today) }?.let {
                    candidates += Candidate(it, baseBonus + 55)
                }
            }

            // 3. ISO YYYY-MM-DD
            NUMERIC_YMD_REGEX.findAll(line).forEach { match ->
                val year = match.groupValues[1].toIntOrNull() ?: return@forEach
                val month = match.groupValues[2].toIntOrNull() ?: return@forEach
                val day = match.groupValues[3].toIntOrNull() ?: return@forEach
                safeDate(year, month, day)?.takeIf { isPlausibleDate(it, today) }?.let {
                    candidates += Candidate(it, baseBonus + 50)
                }
            }

            // 4. Numeric DD/MM/YYYY (standard in Costa Rica & Latin America)
            NUMERIC_DMY_REGEX.findAll(line).forEach { match ->
                val first = match.groupValues[1].toIntOrNull() ?: return@forEach
                val second = match.groupValues[2].toIntOrNull() ?: return@forEach
                val rawYear = match.groupValues[3]
                val year = normalizeYear(rawYear.toIntOrNull() ?: return@forEach)

                val fourDigitBonus = if (rawYear.length == 4) 20 else 0
                val dmy = safeDate(year, second, first)?.takeIf { isPlausibleDate(it, today) }
                val mdy = if (first <= 12 && second > 12) {
                    safeDate(year, first, second)?.takeIf { isPlausibleDate(it, today) }
                } else null

                if (dmy != null) {
                    candidates += Candidate(dmy, baseBonus + 40 + fourDigitBonus)
                } else if (mdy != null) {
                    candidates += Candidate(mdy, baseBonus + 25 + fourDigitBonus)
                }
            }
        }

        // Strongly prefer dates closer to today if tied
        return candidates
            .sortedWith(
                compareByDescending<Candidate> { it.score }
                    .thenBy { kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(it.date, today)) }
            )
            .firstOrNull()
            ?.date
    }

    fun detectAmount(lines: List<String>): Double? {
        data class AmountCandidate(val amount: Double, val score: Int)

        val candidates = mutableListOf<AmountCandidate>()

        lines.forEachIndexed { index, line ->
            val lower = line.lowercase(Locale.ROOT)
            val isExcluded = TOTAL_EXCLUDE.containsMatchIn(lower) && !TOTAL_KEYWORDS_HIGH.containsMatchIn(lower)
            if (isExcluded) return@forEachIndexed

            val hasHigh = TOTAL_KEYWORDS_HIGH.containsMatchIn(lower)
            val hasNormal = TOTAL_KEYWORD_NORMAL.containsMatchIn(lower)
            val hasCurrency = line.contains('₡') || line.contains('$') || line.contains('€') ||
                lower.contains("crc") || lower.contains("usd")
            val isBottomHalf = index >= lines.size / 2

            val searchLines = buildList {
                add(line to 0)
                if ((hasHigh || hasNormal) && index + 1 < lines.size) {
                    add(lines[index + 1] to -10)
                }
            }

            for ((targetLine, linePenalty) in searchLines) {
                AMOUNT_TOKEN_REGEX.findAll(targetLine).forEach { match ->
                    val token = match.groupValues[1]
                    val parsed = parseFlexibleAmount(token) ?: return@forEach
                    if (parsed <= 0.0 || parsed > 50_000_000.0) return@forEach

                    // Skip obvious integer years or receipt sequence numbers if no keyword
                    if (!hasHigh && !hasNormal && parsed in 1990.0..2035.0 && parsed % 1.0 == 0.0) return@forEach

                    val hasDecimals = token.contains(Regex("""[.,]\d{2}$"""))
                    val score = linePenalty +
                        (if (hasHigh) 120 else 0) +
                        (if (hasNormal) 80 else 0) +
                        (if (hasCurrency) 25 else 0) +
                        (if (hasDecimals) 20 else 0) +
                        (if (isBottomHalf) 15 else 0)

                    if (score >= 40) {
                        candidates += AmountCandidate(parsed, score)
                    }
                }
            }
        }

        return candidates
            .sortedWith(
                compareByDescending<AmountCandidate> { it.score }
                    .thenByDescending { it.amount }
            )
            .firstOrNull()
            ?.amount
    }

    /**
     * Parses amounts cleanly in both Latin American and US formats:
     *  - "1.294,75" -> 1294.75
     *  - "1,294.75" -> 1294.75
     *  - "1294,75"  -> 1294.75
     *  - "1294.75"  -> 1294.75
     *  - "1 294,75" -> 1294.75
     *  - "2112"     -> 2112.0
     */
    fun parseFlexibleAmount(raw: String): Double? {
        var cleaned = raw
            .replace("₡", "")
            .replace("$", "")
            .replace("€", "")
            .replace("CRC", "", ignoreCase = true)
            .replace("USD", "", ignoreCase = true)
            .replace("EUR", "", ignoreCase = true)
            .replace(" ", "")
            .trim()

        if (cleaned.isEmpty()) return null

        val lastComma = cleaned.lastIndexOf(',')
        val lastDot = cleaned.lastIndexOf('.')

        cleaned = when {
            lastComma != -1 && lastDot != -1 -> {
                if (lastComma > lastDot) {
                    // Format: 1.294,75
                    cleaned.replace(".", "").replace(',', '.')
                } else {
                    // Format: 1,294.75
                    cleaned.replace(",", "")
                }
            }
            lastComma != -1 -> {
                val decimals = cleaned.length - lastComma - 1
                if (decimals == 3 && cleaned.count { it == ',' } >= 1) {
                    // Thousands separator: 12,500
                    cleaned.replace(",", "")
                } else {
                    // Decimal comma: 1294,75
                    cleaned.replace(',', '.')
                }
            }
            lastDot != -1 -> {
                val decimals = cleaned.length - lastDot - 1
                val dotCount = cleaned.count { it == '.' }
                if (dotCount > 1 || (decimals == 3 && cleaned.length > 4)) {
                    // Thousands separator: 1.294 or 1.294.000
                    cleaned.replace(".", "")
                } else {
                    cleaned
                }
            }
            else -> cleaned
        }

        return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    }

    private fun detectMerchant(lines: List<String>): String? {
        return lines.take(4).firstOrNull { line ->
            val letterCount = line.count { it.isLetter() }
            val lower = line.lowercase(Locale.ROOT)
            letterCount >= 3 &&
                line.length in 3..45 &&
                !lower.contains("factura electr") &&
                !lower.contains("tiquete electr") &&
                !lower.contains("cédula") &&
                !lower.contains("cedula") &&
                !lower.contains("clave:")
        }
    }

    private fun normalizeYear(rawYear: Int): Int = when {
        rawYear < 100 -> 2000 + rawYear
        else -> rawYear
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate? = try {
        LocalDate.of(year, month, day)
    } catch (_: DateTimeException) {
        null
    }

    private fun isPlausibleDate(date: LocalDate, today: LocalDate): Boolean {
        val minDate = LocalDate.of(2018, 1, 1)
        val maxDate = today.plusDays(2) // Allow slight timezone offset
        return !date.isBefore(minDate) && !date.isAfter(maxDate)
    }
}
