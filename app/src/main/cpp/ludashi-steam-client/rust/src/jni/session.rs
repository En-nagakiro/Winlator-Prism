use crate::cm_client::ClientState;
use crate::wine_bridge::WineBridgeConfig;
use jni::objects::{JClass, JObject, JString};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use serde_json::json;
use std::ptr;
use std::sync::atomic::Ordering;
use std::thread;
use std::time::Duration;

use super::handle::{
    dispatch_state_observer, drop_session_handle, ensure_auth_result_class,
    from_session_handle_mut, to_session_handle, LudashiSteamSessionHandle,
};
use super::helpers::{
    jstring_to_string, new_string_or_null, request_authed_service_body,
    request_authed_service_success,
};

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativePickCmUrl(
    mut env: JNIEnv,
    _class: JClass,
    ca_bundle_path: JString,
) -> jstring {
    let ca_bundle_path = jstring_to_string(&mut env, &ca_bundle_path).unwrap_or_default();
    let directory = crate::steam_directory::SteamDirectoryClient::new(ca_bundle_path);
    let result = directory.fetch(0, crate::steam_directory::DEFAULT_TIMEOUT);
    let directory_url = if result.ok() {
        result
            .servers
            .into_iter()
            .find_map(|server| {
                let url = server.websocket_url();
                (!url.is_empty()).then_some(url)
            })
            .unwrap_or_default()
    } else {
        String::new()
    };
    let url = if !directory_url.is_empty() {
        directory_url
    } else {
        crate::cm_server_list::hardcoded_fallback_servers()
            .into_iter()
            .find_map(|server| {
                let url = server.websocket_url();
                (!url.is_empty()).then_some(url)
            })
            .unwrap_or_default()
    };
    new_string_or_null(&mut env, &url)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCreate(
    mut env: JNIEnv,
    _class: JClass,
) -> jlong {
    let _ = ensure_auth_result_class(&mut env);
    to_session_handle(Box::new(LudashiSteamSessionHandle::new()))
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    unsafe { drop_session_handle(handle) };
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetCaBundlePath(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    path: JString,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    if let Ok(path) = env.get_string(&path) {
        handle.ca_bundle_path = path.to_string_lossy().into_owned();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetAutoPopulateLibrary(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    enabled: jboolean,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        handle.auto_populate_library = enabled != JNI_FALSE;
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetAutoPersonaOnline(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    enabled: jboolean,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let enabled = enabled != JNI_FALSE;
    handle.auto_persona_online.store(enabled, Ordering::Relaxed);
    if let Some(runtime) = handle
        .runtime
        .lock()
        .expect("session runtime poisoned")
        .as_ref()
    {
        runtime.set_auto_persona_online(enabled);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeConnect(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    url: JString,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let Some(url) = jstring_to_string(&mut env, &url) else {
        return JNI_FALSE;
    };
    if url.is_empty() {
        return JNI_FALSE;
    }
    let runtime = handle.runtime();
    if !runtime.connect(&url) {
        return JNI_FALSE;
    }
    JNI_TRUE
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeDisconnect(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        if let Some(runtime) = handle
            .runtime
            .lock()
            .expect("session runtime poisoned")
            .take()
        {
            runtime.disconnect();
        } else {
            handle.core.set_state(ClientState::Disconnected);
            dispatch_state_observer(&handle.state_observer, ClientState::Disconnected);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeLogOffAndDisconnect(
    env: JNIEnv,
    class: JClass,
    handle: jlong,
    flush_ms: jint,
) {
    if let Some(handle_ref) = unsafe { from_session_handle_mut(handle) } {
        if handle_ref.enqueue_proto(handle_ref.core.build_logoff()) {
            let flush = if flush_ms <= 0 {
                Duration::from_millis(500)
            } else {
                Duration::from_millis(flush_ms as u64)
            };
            thread::sleep(flush);
        }
    }
    Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeDisconnect(
        env, class, handle,
    );
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeIsPlayingBlocked(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    if handle.core.is_playing_blocked() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeMarkPlayingBlocked(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        handle.core.mark_playing_blocked();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeState(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jint {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ClientState::Disconnected as jint;
    };
    handle.core.state() as jint
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSteamId(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jlong {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return 0;
    };
    handle.core.steam_id() as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeFamilyGroupId(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jlong {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return 0;
    };
    handle.core.family_group_id() as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetLibrarySnapshot(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return new_string_or_null(&mut env, "{}");
    };
    new_string_or_null(&mut env, &handle.core.library().snapshot_json())
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetLibraryCache(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return new_string_or_null(&mut env, "{}");
    };
    new_string_or_null(&mut env, &handle.core.library().cache_json())
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeRestoreLibraryCache(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    cache: JString,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else { return JNI_FALSE };
    let Some(cache) = jstring_to_string(&mut env, &cache) else { return JNI_FALSE };
    if handle.core.library().restore_cache_json(&cache).is_ok() { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeStartWineBridge(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam3_port: jint,
    client_service_port: jint,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let mut config = WineBridgeConfig::default();
    if steam3_port > 0 {
        config.steam3_port = steam3_port as u16;
    }
    if client_service_port > 0 {
        config.client_svc_port = client_service_port as u16;
    }
    if handle.wine_bridge.start(config) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeStopWineBridge(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        handle.wine_bridge.stop();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeWineBridgeLastError(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return new_string_or_null(&mut env, "");
    };
    new_string_or_null(&mut env, &handle.wine_bridge.last_error())
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetStateObserver(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    observer: JObject,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let mut slot = handle
        .state_observer
        .lock()
        .expect("session state observer poisoned");
    *slot = if observer.is_null() {
        None
    } else {
        env.new_global_ref(observer).ok()
    };
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetLibraryObserver(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    observer: JObject,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let mut slot = handle
        .library_observer
        .lock()
        .expect("session library observer poisoned");
    *slot = if observer.is_null() {
        None
    } else {
        env.new_global_ref(observer).ok()
    };
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSignalAppLaunchIntent(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    client_id: jlong,
    machine_name: JString,
    ignore_pending: jboolean,
    os_type: jint,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let machine_name = jstring_to_string(&mut env, &machine_name).unwrap_or_default();
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_cloud_launch_intent_call(
                app_id.max(0) as u32,
                client_id as u64,
                machine_name,
                ignore_pending != JNI_FALSE,
                os_type,
                job_id,
            )
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) = crate::pb::ccloud::CCloudAppLaunchIntentResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "pendingOps": response.pending_operation_codes,
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSignalAppExitSyncDone(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    client_id: jlong,
    uploads_completed: jboolean,
    uploads_required: jboolean,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let Some(runtime) = handle.connected_runtime() else {
        return;
    };
    let _ = request_authed_service_success(&runtime, Duration::from_secs(5), |core, job_id| {
        core.build_cloud_exit_sync_done_call(
            app_id.max(0) as u32,
            client_id as u64,
            uploads_completed != JNI_FALSE,
            uploads_required != JNI_FALSE,
            job_id,
        )
    });
}
