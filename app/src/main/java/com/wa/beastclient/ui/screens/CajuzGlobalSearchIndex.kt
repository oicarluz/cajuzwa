package com.wa.beastclient.ui.screens

import android.content.Context
import androidx.annotation.StringRes
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.domain.notes.CajuzNote
import com.wa.beastclient.domain.notes.CajuzNotesStore
import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class GlobalSearchModule(@StringRes val label: Int) {
    CONVERSATIONS(R.string.nav_chats), CONTACTS(R.string.carluz_search_contacts),
    AGENDA(R.string.cajuz_nav_agenda), KANBAN(R.string.carluz_search_kanban),
    NOTES(R.string.cajuz_notes), FINANCE(R.string.carluz_finance),
    SETTINGS(R.string.carluz_search_settings)
}

/** Routes contain identities, never stale editor drafts. Re-resolve against the active owner on arrival. */
internal data class GlobalSearchTarget(
    val module: GlobalSearchModule, val id: String,
    val kind: String = "", val owner: String? = null,
    val secondary: String = "", val day: String = "",
    val requiresUnlock: Boolean = false
)
internal data class GlobalSearchHit(
    val target: GlobalSearchTarget, val title: String, val subtitle: String = "",
    val searchable: List<String> = emptyList()
)
private fun normalizedSearch(s: String) = Normalizer.normalize(s.trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

internal fun GlobalSearchHit.matchesGlobal(query: String): Boolean {
    val terms = normalizedSearch(query).split(Regex("\\s+")).filter(String::isNotBlank)
    if (terms.isEmpty()) return false
    val haystack = normalizedSearch((listOf(title,subtitle)+searchable).joinToString(" "))
    val digits=query.filter(Char::isDigit)
    val numeric=digits.length>=3&&query.none{it.isLetter()}
    return terms.all { it in haystack } || (numeric&&digits in haystack.filter(Char::isDigit))
}
internal fun rankGlobalHits(rows: List<GlobalSearchHit>, query: String, module: GlobalSearchModule?): List<GlobalSearchHit> {
    val key = normalizedSearch(query)
    return rows.asSequence().filter { (module==null||it.target.module==module) && it.matchesGlobal(query) }
        .distinctBy { it.target }.groupBy { it.target.module }.toSortedMap(compareBy { it.ordinal }).values.flatMap { group ->
            group.sortedWith(compareBy<GlobalSearchHit> { if(normalizedSearch(it.title).startsWith(key)) 0 else 1 }
                .thenByDescending { it.target.day }.thenBy { normalizedSearch(it.title) }).take(if(module==null)12 else 60)
        }
}

internal fun globalChatHits(
    results: CajuzSearchResults, contacts: List<ContactEntity>, chats: List<ChatEntity>,
    hidden: Set<String>, aliases: Map<String,String>, query: String, unlocked: Boolean
): List<GlobalSearchHit> {
    val lockedIdentities = cajuzSearchProtectedIdentities(hidden + chats.filter{it.isLocked}.map{it.jid},aliases)
    val public = results.withoutProtected(lockedIdentities)
    val names = chats.associate { it.jid to it.name }
    val privateChats = if(unlocked) chats.filter{it.isLocked && normalizedSearch(query).isNotBlank()}
        .map { GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.CONVERSATIONS,it.jid,"chat",requiresUnlock=true),
            it.name.ifBlank{searchIdentity(it.jid)}, "",listOf(searchIdentity(it.jid))) } else emptyList()
    return public.chats.map{ GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.CONVERSATIONS,it.jid,"chat"),
        it.name.ifBlank{searchIdentity(it.jid)},it.lastMessagePreview,listOf(searchIdentity(it.jid))) } +
        public.messages.map{GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.CONVERSATIONS,it.id,"message",secondary=it.chatJid),
            names[it.chatJid].orEmpty().ifBlank{searchIdentity(it.chatJid)},it.body.ifBlank{it.audioTranscript.orEmpty()})} +
        contacts.filter{searchIdentity(it.jid) !in lockedIdentities}.map{GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.CONTACTS,it.jid,"contact"),
            it.name.ifBlank{searchIdentity(it.jid)},searchIdentity(it.jid))} + privateChats
}

internal data class GlobalLocalIndex(val rows: List<GlobalSearchHit> = emptyList(), val owner: String? = null,
    val driveConnected: Boolean = false, val failed: Boolean = false)
private fun DriveOp.globalField(key: String) = data?.get(key)?.toString().orEmpty()
private fun activeSearchHeads(records: List<DriveRecord>) = driveHeads(records.map(DriveRecord::op))
    .mapNotNull{it.singleOrNull()?.takeUnless(DriveOp::deleted)}

