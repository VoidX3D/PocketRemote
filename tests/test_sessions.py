from pocketremote.sessions import SessionStore


def test_pair_code_is_one_time_and_role_is_preserved():
    store = SessionStore(ttl=600)
    pairing = store.pair_code("viewer")
    token = store.redeem(pairing["code"], "Android")
    assert token
    assert store.sessions[token]["device"] == "Android"
    assert store.sessions[token]["role"] == "viewer"
    assert store.sessions[token]["admin"] is False
    assert store.redeem(pairing["code"], "Second device") is None


def test_pin_session_is_host_admin():
    store = SessionStore(ttl=600)
    token = store.issue("Laptop", "controller", admin=True)
    assert store.valid(token)
    assert store.sessions[token]["admin"] is True


def test_invalid_pairing_code_does_not_create_session():
    store = SessionStore(ttl=600)
    assert store.redeem("000000", "Phone") is None
    assert not store.sessions


def test_admin_can_revoke_paired_device_but_not_host_session():
    store = SessionStore(ttl=600)
    host = store.issue("Laptop", "controller", admin=True)
    code = store.pair_code("controller")["code"]
    paired = store.redeem(code, "Phone")
    host_id = store.sessions[host]["id"]
    paired_id = store.sessions[paired]["id"]
    assert store.revoke(paired_id)
    assert paired not in store.sessions
    assert not store.revoke(host_id)
    assert host in store.sessions


def test_active_session_uses_sliding_idle_timeout_with_24_hour_cap(monkeypatch):
    import pocketremote.sessions as sessions_module
    clock = {"mono": 100.0, "wall": 1000.0}
    monkeypatch.setattr(sessions_module.time, "monotonic", lambda: clock["mono"])
    monkeypatch.setattr(sessions_module.time, "time", lambda: clock["wall"])
    store = SessionStore(ttl=60)
    token = store.issue("Phone")
    first_expiry = store.sessions[token]["expires"]
    clock["mono"] += 50
    clock["wall"] += 50
    assert store.valid(token)
    assert store.sessions[token]["expires"] > first_expiry
    clock["mono"] = store.sessions[token]["hard_expires"] + 1
    assert not store.valid(token)
