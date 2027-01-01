package com.wa.beastclient.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A live, read-only view of the private Drive snapshot. No API credentials on device. */
@Composable
internal fun PassportPane(profile:String,owner:GoogleOwner,isCurrent:suspend (GoogleOwner)->Boolean,
    view:FinanceLedgerView,base:List<DriveRecord>,ledger:List<DriveRecord>,categories:List<FinanceCategoryItem>,canRecord:Boolean,
    amount:(Long)->String,record:(PassportAccount,FinanceItem,PassportTransaction,String,FinancePosting?)->Unit,
    adopt:(PassportAdoptRequest)->Unit,refresh:()->Unit){
    val ctx=LocalContext.current.applicationContext
    val doc=remember(profile,owner.subject){PassportDocument(ctx,profile,owner.subject)}
    val scope=rememberCoroutineScope()
    val guard by rememberUpdatedState(isCurrent)
    var uri by remember(doc){mutableStateOf(doc.selected())}
    var snapshot by remember(doc){mutableStateOf<PassportSnapshot?>(null)}
    var loading by remember(doc){mutableStateOf(false)}
    var failed by remember(doc){mutableStateOf(false)}
    var attempt by remember(doc){mutableIntStateOf(0)}
    var selectedAccount by remember(doc){mutableStateOf("")}
    var selectedTarget by remember(doc){mutableStateOf("")}
    var selectedRow by remember(doc){mutableStateOf<String?>(null)}
    var page by remember(doc){mutableIntStateOf(0)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ picked:Uri?->
        if(picked!=null) scope.launch {
            loading=true
            try{
                check(guard(owner))
                val value=doc.read(owner.email,picked)
                check(guard(owner))
                withContext(Dispatchers.IO){doc.select(picked)}
                check(guard(owner))
                snapshot=value;uri=picked;failed=false;refresh()
                selectedAccount="";selectedTarget="";selectedRow=null;page=0
            }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
            finally{loading=false}
        }
    }
    LaunchedEffect(doc,uri,attempt){
        val chosen=uri?:return@LaunchedEffect
        while(true){
            loading=true
            try{
                check(guard(owner))
                val value=doc.read(owner.email,chosen)
                check(guard(owner))
                snapshot=value;failed=false
            }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
            finally{loading=false}
            delay(300_000)
        }
    }
    val timeFormat=remember{DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault())}
    val snap=snapshot
    val stale=snap==null||snap.generated.plusSeconds(36*3600)<Instant.now()
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainer){
            Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(stringResource(R.string.carluz_passport),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                        Text(if(snap==null)stringResource(R.string.carluz_passport_setup)
                            else stringResource(R.string.carluz_passport_updated,timeFormat.format(snap.generated)),
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if(loading)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
                    else IconButton(onClick={attempt++;refresh()},enabled=uri!=null){Icon(Icons.Rounded.Refresh,stringResource(R.string.carluz_passport_refresh))}
                }
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Button(onClick={picker.launch(arrayOf("application/json","text/plain","application/octet-stream"))},enabled=!loading){
                        Text(stringResource(R.string.carluz_passport_select))
                    }
                    if(uri!=null)TextButton(enabled=!loading,onClick={
                        scope.launch{
                            withContext(Dispatchers.IO){check(guard(owner));doc.clear()}
                            uri=null;snapshot=null;selectedRow=null;failed=false;selectedAccount="";selectedTarget=""
                        }
                    }){Text(stringResource(R.string.carluz_passport_disconnect))}
                }
                if(failed)Text(stringResource(R.string.carluz_passport_error),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                else if(uri!=null&&stale)Text(stringResource(R.string.carluz_passport_stale),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
            }
        }
        if(snap!=null){
            snap.connections.forEach{link->
                if(link.status!="UPDATED")Text(link.name+" · "+stringResource(R.string.carluz_passport_connection_attention),style=MaterialTheme.typography.labelMedium)
            }
            snap.accounts.forEach{account->
                Surface(onClick={selectedAccount=account.id;selectedTarget="";selectedRow=null;page=0},
                    shape=RoundedCornerShape(16.dp),
                    color=if(selectedAccount==account.id)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow){
                    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Icon(if(account.type=="BANK")Icons.Rounded.AccountBalanceWallet else Icons.Rounded.CreditCard,null)
                        Column(Modifier.weight(1f)){
                            Text(account.name,fontWeight=FontWeight.SemiBold)
                            val origin=snap.connections.firstOrNull{it.id==account.itemId}
                            Text(origin?.name.orEmpty(),style=MaterialTheme.typography.labelSmall)
                            passportBoundAccount(base,view,account)?.let{Text(stringResource(R.string.carluz_passport_bound,it.title),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)}
                            origin?.updatedAt?.let{runCatching{Instant.parse(it)}.getOrNull()}?.let{Text(timeFormat.format(it),style=MaterialTheme.typography.labelSmall)}
                            if(account.type=="CREDIT")Text(stringResource(R.string.carluz_passport_card_info),style=MaterialTheme.typography.labelSmall)
                        }
                        account.balance?.let{Text(amount(it),fontWeight=FontWeight.SemiBold)}
                    }
                }
            }
            val account=snap.accounts.firstOrNull{it.id==selectedAccount}
            if(account!=null){
                if(account.type=="CREDIT"){
                    account.limit?.let{Text(stringResource(R.string.carluz_passport_limit,amount(it)))}
                    account.available?.let{Text(stringResource(R.string.carluz_passport_available,amount(it)))}
                }
                val bound=passportBoundAccount(base,view,account)
                val eligible=view.accounts.filter{it.kind==(if(account.type=="BANK")"financeBank" else "financeCard")&&
                    !archivedFinance(it,base,view.accounts)&&passportBinding(base,it)==null}
                val target=bound?.takeUnless{archivedFinance(it,base,view.accounts)}
                if(bound==null){
                    var title by remember(account.id){mutableStateOf(account.name)}
                    var bankId by remember(account.id){mutableStateOf("")}
                    var closing by remember(account.id){mutableStateOf(account.closeDate?.dayOfMonth?.toString().orEmpty())}
                    var due by remember(account.id){mutableStateOf(account.dueDate?.dayOfMonth?.toString().orEmpty())}
                    PassportChoice(R.string.carluz_passport_target,selectedTarget,eligible.map{it.id to it.title}+listOf("new" to stringResource(R.string.carluz_passport_create_account))){selectedTarget=it;selectedRow=null}
                    if(selectedTarget=="new"){
                        OutlinedTextField(title,{title=it.take(200)},label={Text(stringResource(R.string.carluz_passport_account_name))},singleLine=true,modifier=Modifier.fillMaxWidth())
                        if(account.type=="CREDIT"){
                            val banks=view.banks.filterNot{archivedFinance(it,base,view.accounts)}
                            PassportChoice(R.string.carluz_passport_bank,bankId,banks.map{it.id to it.title}){bankId=it}
                            PassportChoice(R.string.carluz_passport_close,closing,(1..31).map{it.toString() to it.toString()}){closing=it}
                            PassportChoice(R.string.carluz_passport_due,due,(1..31).map{it.toString() to it.toString()}){due=it}
                        }
                    }
                    Text(stringResource(R.string.carluz_passport_import_policy),style=MaterialTheme.typography.bodySmall)
                    val valid=eligible.any{it.id==selectedTarget}||selectedTarget=="new"&&title.isNotBlank()&&(if(account.type=="BANK")account.balance!=null else account.limit!=null&&account.limit>=0)&&
                        (account.type=="BANK"||bankId.isNotBlank()&&(closing.toIntOrNull()?:0) in 1..31&&(due.toIntOrNull()?:0) in 1..31)
                    Button(enabled=valid&&canRecord&&!loading&&!failed&&passportFresh(snap,account),onClick={
                        adopt(PassportAdoptRequest(account,snap,selectedTarget.takeUnless{it=="new"},title,bankId,closing.toIntOrNull(),due.toIntOrNull(),
                            maxOf(snap.from,LocalDate.now().minusDays(90))))
                    }){Text(stringResource(R.string.carluz_passport_import))}
                }else{
                    Text(stringResource(R.string.carluz_passport_bound,bound.title),color=MaterialTheme.colorScheme.primary)
                    Button(enabled=target!=null&&canRecord&&!loading&&!failed&&passportFresh(snap,account),onClick=refresh){
                        Text(stringResource(R.string.carluz_passport_import_refresh))
                    }
                }
                val rows=snap.transactions.filter{it.accountId==account.id}
                Text(stringResource(R.string.carluz_passport_movements,rows.size),style=MaterialTheme.typography.titleSmall)
                val block=rows.drop(page*30).take(30)
                block.forEach{row->
                    val done=target!=null&&passportAlreadyRecorded(base+ledger,target.id,row)
                    val matches=if(target==null)emptyList()else passportMatches(view,target.id,row)
                    Surface(onClick={selectedRow=row.id},shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceContainer){
                        Row(Modifier.fillMaxWidth().padding(10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f)){
                                Text(row.title,style=MaterialTheme.typography.bodyMedium)
                                Text(row.day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))+" · "+stringResource(
                                    if(done)R.string.carluz_passport_recorded else if(matches.isNotEmpty())R.string.carluz_passport_match else if(row.status=="POSTED")R.string.carluz_passport_review else R.string.carluz_passport_pending),
                                    style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(amount(row.signed),fontWeight=FontWeight.SemiBold)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton(enabled=page>0,onClick={page--}){Text(stringResource(R.string.carluz_finance_previous))}
                    TextButton(enabled=(page+1)*30<rows.size,onClick={page++}){Text(stringResource(R.string.carluz_finance_next))}
                }
                val row=rows.firstOrNull{it.id==selectedRow}
                if(row!=null){
                    val match=target?.let{passportMatches(view,it.id,row)}.orEmpty()
                    val done=target!=null&&passportAlreadyRecorded(base+ledger,target.id,row)
                    val ordinary=passportCanRecord(account,row,LocalDate.now())&&!passportRequiresSpecialReview(snap,row)
                    val sourceFresh=passportFresh(snap,account)
                    val linked=match.singleOrNull()?.takeIf{it.source.kind=="financeWalletEntry"&&financeHistoryMetadata(base,it.source,"financeExternalKey")==null}
                    val allowed=canRecord&&!loading&&!failed&&!stale&&sourceFresh&&target!=null&&!done&&ordinary&&(match.isEmpty()||linked!=null)
                    var category by remember(row.id,target?.id){mutableStateOf("")}
                    val validCategories=categories.filter{!it.archived}
                    AlertDialog(onDismissRequest={selectedRow=null},
                        title={Text(row.title)},text={
                            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                                Text(amount(row.signed),style=MaterialTheme.typography.headlineSmall)
                                Text(when{
                                    done->stringResource(R.string.carluz_passport_recorded)
                                    !ordinary->stringResource(R.string.carluz_passport_complex)
                                    !sourceFresh->stringResource(R.string.carluz_passport_stale)
                                    match.isNotEmpty()->stringResource(R.string.carluz_passport_matches,match.size)
                                    else->stringResource(R.string.carluz_passport_confirm_plain)
                                })
                                match.take(5).forEach{Text(it.title,style=MaterialTheme.typography.bodySmall)}
                                if(allowed&&match.isEmpty())PassportChoice(R.string.carluz_fin_ledger_category,category,validCategories.map{it.name to it.label}){category=it}
                            }
                        },confirmButton={
                            if(allowed)TextButton(enabled=linked!=null||validCategories.any{it.name==category},onClick={
                                record(account,requireNotNull(target),row,category,linked)
                                selectedRow=null
                            }){Text(stringResource(if(linked!=null)R.string.carluz_passport_link else R.string.common_save))}
                        },dismissButton={TextButton(onClick={selectedRow=null}){Text(stringResource(android.R.string.cancel))}})
                }
            }
        }
    }
}
/** Used by the main Finance overview only for genuinely ambiguous identities.
 * The imported data goes directly into the existing account/card ledger. */
