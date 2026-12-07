use crate::cm_client::ClientState;
use crate::cm_runtime::CMClientRuntime;
use jni::objects::{JClass, JIntArray, JString};
use jni::sys::{jbyteArray, jint, jlong, jstring};
use jni::JNIEnv;
use serde_json::json;
use std::ptr;
use std::sync::{mpsc, Arc, Mutex};
use std::thread;
use std::time::Duration;

use super::handle::from_session_handle_mut;
use super::helpers::{
    android_log, byte_array_or_null, int_array_to_u32_vec, jstring_to_string, kvnode_to_json_value,
    new_string_or_null, parse_u32_lines, parse_u64_lines, request_proto_body,
    request_proto_response,
};

pub(super) fn request_pics_product_info(
    runtime: &Arc<CMClientRuntime>,
    packages: Vec<crate::pb::cmsg_client_pics::PicsPackageInfoReq>,
    apps: Vec<crate::pb::cmsg_client_pics::PicsAppInfoReq>,
    meta_data_only: bool,
    timeout: Duration,
) -> Option<crate::pb::cmsg_client_pics::CMsgClientPICSProductInfoResponse> {
    let body = request_proto_body(runtime, timeout, |core, job_id| {
        core.build_pics_product_info(packages, apps, meta_data_only, job_id)
    })?;
    let mut response =
        crate::pb::cmsg_client_pics::CMsgClientPICSProductInfoResponse::deserialize(&body)?;
    hydrate_http_delivered_appinfo(&mut response, timeout);
    Some(response)
}

/// Large appinfo the CM delivered over HTTP arrives as an empty `buffer` + a
/// `sha`/`http_host`; fetch it like the official client so the app isn't dropped.
fn hydrate_http_delivered_appinfo(
    response: &mut crate::pb::cmsg_client_pics::CMsgClientPICSProductInfoResponse,
    timeout: Duration,
) {
    if response.http_host.is_empty() {
        return;
    }
    let targets: Vec<(usize, u32, Vec<u8>)> = response
        .apps
        .iter()
        .enumerate()
        .filter(|(_, app)| !app.missing_token && app.buffer.is_empty() && !app.sha.is_empty())
        .map(|(index, app)| (index, app.appid, app.sha.clone()))
        .collect();
    if targets.is_empty() {
        return;
    }
    let host = response.http_host.clone();
    let cdn = crate::cdn_client::CdnClient::new("");
    let total = targets.len();
    let fetched = fetch_appinfo_buffers_parallel(&cdn, &host, targets, timeout);
    let mut hydrated = 0usize;
    for (index, buffer) in fetched {
        if let (Some(buffer), Some(app)) = (buffer, response.apps.get_mut(index)) {
            app.buffer = buffer;
            hydrated += 1;
        }
    }
    android_log(
        "LUDASHI_STEAM_PICS",
        &format!("hydrated {hydrated}/{total} HTTP-delivered appinfo buffer(s) from {host}"),
    );
}

/// Concurrent appinfo fetch (bounded pool); returns `(index, buffer?)`.
fn fetch_appinfo_buffers_parallel(
    cdn: &crate::cdn_client::CdnClient,
    host: &str,
    targets: Vec<(usize, u32, Vec<u8>)>,
    timeout: Duration,
) -> Vec<(usize, Option<Vec<u8>>)> {
    let worker_count = targets.len().clamp(1, 8);
    let queue = Mutex::new(targets.into_iter());
    let results = Mutex::new(Vec::new());
    thread::scope(|scope| {
        for _ in 0..worker_count {
            scope.spawn(|| {
                let mut conn = cdn.open_connection();
                loop {
                    let job = queue.lock().expect("appinfo fetch queue poisoned").next();
                    let Some((index, app_id, sha)) = job else {
                        break;
                    };
                    let buffer =
                        cdn.fetch_appinfo_with_connection(&mut conn, host, app_id, &sha, timeout);
                    results
                        .lock()
                        .expect("appinfo fetch results poisoned")
                        .push((index, buffer));
                }
            });
        }
    });
    results.into_inner().expect("appinfo fetch results poisoned")
}

