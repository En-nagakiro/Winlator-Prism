use crate::cm_client::{CMClientCore, ClientState, OutboundProtoMessage, OutboundServiceCall};
use crate::cm_runtime::CMClientRuntime;
use jni::objects::{JIntArray, JLongArray, JString};
use jni::sys::{jbyteArray, jstring};
use jni::JNIEnv;
use serde_json::json;
#[cfg(target_os = "android")]
use std::ffi::CString;
use std::ptr;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{mpsc, Arc};
use std::time::Duration;

#[cfg(target_os = "android")]
#[link(name = "log")]
unsafe extern "C" {
    fn __android_log_write(prio: i32, tag: *const i8, text: *const i8) -> i32;
}

pub(super) fn android_log(tag: &str, message: &str) {
    #[cfg(target_os = "android")]
    {
        let Ok(tag) = CString::new(tag) else {
            return;
        };
        let sanitized = message.replace('\0', " ");
        let Ok(text) = CString::new(sanitized) else {
            return;
        };
        unsafe {
            let _ = __android_log_write(4, tag.as_ptr().cast(), text.as_ptr().cast());
        }
    }
    #[cfg(not(target_os = "android"))]
    {
        let _ = (tag, message);
    }
}

pub(super) fn qr_log(message: &str) {
    android_log("LUDASHI_STEAM_QR", message);
}

pub(super) fn new_string_or_null(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(ptr::null_mut())
}

pub fn empty_byte_array(env: JNIEnv) -> jbyteArray {
    env.new_byte_array(0)
        .map(|arr| arr.into_raw())
        .unwrap_or(ptr::null_mut())
}

pub(super) fn byte_array_or_null(env: &JNIEnv, bytes: &[u8]) -> jbyteArray {
    env.byte_array_from_slice(bytes)
        .map(|arr| arr.into_raw())
        .unwrap_or(ptr::null_mut())
}

pub(super) fn jstring_to_string(env: &mut JNIEnv, value: &JString) -> Option<String> {
    env.get_string(value)
        .ok()
        .map(|s| s.to_string_lossy().into_owned())
}

pub(super) fn int_array_to_u32_vec(env: &JNIEnv, array: &JIntArray) -> Vec<u32> {
    let len = env.get_array_length(array).unwrap_or(0);
    if len <= 0 {
        return Vec::new();
    }
    let mut values = vec![0i32; len as usize];
    if env.get_int_array_region(array, 0, &mut values).is_err() {
        return Vec::new();
    }
    values.into_iter().map(|value| value as u32).collect()
}

pub(super) fn long_array_to_u64_vec(env: &JNIEnv, array: &JLongArray) -> Vec<u64> {
    let len = env.get_array_length(array).unwrap_or(0);
    if len <= 0 {
        return Vec::new();
    }
    let mut values = vec![0i64; len as usize];
    if env.get_long_array_region(array, 0, &mut values).is_err() {
        return Vec::new();
    }
    values.into_iter().map(|value| value as u64).collect()
}

// One value per line (0 for blank/garbage), so callers that pair these lists
// with another by index never have a line silently dropped and shifted.
pub(super) fn parse_u32_lines(value: &str) -> Vec<u32> {
    value
        .lines()
        .map(|line| parse_u32_token(line).unwrap_or(0))
        .collect()
}

pub(super) fn parse_u64_lines(value: &str) -> Vec<u64> {
    value
        .lines()
        .map(|line| parse_u64_token(line).unwrap_or(0))
        .collect()
}

// Kotlin renders u64/u32 ids+tokens from signed Long/Int, so high-bit values
// arrive negative (e.g. "-2956503589389641226"). Parse signed-or-unsigned and
// wrap (two's complement) like the C++ stoull this replaced; a strict
// parse::<uN>() rejects the minus and would lose the token.
fn parse_u32_token(line: &str) -> Option<u32> {
    let token = line.trim();
    if token.is_empty() {
        return None;
    }
    token
        .parse::<u32>()
        .ok()
        .or_else(|| token.parse::<i32>().ok().map(|v| v as u32))
}

fn parse_u64_token(line: &str) -> Option<u64> {
    let token = line.trim();
    if token.is_empty() {
        return None;
    }
    token
        .parse::<u64>()
        .ok()
        .or_else(|| token.parse::<i64>().ok().map(|v| v as u64))
}

pub(super) fn split_nonempty_lines(value: &str) -> Vec<String> {
    value
        .lines()
        .filter(|line| !line.is_empty())
        .map(ToOwned::to_owned)
        .collect()
}

pub(super) fn kvnode_to_json_value(node: &crate::vdf::KVNode) -> serde_json::Value {
    if node.is_object() {
        let mut object = serde_json::Map::new();
        for child in &node.children {
            object.insert(child.name.clone(), kvnode_to_json_value(child));
        }
        serde_json::Value::Object(object)
    } else {
        json!(node.as_string(""))
    }
}

pub(super) fn decode_hex(value: &str) -> Option<Vec<u8>> {
    let compact = value.trim();
    if !compact.len().is_multiple_of(2) {
        return None;
    }
    let mut out = Vec::with_capacity(compact.len() / 2);
    let bytes = compact.as_bytes();
    for pair in bytes.chunks_exact(2) {
        let hi = (pair[0] as char).to_digit(16)?;
        let lo = (pair[1] as char).to_digit(16)?;
        out.push(((hi << 4) | lo) as u8);
    }
    Some(out)
}

pub(super) fn clear_pending_exception(env: &mut JNIEnv) {
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
}

