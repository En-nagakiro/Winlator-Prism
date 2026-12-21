use crate::cdn_client::{CdnAuthTokenProvider, CdnClient, CdnManifestResult};
use crate::content_manifest::ContentManifest;
use crate::depot_config::{DepotConfigStore, DepotProgressStore, INVALID_MANIFEST_ID};
use crate::depot_writer::{write_depot_sequential, DepotWriteOptions};
use crate::pb::ccontentserverdirectory::CContentServerDirectoryServerInfo;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread;
use std::time::Duration;

pub const MAX_MANIFEST_FETCH_ATTEMPTS: usize = 5;
pub const MAX_MANIFEST_FETCH_SERVERS: usize = 12;

pub const CONFIG_DIR_NAME: &str = ".ludashi_depot";

/// `<install_dir>/.ludashi_depot`.
pub fn config_dir_path(install_dir: impl AsRef<Path>) -> PathBuf {
    install_dir.as_ref().join(CONFIG_DIR_NAME)
}

#[derive(Clone, Copy, Debug, Default, Eq, PartialEq)]
pub struct DepotSpec {
    pub depot_id: u32,
    pub manifest_id: u64,
}

#[derive(Clone, Debug, Default, Eq, PartialEq)]
pub struct ResolvedDepotSpec {
    pub depot_id: u32,
    pub manifest_id: u64,
    pub depot_key: Vec<u8>,
    pub manifest_request_code: u64,
}

#[derive(Clone, Copy, Debug, Default, Eq, PartialEq)]
pub struct DepotDownloadProgress {
    pub depot_id: u32,
    pub depot_done: u64,
    pub depot_total: u64,
    pub depots_done: u32,
    pub depots_total: u32,
    pub verifying: bool,
}

#[derive(Clone, Debug, Default, Eq, PartialEq)]
pub struct DepotDownloadResult {
    pub success: bool,
    pub error: String,
    pub bytes_written: u64,
    pub depots_completed: u32,
    pub depots_skipped: u32,
}

impl DepotDownloadResult {
    pub fn fail(error: impl Into<String>) -> Self {
        Self {
            success: false,
            error: error.into(),
            ..Default::default()
        }
    }

    pub fn ok(bytes_written: u64, depots_completed: u32, depots_skipped: u32) -> Self {
        Self {
            success: true,
            bytes_written,
            depots_completed,
            depots_skipped,
            error: String::new(),
        }
    }
}

pub fn clean_pause_marker_name(depot_id: u32, manifest_id: u64) -> String {
    format!("{depot_id}_{manifest_id}.cleanpause")
}

pub fn clean_pause_marker_path(
    config_dir: impl AsRef<Path>,
    depot_id: u32,
    manifest_id: u64,
) -> PathBuf {
    config_dir
        .as_ref()
        .join(clean_pause_marker_name(depot_id, manifest_id))
}

pub fn has_clean_pause_marker(
    config_dir: impl AsRef<Path>,
    depot_id: u32,
    manifest_id: u64,
) -> bool {
    clean_pause_marker_path(config_dir, depot_id, manifest_id).is_file()
}

pub fn write_clean_pause_marker(
    config_dir: impl AsRef<Path>,
    depot_id: u32,
    manifest_id: u64,
) -> bool {
    let path = clean_pause_marker_path(config_dir, depot_id, manifest_id);
    let Some(parent) = path.parent() else {
        return false;
    };
    if fs::create_dir_all(parent).is_err() {
        return false;
    }
    fs::write(path, manifest_id.to_string()).is_ok()
}

pub fn remove_clean_pause_marker(config_dir: impl AsRef<Path>, depot_id: u32, manifest_id: u64) {
    let _ = fs::remove_file(clean_pause_marker_path(config_dir, depot_id, manifest_id));
}

pub fn validate_download_inputs(
    install_dir: &str,
    depots: &[DepotSpec],
) -> Result<(), DepotDownloadResult> {
    if install_dir.is_empty() {
        return Err(DepotDownloadResult::fail("download: empty install dir"));
    }
    if depots.is_empty() {
        return Err(DepotDownloadResult::fail("download: no depots"));
    }
    Ok(())
}

pub fn validate_resolved_download_inputs(
    install_dir: &str,
    depots: &[ResolvedDepotSpec],
    servers: &[CContentServerDirectoryServerInfo],
) -> Result<(), DepotDownloadResult> {
    if install_dir.is_empty() {
        return Err(DepotDownloadResult::fail("download: empty install dir"));
    }
    if depots.is_empty() {
        return Err(DepotDownloadResult::fail("download: no depots"));
    }
    if servers.is_empty() {
        return Err(DepotDownloadResult::fail(
            "download: no CDN servers available",
        ));
    }
    Ok(())
}

