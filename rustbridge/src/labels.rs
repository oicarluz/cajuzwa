//! Read-only native label projection. Never mutate WhatsApp label definitions or memberships here.
use crate::runtime::BridgeRuntime;
use serde_json::{json, Value};
use std::time::Duration;

pub async fn snapshot(runtime: &BridgeRuntime, expected_dir: &str, rebuild: bool) -> Result<String, String> {
    let generation = runtime.current_session_gen();
    if !runtime.is_session_authenticated(generation) || runtime.files_dir_string() != expected_dir {
        return Err("session_unavailable".into());
    }
    let client = runtime.client_arc().ok_or("session_unavailable")?;
    let api = client.labels();
    let guard = api.guard().map_err(|_| "session_unavailable")?;
    let view = tokio::time::timeout(Duration::from_secs(20), async {
        let view = guard.view().await?;
        if rebuild && view.version().is_none() {
            let rebuilt = guard.rebuild_if_uninitialized().await?;
            Ok::<_, whatsapp_rust::AppStateError>(rebuilt.view)
        } else {
            Ok(view)
        }
    }).await.map_err(|_| "sync_timeout")?.map_err(|_| "sync_failed")?;
    if !runtime.is_session_authenticated(generation) || !runtime.is_current_client(&client)
        || runtime.files_dir_string() != expected_dir {
        return Err("session_changed".into());
    }
    let state = if view.is_synced() { "synced" } else if view.version().is_some() { "partial" } else { "uninitialized" };
    let labels: Vec<Value> = view.labels.iter().map(|l| json!({
        "id": l.id, "name": l.name, "color": l.color, "order": l.order_index,
        "active": l.is_active, "immutable": l.is_immutable, "custom": l.is_custom()
    })).collect();
    let memberships: Vec<Value> = view.memberships.iter().map(|m| json!({
        "labelId": m.label_id, "jid": m.chat_jid.to_string()
    })).collect();
    Ok(json!({"state": state, "version": view.version(), "labels": labels, "memberships": memberships}).to_string())
}
