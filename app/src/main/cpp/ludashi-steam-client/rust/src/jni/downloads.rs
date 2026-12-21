use crate::cdn_client::{CdnAuthToken, CdnAuthTokenProvider};
use crate::cm_client::CMClientCore;
use crate::cm_runtime::CMClientRuntime;
use crate::pb::ccontentserverdirectory::CContentServerDirectoryGetCDNAuthTokenResponse;
use jni::objects::{GlobalRef, JClass, JIntArray, JLongArray, JObject, JObjectArray, JString, JValue};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use serde_json::json;
use std::ptr;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::thread;
use std::time::Duration;

use super::handle::{from_session_handle_mut, JVM};
use super::helpers::{
    android_log, clear_pending_exception, int_array_to_u32_vec, jstring_to_string,
    long_array_to_u64_vec, new_string_or_null, request_authed_service_body,
    request_authed_service_response, request_proto_body, request_proto_response,
};
use super::pics_licenses::{request_app_ownership_ticket, request_pics_product_info};

/// CDN pool for SteamPipe. `cell_id` 0 lets Steam pick by the connection's location; a non-zero
/// cell (the logon response's cell id) asks for that region's pool. `prefer_dc` reorders the pool
/// so `cache<N>-<dc>.steamcontent.com` hosts come first (see `prefer_cdn_servers_for_dc`).
pub(super) fn request_cdn_servers(
    runtime: &Arc<CMClientRuntime>,
    cell_id: u32,
    prefer_dc: &str,
    timeout: Duration,
) -> Option<Vec<crate::pb::ccontentserverdirectory::CContentServerDirectoryServerInfo>> {
    let body = request_authed_service_body(runtime, timeout, |core, job_id| {
        core.build_get_cdn_servers_call(cell_id, job_id)
    })?;
    let servers =
        crate::pb::ccontentserverdirectory::CContentServerDirectoryGetServersForSteamPipeResponse::deserialize(&body)
            .map(|response| response.servers)?;
    let servers = crate::depot_downloader::prefer_cdn_servers_for_dc(servers, prefer_dc);
    let preview = servers
        .iter()
        .take(4)
        .map(|s| s.host.as_str())
        .collect::<Vec<_>>()
        .join(",");
    android_log(
        "LUDASHI_STEAM_DL",
        &format!(
            "cdn pool: {} server(s) cell={cell_id} prefer_dc='{prefer_dc}' first=[{preview}]",
            servers.len()
        ),
    );
    let requested_max_servers =
        crate::pb::ccontentserverdirectory::CContentServerDirectoryGetServersForSteamPipeRequest::default()
            .max_servers;
    let mut host_keys: Vec<&str> = Vec::new();
    let mut vhost_keys: Vec<&str> = Vec::new();
    for server in &servers {
        let host = server.host.as_str();
        if !host_keys.contains(&host) {
            host_keys.push(host);
        }
        // The fetch scheduler's per-host cap keys on vhost-or-host, so count that separately: if the
        // two numbers differ, entries share a physical host and the window ceiling is optimistic.
        let vhost = if server.vhost.is_empty() {
            host
        } else {
            server.vhost.as_str()
        };
        if !vhost_keys.contains(&vhost) {
            vhost_keys.push(vhost);
        }
    }
    let distinct_host = host_keys.len();
    let distinct_vhost = vhost_keys.len();
    let china_fallback = servers.iter().filter(|s| s.steam_china_only).count();
    let dropped_no_host = servers
        .iter()
        .filter(|s| s.host.is_empty() && s.vhost.is_empty())
        .count();
    android_log(
        "LUDASHI_STEAM_DL",
        &format!(
            "cdn pool detail: requested(cell={cell_id} max_servers={requested_max_servers}) \
entries={} distinct_host={distinct_host} distinct_vhost_key={distinct_vhost} \
china_fallback={china_fallback} dropped_no_host={dropped_no_host}",
            servers.len(),
        ),
    );
    Some(servers)
}