internal fun projectGlobalLocalIndex(
    owner: String?, driveConnected: Boolean, common: List<DriveRecord>, local: List<CajuzNote>,
    wallet: List<DriveRecord>, ledger: List<DriveRecord>, legacyFinance: List<DriveRecord>, categories: List<DriveRecord>
): GlobalLocalIndex {
    val known = common.map{it.op.entityId}.toSet()
    val heads = if(driveConnected) activeSearchHeads(common) else emptyList()
    val boards = heads.filter{it.kind=="board"}.associate{it.entityId to it.globalField("title")}
    val columns = heads.filter{it.kind=="column"}.associate{it.entityId to it.globalField("title")}
    val rows = mutableListOf<GlobalSearchHit>()
    val workspace = NoteWorkspaceIndex(common.map{it.op})
    heads.filter{it.kind=="note"}.forEach{op->
        val body = op.globalField("body")
        val title = op.globalField("title").ifBlank{body.lineSequence().firstOrNull().orEmpty()}
        rows+=GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.NOTES,op.entityId,"note",owner),title,body.take(180),
            listOf(body, boards[workspace.resolve(op).workspaceId].orEmpty()))
    }
    local.filter{it.id !in known && (it.driveOwner==null||it.driveOwner==owner)}.forEach{note->
        rows+=GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.NOTES,note.id,"local-note",owner),
            note.title.ifBlank{note.body.lineSequence().firstOrNull().orEmpty()},note.body.take(180),listOf(note.body))
    }
    heads.filter{it.kind=="card" && it.globalField("boardId") in boards && it.globalField("columnId") in columns}.forEach{op->
        val where=listOf(boards[op.globalField("boardId")].orEmpty(),columns[op.globalField("columnId")].orEmpty()).filter(String::isNotBlank).joinToString(" · ")
        rows+=GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.KANBAN,op.entityId,"card",owner),
            op.globalField("title"),where,listOf(op.globalField("body")))
    }
    if(driveConnected) {
        val view=projectFinanceLedger(wallet,ledger)
        val accountTitles=view.accounts.associate{it.id to it.title}
        val allFinance=wallet+ledger
        fun add(op:DriveOp, title:String, sub:String, day:String="", fields:List<String> = emptyList()){
            rows+=GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.FINANCE,op.entityId,op.kind,owner,day=day),
                title,sub,fields)
        }
        view.accounts.filterNot{archivedFinance(it,wallet,view.accounts)}.forEach{a->add(a.op,a.title,accountTitles[a.field("bankId")].orEmpty())}
        view.postings.groupBy{it.source.entityId}.values.forEach{postings->
            val p=postings.first();val op=p.source
            val day=op.globalField("day").ifBlank{p.acquired.toString()}
            val targets=postings.mapNotNull{accountTitles[it.target]}.distinct().joinToString(" · ")
            add(op,op.globalField("title"),listOf(brazilianDateLabel(day),targets,p.category.orEmpty()).filter(String::isNotBlank).joinToString(" · "),
                day,listOf(p.category.orEmpty(),targets,day,java.math.BigDecimal.valueOf(p.signed,2).abs().toPlainString().replace('.',','))+inheritedFinanceTags(op,allFinance).orEmpty())
        }
        view.recurring.filter{it.globalField("target") in accountTitles}.forEach{op->
            add(op,op.globalField("title"),listOf(accountTitles[op.globalField("target")].orEmpty(),op.globalField("category")).joinToString(" · "),
                op.globalField("start"),listOf(op.globalField("category"),op.globalField("start"))+inheritedFinanceTags(op,allFinance).orEmpty())
        }
        financeItems(legacyFinance).filter{it.kind=="financeEntry"}.forEach{a->add(a.op,a.title,brazilianDateLabel(a.field("day")),a.field("day"))}
        financeCategories(categories,view.postings,FinanceWallet.PERSONAL).filterNot{it.archived}.forEach{cat->
            rows+=GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.FINANCE,cat.name,"category",owner),cat.label,"",listOf(cat.name))
        }
    }
    return GlobalLocalIndex(rows,owner,driveConnected)
}

