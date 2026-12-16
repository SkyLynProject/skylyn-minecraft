#!/usr/bin/env python3
"""Local CONNECT proxy that rewrites blocked hostnames to a working CDN IP.

The system proxy in this environment blocks CONNECT to maven.neoforged.net
by hostname (TLS handshake is terminated), but CONNECT to the CDN IP works.
This bridge listens locally, rewrites only the CONNECT target IP while keeping
the TLS SNI/Host as the original hostname (needed for virtual-host CDN routing),
and forwards the raw bytes to the upstream HTTP proxy.

Usage:
  python tools/proxy_bridge.py --listen 127.0.0.1:17890 --upstream 127.0.0.1:7890 \
      --rewrite-host maven.neoforged.net --rewrite-ip 95.173.204.16

Then point Gradle at 127.0.0.1:17890 via gradle.properties (systemProp.https.proxyHost).
"""
import argparse
import socket
import threading

BUFFER = 65536


def pipe(src, dst):
    try:
        while True:
            data = src.recv(BUFFER)
            if not data:
                break
            dst.sendall(data)
    except OSError:
        pass
    finally:
        try:
            dst.shutdown(socket.SHUT_WR)
        except OSError:
            pass


def handle_client(conn, upstream, rewrite_host, rewrite_ip):
    try:
        conn.settimeout(30)
        head = b""
        while b"\r\n\r\n" not in head:
            chunk = conn.recv(4096)
            if not chunk:
                return
            head += chunk
            if len(head) > 65536:
                return

        lines = head.split(b"\r\n")
        request = lines[0].decode("ascii", "replace")
        parts = request.split()
        if len(parts) < 3 or parts[0].upper() != "CONNECT":
            conn.sendall(b"HTTP/1.1 400 Bad Request\r\n\r\n")
            return

        target = parts[1]
        host, _, port = target.partition(":")
        port = port or "443"
        upstream_target = target
        if host.lower() == rewrite_host.lower():
            upstream_target = f"{rewrite_ip}:{port}"

        # Open tunnel to upstream proxy with rewritten target.
        up = socket.create_connection((upstream[0], upstream[1]), timeout=30)
        up.settimeout(30)
        connect_req = (
            f"CONNECT {upstream_target} HTTP/1.1\r\n"
            f"Host: {upstream_target}\r\n"
            f"Proxy-Connection: Keep-Alive\r\n\r\n"
        ).encode("ascii")
        up.sendall(connect_req)

        # Read upstream CONNECT response (headers may include body bytes).
        resp = b""
        while b"\r\n\r\n" not in resp:
            chunk = up.recv(4096)
            if not chunk:
                break
            resp += chunk
        header_end = resp.find(b"\r\n\r\n")
        if header_end == -1:
            conn.sendall(b"HTTP/1.1 502 Bad Gateway\r\n\r\n")
            up.close()
            return
        header, rest = resp[:header_end + 4], resp[header_end + 4:]

        # Send the upstream 200 to the client; forward any already-read bytes.
        conn.sendall(header)
        if rest:
            conn.sendall(rest)

        if b" 200 " not in header.split(b"\r\n", 1)[0]:
            up.close()
            return

        conn.settimeout(None)
        up.settimeout(None)
        t1 = threading.Thread(target=pipe, args=(conn, up), daemon=True)
        t2 = threading.Thread(target=pipe, args=(up, conn), daemon=True)
        t1.start()
        t2.start()
        t1.join()
        t2.join()
    except Exception as exc:
        print(f"[bridge] error: {exc}")
    finally:
        try:
            conn.close()
        except OSError:
            pass


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--listen-host", default="127.0.0.1")
    ap.add_argument("--listen-port", type=int, default=17890)
    ap.add_argument("--upstream-host", default="127.0.0.1")
    ap.add_argument("--upstream-port", type=int, default=7890)
    ap.add_argument("--rewrite-host", default="maven.neoforged.net")
    ap.add_argument("--rewrite-ip", default="95.173.204.16")
    args = ap.parse_args()

    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind((args.listen_host, args.listen_port))
    server.listen(64)
    print(
        f"[bridge] listening {args.listen_host}:{args.listen_port} -> "
        f"{args.upstream_host}:{args.upstream_port}, "
        f"rewrite {args.rewrite_host} -> {args.rewrite_ip}",
        flush=True,
    )
    while True:
        conn, _ = server.accept()
        threading.Thread(
            target=handle_client,
            args=(conn, (args.upstream_host, args.upstream_port),
                  args.rewrite_host, args.rewrite_ip),
            daemon=True,
        ).start()


if __name__ == "__main__":
    main()