/// Request a per-host SteamPipe CDN auth token via `ContentServerDirectory.GetCDNAuthToken#1`.
/// Returns `None` when the CM call fails, the account is denied, or the response carries no token.
pub(super) fn request_cdn_auth_token(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    depot_id: u32,
    host_name: &str,
    timeout: Duration,
) -> Option<CdnAuthToken> {
    if app_id == 0 || depot_id == 0 || host_name.is_empty() {
        return None;
    }
    let Some((eresult, body)) = request_authed_service_response(runtime, timeout, |core, job_id| {
        core.build_cdn_auth_token_call(app_id, depot_id, host_name, job_id)
    }) else {
        android_log(
            "LUDASHI_STEAM_DL",
            &format!("cdn auth token: no response depot={depot_id} host={host_name}"),
        );
        return None;
    };
    if eresult != ERESULT_OK {
        android_log(
            "LUDASHI_STEAM_DL",
            &format!(
                "cdn auth token: refused depot={depot_id} host={host_name} eresult={eresult}"
            ),
        );
        return None;
    }
    let Some(response) = CContentServerDirectoryGetCDNAuthTokenResponse::deserialize(&body) else {
        android_log(
            "LUDASHI_STEAM_DL",
            &format!("cdn auth token: unparsable response depot={depot_id} host={host_name}"),
        );
        return None;
    };
    if response.token.is_empty() {
        android_log(
            "LUDASHI_STEAM_DL",
            &format!("cdn auth token: empty token depot={depot_id} host={host_name}"),
        );
        return None;
    }
    android_log(
        "LUDASHI_STEAM_DL",
        &format!(
            "cdn auth token: ok depot={depot_id} host={host_name} expires={}",
            response.expiration_time
        ),
    );
    Some(CdnAuthToken {
        token: response.token,
        expiration_time: response.expiration_time,
    })
}

pub(super) fn cdn_auth_token_provider(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    timeout: Duration,
) -> CdnAuthTokenProvider {
    let runtime = Arc::clone(runtime);
    CdnAuthTokenProvider::new(app_id, move |app, depot, host| {
        request_cdn_auth_token(&runtime, app, depot, host, timeout)
    })
}

const ERESULT_OK: i32 = 1;

const MAX_RESOLVE_ATTEMPTS: u32 = 4;

pub(super) enum DepotKeyOutcome {
    Granted(Vec<u8>),
    AccessDenied,
    Transient,
}

pub(super) enum ManifestCodeOutcome {
    Code(u64),
    AccessDenied,
    Transient,
}

pub(super) fn request_manifest_request_code(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    depot_id: u32,
    manifest_id: u64,
    branch: &str,
    timeout: Duration,
) -> ManifestCodeOutcome {
    let Some((eresult, body)) = request_authed_service_response(runtime, timeout, |core, job_id| {
        core.build_manifest_request_code_call(app_id, depot_id, manifest_id, branch, job_id)
    }) else {
        return ManifestCodeOutcome::Transient;
    };
    if eresult == ERESULT_OK {
        if let Some(response) =
            crate::pb::ccontentserverdirectory::CContentServerDirectoryGetManifestRequestCodeResponse::deserialize(&body)
        {
            if response.manifest_request_code != 0 {
                return ManifestCodeOutcome::Code(response.manifest_request_code);
            }
            android_log(
                "LUDASHI_STEAM_DOWNLOAD",
                &format!("manifest code zero depot={depot_id}; retrying"),
            );
        }
        return ManifestCodeOutcome::Transient;
    }
    // A response arrived but the code was refused (branch/depot not available to this
    // account); skip the depot rather than abort the whole download.
    android_log(
        "LUDASHI_STEAM_DOWNLOAD",
        &format!("manifest code refused depot={depot_id} eresult={eresult}"),
    );
    ManifestCodeOutcome::AccessDenied
}

