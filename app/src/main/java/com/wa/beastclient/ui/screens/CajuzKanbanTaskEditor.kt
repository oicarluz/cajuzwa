package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import com.wa.beastclient.ui.components.CajuzImmersiveForm
import com.wa.beastclient.ui.components.cajuzFormScrollPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.DriveOp

/** Same full-screen, inset-aware form as Notes and Calendar. No task writes until explicit save. */
@Composable
internal fun CajuzKanbanTaskEditor(
    title:String,body:String,boardId:String?,columnId:String,
    boards:List<DriveOp>,columns:List<DriveOp>,existing:Boolean,busy:Boolean,canSave:Boolean,
    onTitle:(String)->Unit,onBody:(String)->Unit,onWorkspace:(String?)->Unit,onColumn:(DriveOp)->Unit,
    onSave:()->Unit,onDismiss:()->Unit,onDelete:(()->Unit)?=null,error:Boolean=false,
) {
    val colors=MaterialTheme.colorScheme
    Dialog(onDismissRequest={if(!busy)onDismiss()},
        properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Surface(Modifier.fillMaxSize().testTag("kanban-task-editor"),color=colors.surface,contentColor=colors.onSurface){
            CajuzImmersiveForm(colors.surface, header={
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=onDismiss,enabled=!busy,modifier=Modifier.testTag("kanban-task-back")){
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack,stringResource(R.string.carluz_workspace_back))
                    }
                    Text(stringResource(if(existing)R.string.carluz_workspace_edit_task else R.string.carluz_workspace_add_task),
                        Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    IconButton(onClick=onSave,enabled=!busy&&canSave,modifier=Modifier.testTag("kanban-task-save")){
                        Icon(Icons.Rounded.Check,stringResource(R.string.carluz_drive_save),
                            tint=if(!busy&&canSave)colors.primary else colors.onSurface.copy(alpha=.38f))
                    }
                }
            }, body={
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).cajuzFormScrollPadding().padding(horizontal=20.dp,vertical=12.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)){
                    NotePlainField(title,{onTitle(it.take(300))},stringResource(R.string.carluz_drive_title),
                        Modifier.fillMaxWidth().testTag("kanban-task-title"),!busy,title=true)
                    HorizontalDivider(color=colors.outlineVariant.copy(alpha=.5f))
                    CajuzWorkspaceChoice(boards,boardId,false,!busy,onWorkspace,Modifier.fillMaxWidth())
                    if(columns.isNotEmpty()){
                        CajuzKanbanEntitySelector(columns,columnId,onColumn,Modifier.fillMaxWidth().testTag("kanban-task-stage"),!busy)
                    }else if(!boardId.isNullOrBlank()){
                        Text(stringResource(R.string.carluz_workspace_no_columns),color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                    }
                    NotePlainField(body,{onBody(it.take(100_000))},stringResource(R.string.carluz_drive_body),
                        Modifier.fillMaxWidth().heightIn(min=120.dp).testTag("kanban-task-body"),!busy)
                    if(error)Text(stringResource(R.string.carluz_toast_save_failed),color=colors.error,style=MaterialTheme.typography.bodySmall)
                    if(busy)CajuzSyncInline(CajuzSyncTone.WORKING)
                }
            },footer={
                if(onDelete!=null)Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),horizontalArrangement=Arrangement.End){
                    IconButton(onClick=onDelete,enabled=!busy){
                        Icon(Icons.Rounded.Delete,stringResource(R.string.carluz_drive_delete),tint=colors.error)
                    }
                }
            })
        }
    }
}
