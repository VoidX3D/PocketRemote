from pocketremote.__main__ import main


def test_cli_generate_pin(capsys):
    assert main(["--generate-pin"]) == 0
    pin = capsys.readouterr().out.strip()
    assert len(pin) >= 32


def test_cli_rejects_invalid_port(capsys, monkeypatch):
    monkeypatch.setenv("POCKETREMOTE_PIN", "test-pin-that-is-long-enough")
    assert main(["--port", "70000", "--check-config"]) == 2
    assert "between 1 and 65535" in capsys.readouterr().err


def test_cli_config_does_not_print_pin(capsys, monkeypatch, tmp_path):
    monkeypatch.setenv("POCKETREMOTE_PIN", "secret-test-pin-value-123456")
    monkeypatch.setenv("POCKETREMOTE_SHARE", str(tmp_path / "share"))
    assert main(["--check-config", "--host", "127.0.0.1", "--port", "18765"]) == 0
    output = capsys.readouterr().out
    assert "127.0.0.1:18765" in output
    assert "secret-test-pin-value-123456" not in output