pub(super) fn request_depot_key(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    depot_id: u32,
    timeout: Duration,
) -> DepotKeyOutcome {
    let Some((header_eresult, body)) = request_proto_response(runtime, timeout, |core, job_id| {
        core.build_get_depot_decryption_key(depot_id, app_id, job_id)
    }) else {
        return DepotKeyOutcome::Transient;
    };
    if let Some(response) =
        crate::pb::cmsg_client_get_depot_decryption_key::CMsgClientGetDepotDecryptionKeyResponse::deserialize(&body)
    {
        if response.eresult == ERESULT_OK as u32 && response.depot_encryption_key.len() == 32 {
            return DepotKeyOutcome::Granted(response.depot_encryption_key);
        }
        android_log(
            "LUDASHI_STEAM_DOWNLOAD",
            &format!(
                "depot key refused depot={depot_id} header_eresult={header_eresult} body_eresult={}",
                response.eresult
            ),
        );
    } else {
        android_log(
            "LUDASHI_STEAM_DOWNLOAD",
            &format!("depot key refused depot={depot_id} header_eresult={header_eresult} (unparsed)"),
        );
    }
    // A response arrived but no usable key: Steam will not grant this depot to this
    // account. Skip it (DepotDownloader does the same) rather than abort the download.
    DepotKeyOutcome::AccessDenied
}

pub(super) enum KeyResolution {
    Granted(Vec<u8>),
    AccessDenied,
    Cancelled,
    Unavailable,
}

pub(super) fn resolve_depot_key_with_retry(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    depot_id: u32,
    timeout: Duration,
    cancel: &AtomicBool,
) -> KeyResolution {
    for attempt in 0..MAX_RESOLVE_ATTEMPTS {
        if cancel.load(Ordering::Relaxed) {
            return KeyResolution::Cancelled;
        }
        if attempt > 0 {
            thread::sleep(Duration::from_millis(
                crate::depot_downloader::retry_backoff_millis(attempt),
            ));
        }
        match request_depot_key(runtime, app_id, depot_id, timeout) {
            DepotKeyOutcome::Granted(key) => return KeyResolution::Granted(key),
            DepotKeyOutcome::AccessDenied => return KeyResolution::AccessDenied,
            DepotKeyOutcome::Transient => continue,
        }
    }
    KeyResolution::Unavailable
}

pub(super) enum CodeResolution {
    Code(u64),
    AccessDenied,
    Cancelled,
    Unavailable,
}

pub(super) fn resolve_manifest_code_with_retry(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    depot_id: u32,
    manifest_id: u64,
    branch: &str,
    timeout: Duration,
    cancel: &AtomicBool,
) -> CodeResolution {
    for attempt in 0..MAX_RESOLVE_ATTEMPTS {
        if cancel.load(Ordering::Relaxed) {
            return CodeResolution::Cancelled;
        }
        if attempt > 0 {
            thread::sleep(Duration::from_millis(
                crate::depot_downloader::retry_backoff_millis(attempt),
            ));
        }
        match request_manifest_request_code(runtime, app_id, depot_id, manifest_id, branch, timeout)
        {
            ManifestCodeOutcome::Code(code) => return CodeResolution::Code(code),
            ManifestCodeOutcome::AccessDenied => return CodeResolution::AccessDenied,
            ManifestCodeOutcome::Transient => continue,
        }
    }
    CodeResolution::Unavailable
}

/// Records depots Steam denied a key for so the Kotlin completeness gate can exclude them.
fn write_denied_depots_marker(config_dir: &std::path::Path, denied: &[u32]) {
    let path = config_dir.join("denied.depots");
    if denied.is_empty() {
        let _ = std::fs::remove_file(&path);
        return;
    }
    let _ = std::fs::create_dir_all(config_dir);
    let body = denied
        .iter()
        .map(|id| id.to_string())
        .collect::<Vec<_>>()
        .join("\n");
    let _ = std::fs::write(&path, body);
}

