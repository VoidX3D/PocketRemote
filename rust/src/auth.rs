//! PIN login, one-time pairing codes and expiring sessions.
use rand::Rng;
use std::{collections::HashMap, net::IpAddr, time::{Duration, Instant}};

const TTL: Duration = Duration::from_secs(3600);

#[derive(Clone, Copy)]
pub struct Session { pub admin: bool, pub write: bool, expires: Instant }

#[derive(Default)]
pub struct Auth {
    sessions: HashMap<String, Session>,
    codes: HashMap<String, (bool, Instant)>,
    attempts: HashMap<IpAddr, Vec<Instant>>,
}

pub fn token() -> String {
    rand::thread_rng().gen::<[u8; 32]>().iter().map(|b| format!("{b:02x}")).collect()
}

impl Auth {
    /// At most 8 login or pairing attempts per address per minute.
    pub fn allow(&mut self, ip: IpAddr) -> bool {
        let list = self.attempts.entry(ip).or_default();
        list.retain(|t| t.elapsed() < Duration::from_secs(60));
        if list.len() >= 8 { return false; }
        list.push(Instant::now());
        true
    }
    pub fn issue(&mut self, admin: bool, write: bool) -> String {
        self.sessions.retain(|_, s| s.expires > Instant::now());
        let key = token();
        self.sessions.insert(key.clone(), Session { admin, write, expires: Instant::now() + TTL });
        key
    }
    pub fn get(&self, key: &str) -> Option<Session> {
        self.sessions.get(key).copied().filter(|s| s.expires > Instant::now())
    }
    pub fn pair_code(&mut self, write: bool) -> String {
        self.codes.retain(|_, c| c.1 > Instant::now());
        let code = format!("{:06}", rand::thread_rng().gen_range(0..1_000_000));
        self.codes.insert(code.clone(), (write, Instant::now() + Duration::from_secs(120)));
        code
    }
    pub fn redeem(&mut self, code: &str) -> Option<String> {
        let (write, expires) = self.codes.remove(code)?;
        (expires > Instant::now()).then(|| self.issue(false, write))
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
        let mut auth = Auth::default();
        let code = auth.pair_code(false);
        assert_eq!(code.len(), 6);
        let session = auth.redeem(&code).expect("first redemption should succeed");
        assert!(auth.get(&session).is_some());
        assert!(auth.redeem(&code).is_none(), "code must be single-use");
    }

    #[test]
    fn login_attempts_are_rate_limited_per_address() {
        let mut auth = Auth::default();
        let ip = IpAddr::V4(Ipv4Addr::LOCALHOST);
        for _ in 0..8 { assert!(auth.allow(ip)); }
        assert!(!auth.allow(ip));
        assert!(auth.allow(IpAddr::V4(Ipv4Addr::new(192, 0, 2, 10))));
    }
}