internal suspend fun readGlobalLocalIndex(context:Context, profile:String):GlobalLocalIndex = withContext(Dispatchers.IO) {
    if(profile.isBlank())return@withContext GlobalLocalIndex()
    val binding=GoogleOwnerBinding(context,profile)
    val config=binding.settings()
    val owner=config?.owner?.subject
    val drive=config!=null && GoogleModule.DRIVE in config.modules
    val common=owner?.let{EncryptedDriveJournal(context,profile,it).records()}.orEmpty()
    val local=CajuzNotesStore(context).load(profile).getOrThrow()
    fun read(namespace:DriveNamespace)=if(drive&&owner!=null)EncryptedDriveJournal(context,profile,owner,namespace).records() else emptyList()
    val result=projectGlobalLocalIndex(owner,drive,common,local,read(DriveNamespace.FINANCE_WALLETS),
        read(DriveNamespace.FINANCE_LEDGER),read(DriveNamespace.FINANCE),read(DriveNamespace.FINANCE_CATEGORIES))
    if(binding.settings()!=config)throw DriveIntegrityException()
    result
}
internal fun globalAgendaHit(event:CajuzCalendarEvent,owner:String) = GlobalSearchHit(
    GlobalSearchTarget(GlobalSearchModule.AGENDA,event.id,"event",owner,event.calendarId,event.start.toLocalDate().toString()),
    event.title, listOf(brazilianDateLabel(event.start.toLocalDate().toString()),event.calendarName,event.location).filter(String::isNotBlank).joinToString(" · "),
    listOf(event.description,event.location,event.calendarName,event.start.toString())
)

internal data class GlobalAgendaIndex(val rows:List<GlobalSearchHit> = emptyList(),val failed:Boolean=false,val disconnected:Boolean=false,val cached:Boolean=false)
internal suspend fun findGlobalAgenda(context:Context,profile:String,query:String,online:Boolean=true):GlobalAgendaIndex {
    if(profile.isBlank()||query.trim().length<2)return GlobalAgendaIndex()
    val binding=GoogleOwnerBinding(context,profile)
    val cfg=binding.settings()?.takeIf{GoogleModule.CALENDAR in it.modules} ?: return GlobalAgendaIndex(disconnected=true)
    val cache=GoogleAgendaCache(context,profile,cfg.owner.subject)
    val zone=ZoneId.systemDefault()
    suspend fun sameOwner() = binding.settings()?.let { it.owner.subject == cfg.owner.subject && GoogleModule.CALENDAR in it.modules } == true
    fun hits(reads:List<GoogleCalendarRead>) = reads.flatMap { r ->
        r.rows.orEmpty().mapNotNull { googleOccurrence(it,zone,r.source.pair) }
    }.distinctBy { it.calendarId to it.id }.map { globalAgendaHit(it,cfg.owner.subject) }.filter { it.matchesGlobal(query) }
    suspend fun offline():GlobalAgendaIndex {
        val rows=hits(cache.all(zone))
        if(!sameOwner())return GlobalAgendaIndex(disconnected=true)
        return GlobalAgendaIndex(rows=rows,failed=true,cached=rows.isNotEmpty())
    }
    if(!online)return offline()
    return cache.serialized { try {
        val activity=context.googleActivity() ?: return@serialized offline()
        val auth=GoogleAccess(activity)
        val response=auth.request(GoogleModule.CALENDAR,cfg.owner)
        if(response.hasResolution()) { cache.restrict(emptyList()); return@serialized GlobalAgendaIndex(disconnected=true) }
        val access=auth.verified(response,cfg.owner)
        val api=GoogleCalendarApi()
        val today=LocalDate.now(zone)
        val start=today.minusYears(1).atStartOfDay(zone).toInstant()
        val end=today.plusYears(1).plusDays(1).atStartOfDay(zone).toInstant()
        val sources=readableGoogleCalendars(api.calendars(access))
        val reads=loadGoogleCalendarCollection(sources){ source -> api.searchOccurrences(access,source.id,start,end,query.trim()) }
        if(!sameOwner())return@serialized GlobalAgendaIndex(disconnected=true)
        cache.restrict(sources, reads.filter{it.denied}.map{it.source.id}.toSet())
        val failedSources=reads.filter{it.failed&&!it.denied}.map{it.source.id}.toSet()
        val saved=hits(cache.all(zone).filter{it.source.id in failedSources})
        if(!sameOwner())return@serialized GlobalAgendaIndex(disconnected=true)
        GlobalAgendaIndex(rows=(hits(reads)+saved).distinctBy{it.target},failed=reads.any{it.failed},cached=saved.isNotEmpty())
    } catch(e:CancellationException){throw e}
      catch(e:Exception){
          if(agendaCacheFallback(e))offline()
          else {
              if(sameOwner() && (e is GoogleIdentityException || e is GoogleApiError && e.status in setOf(401,403)))cache.restrict(emptyList())
              GlobalAgendaIndex(failed=true)
          }
      }
    }
}
