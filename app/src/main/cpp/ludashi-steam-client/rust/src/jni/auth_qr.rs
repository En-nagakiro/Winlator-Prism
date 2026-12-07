use crate::auth_session::{
    auth_result_from_poll, build_poll_request, build_qr_begin_request,
    pending_qr_from_begin_response, sleep_slices, take_qr_remote_interaction, AuthSessionResult,
    QrAuthConfig,
};
use crate::cm_runtime::CMClientRuntime;
use jni::objects::{GlobalRef, JClass, JObject, JValue};
use jni::sys::jlong;
use jni::JNIEnv;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::Duration;

use super::auth::{auth_result_from_job, call_auth_result_failure, dispatch_auth_result};
use super::handle::{from_session_handle_mut, JVM};
use super::helpers::{clear_pending_exception, qr_log, request_service_method_job};

fn dispatch_qr_challenge(callback: &GlobalRef, url: &str) {
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let Ok(url) = env.new_string(url) else {
        clear_pending_exception(&mut env);
        return;
    };
    let url = JObject::from(url);
    let _ = env.call_method(
        callback.as_obj(),
        "onQrChallengeUrl",
        "(Ljava/lang/String;)V",
        &[JValue::Object(&url)],
    );
    clear_pending_exception(&mut env);
}

struct QrPollState {
    runtime: Arc<CMClientRuntime>,
    qr_callback: GlobalRef,
    result_callback: GlobalRef,
    cancel: Arc<AtomicBool>,
    client_id: u64,
    request_id: Vec<u8>,
    poll_interval_seconds: f32,
    last_challenge_url: Arc<Mutex<String>>,
}

