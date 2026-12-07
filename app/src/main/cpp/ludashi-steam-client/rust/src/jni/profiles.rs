use crate::cm_runtime::CMClientRuntime;
use jni::objects::{JClass, JLongArray, JString};
use jni::sys::{jint, jlong, jstring};
use jni::JNIEnv;
use serde_json::json;
use std::ptr;
use std::sync::Arc;
use std::time::Duration;

use super::handle::from_session_handle_mut;
use super::helpers::{
    jstring_to_string, new_string_or_null, request_authed_service_body, request_proto_body,
};

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetFamilyGroup(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    family_group_id: jlong,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(30), |core, job_id| {
            core.build_family_group_call(family_group_id as u64, job_id)
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) =
        crate::pb::cfamilygroups::CFamilyGroupsGetFamilyGroupResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!({
        "name": response.name,
        "members": response.members.iter().map(|member| member.steamid).collect::<Vec<_>>(),
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetOwnedGames(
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
    let Some(body) =
        request_authed_service_body(&runtime, Duration::from_secs(8), |core, job_id| {
            core.build_owned_games_call(steam_id as u64, job_id)
        })
    else {
        return ptr::null_mut();
    };
    let Some(response) = crate::pb::cplayer::CPlayerGetOwnedGamesResponse::deserialize(&body)
    else {
        return ptr::null_mut();
    };
    let value = json!(response
        .games
        .iter()
        .map(|game| json!({
            "appId": game.appid,
            "name": game.name,
            "playtimeTwoWeeks": game.playtime_2weeks,
            "playtimeForever": game.playtime_forever,
            "imgIconUrl": game.img_icon_url,
            "sortAs": game.sort_as,
            "rtimeLastPlayed": game.rtime_last_played,
        }))
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

/// Steam's default profile language when the caller does not supply one.
const DEFAULT_PROFILE_LANGUAGE: &str = "english";

/// Low 32 bits of a SteamID64 — the account id the CM level lookup addresses.
fn account_id_of(steam_id: u64) -> u32 {
    (steam_id & 0xffff_ffff) as u32
}

/// `CMsgClientFSGetFriendsSteamLevels` (EMsg 7528) for a batch of SteamID64s; returns
/// `(accountid, level)` pairs. Accounts the CM declines to answer for are simply absent.
fn fetch_steam_levels(
    runtime: &Arc<CMClientRuntime>,
    steam_ids: &[u64],
    timeout: Duration,
) -> Option<Vec<(u32, u32)>> {
    let account_ids = steam_ids
        .iter()
        .copied()
        .filter(|sid| *sid != 0)
        .map(account_id_of)
        .collect::<Vec<_>>();
    if account_ids.is_empty() {
        return None;
    }
    let body = request_proto_body(runtime, timeout, |core, job_id| {
        core.build_friends_steam_levels(&account_ids, job_id)
    })?;
    let response =
        crate::pb::cmsg_client_fs_get_friends_steam_levels::CMsgClientFSGetFriendsSteamLevelsResponse::deserialize(&body)?;
    Some(
        response
            .friends
            .into_iter()
            .map(|friend| (friend.accountid, friend.level))
            .collect(),
    )
}

/// `Player.GetProfileItemsEquipped#1` for one SteamID64.
fn fetch_equipped_profile_items(
    runtime: &Arc<CMClientRuntime>,
    steam_id: u64,
    language: &str,
    timeout: Duration,
) -> Option<crate::pb::cplayer::CPlayerGetProfileItemsEquippedResponse> {
    let body = request_authed_service_body(runtime, timeout, |core, job_id| {
        core.build_profile_items_equipped_call(steam_id, language, job_id)
    })?;
    crate::pb::cplayer::CPlayerGetProfileItemsEquippedResponse::deserialize(&body)
}

/// `Player.GetFavoriteBadge#1` for one SteamID64.
fn fetch_favorite_badge(
    runtime: &Arc<CMClientRuntime>,
    steam_id: u64,
    timeout: Duration,
) -> Option<crate::pb::cplayer::CPlayerGetFavoriteBadgeResponse> {
    let body = request_authed_service_body(runtime, timeout, |core, job_id| {
        core.build_favorite_badge_call(steam_id, job_id)
    })?;
    crate::pb::cplayer::CPlayerGetFavoriteBadgeResponse::deserialize(&body)
}

/// `Player.GetOwnedGames#1` for one SteamID64. Empty for a private "game details" profile.
fn fetch_owned_games(
    runtime: &Arc<CMClientRuntime>,
    steam_id: u64,
    timeout: Duration,
) -> Option<crate::pb::cplayer::CPlayerGetOwnedGamesResponse> {
    let body = request_authed_service_body(runtime, timeout, |core, job_id| {
        core.build_owned_games_call(steam_id, job_id)
    })?;
    crate::pb::cplayer::CPlayerGetOwnedGamesResponse::deserialize(&body)
}

fn profile_item_json(item: Option<&crate::pb::cplayer::CPlayerProfileItem>) -> serde_json::Value {
    let Some(item) = item.filter(|item| !item.is_empty()) else {
        return serde_json::Value::Null;
    };
    json!({
        "communityItemId": item.communityitemid.to_string(),
        "imageSmall": item.image_small,
        "imageLarge": item.image_large,
        "name": item.name,
        "itemTitle": item.item_title,
        "itemDescription": item.item_description,
        "appId": item.appid,
        "itemType": item.item_type,
        "itemClass": item.item_class,
        "movieWebm": item.movie_webm,
        "movieMp4": item.movie_mp4,
        "movieWebmSmall": item.movie_webm_small,
        "movieMp4Small": item.movie_mp4_small,
        "equippedFlags": item.equipped_flags,
        "tiled": item.tiled,
        "profileColors": item
            .profile_colors
            .iter()
            .map(|color| json!({ "styleName": color.style_name, "color": color.color }))
            .collect::<Vec<_>>(),
    })
}

fn equipped_items_json(
    response: &crate::pb::cplayer::CPlayerGetProfileItemsEquippedResponse,
) -> serde_json::Value {
    json!({
        "avatarFrame": profile_item_json(response.avatar_frame.as_ref()),
        "profileBackground": profile_item_json(response.profile_background.as_ref()),
        "miniProfileBackground": profile_item_json(response.mini_profile_background.as_ref()),
        "animatedAvatar": profile_item_json(response.animated_avatar.as_ref()),
        "profileModifier": profile_item_json(response.profile_modifier.as_ref()),
        "steamDeckKeyboardSkin": profile_item_json(response.steam_deck_keyboard_skin.as_ref()),
    })
}

fn favorite_badge_json(
    badge: &crate::pb::cplayer::CPlayerGetFavoriteBadgeResponse,
) -> serde_json::Value {
    if !badge.has_favorite_badge {
        return serde_json::Value::Null;
    }
    json!({
        "badgeId": badge.badgeid,
        "communityItemId": badge.communityitemid.to_string(),
        "itemType": badge.item_type,
        "borderColor": badge.border_color,
        "appId": badge.appid,
        "level": badge.level,
    })
}

fn owned_game_json(game: &crate::pb::cplayer::CPlayerOwnedGame) -> serde_json::Value {
    json!({
        "appId": game.appid,
        "name": game.name,
        "playtimeTwoWeeks": game.playtime_2weeks,
        "playtimeForever": game.playtime_forever,
        "imgIconUrl": game.img_icon_url,
        "sortAs": game.sort_as,
        "rtimeLastPlayed": game.rtime_last_played,
    })
}

fn recently_played_games(
    response: &crate::pb::cplayer::CPlayerGetOwnedGamesResponse,
    max_count: usize,
) -> Vec<&crate::pb::cplayer::CPlayerOwnedGame> {
    let mut recent = response
        .games
        .iter()
        .filter(|game| game.playtime_2weeks > 0)
        .collect::<Vec<_>>();
    if recent.is_empty() {
        recent = response
            .games
            .iter()
            .filter(|game| game.rtime_last_played > 0)
            .collect();
        recent.sort_by(|a, b| b.rtime_last_played.cmp(&a.rtime_last_played));
    } else {
        recent.sort_by(|a, b| {
            b.playtime_2weeks
                .cmp(&a.playtime_2weeks)
                .then_with(|| b.rtime_last_played.cmp(&a.rtime_last_played))
        });
    }
    recent.truncate(max_count);
    recent
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetSteamLevels(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_ids: JLongArray,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let len = env.get_array_length(&steam_ids).unwrap_or(0);
    if len <= 0 {
        return new_string_or_null(&mut env, "[]");
    }
    let mut ids = vec![0i64; len as usize];
    if env.get_long_array_region(&steam_ids, 0, &mut ids).is_err() {
        return ptr::null_mut();
    }
    let ids = ids.into_iter().map(|id| id as u64).collect::<Vec<_>>();
    let Some(levels) = fetch_steam_levels(&runtime, &ids, Duration::from_secs(15)) else {
        return ptr::null_mut();
    };
    // Map account ids back onto the SteamID64s the caller asked about.
    let value = json!(ids
        .iter()
        .filter_map(|sid| {
            let account_id = account_id_of(*sid);
            levels
                .iter()
                .find(|(id, _)| *id == account_id)
                .map(|(_, level)| json!({
                    "steamId": *sid as i64,
                    "accountId": account_id,
                    "level": level,
                }))
        })
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

/// Blocking `Player.GetProfileItemsEquipped#1` for any SteamID64; JSON or null.
///
/// Slots with nothing equipped come back as JSON null. Equipped items are public profile
/// decoration, so this resolves for friends as well as for the signed-in user.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetEquippedProfileItems(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
    language: JString,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let language = jstring_to_string(&mut env, &language)
        .filter(|value| !value.is_empty())
        .unwrap_or_else(|| DEFAULT_PROFILE_LANGUAGE.to_string());
    let Some(response) = fetch_equipped_profile_items(
        &runtime,
        steam_id as u64,
        &language,
        Duration::from_secs(15),
    ) else {
        return ptr::null_mut();
    };
    new_string_or_null(&mut env, &equipped_items_json(&response).to_string())
}

/// Blocking `Player.GetFavoriteBadge#1` for any SteamID64; JSON, `null` when no badge is
/// showcased, or null when the request never landed.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetFavoriteBadge(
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
    let Some(badge) = fetch_favorite_badge(&runtime, steam_id as u64, Duration::from_secs(15))
    else {
        return ptr::null_mut();
    };
    new_string_or_null(&mut env, &favorite_badge_json(&badge).to_string())
}

/// Recently played games for any SteamID64, derived from `Player.GetOwnedGames#1`
/// (no extra round trip). JSON array of owned-game objects, newest/most-played first.
///
/// Empty for an account whose game details are private.
#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetRecentlyPlayedGames(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
    max_count: jint,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let Some(response) = fetch_owned_games(&runtime, steam_id as u64, Duration::from_secs(30))
    else {
        return ptr::null_mut();
    };
    let max_count = if max_count <= 0 {
        usize::MAX
    } else {
        max_count as usize
    };
    let value = json!(recently_played_games(&response, max_count)
        .into_iter()
        .map(owned_game_json)
        .collect::<Vec<_>>())
    .to_string();
    new_string_or_null(&mut env, &value)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamSession_nativeGetPlayerProfile(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    steam_id: jlong,
    language: JString,
    max_recent: jint,
) -> jstring {
    let Some(handle) = (unsafe { from_session_handle_mut(handle) }) else {
        return ptr::null_mut();
    };
    let Some(runtime) = handle.connected_runtime() else {
        return ptr::null_mut();
    };
    let steam_id = steam_id as u64;
    if steam_id == 0 {
        return ptr::null_mut();
    }
    let language = jstring_to_string(&mut env, &language)
        .filter(|value| !value.is_empty())
        .unwrap_or_else(|| DEFAULT_PROFILE_LANGUAGE.to_string());
    let max_recent = if max_recent <= 0 {
        usize::MAX
    } else {
        max_recent as usize
    };
    let timeout = Duration::from_secs(15);

    let profile_info = request_proto_body(&runtime, timeout, |core, job_id| {
        core.build_friend_profile_info(steam_id, job_id)
    })
    .and_then(|body| {
        crate::pb::cmsg_client_friends_ops::CMsgClientFriendProfileInfoResponse::deserialize(&body)
    })
    .map(|resp| {
        json!({
            "eresult": resp.eresult,
            "timeCreated": resp.time_created,
            "realName": resp.real_name,
            "cityName": resp.city_name,
            "stateName": resp.state_name,
            "countryName": resp.country_name,
            "headline": resp.headline,
            "summary": resp.summary,
        })
    })
    .unwrap_or(serde_json::Value::Null);

    let level = fetch_steam_levels(&runtime, &[steam_id], timeout)
        .and_then(|levels| {
            let account_id = account_id_of(steam_id);
            levels
                .into_iter()
                .find(|(id, _)| *id == account_id)
                .map(|(_, level)| level)
        })
        .map(serde_json::Value::from)
        .unwrap_or(serde_json::Value::Null);

    let favorite_badge = fetch_favorite_badge(&runtime, steam_id, timeout)
        .map(|badge| favorite_badge_json(&badge))
        .unwrap_or(serde_json::Value::Null);

    let equipped = fetch_equipped_profile_items(&runtime, steam_id, &language, timeout)
        .map(|response| equipped_items_json(&response))
        .unwrap_or(serde_json::Value::Null);

    let owned = fetch_owned_games(&runtime, steam_id, Duration::from_secs(30));
    let games_public = owned
        .as_ref()
        .is_some_and(|response| response.game_count > 0 || !response.games.is_empty());
    let (owned_count, playtime_forever, playtime_two_weeks, recently_played) = match owned
        .as_ref()
        .filter(|_| games_public)
    {
        Some(response) => {
            let forever: i64 = response
                .games
                .iter()
                .map(|game| i64::from(game.playtime_forever))
                .sum();
            let two_weeks: i64 = response
                .games
                .iter()
                .map(|game| i64::from(game.playtime_2weeks))
                .sum();
            let recent = json!(recently_played_games(response, max_recent)
                .into_iter()
                .map(owned_game_json)
                .collect::<Vec<_>>());
            (
                serde_json::Value::from(response.game_count.max(response.games.len() as u32)),
                serde_json::Value::from(forever),
                serde_json::Value::from(two_weeks),
                recent,
            )
        }
        None => (
            serde_json::Value::Null,
            serde_json::Value::Null,
            serde_json::Value::Null,
            serde_json::Value::Null,
        ),
    };

    let value = json!({
        "steamId": steam_id as i64,
        "accountId": account_id_of(steam_id),
        "isSelf": steam_id == handle.core.steam_id(),
        "level": level,
        "favoriteBadge": favorite_badge,
        "equipped": equipped,
        "profileInfo": profile_info,
        "gamesPublic": games_public,
        "ownedGameCount": owned_count,
        "playtimeForeverMinutes": playtime_forever,
        "playtimeTwoWeeksMinutes": playtime_two_weeks,
        "recentlyPlayed": recently_played,
    })
    .to_string();
    new_string_or_null(&mut env, &value)
}
