package com.wa.beastclient.domain.google

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SharedKanbanStagesTest {
    private val defaults=listOf("A fazer","Em andamento","Concluído")
    private fun board(title:String)=DriveOp.create("board",data=mapOf("title" to title))
    private fun column(board:DriveOp,title:String,position:Double)=DriveOp.create("column",data=mapOf(
        "boardId" to board.entityId,"title" to title,"position" to position))
    private fun card(board:DriveOp,col:DriveOp)=DriveOp.create("card",data=mapOf(
        "boardId" to board.entityId,"columnId" to col.entityId,"title" to "Tarefa","body" to "Conteúdo","position" to 1024.0))
    private fun active(ops:List<DriveOp>)=driveHeads(ops).mapNotNull{it.singleOrNull()?.takeUnless(DriveOp::deleted)}
    private fun change(ops:List<DriveOp>,change:SharedKanbanChange)=ops+planSharedKanban(ops,defaults,change,sharedKanbanToken(ops))
    private fun columns(ops:List<DriveOp>,board:String)=active(ops).filter{it.kind=="column"&&it.data?.get("boardId")==board}
        .sortedBy{it.data?.get("position") as Double}
    private fun names(ops:List<DriveOp>,board:String)=columns(ops,board).map{it.data?.get("title")}

    @Test fun existingDistinctStagesAndDuplicateSameNamesMigrateWithoutLosingTaskOrColumnIds() {
        val a=board("Cliente A");val b=board("Cliente B")
        val a1=column(a,"A fazer",1024.0);val a2=column(a,"Revisão",2048.0);val a3=column(a,"A fazer",3072.0)
        val b1=column(b,"a FAZER",1024.0);val b2=column(b,"Feito",2048.0)
        val task=card(a,a3); val second=card(b,b2)
        val input=listOf(a,b,a1,a2,a3,b1,b2,task,second)
        val migrated=input+planSharedKanban(input,defaults)
        val snapshot=sharedKanbanSnapshot(migrated)
        assertFalse(snapshot.blocked)
        assertEquals(4,snapshot.catalog!!.stages.size)
        assertEquals(names(migrated,a.entityId),names(migrated,b.entityId))
        assertTrue(active(migrated).map{it.entityId}.containsAll(input.map{it.entityId}))
        assertTrue(active(migrated).single{it.entityId==task.entityId}.sameContent(task))
        assertTrue(active(migrated).single{it.entityId==second.entityId}.sameContent(second))
        assertTrue(planSharedKanban(migrated,defaults).isEmpty())
    }

    @Test fun addRenameRemoveAndNewWorkspaceReuseGlobalCatalogAndPreserveIdentities() {
        val id=UUID.randomUUID().toString(); val next=UUID.randomUUID().toString()
        var ops=change(emptyList(),SharedKanbanChange.NewBoard("A",id))
        ops=change(ops,SharedKanbanChange.Add("Validar com cliente"))
        ops=change(ops,SharedKanbanChange.NewBoard("B",next))
        val stage=sharedKanbanSnapshot(ops).catalog!!.stages.last()
        assertEquals(defaults+"Validar com cliente",names(ops,id))
        assertEquals(names(ops,id),names(ops,next))
        ops=change(ops,SharedKanbanChange.Rename(stage.id,"Aprovação"))
        assertEquals(stage.members,sharedKanbanSnapshot(ops).catalog!!.stages.last().members)
        val b=active(ops).single{it.entityId==next}
        val c=columns(ops,next).last()
        val task=card(b,c)
        assertTrue(runCatching{change(ops+task,SharedKanbanChange.Remove(stage.id))}.exceptionOrNull() is SharedKanbanOccupiedException)
        val removed=change(ops,SharedKanbanChange.Remove(stage.id))
        assertEquals(defaults,names(removed,id));assertEquals(defaults,names(removed,next))
        assertTrue(sharedKanbanSnapshot(removed).catalog!!.retired.keys.containsAll(stage.members.values))

        // A stale offline card references the same retired column. Restore
        // only a recovery column in that workspace; not the canonical stage.
        val recovered=removed+task+planSharedKanban(removed+task,defaults)
        assertEquals(defaults,names(recovered,id))
        assertEquals(defaults+"Aprovação (recuperação)",names(recovered,next))
        assertEquals(defaults,sharedKanbanSnapshot(recovered).catalog!!.stages.map{it.title})
        assertTrue(active(recovered).single{it.entityId==task.entityId}.sameContent(task))
        val moved=DriveOp.create("card",task.entityId,listOf(task.opId),task.data!!+("columnId" to columns(recovered,next).first().entityId))
        val finished=recovered+moved+planSharedKanban(recovered+moved,defaults)
        assertEquals(defaults,names(finished,next))
        assertTrue(active(finished).single{it.entityId==task.entityId}.sameContent(moved))
        assertTrue(planSharedKanban(finished,defaults).isEmpty())
    }

    @Test fun legacyNamesAndMetadataInheritanceDoNotReintroduceRetiredGlobalStages() {
        val id=UUID.randomUUID().toString()
        var ops=change(emptyList(),SharedKanbanChange.NewBoard("A",id))
        val target=sharedKanbanSnapshot(ops).catalog!!.stages.last()
        ops=change(ops,SharedKanbanChange.Remove(target.id))
        val anchor=sharedKanbanSnapshot(ops).anchor!!
        // Legacy board rename writes no catalog metadata but ancestry survives.
        val renamed=DriveOp.create("board",anchor.entityId,listOf(anchor.opId),mapOf("title" to "Renomeado"))
        val legacy=board("Web");val legacyCol=column(legacy,"Concluído",3072.0)
        val legacyNew=column(legacy,"Revisar",2048.0)
        val input=ops+renamed+legacy+legacyCol+legacyNew
        val synced=input+planSharedKanban(input,defaults)
        assertEquals(listOf("A fazer","Em andamento","Revisar"),names(synced,id))
        assertEquals(names(synced,id),names(synced,legacy.entityId))
        assertTrue(sharedKanbanSnapshot(synced).catalog!!.retired.containsKey(legacyCol.entityId))
        assertFalse(active(synced).any{it.entityId==legacyCol.entityId})
        assertTrue(planSharedKanban(synced,defaults).isEmpty())
    }

    @Test fun partialAncestryConflictedCardsStaleTokenAndAnchorRemovalDoNotMutateCatalog() {
        val id=UUID.randomUUID().toString()
        val base=change(emptyList(),SharedKanbanChange.NewBoard("A",id))
        val anchor=sharedKanbanSnapshot(base).anchor!!
        val partial=DriveOp.create("board",anchor.entityId,listOf(UUID.randomUUID().toString()),anchor.data)
        assertTrue(planSharedKanban(base+partial,defaults).isEmpty())
        assertTrue(sharedKanbanSnapshot(base+partial).blocked)
        val col=columns(base,id).first();val task=card(anchor,col)
        val remove=DriveOp.create("card",task.entityId,listOf(task.opId),null)
        val edit=DriveOp.create("card",task.entityId,listOf(task.opId),task.data!!+("title" to "Outro"))
        assertTrue(planSharedKanban(base+task+remove+edit,defaults).isEmpty())
        assertTrue(sharedKanbanSnapshot(base+task+remove+edit).blocked)
        val renamed=DriveOp.create("board",id,listOf(anchor.opId),mapOf("title" to "B"))
        assertTrue(runCatching{planSharedKanban(base+renamed,defaults,SharedKanbanChange.Add("Teste"),sharedKanbanToken(base))}.exceptionOrNull() is SharedKanbanUnavailableException)
        val gone=DriveOp.create("board",id,listOf(anchor.opId),null)
        assertTrue(sharedKanbanSnapshot(base+gone).blocked)
        assertTrue(planSharedKanban(base+gone,defaults).isEmpty())
    }

    @Test fun incompatibleSharedCatalogHeadsRemainInConflictInsteadOfGenericTitleSelection() {
        val boardId=UUID.randomUUID().toString()
        val base=change(emptyList(),SharedKanbanChange.NewBoard("A",boardId))
        val left=planSharedKanban(base,defaults,SharedKanbanChange.Add("Uma"))
        val right=planSharedKanban(base,defaults,SharedKanbanChange.Add("Outra"))
        val all=base+left+right
        val versions=driveHeads(all).single{it.first().kind=="board"}
        assertTrue(divergentSharedKanbanCatalogs(all,versions))
        assertTrue(boardCarriesSharedKanbanCatalog(all,boardId))
        assertTrue(sharedKanbanSnapshot(all).blocked)
        assertTrue(planSharedKanban(all,defaults).isEmpty())
    }

    private class Journal:DriveJournal {
        private val rows=linkedMapOf<String,DriveRecord>()
        override fun records()=rows.values.toList()
        override fun put(record:DriveRecord){rows[record.op.opId]=record}
    }
    private class Cloud:DriveRemote {
        val files=linkedMapOf<String,DriveOp>()
        var offline=false
        private var counter=0
        override suspend fun list(page:String?):DrivePage {
            if(offline)throw IOException()
            val rows=files.map{DriveRemoteFile(it.key,it.value.opId)}
            return if(page==null&&rows.size>1)DrivePage(rows.take(1),"next")
                else DrivePage(if(page==null)rows else rows.drop(1),null)
        }
        override suspend fun fetch(fileId:String)=files.getValue(fileId)
        override suspend fun reserve()="reservation-${++counter}"
        override suspend fun create(fileId:String,op:DriveOp):Boolean {
            if(files.containsKey(fileId))return false
            files[fileId]=op;return true
        }
    }

    @Test fun productionSyncRefreshesAllPagesBeforeDeleteAndDoesNotPlanWhenOffline()=runBlocking {
        val journal=Journal();val cloud=Cloud();val sync=DriveSync(journal)
        val id=UUID.randomUUID().toString()
        sync.editSharedKanban(cloud,defaults,SharedKanbanChange.NewBoard("A",id),emptySet()){}
        sync.syncSharedKanban(cloud,defaults){}
        assertFalse(journal.records().any{it.pending})
        val rows=journal.records().map(DriveRecord::op)
        val stage=sharedKanbanSnapshot(rows).catalog!!.stages.first()
        val task=card(sharedKanbanSnapshot(rows).anchor!!,columns(rows,id).first())
        cloud.files["late-task"]=task
        val blocked=runCatching{sync.editSharedKanban(cloud,defaults,SharedKanbanChange.Remove(stage.id),sharedKanbanToken(rows)){}}
        assertTrue(blocked.exceptionOrNull() is SharedKanbanOccupiedException)
        assertTrue(journal.records().any{it.op.sameContent(task)})
        assertFalse(journal.records().any{it.pending})
        val before=journal.records().map{it.op.opId}
        cloud.offline=true
        assertTrue(runCatching{sync.editSharedKanban(cloud,defaults,SharedKanbanChange.Add("Outra"),sharedKanbanToken(rows)){} }.isFailure)
        assertEquals(before,journal.records().map{it.op.opId})
    }
}
