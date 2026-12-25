package com.wa.beastclient.domain.google

import java.time.LocalDate

internal fun parseMoneyCents(input:String,negative:Boolean=false,zero:Boolean=false):Long? {
    var value=input.trim().replace(Regex("^R[$]\\s*",RegexOption.IGNORE_CASE),"")
    if(value.matches(Regex("-?[0-9]{1,3}(?:[.][0-9]{3})+(?:,[0-9]{1,2})?")))value=value.replace(".","")
    if(!value.matches(Regex("-?[0-9]{1,9}(?:[,.][0-9]{1,2})?"))||!negative&&value.startsWith("-"))return null
    return value.replace(',','.').toBigDecimal().movePointRight(2).longValueExact().takeIf{it!=0L||zero}
}
internal fun financeCents(input:String):Long?=parseMoneyCents(input)
internal fun parseFinanceDate(input: String): LocalDate? =
    runCatching { LocalDate.parse(input) }.getOrNull()
        ?.takeIf { it.year in 2000..2099 && it.toString() == input }
