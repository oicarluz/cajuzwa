package com.wa.beastclient.domain.mail

import java.io.File
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineMailCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val key = SecretKeySpec(ByteArray(32) { 5 }, "AES")
    private fun cache(alias: String = "gmail1") = OfflineMailCache.forTest(folder.root, alias, key)
    private fun inbox(binding: String = "17", uid: String = "99") = MailInbox(binding, "test@example.com",
        listOf(MailHeader(uid, "Assunto privado", "Remetente", "", false)))

    @Test fun offlineBodySearchKeepsWordsInOneMessageAndDoesNotIndexMarkup() {
        val groups = mailConversations(listOf(
            MailHeader("1", "Aviso escolar", "João <joao@example.org>", "", false),
            MailHeader("2", "Outro aviso", "João <joao@example.org>", "", true),
        ))
        val formatted = encodeFormattedMail("<p style='color:rebeccapurple'>Reunião às 8h</p>")
        val bodies = mapOf("1" to normalizeMailSearch(plainMailForSearch(formatted)), "2" to "prova")
        assertEquals(groups, filterMailConversations(groups, "joao escolar reuniao", bodies))
        assertTrue(filterMailConversations(groups, "reuniao prova", bodies).isEmpty())
        assertTrue(filterMailConversations(groups, "rebeccapurple", bodies).isEmpty())
        assertTrue(filterMailConversations(groups, "reuniao").isEmpty())
    }

    @Test fun malformedHtmlAlternativeFallsBackToReadablePlainText() {
        val brokenHtml = object : javax.mail.internet.MimeBodyPart() {
            override fun getContentType() = "text/html"
            override fun getContent(): Any = throw java.io.IOException("Invalid HTML part")
        }
        val plain = javax.mail.internet.MimeBodyPart().apply { setText("Mensagem legível", "UTF-8") }
        val message = javax.mail.internet.MimeMessage(javax.mail.Session.getInstance(java.util.Properties()))
        val alternatives = javax.mail.internet.MimeMultipart("alternative").apply {
            addBodyPart(brokenHtml)
            addBodyPart(plain)
        }
        message.setContent(alternatives)
        message.setHeader("Content-Type", alternatives.contentType)
        assertEquals("Mensagem legível", messageText(message))

        alternatives.removeBodyPart(plain)
        val problem = runCatching { messageText(message) }.exceptionOrNull()
        assertTrue(problem is java.io.IOException)
    }

    @Test fun offlineBodyDistinguishesSavedContentFromHeadersOnly() = kotlinx.coroutines.runBlocking {
        val storage = cache()
        storage.replaceInbox(inbox())
        val missing = runCatching {
            readCachedMailBody(storage, "17", "99") { throw MailException(MailProblem.NETWORK) }
        }.exceptionOrNull() as MailException
        assertEquals(MailProblem.BODY_NOT_DOWNLOADED, missing.problem)

        val stale = runCatching {
            readCachedMailBody(storage, "17", "99") { throw MailException(MailProblem.STALE) }
        }.exceptionOrNull() as MailException
        assertEquals(MailProblem.STALE, stale.problem)

        assertEquals("Salvo", readCachedMailBody(storage, "17", "99") { "Salvo" })
        assertEquals("Salvo", readCachedMailBody(cache(), "17", "99") { error("unexpected network read") })
    }

    @Test fun contactAvatarsAreLocalAndUseTheExactEmailIdentity() {
        assertEquals("name@gmail.com", mailContactKey("Name@GMAIL.COM"))
        assertEquals("Name@example.org", mailContactKey("Name@EXAMPLE.ORG"))
        assertNull(mailContactKey("Name <name@example.org>"))
        assertNotNull(mailContactPhotoUri("content://com.android.contacts/contacts/7/photo"))
        assertNull(mailContactPhotoUri("https://example.org/avatar.png"))
        assertNull(mailContactPhotoUri("content://other.example/contacts/7/photo"))
        assertNull(mailContactPhotoUri("file:///tmp/photo"))
    }

    @Test fun extractsReadableContentWithoutCssScriptsOrTracking() {
        val text = emailHtmlText("""
            <!doctype html><html><head><title>Hidden title</title>
            <style>.button-td:hover { color: red !important }</style></head>
            <body><div style="display: NONE !important">preheader privado</div>
            <table><tr><td><p>Olá &amp; bem-vindo!</p><p>Seu pedido foi concluído.</p></td></tr></table>
            <script>danger()</script><style>td{color:black}</style>
            <img src="https://test.invalid/pixel" alt="pixel">
            </body></html>
        """.trimIndent())
        assertEquals(listOf("Olá & bem-vindo!", "Seu pedido foi concluído."), text.lines().filter { it.isNotBlank() })
    }

    @Test fun newsletterKeepsParagraphsAndRestoresWrappedLinks() {
        val body = emailHtmlText("""
            <p>Uma frase que continua
            na mesma linha de leitura.</p><p>Outro assunto.</p>
            <a href="https://example.org/updates?id=123">Ver detalhes</a>
            <a href="javascript:alert(1)">Não executar</a>
        """.trimIndent())
        assertTrue(body.contains("Uma frase que continua na mesma linha de leitura."))
        assertTrue(body.contains("leitura.\n\nOutro assunto."))
        assertTrue(body.contains("Ver detalhes <https://example.org/updates?id=123>"))
        assertFalse(body.contains("javascript:"))
        assertEquals("https://example.org/abcdef", unwrapMailLinks("<<https://example.org/abc\ndef>>"))
        assertNull(mailWebLink("https://real.example@unexpected.example/path"))
        assertNull(mailWebLink("intent://example.org"))
    }

    @Test fun preservesNewsletterStructureWithoutScriptsFormsOrRemoteAssets() {
        val wire = encodeFormattedMail("""
            <body style="background-color:#202124;color:#fff">
            <h2>Boletim da escola</h2>
            <table><tr><td>Horários</td><td>8h</td></tr></table>
            <a style="background-color:#1a73e8;border-radius:12px;padding:8px"
                onclick="steal()" href="https://example.org/boletim">Ver detalhes</a>
            <img src="https://tracker.example/pixel" alt="rastreio">
            <form action="https://tracker.example/submit"><input autofocus></form>
            <div style="color:#aaa;background-image:url(https://tracker.example/css)">Rodapé</div>
            <a href="javascript:steal()">Inseguro</a><script>steal()</script>
            </body>
        """.trimIndent())
        val formatted = decodeFormattedMail(wire)
        val html = requireNotNull(formatted.html)
        assertTrue(formatted.plain.contains("Boletim da escola"))
        assertTrue(html.contains("<h2>"))
        assertTrue(html.contains("<table>"))
        assertTrue(html.contains("background-color:#202124"))
        assertTrue(html.contains("background-color:#1a73e8"))
        assertTrue(html.contains("https://example.org/boletim"))
        val defaultDocument = mobileMailDocument(html)
        for (unsafe in listOf("tracker.example", "onclick", "javascript:", "<form", "<script")) {
            assertFalse(unsafe, defaultDocument.contains(unsafe))
        }
        assertTrue(mobileMailDocument(html, true).contains("https://tracker.example/pixel"))
        cache().replaceInbox(inbox())
        cache().saveBody("17", "99", wire)
        assertEquals(formatted, decodeFormattedMail(requireNotNull(cache().body("17", "99"))))
        assertNull(decodeFormattedMail("Apenas texto").html)
    }

    @Test fun mobileMailKeepsNestedTableColumnsAndContainsWideContent() {
        val wire = encodeFormattedMail("""
            <table width="600" cellpadding="4"><tr><td>
              <table width="100%"><tr><td width="24%">Menu</td><td>Academias</td>
                <td>Planos</td><td>Produtos e Serviços</td></tr></table>
            </td></tr></table>
        """.trimIndent())
        val document = mobileMailDocument(requireNotNull(decodeFormattedMail(wire).html))
        val html = org.jsoup.Jsoup.parse(document)
        assertEquals(2, html.select("main.mail-content table").size)
        assertEquals("24%", html.select("main td[width]").single().attr("width"))
        assertEquals(listOf("Menu", "Academias", "Planos", "Produtos e Serviços"),
            html.select("main table table td").map { it.text() })
        assertTrue(html.select("table[width=600]").isEmpty())
        assertTrue(document.contains("max-width:100%"))
        assertTrue(document.contains("default-src 'none'"))
        assertFalse(document.contains("table-layout:fixed"))
        assertTrue(document.contains("overflow-wrap:anywhere"))
    }

    @Test fun formattedPreviewAndChatBothOmitHiddenNewsletterPreheaders() {
        val message = decodeFormattedMail(encodeFormattedMail("""
            <div style="display: NONE ! important">preheader oculto</div>
            <table style="visibility:hidden"><tr><td>horário antigo</td></tr></table>
            <p style="mso-hide: all">chamada duplicada</p>
            <h2>Horário confirmado</h2>
        """.trimIndent()))
        assertEquals("Horário confirmado", message.plain)
        val html = requireNotNull(message.html)
        assertTrue(html.contains("<h2>Horário confirmado</h2>"))
        for (hidden in listOf("preheader oculto", "horário antigo", "chamada duplicada")) {
            assertFalse(html.contains(hidden))
        }
    }

    @Test fun gmailCachePersistsCursorHeadersAndOpenedBodyByOwner() {
        val binding = "google:owner-a:INBOX"
        val header = MailHeader("m1", "Assunto salvo", "sender@example.invalid", "", true, threadId = "t1")
        cache("gmail-owner-a").saveGmailSnapshot("123", MailInbox(binding, "test@example.invalid", listOf(header)))
        cache("gmail-owner-a").saveBody(binding, "m1", "Corpo privado")
        val reopened = cache("gmail-owner-a")
        assertEquals("123", reopened.gmailSnapshot()?.first)
        assertEquals("Assunto salvo", reopened.gmailSnapshot()?.second?.items?.single()?.subject)
        assertEquals("Corpo privado", reopened.body(binding, "m1"))
        assertNull(cache("gmail-owner-b").gmailSnapshot())
        assertNull(reopened.body("google:owner-b:INBOX", "m1"))
        reopened.saveGmailSnapshot("124", MailInbox(binding, "test@example.invalid", emptyList()))
        assertNull(reopened.body(binding, "m1"))
    }

    @Test fun replyDraftSurvivesReopenButNotChangingMailboxOrRemovingIt() {
        cache().replaceInbox(inbox())
        cache().saveReplyDraft("17", "99", "Meu rascunho protegido")
        assertEquals("Meu rascunho protegido", cache().replyDraft("17", "99"))
        assertNull(cache().replyDraft("17", "100"))
        assertNull(cache().replyDraft("18", "99"))
        assertNull(cache("gmail2").replyDraft("17", "99"))
        File(folder.root, "gmail1").walk().filter(File::isFile).forEach {
            assertFalse(it.readText().contains("Meu rascunho protegido"))
        }
        cache().saveReplyDraft("17", "99", "")
        assertNull(cache().replyDraft("17", "99"))
        cache().saveReplyDraft("17", "99", "Outro rascunho")
        cache().replaceInbox(inbox("18"))
        cache().saveReplyDraft("17", "99", "Escrita tardia")
        assertNull(cache().replyDraft("17", "99"))
        assertNull(cache().replyDraft("18", "99"))
        val cached = cache()
        cached.saveReplyDraft("18", "99", "Ainda privado")
        cached.retire()
        cached.saveReplyDraft("18", "99", "Não pode voltar")
        assertNull(cache().replyDraft("18", "99"))
    }

    @Test fun legacyRecoveryDoesNotWriteOrOpenAnotherMailbox() {
        cache().replaceInbox(inbox())
        cache().saveReplyDraft("17", "99", "Rascunho local")
        val bytesBefore = File(folder.root, "gmail1").walk().filter(File::isFile)
            .associate { it.name to it.readBytes().toList() }
        val recovered = cache().legacyReplyDrafts().single()
        assertEquals("Assunto privado", recovered.subject)
        assertEquals("Rascunho local", recovered.text)
        assertTrue(cache("other-owner").legacyReplyDrafts().isEmpty())
        assertFalse(recovered.toString().contains(recovered.text))
        val bytesAfter = File(folder.root, "gmail1").walk().filter(File::isFile)
            .associate { it.name to it.readBytes().toList() }
        assertEquals(bytesBefore, bytesAfter)
    }

    @Test fun downloadsStayAfterRestartAndDoNotCrossAccountsOrUidValidity() {
        cache().replaceInbox(inbox())
        cache().saveBody("17", "99", "Mensagem privada")
        assertEquals("Assunto privado", cache().inbox()?.items?.single()?.subject)
        assertEquals("Mensagem privada", cache().body("17", "99"))
        assertNull(cache("gmail2").inbox())
        assertNull(cache("gmail2").body("17", "99"))
        File(folder.root, "gmail1").walk().filter(File::isFile).forEach {
            assertFalse(it.readText().contains("privad"))
        }
        cache().replaceInbox(inbox("18"))
        cache().saveBody("17", "99", "Leitura antiga")
        assertNull(cache().body("17", "99"))
        assertNull(cache().body("18", "99"))
    }

    @Test fun sentAndInboxWithSameUidAreSeparateAcrossRestart() {
        val outgoing = "s_0123456789abcdef01234567_18_99"
        cache().replaceInbox(MailInbox("17", "test@example.com", inbox().items + MailHeader(
            outgoing, "Enviado", "person@example.org", "", true, outgoing = true,
        )))
        cache().saveBody("17", "99", "Recebido")
        cache().saveBody("17", outgoing, "Enviado")
        assertEquals("Recebido", cache().body("17", "99"))
        assertEquals("Enviado", cache().body("17", outgoing))
        assertTrue(cache().inbox()!!.items.last().outgoing)
    }

    @Test fun removingMailboxClearsCopiesAndCannotReviveThemFromOldRefresh() {
        val open = cache()
        open.replaceInbox(inbox())
        open.saveBody("17", "99", "Mensagem")
        open.retire()
        open.replaceInbox(inbox())
        open.saveBody("17", "99", "Tentativa tardia")
        assertNull(cache().inbox())
        assertNull(cache().body("17", "99"))
    }

    @Test fun aChangedRecordIsNotReadAsVerifiedContent() {
        cache().replaceInbox(inbox())
        cache().saveBody("17", "99", "Original")
        val file = File(folder.root, "gmail1/msg_17_99.fmt3")
        file.writeBytes(file.readBytes().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() })
        assertNull(cache().body("17", "99"))
    }
}