pub(super) fn request_app_ownership_ticket(
    runtime: &Arc<CMClientRuntime>,
    app_id: u32,
    timeout: Duration,
) -> Option<crate::pb::cmsg_client_get_app_ownership_ticket::CMsgClientGetAppOwnershipTicketResponse>
{
    let body = request_proto_body(runtime, timeout, |core, job_id| {
        core.build_get_app_ownership_ticket(app_id, job_id)
    })?;
    let response =
        crate::pb::cmsg_client_get_app_ownership_ticket::CMsgClientGetAppOwnershipTicketResponse::deserialize(&body)?;
    if response.eresult == 1 && !response.ticket.is_empty() {
        runtime
            .core()
            .tickets()
            .store(app_id, response.eresult, response.ticket.clone());
    }
    Some(response)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetAppOwnershipTicket(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
) -> jbyteArray {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(ticket) = handle.core.tickets().get(app_id as u32) else {
        return ptr::null_mut();
    };
    if ticket.eresult != 1 || ticket.ticket.is_empty() {
        return ptr::null_mut();
    }
    byte_array_or_null(&env, &ticket.ticket)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetLicenseList(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let licenses = handle.core.license_list();
    let value = json!(licenses
        .iter()
        .map(|license| json!({
            "packageId": license.package_id,
            "changeNumber": license.change_number,
            "timeCreated": license.time_created,
            "timeNextProcess": license.time_next_process,
            "minuteLimit": license.minute_limit,
            "minutesUsed": license.minutes_used,
            "paymentMethod": license.payment_method,
            "flags": license.flags,
            "purchaseCountryCode": license.purchase_country_code,
            "licenseType": license.license_type,
            "territoryCode": license.territory_code,
            "accessToken": license.access_token as i64,
            "ownerId": license.owner_id,
            "masterPackageId": license.master_package_id,
        }))
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeRequestEncryptedAppTicket(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
) -> jbyteArray {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    if app_id <= 0 || handle.core.state() != ClientState::LoggedOn {
        return ptr::null_mut();
    }
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };

    let app_id = app_id as u32;
    let job_id = runtime.next_job_id();
    let Some(message) = runtime
        .core()
        .build_request_encrypted_app_ticket(app_id, job_id)
    else {
        return ptr::null_mut();
    };

    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let ticket = if job.synthetic_failure {
                Vec::new()
            } else {
                crate::pb::cmsg_client_request_encrypted_app_ticket::CMsgClientRequestEncryptedAppTicketResponse::deserialize(&job.body)
                    .map(|response| response.encrypted_app_ticket)
                    .unwrap_or_default()
            };
            let _ = tx.send(ticket);
        },
        Some(Duration::from_secs(30)),
    );
    if !runtime.core().enqueue_wire(message.wire) {
        return ptr::null_mut();
    }
    runtime.flush_outbound();

    let Ok(ticket) = rx.recv_timeout(Duration::from_secs(30)) else {
        return ptr::null_mut();
    };
    if ticket.is_empty() {
        return ptr::null_mut();
    }
    byte_array_or_null(&env, &ticket)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetPicsChangesSince(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    since_change_number: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(body) = request_proto_body(&runtime, Duration::from_secs(30), |core, job_id| {
        core.build_pics_changes_since(since_change_number as u32, job_id)
    }) else {
        return ptr::null_mut();
    };
    let Some(response) =
        crate::pb::cmsg_client_pics::CMsgClientPICSChangesSinceResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "currentChangeNumber": response.current_change_number,
        "forceFullUpdate": response.force_full_update,
        "apps": response.app_changes.iter().map(|app| json!({
            "appid": app.appid,
            "changeNumber": app.change_number,
            "needsToken": app.needs_token,
        })).collect::<Vec<_>>(),
        "packages": response.package_changes.iter().map(|package| json!({
            "packageid": package.packageid,
            "changeNumber": package.change_number,
            "needsToken": package.needs_token,
        })).collect::<Vec<_>>(),
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetPicsAppInfo(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    access_token: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_id = app_id.max(0) as u32;
    let app = crate::pb::cmsg_client_pics::PicsAppInfoReq {
        appid: app_id,
        access_token: access_token as u64,
        only_public_obsolete: false,
    };
    let Some(response) = request_pics_product_info(
        &runtime,
        Vec::new(),
        vec![app],
        false,
        Duration::from_secs(30),
    ) else {
        return ptr::null_mut();
    };
    for app in response.apps {
        if app.appid != app_id || app.buffer.is_empty() {
            continue;
        }
        let Some(root) = crate::vdf::parse_auto(&app.buffer) else {
            return ptr::null_mut();
        };
        let appinfo = if root.name.eq_ignore_ascii_case("appinfo") {
            &root
        } else {
            root.child("appinfo").unwrap_or(&root)
        };
        let value = json!({
            "changeNumber": app.change_number,
            "appinfo": kvnode_to_json_value(appinfo),
        })
        .to_string();
        return new_string_or_null(&mut env, &value);
    }
    ptr::null_mut()
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetPicsAccessTokens(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_ids: JString,
    package_ids: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_ids = parse_u32_lines(&jstring_to_string(&mut env, &app_ids).unwrap_or_default());
    let package_ids =
        parse_u32_lines(&jstring_to_string(&mut env, &package_ids).unwrap_or_default());
    let Some(body) = request_proto_body(&runtime, Duration::from_secs(30), |core, job_id| {
        core.build_pics_access_tokens(package_ids, app_ids, job_id)
    }) else {
        return ptr::null_mut();
    };
    let Some(response) =
        crate::pb::cmsg_client_pics::CMsgClientPICSAccessTokenResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let app_tokens = response
        .app_access_tokens
        .iter()
        .map(|token| {
            (
                token.appid.to_string(),
                json!(token.access_token.to_string()),
            )
        })
        .collect::<serde_json::Map<_, _>>();
    let package_tokens = response
        .package_access_tokens
        .iter()
        .map(|token| {
            (
                token.packageid.to_string(),
                json!(token.access_token.to_string()),
            )
        })
        .collect::<serde_json::Map<_, _>>();
    let value = json!({
        "appTokens": app_tokens,
        "packageTokens": package_tokens,
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetPicsAppProductInfo(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_ids: JString,
    tokens: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_ids = parse_u32_lines(&jstring_to_string(&mut env, &app_ids).unwrap_or_default());
    let tokens = parse_u64_lines(&jstring_to_string(&mut env, &tokens).unwrap_or_default());
    let apps = app_ids
        .into_iter()
        .enumerate()
        .map(
            |(index, appid)| crate::pb::cmsg_client_pics::PicsAppInfoReq {
                appid,
                access_token: tokens.get(index).copied().unwrap_or_default(),
                only_public_obsolete: false,
            },
        )
        .collect::<Vec<_>>();
    let Some(response) =
        request_pics_product_info(&runtime, Vec::new(), apps, false, Duration::from_secs(30))
    else {
        return ptr::null_mut();
    };
    handle.core.library().ingest_app_pics_response(&response);
    let mut apps = Vec::new();
    for id in &response.unknown_appids { apps.push(json!({"appid": id, "unknown": true})); }
    for app in response.apps {
        if app.buffer.is_empty() {
            continue;
        }
        let Some(root) = crate::vdf::parse_auto(&app.buffer) else {
            continue;
        };
        let appinfo = if root.name.eq_ignore_ascii_case("appinfo") {
            &root
        } else {
            root.child("appinfo").unwrap_or(&root)
        };
        apps.push(json!({
            "appid": app.appid,
            "changeNumber": app.change_number,
            "appinfo": kvnode_to_json_value(appinfo),
        }));
    }
    new_string_or_null(&mut env, &json!(apps).to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetPicsPackageInfo(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    package_ids: JString,
    tokens: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let package_ids =
        parse_u32_lines(&jstring_to_string(&mut env, &package_ids).unwrap_or_default());
    let tokens = parse_u64_lines(&jstring_to_string(&mut env, &tokens).unwrap_or_default());
    let packages = package_ids
        .into_iter()
        .enumerate()
        .map(
            |(index, packageid)| crate::pb::cmsg_client_pics::PicsPackageInfoReq {
                packageid,
                access_token: tokens.get(index).copied().unwrap_or_default(),
            },
        )
        .collect::<Vec<_>>();
    let Some(response) = request_pics_product_info(
        &runtime,
        packages,
        Vec::new(),
        false,
        Duration::from_secs(30),
    ) else {
        return ptr::null_mut();
    };
    handle.core.library().ingest_package_pics_response(&response);
    let mut packages = Vec::new();
    for id in &response.unknown_packageids { packages.push(json!({"packageid": id, "unknown": true})); }
    for package in response.packages {
        if package.buffer.is_empty() {
            continue;
        }
        let Some((_package_id, root)) = crate::vdf::parse_binary_package(&package.buffer) else {
            continue;
        };
        let appids = root
            .child("appids")
            .map(|node| {
                node.children
                    .iter()
                    .map(|child| child.as_uint(0))
                    .collect::<Vec<_>>()
            })
            .unwrap_or_default();
        let depotids = root
            .child("depotids")
            .map(|node| {
                node.children
                    .iter()
                    .map(|child| child.as_uint(0))
                    .collect::<Vec<_>>()
            })
            .unwrap_or_default();
        packages.push(json!({
            "packageid": package.packageid,
            "changeNumber": package.change_number,
            "appids": appids,
            "depotids": depotids,
        }));
    }
    new_string_or_null(&mut env, &json!(packages).to_string())
}

/// How long to wait for the CM's post-grant `CMsgClientLicenseList` push before reporting that
/// the new package is not visible yet. Steam pushes it unprompted within a second or so; there is
/// no client-initiated "re-send my licenses" request to fall back on.
const FREE_LICENSE_LIST_SETTLE_TIMEOUT: Duration = Duration::from_secs(8);

fn await_license_visibility(
    runtime: &Arc<CMClientRuntime>,
    package_ids: &[u32],
    timeout: Duration,
) -> bool {
    if package_ids.is_empty() {
        return false;
    }
    let deadline = std::time::Instant::now() + timeout;
    loop {
        let licenses = runtime.core().license_list();
        let all_present = package_ids.iter().all(|package_id| {
            licenses
                .iter()
                .any(|license| license.package_id == *package_id)
        });
        if all_present {
            return true;
        }
        if std::time::Instant::now() >= deadline {
            return false;
        }
        thread::sleep(Duration::from_millis(150));
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeRequestFreeLicense(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_ids: JIntArray,
) -> jstring {
    use crate::pb::cmsg_client_request_free_license::{
        CMsgClientRequestFreeLicenseResponse, FREE_LICENSE_DEFAULT_ERESULT,
    };

    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_ids = int_array_to_u32_vec(&env, &app_ids);

    // Defaults describe a NON-grant: eresult starts at the protobuf's own default of 2 (Fail),
    // so every early exit below reports failure rather than an empty success.
    let mut status = "invalid_request";
    let mut eresult = FREE_LICENSE_DEFAULT_ERESULT;
    let mut header_eresult = 0i32;
    let mut granted = false;
    let mut granted_packages: Vec<u32> = Vec::new();
    let mut granted_apps: Vec<u32> = Vec::new();
    let mut library_updated = false;

    if !app_ids.is_empty() {
        match request_proto_response(&runtime, Duration::from_secs(20), |core, job_id| {
            core.build_request_free_license(&app_ids, job_id)
        }) {
            // Nothing came back: session dropped or the CM never answered. NOT a refusal.
            None => status = "no_response",
            Some((header, body)) => {
                header_eresult = header;
                match CMsgClientRequestFreeLicenseResponse::deserialize(&body) {
                    None => status = "bad_response",
                    Some(response) => {
                        eresult = response.eresult;
                        granted = response.is_granted();
                        granted_packages = response.granted_packageids;
                        granted_apps = response.granted_appids;
                        // Only wait on the license list when Steam actually granted something.
                        library_updated = granted
                            && await_license_visibility(
                                &runtime,
                                &granted_packages,
                                FREE_LICENSE_LIST_SETTLE_TIMEOUT,
                            );
                        status = if granted { "granted" } else { "denied" };
                    }
                }
            }
        }
    }

    android_log(
        "LUDASHI_STEAM_LICENSE",
        &format!(
            "free license apps={app_ids:?} status={status} eresult={eresult} \
             packages={granted_packages:?} apps={granted_apps:?} library_updated={library_updated}"
        ),
    );

    let value = json!({
        "status": status,
        "granted": granted,
        "eresult": eresult,
        "headerEresult": header_eresult,
        "requestedAppIds": app_ids,
        "grantedPackageIds": granted_packages,
        "grantedAppIds": granted_apps,
        "libraryUpdated": library_updated,
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}
