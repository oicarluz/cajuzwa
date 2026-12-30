package com.wa.beastclient.ui.screens

import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.domain.notes.CajuzNote
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class CajuzGlobalSearchIndexTest {
    private fun rec(op:DriveOp)=DriveRecord(op,false)
    @Test fun modulesSearchCurrentHeadsAndKeepOwnerAndIdentity() {
        val board=DriveOp.create("board",data=mapOf("title" to "Trabalho"))
        val column=DriveOp.create("column",data=mapOf("boardId" to board.entityId,"title" to "Em andamento","position" to 1024.0))
        val card=DriveOp.create("card",data=mapOf("boardId" to board.entityId,"columnId" to column.entityId,"title" to "Reunião","body" to "Projeto","position" to 1024.0))
        val note=DriveOp.create("note",data=mapOf("title" to "Reunião","body" to "Informações do projeto"),noteWorkspace=board.entityId)
        val deleted=DriveOp.create("note",data=mapOf("title" to "Reunião apagada","body" to "segredo"))
        val tomb=DriveOp.create("note",deleted.entityId,listOf(deleted.opId),data=null)
        val bank=DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to "Nubank","color" to "#123456","opening" to "1000"))
        val purchase=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "personal","target" to bank.entityId,"title" to "Almoço","day" to "2026-12-30","direction" to "expense","cents" to "2500"),financeCategory="Alimentação",financeTags=listOf("Reunião"))
        val index=projectGlobalLocalIndex("owner",true,listOf(board,column,card,note,deleted,tomb).map(::rec),
            listOf(CajuzNote(note.entityId,"Duplicada","Reunião",false,0,"owner"),
                CajuzNote("old","Privada","Reunião",false,0,"other")),
            listOf(bank,purchase).map(::rec),emptyList(),emptyList(),emptyList())
        val found=rankGlobalHits(index.rows,"reuniao",null)
        assertEquals(setOf(GlobalSearchModule.KANBAN,GlobalSearchModule.NOTES,GlobalSearchModule.FINANCE),found.map{it.target.module}.toSet())
        assertEquals(setOf(card.entityId,note.entityId,purchase.entityId),found.map{it.target.id}.toSet())
        assertTrue(found.all{it.target.owner=="owner"})
        assertEquals(listOf(note.entityId),rankGlobalHits(index.rows,"reuniao",GlobalSearchModule.NOTES).map{it.target.id})
        val disconnected=projectGlobalLocalIndex("owner",false,listOf(note).map(::rec),listOf(CajuzNote(note.entityId,"Duplicada","Reunião",false,0,"owner")),emptyList(),emptyList(),emptyList(),emptyList())
        assertTrue(disconnected.rows.isEmpty())
    }
    @Test fun lockAndAliasNeverLeakMessagesAndNamesRequireUnlock() {
        val locked=ChatEntity("200@s.whatsapp.net","Privada",isLocked=true,lastMessagePreview="Segredo")
        val alias=ChatEntity("918@lid","Privada alias",lastMessagePreview="Segredo")
        val chat=ChatEntity("100@s.whatsapp.net","Pública",lastMessagePreview="Segredo")
        val messages=listOf(MessageEntity("msg",chat.jid,chat.jid,timestamp=1,body="Segredo"),
            MessageEntity("private",locked.jid,locked.jid,timestamp=2,body="Segredo"),
            MessageEntity("alias",alias.jid,alias.jid,timestamp=3,body="Segredo"))
        val all=listOf(locked,alias,chat)
        val result=CajuzSearchResults(all,emptyList(),messages)
        val contacts=listOf(ContactEntity(alias.jid,"Privada alias"),ContactEntity(chat.jid,"Pública"))
        val hidden=setOf(locked.jid)
        val aliases=mapOf(alias.jid to locked.jid)
        val closed=globalChatHits(result,contacts,all,hidden,aliases,"segredo",false)
        assertFalse(closed.any{it.target.id in setOf(locked.jid,alias.jid,"private","alias")})
        val opened=globalChatHits(result,contacts,all,hidden,aliases,"privada",true)
        val privateHits=rankGlobalHits(opened,"privada",null)
        assertEquals(listOf(locked.jid),privateHits.map{it.target.id})
        assertTrue(privateHits.single().target.requiresUnlock)
        assertEquals("",privateHits.single().subtitle)
    }
}