fn is_usable_cdn_server(server: &CContentServerDirectoryServerInfo, app_id: Option<u32>) -> bool {
    if server.use_as_proxy {
        return false;
    }
    if server.host.is_empty() && server.vhost.is_empty() {
        return false;
    }
    if !server.server_type.is_empty()
        && !server.server_type.eq_ignore_ascii_case("SteamCache")
        && !server.server_type.eq_ignore_ascii_case("CDN")
    {
        return false;
    }
    if !server.allowed_app_ids.is_empty() {
        return app_id.is_some_and(|id| server.allowed_app_ids.contains(&id));
    }
    true
}

pub fn filter_usable_cdn_servers_for_app(
    servers: impl IntoIterator<Item = CContentServerDirectoryServerInfo>,
    app_id: Option<u32>,
) -> Vec<CContentServerDirectoryServerInfo> {
    // Prefer normal HTTPS servers, then normal HTTP servers. Steam China-only servers are
    // kept as a tail fallback: on mainland networks they are often the only servers returned
    // by the directory (and can be much faster), while rejected hosts are cooled down by the
    // fetch driver. Keeping them last means non-China accounts only pay for them if all
    // regular servers fail.
    let (preferred, china_fallback): (Vec<_>, Vec<_>) = servers
        .into_iter()
        .filter(|server| is_usable_cdn_server(server, app_id))
        .partition(|server| !server.steam_china_only);
    let (https, http): (Vec<_>, Vec<_>) = preferred
        .into_iter()
        .partition(|server| server.use_https());
    let (china_https, china_http): (Vec<_>, Vec<_>) = china_fallback
        .into_iter()
        .partition(|server| server.use_https());
    https
        .into_iter()
        .chain(http)
        .chain(china_https)
        .chain(china_http)
        .collect()
}

pub fn filter_usable_cdn_servers(
    servers: impl IntoIterator<Item = CContentServerDirectoryServerInfo>,
) -> Vec<CContentServerDirectoryServerInfo> {
    filter_usable_cdn_servers_for_app(servers, None)
}

pub fn prefer_cdn_servers_for_dc(
    servers: Vec<CContentServerDirectoryServerInfo>,
    dc: &str,
) -> Vec<CContentServerDirectoryServerInfo> {
    let dc = dc.trim().to_ascii_lowercase();
    if dc.is_empty() {
        return servers;
    }
    let needle = format!("-{dc}.");
    let matches = |server: &CContentServerDirectoryServerInfo| {
        server.host.to_ascii_lowercase().contains(&needle)
            || server.vhost.to_ascii_lowercase().contains(&needle)
    };
    let (preferred, rest): (Vec<_>, Vec<_>) = servers.into_iter().partition(matches);
    if preferred.is_empty() {
        return rest;
    }
    preferred.into_iter().chain(rest).collect()
}

pub fn manifest_retry_server_indices(server_count: usize, attempts: usize) -> Vec<usize> {
    if server_count == 0 {
        return Vec::new();
    }
    (0..attempts)
        .map(|attempt| attempt % server_count)
        .collect()
}

pub fn retry_backoff_millis(attempt: u32) -> u64 {
    if attempt == 0 {
        0
    } else {
        (300u64 << (attempt - 1)).min(4000)
    }
}

pub fn manifest_fetch_attempts_for_pool(server_count: usize) -> usize {
    if server_count == 0 {
        0
    } else {
        server_count.clamp(MAX_MANIFEST_FETCH_ATTEMPTS, MAX_MANIFEST_FETCH_SERVERS)
    }
}

fn fetch_manifest_with_token_retry<F>(
    depot_id: u32,
    server: &CContentServerDirectoryServerInfo,
    mut token: String,
    token_provider: Option<&CdnAuthTokenProvider>,
    mut fetch: F,
) -> CdnManifestResult
where
    F: FnMut(&str) -> CdnManifestResult,
{
    for auth_retry in 0..=1 {
        let result = fetch(&token);
        if result.ok() {
            return result;
        }
        if auth_retry == 1 || !matches!(result.http_status, 401 | 403) {
            return result;
        }
        // Chinese CDNs answer 403 without a CDN auth token. Ask the CM for a token for
        // this host and retry the same server once before rotating away from it.
        let Some(refreshed) = token_provider
            .and_then(|provider| provider.refresh_after_unauthorized(depot_id, server, &token))
        else {
            return result;
        };
        if refreshed == token {
            return result;
        }
        token = refreshed;
    }
    CdnManifestResult::default()
}

