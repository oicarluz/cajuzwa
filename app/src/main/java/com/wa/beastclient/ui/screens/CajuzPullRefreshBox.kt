package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.wa.beastclient.R

/** No visible refresh button; keep the action available to screen-reader users. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CajuzPullRefreshBox(
    refreshing: Boolean,
    canRefresh: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val label = stringResource(R.string.cajuz_cfs_refresh)
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { if (canRefresh) onRefresh() },
        modifier = modifier.semantics {
            if (canRefresh) customActions = listOf(CustomAccessibilityAction(label) {
                onRefresh()
                true
            })
        },
        content = content,
    )
}