@Composable
internal fun PassportQuickLinkDialog(snapshot:PassportSnapshot,source:PassportAccount,view:FinanceLedgerView,
    base:List<DriveRecord>,enabled:Boolean,dismiss:()->Unit,adopt:(PassportAdoptRequest)->Unit) {
    val eligible=passportEligibleTargets(base,view,snapshot,source)
    val linkedBanks=view.banks.filterNot{archivedFinance(it,base,view.accounts)}
    val proposedBank=snapshot.accounts.filter{it.itemId==source.itemId&&it.type=="BANK"&&it.subtype!="SAVINGS_ACCOUNT"}
        .mapNotNull{passportBoundAccount(base,view,it)}.singleOrNull()
    var selection by remember(source.id){mutableStateOf(eligible.singleOrNull()?.id.orEmpty())}
    var title by remember(source.id){mutableStateOf(passportSuggestedTitle(snapshot,source))}
    var bankId by remember(source.id){mutableStateOf(proposedBank?.id.orEmpty())}
    var closing by remember(source.id){mutableStateOf((source.closeDate?:snapshot.transactions.filter{it.accountId==source.id}.mapNotNull{it.billCloseDate}.maxOrNull())?.dayOfMonth?.toString().orEmpty())}
    var due by remember(source.id){mutableStateOf(source.dueDate?.dayOfMonth?.toString().orEmpty())}
    val valid=eligible.any{it.id==selection}||selection=="new"&&title.isNotBlank()&&
        (if(source.type=="BANK")source.balance!=null else source.limit!=null&&source.limit>=0&&linkedBanks.any{it.id==bankId}&&
            (closing.toIntOrNull()?:0) in 1..31&&(due.toIntOrNull()?:0) in 1..31)
    AlertDialog(onDismissRequest={if(enabled)dismiss()},title={Text(stringResource(R.string.carluz_passport_target))},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(source.name,style=MaterialTheme.typography.titleMedium)
                Text(if(source.subtype=="SAVINGS_ACCOUNT")stringResource(R.string.carluz_passport_savings) else
                    if(source.type=="CREDIT")stringResource(R.string.carluz_passport_card_info) else stringResource(R.string.carluz_passport_checking),
                    style=MaterialTheme.typography.bodySmall)
                PassportChoice(R.string.carluz_passport_target,selection,eligible.map{it.id to it.title}+
                    listOf("new" to stringResource(R.string.carluz_passport_create_account))){selection=it}
                if(selection=="new"){
                    OutlinedTextField(title,{title=it.take(200)},label={Text(stringResource(R.string.carluz_passport_account_name))},singleLine=true,modifier=Modifier.fillMaxWidth())
                    if(source.type=="CREDIT"){
                        PassportChoice(R.string.carluz_passport_bank,bankId,linkedBanks.map{it.id to it.title}){bankId=it}
                        PassportChoice(R.string.carluz_passport_close,closing,(1..31).map{it.toString() to it.toString()}){closing=it}
                        PassportChoice(R.string.carluz_passport_due,due,(1..31).map{it.toString() to it.toString()}){due=it}
                    }
                }
            }
        },confirmButton={
            TextButton(enabled=enabled&&valid,onClick={adopt(PassportAdoptRequest(source,snapshot,selection.takeUnless{it=="new"},
                title,bankId,closing.toIntOrNull(),due.toIntOrNull(),maxOf(snapshot.from,LocalDate.now().minusDays(90))))}){
                Text(stringResource(R.string.carluz_passport_import))}
        },dismissButton={TextButton(enabled=enabled,onClick=dismiss){Text(stringResource(android.R.string.cancel))}})
}

@Composable
private fun PassportChoice(label:Int,selected:String,options:List<Pair<String,String>>,choose:(String)->Unit){
    var open by remember{mutableStateOf(false)}
    Box{
        OutlinedButton(onClick={open=true},enabled=options.isNotEmpty(),modifier=Modifier.fillMaxWidth()){
            Text(options.firstOrNull{it.first==selected}?.second?:stringResource(label),Modifier.weight(1f))
            Icon(Icons.Rounded.ArrowDropDown,null)
        }
        DropdownMenu(open,{open=false}){
            options.forEach{(id,name)->DropdownMenuItem(text={Text(name)},onClick={choose(id);open=false})}
        }
    }
}
