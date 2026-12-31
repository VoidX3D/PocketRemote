import json
from pocketremote import audit


def test_audit_records_do_not_require_sensitive_fields(monkeypatch, tmp_path):
    monkeypatch.setenv("XDG_STATE_HOME", str(tmp_path))
    audit.record("login_succeeded", device_id="abc123", detail="host-admin")
    events = audit.recent_events(10)
    assert len(events) == 1
    assert events[0]["event"] == "login_succeeded"
    assert events[0]["device_id"] == "abc123"
    assert "token" not in json.dumps(events[0]).lower()


def test_audit_limit_is_bounded(monkeypatch, tmp_path):
    monkeypatch.setenv("XDG_STATE_HOME", str(tmp_path))
    for n in range(5):
        audit.record(f"event-{n}")
    assert len(audit.recent_events(2)) == 2
