use crate::cm_client::ClientState;
use crate::cm_runtime::CMClientRuntime;
use crate::emsg::EMsg;
use jni::objects::{JClass, JIntArray, JString};
use jni::sys::{jbyteArray, jint, jlong, jstring};
use jni::JNIEnv;
use serde_json::json;
use std::ptr;
use std::sync::{mpsc, Arc};
use std::time::Duration;

use super::downloads::{
    cdn_auth_token_provider, request_cdn_servers, request_depot_key,
    request_manifest_request_code, DepotKeyOutcome, ManifestCodeOutcome,
};
use super::handle::from_session_handle_mut;
use super::helpers::{
    android_log, byte_array_or_null, jstring_to_string, kvnode_to_json_value, new_string_or_null,
    request_proto_response,
};

fn request_user_stats_response(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    timeout: Duration,
) -> Option<crate::pb::cmsg_client_get_user_stats::CMsgClientGetUserStatsResponse> {
    if app_id == 0 || runtime.core().state() != ClientState::LoggedOn {
        return None;
    }
    let job_id = runtime.next_job_id();
    let message = runtime.core().build_job_proto_message(
        EMsg::CLIENT_GET_USER_STATS,
        job_id,
        crate::pb::cmsg_client_get_user_stats::CMsgClientGetUserStats {
            game_id: app_id as u64,
            steam_id_for_user: runtime.core().steam_id(),
        }
        .serialize(),
        0,
    )?;
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let response = if job.synthetic_failure {
                None
            } else {
                crate::pb::cmsg_client_get_user_stats::CMsgClientGetUserStatsResponse::deserialize(
                    &job.body,
                )
            };
            let _ = tx.send(response);
        },
        Some(timeout),
    );
    if !runtime.core().enqueue_wire(message.wire) {
        return None;
    }
    runtime.flush_outbound();
    rx.recv_timeout(timeout).ok().flatten()
}

fn request_item_def_digest(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    timeout: Duration,
) -> Option<String> {
    if app_id == 0 || runtime.core().state() != ClientState::LoggedOn {
        return None;
    }
    let job_id = runtime.next_job_id();
    let call = runtime
        .core()
        .build_inventory_item_def_meta_call(app_id, job_id)?;
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let digest = if job.synthetic_failure || job.eresult != 1 {
                None
            } else {
                crate::pb::cinventory::CInventoryGetItemDefMetaResponse::deserialize(&job.body)
                    .and_then(|response| (!response.digest.is_empty()).then_some(response.digest))
            };
            let _ = tx.send(digest);
        },
        Some(timeout),
    );
    if !runtime.core().enqueue_wire(call.wire) {
        return None;
    }
    runtime.flush_outbound();
    rx.recv_timeout(timeout).ok().flatten()
}

