#!/usr/bin/env python3
"""Test du relais web : contrôle d'origine des WebSocket, flux N2K transmis à la page.
Lancé par ctest, ou : python3 web/test_relay.py"""
import os
import socket
import subprocess
import sys
import threading
import time

HERE = os.path.dirname(os.path.abspath(__file__))
LINE = b"12:28:50.937 R 09F11204 FF 38 64 00 00 A3 FE FC\r\n"


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def source(srv):
    """Source YDRAW minimale : une ligne toutes les 100 ms."""
    def feed(c):
        try:
            while True:
                c.sendall(LINE)
                time.sleep(0.1)
        except OSError:
            c.close()
    while True:
        c, _ = srv.accept()
        threading.Thread(target=feed, args=(c,), daemon=True).start()


def upgrade(port, path, origin, host):
    """Demande de WebSocket : (ligne de statut, début du flux)."""
    with socket.create_connection(("127.0.0.1", port), 5) as s:
        s.settimeout(5)
        s.sendall((f"GET {path} HTTP/1.1\r\nHost: {host}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                   "Sec-WebSocket-Key: dGVzdA==\r\nSec-WebSocket-Version: 13\r\n"
                   + (f"Origin: {origin}\r\n" if origin is not None else "") + "\r\n").encode())
        buf = s.recv(4096)
        end = time.time() + 5
        while b" 101 " in buf[:20] and path == "/n2k" and b"09F11204" not in buf and time.time() < end:
            buf += s.recv(4096)
        return buf.split(b"\r\n")[0].decode(), buf


def main():
    srv = socket.create_server(("127.0.0.1", 0))
    threading.Thread(target=source, args=(srv,), daemon=True).start()
    port = free_port()
    p = subprocess.Popen([sys.executable, os.path.join(HERE, "relay.py"), "--bind", "127.0.0.1", "--nav", "0",
                          "--http", str(port), "--n2k", f"127.0.0.1:{srv.getsockname()[1]}"],
                         stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    fails = 0
    try:
        for _ in range(50):
            try:
                socket.create_connection(("127.0.0.1", port), 1).close()
                break
            except OSError:
                time.sleep(0.1)
        host = f"192.168.1.10:{port}"
        cases = [(f"http://{host}", "101"), (f"https://{host}", "101"), (None, "101"),
                 ("http://site-tiers.example", "403"), (f"http://192.168.1.10:{port + 1}", "403"),
                 ("null", "403"), ("", "403")]
        for path in ("/n2k", "/nav"):
            for origin, want in cases:
                status, buf = upgrade(port, path, origin, host)
                ok = want in status and (want != "101" or path == "/nav" or b"09F11204" in buf)
                fails += not ok
                print("ok    " if ok else "ÉCHEC ", path, origin, "→", status)
    finally:
        p.terminate()
        p.wait()
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