fn start_qr_poll_loop(state: QrPollState) {
    thread::spawn(move || {
        let QrPollState {
            runtime,
            qr_callback,
            result_callback,
            cancel,
            mut client_id,
            request_id,
            poll_interval_seconds,
            last_challenge_url,
        } = state;
        let poll_interval = Duration::from_secs_f32(poll_interval_seconds.max(0.25));
        let timeout = Duration::from_secs(30);
        let mut reported_remote_interaction = false;
        qr_log(&format!(
            "poll loop start client_id={} request_id_len={} interval_s={:.2}",
            client_id,
            request_id.len(),
            poll_interval_seconds
        ));
        loop {
            for slice in sleep_slices(poll_interval, Duration::from_millis(100)) {
                if cancel.load(Ordering::Relaxed) {
                    return;
                }
                thread::sleep(slice);
            }
            if cancel.load(Ordering::Relaxed) {
                return;
            }

            let request = build_poll_request(client_id, request_id.clone()).serialize();
            let poll_job = match request_service_method_job(
                &runtime,
                "Authentication.PollAuthSessionStatus#1",
                false,
                request,
                timeout,
                Some(cancel.as_ref()),
            ) {
                Some(job) => job,
                None => {
                    if cancel.load(Ordering::Relaxed) {
                        qr_log("poll loop cancelled while waiting for status");
                        return;
                    }
                    qr_log("PollAuthSessionStatus timed out");
                    dispatch_auth_result(
                        &result_callback,
                        AuthSessionResult {
                            error_message: "PollAuthSessionStatus timed out".to_string(),
                            ..Default::default()
                        },
                    );
                    return;
                }
            };
            if poll_job.synthetic_failure || poll_job.eresult != 1 {
                qr_log(&format!(
                    "PollAuthSessionStatus failed synthetic={} eresult={} body_len={}",
                    poll_job.synthetic_failure,
                    poll_job.eresult,
                    poll_job.body.len()
                ));
                dispatch_auth_result(
                    &result_callback,
                    auth_result_from_job(&poll_job, "PollAuthSessionStatus"),
                );
                return;
            }
            let Some(resp) = crate::pb::cauthentication::PollAuthSessionStatusResponse::deserialize(
                &poll_job.body,
            ) else {
                qr_log(&format!(
                    "Poll response parse failed body_len={}",
                    poll_job.body.len()
                ));
                dispatch_auth_result(
                    &result_callback,
                    AuthSessionResult {
                        error_message: "Poll response parse failed".to_string(),
                        ..Default::default()
                    },
                );
                return;
            };
            qr_log(&format!(
                "poll response new_client_id={} remote={} refresh_len={} access_len={} account_len={} agreement_len={} challenge_len={}",
                resp.new_client_id,
                resp.had_remote_interaction,
                resp.refresh_token.len(),
                resp.access_token.len(),
                resp.account_name.len(),
                resp.agreement_session_url.len(),
                resp.new_challenge_url.len()
            ));
            if resp.new_client_id != 0 {
                client_id = resp.new_client_id;
            }
            if let Some(challenge) = {
                let mut last = last_challenge_url
                    .lock()
                    .expect("qr challenge url poisoned");
                crate::auth_session::take_qr_challenge_update(&mut last, &resp)
            } {
                dispatch_qr_challenge(&qr_callback, &challenge);
            }
            let remote_interaction =
                take_qr_remote_interaction(&mut reported_remote_interaction, &resp);
            let account_name = resp.account_name.clone();
            let agreement_session_url = resp.agreement_session_url.clone();
            if let Some(result) = auth_result_from_poll(resp, 0) {
                qr_log(&format!(
                    "dispatching final QR auth result success={} refresh_len={} account_len={} remote={}",
                    result.success,
                    result.refresh_token.len(),
                    result.account_name.len(),
                    result.had_remote_interaction
                ));
                dispatch_auth_result(&result_callback, result);
                return;
            }
            if remote_interaction {
                qr_log("dispatching intermediate remote-interaction QR auth update");
                dispatch_auth_result(
                    &result_callback,
                    AuthSessionResult {
                        account_name,
                        agreement_session_url,
                        had_remote_interaction: true,
                        ..Default::default()
                    },
                );
            }
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeStartLoginWithQr(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    qr_callback: JObject,
    result_callback: JObject,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        call_auth_result_failure(&mut env, &result_callback, 2, "session closed");
        return;
    };
    let Some(runtime) = handle.connected_runtime() else {
        call_auth_result_failure(
            &mut env,
            &result_callback,
            2,
            "Rust QR auth transport is not connected",
        );
        return;
    };
    let Ok(qr_callback) = env.new_global_ref(qr_callback) else {
        clear_pending_exception(&mut env);
        call_auth_result_failure(&mut env, &result_callback, 2, "QR callback unavailable");
        return;
    };
    let Ok(result_callback) = env.new_global_ref(result_callback) else {
        clear_pending_exception(&mut env);
        return;
    };
    let cancel = handle.begin_login_cancel();
    thread::spawn(move || {
        let timeout = Duration::from_secs(30);
        let request = build_qr_begin_request(&QrAuthConfig::default()).serialize();
        qr_log("BeginAuthSessionViaQR request queued");
        let begin_job = match request_service_method_job(
            &runtime,
            "Authentication.BeginAuthSessionViaQR#1",
            false,
            request,
            timeout,
            Some(cancel.as_ref()),
        ) {
            Some(job) => job,
            None => {
                if cancel.load(Ordering::Relaxed) {
                    qr_log("BeginAuthSessionViaQR cancelled before response");
                    return;
                }
                qr_log("BeginAuthSessionViaQR timed out");
                dispatch_auth_result(
                    &result_callback,
                    AuthSessionResult {
                        error_message: "BeginAuthSessionViaQR timed out".to_string(),
                        ..Default::default()
                    },
                );
                return;
            }
        };
        if begin_job.synthetic_failure || begin_job.eresult != 1 {
            qr_log(&format!(
                "BeginAuthSessionViaQR failed synthetic={} eresult={} body_len={}",
                begin_job.synthetic_failure,
                begin_job.eresult,
                begin_job.body.len()
            ));
            dispatch_auth_result(
                &result_callback,
                auth_result_from_job(&begin_job, "BeginAuthSessionViaQR"),
            );
            return;
        }
        let Some(resp) =
            crate::pb::cauthentication::BeginAuthSessionViaQrResponse::deserialize(&begin_job.body)
        else {
            qr_log(&format!(
                "BeginAuthSessionViaQR parse failed body_len={}",
                begin_job.body.len()
            ));
            dispatch_auth_result(
                &result_callback,
                AuthSessionResult {
                    error_message: "QR response parse failed".to_string(),
                    ..Default::default()
                },
            );
            return;
        };
        let pending = pending_qr_from_begin_response(resp);
        qr_log(&format!(
            "BeginAuthSessionViaQR response client_id={} request_id_len={} interval_s={:.2} challenge_len={}",
            pending.client_id,
            pending.request_id.len(),
            pending.poll_interval_seconds,
            pending.challenge_url.len()
        ));
        if pending.client_id == 0 || pending.request_id.is_empty() {
            qr_log("Steam rejected QR auth session");
            dispatch_auth_result(
                &result_callback,
                AuthSessionResult {
                    eresult: 5,
                    error_message: "Steam rejected the QR auth session".to_string(),
                    ..Default::default()
                },
            );
            return;
        }
        dispatch_qr_challenge(&qr_callback, &pending.challenge_url);
        start_qr_poll_loop(QrPollState {
            runtime,
            qr_callback,
            result_callback,
            cancel,
            client_id: pending.client_id,
            request_id: pending.request_id,
            poll_interval_seconds: pending.poll_interval_seconds,
            last_challenge_url: Arc::new(Mutex::new(pending.challenge_url)),
        });
    });
}
