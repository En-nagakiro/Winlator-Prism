use crate::cm_bridge;
use crate::cm_client::{CMClientCore, ClientState, OutboundProtoMessage};
use crate::cm_runtime::CMClientRuntime;
use crate::emsg::EMsg;
use crate::encrypted_channel::{ChannelDisconnectReason, EncryptedChannel};
use crate::wine_bridge::WineBridge;
use crate::ws_connection::WsConnection;
use jni::objects::{GlobalRef, JClass, JObject, JValue};
use jni::sys::{jint, jlong, JNI_VERSION_1_6};
use jni::{JNIEnv, JavaVM};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, OnceLock};

use super::helpers::clear_pending_exception;

pub(super) struct LudashiConnectionHandle {
    pub(super) channel: EncryptedChannel,
    pub(super) observer: Mutex<Option<GlobalRef>>,
}

pub(super) struct LudashiSteamSessionHandle {
    pub(super) core: Arc<CMClientCore>,
    pub(super) ca_bundle_path: String,
    pub(super) auto_populate_library: bool,
    pub(super) wine_bridge: WineBridge,
    pub(super) runtime: Mutex<Option<Arc<CMClientRuntime>>>,
    pub(super) login_cancel: Mutex<Option<Arc<AtomicBool>>>,
    pub(super) download_cancel: Arc<AtomicBool>,
    pub(super) state_observer: Arc<Mutex<Option<GlobalRef>>>,
    pub(super) library_observer: Arc<Mutex<Option<GlobalRef>>>,
    pub(super) library_observer_installed: Mutex<bool>,
    /// Steam cell id sent with ContentServerDirectory.GetServersForSteamPipe (0 = let Steam pick
    /// by the connection's location) and the datacenter code whose CDN hosts are preferred
    /// (empty = directory order). Set from Kotlin (`nativeSetCdnPreference`).
    pub(super) cdn_preference: Mutex<(u32, String)>,
    /// Announce Online at logon (see `CMClientRuntime::set_auto_persona_online`). Applied to the
    /// runtime when it is created and live-updated by `nativeSetAutoPersonaOnline`.
    pub(super) auto_persona_online: AtomicBool,
}

impl LudashiConnectionHandle {
    pub(super) fn new() -> Self {
        Self {
            channel: EncryptedChannel::new(Box::new(WsConnection::new())),
            observer: Mutex::new(None),
        }
    }
}

impl LudashiSteamSessionHandle {
    pub(super) fn new() -> Self {
        let core = Arc::new(CMClientCore::default());
        cm_bridge::set_active_core(Arc::clone(&core));
        Self {
            core,
            ca_bundle_path: String::new(),
            auto_populate_library: true,
            wine_bridge: WineBridge::default(),
            runtime: Mutex::new(None),
            login_cancel: Mutex::new(None),
            download_cancel: Arc::new(AtomicBool::new(false)),
            state_observer: Arc::new(Mutex::new(None)),
            library_observer: Arc::new(Mutex::new(None)),
            library_observer_installed: Mutex::new(false),
            cdn_preference: Mutex::new((0, String::new())),
            auto_persona_online: AtomicBool::new(true),
        }
    }

    pub(super) fn cdn_preference(&self) -> (u32, String) {
        self.cdn_preference
            .lock()
            .map(|guard| guard.clone())
            .unwrap_or((0, String::new()))
    }

    pub(super) fn enqueue_proto(&self, message: Option<OutboundProtoMessage>) -> bool {
        let Some(message) = message else {
            return false;
        };
        self.enqueue_wire(message.wire)
    }

    pub(super) fn enqueue_wire(&self, wire: Vec<u8>) -> bool {
        if wire.is_empty() {
            return false;
        }
        if !self.core.enqueue_wire(wire) {
            return false;
        }
        if let Some(runtime) = self
            .runtime
            .lock()
            .expect("session runtime poisoned")
            .as_ref()
        {
            runtime.flush_outbound();
        }
        true
    }

