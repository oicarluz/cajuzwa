// Only disposable presence/diagnostic updates may be dropped to relieve queue pressure.
pub(crate) const EVENT_SOFT_LIMIT: usize = 2048;

pub(crate) fn should_shed_event(event_type: &str, backlog: usize) -> bool {
    backlog >= EVENT_SOFT_LIMIT && matches!(event_type, "BRIDGE_LOG" | "CHAT_PRESENCE")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn saturation_never_discards_message_history_receipt_or_privacy_events() {
        for event in ["MESSAGE_UPSERT", "HISTORY_SYNC_BATCH", "RECEIPT",
            "UNDECRYPTABLE_STUB", "CONNECTION_STATE", "CHAT_LOCK", "MESSAGE_REVOKE"] {
            assert!(!should_shed_event(event, EVENT_SOFT_LIMIT * 4));
        }
        for event in ["BRIDGE_LOG", "CHAT_PRESENCE"] {
            assert!(!should_shed_event(event, EVENT_SOFT_LIMIT - 1));
            assert!(should_shed_event(event, EVENT_SOFT_LIMIT));
        }
    }
}
