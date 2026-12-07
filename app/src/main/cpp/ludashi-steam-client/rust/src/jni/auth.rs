use crate::auth_session::{
    apply_account_name_fallback, auth_result_from_poll, build_credentials_begin_request,
    build_guard_code_request, build_password_rsa_request, build_poll_request,
    choose_guard_confirmation, pending_credentials_from_begin_response, sleep_slices,
    AuthSessionResult, CredentialsAuthConfig,
};
use crate::cm_client::ClientState;
use jni::objects::{GlobalRef, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::ptr;
use std::sync::atomic::Ordering;
use std::sync::mpsc;
use std::thread;
use std::time::Duration;

use super::handle::{
    auth_result_jclass, ensure_auth_result_class, from_session_handle_mut, AUTH_RESULT_CLASS, JVM,
};
use super::helpers::{
    android_log, clear_pending_exception, jstring_to_string, new_string_or_null, qr_log,
    request_service_method_job,
};

/// Steam Guard code re-prompts before the credentials sign-in gives up.
const GUARD_CODE_MAX_ATTEMPTS: u32 = 5;

pub(super) fn call_auth_result_failure(env: &mut JNIEnv, callback: &JObject, code: jint, message: &str) {
    if callback.is_null() {
        return;
    }
    let Some(auth_result_class) = ensure_auth_result_class(env) else {
        return;
    };
    let Ok(error) = env.new_string(message) else {
        clear_pending_exception(env);
        return;
    };
    let Ok(empty) = env.new_string("") else {
        clear_pending_exception(env);
        return;
    };
    let error_obj = JObject::from(error);
    let empty_obj = JObject::from(empty);
    let auth_result_class = auth_result_jclass(auth_result_class);
    let Ok(result) = env.new_object(
        auth_result_class,
        "(ZILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JZLjava/lang/String;)V",
        &[
            JValue::Bool(JNI_FALSE),
            JValue::Int(code),
            JValue::Object(&error_obj),
            JValue::Object(&empty_obj),
            JValue::Object(&empty_obj),
            JValue::Object(&empty_obj),
            JValue::Object(&empty_obj),
            JValue::Long(0),
            JValue::Bool(JNI_FALSE),
            JValue::Object(&empty_obj),
        ],
    ) else {
        clear_pending_exception(env);
        return;
    };
    let _ = env.call_method(
        callback,
        "onAuthResult",
        "(Lcom/winlator/cmod/feature/stores/steam/ludashisteam/LudashiAuthResult;)V",
        &[JValue::Object(&result)],
    );
    clear_pending_exception(env);
}

pub(super) fn dispatch_auth_result(callback: &GlobalRef, result: AuthSessionResult) {
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    call_auth_result(&mut env, callback.as_obj(), &result);
}

fn call_auth_result(env: &mut JNIEnv, callback: &JObject, result: &AuthSessionResult) {
    if callback.is_null() {
        return;
    }
    let Some(auth_result_class) = AUTH_RESULT_CLASS.get() else {
        qr_log("auth result class missing; dropping auth callback");
        return;
    };
    let Ok(error_message) = env.new_string(&result.error_message) else {
        clear_pending_exception(env);
        return;
    };
    let Ok(account_name) = env.new_string(&result.account_name) else {
        clear_pending_exception(env);
        return;
    };
    let Ok(refresh_token) = env.new_string(&result.refresh_token) else {
        clear_pending_exception(env);
        return;
    };
    let Ok(access_token) = env.new_string(&result.access_token) else {
        clear_pending_exception(env);
        return;
    };
    let Ok(new_guard_data) = env.new_string(&result.new_guard_data) else {
        clear_pending_exception(env);
        return;
    };
    let Ok(agreement_session_url) = env.new_string(&result.agreement_session_url) else {
        clear_pending_exception(env);
        return;
    };
    let error_message = JObject::from(error_message);
    let account_name = JObject::from(account_name);
    let refresh_token = JObject::from(refresh_token);
    let access_token = JObject::from(access_token);
    let new_guard_data = JObject::from(new_guard_data);
    let agreement_session_url = JObject::from(agreement_session_url);
    let auth_result_class = auth_result_jclass(auth_result_class);
    let Ok(auth_result) = env.new_object(
        auth_result_class,
        "(ZILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JZLjava/lang/String;)V",
        &[
            JValue::Bool(if result.success { JNI_TRUE } else { JNI_FALSE }),
            JValue::Int(result.eresult),
            JValue::Object(&error_message),
            JValue::Object(&account_name),
            JValue::Object(&refresh_token),
            JValue::Object(&access_token),
            JValue::Object(&new_guard_data),
            JValue::Long(result.steamid as jlong),
            JValue::Bool(if result.had_remote_interaction {
                JNI_TRUE
            } else {
                JNI_FALSE
            }),
            JValue::Object(&agreement_session_url),
        ],
    ) else {
        clear_pending_exception(env);
        return;
    };
    let _ = env.call_method(
        callback,
        "onAuthResult",
        "(Lcom/winlator/cmod/feature/stores/steam/ludashisteam/LudashiAuthResult;)V",
        &[JValue::Object(&auth_result)],
    );
    clear_pending_exception(env);
}

fn authenticator_accept_device_confirmation(authenticator: &GlobalRef) -> bool {
    let Some(vm) = JVM.get() else {
        return false;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return false;
    };
    let Ok(future) = env.call_method(
        authenticator.as_obj(),
        "acceptDeviceConfirmation",
        "()Ljava/util/concurrent/CompletableFuture;",
        &[],
    ) else {
        clear_pending_exception(&mut env);
        return false;
    };
    let Ok(future) = future.l() else {
        clear_pending_exception(&mut env);
        return false;
    };
    if future.is_null() {
        return false;
    }
    let Ok(result) = env.call_method(&future, "get", "()Ljava/lang/Object;", &[]) else {
        clear_pending_exception(&mut env);
        return false;
    };
    let Ok(result) = result.l() else {
        clear_pending_exception(&mut env);
        return false;
    };
    if result.is_null() {
        return false;
    }
    let Ok(value) = env.call_method(&result, "booleanValue", "()Z", &[]) else {
        clear_pending_exception(&mut env);
        return false;
    };
    value.z().unwrap_or(false)
}

fn future_string_from_method(
    env: &mut JNIEnv,
    target: &JObject,
    method: &str,
    signature: &str,
    args: &[JValue],
) -> Option<String> {
    let future = env
        .call_method(target, method, signature, args)
        .ok()?
        .l()
        .ok()?;
    if future.is_null() {
        return None;
    }
    let result = env
        .call_method(&future, "get", "()Ljava/lang/Object;", &[])
        .ok()?
        .l()
        .ok()?;
    if result.is_null() {
        return None;
    }
    let result = JString::from(result);
    jstring_to_string(env, &result)
}

fn authenticator_get_device_code(
    authenticator: &GlobalRef,
    previous_code_was_incorrect: bool,
) -> Option<String> {
    let vm = JVM.get()?;
    let mut env = vm.attach_current_thread_as_daemon().ok()?;
    let value = future_string_from_method(
        &mut env,
        authenticator.as_obj(),
        "getDeviceCode",
        "(Z)Ljava/util/concurrent/CompletableFuture;",
        &[JValue::Bool(if previous_code_was_incorrect {
            JNI_TRUE
        } else {
            JNI_FALSE
        })],
    );
    clear_pending_exception(&mut env);
    value
}

fn authenticator_get_email_code(
    authenticator: &GlobalRef,
    email: &str,
    previous_code_was_incorrect: bool,
) -> Option<String> {
    let vm = JVM.get()?;
    let mut env = vm.attach_current_thread_as_daemon().ok()?;
    let email = env.new_string(email).ok()?;
    let email_obj = JObject::from(email);
    let value = future_string_from_method(
        &mut env,
        authenticator.as_obj(),
        "getEmailCode",
        "(Ljava/lang/String;Z)Ljava/util/concurrent/CompletableFuture;",
        &[
            JValue::Object(&email_obj),
            JValue::Bool(if previous_code_was_incorrect {
                JNI_TRUE
            } else {
                JNI_FALSE
            }),
        ],
    );
    clear_pending_exception(&mut env);
    value
}

pub(super) fn auth_result_from_job(job: &crate::job_manager::JobResult, fallback_label: &str) -> AuthSessionResult {
    let message = if !job.error_message.is_empty() {
        format!("{fallback_label}: {}", job.error_message)
    } else if job.synthetic_failure {
        format!("{fallback_label} timed out")
    } else {
        format!("{fallback_label} failed (eresult={})", job.eresult)
    };
    AuthSessionResult {
        eresult: job.eresult,
        error_message: message,
        ..Default::default()
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeRenewRefreshToken(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    current_token: JString,
    steam_id64: jlong,
    timeout_ms: jint,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    if handle.core.state() != ClientState::LoggedOn {
        return ptr::null_mut();
    }
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(current_token) = jstring_to_string(&mut env, &current_token) else {
        return ptr::null_mut();
    };
    if current_token.is_empty() || steam_id64 == 0 {
        return ptr::null_mut();
    }

    let request = crate::pb::cauthentication::AccessTokenGenerateForAppRequest {
        refresh_token: current_token,
        steamid: steam_id64 as u64,
        renewal_type: crate::pb::cauthentication::EAuthTokenRenewalType::Allow,
    }
    .serialize();
    let job_id = runtime.next_job_id();
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let token = if !job.synthetic_failure && job.eresult == 1 {
                crate::pb::cauthentication::AccessTokenGenerateForAppResponse::deserialize(
                    &job.body,
                )
                .map(|resp| resp.refresh_token)
                .unwrap_or_default()
            } else {
                String::new()
            };
            let _ = tx.send(token);
        },
        Some(Duration::from_millis(timeout_ms.max(1) as u64)),
    );
    let wire = runtime.core().build_service_method_call(
        "Authentication.GenerateAccessTokenForApp#1",
        true,
        job_id,
        &request,
    );
    if !runtime.core().enqueue_wire(wire) {
        return ptr::null_mut();
    }
    runtime.flush_outbound();

    let wait = Duration::from_millis(timeout_ms.max(0) as u64);
    let Ok(token) = rx.recv_timeout(wait) else {
        return ptr::null_mut();
    };
    if token.is_empty() {
        return ptr::null_mut();
    }
    new_string_or_null(&mut env, &token)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeStartLoginWithCredentials(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    username: JString,
    password: JString,
    persistent_session: jboolean,
    authenticator: JObject,
    callback: JObject,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        call_auth_result_failure(&mut env, &callback, 2, "session closed");
        return;
    };
    let Some(runtime) = handle.connected_runtime() else {
        call_auth_result_failure(&mut env, &callback, 2, "not connected");
        return;
    };
    let Some(username) = jstring_to_string(&mut env, &username) else {
        call_auth_result_failure(&mut env, &callback, 2, "missing username");
        return;
    };
    let Some(password) = jstring_to_string(&mut env, &password) else {
        call_auth_result_failure(&mut env, &callback, 2, "missing password");
        return;
    };
    let Ok(callback) = env.new_global_ref(callback) else {
        clear_pending_exception(&mut env);
        return;
    };
    let authenticator = if authenticator.is_null() {
        None
    } else {
        env.new_global_ref(authenticator).ok()
    };
    let cancel = handle.begin_login_cancel();
    thread::spawn(move || {
        let timeout = Duration::from_secs(30);
        let mut config = CredentialsAuthConfig {
            username,
            password,
            persistent_session: persistent_session != JNI_FALSE,
            ..Default::default()
        };
        let key_job = match request_service_method_job(
            &runtime,
            "Authentication.GetPasswordRSAPublicKey#1",
            false,
            build_password_rsa_request(&config).serialize(),
            timeout,
            Some(cancel.as_ref()),
        ) {
            Some(job) => job,
            None => {
                if cancel.load(Ordering::Relaxed) {
                    return;
                }
                dispatch_auth_result(
                    &callback,
                    AuthSessionResult {
                        error_message: "GetPasswordRSAPublicKey timed out".to_string(),
                        ..Default::default()
                    },
                );
                return;
            }
        };
        if key_job.synthetic_failure || key_job.eresult != 1 {
            dispatch_auth_result(
                &callback,
                auth_result_from_job(&key_job, "GetPasswordRSAPublicKey"),
            );
            return;
        }
        let Some(key) = crate::pb::cauthentication::GetPasswordRsaPublicKeyResponse::deserialize(
            &key_job.body,
        ) else {
            dispatch_auth_result(
                &callback,
                AuthSessionResult {
                    error_message: "GetPasswordRSAPublicKey parse failed".to_string(),
                    ..Default::default()
                },
            );
            return;
        };
        let begin_request = match build_credentials_begin_request(&mut config, &key) {
            Ok(request) => request,
            Err(result) => {
                dispatch_auth_result(&callback, result);
                return;
            }
        };
        let begin_job = match request_service_method_job(
            &runtime,
            "Authentication.BeginAuthSessionViaCredentials#1",
            false,
            begin_request.serialize(),
            timeout,
            Some(cancel.as_ref()),
        ) {
            Some(job) => job,
            None => {
                if cancel.load(Ordering::Relaxed) {
                    return;
                }
                dispatch_auth_result(
                    &callback,
                    AuthSessionResult {
                        error_message: "BeginAuthSessionViaCredentials timed out".to_string(),
                        ..Default::default()
                    },
                );
                return;
            }
        };
        if begin_job.synthetic_failure || begin_job.eresult != 1 {
            dispatch_auth_result(
                &callback,
                auth_result_from_job(&begin_job, "BeginAuthSessionViaCredentials"),
            );
            return;
        }
        let Some(begin_response) =
            crate::pb::cauthentication::BeginAuthSessionViaCredentialsResponse::deserialize(
                &begin_job.body,
            )
        else {
            dispatch_auth_result(
                &callback,
                AuthSessionResult {
                    error_message: "BeginAuthSessionViaCredentials parse failed".to_string(),
                    ..Default::default()
                },
            );
            return;
        };
        let pending = match pending_credentials_from_begin_response(begin_response) {
            Ok(pending) => pending,
            Err(result) => {
                dispatch_auth_result(&callback, result);
                return;
            }
        };
        let chosen_guard = choose_guard_confirmation(&pending.allowed_confirmations);
        match chosen_guard {
            crate::pb::cauthentication::EAuthSessionGuardType::DeviceConfirmation => {
                if let Some(authenticator) = authenticator.as_ref() {
                    // Mirrors C++: the boolean is informational. The phone tap is
                    // observed through the poll loop regardless of whether the UI
                    // dismissed the prompt.
                    let _ = authenticator_accept_device_confirmation(authenticator);
                }
            }
            crate::pb::cauthentication::EAuthSessionGuardType::DeviceCode
            | crate::pb::cauthentication::EAuthSessionGuardType::EmailCode => {
                let is_email = chosen_guard
                    == crate::pb::cauthentication::EAuthSessionGuardType::EmailCode;
                let Some(authenticator) = authenticator.as_ref() else {
                    dispatch_auth_result(
                        &callback,
                        AuthSessionResult {
                            error_message: if is_email {
                                "Steam Guard email code required".to_string()
                            } else {
                                "Steam Guard device code required".to_string()
                            },
                            ..Default::default()
                        },
                    );
                    return;
                };
                let email = pending
                    .allowed_confirmations
                    .iter()
                    .find(|confirmation| confirmation.confirmation_type == chosen_guard)
                    .map(|confirmation| confirmation.associated_message.clone())
                    .unwrap_or_default();
                // Like the desktop client / JavaSteam's IAuthenticator contract: a code Steam
                // rejects (88 TwoFactorCodeMismatch, 65 InvalidLoginAuthCode) re-prompts the user
                // with `previousCodeWasIncorrect = true` instead of failing the whole sign-in.
                let mut previous_incorrect = false;
                let mut attempts = 0u32;
                loop {
                    attempts += 1;
                    let code = if is_email {
                        authenticator_get_email_code(authenticator, &email, previous_incorrect)
                    } else {
                        authenticator_get_device_code(authenticator, previous_incorrect)
                    };
                    let Some(code) = code else {
                        if cancel.load(Ordering::Relaxed) {
                            return;
                        }
                        dispatch_auth_result(
                            &callback,
                            AuthSessionResult {
                                error_message: if is_email {
                                    "Steam Guard email code was not provided".to_string()
                                } else {
                                    "Steam Guard device code was not provided".to_string()
                                },
                                ..Default::default()
                            },
                        );
                        return;
                    };
                    let update = build_guard_code_request(
                        pending.client_id,
                        pending.steamid,
                        chosen_guard,
                        code,
                    );
                    let update_job = match request_service_method_job(
                        &runtime,
                        "Authentication.UpdateAuthSessionWithSteamGuardCode#1",
                        false,
                        update.serialize(),
                        timeout,
                        Some(cancel.as_ref()),
                    ) {
                        Some(job) => job,
                        None => {
                            if cancel.load(Ordering::Relaxed) {
                                return;
                            }
                            dispatch_auth_result(
                                &callback,
                                AuthSessionResult {
                                    error_message: "UpdateAuthSessionWithSteamGuardCode timed out"
                                        .to_string(),
                                    ..Default::default()
                                },
                            );
                            return;
                        }
                    };
                    // C++ accepts eresult 1 (OK) or 29 (DuplicateRequest — same code
                    // resubmitted) as a non-fatal "proceed to poll".
                    if crate::auth_session::guard_update_succeeded(&update_job) {
                        break;
                    }
                    if !update_job.synthetic_failure
                        && matches!(update_job.eresult, 65 | 88)
                        && attempts < GUARD_CODE_MAX_ATTEMPTS
                    {
                        android_log(
                            "LUDASHI_STEAM_AUTH",
                            &format!(
                                "steam guard code rejected (eresult={}) — re-prompting (attempt {})",
                                update_job.eresult, attempts
                            ),
                        );
                        previous_incorrect = true;
                        continue;
                    }
                    dispatch_auth_result(
                        &callback,
                        auth_result_from_job(&update_job, "UpdateAuthSessionWithSteamGuardCode"),
                    );
                    return;
                }
            }
            _ => {}
        }

        let poll_interval = Duration::from_secs_f32(pending.poll_interval_seconds.max(0.25));
        let mut client_id = pending.client_id;
        let fallback_account_name = config.username.clone();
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
            let poll_job = match request_service_method_job(
                &runtime,
                "Authentication.PollAuthSessionStatus#1",
                false,
                build_poll_request(client_id, pending.request_id.clone()).serialize(),
                timeout,
                Some(cancel.as_ref()),
            ) {
                Some(job) => job,
                None => {
                    if cancel.load(Ordering::Relaxed) {
                        return;
                    }
                    dispatch_auth_result(
                        &callback,
                        AuthSessionResult {
                            error_message: "PollAuthSessionStatus timed out".to_string(),
                            ..Default::default()
                        },
                    );
                    return;
                }
            };
            if poll_job.synthetic_failure || poll_job.eresult != 1 {
                dispatch_auth_result(
                    &callback,
                    auth_result_from_job(&poll_job, "PollAuthSessionStatus"),
                );
                return;
            }
            let Some(resp) = crate::pb::cauthentication::PollAuthSessionStatusResponse::deserialize(
                &poll_job.body,
            ) else {
                dispatch_auth_result(
                    &callback,
                    AuthSessionResult {
                        error_message: "Poll response parse failed".to_string(),
                        ..Default::default()
                    },
                );
                return;
            };
            if resp.new_client_id != 0 {
                client_id = resp.new_client_id;
            }
            if let Some(mut result) = auth_result_from_poll(resp, pending.steamid) {
                apply_account_name_fallback(&mut result, &fallback_account_name);
                dispatch_auth_result(&callback, result);
                return;
            }
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCancelLogin(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        handle.cancel_login();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeLogonWithRefreshToken(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    refresh_token: JString,
    account_name: JString,
    steam_id: jlong,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let Some(refresh_token) = jstring_to_string(&mut env, &refresh_token) else {
        return JNI_FALSE;
    };
    if refresh_token.is_empty() {
        return JNI_FALSE;
    }
    let account_name = jstring_to_string(&mut env, &account_name).unwrap_or_default();
    if handle.enqueue_proto(handle.core.build_logon_with_refresh_token(
        refresh_token,
        account_name,
        steam_id as u64,
    )) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