    pub(super) fn runtime(&self) -> Arc<CMClientRuntime> {
        let mut slot = self.runtime.lock().expect("session runtime poisoned");
        if let Some(runtime) = slot.as_ref() {
            return Arc::clone(runtime);
        }
        let runtime = CMClientRuntime::new(Arc::clone(&self.core), Box::new(WsConnection::new()));
        if !self.ca_bundle_path.is_empty() {
            runtime.set_ca_bundle_path(&self.ca_bundle_path);
        }
        runtime.set_auto_persona_online(self.auto_persona_online.load(Ordering::Relaxed));
        let state_observer = Arc::clone(&self.state_observer);
        runtime.set_on_state(move |state| {
            dispatch_state_observer(&state_observer, state);
        });
        let client_message_observer = Arc::clone(&self.state_observer);
        runtime.set_on_client_message(move |emsg, header, body| {
            dispatch_client_message_observer(&client_message_observer, emsg, header.eresult, body);
        });
        self.install_library_observer();
        *slot = Some(Arc::clone(&runtime));
        runtime
    }

    pub(super) fn install_library_observer(&self) {
        let mut installed = self
            .library_observer_installed
            .lock()
            .expect("library observer install flag poisoned");
        if *installed {
            return;
        }
        let observer = Arc::clone(&self.library_observer);
        self.core.library().set_observer(move || {
            dispatch_library_observer(&observer);
        });
        *installed = true;
    }

    pub(super) fn connected_runtime(&self) -> Option<Arc<CMClientRuntime>> {
        let runtime = self
            .runtime
            .lock()
            .expect("session runtime poisoned")
            .as_ref()
            .cloned()?;
        matches!(
            self.core.state(),
            ClientState::Connected | ClientState::LoggedOn
        )
        .then_some(runtime)
    }

    pub(super) fn begin_login_cancel(&self) -> Arc<AtomicBool> {
        let cancel = Arc::new(AtomicBool::new(false));
        let mut slot = self.login_cancel.lock().expect("session login poisoned");
        if let Some(previous) = slot.replace(Arc::clone(&cancel)) {
            previous.store(true, Ordering::Relaxed);
        }
        cancel
    }

    pub(super) fn cancel_login(&self) {
        if let Some(cancel) = self
            .login_cancel
            .lock()
            .expect("session login poisoned")
            .take()
        {
            cancel.store(true, Ordering::Relaxed);
        }
    }
}

pub(super) fn to_handle(handle: Box<LudashiConnectionHandle>) -> jlong {
    Box::into_raw(handle) as isize as jlong
}

pub(super) fn to_session_handle(handle: Box<LudashiSteamSessionHandle>) -> jlong {
    Box::into_raw(handle) as isize as jlong
}

pub(super) unsafe fn from_handle_mut(handle: jlong) -> Option<&'static mut LudashiConnectionHandle> {
    if handle == 0 {
        return None;
    }
    unsafe { (handle as *mut LudashiConnectionHandle).as_mut() }
}

pub(super) unsafe fn from_session_handle_mut(handle: jlong) -> Option<&'static mut LudashiSteamSessionHandle> {
    if handle == 0 {
        return None;
    }
    unsafe { (handle as *mut LudashiSteamSessionHandle).as_mut() }
}

pub(super) unsafe fn drop_handle(handle: jlong) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut LudashiConnectionHandle));
        }
    }
}

pub(super) unsafe fn drop_session_handle(handle: jlong) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut LudashiSteamSessionHandle));
        }
        cm_bridge::clear_active_core();
    }
}

pub(super) static JVM: OnceLock<JavaVM> = OnceLock::new();

pub(super) static AUTH_RESULT_CLASS: OnceLock<GlobalRef> = OnceLock::new();