fn call_prepare_result(env: &mut JNIEnv, callback: &JObject, ok: bool, error: &str) {
    if callback.is_null() {
        return;
    }
    let Ok(error) = env.new_string(error) else {
        clear_pending_exception(env);
        return;
    };
    let error_obj = JObject::from(error);
    let _ = env.call_method(
        callback,
        "onPrepareResult",
        "(ZLjava/lang/String;)V",
        &[
            JValue::Bool(if ok { JNI_TRUE } else { JNI_FALSE }),
            JValue::Object(&error_obj),
        ],
    );
    clear_pending_exception(env);
}

fn call_download_complete_result(
    env: &mut JNIEnv,
    listener: &JObject,
    success: bool,
    error: &str,
    bytes_written: u64,
    depots_completed: u32,
    depots_skipped: u32,
) {
    if listener.is_null() {
        return;
    }
    let Ok(error) = env.new_string(error) else {
        clear_pending_exception(env);
        return;
    };
    let error_obj = JObject::from(error);
    let _ = env.call_method(
        listener,
        "onComplete",
        "(ZLjava/lang/String;JII)V",
        &[
            JValue::Bool(if success { JNI_TRUE } else { JNI_FALSE }),
            JValue::Object(&error_obj),
            JValue::Long(bytes_written as jlong),
            JValue::Int(depots_completed as jint),
            JValue::Int(depots_skipped as jint),
        ],
    );
    clear_pending_exception(env);
}

fn call_download_complete(env: &mut JNIEnv, listener: &JObject, error: &str) {
    call_download_complete_result(env, listener, false, error, 0, 0, 0);
}

