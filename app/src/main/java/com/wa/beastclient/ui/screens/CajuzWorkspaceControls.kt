package com.wa.beastclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.DriveOp

/** Selection only; encrypted Drive journal is the canonical workspace catalogue. */
internal class CajuzWorkspaceFilterState {
    var selectedId by mutableStateOf<String?>(null)
        private set
    var boards by mutableStateOf<List<DriveOp>>(emptyList())
        private set
    var kanbanActive by mutableStateOf(false)
    private var subject: String? = null
    fun bind(owner: String?) {
        if (owner != subject) {
            subject = owner
            boards = emptyList()
            selectedId = null
        }
    }
    fun publish(owner:String,entries:List<DriveOp>) {
        if(owner!=subject)return
        boards=entries
        if(selectedId!=null&&entries.none{it.entityId==selectedId})selectedId=null
    }
    fun select(id:String?) {
        if(id==null||boards.any{it.entityId==id})selectedId=id
    }
}
internal fun workspaceTitle(board:DriveOp):String=board.data?.get("title") as? String ?: ""

@Composable
internal fun CajuzWorkspaceFilterButton(state:CajuzWorkspaceFilterState,onManage:()->Unit) {
    var expanded by remember {mutableStateOf(false)}
    val selected=state.boards.firstOrNull{it.entityId==state.selectedId}
    Box {
        IconButton(onClick={expanded=true},modifier=Modifier.size(48.dp).testTag("workspace-header-filter")) {
            Icon(Icons.Rounded.FilterList,stringResource(R.string.carluz_workspace_filter,
                selected?.let(::workspaceTitle)?:stringResource(R.string.carluz_workspace_all)),
                tint=if(selected!=null)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            DropdownMenuItem(text={Text(stringResource(R.string.carluz_workspace_all))},onClick={state.select(null);expanded=false},
                leadingIcon={if(selected==null)Icon(Icons.Rounded.Check,null)})
            state.boards.forEach { board ->
                DropdownMenuItem(text={Text(workspaceTitle(board),maxLines=2,overflow=TextOverflow.Ellipsis)},
                    onClick={state.select(board.entityId);expanded=false},leadingIcon={if(board.entityId==state.selectedId)Icon(Icons.Rounded.Check,null)})
            }
            HorizontalDivider()
            DropdownMenuItem(text={Text(stringResource(R.string.carluz_workspace_manage))},onClick={expanded=false;onManage()})
        }
    }
}

@Composable
internal fun CajuzWorkspaceChoice(boards:List<DriveOp>,selectedId:String?,allowNone:Boolean,
    enabled:Boolean,onSelect:(String?)->Unit,modifier:Modifier=Modifier) {
    var expanded by remember {mutableStateOf(false)}
    val chosen=boards.firstOrNull{it.entityId==selectedId}
    val label=chosen?.let(::workspaceTitle)?:stringResource(if(allowNone)R.string.carluz_workspace_none else R.string.carluz_workspace_choose)
    Box(modifier) {
        FilledTonalButton(onClick={expanded=true},enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("workspace-editor-selector"),
            shape=RoundedCornerShape(16.dp)) {
            Text(label,Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis)
            Icon(Icons.Rounded.KeyboardArrowDown,null)
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            if(allowNone)DropdownMenuItem(text={Text(stringResource(R.string.carluz_workspace_none))},
                leadingIcon={if(selectedId.isNullOrEmpty())Icon(Icons.Rounded.Check,null)},onClick={onSelect(null);expanded=false})
            boards.forEach { board -> DropdownMenuItem(text={Text(workspaceTitle(board))},
                leadingIcon={if(board.entityId==selectedId)Icon(Icons.Rounded.Check,null)},onClick={onSelect(board.entityId);expanded=false}) }
        }
    }
}

/** Workspace settings: rename a workspace, or navigate into its own stages without changing the active filter. */
@Composable
internal fun CajuzWorkspaceManagement(boards:List<DriveOp>,ready:Boolean,busy:Boolean,onNew:()->Unit,onEdit:(DriveOp)->Unit,modifier:Modifier=Modifier,
    columns:List<DriveOp> = emptyList(),cards:List<DriveOp> = emptyList(),
    onNewColumn:(DriveOp)->Unit={},onEditColumn:(DriveOp)->Unit={},onDeleteColumn:(DriveOp)->Unit={}) {
    var openId by remember { mutableStateOf<String?>(null) }
    val active=boards.firstOrNull{it.entityId==openId}
    BackHandler(enabled=active!=null){openId=null}
    val stages=columns.filter{it.data?.get("boardId")==active?.entityId}
        .sortedWith(compareBy({(it.data?.get("position") as? Number)?.toDouble()?:0.0},{it.entityId}))
    androidx.compose.foundation.lazy.LazyColumn(modifier.fillMaxSize().testTag("workspace-management"),
        contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        if(active==null) {
            item {
                FilledTonalButton(onClick=onNew,enabled=ready&&!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("workspace-new")) {
                    Icon(Icons.Rounded.Add,null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.carluz_workspace_new))
                }
            }
            if(boards.isEmpty()&&ready)item {Text(stringResource(R.string.carluz_workspace_empty),Modifier.padding(12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)}
            items(boards.size,key={boards[it].entityId}) {index->
                val board=boards[index]
                Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainer,
                    modifier=Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(start=10.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
                        TextButton(onClick={openId=board.entityId},enabled=!busy,modifier=Modifier.weight(1f).testTag("workspace-open-${board.entityId}")){
                            Text(workspaceTitle(board),Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis)
                            Icon(Icons.Rounded.KeyboardArrowRight,null)
                        }
                        IconButton(onClick={onEdit(board)},enabled=!busy,modifier=Modifier.testTag("workspace-edit-${board.entityId}")){
                            Icon(Icons.Rounded.Edit,stringResource(R.string.carluz_drive_edit))
                        }
                    }
                }
            }
        }else {
            item("workspace-detail") {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={openId=null},modifier=Modifier.testTag("workspace-settings-back")){
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack,stringResource(R.string.carluz_workspace_back))
                    }
                    Text(workspaceTitle(active),Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleLarge)
                    IconButton(onClick={onEdit(active)},enabled=!busy,modifier=Modifier.testTag("workspace-detail-rename")){
                        Icon(Icons.Rounded.Edit,stringResource(R.string.carluz_drive_edit))
                    }
                }
            }
            item("workspace-add-stage") {
                FilledTonalButton(onClick={onNewColumn(active)},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("workspace-add-column")){
                    Icon(Icons.Rounded.Add,null);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.carluz_drive_new_column))
                }
            }
            if(stages.isEmpty())item("workspace-empty-stages"){
                Text(stringResource(R.string.carluz_workspace_no_columns),Modifier.padding(12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(stages.size,key={stages[it].entityId}){index->
                val col=stages[index]
                val count=cards.count{it.data?.get("columnId")==col.entityId}
                Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainer,modifier=Modifier.fillMaxWidth()){
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(start=14.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(workspaceTitle(col),Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(count.toString(),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelMedium)
                        IconButton(onClick={onEditColumn(col)},enabled=!busy,modifier=Modifier.testTag("workspace-rename-column-${col.entityId}")){
                            Icon(Icons.Rounded.Edit,stringResource(R.string.carluz_drive_edit))
                        }
                        IconButton(onClick={onDeleteColumn(col)},enabled=!busy,modifier=Modifier.testTag("workspace-delete-column-${col.entityId}")){
                            Icon(Icons.Rounded.Delete,stringResource(R.string.carluz_drive_delete),tint=MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