pub(super) fn ensure_auth_result_class(env: &mut JNIEnv) -> Option<&'static GlobalRef> {
    if let Some(class) = AUTH_RESULT_CLASS.get() {
        return Some(class);
    }
    let Ok(class) = env.find_class("com/winlator/cmod/feature/stores/steam/ludashisteam/LudashiAuthResult")
    else {
        clear_pending_exception(env);
        return None;
    };
    let Ok(class) = env.new_global_ref(class) else {
        clear_pending_exception(env);
        return None;
    };
    let _ = AUTH_RESULT_CLASS.set(class);
    AUTH_RESULT_CLASS.get()
}

pub(super) fn auth_result_jclass<'a>(class: &'a GlobalRef) -> JClass<'a> {
    unsafe { JClass::from_raw(class.as_obj().as_raw() as _) }
}

#[no_mangle]
pub extern "system" fn JNI_OnLoad(vm: JavaVM, _reserved: *mut std::ffi::c_void) -> jint {
    let _ = JVM.set(vm);
    JNI_VERSION_1_6
}

pub(super) fn dispatch_connection_connected(observer: &GlobalRef) {
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let _ = env.call_method(observer.as_obj(), "onConnected", "()V", &[]);
    clear_pending_exception(&mut env);
}

pub(super) fn dispatch_connection_disconnected(
    observer: &GlobalRef,
    reason: ChannelDisconnectReason,
    detail: &str,
) {
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let Ok(detail) = env.new_string(detail) else {
        clear_pending_exception(&mut env);
        return;
    };
    let detail_obj = JObject::from(detail);
    let _ = env.call_method(
        observer.as_obj(),
        "onDisconnected",
        "(ILjava/lang/String;)V",
        &[JValue::Int(reason as jint), JValue::Object(&detail_obj)],
    );
    clear_pending_exception(&mut env);
}

pub(super) fn dispatch_state_observer(observer: &Arc<Mutex<Option<GlobalRef>>>, state: ClientState) {
    let cloned = observer
        .lock()
        .expect("session state observer poisoned")
        .as_ref()
        .cloned();
    let Some(observer) = cloned else {
        return;
    };
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let _ = env.call_method(
        observer.as_obj(),
        "onStateChanged",
        "(I)V",
        &[JValue::Int(state as jint)],
    );
    clear_pending_exception(&mut env);
}

pub(super) fn dispatch_client_message_observer(
    observer: &Arc<Mutex<Option<GlobalRef>>>,
    emsg: EMsg,
    eresult: i32,
    body: &[u8],
) {
    let cloned = observer
        .lock()
        .expect("session state observer poisoned")
        .as_ref()
        .cloned();
    let Some(observer) = cloned else {
        return;
    };
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let Ok(array) = env.byte_array_from_slice(body) else {
        clear_pending_exception(&mut env);
        return;
    };
    let array_obj = JObject::from(array);
    let _ = env.call_method(
        observer.as_obj(),
        "onClientMessage",
        "(II[B)V",
        &[
            JValue::Int(emsg.0 as jint),
            JValue::Int(eresult),
            JValue::Object(&array_obj),
        ],
    );
    clear_pending_exception(&mut env);
}

pub(super) fn dispatch_library_observer(observer: &Arc<Mutex<Option<GlobalRef>>>) {
    let cloned = observer
        .lock()
        .expect("session library observer poisoned")
        .as_ref()
        .cloned();
    let Some(observer) = cloned else {
        return;
    };
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let _ = env.call_method(observer.as_obj(), "onLibraryChanged", "()V", &[]);
    clear_pending_exception(&mut env);
}

pub(super) fn dispatch_connection_message(observer: &GlobalRef, bytes: &[u8]) {
    let Some(vm) = JVM.get() else {
        return;
    };
    let Ok(mut env) = vm.attach_current_thread_as_daemon() else {
        return;
    };
    let Ok(array) = env.byte_array_from_slice(bytes) else {
        clear_pending_exception(&mut env);
        return;
    };
    let array_obj = JObject::from(array);
    let _ = env.call_method(
        observer.as_obj(),
        "onMessage",
        "([B)V",
        &[JValue::Object(&array_obj)],
    );
    clear_pending_exception(&mut env);
}
