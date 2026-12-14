#!/usr/bin/env python3
"""MarketBoard local server.

Serves the dashboard in docs/ to your local network and fetches Yahoo Finance data on the
server side, so no outside CORS proxy is needed. Standard library only (Python 3.9+).

    python server.py                 # http://<this-computer's-ip>:8000/
    python server.py --port 8080
    python server.py --host 127.0.0.1   # this computer only

Every screen on the network shares one cache, so several tablets don't multiply the
requests sent to Yahoo.
"""

from __future__ import annotations

import argparse
import functools
import http.server
import json
import socket
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

WEB_ROOT = Path(__file__).resolve().parent / "docs"
YAHOO_HOSTS = {"query1.finance.yahoo.com", "query2.finance.yahoo.com"}
CHART_PATH = "/v8/finance/chart/"
USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) MarketBoard/1.0"
CACHE_SECONDS = 10  # the page polls every 15 s, so this only merges requests from several screens
TIMEOUT_SECONDS = 10

_cache: dict[str, tuple[float, int, bytes]] = {}
_cache_lock = threading.Lock()


def fetch_yahoo(url: str) -> tuple[int, bytes]:
    """GET a Yahoo chart URL, with a short shared cache. Returns (status, body)."""
    now = time.monotonic()
    with _cache_lock:
        hit = _cache.get(url)
        if hit and now - hit[0] < CACHE_SECONDS:
            return hit[1], hit[2]

    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=TIMEOUT_SECONDS) as resp:
            status, body = resp.status, resp.read()
    except urllib.error.HTTPError as e:
        status, body = e.code, e.read() or json.dumps({"error": f"HTTP {e.code}"}).encode()
    except (urllib.error.URLError, TimeoutError, OSError) as e:
        reason = getattr(e, "reason", e)
        return 502, json.dumps({"error": f"Upstream error: {reason}"}).encode()

    if status == 200:
        with _cache_lock:
            _cache[url] = (now, status, body)
            # Drop stale entries (futures series URLs change every call).
            for key in [k for k, v in _cache.items() if now - v[0] > CACHE_SECONDS * 6]:
                del _cache[key]
    return status, body


class Handler(http.server.SimpleHTTPRequestHandler):
    server_version = "MarketBoard"

    def do_GET(self) -> None:  # noqa: N802 (stdlib naming)
        parsed = urllib.parse.urlsplit(self.path)
        if parsed.path == "/api/proxy":
            self.proxy(parsed.query)
        elif parsed.path == "/api/health":
            self.send_json(200, b'{"ok": true}')
        else:
            super().do_GET()

    def proxy(self, query: str) -> None:
        target = urllib.parse.parse_qs(query).get("url", [""])[0]
        parts = urllib.parse.urlsplit(target)
        if parts.scheme != "https" or parts.hostname not in YAHOO_HOSTS or not parts.path.startswith(CHART_PATH):
            self.send_json(403, b'{"error": "Only Yahoo Finance chart URLs are allowed"}')
            return
        status, body = fetch_yahoo(target)
        self.send_json(status, body)

    def send_json(self, status: int, body: bytes) -> None:
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def end_headers(self) -> None:
        # Always serve the latest page files (no stale app.js after an update).
        if not self.path.startswith("/api/"):
            self.send_header("Cache-Control", "no-cache")
        super().end_headers()

    def log_message(self, fmt: str, *args) -> None:
        # Quiet: only log errors, not every 15 s poll.
        if len(args) >= 2 and str(args[1]).startswith(("4", "5")):
            super().log_message(fmt, *args)


Handler.extensions_map[".webmanifest"] = "application/manifest+json"


def lan_addresses() -> list[str]:
    """Best-effort list of this computer's LAN IPv4 addresses."""
    addrs = set()
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("10.255.255.255", 1))  # no packets sent; picks the default interface
            addrs.add(s.getsockname()[0])
    except OSError:
        pass
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            addrs.add(info[4][0])
    except OSError:
        pass
    return sorted(a for a in addrs if not a.startswith("127."))


def main() -> int:
    ap = argparse.ArgumentParser(description="Serve MarketBoard on your local network.")
    ap.add_argument("--host", default="0.0.0.0", help="address to listen on (default: all interfaces)")
    ap.add_argument("--port", type=int, default=8000, help="port (default: 8000)")
    args = ap.parse_args()

    if not (WEB_ROOT / "index.html").is_file():
        print(f"Can't find {WEB_ROOT / 'index.html'}", file=sys.stderr)
        return 1

    handler = functools.partial(Handler, directory=str(WEB_ROOT))
    try:
        httpd = http.server.ThreadingHTTPServer((args.host, args.port), handler)
    except OSError as e:
        print(f"Can't listen on {args.host}:{args.port}: {e}", file=sys.stderr)
        return 1

    print("MarketBoard is running. Open it on any device on your network:")
    hosts = ["localhost"] + (lan_addresses() if args.host in ("0.0.0.0", "") else [args.host])
    for h in dict.fromkeys(hosts):
        print(f"  http://{h}:{args.port}/")
    print("Press Ctrl+C to stop.")
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\nStopped.")
    finally:
        httpd.server_close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
