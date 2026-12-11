package com.wa.beastclient.domain.lists

/** Local Inbox lifecycle. Never modifies WhatsApp labels or read receipts.
 * UNREAD is the legacy stored value for "return on new incoming message".
 */
internal data class InboxAttention(
    val restrictiveIds: Set<String>,
    val mode: InboxVisibility,
    val pending: Boolean = false,
    val eventTimestamp: Long = 0L,
    val eventIds: Set<String> = emptySet()
)

internal data class InboxMembership(val restrictiveIds: Set<String>, val mode: InboxVisibility)

internal fun inboxMemberships(lists: List<ChatList>, aliases: Map<String, String>): Map<String, InboxMembership> {
    val result = mutableMapOf<String, InboxMembership>()
    for (list in lists) {
        if (list.inboxVisibility == InboxVisibility.ALWAYS) continue
        for (jid in list.chatJids) {
            val key = canonicalFollowUpJid(jid, aliases)
            if (key.isBlank()) continue
            val prior = result[key]
            result[key] = InboxMembership(
                prior?.restrictiveIds.orEmpty() + list.id,
                maxOf(prior?.mode ?: InboxVisibility.ALWAYS, list.inboxVisibility)
            )
        }
    }
    return result
}

/** Only reconcile complete snapshots. Newly assigned restrictive labels organize the chat again.
 * A missing row in a partial snapshot must never be interpreted as removal.
 */
internal fun reconcileInboxAttention(
    previous: Map<String, InboxAttention>,
    memberships: Map<String, InboxMembership>,
    verified: Boolean,
    baselineTimestamp: Long
): Map<String, InboxAttention> {
    if (!verified) return previous
    return memberships.mapValues { (jid, membership) ->
        val prior = previous[jid]
        if (prior == null || (membership.restrictiveIds - prior.restrictiveIds).isNotEmpty() ||
            prior.mode != membership.mode) {
            InboxAttention(membership.restrictiveIds, membership.mode,
                eventTimestamp = maxOf(baselineTimestamp, prior?.eventTimestamp ?: 0L))
        } else prior.copy(restrictiveIds = membership.restrictiveIds)
    }
}

internal enum class InboxAttentionEvent { INCOMING, SENT, RESOLVED }

/** A read receipt is intentionally not an event. Only accepted messages are passed in;
 * historic sync, duplicate delivery and failed sends must be rejected by the caller.
 */
internal fun reduceInboxAttention(
    previous: InboxAttention,
    event: InboxAttentionEvent,
    timestamp: Long,
    eventId: String
): InboxAttention {
    if (previous.mode != InboxVisibility.UNREAD || eventId.isBlank() ||
        timestamp < previous.eventTimestamp ||
        (timestamp == previous.eventTimestamp && eventId in previous.eventIds)) return previous
    return previous.copy(
        pending = event == InboxAttentionEvent.INCOMING,
        eventTimestamp = timestamp,
        eventIds = if (timestamp == previous.eventTimestamp) previous.eventIds + eventId else setOf(eventId)
    )
}

internal fun isInboxAttentionVisible(mode: InboxVisibility?, attention: InboxAttention?): Boolean =
    when (mode) {
        InboxVisibility.NEVER -> false
        InboxVisibility.UNREAD -> attention?.pending == true
        else -> true
    }

/** Only newly inserted live chat messages are eligible. A confirmed own message from another
 * linked device counts as a reply; pending/failed/local-only sends do not. */
internal fun liveInboxAttentionEvent(
    insertedNew: Boolean, historical: Boolean, fromMe: Boolean,
    jid: String, type: String, deliveryStatus: String
): InboxAttentionEvent? {
    if (!insertedNew || historical || jid.isBlank() || jid.endsWith("@broadcast") ||
        jid.endsWith("@newsletter") || type in setOf("CALL", "UNKNOWN", "SYSTEM", "UNDECRYPTABLE")) return null
    return if (!fromMe) InboxAttentionEvent.INCOMING
    else if (deliveryStatus in setOf("SENT", "DELIVERED", "READ", "PLAYED")) InboxAttentionEvent.SENT
    else null
}
