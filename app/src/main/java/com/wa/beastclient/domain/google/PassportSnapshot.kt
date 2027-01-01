package com.wa.beastclient.domain.google

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

private const val MAX_PASSPORT_BYTES = 8 * 1024 * 1024
internal data class PassportConnection(val id:String,val name:String,val status:String,val updatedAt:String)
internal data class PassportAccount(val id:String,val itemId:String,val type:String,val name:String,
                                   val balance:Long?,val limit:Long?,val available:Long?,
                                   val subtype:String="",val brand:String="",val closeDate:LocalDate?=null,val dueDate:LocalDate?=null,val holderKind:String="")
internal data class PassportTransaction(val id:String,val accountId:String,val providerId:String,val day:LocalDate,
    val cents:Long,val direction:String,val status:String,val title:String,val category:String,
    val installmentNumber:Int?,val totalInstallments:Int?,val paymentMethod:String,
    val operationType:String="",val categoryId:String="",val purchaseDay:LocalDate?=null,
    val billId:String="",val forecastMonth:String="",val referenceHash:String="",
    val billPostDate:LocalDate?=null,val billDueDate:LocalDate?=null,val billCloseDate:LocalDate?=null) {
    val signed get() = cents * if(direction=="CREDIT") 1L else -1L
}
internal data class PassportSnapshot(val generated:Instant,val connections:List<PassportConnection>,
    val accounts:List<PassportAccount>,val transactions:List<PassportTransaction>,
    val from:LocalDate=generated.atZone(java.time.ZoneOffset.UTC).toLocalDate().minusDays(90),
    val to:LocalDate=generated.atZone(java.time.ZoneOffset.UTC).toLocalDate(),val schema:Int=1)