pub(super) fn request_authed_service_body<F>(
    runtime: &Arc<CMClientRuntime>,
    timeout: Duration,
    build: F,
) -> Option<Vec<u8>>
where
    F: FnOnce(&CMClientCore, u64) -> Option<OutboundServiceCall>,
{
    if runtime.core().state() != ClientState::LoggedOn {
        return None;
    }
    let job_id = runtime.next_job_id();
    let call = build(runtime.core(), job_id)?;
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let body = (!job.synthetic_failure && job.eresult == 1).then_some(job.body);
            let _ = tx.send(body);
        },
        Some(timeout),
    );
    if !runtime.core().enqueue_wire(call.wire) {
        return None;
    }
    runtime.flush_outbound();
    rx.recv_timeout(timeout).ok().flatten()
}

pub(super) fn request_authed_service_success<F>(
    runtime: &Arc<CMClientRuntime>,
    timeout: Duration,
    build: F,
) -> bool
where
    F: FnOnce(&CMClientCore, u64) -> Option<OutboundServiceCall>,
{
    if runtime.core().state() != ClientState::LoggedOn {
        return false;
    }
    let job_id = runtime.next_job_id();
    let Some(call) = build(runtime.core(), job_id) else {
        return false;
    };
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let _ = tx.send(!job.synthetic_failure && job.eresult == 1);
        },
        Some(timeout),
    );
    if !runtime.core().enqueue_wire(call.wire) {
        return false;
    }
    runtime.flush_outbound();
    rx.recv_timeout(timeout).unwrap_or(false)
}

pub(super) fn request_service_method_job(
    runtime: &Arc<CMClientRuntime>,
    method: &str,
    authed: bool,
    body: Vec<u8>,
    timeout: Duration,
    cancel: Option<&AtomicBool>,
) -> Option<crate::job_manager::JobResult> {
    let job_id = runtime.next_job_id();
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let _ = tx.send(job);
        },
        Some(timeout),
    );
    let wire = runtime
        .core()
        .build_service_method_call(method, authed, job_id, &body);
    if !runtime.core().enqueue_wire(wire) {
        return None;
    }
    runtime.flush_outbound();
    recv_with_cancel(&rx, timeout, cancel)
}

pub(super) fn recv_with_cancel<T>(
    rx: &mpsc::Receiver<T>,
    timeout: Duration,
    cancel: Option<&AtomicBool>,
) -> Option<T> {
    let tick = Duration::from_millis(100);
    let mut remaining = timeout;
    loop {
        if cancel.is_some_and(|c| c.load(Ordering::Relaxed)) {
            return None;
        }
        let wait = remaining.min(tick);
        match rx.recv_timeout(wait) {
            Ok(value) => return Some(value),
            Err(mpsc::RecvTimeoutError::Timeout) => {
                if remaining <= wait {
                    return None;
                }
                remaining -= wait;
            }
            Err(mpsc::RecvTimeoutError::Disconnected) => return None,
        }
    }
}

pub(super) fn request_proto_body<F>(
    runtime: &Arc<CMClientRuntime>,
    timeout: Duration,
    build: F,
) -> Option<Vec<u8>>
where
    F: FnOnce(&CMClientCore, u64) -> Option<OutboundProtoMessage>,
{
    if runtime.core().state() != ClientState::LoggedOn {
        return None;
    }
    let job_id = runtime.next_job_id();
    let message = build(runtime.core(), job_id)?;
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let body = (!job.synthetic_failure && job.eresult > 0).then_some(job.body);
            let _ = tx.send(body);
        },
        Some(timeout),
    );
    if !runtime.core().enqueue_wire(message.wire) {
        return None;
    }
    runtime.flush_outbound();
    rx.recv_timeout(timeout).ok().flatten()
}

/// One CM proto request returning the header eresult and body; None only when no response arrived.
pub(super) fn request_proto_response<F>(
    runtime: &Arc<CMClientRuntime>,
    timeout: Duration,
    build: F,
) -> Option<(i32, Vec<u8>)>
where
    F: FnOnce(&CMClientCore, u64) -> Option<OutboundProtoMessage>,
{
    if runtime.core().state() != ClientState::LoggedOn {
        return None;
    }
    let job_id = runtime.next_job_id();
    let message = build(runtime.core(), job_id)?;
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let result = (!job.synthetic_failure).then(|| (job.eresult, job.body));
            let _ = tx.send(result);
        },
        Some(timeout),
    );
    if !runtime.core().enqueue_wire(message.wire) {
        return None;
    }
    runtime.flush_outbound();
    rx.recv_timeout(timeout).ok().flatten()
}

/// One authed service-method request returning the header eresult and body; None only when no response arrived.
pub(super) fn request_authed_service_response<F>(
    runtime: &Arc<CMClientRuntime>,
    timeout: Duration,
    build: F,
) -> Option<(i32, Vec<u8>)>
where
    F: FnOnce(&CMClientCore, u64) -> Option<OutboundServiceCall>,
{
    if runtime.core().state() != ClientState::LoggedOn {
        return None;
    }
    let job_id = runtime.next_job_id();
    let call = build(runtime.core(), job_id)?;
    let (tx, rx) = mpsc::channel();
    runtime.track_job(
        job_id,
        move |job| {
            let result = (!job.synthetic_failure).then(|| (job.eresult, job.body));
            let _ = tx.send(result);
        },
        Some(timeout),
    );
    if !runtime.core().enqueue_wire(call.wire) {
        return None;
    }
    runtime.flush_outbound();
    rx.recv_timeout(timeout).ok().flatten()
}
