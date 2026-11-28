package com.marco.nuvox.data

import java.util.Locale

private val isoCountries = Locale.getISOCountries().toSet()

fun catalogCountryCode(value: String): String =
    value.trim().uppercase(Locale.ROOT).takeIf { it in isoCountries } ?: "AR"

fun catalogLanguage(country: String): String = when (country) {
    "US" -> "en"
    "BR" -> "pt"
    else -> "es"
}