pub fn fetch_manifest_with_retry(
    cdn: &CdnClient,
    servers: &[CContentServerDirectoryServerInfo],
    depot_id: u32,
    manifest_id: u64,
    request_code: u64,
    cdn_auth_token: &str,
    token_provider: Option<&CdnAuthTokenProvider>,
    timeout: Duration,
) -> CdnManifestResult {
    if servers.is_empty() {
        return CdnManifestResult {
            error: "download: no CDN servers available".to_string(),
            ..Default::default()
        };
    }
    let attempts = manifest_fetch_attempts_for_pool(servers.len());
    let mut last = CdnManifestResult::default();
    for (attempt, server_idx) in manifest_retry_server_indices(servers.len(), attempts)
        .into_iter()
        .enumerate()
    {
        if attempt > 0 {
            let delay_ms = if attempt < servers.len() {
                if matches!(last.http_status, 401 | 403 | 404) {
                    0
                } else {
                    150
                }
            } else {
                retry_backoff_millis((attempt - servers.len() + 1) as u32)
            };
            if delay_ms > 0 {
                thread::sleep(Duration::from_millis(delay_ms));
            }
        }
        let server = &servers[server_idx];
        let mut token = token_provider
            .map(|provider| provider.token_for_server(depot_id, server))
            .unwrap_or_default();
        if token.is_empty() {
            token.push_str(cdn_auth_token);
        }
        last = fetch_manifest_with_token_retry(
            depot_id,
            server,
            token,
            token_provider,
            |token| {
                cdn.fetch_manifest(
                    server,
                    depot_id,
                    manifest_id,
                    request_code,
                    token,
                    timeout,
                )
            },
        );
        if last.ok() {
            return last;
        }
    }
    last
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum DepotResumeDecision {
    SkipInstalled,
    Download { trust_existing_chunks: bool },
}

pub fn decide_depot_resume(
    fresh: bool,
    cfg: &DepotConfigStore,
    spec: DepotSpec,
    clean_pause_marker_exists: bool,
) -> DepotResumeDecision {
    if !fresh && cfg.is_installed(spec.depot_id, spec.manifest_id) {
        DepotResumeDecision::SkipInstalled
    } else {
        DepotResumeDecision::Download {
            trust_existing_chunks: !fresh && clean_pause_marker_exists,
        }
    }
}

pub fn in_progress_manifest_id() -> u64 {
    INVALID_MANIFEST_ID
}

pub fn map_write_progress(
    depot_id: u32,
    depots_done: u32,
    depots_total: u32,
    done: u64,
    total: u64,
    verifying: bool,
) -> DepotDownloadProgress {
    DepotDownloadProgress {
        depot_id,
        depot_done: done,
        depot_total: total,
        depots_done,
        depots_total,
        verifying,
    }
}

pub type DepotProgressCallback<'a> = &'a (dyn Fn(&DepotDownloadProgress) + Sync);

/// Returns a fresh manifest request code for (depot_id, manifest_id); Steam rotates codes ~every 5 min.
pub type ManifestCodeRefresher<'a> = &'a (dyn Fn(u32, u64) -> Option<u64> + Sync);

pub fn download_resolved_depots(
    install_dir: &str,
    depots: &[ResolvedDepotSpec],
    servers: &[CContentServerDirectoryServerInfo],
    ca_bundle_path: &str,
    fresh: bool,
    max_workers: u32,
    max_process_workers: u32,
) -> DepotDownloadResult {
    download_resolved_depots_with_cancel_progress(
        install_dir,
        depots,
        servers,
        ca_bundle_path,
        fresh,
        max_workers,
        max_process_workers,
        None,
        None,
        None,
        None,
    )
}

#[allow(clippy::too_many_arguments)]
pub fn download_resolved_depots_with_cancel(
    install_dir: &str,
    depots: &[ResolvedDepotSpec],
    servers: &[CContentServerDirectoryServerInfo],
    ca_bundle_path: &str,
    fresh: bool,
    max_workers: u32,
    max_process_workers: u32,
    cancel: Option<&AtomicBool>,
) -> DepotDownloadResult {
    download_resolved_depots_with_cancel_progress(
        install_dir,
        depots,
        servers,
        ca_bundle_path,
        fresh,
        max_workers,
        max_process_workers,
        cancel,
        None,
        None,
        None,
    )
}

#[allow(clippy::too_many_arguments)]
pub fn download_resolved_depots_with_cancel_progress(
    install_dir: &str,
    depots: &[ResolvedDepotSpec],
    servers: &[CContentServerDirectoryServerInfo],
    ca_bundle_path: &str,
    fresh: bool,
    max_workers: u32,
    max_process_workers: u32,
    cancel: Option<&AtomicBool>,
    on_progress: Option<DepotProgressCallback<'_>>,
    code_refresher: Option<ManifestCodeRefresher<'_>>,
    log: Option<crate::depot_writer::DepotLogCallback<'_>>,
) -> DepotDownloadResult {
    download_resolved_depots_for_app(
        None,
        install_dir,
        depots,
        servers,
        ca_bundle_path,
        fresh,
        max_workers,
        max_process_workers,
        cancel,
        on_progress,
        code_refresher,
        log,
        None,
    )
}

#[allow(clippy::too_many_arguments)]
pub fn download_resolved_depots_for_app(
    app_id: Option<u32>,
    install_dir: &str,
    depots: &[ResolvedDepotSpec],
    servers: &[CContentServerDirectoryServerInfo],
    ca_bundle_path: &str,
    fresh: bool,
    max_workers: u32,
    max_process_workers: u32,
    cancel: Option<&AtomicBool>,
    on_progress: Option<DepotProgressCallback<'_>>,
    code_refresher: Option<ManifestCodeRefresher<'_>>,
    log: Option<crate::depot_writer::DepotLogCallback<'_>>,
    token_provider: Option<&CdnAuthTokenProvider>,
) -> DepotDownloadResult {
    if let Err(error) = validate_resolved_download_inputs(install_dir, depots, servers) {
        return error;
    }
    let usable_servers = filter_usable_cdn_servers_for_app(servers.iter().cloned(), app_id);
    if usable_servers.is_empty() {
        return DepotDownloadResult::fail("download: no usable CDN server");
    }

    if let Err(error) = fs::create_dir_all(install_dir) {
        return DepotDownloadResult::fail(format!("download: mkdir install dir: {error}"));
    }
    let config_dir = config_dir_path(install_dir);
    if let Err(error) = fs::create_dir_all(&config_dir) {
        return DepotDownloadResult::fail(format!("download: mkdir config dir: {error}"));
    }

    let mut cfg = DepotConfigStore::load(&config_dir);
    if fresh {
        // Reset only this batch's depots; a global discard would wipe earlier batches' records.
        for depot in depots {
            cfg.forget_depot(depot.depot_id);
            DepotProgressStore::remove(&config_dir, depot.depot_id, depot.manifest_id);
            remove_clean_pause_marker(&config_dir, depot.depot_id, depot.manifest_id);
        }
    }

    let cdn = CdnClient::new(ca_bundle_path);
    let mut result = DepotDownloadResult {
        success: true,
        ..Default::default()
    };

    let depots_total = depots.len() as u32;
    for (depot_index, depot) in depots.iter().enumerate() {
        if cancel.is_some_and(|cancel| cancel.load(Ordering::Relaxed)) {
            return DepotDownloadResult::fail("cancelled");
        }
        let spec = DepotSpec {
            depot_id: depot.depot_id,
            manifest_id: depot.manifest_id,
        };
        let clean_pause = has_clean_pause_marker(&config_dir, depot.depot_id, depot.manifest_id);
        if decide_depot_resume(fresh, &cfg, spec, clean_pause) == DepotResumeDecision::SkipInstalled
        {
            result.depots_skipped += 1;
            continue;
        }
        if depot.depot_key.len() != 32 {
            return DepotDownloadResult::fail(format!(
                "download: depot key unavailable for depot {}",
                depot.depot_id
            ));
        }
        if !cfg.begin_depot(depot.depot_id) {
            return DepotDownloadResult::fail(format!(
                "download: depot.config begin failed for depot {}",
                depot.depot_id
            ));
        }

        let cache_path = cfg.manifest_cache_path(depot.depot_id, depot.manifest_id);
        let raw_manifest = match read_cached_manifest(&cache_path) {
            Some(raw) => raw,
            None => {
                if cancel.is_some_and(|cancel| cancel.load(Ordering::Relaxed)) {
                    return DepotDownloadResult::fail("cancelled");
                }
                // Prefer a code obtained now; the pre-resolved one may have expired.
                let refreshed_code = code_refresher
                    .and_then(|refresh| refresh(depot.depot_id, depot.manifest_id));
                let request_code = refreshed_code.unwrap_or(depot.manifest_request_code);
                let mut manifest = fetch_manifest_with_retry(
                    &cdn,
                    &usable_servers,
                    depot.depot_id,
                    depot.manifest_id,
                    request_code,
                    "",
                    token_provider,
                    CdnClient::default_timeout(),
                );
                if !manifest.ok() {
                    // One more pass with a code obtained after the failed attempts.
                    if let Some(fresh) = code_refresher
                        .and_then(|refresh| refresh(depot.depot_id, depot.manifest_id))
                        .filter(|fresh| *fresh != request_code)
                    {
                        manifest = fetch_manifest_with_retry(
                            &cdn,
                            &usable_servers,
                            depot.depot_id,
                            depot.manifest_id,
                            fresh,
                            "",
                            token_provider,
                            CdnClient::default_timeout(),
                        );
                    }
                }
                if !manifest.ok() {
                    return DepotDownloadResult::fail(format!(
                        "download: manifest fetch failed for depot {}: {}",
                        depot.depot_id, manifest.error
                    ));
                }
                let _ = write_manifest_cache(&cache_path, &manifest.raw_manifest);
                manifest.raw_manifest
            }
        };

        let Some(mut manifest) = ContentManifest::parse(&raw_manifest) else {
            return DepotDownloadResult::fail(format!(
                "download: manifest parse failed for depot {}",
                depot.depot_id
            ));
        };
        if !manifest.decrypt_filenames(&depot.depot_key) {
            return DepotDownloadResult::fail(format!(
                "download: filename decryption failed for depot {}",
                depot.depot_id
            ));
        }

        let depot_id = depot.depot_id;
        let depots_done = depot_index as u32;
        let chunk_progress = |done: u64, total: u64, verifying: bool| {
            if let Some(on_progress) = on_progress {
                let progress = map_write_progress(
                    depot_id,
                    depots_done,
                    depots_total,
                    done,
                    total,
                    verifying,
                );
                on_progress(&progress);
            }
        };
        let chunk_progress: crate::depot_writer::DepotChunkProgressCallback =
            &chunk_progress;
        let write_result = write_depot_sequential(
            &manifest,
            &depot.depot_key,
            &cdn,
            &usable_servers,
            install_dir,
            DepotWriteOptions {
                max_workers,
                max_process_workers,
                cancel,
                on_progress: Some(chunk_progress),
                log,
                cdn_auth_token_provider: token_provider,
                ..Default::default()
            },
        );
        if !write_result.ok() {
            if write_result.resume_trust_safe {
                let _ = write_clean_pause_marker(&config_dir, depot.depot_id, depot.manifest_id);
            }
            return DepotDownloadResult::fail(format!(
                "download: depot {} write failed: {}",
                depot.depot_id, write_result.error
            ));
        }

        if !cfg.finish_depot(depot.depot_id, depot.manifest_id) {
            return DepotDownloadResult::fail(format!(
                "download: depot.config finish failed for depot {}",
                depot.depot_id
            ));
        }
        DepotProgressStore::new(&config_dir, depot.depot_id, depot.manifest_id).discard();
        remove_clean_pause_marker(&config_dir, depot.depot_id, depot.manifest_id);
        result.bytes_written += write_result.bytes_written;
        result.depots_completed += 1;
    }

    result
}

fn read_cached_manifest(path: &Path) -> Option<Vec<u8>> {
    let bytes = fs::read(path).ok()?;
    (!bytes.is_empty()).then_some(bytes)
}

fn write_manifest_cache(path: &Path, raw_manifest: &[u8]) -> bool {
    let Some(parent) = path.parent() else {
        return false;
    };
    if fs::create_dir_all(parent).is_err() {
        return false;
    }
    fs::write(path, raw_manifest).is_ok()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::content_manifest::{END_OF_MANIFEST_MAGIC, METADATA_MAGIC, PAYLOAD_MAGIC};
    use crate::proto_wire::Writer;
    use std::time::{SystemTime, UNIX_EPOCH};

    #[test]
    fn marker_names_match_cpp_format() {
        assert_eq!(clean_pause_marker_name(123, 456), "123_456.cleanpause");
    }

    #[test]
    fn clean_pause_marker_files_roundtrip() {
        let dir = temp_dir("clean_pause");
        assert!(!has_clean_pause_marker(&dir, 123, 456));
        assert!(write_clean_pause_marker(&dir, 123, 456));
        assert!(has_clean_pause_marker(&dir, 123, 456));
        assert_eq!(
            fs::read_to_string(clean_pause_marker_path(&dir, 123, 456)).unwrap(),
            "456"
        );
        remove_clean_pause_marker(&dir, 123, 456);
        assert!(!has_clean_pause_marker(&dir, 123, 456));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn filters_cdn_servers_and_keeps_china_only_as_fallback() {
        let servers = filter_usable_cdn_servers_for_app(
            [
                CContentServerDirectoryServerInfo {
                    host: "http-only.example".into(),
                    server_type: "SteamCache".into(),
                    https_support: "unavailable".into(),
                    ..Default::default()
                },
                CContentServerDirectoryServerInfo {
                    host: "https-opt.example".into(),
                    server_type: "CDN".into(),
                    https_support: "optional".into(),
                    ..Default::default()
                },
                CContentServerDirectoryServerInfo {
                    host: "app-match.example".into(),
                    server_type: "SteamCache".into(),
                    https_support: "mandatory".into(),
                    allowed_app_ids: vec![48700],
                    ..Default::default()
                },
                CContentServerDirectoryServerInfo {
                    host: "app-other.example".into(),
                    server_type: "SteamCache".into(),
                    https_support: "mandatory".into(),
                    allowed_app_ids: vec![730],
                    ..Default::default()
                },
                CContentServerDirectoryServerInfo {
                    host: "proxy.example".into(),
                    server_type: "SteamCache".into(),
                    use_as_proxy: true,
                    ..Default::default()
                },
                CContentServerDirectoryServerInfo {
                    host: "opencache.example".into(),
                    server_type: "OpenCache".into(),
                    ..Default::default()
                },
                CContentServerDirectoryServerInfo {
                    host: "china".into(),
                    steam_china_only: true,
                    ..Default::default()
                },
                CContentServerDirectoryServerInfo {
                    host: "china-https".into(),
                    server_type: "SteamCache".into(),
                    https_support: "mandatory".into(),
                    steam_china_only: true,
                    ..Default::default()
                },
                CContentServerDirectoryServerInfo {
                    host: String::new(),
                    ..Default::default()
                },
            ],
            Some(48700),
        );
        let hosts: Vec<&str> = servers.iter().map(|s| s.host.as_str()).collect();
        assert_eq!(
            hosts,
            [
                "https-opt.example",
                "app-match.example",
                "http-only.example",
                "china-https",
                "china",
            ]
        );

        let generic = filter_usable_cdn_servers([
            CContentServerDirectoryServerInfo {
                host: "ok".into(),
                ..Default::default()
            },
            CContentServerDirectoryServerInfo {
                host: "restricted".into(),
                allowed_app_ids: vec![48700],
                ..Default::default()
            },
        ]);
        assert_eq!(generic.len(), 1);
        assert_eq!(generic[0].host, "ok");

        assert_eq!(manifest_fetch_attempts_for_pool(0), 0);
        assert_eq!(manifest_fetch_attempts_for_pool(3), 5);
        assert_eq!(manifest_fetch_attempts_for_pool(9), 9);
        assert_eq!(manifest_fetch_attempts_for_pool(20), 12);
    }

    #[test]
    fn resume_decision_matches_cpp_fresh_and_installed_rules() {
        let dir = temp_dir("resume_decision");
        let mut cfg = DepotConfigStore::load(&dir);
        cfg.finish_depot(100, 555);
        let spec = DepotSpec {
            depot_id: 100,
            manifest_id: 555,
        };
        assert_eq!(
            decide_depot_resume(false, &cfg, spec, false),
            DepotResumeDecision::SkipInstalled
        );
        assert_eq!(
            decide_depot_resume(true, &cfg, spec, true),
            DepotResumeDecision::Download {
                trust_existing_chunks: false
            }
        );
        assert_eq!(
            decide_depot_resume(
                false,
                &cfg,
                DepotSpec {
                    depot_id: 100,
                    manifest_id: 777
                },
                true
            ),
            DepotResumeDecision::Download {
                trust_existing_chunks: true
            }
        );
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn region_preference_moves_matching_hosts_first_and_keeps_order() {
        let server = |host: &str| CContentServerDirectoryServerInfo {
            host: host.into(),
            ..Default::default()
        };
        let input = vec![
            server("cache1-iad1.steamcontent.com"),
            server("edge.steam-dns.top.comcast.net"),
            server("cache2-fra2.steamcontent.com"),
            server("cache9-fra2.steamcontent.com"),
        ];
        let out = prefer_cdn_servers_for_dc(input.clone(), "FRA2");
        let hosts: Vec<&str> = out.iter().map(|s| s.host.as_str()).collect();
        assert_eq!(
            hosts,
            [
                "cache2-fra2.steamcontent.com",
                "cache9-fra2.steamcontent.com",
                "cache1-iad1.steamcontent.com",
                "edge.steam-dns.top.comcast.net",
            ]
        );
        let unchanged = prefer_cdn_servers_for_dc(input.clone(), "");
        assert_eq!(unchanged, input);
        let no_match = prefer_cdn_servers_for_dc(input.clone(), "syd1");
        assert_eq!(no_match, input);
    }

    #[test]
    fn retry_rotation_and_progress_mapping_match_cpp() {
        assert_eq!(manifest_retry_server_indices(3, 5), [0, 1, 2, 0, 1]);
        assert_eq!(manifest_retry_server_indices(0, 5), Vec::<usize>::new());
        assert_eq!(retry_backoff_millis(1), 300);
        assert_eq!(retry_backoff_millis(5), 4000);
        assert_eq!(
            map_write_progress(100, 2, 4, 10, 20, true),
            DepotDownloadProgress {
                depot_id: 100,
                depot_done: 10,
                depot_total: 20,
                depots_done: 2,
                depots_total: 4,
                verifying: true
            }
        );
    }

    #[test]
    fn manifest_403_requests_cdn_auth_token_and_retries_same_server() {
        use crate::cdn_client::CdnAuthToken;
        use std::sync::atomic::{AtomicUsize, Ordering};
        use std::sync::Arc;

        let token_calls = Arc::new(AtomicUsize::new(0));
        let token_calls_for_fetcher = Arc::clone(&token_calls);
        let provider = CdnAuthTokenProvider::new(480, move |app, depot, host| {
            assert_eq!(app, 480);
            assert_eq!(depot, 100);
            assert_eq!(host, "cache1-hkg1.steamcontent.com");
            token_calls_for_fetcher.fetch_add(1, Ordering::SeqCst);
            Some(CdnAuthToken {
                token: "?auth=fresh".into(),
                expiration_time: 0,
            })
        });
        let server = CContentServerDirectoryServerInfo {
            host: "cache1-hkg1.steamcontent.com".into(),
            https_support: "mandatory".into(),
            ..Default::default()
        };
        // *.steamcontent.com hosts are not asked for a token up front; the 403 does that.
        let initial = provider.token_for_server(100, &server);
        assert!(initial.is_empty());
        assert_eq!(token_calls.load(Ordering::SeqCst), 0);

        let fetches = Arc::new(AtomicUsize::new(0));
        let mut seen_tokens = Vec::new();
        let result = fetch_manifest_with_token_retry(
            100,
            &server,
            initial,
            Some(&provider),
            |token| {
                seen_tokens.push(token.to_string());
                if fetches.fetch_add(1, Ordering::SeqCst) == 0 {
                    CdnManifestResult {
                        http_status: 403,
                        error: "non-200 HTTP status (403)".into(),
                        ..Default::default()
                    }
                } else {
                    CdnManifestResult {
                        raw_manifest: b"manifest".to_vec(),
                        http_status: 200,
                        ..Default::default()
                    }
                }
            },
        );
        assert!(result.ok(), "{}", result.error);
        assert_eq!(result.raw_manifest, b"manifest");
        assert_eq!(seen_tokens, vec!["".to_string(), "?auth=fresh".to_string()]);
        assert_eq!(fetches.load(Ordering::SeqCst), 2);
        assert_eq!(token_calls.load(Ordering::SeqCst), 1);
    }

    #[test]
    fn manifest_403_retries_once_with_stale_token_then_returns_error() {
        use crate::cdn_client::CdnAuthToken;
        use std::sync::atomic::{AtomicUsize, Ordering};
        use std::sync::Arc;

        let token_calls = Arc::new(AtomicUsize::new(0));
        let token_calls_for_fetcher = Arc::clone(&token_calls);
        let provider = CdnAuthTokenProvider::new(480, move |_app, _depot, host| {
            assert_eq!(host, "dl.steam.clngaa.com");
            let n = token_calls_for_fetcher.fetch_add(1, Ordering::SeqCst) + 1;
            Some(CdnAuthToken {
                token: format!("?auth=tok{n}"),
                expiration_time: 0,
            })
        });
        let server = CContentServerDirectoryServerInfo {
            host: "dl.steam.clngaa.com".into(),
            https_support: "unavailable".into(),
            ..Default::default()
        };
        let initial = provider.token_for_server(100, &server);
        assert_eq!(initial, "?auth=tok1");

        let fetches = Arc::new(AtomicUsize::new(0));
        let mut seen_tokens = Vec::new();
        let result = fetch_manifest_with_token_retry(
            100,
            &server,
            initial,
            Some(&provider),
            |token| {
                seen_tokens.push(token.to_string());
                fetches.fetch_add(1, Ordering::SeqCst);
                CdnManifestResult {
                    http_status: 403,
                    error: "non-200 HTTP status (403)".into(),
                    ..Default::default()
                }
            },
        );
        assert!(!result.ok());
        assert_eq!(result.http_status, 403);
        assert_eq!(
            seen_tokens,
            vec!["?auth=tok1".to_string(), "?auth=tok2".to_string()]
        );
        assert_eq!(fetches.load(Ordering::SeqCst), 2);
        assert_eq!(token_calls.load(Ordering::SeqCst), 2);
    }

    #[test]
    fn validates_download_inputs() {
        assert_eq!(
            validate_download_inputs("", &[DepotSpec::default()])
                .unwrap_err()
                .error,
            "download: empty install dir"
        );
        assert_eq!(
            validate_download_inputs("/tmp/app", &[]).unwrap_err().error,
            "download: no depots"
        );
        assert!(validate_download_inputs("/tmp/app", &[DepotSpec::default()]).is_ok());
        assert_eq!(in_progress_manifest_id(), INVALID_MANIFEST_ID);
    }

    #[test]
    fn validates_resolved_inputs_and_filters_servers() {
        assert_eq!(
            validate_resolved_download_inputs("", &[ResolvedDepotSpec::default()], &[])
                .unwrap_err()
                .error,
            "download: empty install dir"
        );
        assert_eq!(
            validate_resolved_download_inputs("/tmp/app", &[], &[])
                .unwrap_err()
                .error,
            "download: no depots"
        );
        assert_eq!(
            validate_resolved_download_inputs("/tmp/app", &[ResolvedDepotSpec::default()], &[])
                .unwrap_err()
                .error,
            "download: no CDN servers available"
        );
    }

    #[test]
    fn resolved_download_uses_cached_manifest_and_records_install() {
        let dir = temp_dir("resolved_download_cached_manifest");
        let config_dir = config_dir_path(&dir);
        assert_eq!(config_dir, dir.join(".ludashi_depot"));
        fs::create_dir_all(&config_dir).unwrap();
        let raw_manifest = raw_layout_manifest(100, 555, "empty.bin", 5);
        fs::write(config_dir.join("100_555.manifest"), raw_manifest).unwrap();

        let result = download_resolved_depots(
            dir.to_str().unwrap(),
            &[ResolvedDepotSpec {
                depot_id: 100,
                manifest_id: 555,
                depot_key: vec![1u8; 32],
                manifest_request_code: 0,
            }],
            &[CContentServerDirectoryServerInfo {
                host: "cdn.example".into(),
                https_support: "mandatory".into(),
                ..Default::default()
            }],
            "",
            false,
            4,
            4,
        );

        assert!(result.success, "{}", result.error);
        assert_eq!(result.depots_completed, 1);
        assert_eq!(result.depots_skipped, 0);
        assert_eq!(fs::metadata(dir.join("empty.bin")).unwrap().len(), 5);
        let cfg = DepotConfigStore::load(&config_dir);
        assert!(cfg.is_installed(100, 555));

        let skipped = download_resolved_depots(
            dir.to_str().unwrap(),
            &[ResolvedDepotSpec {
                depot_id: 100,
                manifest_id: 555,
                depot_key: vec![1u8; 32],
                manifest_request_code: 0,
            }],
            &[CContentServerDirectoryServerInfo {
                host: "cdn.example".into(),
                https_support: "mandatory".into(),
                ..Default::default()
            }],
            "",
            false,
            4,
            4,
        );
        assert!(skipped.success);
        assert_eq!(skipped.depots_completed, 0);
        assert_eq!(skipped.depots_skipped, 1);
        let _ = fs::remove_dir_all(&dir);
    }

    fn temp_dir(name: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "ludashisteam_downloader_{name}_{}",
            SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        let _ = fs::remove_dir_all(&dir);
        dir
    }

    fn raw_layout_manifest(depot_id: u32, manifest_id: u64, filename: &str, size: u64) -> Vec<u8> {
        let mut file_body = Vec::new();
        {
            let mut writer = Writer::new(&mut file_body);
            writer.string_field(1, filename);
            writer.uint64_field(2, size);
        }

        let mut payload = Vec::new();
        Writer::new(&mut payload).submessage_field(1, &file_body);

        let mut metadata = Vec::new();
        {
            let mut writer = Writer::new(&mut metadata);
            writer.uint32_field(1, depot_id);
            writer.uint64_field(2, manifest_id);
            writer.bool_field_force(4, false);
        }

        let mut raw = Vec::new();
        push_section(&mut raw, PAYLOAD_MAGIC, &payload);
        push_section(&mut raw, METADATA_MAGIC, &metadata);
        raw.extend_from_slice(&END_OF_MANIFEST_MAGIC.to_le_bytes());
        raw
    }

    fn push_section(out: &mut Vec<u8>, magic: u32, body: &[u8]) {
        out.extend_from_slice(&magic.to_le_bytes());
        out.extend_from_slice(&(body.len() as u32).to_le_bytes());
        out.extend_from_slice(body);
    }
}
