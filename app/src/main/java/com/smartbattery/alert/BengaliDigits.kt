package com.smartbattery.alert

private val BENGALI_DIGITS = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')

/** Converts an integer to Bengali digits, e.g. 85 -> "৮৫". Non-digits are left as-is. */
fun toBengaliDigits(value: Int): String = toBengaliDigits(value.toString())

/**
 * Converts the digits inside any text to Bengali digits, e.g.
 * "85.5°C" -> "৮৫.৫°C" or "10:30" -> "১০:৩০". Non-digits are left
 * as-is. Used by the new UI for formatted values (temperatures,
 * times, rates) that are already Strings.
 */
fun toBengaliDigits(value: String): String = buildString {
    value.forEach { c ->
        append(if (c in '0'..'9') BENGALI_DIGITS[c - '0'] else c)
    }
}
