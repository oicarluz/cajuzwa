package com.wa.beastclient.domain.mail

import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist

internal const val MAX_FORMATTED_MAIL_WIRE = 210_000
private const val mailMarkupPrefix = "\u001fCAJUZ_MAIL_HTML_V1\n"
private const val maxHtml = 130_000

internal data class FormattedMail(val plain: String, val html: String? = null)

private val safeCssProperties = setOf(
    "color", "background-color", "font-family", "font-size", "font-weight", "font-style",
    "text-align", "text-decoration", "line-height", "white-space", "border", "border-color",
    "border-width", "border-style", "border-radius", "border-collapse", "padding", "padding-top",
    "padding-left", "padding-right", "padding-bottom", "margin", "margin-top", "margin-bottom",
    "vertical-align", "width", "max-width", "height", "display",
)
// No escapes, quoted strings, custom properties, or functions other than color functions.
private val safeCssValue = Regex("[a-zA-Z0-9 .,%()#-]{1,100}")
private val cssFunction = Regex("([a-zA-Z-]+)\\s*\\(")
private fun mailInlineStyle(source: String): String = source.take(2500).split(';').mapNotNull { declaration ->
    val key = declaration.substringBefore(':').trim().lowercase(java.util.Locale.ROOT)
    val value = declaration.substringAfter(':', "").trim()
    if (key !in safeCssProperties || !safeCssValue.matches(value) ||
        cssFunction.findAll(value).any { it.groupValues[1].lowercase(java.util.Locale.ROOT) !in setOf("rgb", "rgba", "hsl", "hsla") } ||
        key == "display" && value.lowercase(java.util.Locale.ROOT) !in setOf("block", "inline", "inline-block", "table", "table-cell", "none")
    ) null else "$key:$value"
}.joinToString(";")

private val mailTags = Safelist.relaxed()
    .addTags("section", "article", "header", "footer", "center", "hr")
    .removeTags("img")
    .addAttributes(":all", "style", "dir")
    .addAttributes("td", "bgcolor", "valign")
    .addAttributes("table", "bgcolor", "cellpadding", "cellspacing")
    .addProtocols("a", "href", "http", "https")
    .removeProtocols("a", "href", "ftp", "mailto")

private val cssWhitespace = Regex("\\s+")

/** Preview and conversation must agree on which inline preheaders are visible. */
internal fun removeHiddenMailContent(body: Element) {
    body.select("[style]").asSequence().filter { node ->
        node.attr("style").split(';').any { rule ->
            val declaration = rule.lowercase(java.util.Locale.ROOT).replace(cssWhitespace, "")
                .removeSuffix("!important")
            declaration == "display:none" || declaration == "visibility:hidden" ||
                declaration == "mso-hide:all"
        }
    }.toList().forEach { it.remove() }
}

/** Self-contained markup only: no scripts, forms, embedded media, or remote resources. */
internal fun sanitizeMailMarkup(raw: String): String? {
    if (raw.length > maxHtml) return null
    val input = Jsoup.parse(raw)
    input.select("head, script, style, noscript, template, iframe, object, svg, form, [hidden]").remove()
    removeHiddenMailContent(input.body())
    val body = Cleaner(mailTags).clean(input).body()
    body.select("[style]").forEach { el ->
        val style = mailInlineStyle(el.attr("style"))
        if (style.isEmpty()) el.removeAttr("style") else el.attr("style", style)
    }
    body.select("a[href]").forEach { el ->
        val href = mailWebLink(el.attr("href"))
        if (href == null) el.removeAttr("href") else el.attr("href", href)
    }
    val bodyStyle = mailInlineStyle(input.body().attr("style"))
    val container = body.appendElement("section")
    body.childNodes().filter { it !== container }.forEach { container.appendChild(it) }
    if (bodyStyle.isNotEmpty()) container.attr("style", bodyStyle)
    body.ownerDocument()?.outputSettings()?.prettyPrint(false)
    return body.html().takeIf { body.text().isNotBlank() && it.length <= maxHtml }
}

internal fun encodeFormattedMail(raw: String): String {
    val plain = emailHtmlText(raw)
    val html = sanitizeMailMarkup(raw) ?: return plain
    val wire = mailMarkupPrefix + JSONObject().put("plain", plain).put("html", html)
    return wire.takeIf { it.length <= MAX_FORMATTED_MAIL_WIRE } ?: plain
}

/** Search already-downloaded text, without parsing or rendering markup. */
internal fun plainMailForSearch(wire: String): String =
    if (!wire.startsWith(mailMarkupPrefix)) wire.take(60_000) else runCatching {
        JSONObject(wire.removePrefix(mailMarkupPrefix)).getString("plain").take(60_000)
    }.getOrDefault("")

internal fun decodeFormattedMail(wire: String): FormattedMail {
    if (!wire.startsWith(mailMarkupPrefix) || wire.length > MAX_FORMATTED_MAIL_WIRE) return FormattedMail(wire)
    return runCatching {
        val data = JSONObject(wire.removePrefix(mailMarkupPrefix))
        FormattedMail(data.getString("plain").take(60_000), sanitizeMailMarkup(data.getString("html")))
    }.getOrElse { FormattedMail(wire) }
}

/** Wrap already sanitized mail in a mobile viewport, without enabling any remote fetch. */
internal fun mobileMailDocument(markup: String): String =
    """<!doctype html><html><head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
    <style>
    html,body{margin:0;padding:0;width:100%;max-width:100%}
    body{background:#fff;color:#202124;font:16px/1.45 sans-serif;padding:8px}
    *,*::before,*::after{box-sizing:border-box;min-width:0!important;max-width:100%!important;overflow-wrap:anywhere!important}
    table{width:100%!important;table-layout:fixed!important}
    td,th{width:auto!important}
    [nowrap], [style*="white-space"], a{white-space:normal!important}
    pre,code{white-space:pre-wrap!important}
    a{color:#1659a8}
    @media(max-width:480px){
      [style*="padding"],td,th{padding-inline-start:min(3vw,12px)!important;padding-inline-end:min(3vw,12px)!important}
      [style*="margin"],blockquote,ul,ol{margin-inline-start:0!important;margin-inline-end:0!important}
    }
    </style></head><body>$markup</body></html>""".trimIndent()
