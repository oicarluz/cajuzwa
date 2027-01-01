package com.wa.beastclient.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.components.CajuzImmersiveForm
import com.wa.beastclient.ui.components.LocalCajuzScrollTop
import com.wa.beastclient.ui.components.LocalCajuzFormBottom
import com.wa.beastclient.ui.theme.LocalWaColors
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.domain.google.NotesPendingSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun globalSettingsHits(label: (Int) -> String): List<GlobalSearchHit> {
    val settings = listOf(
        Triple("GOOGLE",R.string.carluz_integrations_title,"drive google calendar calendário sincronização contatos"),
        Triple("WORKSPACES",R.string.carluz_workspace_manage,"kanban notas workspace etiquetas empresas"),
        Triple("WORKSPACES:stages",R.string.carluz_search_stages,"colunas etapas kanban"),
        Triple("FINANCE",R.string.carluz_finance,"carteira finanças"),
        Triple("FINANCE:BANKS",R.string.carluz_finance_banks,"bancos contas"),
        Triple("FINANCE:CARDS",R.string.carluz_finance_cards,"cartões crédito"),
        Triple("FINANCE:POCKETS",R.string.carluz_finance_pockets,"caixinhas"),
        Triple("FINANCE:CATEGORIES",R.string.carluz_fin_ledger_categories,"categorias"),
        Triple("FINANCE:RECURRING",R.string.carluz_fin_ledger_recurring,"recorrentes"),
        Triple("ALL:profile",R.string.ui_whats_app_settings_whatsapp_profile,"perfil foto nome recado whatsapp"),
        Triple("PRIVACY:privacy",R.string.settings_wa_privacy_title,"privacidade visto por último"),
        Triple("PRIVACY:blocked",R.string.settings_blocked_contacts_title,"bloqueados contatos"),
        Triple("ALL:linked",R.string.carluz_account_connection_label,"dispositivos conectados parear reconectar conexão"),
        Triple("GOOGLE:links",R.string.carluz_account_links_label,"endereços web links compatíveis wa.me whatsapp padrão"),
        Triple("PRIVACY",R.string.carluz_privacy_security,"privacidade modo fantasma offline conta whatsapp"),
        Triple("PRIVACY:receipts",R.string.carluz_receipt_mode,"leitura confirmação visto azul após responder"),
        Triple("PRIVACY:visualmask",R.string.carluz_visual_mask_mode,"ocultar nomes fotos privacidade visual"),
        Triple("PRIVACY:lock",R.string.settings_applock_row_title,"senha pin bloqueio biometria"),
        Triple("APPEARANCE",R.string.settings_category_appearance_label,"tema claro escuro cor destaque aparência"),
        Triple("APPEARANCE:wallpaper",R.string.settings_wallpaper_title,"papel parede fundo conversa"),
        Triple("APPEARANCE:homewallpaper",R.string.home_wallpaper_title,"fundo plano tela inicial"),
        Triple("APPEARANCE:nav",R.string.nav_edit_title,"navegação barra inferior abas"),
        Triple("APPEARANCE:stickersize",R.string.settings_sticker_size_title,"tamanho figurinhas"),
        Triple("APPEARANCE:enter",R.string.settings_enter_sends_title,"enviar teclado enter"),
        Triple("APPEARANCE:font",R.string.settings_font_size_title,"fonte tamanho texto"),
        Triple("APPEARANCE:language",R.string.settings_language_title,"idioma language"),
        Triple("MEDIA",R.string.settings_category_media_label,"mídia downloads câmera"),
        Triple("MEDIA:storage",R.string.settings_manage_storage_title,"armazenamento cache"),
        Triple("MEDIA:feed",R.string.carluz_feed_settings,"feed canais autoplay download"),
        Triple("MEDIA:downloads",R.string.ui_contact_info_media_auto_download,"downloads wifi dados móveis roaming"),
        Triple("ALERTS",R.string.first_install_setup_notifications,"notificações avisos som"),
        Triple("ALERTS:dm",R.string.settings_notify_dm_title,"notificações mensagem individual"),
        Triple("ALERTS:group",R.string.settings_notify_group_title,"notificações grupos"),
        Triple("ALERTS:preview",R.string.settings_notify_preview_title,"prévia notificação"),
        Triple("ALERTS:vibration",R.string.settings_notify_vibrate_title,"vibrar vibração"),
        Triple("ALERTS:readpopup",R.string.settings_read_popup_title,"leitura popup posição"),
        Triple("CALLS",R.string.nav_calls,"chamadas chamadas de vídeo"),
        Triple("UPDATES",R.string.carluz_about_support,"atualizações versão suporte"),
        Triple("UPDATES:backups",R.string.carluz_backup_restore_title,"backup restauração configurações"),
        Triple("UPDATES:backup",R.string.settings_backup_row_title,"backup salvar configurações"),
        Triple("UPDATES:restore",R.string.settings_restore_row_title,"restaurar configurações"),
        Triple("UPDATES:diagnostics",R.string.ui_diagnostics_logs_diagnostics_crash_logs,"diagnóstico logs"),
        Triple("history",R.string.ui_home_message_history,"histórico mensagens excluídas editadas"),
        Triple("scheduled",R.string.ui_chat_scheduled_messages,"mensagens agendadas"),
        Triple("stickers",R.string.ui_home_sticker_studio,"estúdio figurinhas")
    )
    return settings.map{(key,title,terms)->GlobalSearchHit(GlobalSearchTarget(GlobalSearchModule.SETTINGS,key,"setting"),
        label(title), "",listOf(terms))}
}
private fun globalIcon(module:GlobalSearchModule)=when(module){
    GlobalSearchModule.CONVERSATIONS->Icons.Rounded.ChatBubble
    GlobalSearchModule.CONTACTS->Icons.Rounded.Person
    GlobalSearchModule.AGENDA->Icons.Rounded.DateRange
    GlobalSearchModule.KANBAN->Icons.Rounded.ViewList
    GlobalSearchModule.NOTES->Icons.Rounded.Notes
    GlobalSearchModule.FINANCE->Icons.Rounded.AccountBalanceWallet
    GlobalSearchModule.SETTINGS->Icons.Rounded.Settings
}

