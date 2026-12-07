use crate::version;
use jni::objects::{JByteArray, JClass, JObject, JString};
use jni::sys::{jboolean, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

use super::handle::{
    dispatch_connection_connected, dispatch_connection_disconnected, dispatch_connection_message,
    drop_handle, from_handle_mut, to_handle, LudashiConnectionHandle,
};
use super::helpers::new_string_or_null;

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiSteamClient_nativeVersion(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    new_string_or_null(&mut env, version::version().string)
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiConnection_nativeCreate(
    _env: JNIEnv,
    _class: JClass,
) -> jlong {
    to_handle(Box::new(LudashiConnectionHandle::new()))
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiConnection_nativeDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    unsafe { drop_handle(handle) };
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiConnection_nativeSetCaBundlePath(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    path: JString,
) {
    let Some(handle) = (unsafe { from_handle_mut(handle) }) else {
        return;
    };
    let Ok(path) = env.get_string(&path) else {
        return;
    };
    handle.channel.set_ca_bundle_path(&path.to_string_lossy());
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiConnection_nativeSetObserver(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    observer: JObject,
) {
    let Some(handle) = (unsafe { from_handle_mut(handle) }) else {
        return;
    };
    let observer = if observer.is_null() {
        None
    } else {
        env.new_global_ref(observer).ok()
    };
    *handle
        .observer
        .lock()
        .expect("connection observer poisoned") = observer.clone();

    let Some(observer) = observer else {
        handle.channel.set_on_connected(|| {});
        handle.channel.set_on_disconnected(|_, _| {});
        handle.channel.set_on_message(|_| {});
        return;
    };

    let connected_observer = observer.clone();
    handle.channel.set_on_connected(move || {
        dispatch_connection_connected(&connected_observer);
    });
    let disconnected_observer = observer.clone();
    handle.channel.set_on_disconnected(move |reason, detail| {
        dispatch_connection_disconnected(&disconnected_observer, reason, detail);
    });
    handle.channel.set_on_message(move |bytes| {
        dispatch_connection_message(&observer, bytes);
    });
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiConnection_nativeConnect(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    url: JString,
) -> jboolean {
    let Some(handle) = (unsafe { from_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let Ok(url) = env.get_string(&url) else {
        return JNI_FALSE;
    };
    if handle.channel.connect(&url.to_string_lossy()) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiConnection_nativeDisconnect(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if let Some(handle) = unsafe { from_handle_mut(handle) } {
        handle.channel.disconnect();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_winlator_cmod_feature_stores_steam_ludashisteam_LudashiConnection_nativeSend(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    data: JByteArray,
) -> jboolean {
    let Some(handle) = (unsafe { from_handle_mut(handle) }) else {
        return JNI_FALSE;
    };
    let Ok(bytes) = env.convert_byte_array(data) else {
        return JNI_FALSE;
    };
    if handle.channel.send(&bytes) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