fn dispatch_download_complete(
    listener: GlobalRef,
    result: crate::depot_downloader::DepotDownloadResult,
) {
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let listener_obj = listener.as_obj();
    call_download_complete_result(
        &mut env,
        listener_obj,
        result.success,
        &result.error,
        result.bytes_written,
        result.depots_completed,
        result.depots_skipped,
    );
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativePrepareApp(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    dlc_app_ids: JIntArray,
    callback: JObject,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        call_prepare_result(&mut env, &callback, false, "session closed");
        return;
    };
    if callback.is_null() {
        return;
    }
    let Some(runtime) = handle.connected_runtime() else {
        call_prepare_result(&mut env, &callback, false, "not connected");
        return;
    };
    let dlc_app_ids = int_array_to_u32_vec(&env, &dlc_app_ids);
    let all_ids = CMClientCore::prepare_app_ids(app_id as u32, &dlc_app_ids);
    if all_ids.is_empty() {
        call_prepare_result(&mut env, &callback, true, "");
        return;
    }

    let missing_tokens = handle.core.prepare_app_missing_token_ids(&all_ids);
    if !missing_tokens.is_empty() {
        if let Some(body) = request_proto_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_pics_access_tokens(Vec::new(), missing_tokens, job_id)
        }) {
            if let Some(response) =
                crate::pb::cmsg_client_pics::CMsgClientPICSAccessTokenResponse::deserialize(&body)
            {
                handle.core.library().ingest_app_access_tokens(&response);
            }
        }
    }

    let apps = handle.core.prepare_app_pics_requests(&all_ids);
    let Some(response) =
        request_pics_product_info(&runtime, Vec::new(), apps, false, Duration::from_secs(30))
    else {
        call_prepare_result(&mut env, &callback, false, "PICS product info failed");
        return;
    };
    handle.core.library().ingest_app_pics_response(&response);

    for app_id in all_ids {
        let _ = request_app_ownership_ticket(&runtime, app_id, Duration::from_secs(30));
    }
    call_prepare_result(&mut env, &callback, true, "");
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeDownloadApp(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    depot_ids: JIntArray,
    manifest_ids: JLongArray,
    manifest_app_ids: JIntArray,
    manifest_branches: JObjectArray,
    install_dir: JString,
    fresh: jboolean,
    ca_bundle_path: JString,
    max_workers: jint,
    decompress_workers: jint,
    listener: JObject,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        call_download_complete(&mut env, &listener, "session closed");
        return;
    };
    if listener.is_null() {
        return;
    }
    let Some(runtime) = handle.connected_runtime() else {
        call_download_complete(&mut env, &listener, "not connected");
        return;
    };
    let depot_ids = int_array_to_u32_vec(&env, &depot_ids);
    let manifest_ids = long_array_to_u64_vec(&env, &manifest_ids);
    let manifest_app_ids = int_array_to_u32_vec(&env, &manifest_app_ids);
    if depot_ids.len() != manifest_ids.len()
        || depot_ids.len() != manifest_app_ids.len()
        || env.get_array_length(&manifest_branches).ok() != Some(depot_ids.len() as jint)
    {
        call_download_complete(&mut env, &listener, "mismatched depot metadata arrays");
        return;
    }
    let mut manifest_sources = std::collections::HashMap::with_capacity(depot_ids.len());
    for (index, (&depot_id, manifest_app_id)) in depot_ids.iter().zip(manifest_app_ids).enumerate() {
        let branch = env
            .get_object_array_element(&manifest_branches, index as jint)
            .ok()
            .and_then(|branch| jstring_to_string(&mut env, &JString::from(branch)));
        let Some(branch) = branch.filter(|branch| !branch.is_empty()) else {
            call_download_complete(&mut env, &listener, "invalid manifest branch");
            return;
        };
        if manifest_app_id == 0
            || manifest_sources.insert(depot_id, (manifest_app_id, branch)).is_some()
        {
            call_download_complete(&mut env, &listener, "invalid manifest source");
            return;
        }
    }
    let specs = depot_ids
        .into_iter()
        .zip(manifest_ids)
        .map(
            |(depot_id, manifest_id)| crate::depot_downloader::DepotSpec {
                depot_id,
                manifest_id,
            },
        )
        .collect::<Vec<_>>();
    let install_dir = jstring_to_string(&mut env, &install_dir).unwrap_or_default();
    if crate::depot_downloader::validate_download_inputs(&install_dir, &specs).is_err() {
        call_download_complete(&mut env, &listener, "invalid download request");
        return;
    }
    let ca_bundle_path = jstring_to_string(&mut env, &ca_bundle_path).unwrap_or_default();
    let Ok(listener) = env.new_global_ref(&listener) else {
        call_download_complete(&mut env, &listener, "listener ref failed");
        return;
    };
    let app_id = app_id.max(0) as u32;
    let fresh = fresh != JNI_FALSE;
    let max_workers = max_workers.max(1) as u32;
    let max_process_workers = decompress_workers.max(1) as u32;
    handle.download_cancel.store(false, Ordering::Relaxed);
    let download_cancel = Arc::clone(&handle.download_cancel);
    let (cdn_cell_id, cdn_prefer_dc) = handle.cdn_preference();

    thread::spawn(move || {
        let timeout = Duration::from_secs(30);
        let token_provider = cdn_auth_token_provider(&runtime, app_id, timeout);
        if download_cancel.load(Ordering::Relaxed) {
            dispatch_download_complete(
                listener,
                crate::depot_downloader::DepotDownloadResult::fail("cancelled"),
            );
            return;
        }
        let Some(servers) = request_cdn_servers(&runtime, cdn_cell_id, &cdn_prefer_dc, timeout)
        else {
            dispatch_download_complete(
                listener.clone(),
                crate::depot_downloader::DepotDownloadResult::fail(
                    "download: CDN server request failed",
                ),
            );
            return;
        };
        let config_dir = crate::depot_downloader::config_dir_path(&install_dir);
        let installed_cfg = crate::depot_config::DepotConfigStore::load(&config_dir);
        let mut resolved = Vec::with_capacity(specs.len());
        let mut denied: Vec<u32> = Vec::new();
        for spec in specs {
            if download_cancel.load(Ordering::Relaxed) {
                dispatch_download_complete(
                    listener,
                    crate::depot_downloader::DepotDownloadResult::fail("cancelled"),
                );
                return;
            }
            // Already-installed depots need no key/code; the downloader's resume-skip handles them.
            if !fresh && installed_cfg.is_installed(spec.depot_id, spec.manifest_id) {
                resolved.push(crate::depot_downloader::ResolvedDepotSpec {
                    depot_id: spec.depot_id,
                    manifest_id: spec.manifest_id,
                    depot_key: Vec::new(),
                    manifest_request_code: 0,
                });
                continue;
            }
            let (manifest_app_id, manifest_branch) = &manifest_sources[&spec.depot_id];
            // Keep the installing app for depot keys and the source app for manifest codes.
            let depot_key = match resolve_depot_key_with_retry(
                &runtime,
                app_id,
                spec.depot_id,
                timeout,
                download_cancel.as_ref(),
            ) {
                KeyResolution::Granted(key) => key,
                // Access-denied means this account is not entitled; skip that depot, keep the rest.
                KeyResolution::AccessDenied => {
                    denied.push(spec.depot_id);
                    continue;
                }
                KeyResolution::Cancelled => {
                    dispatch_download_complete(
                        listener,
                        crate::depot_downloader::DepotDownloadResult::fail("cancelled"),
                    );
                    return;
                }
                KeyResolution::Unavailable => {
                    dispatch_download_complete(
                        listener.clone(),
                        crate::depot_downloader::DepotDownloadResult::fail(format!(
                            "download: depot key unavailable for depot {}",
                            spec.depot_id
                        )),
                    );
                    return;
                }
            };
            let manifest_request_code = match resolve_manifest_code_with_retry(
                &runtime,
                *manifest_app_id,
                spec.depot_id,
                spec.manifest_id,
                manifest_branch,
                timeout,
                download_cancel.as_ref(),
            ) {
                CodeResolution::Code(code) => code,
                CodeResolution::AccessDenied => {
                    denied.push(spec.depot_id);
                    continue;
                }
                CodeResolution::Cancelled => {
                    dispatch_download_complete(
                        listener,
                        crate::depot_downloader::DepotDownloadResult::fail("cancelled"),
                    );
                    return;
                }
                CodeResolution::Unavailable => {
                    dispatch_download_complete(
                        listener.clone(),
                        crate::depot_downloader::DepotDownloadResult::fail(format!(
                            "download: manifest request code unavailable for depot {}",
                            spec.depot_id
                        )),
                    );
                    return;
                }
            };
            resolved.push(crate::depot_downloader::ResolvedDepotSpec {
                depot_id: spec.depot_id,
                manifest_id: spec.manifest_id,
                depot_key,
                manifest_request_code,
            });
        }
        write_denied_depots_marker(&config_dir, &denied);
        if resolved.is_empty() {
            dispatch_download_complete(
                listener,
                crate::depot_downloader::DepotDownloadResult::fail(if denied.is_empty() {
                    "download: no depots".to_string()
                } else {
                    "download: no entitled depots (all depot keys denied)".to_string()
                }),
            );
            return;
        }
        dispatch_resolved_depots(&listener, &resolved);
        let progress_listener = listener.clone();
        let progress = |progress: &crate::depot_downloader::DepotDownloadProgress| {
            dispatch_download_progress(&progress_listener, progress);
        };
        let progress_cb: crate::depot_downloader::DepotProgressCallback = &progress;
        // Re-resolve manifest request codes right before each depot's manifest fetch.
        let code_refresher = |depot_id: u32, manifest_id: u64| -> Option<u64> {
            let (manifest_app_id, manifest_branch) = manifest_sources.get(&depot_id)?;
            match resolve_manifest_code_with_retry(
                &runtime,
                *manifest_app_id,
                depot_id,
                manifest_id,
                manifest_branch,
                timeout,
                download_cancel.as_ref(),
            ) {
                CodeResolution::Code(code) => Some(code),
                _ => None,
            }
        };
        let code_refresher_cb: crate::depot_downloader::ManifestCodeRefresher = &code_refresher;
        // Engine-side download diagnostics (throughput lines, fallocate fallback) → logcat.
        let download_log = |msg: &str| android_log("LUDASHI_STEAM_DL", msg);
        let download_log_cb: crate::depot_writer::DepotLogCallback = &download_log;
        let result =
            crate::depot_downloader::download_resolved_depots_for_app(
                Some(app_id),
                &install_dir,
                &resolved,
                &servers,
                &ca_bundle_path,
                fresh,
                max_workers,
                max_process_workers,
                Some(download_cancel.as_ref()),
                Some(progress_cb),
                Some(code_refresher_cb),
                Some(download_log_cb),
                Some(&token_provider),
            );
        dispatch_download_complete(listener, result);
    });
}

