package com.smartbattery.alert

private val BENGALI_DIGITS = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')

/** Converts an integer to Bengali digits, e.g. 85 -> "৮৫". Non-digits are left as-is. */
fun toBengaliDigits(value: Int): String = buildString {
    value.toString().forEach { c ->
        append(if (c in '0'..'9') BENGALI_DIGITS[c - '0'] else c)
    }
}