fn request_subscribed_workshop_page(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    page: u32,
    page_size: u32,
    timeout: Duration,
) -> Option<crate::pb::cpublishedfile::CPublishedFileGetUserFilesResponse> {
    if app_id == 0 || page == 0 || page_size == 0 || runtime.core().state() != ClientState::LoggedOn
    {
        return None;
    }
    let job_id = runtime.next_job_id();
    let call = runtime
        .core()
        .build_published_file_subscribed_call(app_id, page, page_size, job_id)?;
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let response = if job.synthetic_failure || job.eresult != 1 {
                None
            } else {
                crate::pb::cpublishedfile::CPublishedFileGetUserFilesResponse::deserialize(
                    &job.body,
                )
            };
            let _ = tx.send(response);
        },
        Some(timeout),
    );
    if !runtime.core().enqueue_wire(call.wire) {
        return None;
    }
    runtime.flush_outbound();
    rx.recv_timeout(timeout).ok().flatten()
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeStoreUserStats(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    steam_id: jlong,
    crc_stats: jint,
    stat_ids: JIntArray,
    stat_values: JIntArray,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let len = env
        .get_array_length(&stat_ids)
        .unwrap_or(0)
        .min(env.get_array_length(&stat_values).unwrap_or(0));
    if len < 0 {
        return;
    }
    let mut ids = vec![0i32; len as usize];
    let mut values = vec![0i32; len as usize];
    if env.get_int_array_region(&stat_ids, 0, &mut ids).is_err()
        || env
            .get_int_array_region(&stat_values, 0, &mut values)
            .is_err()
    {
        return;
    }
    let stats = ids
        .into_iter()
        .zip(values)
        .map(|(id, value)| (id as u32, value as u32))
        .collect::<Vec<_>>();
    handle.enqueue_proto(handle.core.build_store_user_stats(
        app_id as u32,
        steam_id as u64,
        crc_stats as u32,
        &stats,
    ));
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetUserStatsSchema(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
) -> jbyteArray {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(response) =
        request_user_stats_response(&runtime, app_id.max(0) as u32, Duration::from_secs(30))
    else {
        return ptr::null_mut();
    };
    if response.schema.is_empty() {
        return ptr::null_mut();
    }
    byte_array_or_null(&env, &response.schema)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetUserStatsFull(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(response) =
        request_user_stats_response(&runtime, app_id.max(0) as u32, Duration::from_secs(30))
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "eresult": response.eresult,
        "crcStats": response.crc_stats,
        "schema": crate::cdn_client::hex_encode(&response.schema),
        "achievementBlocks": response.achievement_blocks.iter().map(|block| json!({
            "achievementId": block.achievement_id,
            "unlockTimes": block.unlock_time,
        })).collect::<Vec<_>>(),
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetUserStatsJson(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(response) =
        request_user_stats_response(&runtime, app_id.max(0) as u32, Duration::from_secs(8))
    else {
        return ptr::null_mut();
    };
    let schema = if response.schema.is_empty() {
        serde_json::Value::Null
    } else {
        crate::vdf::parse_binary(&response.schema)
            .map(|root| kvnode_to_json_value(&root))
            .unwrap_or(serde_json::Value::Null)
    };
    let value = json!({
        "eresult": response.eresult,
        "crcStats": response.crc_stats,
        "schema": schema,
        "stats": response.stats.iter().map(|stat| json!({
            "id": stat.stat_id,
            "value": stat.stat_value,
        })).collect::<Vec<_>>(),
        "achievementBlocks": response.achievement_blocks.iter().map(|block| json!({
            "achievementId": block.achievement_id,
            "unlockTimes": block.unlock_time,
        })).collect::<Vec<_>>(),
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

/// Blocking `ClientStoreUserStats2` awaiting `ClientStoreUserStatsResponse`. Returns the EResult
/// (1 = OK), 0 when no response arrived in `timeout_ms` (or the session is not logged on). Stat ids
/// the server refused are logged under `LUDASHI_STEAM_ACHV`.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeStoreUserStatsBlocking(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    steam_id: jlong,
    crc_stats: jint,
    stat_ids: JIntArray,
    stat_values: JIntArray,
    timeout_ms: jint,
) -> jint {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return 0;
    };
    let Some(runtime) = handle.connected_runtime() else {
        return 0;
    };
    let len = env
        .get_array_length(&stat_ids)
        .unwrap_or(0)
        .min(env.get_array_length(&stat_values).unwrap_or(0));
    if len < 0 {
        return 0;
    }
    let mut ids = vec![0i32; len as usize];
    let mut values = vec![0i32; len as usize];
    if env.get_int_array_region(&stat_ids, 0, &mut ids).is_err()
        || env
            .get_int_array_region(&stat_values, 0, &mut values)
            .is_err()
    {
        return 0;
    }
    let stats = ids
        .into_iter()
        .zip(values)
        .map(|(id, value)| (id as u32, value as u32))
        .collect::<Vec<_>>();
    let app_id = app_id.max(0) as u32;
    let timeout = Duration::from_millis(timeout_ms.max(1_000) as u64);
    let Some((header_eresult, body)) = request_proto_response(&runtime, timeout, |core, job_id| {
        core.build_store_user_stats_job(app_id, steam_id as u64, crc_stats as u32, &stats, job_id)
    }) else {
        return 0;
    };
    match crate::pb::cmsg_client_store_user_stats::CMsgClientStoreUserStatsResponse::deserialize(&body)
    {
        Some(response) => {
            if !response.stats_failed_to_set.is_empty() {
                android_log(
                    "LUDASHI_STEAM_ACHV",
                    &format!(
                        "store user stats app={app_id}: eresult={} refused stat ids {:?}",
                        response.eresult,
                        response
                            .stats_failed_to_set
                            .iter()
                            .map(|s| s.stat_id)
                            .collect::<Vec<_>>()
                    ),
                );
            }
            response.confirmed_result() as jint
        }
        None => header_eresult.max(0) as jint,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetItemDefArchive(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    ca_bundle_path: JString,
) -> jbyteArray {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_id = app_id.max(0) as u32;
    let Some(digest) = request_item_def_digest(&runtime, app_id, Duration::from_secs(30)) else {
        return ptr::null_mut();
    };
    let ca_bundle_path = jstring_to_string(&mut env, &ca_bundle_path).unwrap_or_default();
    let Some(body) = crate::cdn_client::CdnClient::new(ca_bundle_path).fetch_item_def_archive(
        app_id,
        &digest,
        Duration::from_secs(30),
    ) else {
        return ptr::null_mut();
    };
    byte_array_or_null(&env, &body)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetSubscribedWorkshopItems(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_id = app_id.max(0) as u32;
    const PAGE_SIZE: u32 = 100;
    const MAX_PAGES: u32 = 50;
    let mut total = 0u32;
    let mut all = Vec::new();
    for page in 1..=MAX_PAGES {
        let Some(response) = request_subscribed_workshop_page(
            &runtime,
            app_id,
            page,
            PAGE_SIZE,
            Duration::from_secs(30),
        ) else {
            return ptr::null_mut();
        };
        if page == 1 {
            total = response.total;
        }
        let count = response.publishedfiledetails.len();
        all.extend(response.publishedfiledetails);
        if count == 0 || (total != 0 && all.len() >= total as usize) {
            break;
        }
    }
    let value = json!(all
        .iter()
        .map(|detail| json!({
            "publishedFileId": detail.publishedfileid,
            "appId": if detail.consumer_appid != 0 { detail.consumer_appid } else { app_id },
            "title": detail.title,
            "fileName": detail.filename,
            "fileUrl": detail.file_url,
            "previewUrl": detail.preview_url,
            "fileSizeBytes": detail.file_size,
            "hcontentFile": detail.hcontent_file,
            "timeUpdated": detail.time_updated,
        }))
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeDownloadWorkshopItem(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    manifest_id: jlong,
    install_dir: JString,
    ca_bundle_path: JString,
    max_workers: jint,
    decompress_workers: jint,
) -> jlong {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return -1;
    };
    let Some(runtime) = handle.connected_runtime() else {
        return -1;
    };
    let install_dir = jstring_to_string(&mut env, &install_dir).unwrap_or_default();
    if install_dir.is_empty() || app_id <= 0 || manifest_id <= 0 {
        return -1;
    }
    let ca_bundle_path = jstring_to_string(&mut env, &ca_bundle_path).unwrap_or_default();
    let app_id = app_id as u32;
    let manifest_id = manifest_id as u64;
    let timeout = Duration::from_secs(30);
    let (cdn_cell_id, cdn_prefer_dc) = handle.cdn_preference();
    let Some(servers) = request_cdn_servers(&runtime, cdn_cell_id, &cdn_prefer_dc, timeout) else {
        return -1;
    };
    let DepotKeyOutcome::Granted(depot_key) =
        request_depot_key(&runtime, app_id, app_id, timeout)
    else {
        return -1;
    };
    let ManifestCodeOutcome::Code(manifest_request_code) =
        request_manifest_request_code(&runtime, app_id, app_id, manifest_id, "public", timeout)
    else {
        return -1;
    };
    let spec = crate::depot_downloader::ResolvedDepotSpec {
        depot_id: app_id,
        manifest_id,
        depot_key,
        manifest_request_code,
    };
    let token_provider = cdn_auth_token_provider(&runtime, app_id, timeout);
    let result = crate::depot_downloader::download_resolved_depots_for_app(
        Some(app_id),
        &install_dir,
        &[spec],
        &servers,
        &ca_bundle_path,
        true,
        max_workers.max(1) as u32,
        decompress_workers.max(1) as u32,
        None,
        None,
        None,
        None,
        Some(&token_provider),
    );
    if result.success {
        result.bytes_written as jlong
    } else {
        -1
    }
}
