package com.wa.beastclient.ui.screens

import org.junit.Assert.*
import org.junit.Test

class CajuzRecentSearchesTest {
    private val settings=GlobalSearchTarget(GlobalSearchModule.SETTINGS,"all")
    private val public=GlobalSearchTarget(GlobalSearchModule.CONVERSATIONS,"123@lid","chat")
    private val locked=public.copy(requiresUnlock=true)
    private val note=GlobalSearchTarget(GlobalSearchModule.NOTES,"note","note","google-one")

    @Test fun historyNeverCrossesAccountOrGeneration() {
        val r=CajuzRecentSearches()
        r.activate("one",1)
        r.use("one",1,"one term",null,settings,false,emptySet())
        assertEquals(1,r.visible("one",1,false,emptySet(),null).size)
        assertTrue(r.visible("two",1,false,emptySet(),null).isEmpty())
        assertTrue(r.visible("one",2,false,emptySet(),null).isEmpty())
        r.activate("two",2)
        r.use("one",1,"late click",null,settings,false,emptySet())
        assertTrue(r.visible("two",2,false,emptySet(),null).isEmpty())
        r.activate("one",3)
        assertTrue(r.visible("one",3,false,emptySet(),null).isEmpty())
    }

    @Test fun lockedFlowAndPreviouslyPublicPeersCannotLeakIntoHistory() {
        val r=CajuzRecentSearches()
        r.activate("one",1)
        r.use("one",1,"locked secret",null,locked,false,emptySet())
        r.use("one",1,"unlock term",null,settings,true,emptySet())
        r.use("one",1,"locked alias",null,public,false,setOf("123"))
        val message=GlobalSearchTarget(GlobalSearchModule.CONVERSATIONS,"msg","message",secondary="123@lid")
        r.use("one",1,"message term",null,message,false,setOf("123"))
        assertTrue(r.visible("one",1,false,emptySet(),null).isEmpty())
        r.use("one",1,"public search",null,public,false,emptySet())
        r.use("one",1,"theme",null,settings,false,emptySet())
        assertTrue(r.visible("one",1,true,emptySet(),null).isEmpty())
        assertEquals(listOf("theme"),r.visible("one",1,false,setOf("123"),null).map{it.query})
        r.pruneProtected("one",1,setOf("123"))
        assertEquals(listOf("theme"),r.visible("one",1,false,emptySet(),null).map{it.query})
    }

    @Test fun replayAndRemoveAreOwnerScopedAndDeduplicated() {
        val r=CajuzRecentSearches()
        r.activate("one",1)
        r.use("one",1,"Note",null,note,false,emptySet())
        r.use("one",1,"Theme",null,settings,false,emptySet())
        r.use("one",1,"theme",GlobalSearchModule.SETTINGS,settings,false,emptySet())
        assertEquals(listOf("theme"),r.visible("one",1,false,emptySet(),"google-two").map{it.query})
        val visible=r.visible("one",1,false,emptySet(),"google-one")
        assertEquals(listOf("theme","Note"),visible.map{it.query})
        assertEquals(GlobalSearchModule.SETTINGS,visible.first().module)
        r.remove("one",1,visible.first())
        assertEquals(listOf("Note"),r.visible("one",1,false,emptySet(),"google-one").map{it.query})
    }
}
