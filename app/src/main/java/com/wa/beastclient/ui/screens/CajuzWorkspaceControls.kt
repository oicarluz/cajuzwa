package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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

@Composable
internal fun CajuzWorkspaceManagement(boards:List<DriveOp>,ready:Boolean,busy:Boolean,onNew:()->Unit,onEdit:(DriveOp)->Unit,modifier:Modifier=Modifier) {
    androidx.compose.foundation.lazy.LazyColumn(modifier.fillMaxSize().testTag("workspace-management"),
        contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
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
            Surface(onClick={onEdit(board)},enabled=!busy,shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainer,
                modifier=Modifier.fillMaxWidth().testTag("workspace-edit-${board.entityId}")) {
                Row(Modifier.fillMaxWidth().heightIn(min=52.dp).padding(horizontal=14.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(workspaceTitle(board),Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.Edit,stringResource(R.string.carluz_drive_edit))
                }
            }
        }
    }
}
