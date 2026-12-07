use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jlong, jlongArray, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use serde_json::json;
use std::ptr;
use std::time::Duration;

use super::handle::from_session_handle_mut;
use super::helpers::{
    decode_hex, jstring_to_string, new_string_or_null, request_authed_service_body,
    request_authed_service_success, split_nonempty_lines,
};

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetCloudFileList(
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
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_cloud_app_file_changelist_call(app_id, 0, job_id)
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) = crate::pb::ccloud::CCloudGetAppFileChangelistResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "currentChangeNumber": response.current_change_number,
        "pathPrefixes": response.path_prefixes,
        "machineNames": response.machine_names,
        "files": response.files.iter().map(|file| json!({
            "fileName": file.file_name,
            "sha": crate::cdn_client::hex_encode(&file.sha_file),
            "timestamp": file.time_stamp,
            "size": file.raw_file_size,
            "persistState": file.persist_state,
            "pathPrefixIndex": file.path_prefix_index,
            "machineNameIndex": file.machine_name_index,
        })).collect::<Vec<_>>(),
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetCloudUserQuota(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jlongArray {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_cloud_user_quota_call(job_id)
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) = crate::pb::ccloud::CCloudGetUserQuotaResponse::deserialize(&body) else {
        return ptr::null_mut();
    };
    let Ok(array) = env.new_long_array(2) else {
        return ptr::null_mut();
    };
    let values = [response.total_bytes as jlong, response.used_bytes as jlong];
    if env.set_long_array_region(&array, 0, &values).is_err() {
        return ptr::null_mut();
    }
    array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetCloudDownloadInfo(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    filename: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_id = app_id.max(0) as u32;
    let Some(filename) = jstring_to_string(&mut env, &filename) else {
        return ptr::null_mut();
    };
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_cloud_file_download_info_call(app_id, filename, job_id)
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) = crate::pb::ccloud::CCloudClientFileDownloadResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    if response.url_host.is_empty() {
        return ptr::null_mut();
    }
    let value = json!({
        "fileSize": response.file_size,
        "rawFileSize": response.raw_file_size,
        "sha": crate::cdn_client::hex_encode(&response.sha_file),
        "timestamp": response.time_stamp,
        "urlHost": response.url_host,
        "urlPath": response.url_path,
        "useHttps": response.use_https,
        "encrypted": response.encrypted,
        "headers": response.request_headers.iter().map(|header| json!({
            "name": header.name,
            "value": header.value,
        })).collect::<Vec<_>>(),
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCloudBeginUploadBatch(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    files: JString,
    files_to_delete: JString,
    client_id: jlong,
    machine_name: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let app_id = app_id.max(0) as u32;
    let files = split_nonempty_lines(&jstring_to_string(&mut env, &files).unwrap_or_default());
    let files_to_delete =
        split_nonempty_lines(&jstring_to_string(&mut env, &files_to_delete).unwrap_or_default());
    // The batch's machine name shows in Steam's cloud conflict UI ("saved on <machine>"); the
    // JavaSteam path sends the same "Ludashi (<model>)" label.
    let machine_name = jstring_to_string(&mut env, &machine_name).unwrap_or_default();
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_cloud_begin_app_upload_batch_call(
                app_id,
                machine_name,
                files,
                files_to_delete,
                client_id as u64,
                job_id,
            )
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) = crate::pb::ccloud::CCloudBeginAppUploadBatchResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "batchId": response.batch_id,
        "appChangeNumber": response.app_change_number,
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCloudBeginFileUpload(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    filename: JString,
    file_size: jint,
    raw_file_size: jint,
    sha_hex: JString,
    timestamp: jlong,
    batch_id: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(filename) = jstring_to_string(&mut env, &filename) else {
        return ptr::null_mut();
    };
    let Some(sha_hex) = jstring_to_string(&mut env, &sha_hex) else {
        return ptr::null_mut();
    };
    let Some(file_sha) = decode_hex(&sha_hex) else {
        return ptr::null_mut();
    };
    let app_id = app_id.max(0) as u32;
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_cloud_begin_file_upload_call(
                app_id,
                filename,
                file_size as u32,
                raw_file_size as u32,
                file_sha,
                timestamp as u64,
                batch_id as u64,
                job_id,
            )
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) = crate::pb::ccloud::CCloudClientBeginFileUploadResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "encryptFile": response.encrypt_file,
        "blocks": response.block_requests.iter().map(|block| json!({
            "urlHost": block.url_host,
            "urlPath": block.url_path,
            "useHttps": block.use_https,
            "httpMethod": block.http_method,
            "blockOffset": block.block_offset,
            "blockLength": block.block_length,
            "mayParallelize": block.may_parallelize,
            "headers": block.request_headers.iter().map(|header| json!({
                "name": header.name,
                "value": header.value,
            })).collect::<Vec<_>>(),
        })).collect::<Vec<_>>(),
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCloudCommitFileUpload(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    transfer_succeeded: jboolean,
    app_id: jint,
    sha_hex: JString,
    filename: JString,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let Some(runtime) = handle.connected_runtime() else {
        return JNI_FALSE;
    };
    let Some(sha_hex) = jstring_to_string(&mut env, &sha_hex) else {
        return JNI_FALSE;
    };
    let Some(filename) = jstring_to_string(&mut env, &filename) else {
        return JNI_FALSE;
    };
    let Some(file_sha) = decode_hex(&sha_hex) else {
        return JNI_FALSE;
    };
    let app_id = app_id.max(0) as u32;
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_cloud_commit_file_upload_call(
                transfer_succeeded != JNI_FALSE,
                app_id,
                file_sha,
                filename,
                job_id,
            )
        })
    else {
        return JNI_FALSE;
    };
    if crate::pb::ccloud::CCloudClientCommitFileUploadResponse::deserialize(&body)
        .map(|response| response.file_committed)
        .unwrap_or(false)
    {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCloudCompleteUploadBatch(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    batch_id: jlong,
    batch_eresult: jint,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let Some(runtime) = handle.connected_runtime() else {
        return JNI_FALSE;
    };
    if request_authed_service_success(&runtime, Duration::from_secs(30), |core, job_id| {
        core.build_cloud_complete_app_upload_batch_call(
            app_id.max(0) as u32,
            batch_id as u64,
            batch_eresult as u32,
            job_id,
        )
    }) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