private fun JSONObject.strictText(key:String,max:Int,blank:Boolean=false):String {
    val s=opt(key) as? String ?: throw DriveIntegrityException()
    if(s.length>max || (!blank && s.isBlank()) || s.any { it.code<32 || it.code==127 }) throw DriveIntegrityException()
    return s
}
private fun JSONObject.optionalText(key:String,max:Int):String = if(!has(key)||isNull(key)) "" else strictText(key,max,true)
private fun JSONObject.optionalDay(key:String):LocalDate? = optionalText(key,10).takeIf{it.isNotEmpty()}?.let {
    parseFinanceDate(it)?:throw DriveIntegrityException()
}
private fun JSONObject.strictId(key:String):String {
    val s=strictText(key,36)
    if(runCatching { UUID.fromString(s).toString()==s.lowercase() }.getOrDefault(false).not())throw DriveIntegrityException()
    return s
}
private fun JSONObject.strictCents(key:String,nullable:Boolean=false):Long? {
    if(nullable&&isNull(key))return null
    val s=strictText(key,12)
    if(!s.matches(Regex("-?(0|[1-9][0-9]{0,10})")))throw DriveIntegrityException()
    return s.toLong()
}
private fun JSONObject.strictInt(key:String):Int? {
    if(isNull(key))return null
    val n=opt(key) as? Number ?: throw DriveIntegrityException()
    val i=n.toInt()
    if(n.toDouble()!=i.toDouble() || i !in 1..1200)throw DriveIntegrityException()
    return i
}
private fun <T> JSONObject.rows(key:String,max:Int,map:(JSONObject)->T):List<T>{
    val a=optJSONArray(key)?:throw DriveIntegrityException()
    if(a.length()>max)throw DriveIntegrityException()
    return List(a.length()){map(a.getJSONObject(it))}
}
internal fun parsePassportSnapshot(text:String,ownerEmail:String,now:Instant=Instant.now()):PassportSnapshot {
    require(text.toByteArray().size<=MAX_PASSPORT_BYTES)
    val root=JSONObject(text)
    val schema=root.optInt("schema")
    if(schema !in setOf(1,2)||root.optString("source")!="pluggy-passport"||
        !root.strictText("ownerEmail",320).equals(ownerEmail,true))throw DriveIntegrityException()
    val generated=Instant.parse(root.strictText("generatedAt",64))
    if(generated>now.plusSeconds(300))throw DriveIntegrityException()
    val from=LocalDate.parse(root.strictText("from",10));val to=LocalDate.parse(root.strictText("to",10))
    if(from>to||from.plusDays(100)<to||parseFinanceDate(from.toString())==null||parseFinanceDate(to.toString())==null)throw DriveIntegrityException()
    val links=root.rows("connections",5){PassportConnection(it.strictId("id"),it.strictText("name",100),
        it.strictText("status",64,true),it.strictText("updatedAt",64,true))}
    require(links.map{it.id}.distinct().size==links.size)
    val ids=links.map{it.id}.toSet()
    val accounts=root.rows("accounts",100){ a->
        PassportAccount(a.strictId("id"),a.strictId("itemId"),a.strictText("type",6),a.strictText("name",100),
            a.strictCents("balanceCents",true),a.strictCents("creditLimitCents",true),a.strictCents("availableCreditLimitCents",true),
            a.optionalText("subtype",40),a.optionalText("brand",40),a.optionalDay("closeDate"),a.optionalDay("dueDate"),
            a.optionalText("holderKind",2).also{require(it in setOf("","PF","PJ"))})
    }
    require(accounts.map{it.id}.distinct().size==accounts.size&&accounts.all{it.itemId in ids&&it.type in setOf("BANK","CREDIT")})
    val accountIds=accounts.map{it.id}.toSet()
    val entries=root.rows("transactions",25000){t->
        val day=LocalDate.parse(t.strictText("day",10))
        val cents=requireNotNull(t.strictCents("cents"))
        PassportTransaction(t.strictId("id"),t.strictId("accountId"),t.strictText("providerId",256,true),
            day,cents,t.strictText("direction",6),t.strictText("status",64,true),t.strictText("title",200),
            t.strictText("category",80,true),t.strictInt("installmentNumber"),t.strictInt("totalInstallments"),t.strictText("paymentMethod",40,true),
            t.optionalText("operationType",64),t.optionalText("categoryId",40),t.optionalDay("purchaseDay"),
            t.optionalText("billId",36),t.optionalText("forecastMonth",7),t.optionalText("referenceHash",64),
            t.optionalDay("billPostDate"),t.optionalDay("billDueDate"),t.optionalDay("billCloseDate"))
    }
    require(entries.map{it.id}.distinct().size==entries.size&&entries.all{
        it.accountId in accountIds&&it.day in from..to&&it.cents>0&&it.direction in setOf("CREDIT","DEBIT") &&
            (it.referenceHash.isEmpty()||it.referenceHash.matches(Regex("[0-9a-f]{64}"))) &&
            (it.forecastMonth.isEmpty()||runCatching{java.time.YearMonth.parse(it.forecastMonth)}.isSuccess) &&
            (it.billId.isEmpty()||runCatching{UUID.fromString(it.billId).toString()==it.billId.lowercase()}.getOrDefault(false))
    })
    return PassportSnapshot(generated,links,accounts,entries.sortedWith(compareByDescending<PassportTransaction>{it.day}.thenBy{it.id}),from,to,schema)
}
internal fun passportExternalKey(targetId:String,row:PassportTransaction):String {
    val identity=row.providerId.ifBlank{row.id}
    // Bound to the selected local account, so the same bank movement after reconnect
    // can be recognized by the bank-provided identifier without copying raw identifiers into the ledger.
    return MessageDigest.getInstance("SHA-256").digest("passport-v1\u0000$targetId\u0000$identity".encodeToByteArray())
        .joinToString(""){"%02x".format(it.toInt() and 255)}
}
internal fun passportRecordId(row:PassportTransaction):String = MessageDigest.getInstance("SHA-256")
    .digest("passport-row-v1:${row.id}".encodeToByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
internal fun passportRecorded(base:List<DriveRecord>,target:String,row:PassportTransaction):Boolean {
    val key=passportExternalKey(target,row);val record=passportRecordId(row)
    return base.any{it.op.json().let{j->j.optString("financeExternalKey")==key||j.optString("financeExternalId")==record}}
}
internal fun passportMatches(view:FinanceLedgerView,target:String,row:PassportTransaction):List<FinancePosting> =
    view.postings.filter{it.target==target&&kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(it.day,row.day))<=2&&it.signed==row.signed}
internal fun passportCanRecord(account:PassportAccount,row:PassportTransaction,today:LocalDate):Boolean =
    row.accountId==account.id && row.status=="POSTED" && row.day<=today &&
        row.installmentNumber==null && (row.totalInstallments==null || row.totalInstallments==1) &&
        (account.type=="BANK" || account.type=="CREDIT"&&row.direction=="DEBIT")

