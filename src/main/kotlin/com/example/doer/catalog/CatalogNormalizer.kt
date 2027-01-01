package com.example.doer.catalog

import java.text.Normalizer
import java.util.Locale

/**
 * Нормализация меток каталога (`ADR-0029`): Unicode NFC, trim, схлопывание
 * пробелов, регистр не различается. Коды площадки сравниваются отдельно —
 * после `trim`, регистр значим.
 */
object CatalogNormalizer {
    private val WHITESPACE = Regex("\\s+")

    fun normalize(label: String): String =
        Normalizer.normalize(label, Normalizer.Form.NFC)
            .trim()
            .replace(WHITESPACE, " ")
            .lowercase(Locale.ROOT)

    fun normalizeOptional(label: String?): String? = label?.let { normalize(it) }

    fun normalizeVenueCode(code: String): String = code.trim()
}
