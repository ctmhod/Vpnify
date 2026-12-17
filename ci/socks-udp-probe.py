#!/usr/bin/env python3
"""UDP through the app's own SOCKS port, measured from outside the phone.

A SOCKS5 UDP ASSOCIATE is the path a browser's QUIC packet takes through the tunnel: the phone engine carries the
datagram to the server, and the server carries it to the internet. Two real datagrams are sent:

  * a DNS question for example.com to 8.8.8.8:53 - any answer proves UDP goes out and comes back;
  * a QUIC version-negotiation probe to the target on port 443 - a QUIC server answers an unknown version with a
    Version Negotiation packet, which needs no TLS and no keys, so a reply proves real QUIC traffic crosses the tunnel.

Usage: socks-udp-probe.py HOST PORT TARGET [TARGET_PORT]
"""
import os
import socket
import struct
import sys
import time

def udp_associate(proxy_host, proxy_port, timeout=15.0):
    tcp = socket.create_connection((proxy_host, proxy_port), timeout=timeout)
    tcp.sendall(b"\x05\x01\x00")
    if tcp.recv(2) != b"\x05\x00":
        raise RuntimeError("the proxy refused the SOCKS handshake")
    tcp.sendall(b"\x05\x03\x00\x01\x00\x00\x00\x00\x00\x00")
    rep = tcp.recv(10)
    if len(rep) < 10:
        raise RuntimeError("short UDP ASSOCIATE reply (%d bytes)" % len(rep))
    if rep[1] != 0:
        raise RuntimeError("UDP ASSOCIATE refused, code %d" % rep[1])
    host = socket.inet_ntoa(rep[4:8])
    port = struct.unpack("!H", rep[8:10])[0]
    if host in ("0.0.0.0", ""):
        host = proxy_host
    udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    udp.settimeout(timeout)
    return tcp, udp, (host, port)

def send_through(udp, relay, target_ip, target_port, payload, timeout=15.0):
    head = b"\x00\x00\x00\x01" + socket.inet_aton(target_ip) + struct.pack("!H", target_port)
    udp.sendto(head + payload, relay)
    began = time.time()
    data, _ = udp.recvfrom(4096)
    return data, time.time() - began

def dns_query(name=b"example.com"):
    q = b"\x12\x34\x01\x00\x00\x01\x00\x00\x00\x00\x00\x00"
    for label in name.split(b"."):
        q += bytes([len(label)]) + label
    return q + b"\x00\x00\x01\x00\x01"

def quic_vn_probe():
    # Long header, fixed bit, Initial (0xc0), a version no server supports, two 8-byte ids, padded to 1200 bytes.
    p = bytes([0xC0]) + b"\x1a\x2a\x3a\x4a" + bytes([8]) + os.urandom(8) + bytes([8]) + os.urandom(8)
    return p + b"\x00" * (1200 - len(p))

def main():
    host, port = sys.argv[1], int(sys.argv[2])
    target = sys.argv[3] if len(sys.argv) > 3 else "youtube.com"
    target_port = int(sys.argv[4]) if len(sys.argv) > 4 else 443
    failures = 0
    tcp = udp = None
    try:
        tcp, udp, relay = udp_associate(host, port)
        print("UDP ASSOCIATE: relay %s:%d" % relay)

        try:
            data, secs = send_through(udp, relay, "8.8.8.8", 53, dns_query())
            rcode = data[3] & 0x0F
            answers = struct.unpack("!H", data[6:8])[0]
            if rcode == 0 and answers >= 1:
                print("DNS over UDP through the tunnel: ok, %d bytes in %.2fs, %d answer(s)" % (len(data), secs, answers))
            else:
                failures += 1
                print("DNS over UDP through the tunnel: FAILED, %d bytes, rcode %d, %d answer(s)" % (len(data), rcode, answers))
        except Exception as e:
            failures += 1
            print("DNS over UDP through the tunnel: FAILED (%s: %s)" % (type(e).__name__, e))

        try:
            ip = socket.gethostbyname(target)
            print("target %s is %s" % (target, ip))
            data, secs = send_through(udp, relay, ip, target_port, quic_vn_probe())
            version = struct.unpack("!I", data[1:5])[0] if len(data) >= 5 else None
            if version == 0:
                print("QUIC to %s:%d through the tunnel: ok, Version Negotiation, %d bytes in %.2fs" % (target, target_port, len(data), secs))
            else:
                print("QUIC to %s:%d through the tunnel: a reply of %d bytes (version field 0x%08x) in %.2fs" % (target, target_port, len(data), version or 0, secs))
        except Exception as e:
            failures += 1
            print("QUIC to %s:%d through the tunnel: FAILED (%s: %s)" % (target, target_port, type(e).__name__, e))
    except Exception as e:
        failures += 1
        print("UDP ASSOCIATE: FAILED (%s: %s)" % (type(e).__name__, e))
    finally:
        for s in (udp, tcp):
            try:
                s and s.close()
            except Exception:
                pass
    print("RESULT: %s" % ("UDP carried" if failures == 0 else "%d UDP check(s) failed" % failures))
    return 0 if failures == 0 else 1

if __name__ == "__main__":
    sys.exit(main())
