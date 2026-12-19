package com.viatiq.app.ocr

import com.viatiq.app.model.OcrResult
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale
import kotlin.math.round

/**
 * Pure Kotlin, unit-testable invoice text parser optimized for Spanish & English
 * receipts (Costa Rica / LatAm / US / EU).
 *
 * Robustly distinguishes thousands vs decimal separators (`.` and `,`) including:
 *  - US / Costa Rica POS:    1,869.76  |  18,697.00  |  1,234,567.89
 *  - LatAm / EU:             1.869,76  |  18.697,00  |  1.234.567,89
 *  - Simple decimal:         1869.76   |  1869,76    |  756.38
 *  - Thermal OCR noise:      1.869.76  |  1,869,76   |  1,869 . 76  |  1 869.76
 *  - Integer w/ thousands:   1,869     |  1.869      |  12,500
 *  - 3-decimal POS values:   1,869.760 |  1.869,760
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
        """\b(total\s*a\s*pagar|gran\s*total|monto\s*total|total\s*factura|total\s*general|total\s*neto|amount\s*due|balance\s*due|neto\s*a\s*pagar)\b""",
        RegexOption.IGNORE_CASE
    )
    private val TOTAL_KEYWORD_NORMAL = Regex(
        """\b(total|importe|pagar|cobrar)\b""",
        RegexOption.IGNORE_CASE
    )
    private val TOTAL_EXCLUDE = Regex(
        """\b(sub\s*-?\s*total|subtotal|iva|impuesto|tax|descuento|discount|propina|tip|vuelto|cambio|change|efectivo|cash|tarjeta|card|art[ií]culos|items|cantidad|cant|qty|cedula|c[eé]dula|tel[eé]fono|telefono|clave|consecutivo|n[uú]mero\s+de\s+factura|autorizaci[oó]n)\b""",
        RegexOption.IGNORE_CASE
    )

    // Matches complete numeric tokens (prevents slicing "1,869.76" into "1,869" + "76"!)
    private val AMOUNT_TOKEN_REGEX = Regex(
        """(?<![\d.,])(\d{1,3}(?:[.,]\d{3})+[.,]\d{1,3}|\d+[.,]\d{1,3}|\d{1,3}(?:[.,]\d{3})+|\d+)(?![\d.,])"""
    )

    private val CURRENCY_ADJACENT_REGEX = Regex(
        """(?:₡|CRC|USD|EUR|US\$|\$|€)""",
        RegexOption.IGNORE_CASE
    )

    // Repairs OCR spaces strictly between digits and dot/comma (e.g. "1,869 . 76" -> "1,869.76")
    private val SPACE_AROUND_SEP_REGEX = Regex("""(?<=\d)\s*([.,])\s*(?=\d)""")

    // Repairs OCR space used as thousands separator (e.g. "1 869.76" -> "1869.76", "12 500,00" -> "12500,00")
    private val SPACE_THOUSANDS_REGEX = Regex("""(?<![\d.,])(\d{1,3})\s+(\d{3}(?:[.,]\d{1,3})?)(?![\d.,])""")

    // Strips trailing dots/commas directly after digits (e.g. "1,869.76." -> "1,869.76")
    private val DATE_LIKE_TOKEN_REGEX = Regex("""^\d{1,4}[/\-.]\d{1,2}[/\-.]\d{1,4}$""")

    fun parse(rawText: String, today: LocalDate = LocalDate.now()): OcrResult {
        val lines = rawText
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val detectedDate = detectDate(lines, today)
        val detectedAmountPair = detectAmountWithRaw(lines)
        val merchant = detectMerchant(lines)

        val dateNote = when {
            detectedDate != null -> "Fecha detectada automáticamente"
            else -> "No se detectó fecha; se usó hoy"
        }

        return OcrResult(
            rawText = rawText,
            detectedDate = detectedDate,
            detectedAmount = detectedAmountPair?.first,
            detectedAmountRaw = detectedAmountPair?.second,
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
                index < 12 -> 15
                else -> 0
            }

            TEXT_DMY_REGEX.findAll(line).forEach { match ->
                val day = match.groupValues[1].toIntOrNull() ?: return@forEach
                val monthKey = match.groupValues[2].lowercase(Locale.ROOT).trimEnd('.')
                val month = MONTH_MAP[monthKey] ?: return@forEach
                val year = normalizeYear(match.groupValues[3].toIntOrNull() ?: return@forEach)
                safeDate(year, month, day)?.takeIf { isPlausibleDate(it, today) }?.let {
                    candidates += Candidate(it, baseBonus + 60)
                }
            }

            TEXT_MDY_REGEX.findAll(line).forEach { match ->
                val monthKey = match.groupValues[1].lowercase(Locale.ROOT).trimEnd('.')
                val month = MONTH_MAP[monthKey] ?: return@forEach
                val day = match.groupValues[2].toIntOrNull() ?: return@forEach
                val year = normalizeYear(match.groupValues[3].toIntOrNull() ?: return@forEach)
                safeDate(year, month, day)?.takeIf { isPlausibleDate(it, today) }?.let {
                    candidates += Candidate(it, baseBonus + 55)
                }
            }

            NUMERIC_YMD_REGEX.findAll(line).forEach { match ->
                val year = match.groupValues[1].toIntOrNull() ?: return@forEach
                val month = match.groupValues[2].toIntOrNull() ?: return@forEach
                val day = match.groupValues[3].toIntOrNull() ?: return@forEach
                safeDate(year, month, day)?.takeIf { isPlausibleDate(it, today) }?.let {
                    candidates += Candidate(it, baseBonus + 50)
                }
            }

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

        return candidates
            .sortedWith(
                compareByDescending<Candidate> { it.score }
                    .thenBy { kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(it.date, today)) }
            )
            .firstOrNull()
            ?.date
    }

    fun detectAmount(lines: List<String>): Double? = detectAmountWithRaw(lines)?.first

    fun detectAmountWithRaw(lines: List<String>): Pair<Double, String>? {
        data class AmountCandidate(val amount: Double, val raw: String, val score: Int)

        val candidates = mutableListOf<AmountCandidate>()

        lines.forEachIndexed { index, rawLine ->
            val lower = rawLine.lowercase(Locale.ROOT)
            val isExcluded = TOTAL_EXCLUDE.containsMatchIn(lower) && !TOTAL_KEYWORDS_HIGH.containsMatchIn(lower)
            if (isExcluded) return@forEachIndexed

            val hasHigh = TOTAL_KEYWORDS_HIGH.containsMatchIn(lower)
            val hasNormal = TOTAL_KEYWORD_NORMAL.containsMatchIn(lower)
            val isBottomHalf = index >= lines.size / 2

            val searchTargets = buildList {
                add(rawLine to 0)
                if ((hasHigh || hasNormal) && index + 1 < lines.size) {
                    val nextLower = lines[index + 1].lowercase(Locale.ROOT)
                    if (!TOTAL_EXCLUDE.containsMatchIn(nextLower)) {
                        add(lines[index + 1] to -10)
                    }
                }
            }

            for ((targetLine, linePenalty) in searchTargets) {
                val normalized = normalizeReceiptAmountLine(targetLine)
                val hasCurrency = CURRENCY_ADJACENT_REGEX.containsMatchIn(normalized)

                AMOUNT_TOKEN_REGEX.findAll(normalized).forEach { match ->
                    val token = match.groupValues[1].trim('.', ',')
                    if (token.isEmpty()) return@forEach

                    // Skip obvious calendar dates like "20.05.2026"
                    if (isLikelyDateToken(token)) return@forEach

                    val parsed = parseFlexibleAmount(token) ?: return@forEach
                    if (parsed <= 0.0 || parsed > 50_000_000.0) return@forEach

                    // Skip integer years / short IDs without strong keyword
                    if (!hasHigh && !hasNormal && parsed in 1990.0..2035.0 && parsed % 1.0 == 0.0) return@forEach

                    val hasDecimalPart = Regex("""[.,]\d{1,2}$""").containsMatchIn(token)
                    val score = linePenalty +
                        (if (hasHigh) 120 else 0) +
                        (if (hasNormal) 80 else 0) +
                        (if (hasCurrency) 25 else 0) +
                        (if (hasDecimalPart) 30 else 0) +
                        (if (isBottomHalf) 15 else 0)

                    if (score >= 45) {
                        candidates += AmountCandidate(parsed, token, score)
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
            ?.let { it.amount to it.raw }
    }

    /**
     * Cleans OCR spacing artifacts ONLY around numeric separators without merging
     * words or unrelated numbers.
     */
    internal fun normalizeReceiptAmountLine(line: String): String {
        var result = line
            .replace('\u00A0', ' ')
            .replace('’', '\'')
            .replace('`', '\'')
            .replace("'", "") // Some POS write 1'869.76

        // Remove spaces strictly adjacent to '.' or ',' between digits: "1,869 . 76" -> "1,869.76"
        result = SPACE_AROUND_SEP_REGEX.replace(result) { it.groupValues[1] }

        // Merge space-separated thousands: "1 869.76" -> "1869.76"
        var prev: String
        do {
            prev = result
            result = SPACE_THOUSANDS_REGEX.replace(result) { "${it.groupValues[1]}${it.groupValues[2]}" }
        } while (result != prev)

        return result
    }

    private fun isLikelyDateToken(token: String): Boolean {
        if (!DATE_LIKE_TOKEN_REGEX.matches(token)) return false
        val parts = token.split('.', '-', '/')
        if (parts.size != 3) return false
        val p0 = parts[0].toIntOrNull() ?: return false
        val p1 = parts[1].toIntOrNull() ?: return false
        val p2 = parts[2].toIntOrNull() ?: return false
        val ddMmYyyy = p0 in 1..31 && p1 in 1..12 && p2 in 2018..2035
        val yyyyMmDd = p0 in 2018..2035 && p1 in 1..12 && p2 in 1..31
        return ddMmYyyy || yyyyMmDd
    }

    /**
     * Smart, unambiguous parser for amounts in US, Costa Rica, LatAm, and EU formats,
     * plus thermal-receipt OCR errors where '.' and ',' get confused.
     *
     * Examples:
     *  - "1,869.76"  -> 1869.76
     *  - "1.869,76"  -> 1869.76
     *  - "1.869.76"  -> 1869.76  (thermal OCR misread ',' as '.')
     *  - "1,869,76"  -> 1869.76  (thermal OCR misread '.' as ',')
     *  - "18,697.00" -> 18697.00
     *  - "18.697,00" -> 18697.00
     *  - "1869,76"   -> 1869.76
     *  - "1869.76"   -> 1869.76
     *  - "1,869"     -> 1869.00
     *  - "1.869"     -> 1869.00
     *  - "1 869.76"  -> 1869.76
     *  - "₡1,869.76" -> 1869.76
     */
    fun parseFlexibleAmount(raw: String): Double? {
        var cleaned = raw
            .replace('\u00A0', ' ')
            .replace("₡", "")
            .replace("US$", "", ignoreCase = true)
            .replace("$", "")
            .replace("€", "")
            .replace("CRC", "", ignoreCase = true)
            .replace("USD", "", ignoreCase = true)
            .replace("EUR", "", ignoreCase = true)
            .replace("'", "")
            .replace(" ", "")
            .trim()
            .trim('.', ',')

        if (cleaned.isEmpty()) return null
        if (!cleaned.all { it.isDigit() || it == '.' || it == ',' }) return null

        val lastComma = cleaned.lastIndexOf(',')
        val lastDot = cleaned.lastIndexOf('.')

        val normalized: String = when {
            // Case 1: Both '.' and ',' present -> the LAST one is ALWAYS the decimal separator
            lastComma != -1 && lastDot != -1 -> {
                if (lastComma > lastDot) {
                    // Format: 1.869,76 or 1.234.567,89
                    cleaned.replace(".", "").replace(',', '.')
                } else {
                    // Format: 1,869.76 or 1,234,567.89
                    cleaned.replace(",", "")
                }
            }

            // Case 2: Only ',' present
            lastComma != -1 -> {
                val commaCount = cleaned.count { it == ',' }
                val digitsAfterLast = cleaned.length - lastComma - 1
                val beforeFirst = cleaned.substringBefore(',')

                when {
                    commaCount == 1 -> {
                        if (digitsAfterLast == 3 && beforeFirst != "0" && beforeFirst.isNotEmpty()) {
                            // Thousands separator: "1,869" or "18,697"
                            cleaned.replace(",", "")
                        } else {
                            // Decimal comma: "1869,76" or "0,500" or "45,5"
                            cleaned.replace(',', '.')
                        }
                    }
                    else -> {
                        // Multiple commas: e.g. "1,869,76" (OCR read '.' as ',') vs "1,234,567"
                        if (digitsAfterLast in 1..2) {
                            val intPart = cleaned.substring(0, lastComma).replace(",", "")
                            val fracPart = cleaned.substring(lastComma + 1)
                            "$intPart.$fracPart"
                        } else {
                            cleaned.replace(",", "")
                        }
                    }
                }
            }

            // Case 3: Only '.' present
            lastDot != -1 -> {
                val dotCount = cleaned.count { it == '.' }
                val digitsAfterLast = cleaned.length - lastDot - 1
                val beforeFirst = cleaned.substringBefore('.')

                when {
                    dotCount == 1 -> {
                        if (digitsAfterLast == 3 && beforeFirst != "0" && beforeFirst.isNotEmpty()) {
                            // Thousands separator: "1.869" or "18.697"
                            cleaned.replace(".", "")
                        } else {
                            // Decimal dot: "1869.76" or "0.500" or "45.5"
                            cleaned
                        }
                    }
                    else -> {
                        // Multiple dots: e.g. "1.869.76" (OCR read ',' as '.') vs "1.234.567"
                        if (digitsAfterLast in 1..2) {
                            val intPart = cleaned.substring(0, lastDot).replace(".", "")
                            val fracPart = cleaned.substring(lastDot + 1)
                            "$intPart.$fracPart"
                        } else {
                            cleaned.replace(".", "")
                        }
                    }
                }
            }

            // Case 4: Pure digits
            else -> cleaned
        }

        val value = normalized.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
        return round(value * 100.0) / 100.0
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
        val maxDate = today.plusDays(2)
        return !date.isBefore(minDate) && !date.isAfter(maxDate)
    }
}
