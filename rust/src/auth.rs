//! PIN login, one-time pairing codes, device registry and expiring sessions.
use rand::Rng;
use serde_json::{json, Value};
use std::{
    collections::HashMap,
    net::IpAddr,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

#[derive(Clone)]
pub struct Session {
    pub id: String,
    pub device: String,
    pub role: String,
    pub admin: bool,
    pub created: u64,
    pub last_seen: u64,
    expires: Instant,
    hard_expires: Instant,
}

impl Session {
    /// Admins and paired controllers may drive the desktop and write to the library.
    pub fn can_control(&self) -> bool {
        self.admin || self.role == "controller"
    }
}

pub struct Auth {
    ttl: Duration,
    sessions: HashMap<String, Session>,
    codes: HashMap<String, (String, Instant)>,
    attempts: HashMap<IpAddr, Vec<Instant>>,
}

pub fn token() -> String {
    rand::thread_rng()
        .gen::<[u8; 32]>()
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect()
}

fn short_token(bytes: usize) -> String {
    (0..bytes)
        .map(|_| format!("{:02x}", rand::thread_rng().gen::<u8>()))
        .collect()
}

fn epoch_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

/// Collapse whitespace, bound the length and fall back to a safe label.
pub fn safe_label(value: Option<&str>, missing_default: &str) -> String {
    let raw = value.unwrap_or(missing_default);
    let collapsed: String = raw.split_whitespace().collect::<Vec<_>>().join(" ");
    let short: String = collapsed.chars().take(40).collect();
    if short.is_empty() {
        "Browser".to_string()
    } else {
        short
    }
}

impl Auth {
    pub fn new(ttl_secs: u64) -> Self {
        Self {
            ttl: Duration::from_secs(ttl_secs),
            sessions: HashMap::new(),
            codes: HashMap::new(),
            attempts: HashMap::new(),
        }
    }

    pub fn ttl_secs(&self) -> u64 {
        self.ttl.as_secs()
    }

    /// At most 8 login or pairing attempts per address per minute.
    pub fn allow(&mut self, ip: IpAddr) -> bool {
        let list = self.attempts.entry(ip).or_default();
        list.retain(|t| t.elapsed() < Duration::from_secs(60));
        if list.len() >= 8 {
            return false;
        }
        list.push(Instant::now());
        true
    }

    pub fn issue(&mut self, device: &str, role: &str, admin: bool) -> String {
        self.prune();
        let key = token();
        let now = epoch_secs();
        let id = short_token(4);
        let created = Instant::now();
        self.sessions.insert(
            key.clone(),
            Session {
                id,
                device: safe_label(Some(device), "Browser"),
                role: role.to_string(),
                admin,
                created: now,
                last_seen: now,
                expires: created + self.ttl,
                hard_expires: created + Duration::from_secs(86_400),
            },
        );
        key
    }

    /// Return a live session, sliding its idle expiry up to a strict 24-hour cap.
    pub fn valid(&mut self, key: &str) -> Option<Session> {
        let now = Instant::now();
        let expired = match self.sessions.get(key) {
            None => return None,
            Some(session) => session.expires <= now || session.hard_expires <= now,
        };
        if expired {
            self.sessions.remove(key);
            return None;
        }
        let session = self.sessions.get_mut(key)?;
        session.expires = (now + self.ttl).min(session.hard_expires);
        session.last_seen = epoch_secs();
        Some(session.clone())
    }

    pub fn pair_code(&mut self, role: &str) -> String {
        self.prune();
        let mut code = format!("{:06}", rand::thread_rng().gen_range(0..1_000_000));
        while self.codes.contains_key(&code) {
            code = format!("{:06}", rand::thread_rng().gen_range(0..1_000_000));
        }
        self.codes.insert(
            code.clone(),
            (role.to_string(), Instant::now() + Duration::from_secs(120)),
        );
        code
    }

    pub fn redeem(&mut self, code: &str, device: &str) -> Option<(String, String)> {
        let (role, expires) = self.codes.remove(code)?;
        if expires <= Instant::now() {
            return None;
        }
        let token = self.issue(device, &role, false);
        Some((token, role))
    }

    pub fn devices(&mut self) -> Vec<Value> {
        self.prune();
        let mut out: Vec<Value> = self
            .sessions
            .values()
            .map(|s| {
                json!({
                    "id": s.id,
                    "device": s.device,
                    "role": s.role,
                    "admin": s.admin,
                    "created": s.created,
                    "last_seen": s.last_seen,
                })
            })
            .collect();
        out.sort_by(|a, b| a["created"].as_u64().cmp(&b["created"].as_u64()));
        out
    }

    /// Revoke a paired device. Host administrator sessions cannot be revoked.
    pub fn revoke(&mut self, device_id: &str) -> bool {
        let key = self
            .sessions
            .iter()
            .find(|(_, s)| s.id == device_id && !s.admin)
            .map(|(k, _)| k.clone());
        match key {
            Some(k) => {
                self.sessions.remove(&k);
                true
            }
            None => false,
        }
    }

    pub fn prune(&mut self) {
        let now = Instant::now();
        self.sessions.retain(|_, s| s.expires > now);
        self.codes.retain(|_, c| c.1 > now);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::{IpAddr, Ipv4Addr};

    #[test]
    fn tokens_are_high_entropy_hex_strings() {
        let value = token();
        assert_eq!(value.len(), 64);
        assert!(value.bytes().all(|b| b.is_ascii_hexdigit()));
        assert_ne!(value, token());
    }

    #[test]
    fn pairing_code_is_single_use_and_expires() {
        let mut auth = Auth::new(3600);
        let code = auth.pair_code("viewer");
        assert_eq!(code.len(), 6);
        let (session, role) = auth
            .redeem(&code, "Phone")
            .expect("first redemption should succeed");
        assert_eq!(role, "viewer");
        assert!(auth.valid(&session).is_some());
        assert!(
            auth.redeem(&code, "Phone").is_none(),
            "code must be single-use"
        );
    }

    #[test]
    fn login_attempts_are_rate_limited_per_address() {
        let mut auth = Auth::new(3600);
        let ip = IpAddr::V4(Ipv4Addr::LOCALHOST);
        for _ in 0..8 {
            assert!(auth.allow(ip));
        }
        assert!(!auth.allow(ip));
        assert!(auth.allow(IpAddr::V4(Ipv4Addr::new(192, 0, 2, 10))));
    }

    #[test]
    fn devices_can_be_listed_and_revoked_but_not_admin() {
        let mut auth = Auth::new(3600);
        let admin = auth.issue("Laptop", "controller", true);
        let phone = auth.issue("Phone", "controller", false);
        let devices = auth.devices();
        assert_eq!(devices.len(), 2);
        let admin_id = auth.valid(&admin).unwrap().id;
        let phone_id = auth.valid(&phone).unwrap().id;
        assert!(!auth.revoke(&admin_id), "admin session must survive");
        assert!(auth.revoke(&phone_id));
        assert!(auth.valid(&phone).is_none());
        assert!(auth.valid(&admin).is_some());
    }

    #[test]
    fn session_expiry_is_enforced() {
        let mut auth = Auth::new(0);
        let key = auth.issue("Phone", "viewer", false);
        std::thread::sleep(Duration::from_millis(2));
        assert!(auth.valid(&key).is_none());
        assert!(auth.devices().is_empty());
    }

    #[test]
    fn labels_are_sanitized_and_bounded() {
        assert_eq!(safe_label(Some("  My   Phone \n"), "Browser"), "My Phone");
        assert_eq!(safe_label(Some(""), "Phone"), "Browser");
        assert_eq!(safe_label(None, "Phone"), "Phone");
        let long = "x".repeat(60);
        assert_eq!(safe_label(Some(&long), "Browser").chars().count(), 40);
    }
}
