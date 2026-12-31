from pocketremote.network_info import get_network_info


def test_network_info_is_bounded_and_read_only_shape():
    info = get_network_info()
    assert isinstance(info["dns_nameservers"], list)
    assert len(info["dns_nameservers"]) <= 8
    assert "installed" in info["tailscale"]
    assert "installed" in info["docker"]