/** Only a user-picked document URI is stored, never the Pluggy API credentials. */
internal class PassportDocument(context:Context,profile:String,owner:String) {
    private val app=context.applicationContext
    private val key=UUID.nameUUIDFromBytes("$profile\u0000$owner".encodeToByteArray()).toString()
    private val prefs=app.getSharedPreferences("carluz_passport_documents",Context.MODE_PRIVATE)
    fun selected():Uri?=prefs.getString(key,null)?.let(Uri::parse)
    /** A document selected in any Finance pane wakes the regular Finance import. */
    fun observeSelection(changed:(Uri?)->Unit):()->Unit {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, name ->
            if(name==key)changed(selected())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        changed(selected())
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun select(uri:Uri){
        require(uri.scheme=="content")
        val old=selected()
        app.contentResolver.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        check(prefs.edit().putString(key,uri.toString()).commit())
        if(old!=null&&old!=uri&&!prefs.all.values.contains(old.toString()))
            runCatching{app.contentResolver.releasePersistableUriPermission(old,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}
    }
    fun clear(){
        val old=selected()
        check(prefs.edit().remove(key).commit())
        if(old!=null&&!prefs.all.values.contains(old.toString()))runCatching{
            app.contentResolver.releasePersistableUriPermission(old,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    suspend fun read(email:String,uri:Uri=selected()?:throw DriveIntegrityException()):PassportSnapshot=withContext(Dispatchers.IO){
        require(uri.scheme=="content")
        val bytes=app.contentResolver.openInputStream(uri)?.use { input->
            val buffer=java.io.ByteArrayOutputStream()
            val chunk=ByteArray(8192)
            while(true){val n=input.read(chunk);if(n<0)break;require(buffer.size()+n<=MAX_PASSPORT_BYTES);buffer.write(chunk,0,n)}
            buffer.toByteArray()
        }?:throw DriveIntegrityException()
        try{parsePassportSnapshot(bytes.decodeToString(),email)}finally{bytes.fill(0)}
    }
}

/** A bank's raw data is never an independent second book. Only a reviewed ordinary
 * entry enters the existing immutable finance journal; transfers, installments and
 * invoice payments retain their specialized existing editors. */
internal fun passportReviewedOperation(rows:List<DriveRecord>,view:FinanceLedgerView,
    account:PassportAccount,target:FinanceItem,t:PassportTransaction,category:String,now:LocalDate,
    existing:FinancePosting?=null):DriveOp {
    require(!view.blocked && passportCanRecord(account,t,now))
    require(target.id in view.accounts.map{it.id} && !archivedFinance(target,rows,view.accounts))
    require(target.kind==if(account.type=="BANK")"financeBank" else "financeCard")
    val key=passportExternalKey(target.id,t)
    require(!passportRecorded(rows,target.id,t))
    val matches=passportMatches(view,target.id,t)
    val op=if(existing!=null){
        require(matches.size==1&&matches.single().source.entityId==existing.source.entityId&&
            existing.source.kind=="financeWalletEntry"&&
            financeHistoryMetadata(rows,existing.source,"financeExternalKey")==null)
        DriveOp.create("financeWalletEntry",existing.source.entityId,listOf(existing.source.opId),
            existing.source.data,financeCategory=financeHistoryMetadata(rows,existing.source,"financeCategory") as? String,
            financeTags=inheritedFinanceTags(existing.source,rows),financeExternalKey=key, financeExternalId=passportRecordId(t))
    }else{
        require(matches.isEmpty()&&validFinanceCategory(category))
        val id=UUID.nameUUIDFromBytes("passport-entry-v1:$key".encodeToByteArray()).toString()
        DriveOp.create("financeWalletEntry",id,data=mapOf("wallet" to target.wallet.wire,"target" to target.id,
            "title" to t.title,"day" to t.day.toString(),"direction" to if(t.direction=="CREDIT")"income" else "expense",
            "cents" to t.cents.toString()),financeCategory=category,financeExternalKey=key, financeExternalId=passportRecordId(t))
    }
    // Identical retries from two devices converge; differing reviews become a
    // conflict rather than another posting.
    val canonical=op.json().apply{remove("opId")}.toString()
    return DriveOp.read(op.json().put("opId",UUID.nameUUIDFromBytes(canonical.encodeToByteArray()).toString()))
}
