//! Environment-driven server configuration with safe bounds.
use rand::Rng;
use std::env;

#[derive(Clone, Debug)]
pub struct Settings {
    pub host: String,
    pub port: u16,
    pub pin: String,
    pub fps: u32,
    pub max_width: u32,
    pub jpeg_quality: u32,
    pub session_ttl: u64,
}

fn env_string(name: &str, default: &str) -> String {
    env::var(name).unwrap_or_else(|_| default.to_string())
}

pub fn bounded_int(name: &str, default: i64, low: i64, high: i64) -> i64 {
    let value = env::var(name)
        .ok()
        .and_then(|v| v.trim().parse::<i64>().ok())
        .unwrap_or(default);
    value.clamp(low, high)
}

fn temporary_pin() -> String {
    let mut rng = rand::thread_rng();
    (0..24)
        .map(|_| format!("{:02x}", rng.gen::<u8>()))
        .collect()
}

impl Settings {
    pub fn from_env_with(announce_pin: bool) -> Self {
        let placeholder = "replace-this-with-a-long-random-secret";
        let pin = match env::var("POCKETREMOTE_PIN") {
            Ok(value) if !value.is_empty() && value != placeholder => value,
            _ => {
                let pin = temporary_pin();
                if announce_pin {
                    println!(
                        "No persistent POCKETREMOTE_PIN set. Temporary PocketRemote PIN: {pin}"
                    );
                }
                pin
            }
        };
        if pin.chars().count() < 12 {
            eprintln!("Warning: POCKETREMOTE_PIN is shorter than 12 characters.");
        }
        Self {
            host: env_string("POCKETREMOTE_HOST", "127.0.0.1"),
            port: bounded_int("POCKETREMOTE_PORT", 8765, 1, 65535) as u16,
            pin,
            fps: bounded_int("POCKETREMOTE_FPS", 8, 1, 20) as u32,
            max_width: bounded_int("POCKETREMOTE_MAX_WIDTH", 1440, 480, 2560) as u32,
            jpeg_quality: bounded_int("POCKETREMOTE_JPEG_QUALITY", 65, 20, 90) as u32,
            session_ttl: bounded_int("POCKETREMOTE_SESSION_TTL", 3600, 60, 86400) as u64,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bounds_clamp_values() {
        assert_eq!(bounded_int("POCKETREMOTE_TEST_MISSING", 8, 1, 20), 8);
        env::set_var("POCKETREMOTE_TEST_BOUNDS", "999");
        assert_eq!(bounded_int("POCKETREMOTE_TEST_BOUNDS", 8, 1, 20), 20);
        env::set_var("POCKETREMOTE_TEST_BOUNDS", "0");
        assert_eq!(bounded_int("POCKETREMOTE_TEST_BOUNDS", 8, 1, 20), 1);
        env::set_var("POCKETREMOTE_TEST_BOUNDS", "not-a-number");
        assert_eq!(bounded_int("POCKETREMOTE_TEST_BOUNDS", 8, 1, 20), 8);
        env::remove_var("POCKETREMOTE_TEST_BOUNDS");
    }

    #[test]
    fn temporary_pins_are_long_and_random() {
        let a = temporary_pin();
        let b = temporary_pin();
        assert!(a.len() >= 32);
        assert_ne!(a, b);
    }
}
