package com.wa.beastclient.ui.screens
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
@Composable
internal fun CajuzPersonalKanbanPane(
    accountScope: String, accountGeneration: Long, isActive: Boolean, bottomPadding: Dp,
    onOpenProfile: () -> Unit, onOpenGoogleProfile: () -> Unit = onOpenProfile,
    workspaces:CajuzWorkspaceFilterState?=null,onManageWorkspaces:()->Unit=onOpenGoogleProfile,
    searchTarget:GlobalSearchTarget?=null,onSearchTargetConsumed:()->Unit={},
) {
    if (!isActive) return
    GoogleDriveEntry(accountScope, accountGeneration, notes = false, bottom = bottomPadding, onOpenSettings = onOpenGoogleProfile,workspaces=workspaces,onManageWorkspaces=onManageWorkspaces,searchTarget=searchTarget,onSearchTargetConsumed=onSearchTargetConsumed) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text(stringResource(R.string.cajuz_personal_kanban_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