@Composable
internal fun CajuzGlobalSearchPanel(
    profile:String, generation:Long, query:String, onQuery:(String)->Unit,
    chatResults:List<GlobalSearchHit>, canUnlock:Boolean, isUnlocked:Boolean,
    onUnlock:()->Unit,onDismiss:()->Unit,onOpen:(GlobalSearchTarget)->Unit,onNewChat:(()->Unit)?=null,
    protectedIdentities:Set<String> = emptySet(), recents:CajuzRecentSearches = globalSearchRecents
) {
    val context=LocalContext.current
    val focus=remember { FocusRequester() }
    var selected by remember { mutableStateOf<GlobalSearchModule?>(null) }
    val syncChanges by NotesPendingSync.changes.collectAsStateWithLifecycle()
    val local by produceState<GlobalLocalIndex?>(null,profile,generation,syncChanges) {
        value=null
        value=try { readGlobalLocalIndex(context,profile) }
        catch(e:CancellationException){throw e}
        catch(_:Exception){GlobalLocalIndex(failed=true)}
    }
    val online=rememberValidatedDriveConnection(context)
    val agenda by produceState<GlobalAgendaIndex?>(null,profile,generation,query,selected,online) {
        value=null
        if(query.trim().length>=2&&(selected==null||selected==GlobalSearchModule.AGENDA)){
            delay(350)
            value=try{findGlobalAgenda(context,profile,query,online)}
            catch(e:CancellationException){throw e}
            catch(_:Exception){GlobalAgendaIndex(failed=true)}
        }
    }
    val settings=remember(context){globalSettingsHits(context::getString)}
    val all=remember(chatResults,local,agenda,settings){chatResults+local?.rows.orEmpty()+agenda?.rows.orEmpty()+settings}
    val ranked by produceState<Triple<String,GlobalSearchModule?,List<GlobalSearchHit>>?>(null,all,query,selected){
        value=null
        value=Triple(query,selected,withContext(Dispatchers.Default){rankGlobalHits(all,query,selected)})
    }
    val results=ranked?.takeIf{it.first==query&&it.second==selected}?.third.orEmpty()
    val loading=query.trim().length>=2 && (ranked==null || local==null || ((selected==null||selected==GlobalSearchModule.AGENDA)&&agenda==null))
    LaunchedEffect(profile,generation){ recents.activate(profile,generation) }
    LaunchedEffect(profile,generation,protectedIdentities) {
        recents.pruneProtected(profile,generation,protectedIdentities)
    }
    val recent = recents.visible(profile,generation,isUnlocked,protectedIdentities,local?.owner)
    val colors = MaterialTheme.colorScheme
    fun rememberSearch(target: GlobalSearchTarget) {
        recents.use(profile,generation,query,selected,target,isUnlocked,protectedIdentities)
    }
    Dialog(onDismissRequest=onDismiss,
        properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,
            securePolicy=if(isUnlocked) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)) {
        val keyboard=LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit){
            delay(220)
            if(runCatching{focus.requestFocus()}.isSuccess)keyboard?.show()
        }
        Surface(Modifier.fillMaxSize().testTag("global-search-screen"),color=colors.surface,contentColor=colors.onSurface) {
        CajuzImmersiveForm(colors.surface,header={
            Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text(stringResource(R.string.carluz_search_page_title), Modifier.weight(1f),
                        style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold)
                    IconButton(onClick={keyboard?.hide();onDismiss()},modifier=Modifier.testTag("global-search-close")){
                        Icon(Icons.Rounded.Close,stringResource(R.string.common_close))
                    }
                }
                TextField(value=query,onValueChange={onQuery(it.take(180))},singleLine=true,
                    placeholder={Text(stringResource(R.string.carluz_search_hint))},
                    leadingIcon={Icon(Icons.Rounded.Search,null)},
                    trailingIcon={if(query.isNotBlank())IconButton(onClick={onQuery("")}){
                        Icon(Icons.Rounded.Close,stringResource(R.string.ui_home_clear_search))}},
                    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                    keyboardActions=KeyboardActions(onSearch={
                        // Only explicit, resolved public queries may enter history.
                        // Never persist an unmatched term that might name a locked conversation.
                        if(!loading && results.size==1) rememberSearch(results.first().target)
                        keyboard?.hide()
                    }),
                    shape=CircleShape, modifier=Modifier.fillMaxWidth().focusRequester(focus).testTag("global-search-input"),
                    colors=TextFieldDefaults.colors(focusedIndicatorColor=Color.Transparent,
                        unfocusedIndicatorColor=Color.Transparent, focusedContainerColor=colors.surfaceContainerHigh,
                        unfocusedContainerColor=colors.surfaceContainerHigh))
                LazyRow(contentPadding=PaddingValues(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    item("all"){FilterChip(selected==null,{selected=null},{Text(stringResource(R.string.home_filter_all))})}
                    items(GlobalSearchModule.entries,key={it.name}){module->
                        FilterChip(selected==module,{selected=module},{Text(stringResource(module.label))})
                    }
                }
            }
        },body={
        LazyColumn(Modifier.fillMaxSize().testTag("global-search-results"),
            contentPadding=PaddingValues(start=8.dp,end=8.dp,top=LocalCajuzScrollTop.current+8.dp,
                bottom=LocalCajuzFormBottom.current+8.dp)) {
            if(query.isBlank() && recent.isNotEmpty()){
                item("recent-heading"){SearchGroupHeading(stringResource(R.string.carluz_search_recent))}
                items(recent,key={it.query}){entry->
                    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).heightIn(min=48.dp).clickable{
                            selected=entry.module
                            onQuery(entry.query)
                        },verticalAlignment=Alignment.CenterVertically){
                            Icon(Icons.Rounded.History,null,tint=colors.onSurfaceVariant,modifier=Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(entry.query,modifier=Modifier.weight(1f),
                                maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                        IconButton(onClick={recents.remove(profile,generation,entry)},
                            modifier=Modifier.testTag("global-search-recent-remove")){
                            Icon(Icons.Rounded.Close,stringResource(R.string.carluz_search_recent_remove,entry.query),
                                modifier=Modifier.size(18.dp),tint=colors.onSurfaceVariant)
                        }
                    }
                }
            }
            if(onNewChat!=null&&(selected==null||selected==GlobalSearchModule.CONTACTS||selected==GlobalSearchModule.CONVERSATIONS))item("new-chat"){
                TextButton(onClick={keyboard?.hide();onNewChat()}){Text(stringResource(R.string.home_new_chat))}
            }
            if(canUnlock&&!isUnlocked&&(selected==null||selected==GlobalSearchModule.CONVERSATIONS))item("locked"){
                TextButton(onClick={keyboard?.hide();onUnlock()}) {
                    Icon(Icons.Rounded.Lock,null,modifier=Modifier.size(18.dp));Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.carluz_search_unlock))
                }
            }
            if(isUnlocked&&(selected==null||selected==GlobalSearchModule.CONVERSATIONS))item("locked-policy"){
                Text(stringResource(R.string.carluz_search_locked_names),Modifier.padding(horizontal=12.dp,vertical=6.dp),style=MaterialTheme.typography.bodySmall)
            }
            if(query.isBlank() && recent.isEmpty())item("hint"){Text(stringResource(R.string.carluz_search_start),Modifier.padding(14.dp),color=LocalWaColors.current.textSecondary)}
            if(loading)item("progress"){LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal=14.dp))}
            results.groupBy{it.target.module}.forEach{(module,rows)->
                item("header:"+module.name){SearchGroupHeading(stringResource(module.label))}
                items(rows,key={it.target.module.name+":"+it.target.kind+":"+it.target.id+":"+it.target.secondary}){hit->
                    Surface(onClick={rememberSearch(hit.target);keyboard?.hide();onOpen(hit.target)},modifier=Modifier.fillMaxWidth(),color=androidx.compose.ui.graphics.Color.Transparent) {
                        ListItem(headlineContent={Text(hit.title.ifBlank{stringResource(R.string.carluz_search_untitled)},maxLines=1,overflow=TextOverflow.Ellipsis)},
                            supportingContent=if(hit.subtitle.isNotBlank())({Text(hit.subtitle,maxLines=2,overflow=TextOverflow.Ellipsis)})else null,
                            leadingContent={Icon(if(hit.target.requiresUnlock)Icons.Rounded.Lock else globalIcon(module),null)},
                            colors=ListItemDefaults.colors(containerColor=androidx.compose.ui.graphics.Color.Transparent))
                    }
                }
            }
            if(query.isNotBlank()&&!loading&&results.isEmpty())item("empty"){Text(stringResource(R.string.ui_chat_no_matches_found),Modifier.padding(14.dp))}
            if(query.isNotBlank()&&(selected==null||selected in setOf(GlobalSearchModule.KANBAN,GlobalSearchModule.NOTES,GlobalSearchModule.FINANCE)))
                item("local-status"){Text(stringResource(if(local?.failed==true)R.string.carluz_search_local_failed else R.string.carluz_search_local_scope),
                    Modifier.padding(14.dp),style=MaterialTheme.typography.bodySmall,color=LocalWaColors.current.textSecondary)}
            if(query.trim().length>=2&&(selected==null||selected==GlobalSearchModule.AGENDA)&&agenda!=null)item("agenda-status"){
                Text(stringResource(when{agenda?.disconnected==true->R.string.carluz_search_calendar_connect;agenda?.cached==true->R.string.carluz_agenda_cached;agenda?.failed==true->R.string.carluz_search_calendar_failed;else->R.string.carluz_search_calendar_scope}),
                    Modifier.padding(14.dp),style=MaterialTheme.typography.bodySmall,color=LocalWaColors.current.textSecondary)
            }
        }
        })
        }
    }
}
