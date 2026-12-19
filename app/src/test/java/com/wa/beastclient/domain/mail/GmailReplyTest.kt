package com.wa.beastclient.domain.mail

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeUtility

class GmailReplyTest {
    private val session = Session.getInstance(Properties())
    private val a = mailAccount("account-a@gmail.com", "", "fake pass")!!
    private val b = mailAccount("account-b@gmail.com", "", "fake pass")!!
    private fun mail(subject: String, id: String) = MimeMessage(session).apply {
        setFrom(InternetAddress("teacher@example.org"))
        replyTo = arrayOf(InternetAddress("office@example.org"))
        setSubject(subject, "UTF-8")
        setHeader("Message-ID", id)
        setHeader("References", "<root@example.org>")
    }

    @Test fun olderCardUsesItsOwnSubjectReferencesReplyToAndMailbox() {
        val older = mail("Reunião anterior", "<old@example.org>")
        val newer = mail("Evento novo", "<new@example.org>")
        val fromA = gmailReplyTarget(a, "10", "12", older)
        val fromB = gmailReplyTarget(b, "10", "12", older)
        assertNotEquals(fromA.mailboxId, fromB.mailboxId)
        assertNotEquals(fromA, gmailReplyTarget(a, "10", "13", newer))
        val message = gmailReplyMessage(session, fromA, "Segue o arquivo.", GmailAttachment("bilhete.txt", byteArrayOf(1, 2, 3)))
        val raw = ByteArrayOutputStream().also { message.writeTo(it) }.toByteArray()
        val parsed = MimeMessage(session, raw.inputStream())
        assertEquals("account-a@gmail.com", parsed.from.single().toString())
        assertEquals("office@example.org", parsed.getRecipients(Message.RecipientType.TO).single().toString())
        assertEquals("Re: Reunião anterior", parsed.subject)
        assertEquals("<old@example.org>", parsed.getHeader("In-Reply-To", null))
        assertEquals("<root@example.org> <old@example.org>", MimeUtility.unfold(parsed.getHeader("References", null)))
        val content = parsed.content as Multipart
        assertEquals(2, content.count)
        assertEquals("bilhete.txt", content.getBodyPart(1).fileName)
        assertArrayEquals(byteArrayOf(1, 2, 3), content.getBodyPart(1).inputStream.readBytes())
    }

    @Test fun blocksListMultipleRecipientsAndNonGmail() {
        val original = mail("Aviso", "<notice@example.org>")
        original.replyTo = arrayOf(InternetAddress("one@example.org"), InternetAddress("two@example.org"))
        assertThrows(MailException::class.java) { gmailReplyTarget(a, "10", "12", original) }
        original.replyTo = arrayOf(InternetAddress("one@example.org"))
        original.setHeader("List-Post", "<mailto:list@example.org>")
        assertThrows(MailException::class.java) { gmailReplyTarget(a, "10", "12", original) }
        assertFalse(mailAccount("account@gmail.com", "imap.example.org", "fake")!!.canReplyWithGmail)
        assertFalse(mailAccount("account@example.org", "imap.gmail.com", "fake")!!.canReplyWithGmail)
    }

    @Test fun sanitizesUntrustedFileNames() {
        assertEquals("bilhete.txt", replyAttachmentName("other/path/bilhete.txt\r\n"))
        assertEquals("anexo", replyAttachmentName("\u0000"))
    }
}
