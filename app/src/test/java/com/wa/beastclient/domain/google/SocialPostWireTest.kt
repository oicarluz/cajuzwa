package com.wa.beastclient.domain.google

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=android.app.Application::class)
class SocialPostWireTest {
    private val circle="11111111-1111-4111-8111-111111111111"
    private val attachment=SocialPostAttachment("file_123","root_123",circle,"Praia.jpg","image/jpeg",3L,
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    @Test fun sharedFixture(){
        val raw=requireNotNull(javaClass.classLoader?.getResourceAsStream("social_posts_fixture.json")).bufferedReader().use{it.readText()}
        val op=SocialPostWire.read(JSONObject(raw))
        assertEquals("Memória de teste",op.post?.caption)
        assertEquals("fixture_file",op.post?.attachments?.single()?.fileId)
        assertEquals(op,SocialPostWire.read(SocialPostWire.json(op)))
    }
    @Test fun roundTripAndPrivateFields(){
        val post=SocialPostWire.newPost("Um dia para guardar.","Viagem",listOf("praia"),listOf(attachment),1000)
        assertEquals(post,SocialPostWire.read(SocialPostWire.json(post)))
        assertTrue(runCatching{SocialPostWire.read(SocialPostWire.json(post).put("audience","public"))}.isFailure)
        assertTrue(runCatching{SocialPostWire.newPost("","",emptyList(),emptyList(),1000)}.isFailure)
        assertTrue(runCatching{SocialPostWire.newPost("","",emptyList(),listOf(attachment.copy(sha256="bad")),1000)}.isFailure)
        assertTrue(runCatching{SocialPostWire.newPost("","",emptyList(),listOf(attachment,attachment),1000)}.isFailure)
    }
    @Test fun sameIdentityRetryAndEditPreservesOrder(){
        val first=SocialPostWire.newPost("Primeiro","",emptyList(),emptyList(),1000)
        val next=SocialPostWire.newPost("Outro","",emptyList(),emptyList(),2000)
        val updated=SocialPostWire.editPost(first,first.post!!.copy(caption="Editado"),3000)
        val active=SocialPostWire.activePosts(listOf(updated,next,first,first))
        assertEquals(listOf(next.entityId,first.entityId),active.map{it.entityId})
        assertEquals("Editado",active[1].post!!.caption)
        val removed=SocialPostWire.deletePost(updated,4000)
        assertEquals(listOf(next),SocialPostWire.activePosts(listOf(first,updated,next,removed)))
    }
    @Test fun concurrencyNeverChoosesLastTimestamp(){
        val first=SocialPostWire.newPost("Base","",emptyList(),emptyList(),1000)
        val left=SocialPostWire.editPost(first,first.post!!.copy(caption="Um"),2000)
        val right=SocialPostWire.editPost(first,first.post!!.copy(caption="Dois"),9000)
        val group=SocialPostWire.heads(listOf(first,left,right)).single()
        assertEquals(setOf(left.id,right.id),group.map{it.id}.toSet())
        assertTrue(SocialPostWire.activePosts(listOf(first,left,right)).isEmpty())
        assertTrue(runCatching{SocialPostWire.heads(listOf(left))}.isFailure)
        assertTrue(runCatching{SocialPostWire.heads(listOf(first,first.copy(post=first.post!!.copy(caption="Corrompido"))))}.isFailure)
    }
    @Test fun profileSingletonIsPrivateAndIndependent(){
        val p=SocialPostWire.profile(null,SocialProfileData("Pessoa","Memórias",attachment),5000)
        val q=SocialPostWire.profile(p,SocialProfileData("Pessoa","Atualizada"),6000)
        assertEquals(q,SocialPostWire.read(SocialPostWire.json(q)))
        assertEquals(listOf(q),SocialPostWire.heads(listOf(p,q)).single().let{it})
        assertTrue(runCatching{SocialPostWire.profile(null,SocialProfileData("Pessoa","",attachment.copy(mime="video/mp4")),5000)}.isFailure)
    }
}
