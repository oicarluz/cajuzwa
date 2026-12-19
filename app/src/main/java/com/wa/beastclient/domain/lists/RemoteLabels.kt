package com.wa.beastclient.domain.lists

import org.json.JSONObject

/** Display-only projection until real linked accounts are verified. */
internal enum class RemoteLabelState { LOADING, SYNCED, PARTIAL, UNINITIALIZED, ERROR }
internal data class RemoteLabel(val id: String, val name: String, val color: Int?, val chatJids: List<String>)
internal data class RemoteLabelSnapshot(val state: RemoteLabelState, val labels: List<RemoteLabel> = emptyList())

internal fun decodeRemoteLabels(raw: String): RemoteLabelSnapshot = runCatching {
    val root = JSONObject(raw)
    val state = when (root.getString("state")) {
        "synced" -> RemoteLabelState.SYNCED
        "partial" -> RemoteLabelState.PARTIAL
        "uninitialized" -> RemoteLabelState.UNINITIALIZED
        else -> RemoteLabelState.ERROR
    }
    if (state != RemoteLabelState.SYNCED) return@runCatching RemoteLabelSnapshot(state)
    require(root.has("version") && !root.isNull("version"))
    val labels = root.getJSONArray("labels")
    val members = root.getJSONArray("memberships")
    val byId = linkedMapOf<String, MutableSet<String>>()
    for (i in 0 until members.length()) {
        val m = members.getJSONObject(i)
        val id = m.getString("labelId")
        val jid = m.getString("jid")
        require(id.isNotBlank() && jid.isNotBlank())
        byId.getOrPut(id) { linkedSetOf() }.add(jid)
    }
    val seen = hashSetOf<String>()
    val result = buildList {
        for (i in 0 until labels.length()) {
            val l = labels.getJSONObject(i)
            val id = l.getString("id")
            val name = l.getString("name")
            require(id.isNotBlank() && seen.add(id))
            // WhatsApp Business ships named labels that are not flagged custom.
            if (name.isBlank() || (!l.isNull("active") && !l.optBoolean("active", true))) continue
            add(RemoteLabel(id, name, if (l.isNull("color")) null else l.getInt("color"), byId[id].orEmpty().toList()))
        }
    }
    RemoteLabelSnapshot(state, result)
}.getOrElse { RemoteLabelSnapshot(RemoteLabelState.ERROR) }
