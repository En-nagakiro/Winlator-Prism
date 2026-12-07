mod auth;
mod auth_qr;
mod cloud;
mod connection;
mod downloads;
mod friends;
mod handle;
mod helpers;
mod pics_licenses;
mod profiles;
mod session;
mod stats_workshop;

pub use auth::*;
pub use auth_qr::*;
pub use cloud::*;
pub use connection::*;
pub use downloads::*;
pub use friends::*;
pub use handle::JNI_OnLoad;
pub use helpers::empty_byte_array;
pub use pics_licenses::*;
pub use profiles::*;
pub use session::*;
pub use stats_workshop::*;

#[cfg(test)]
mod tests {
    #[test]
    fn auth_timeout_retains_the_failing_request_stage() {
        let job = crate::job_manager::JobResult {
            eresult: -1, error_message: "job timeout".into(), body: Vec::new(), synthetic_failure: true,
        };
        let result = super::auth::auth_result_from_job(&job, "GetPasswordRSAPublicKey");
        assert!(result.error_message.contains("GetPasswordRSAPublicKey"));
        assert!(result.error_message.contains("job timeout"));
        assert_eq!(result.eresult, -1);
    }

    use super::helpers::{parse_u32_lines, parse_u64_lines};

    #[test]
    fn parses_high_bit_token_from_signed_long_string() {
        // High-bit u64 token arrives as a negative Long string; recover unsigned.
        assert_eq!(
            parse_u64_lines("-2956503589389641226"),
            vec![15490240484319910390u64]
        );
        // Plain unsigned strings still parse unchanged.
        assert_eq!(parse_u64_lines("4984014265555654850"), vec![4984014265555654850u64]);
    }

    #[test]
    fn keeps_token_to_id_pairing_aligned_across_negatives() {
        // A dropped negative line shifts later tokens onto the wrong package.
        let ids = parse_u32_lines("305944\n322317\n304933");
        let tokens = parse_u64_lines("4984014265555654850\n-4562710670371372905\n3396749975682522332");
        assert_eq!(ids.len(), 3);
        assert_eq!(tokens.len(), 3, "no line may be dropped or pairing misaligns");
        assert_eq!(tokens[1], (-4562710670371372905i64) as u64);
        assert_eq!(tokens[2], 3396749975682522332u64);
    }

    #[test]
    fn parses_high_bit_u32_id_from_signed_int_string() {
        assert_eq!(parse_u32_lines("-1"), vec![u32::MAX]);
        assert_eq!(parse_u32_lines("601150"), vec![601150u32]);
    }

    #[test]
    fn blank_or_garbage_line_becomes_zero_without_shifting() {
        // A blank/garbage line must keep its slot (0), not drop and misalign.
        assert_eq!(parse_u64_lines("11\n\n22"), vec![11u64, 0, 22]);
        assert_eq!(parse_u32_lines("11\nxx\n22"), vec![11u32, 0, 22]);
        assert!(parse_u64_lines("").is_empty());
    }

    #[test]
    fn appinfo_json_preserves_object_key_order() {
        // The Kotlin appinfo decoder groups DLC depots positionally, so depot
        // keys must stay in source order, not be sorted (BTreeMap default).
        let mut depots = crate::vdf::KVNode::new("depots");
        for id in ["601151", "1432644", "601152"] {
            depots.children.push(crate::vdf::KVNode::new(id));
        }
        assert_eq!(
            super::helpers::kvnode_to_json_value(&depots).to_string(),
            r#"{"601151":{},"1432644":{},"601152":{}}"#
        );
    }
}
