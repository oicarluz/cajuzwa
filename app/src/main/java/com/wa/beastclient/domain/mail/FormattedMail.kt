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
    .addAttributes("img", "src", "alt", "width", "height", "data-mail-image")
    .addProtocols("img", "src", "https")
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
    // Preserve references inertly; rendering controls network access.
    input.body().select("img").forEach { image ->
        val src = image.attr("src").ifBlank { image.attr("data-mail-image") }
        val parsed = runCatching { java.net.URI(src) }.getOrNull()
        val tiny = listOf("width", "height").any { image.attr(it).removeSuffix("px").toIntOrNull()?.let { n -> n <= 2 } == true }
        if (tiny || src.length > 3000 || parsed == null || parsed.scheme != "https" ||
            parsed.host.isNullOrBlank() || parsed.userInfo != null) image.remove()
        else image.removeAttr("src").attr("data-mail-image", src)
    }
    val body = Cleaner(mailTags).clean(input).body()
    body.select("[style]").forEach { el ->
        val style = mailInlineStyle(el.attr("style"))
        if (style.isEmpty()) el.removeAttr("style") else el.attr("style", style)
    }
    body.select("table, td, th, div, section, img").forEach { el ->
        val style = el.attr("style").split(';').filterNot { declaration ->
            val key = declaration.substringBefore(':').trim()
            val value = declaration.substringAfter(':').trim()
            (key == "width" || key == "max-width") && value.matches(Regex("[0-9.]+(?:px|pt|em|rem)?", RegexOption.IGNORE_CASE))
        }.joinToString(";")
        if (style.isBlank()) el.removeAttr("style") else el.attr("style", style)
        if (el.tagName() != "img" && el.attr("width").matches(Regex("[0-9.]+(?:px|pt)?", RegexOption.IGNORE_CASE))) el.removeAttr("width")
        if (el.tagName() == "img") el.removeAttr("height")
    }
    body.select("a[href]").forEach { el ->
        val href = mailWebLink(el.attr("href"))
        if (href == null) el.removeAttr("href") else el.attr("href", href)
    }
    val bodyStyle = mailInlineStyle(input.body().attr("style"))
    val container = body.appendElement("section")
    body.childNodes().filter { it !== container }.forEach { container.appendChild(it) }
    if (bodyStyle.isNotEmpty()) container.attr("style", bodyStyle.split(';').filterNot {
        it.substringBefore(':') in setOf("width", "max-width", "height")
    }.joinToString(";"))
    body.ownerDocument()?.outputSettings()?.prettyPrint(false)
    return body.html().takeIf { (body.text().isNotBlank() || body.select("img[data-mail-image]").isNotEmpty()) && it.length <= maxHtml }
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

/** External images remain inert unless explicitly enabled for this message. */
internal fun mobileMailDocument(markup: String, showImages: Boolean = false): String {
    val body = Jsoup.parseBodyFragment(markup).body()
    body.select("img[data-mail-image]").forEach { image ->
        if (showImages) image.attr("src", image.attr("data-mail-image"))
        else image.removeAttr("src")
        image.removeAttr("data-mail-image")
    }
    val imagePolicy = if (showImages) "; img-src https:" else ""
    return """<!doctype html><html><head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'${imagePolicy}">
    <style>
    html,body{margin:0;padding:0;width:100%}
    body{background:#fff;color:#202124;font:16px/1.45 sans-serif}
    *,*::before,*::after{box-sizing:border-box;max-width:100%}
    .mail-content{width:100%;padding:6px 8px;overflow-wrap:anywhere}
    table{max-width:100%!important;table-layout:auto}
    td,th{min-width:0!important;overflow-wrap:anywhere;white-space:normal!important}
    img{max-width:100%!important;height:auto!important;object-fit:contain}
    p,li,blockquote,pre,code,a{overflow-wrap:anywhere}
    pre,code{white-space:pre-wrap}
    section,div{max-width:100%!important}
    a{color:#1659a8}
    </style></head><body><main class="mail-content">${body.html()}</main></body></html>""".trimIndent()
}
