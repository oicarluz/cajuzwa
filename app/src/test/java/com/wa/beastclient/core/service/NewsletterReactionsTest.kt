package com.wa.beastclient.core.service
import com.wa.beastclient.data.db.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class NewsletterReactionsTest {
    @Test fun serverIdIsNeverGuessedFromOpaqueIdOrOtherChannel() {
        fun m(id:String, sid:String="", chat:String="123@newsletter") =
            MessageEntity(id, chat, chat, timestamp=1, newsletterServerId=sid)
        assertEquals("42", newsletterReactionServerId(m("opaque_999", "42")))
        assertEquals("51", newsletterReactionServerId(m("nl_123_51")))
        assertEquals(null, newsletterReactionServerId(m("opaque_999")))
        assertEquals(null, newsletterReactionServerId(m("nl_456_51")))
        assertEquals(null, newsletterReactionServerId(m("nl_123_0")))
        assertEquals(null, newsletterReactionServerId(m("nl_123_51", "nonnumeric")))
        assertEquals(null, newsletterReactionServerId(m("nl_123_51", "42", "123@s.whatsapp.net")))
    }
}
