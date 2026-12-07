use jni::objects::{JByteArray, JClass, JLongArray, JString};
use jni::sys::{jboolean, jint, jlong, jlongArray, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use serde_json::json;
use std::ptr;
use std::time::Duration;

use super::handle::from_session_handle_mut;
use super::helpers::{
    android_log, jstring_to_string, new_string_or_null, request_authed_service_body,
    request_authed_service_success, request_proto_body,
};

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetFriendsList(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jlongArray {
    let friends = match unsafe { from_session_handle_mut(handle) } {
        Some(handle) => handle
            .core
            .friends_list()
            .into_iter()
            .map(|sid| sid as jlong)
            .collect::<Vec<_>>(),
        None => Vec::new(),
    };
    let Ok(array) = env.new_long_array(friends.len() as i32) else {
        return ptr::null_mut();
    };
    if !friends.is_empty() && env.set_long_array_region(&array, 0, &friends).is_err() {
        return ptr::null_mut();
    }
    array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetFriendPersonas(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return new_string_or_null(&mut env, "[]");
    };
    let value = json!(handle
        .core
        .friend_personas()
        .iter()
        .map(|persona| json!({
            "sid": persona.sid as i64,
            "name": persona.player_name,
            "state": persona.persona_state,
            "app": persona.game_played_app_id,
            "avatarHash": crate::cdn_client::hex_encode(&persona.avatar_hash),
            "gameName": persona.game_name,
            "gameId": persona.gameid as i64,
            "connect": persona
                .rich_presence
                .iter()
                .find(|(k, _)| k == "connect")
                .map(|(_, v)| v.as_str())
                .unwrap_or(""),
            "rp": persona
                .rich_presence
                .iter()
                .map(|(k, v)| (k.clone(), serde_json::Value::String(v.clone())))
                .collect::<serde_json::Map<String, serde_json::Value>>(),
        }))
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

/// Every known relationship as `[{"sid","rel"}]` (EFriendRelationship values) — the roster's
/// friend / incoming-invite / outgoing-invite buckets. Cheap: a cached map, no network.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetFriendRelationships(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return new_string_or_null(&mut env, "[]");
    };
    let value = json!(handle
        .core
        .friend_relationships()
        .iter()
        .map(|(sid, rel)| json!({ "sid": *sid as i64, "rel": rel }))
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetSelfPersona(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(persona) = handle.core.self_persona() else {
        return ptr::null_mut();
    };
    let value = json!({
        "personaState": persona.persona_state,
        "gameAppId": persona.game_played_app_id,
        "playerName": persona.player_name,
        "avatarHash": crate::cdn_client::hex_encode(&persona.avatar_hash),
        "gameName": persona.game_name,
        "gameId": persona.gameid as i64,
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSendFriendMessage(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
    message: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(message) = jstring_to_string(&mut env, &message) else {
        return ptr::null_mut();
    };
    if message.is_empty() {
        return ptr::null_mut();
    }
    let contains_bbcode = message.contains("[img]");
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(8), |core, job_id| {
            core.build_send_friend_message(steam_id as u64, &message, contains_bbcode, job_id)
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) =
        crate::pb::cfriendmessages::CFriendMessagesSendMessageResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "serverTimestamp": response.server_timestamp,
        "ordinal": response.ordinal,
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetRecentMessages(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
    count: jint,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return new_string_or_null(&mut env, "[]");
    };
    let Some(runtime) = handle.connected_runtime() else {
        return new_string_or_null(&mut env, "[]");
    };
    let self_accountid = (handle.core.steam_id() & 0xFFFF_FFFF) as u32;
    let count = count.clamp(1, 200) as u32;
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(8), |core, job_id| {
            core.build_get_recent_messages(steam_id as u64, count, job_id)
        })
    else {
        return new_string_or_null(&mut env, "[]");
    };
    let Some(response) =
        crate::pb::cfriendmessages::CFriendMessagesGetRecentMessagesResponse::deserialize(&body)
    else {
        return new_string_or_null(&mut env, "[]");
    };
    let value = json!(response
        .messages
        .iter()
        .map(|m| json!({
            "fromSelf": m.accountid == self_accountid,
            "message": m.message,
            "timestamp": m.timestamp,
            "ordinal": m.ordinal,
        }))
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeDrainFriendMessages(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return new_string_or_null(&mut env, "[]");
    };
    let value = json!(handle
        .core
        .drain_incoming_messages()
        .iter()
        .map(|m| json!({
            "friendId": m.friend_id as i64,
            "fromSelf": m.from_self,
            "message": m.message,
            "timestamp": m.timestamp,
            "ordinal": m.ordinal,
            "type": m.chat_entry_type,
        }))
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSendChatImage(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
    refresh_token: JString,
    image: JByteArray,
    file_name: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let self_steamid = handle.core.steam_id();
    let ca_bundle_path = handle.ca_bundle_path.clone();
    let Some(refresh_token) = jstring_to_string(&mut env, &refresh_token) else {
        return ptr::null_mut();
    };
    let file_name = jstring_to_string(&mut env, &file_name).unwrap_or_else(|| "image.png".into());
    let Ok(bytes) = env.convert_byte_array(image) else {
        return ptr::null_mut();
    };
    if bytes.is_empty() || self_steamid == 0 || refresh_token.is_empty() {
        return ptr::null_mut();
    }

    // Mint a short-lived web access token for the steamLoginSecure cookie.
    let request = crate::pb::cauthentication::AccessTokenGenerateForAppRequest {
        refresh_token,
        steamid: self_steamid,
        renewal_type: crate::pb::cauthentication::EAuthTokenRenewalType::None,
    }
    .serialize();
    let Some(token_body) =
        request_authed_service_body(&runtime, Duration::from_secs(15), move |core, job_id| {
            core.build_authed_service_call(
                "Authentication.GenerateAccessTokenForApp#1",
                job_id,
                request,
            )
        })
    else {
        return ptr::null_mut();
    };
    let access_token = crate::pb::cauthentication::AccessTokenGenerateForAppResponse::deserialize(
        &token_body,
    )
    .map(|r| r.access_token)
    .unwrap_or_default();
    if access_token.is_empty() {
        android_log("LUDASHI_STEAM_IMG", "no web access token");
        return ptr::null_mut();
    }

    let url = match crate::chat_image::upload(
        &ca_bundle_path,
        self_steamid,
        steam_id as u64,
        &access_token,
        &bytes,
        &file_name,
    ) {
        Ok(url) => url,
        Err(err) => {
            android_log("LUDASHI_STEAM_IMG", &format!("upload failed: {err}"));
            return ptr::null_mut();
        }
    };
    new_string_or_null(&mut env, &url)
}

/// Blocking typing notification (`FriendMessages.SendMessage`, chat_entry_type 2).
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSendFriendTyping(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let Some(runtime) = handle.connected_runtime() else {
        return JNI_FALSE;
    };
    let ok = request_authed_service_success(&runtime, Duration::from_secs(10), |core, job_id| {
        core.build_send_friend_message_typed(
            steam_id as u64,
            crate::pb::cfriendmessages::CHAT_ENTRY_TYPE_TYPING,
            "",
            false,
            job_id,
        )
    });
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

/// Fire-and-forget `CMsgClientAddFriend` — by SteamID64 (`steam_id` != 0) or by account name /
/// e-mail. The verdict arrives as `CMsgClientAddFriendResponse` (EMsg 792) on the firehose.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeAddFriend(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
    account_name: JString,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let name = jstring_to_string(&mut env, &account_name).unwrap_or_default();
    if handle.enqueue_proto(handle.core.build_add_friend(steam_id as u64, &name)) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

/// Fire-and-forget `CMsgClientRemoveFriend` (remove / decline / cancel an invite).
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeRemoveFriend(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    if handle.enqueue_proto(handle.core.build_remove_friend(steam_id as u64)) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

/// Blocking friend profile lookup (`CMsgClientFriendProfileInfo`); JSON or null.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetFriendProfileInfo(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(body) = request_proto_body(&runtime, Duration::from_secs(15), |core, job_id| {
        core.build_friend_profile_info(steam_id as u64, job_id)
    }) else {
        return ptr::null_mut();
    };
    let Some(resp) =
        crate::pb::cmsg_client_friends_ops::CMsgClientFriendProfileInfoResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "eresult": resp.eresult,
        "steamId": resp.steamid_friend as i64,
        "timeCreated": resp.time_created,
        "realName": resp.real_name,
        "cityName": resp.city_name,
        "stateName": resp.state_name,
        "countryName": resp.country_name,
        "headline": resp.headline,
        "summary": resp.summary,
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

/// Blocking `UserAccount.CreateFriendInviteToken#1`; the raw invite token or null.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeCreateFriendInviteToken(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(15), |core, job_id| {
            core.build_create_friend_invite_token_call(job_id)
        })
    else {
        return ptr::null_mut();
    };
    let Some(resp) =
        crate::pb::cuseraccount::CUserAccountCreateFriendInviteTokenResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    if resp.invite_token.is_empty() {
        return ptr::null_mut();
    }
    new_string_or_null(&mut env, &resp.invite_token)
}

/// Blocking web-audience access token mint (`Authentication.GenerateAccessTokenForApp`, no
/// renewal) for the community `steamLoginSecure` cookie (chat image upload, user search). The
/// refresh token only travels to Steam; it is never logged.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGenerateWebAccessToken(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    refresh_token: JString,
    steam_id: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(refresh_token) = jstring_to_string(&mut env, &refresh_token) else {
        return ptr::null_mut();
    };
    let steam_id = if steam_id != 0 {
        steam_id as u64
    } else {
        handle.core.steam_id()
    };
    if refresh_token.is_empty() || steam_id == 0 {
        return ptr::null_mut();
    }
    let request = crate::pb::cauthentication::AccessTokenGenerateForAppRequest {
        refresh_token,
        steamid: steam_id,
        renewal_type: crate::pb::cauthentication::EAuthTokenRenewalType::None,
    }
    .serialize();
    let Some(token_body) =
        request_authed_service_body(&runtime, Duration::from_secs(15), move |core, job_id| {
            core.build_authed_service_call(
                "Authentication.GenerateAccessTokenForApp#1",
                job_id,
                request,
            )
        })
    else {
        return ptr::null_mut();
    };
    let access_token = crate::pb::cauthentication::AccessTokenGenerateForAppResponse::deserialize(
        &token_body,
    )
    .map(|r| r.access_token)
    .unwrap_or_default();
    if access_token.is_empty() {
        return ptr::null_mut();
    }
    new_string_or_null(&mut env, &access_token)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetPersonaState(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    persona_state: jint,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        handle.enqueue_proto(handle.core.build_set_persona_state(persona_state as u32));
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetPersonaName(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    name: JString,
    persona_state: jint,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let Ok(name) = env.get_string(&name) else {
        return;
    };
    let name = name.to_string_lossy().into_owned();
    handle.enqueue_proto(
        handle
            .core
            .build_set_persona_name(name, persona_state as u32),
    );
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeRequestUserPersona(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        handle.enqueue_proto(handle.core.build_request_user_persona());
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeRequestFriendPersonas(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_ids: JLongArray,
    flags: jint,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let len = env.get_array_length(&steam_ids).unwrap_or(0);
    if len <= 0 {
        return;
    }
    let mut ids = vec![0i64; len as usize];
    if env.get_long_array_region(&steam_ids, 0, &mut ids).is_err() {
        return;
    }
    let ids = ids.into_iter().map(|id| id as u64).collect::<Vec<_>>();
    handle.enqueue_proto(
        handle
            .core
            .build_request_friend_personas(&ids, flags as u32),
    );
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeNotifyGamesPlayed(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    games_json: JString,
    client_os_type: jint,
) {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return;
    };
    let Ok(games_json) = env.get_string(&games_json) else {
        return;
    };
    let raw = games_json.to_string_lossy().into_owned();
    let parsed: Option<serde_json::Value> = serde_json::from_str(&raw).ok();
    let entry = parsed
        .as_ref()
        .and_then(|value| value.as_array().and_then(|arr| arr.first()))
        .cloned()
        .unwrap_or(serde_json::Value::Null);
    let pick_u64 = |entry: &serde_json::Value, keys: &[&str]| -> u64 {
        for key in keys {
            if let Some(value) = entry.get(*key) {
                if let Some(v) = value.as_u64() {
                    return v;
                }
                if let Some(s) = value.as_str() {
                    if let Ok(v) = s.parse::<u64>() {
                        return v;
                    }
                }
            }
        }
        0
    };
    let pick_u32 = |entry: &serde_json::Value, keys: &[&str]| -> u32 {
        pick_u64(entry, keys) as u32
    };
    let game_id = pick_u64(&entry, &["gameId", "game_id", "appid", "app_id"]);
    let extras = crate::cm_client::GamesPlayedExtras {
        process_id: pick_u32(&entry, &["processId", "process_id"]),
        owner_id: pick_u32(&entry, &["ownerId", "owner_id"]),
        launch_source: pick_u32(&entry, &["launchSource", "launch_source"]),
        game_build_id: pick_u32(&entry, &["gameBuildId", "game_build_id"]),
    };
    let processes = entry
        .get("processes")
        .and_then(|v| v.as_array())
        .map(|arr| {
            arr.iter()
                .map(|p| crate::pb::cmsg_client_games_played::GamePlayedProcessInfo {
                    process_id: pick_u32(p, &["pid", "processId", "process_id"]),
                    process_id_parent: pick_u32(
                        p,
                        &["ppid", "processIdParent", "process_id_parent"],
                    ),
                    parent_is_steam: p
                        .get("isSteam")
                        .or_else(|| p.get("parentIsSteam"))
                        .or_else(|| p.get("parent_is_steam"))
                        .and_then(|v| v.as_bool())
                        .unwrap_or(false),
                })
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();
    let os_type = if client_os_type < 0 {
        0
    } else {
        client_os_type as u32
    };
    handle.enqueue_proto(handle.core.build_notify_games_played_full(
        game_id, &extras, &processes, os_type,
    ));
}

/// Blocking `Player.SetRichPresence#1` for [app_id] with the key/values in [kv_json] (a JSON
/// object of strings; an empty object clears the presence). True when Steam acknowledged.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeSetRichPresence(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    app_id: jint,
    kv_json: JString,
) -> jboolean {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let Some(runtime) = handle.connected_runtime() else {
        return JNI_FALSE;
    };
    let raw = jstring_to_string(&mut env, &kv_json).unwrap_or_default();
    let kv: Vec<(String, String)> = serde_json::from_str::<serde_json::Value>(&raw)
        .ok()
        .and_then(|v| v.as_object().cloned())
        .map(|obj| {
            obj.into_iter()
                .map(|(k, v)| {
                    let value = match v {
                        serde_json::Value::String(s) => s,
                        serde_json::Value::Null => String::new(),
                        other => other.to_string(),
                    };
                    (k, value)
                })
                .collect()
        })
        .unwrap_or_default();
    let app_id = if app_id < 0 { 0 } else { app_id as u32 };
    let ok = request_authed_service_success(&runtime, Duration::from_secs(10), |core, job_id| {
        core.build_rich_presence_call(app_id, kv, job_id)
    });
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeKickPlayingSession(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    only_stop_game: jboolean,
) {
    if let Some(handle) = unsafe { from_session_handle_mut(handle) } {
        handle.enqueue_proto(
            handle
                .core
                .build_kick_playing_session(only_stop_game != JNI_FALSE),
        );
    }
}
