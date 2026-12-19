package com.wa.beastclient.domain.google

import java.time.LocalDate

private val financeAmount = Regex("[0-9]{1,9}(?:[,.][0-9]{1,2})?")
internal fun financeCents(input: String): Long? {
    val value = input.trim()
    if (!financeAmount.matches(value)) return null
    return value.replace(',', '.').toBigDecimal().movePointRight(2).longValueExact().takeIf { it > 0 }
}
internal fun parseFinanceDate(input: String): LocalDate? =
    runCatching { LocalDate.parse(input) }.getOrNull()
        ?.takeIf { it.year in 2000..2099 && it.toString() == input }