fn dispatch_resolved_depots(
    listener: &GlobalRef,
    depots: &[crate::depot_downloader::ResolvedDepotSpec],
) {
    let Some(vm) = JVM.get() else { return; };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else { return; };
    let ids: Vec<jint> = depots.iter().map(|depot| depot.depot_id as jint).collect();
    let Ok(array) = env.new_int_array(ids.len() as jint) else {
        clear_pending_exception(&mut env);
        return;
    };
    if env.set_int_array_region(&array, 0, &ids).is_ok() {
        let object = JObject::from(array);
        let _ = env.call_method(
            listener.as_obj(),
            "onDepotsResolved",
            "([I)V",
            &[JValue::Object(&object)],
        );
    }
    clear_pending_exception(&mut env);
}

fn dispatch_download_progress(
    listener: &GlobalRef,
    progress: &crate::depot_downloader::DepotDownloadProgress,
) {
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let _ = env.call_method(
        listener.as_obj(),
        "onProgress",
        "(IJJIIZ)V",
        &[
            JValue::Int(progress.depot_id as jint),
            JValue::Long(progress.depot_done as jlong),
            JValue::Long(progress.depot_total as jlong),
            JValue::Int(progress.depots_done as jint),
            JValue::Int(progress.depots_total as jint),
            JValue::Bool(if progress.verifying { JNI_TRUE } else { JNI_FALSE }),
        ],
    );
    clear_pending_exception(&mut env);
}

