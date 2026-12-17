#!/usr/bin/env python3
"""One download and two pages at the same time, through the app's own SOCKS port.

This is the case that used to break: while a large file is coming down, a page opened in another tab has to start at
once. Each connection is a real TLS session to a real site, so the numbers are what a browser would see.

Usage: socks-tcp-test.py HOST PORT
"""
import socket
import ssl
import struct
import sys
import threading
import time

def recv_exact(s, n):
    """A proxy reply can arrive in pieces, so the exact number of bytes is what gets read."""
    buf = b""
    while len(buf) < n:
        chunk = s.recv(n - len(buf))
        if not chunk:
            raise RuntimeError("the proxy closed the connection after %d of %d bytes" % (len(buf), n))
        buf += chunk
    return buf

def socks_connect(host, port, target, target_port, timeout=30.0):
    s = socket.create_connection((host, port), timeout=timeout)
    s.sendall(b"\x05\x01\x00")
    hello = recv_exact(s, 2)
    if hello != b"\x05\x00":
        raise RuntimeError("the proxy answered the SOCKS handshake with %s" % hello.hex())
    name = target.encode()
    s.sendall(b"\x05\x01\x00\x03" + bytes([len(name)]) + name + struct.pack("!H", target_port))
    rep = recv_exact(s, 10)
    if rep[1] != 0:
        raise RuntimeError("the proxy refused %s:%d (code %d)" % (target, target_port, rep[1]))
    return s

def fetch(host, port, target, path, limit, results, key):
    began = time.time()
    try:
        raw = socks_connect(host, port, target, 443)
        ctx = ssl.create_default_context()
        tls = ctx.wrap_socket(raw, server_hostname=target)
        tls.sendall(("GET %s HTTP/1.1\r\nHost: %s\r\nUser-Agent: Vpnify-test\r\nConnection: close\r\n\r\n"
                     % (path, target)).encode())
        first = tls.recv(1)
        status = b""
        buf = b""
        got = 0
        while True:
            chunk = tls.recv(65536)
            if not chunk:
                break
            if got == 0:
                buf = chunk
                status = chunk.split(b"\r\n", 1)[0].decode("latin-1", "replace")
            got += len(chunk)
            if got >= limit:
                break
        results[key] = {"ok": got > 0, "bytes": got, "secs": time.time() - began, "status": status}
        try:
            tls.close()
        except Exception:
            pass
    except Exception as e:
        results[key] = {"ok": False, "bytes": 0, "secs": time.time() - began, "error": "%s: %s" % (type(e).__name__, e)}

def main():
    host, port = sys.argv[1], int(sys.argv[2])
    results = {}
    began = time.time()
    # The download first, then the two pages two seconds later, so they overlap the transfer.
    download = threading.Thread(target=fetch, args=(host, port, "speed.cloudflare.com", "/__down?bytes=5000000", 5_000_000, results, "download"))
    download.start()
    time.sleep(2.0)
    pages = []
    for target in ("github.com", "www.youtube.com"):
        t = threading.Thread(target=fetch, args=(host, port, target, "/", 60_000, results, target))
        t.start()
        pages.append(t)
    download.join(180)
    for t in pages:
        t.join(120)
    for key in ("download", "github.com", "www.youtube.com"):
        r = results.get(key)
        if not r:
            print("%-18s no result" % key)
            continue
        if r["ok"]:
            print("%-18s %s  %d bytes in %.1fs" % (key, r.get("status", ""), r["bytes"], r["secs"]))
        else:
            print("%-18s FAILED  %s" % (key, r.get("error", "no bytes")))
    total = time.time() - began
    ok = all(results.get(k, {}).get("ok") for k in ("download", "github.com", "www.youtube.com"))
    if ok:
        print("RESULT: the download and both pages carried at the same time (%.1fs)" % total)
    else:
        print("RESULT: something did not carry (%.1fs)" % total)
    return 0 if ok else 1

if __name__ == "__main__":
    sys.exit(main())
