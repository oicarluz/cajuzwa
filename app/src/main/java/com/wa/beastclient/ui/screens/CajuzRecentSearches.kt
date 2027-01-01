package com.wa.beastclient.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Session-local history. No message previews, notes, financial data, or search terms
 * from the unlocked/locked-conversation flow are copied to disk or Drive. */
internal data class RecentGlobalSearch(
    val query: String,
    val module: GlobalSearchModule?,
    val peerJid: String?,
    val googleOwner: String?
) {
    override fun toString(): String = "RecentGlobalSearch(redacted)"
}

/** Survives closing the search screen and navigation to a result, but never a
 * process restart or a change of account generation. */
internal class CajuzRecentSearches {
    private var profile: String = ""
    private var generation: Long = Long.MIN_VALUE
    private var rows by mutableStateOf<List<RecentGlobalSearch>>(emptyList())

    fun activate(account: String, version: Long) {
        if (profile != account || generation != version) {
            rows = emptyList()
            profile = account
            generation = version
        }
    }

    fun clear() { rows = emptyList() }

    private fun active(account: String, version: Long) =
        account.isNotBlank() && profile == account && generation == version

    fun visible(
        account: String, version: Long, unlocked: Boolean,
        protectedIdentities: Set<String>, googleOwner: String?
    ): List<RecentGlobalSearch> {
        if (!active(account, version) || unlocked) return emptyList()
        return rows.filter { entry ->
            (entry.peerJid == null || searchIdentity(entry.peerJid) !in protectedIdentities) &&
                (entry.googleOwner == null || entry.googleOwner == googleOwner)
        }
    }

    fun pruneProtected(account: String, version: Long, protectedIdentities: Set<String>) {
        if (!active(account, version)) return
        rows = rows.filterNot { it.peerJid != null && searchIdentity(it.peerJid) in protectedIdentities }
    }

    fun use(
        account: String, version: Long, query: String, filter: GlobalSearchModule?,
        target: GlobalSearchTarget, unlocked: Boolean, protectedIdentities: Set<String>
    ) {
        if (!active(account, version) || unlocked || target.requiresUnlock) return
        val term = query.trim().take(180)
        if (term.isEmpty()) return
        val peer = when (target.module) {
            GlobalSearchModule.CONVERSATIONS, GlobalSearchModule.CONTACTS ->
                if (target.kind == "message") target.secondary else target.id
            else -> null
        }
        if (peer != null && (peer.isBlank() || searchIdentity(peer) in protectedIdentities)) return
        val entry = RecentGlobalSearch(term, filter, peer, target.owner)
        rows = (listOf(entry) + rows.filterNot { it.query.equals(term, ignoreCase = true) }).take(12)
    }

    fun remove(account: String, version: Long, entry: RecentGlobalSearch) {
        if (active(account, version)) rows = rows.filterNot { it == entry }
    }
}

internal val globalSearchRecents = CajuzRecentSearches()