/// `ClientCheckAppBetaPassword` for a password-protected beta branch. Returns JSON
/// `{"eresult":n,"betas":{"<branch>":"<hex AES-256 key>"}}` (`eresult` 0 = no reply); the key
/// decrypts `depots/<id>/encryptedmanifests/<branch>/gid` (AES-256-ECB, PKCS7) into the manifest id.
/// The password itself is never logged.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCheckAppBetaPassword(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    password: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(password) = jstring_to_string(&mut env, &password) else {
        return ptr::null_mut();
    };
    let app_id = app_id.max(0) as u32;
    let Some((header_eresult, body)) =
        request_proto_response(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_check_app_beta_password(app_id, &password, job_id)
        })
    else {
        return ptr::null_mut();
    };
    let (eresult, betas) =
        match crate::pb::cmsg_client_check_app_beta_password::CMsgClientCheckAppBetaPasswordResponse::deserialize(&body) {
            Some(response) => {
                let mut map = serde_json::Map::new();
                for beta in response.betapasswords {
                    if !beta.betaname.is_empty() {
                        map.insert(beta.betaname, json!(beta.betapassword));
                    }
                }
                (response.eresult, serde_json::Value::Object(map))
            }
            None => (header_eresult, json!({})),
        };
    android_log(
        "LUDASHI_STEAM_DL",
        &format!(
            "check beta password app={app_id}: eresult={eresult} branches={}",
            betas.as_object().map(|m| m.len()).unwrap_or(0)
        ),
    );
    let value = json!({ "eresult": eresult, "betas": betas }).to_string();
    new_string_or_null(&mut env, &value)
}

