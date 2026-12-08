from __future__ import annotations

import ipaddress
import socket
from zeroconf import ServiceInfo, Zeroconf

SERVICE_TYPE = "_ledger._tcp.local."


def detect_lan_ipv4() -> str:
    """Best-effort detection of the host's primary LAN IPv4 address."""
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            sock.settimeout(0.5)
            sock.connect(("192.168.1.1", 80))
            ip = sock.getsockname()[0]
            if ip and not ip.startswith("127."):
                return ip
    except OSError:
        pass

    try:
        hostname = socket.gethostname()
        for ip in socket.gethostbyname_ex(hostname)[2]:
            if not ip.startswith("127."):
                return ip
    except OSError:
        pass

    return "127.0.0.1"


class MdnsBroadcaster:
    """Broadcasts `_ledger._tcp.local.` via zeroconf for Android NSD discovery."""

    def __init__(self, port: int, instance_name: str | None = None) -> None:
        self.port = port
        self.ip = detect_lan_ipv4()
        hostname = socket.gethostname() or "ledger-pc"
        self.instance_name = instance_name or f"Ledger-{hostname}"
        self._zeroconf: Zeroconf | None = None
        self._info: ServiceInfo | None = None

    def start(self) -> None:
        if self._zeroconf is not None:
            return
        addr_bytes = ipaddress.IPv4Address(self.ip).packed
        service_name = f"{self.instance_name}.{SERVICE_TYPE}"
        self._info = ServiceInfo(
            type_=SERVICE_TYPE,
            name=service_name,
            addresses=[addr_bytes],
            port=self.port,
            properties={b"path": b"/api", b"version": b"1"},
        )
        self._zeroconf = Zeroconf()
        self._zeroconf.register_service(self._info)

    def stop(self) -> None:
        if self._zeroconf is not None:
            try:
                if self._info is not None:
                    self._zeroconf.unregister_service(self._info)
            finally:
                self._zeroconf.close()
                self._zeroconf = None
                self._info = None