/// Metadata-only manifest fetch for one depot (no chunk data, no depot key): the manifest's
/// declared totals + a block-rounded on-disk estimate over its regular files. Returns JSON
/// `{"uncompressed":u64,"compressed":u64,"disk":u64,"files":n}` or null (not logged on, request
/// code refused, CDN failure). Blocking; call off the main thread.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeFetchManifestSizes(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    depot_id: jint,
    manifest_id: jlong,
    branch: JString,
    ca_bundle_path: JString,
) -> jstring {
    const BLOCK_BYTES: u64 = 4096;
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_id = app_id.max(0) as u32;
    let depot_id = depot_id.max(0) as u32;
    let manifest_id = manifest_id as u64;
    if app_id == 0 || depot_id == 0 || manifest_id == 0 {
        return ptr::null_mut();
    }
    let branch = jstring_to_string(&mut env, &branch).unwrap_or_else(|| "public".to_string());
    let ca_bundle_path = jstring_to_string(&mut env, &ca_bundle_path).unwrap_or_default();
    let timeout = Duration::from_secs(30);
    let (cdn_cell_id, cdn_prefer_dc) = handle.cdn_preference();
    let Some(servers) = request_cdn_servers(&runtime, cdn_cell_id, &cdn_prefer_dc, timeout) else {
        return ptr::null_mut();
    };
    let servers = crate::depot_downloader::filter_usable_cdn_servers_for_app(servers, Some(app_id));
    let cancel = AtomicBool::new(false);
    let request_code = match resolve_manifest_code_with_retry(
        &runtime, app_id, depot_id, manifest_id, &branch, timeout, &cancel,
    ) {
        CodeResolution::Code(code) => code,
        _ => return ptr::null_mut(),
    };
    let cdn = crate::cdn_client::CdnClient::new(ca_bundle_path);
    let token_provider = cdn_auth_token_provider(&runtime, app_id, timeout);
    let fetched = crate::depot_downloader::fetch_manifest_with_retry(
        &cdn,
        &servers,
        depot_id,
        manifest_id,
        request_code,
        "",
        Some(&token_provider),
        crate::cdn_client::CdnClient::default_timeout(),
    );
    if !fetched.ok() {
        android_log(
            "LUDASHI_STEAM_DL",
            &format!("manifest sizes depot={depot_id}: fetch failed ({})", fetched.error),
        );
        return ptr::null_mut();
    }
    let Some(manifest) = crate::content_manifest::ContentManifest::parse(&fetched.raw_manifest)
    else {
        return ptr::null_mut();
    };
    // Same rule as the JavaSteam resolver: symlinks and empty entries occupy no data blocks;
    // degrade to the raw uncompressed total when the file list carries no sizes.
    let mut disk = 0u64;
    for file in &manifest.files {
        if !file.linktarget.is_empty() || file.size == 0 {
            continue;
        }
        disk += file.size.div_ceil(BLOCK_BYTES) * BLOCK_BYTES;
    }
    let uncompressed = manifest.metadata.cb_disk_original;
    if disk == 0 {
        disk = uncompressed;
    }
    let value = json!({
        "uncompressed": uncompressed,
        "compressed": manifest.metadata.cb_disk_compressed,
        "disk": disk,
        "files": manifest.files.len(),
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetCdnPreference(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    cell_id: jint,
    prefer_dc: JString,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let prefer_dc = jstring_to_string(&mut env, &prefer_dc).unwrap_or_default();
    let cell_id = cell_id.max(0) as u32;
    if let Ok(mut guard) = handle.cdn_preference.lock() {
        *guard = (cell_id, prefer_dc.trim().to_ascii_lowercase());
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCancelDownload(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        handle.download_cancel.store(true, Ordering::Relaxed);
    }
}
