#!/usr/bin/env python3
"""Offline tests for probe.py against a stdlib fake Plaud server. Run: python3 -I tools/plaud-probe/test_probe.py"""
import base64
import hashlib
import importlib.util
import json
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import threading
import traceback
import urllib.parse
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

PROBE = Path(__file__).with_name("probe.py")
spec = importlib.util.spec_from_file_location("probe", PROBE)
probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(probe)

NAMES = ["Quarterly Board Strategy Alpha", "Doctor Visit Bravo Charlie", "Third Recording Delta"]
EMAIL = "alice.operator@example.com"


def b64(obj):
    return base64.urlsafe_b64encode(json.dumps(obj).encode()).rstrip(b"=").decode()


def jwt(kind):
    """A JWT-shaped fake token, so the C-01 refusal patterns are exercised."""
    return f"{b64({'alg': 'none'})}.{b64({'kind': kind, 'n': secrets.token_hex(8)})}.{secrets.token_urlsafe(16)}"


class Fake:
    """State and knobs of one fake Plaud server."""

    def __init__(self, audio, **knobs):
        self.audio, self.knobs = audio, knobs
        self.log, self.secrets = [], []
        self.clients, self.codes, self.access, self.refresh, self.used_refresh = {}, {}, set(), set(), set()
        self.replayed = False
        self.token_calls = 0
        srv = ThreadingHTTPServer(("127.0.0.1", 0), self.handler())
        self.srv, self.base = srv, f"http://127.0.0.1:{srv.server_address[1]}"
        threading.Thread(target=srv.serve_forever, daemon=True).start()

    def keep(self, value):
        self.secrets.append(value)
        return value

    def close(self):
        self.srv.shutdown()
        self.srv.server_close()

    def recordings(self):
        return [{"file_id": f"file-{i}-{'abcdefgh'[i]}x", "name": NAMES[i], "duration_ms": 5000,
                 "start_at_ms": 1764590400000 + i, "created_at": "2026-12-01T10:00:00+05:30"} for i in range(3)]

    def handler(self):
        fake = self

        class H(BaseHTTPRequestHandler):
            def log_message(h, *a):
                pass

            def reply(h, status, body=b"", ctype="application/json", headers=None):
                if isinstance(body, (dict, list)):
                    body = json.dumps(body).encode()
                h.send_response(status)
                h.send_header("Content-Type", ctype)
                h.send_header("Content-Length", str(len(body)))
                for k, v in (headers or {}).items():
                    h.send_header(k, v)
                h.end_headers()
                h.wfile.write(body)

            def body(h):
                return h.rfile.read(int(h.headers.get("Content-Length") or 0))

            def do_GET(h):
                u = urllib.parse.urlsplit(h.path)
                q = {k: v[0] for k, v in urllib.parse.parse_qs(u.query).items()}
                fake.log.append(("GET", u.path, q, h.headers.get("Authorization")))
                b = fake.base
                if u.path == "/.well-known/oauth-authorization-server":
                    return h.reply(200, {"issuer": b, "authorization_endpoint": b + "/authorize", "token_endpoint": b + "/token",
                                         "registration_endpoint": b + "/register", "revocation_endpoint": b + "/revoke",
                                         "code_challenge_methods_supported": ["S256"],
                                         "token_endpoint_auth_methods_supported": ["client_secret_basic", "client_secret_post", "none"]})
                if u.path == "/.well-known/oauth-protected-resource":
                    return h.reply(200, {"resource": b + "/mcp", "authorization_servers": [b]})
                if u.path == "/health":
                    return h.reply(200, {"status": "ok"})
                if u.path == "/authorize":
                    c = fake.clients.get(q.get("client_id"))
                    ok = (c and q.get("redirect_uri") == c and q.get("code_challenge_method") == "S256"
                          and q.get("scope", "").split() == probe.SCOPES.split() and q.get("resource") == b + "/mcp")
                    if not ok:
                        return h.reply(400, {"error": "invalid_request"})
                    code = fake.keep(secrets.token_urlsafe(24))
                    fake.codes[code] = (q["client_id"], q["redirect_uri"], q["code_challenge"])
                    loc = q["redirect_uri"] + "?" + urllib.parse.urlencode({"code": code, "state": q["state"]})
                    return h.reply(302, headers={"Location": loc})
                if u.path.startswith("/dl/"):
                    if h.headers.get("Authorization"):
                        return h.reply(400, {"error": "download must not carry credentials"})
                    return h.reply(200, fake.audio, ctype="audio/ogg")
                return h.reply(404, {"error": "not_found"})

            def do_POST(h):
                u = urllib.parse.urlsplit(h.path)
                raw = h.body()
                fake.log.append(("POST", u.path, raw, h.headers.get("Authorization")))
                if u.path == "/register":
                    if fake.knobs.get("register_status"):
                        return h.reply(fake.knobs["register_status"], {"error": "registration_forbidden"})
                    doc = json.loads(raw)
                    uri = doc["redirect_uris"][0]
                    if not uri.startswith("http://127.0.0.1:") and not fake.knobs.get("accept_custom_scheme"):
                        return h.reply(400, {"error": "invalid_redirect_uri"})
                    cid = fake.keep(f"client-{secrets.token_urlsafe(12)}")
                    fake.clients[cid] = uri
                    return h.reply(201, {"client_id": cid, "client_name": doc["client_name"], "redirect_uris": [uri]})
                if u.path == "/token":
                    fake.token_calls += 1
                    if fake.knobs.get("token_fail_first") and fake.token_calls == 1:
                        return h.reply(fake.knobs["token_fail_first"], {"error": "temporarily_unavailable"})
                    f = {k: v[0] for k, v in urllib.parse.parse_qs(raw.decode()).items()}
                    if f.get("grant_type") == "authorization_code":
                        cid, redir, chal = fake.codes.pop(f.get("code"), (None, None, None))
                        verifier = f.get("code_verifier", "")
                        fake.keep(verifier)
                        want = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
                        if not cid or cid != f.get("client_id") or redir != f.get("redirect_uri") or want != chal:
                            return h.reply(400, {"error": "invalid_grant"})
                    elif f.get("grant_type") == "refresh_token":
                        rt = f.get("refresh_token")
                        if rt in fake.used_refresh:
                            fake.replayed = True
                        if rt not in fake.refresh or rt in fake.used_refresh:
                            return h.reply(400, {"error": "invalid_grant"})
                        fake.used_refresh.add(rt)
                        if fake.knobs.get("no_rotate"):
                            fake.used_refresh.discard(rt)
                    else:
                        return h.reply(400, {"error": "unsupported_grant_type"})
                    at = fake.keep(jwt("access"))
                    fake.access.add(at)
                    rt = f.get("refresh_token") if fake.knobs.get("no_rotate") and f.get("refresh_token") else fake.keep(jwt("refresh"))
                    fake.refresh.add(rt)
                    return h.reply(200, {"access_token": at, "refresh_token": rt, "token_type": "Bearer", "expires_in": 3600,
                                         "scope": "files-all file-sources file-notes file-audio"})
                if u.path == "/mcp":
                    auth = h.headers.get("Authorization", "")
                    if not auth.startswith("Bearer ") or auth[7:] not in fake.access:
                        return h.reply(401, {"error": "invalid_token"})
                    return fake.mcp(h, json.loads(raw))
                return h.reply(404, {"error": "not_found"})

        return H

    def mcp(self, h, msg):
        rl = {"RateLimit-Remaining": "97", "RateLimit-Reset": "60", "X-Request-Id": "not-a-ratelimit-header"}
        if "id" not in msg:
            return h.reply(202, b"", headers=rl)
        method, mid = msg["method"], msg["id"]
        if method == "initialize":
            return h.reply(200, {"jsonrpc": "2.0", "id": mid, "result": {"protocolVersion": "2025-06-18", "capabilities": {"tools": {}},
                                                                           "serverInfo": {"name": "fake-plaud", "version": "0"}}},
                           headers={**rl, "Mcp-Session-Id": self.keep("sess-" + secrets.token_urlsafe(12))})
        if method == "tools/list":
            names = ["list_recordings", "get_recording", "get_current_user", "get_changes", "read_content"]
            return h.reply(200, {"jsonrpc": "2.0", "id": mid, "result": {"tools": [{"name": n} for n in names]}}, headers=rl)
        if method != "tools/call":
            return h.reply(200, {"jsonrpc": "2.0", "id": mid, "error": {"code": -32601, "message": "method not found"}})
        name, args = msg["params"]["name"], msg["params"].get("arguments", {})
        recs = self.recordings()
        if name == "list_recordings":
            assert args.get("limit", 99) <= 20, "probe asked for more than 20 recordings"
            sc = ({"schema_version": "1", "recordings": recs[:2], "next_cursor": "c2", "coverage": {"complete": False}}
                  if not args.get("cursor") else {"schema_version": "1", "recordings": recs[2:], "next_cursor": None, "coverage": {"complete": True}})
        elif name == "get_recording":
            r = next(x for x in recs if x["file_id"] == args["file_id"])
            url = self.keep(f"{self.base}/dl/{r['file_id']}?Expires=3600&Signature=fakesig{secrets.token_hex(6)}")
            exp = (datetime.now(timezone.utc) + timedelta(seconds=3600)).strftime("%Y-%m-%dT%H:%M:%SZ")
            file_type = self.knobs.get("plant_in_file_type") and sorted(self.access)[0] or "opus"
            sc = {"metadata": {"file_id": r["file_id"], "name": r["name"], "created_at_ms": r["start_at_ms"], "start_at_ms": r["start_at_ms"],
                               "duration_ms": r["duration_ms"], "file_type": file_type, "original_filename": r["name"] + ".opus",
                               "highlights": [{"t_ms": 1000}, {"t_ms": 3000}]},
                  "contents": [{"content_type": "AUDIO", "download_available": True, "download_url": url, "download_expires_at": exp},
                               {"content_type": "TRANSCRIPT", "download_available": False}]}
        elif name == "get_current_user":
            sc = {"email": EMAIL, "user_id": "user-7f3a9c", "region": "api-euc1.plaud.ai", "account_version": "v4"}
        else:
            sc = {"error": {"code": "UNSUPPORTED"}}
            res = {"content": [{"type": "text", "text": "unsupported"}], "structuredContent": sc, "isError": True}
            return h.reply(200, f"event: message\ndata: {json.dumps({'jsonrpc': '2.0', 'id': mid, 'result': res})}\n\n".encode(),
                           ctype="text/event-stream", headers=rl)
        res = {"content": [{"type": "text", "text": "<untrusted>" + json.dumps(sc) + "</untrusted>"}], "structuredContent": sc}
        data = json.dumps({"jsonrpc": "2.0", "id": mid, "result": res})
        return h.reply(200, f"event: message\ndata: {data}\n\n".encode(), ctype="text/event-stream", headers=rl)


# ---- harness --------------------------------------------------------------------------------------
TMP = Path(tempfile.mkdtemp(prefix="plaud-probe-test-"))
AUDIO = None


def make_audio():
    out = TMP / "tone.opus"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=5", "-c:a", "libopus", str(out)],
                   check=True, timeout=60)
    return out.read_bytes()


def run_probe(fake, name, extra=(), stdin="\n" * 12, base=None):
    d = TMP / name
    d.mkdir(exist_ok=True)
    ev = d / "evidence.md"
    cmd = [sys.executable, "-I", str(PROBE), "--base-url", base or fake.base, "--no-browser",
           "--out-dir", str(d / "out"), "--evidence", str(ev), *extra]
    p = subprocess.run(cmd, input=stdin, capture_output=True, text=True, timeout=120)
    text = ev.read_text() if ev.exists() else None
    return p, text, d


def assert_no_secrets(fake, *texts):
    for t in texts:
        for s in fake.secrets + NAMES + [EMAIL]:
            assert s not in t, f"secret-like value leaked: {s[:6]}…"
        assert not probe.REFUSAL.search(t), "C-01 refusal pattern in output"


TESTS = []


def test(fn):
    TESTS.append(fn)
    return fn


@test
def pkce_rfc7636():
    verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"  # pragma: allowlist secret
    assert probe.pkce_challenge(verifier) == "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"  # pragma: allowlist secret


@test
def parse_json():
    sc = {"recordings": [{"file_id": "x"}]}
    body = json.dumps({"jsonrpc": "2.0", "id": 3, "result": {"content": [], "structuredContent": sc}})
    assert probe.parse_mcp_reply("application/json; charset=utf-8", body, 3)["structuredContent"] == sc


@test
def parse_sse():
    sc = {"metadata": {"file_id": "y"}}
    note = json.dumps({"jsonrpc": "2.0", "method": "notifications/progress", "params": {}})
    res = json.dumps({"jsonrpc": "2.0", "id": 4, "result": {"structuredContent": sc}})
    body = f"event: message\ndata: {note}\n\nevent: message\r\ndata: {res}\r\n\r\n"
    assert probe.parse_mcp_reply("text/event-stream", body, 4)["structuredContent"] == sc
    err = json.dumps({"jsonrpc": "2.0", "id": 5, "error": {"code": -32601, "message": "nope"}})
    try:
        probe.parse_mcp_reply("text/event-stream", f"data: {err}\n\n", 5)
        raise AssertionError("JSON-RPC error not raised")
    except probe.RpcError:
        pass


@test
def duration_boundaries():
    assert probe.duration_ok(3600, 3636)       # 1% = 36 s, inclusive
    assert not probe.duration_ok(3600, 3636.01)
    assert probe.duration_ok(100, 102)         # 2 s floor, inclusive
    assert probe.duration_ok(100, 98)
    assert not probe.duration_ok(100, 102.01)


FAKE_RUN = {}


@test
def fake_route_works():
    fake = Fake(AUDIO)
    try:
        p, text, d = run_probe(fake, "works")
    finally:
        fake.close()
    FAKE_RUN.update(text=text, fake=fake)
    assert p.returncode == 0, f"exit {p.returncode}: {p.stderr.strip()[-300:]}"
    assert text and "ROUTE-VERDICT official: WORKS" in text, "no WORKS verdict"
    for k in probe.COND_KEYS:
        assert f"FACT cond.{k}: true" in text, f"condition {k} not true"
    sha = hashlib.sha256(AUDIO).hexdigest()
    assert f"FACT recording[1].audio: sha256={sha}" in text and f"FACT recording[2].audio: sha256={sha}" in text
    for key in ("file_id_h8", "bytes", "codec", "container", "duration_api_s", "duration_ffprobe_s", "route"):
        assert f"FACT recording[1].{key}: " in text, f"recording fact {key} missing"
    assert "FACT recording[1].route: official" in text and "FACT recording[1].codec: opus" in text
    saved = list((d / "out").iterdir())
    assert [f.name for f in saved] == [f"{sha[:12]}.ogg"], f"out-dir holds {[f.name for f in saved]}"
    assert all(a is None for m, path, _, a in fake.log if path.startswith("/dl/")), "download carried Authorization"
    assert sum(1 for m, path, *_ in fake.log if path == "/token") == 2, "expected one code exchange and one refresh"
    assert not fake.replayed, "old refresh token was replayed"
    assert_no_secrets(fake, text, p.stdout, p.stderr)
    assert str(Path.home()) not in text


@test
def evidence_digest_shape():
    text = FAKE_RUN.get("text")
    assert text, "fake_route_works produced no evidence"
    runs = [m for m in re.finditer(r"[0-9A-Fa-f]{12,}", text)]
    assert runs, "no digest at all in evidence"
    for m in runs:
        assert text[max(0, m.start() - 7):m.start()] == "sha256=", f"bare hex run at offset {m.start()}"
        assert m.start() == 0 or not re.match(r"[0-9A-Fa-f]", text[m.start() - 1])
    assert "[HEX]" not in text, "probe wrote a digest in a shape the write path had to scrub"
    lines = text.splitlines()
    assert any(re.fullmatch(r"- probe: tools/plaud-probe/probe\.py sha256=[0-9a-f]{64}", ln) for ln in lines)
    assert not any(re.fullmatch(r"FACT [^:]+: [0-9a-f]{12,}", ln) for ln in lines)


@test
def fake_inconclusive_503():
    fake = Fake(AUDIO, token_fail_first=503)
    try:
        p, text, _ = run_probe(fake, "inconclusive")
    finally:
        fake.close()
    assert p.returncode == 11, f"exit {p.returncode}: {p.stderr.strip()[-300:]}"
    assert text and "ROUTE-VERDICT official: INCONCLUSIVE" in text and "HTTP 503" in text
    assert_no_secrets(fake, text, p.stdout, p.stderr)


@test
def fake_blocked_403():
    fake = Fake(AUDIO, register_status=403)
    try:
        p, text, _ = run_probe(fake, "blocked")
    finally:
        fake.close()
    assert p.returncode == 10, f"exit {p.returncode}: {p.stderr.strip()[-300:]}"
    assert text and "ROUTE-VERDICT official: BLOCKED" in text and "HTTP 403" in text and "registration_forbidden" in text
    assert "FACT cond.client_id_issued: false" in text
    assert_no_secrets(fake, text, p.stdout, p.stderr)


def main():
    global AUDIO
    if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
        print("MISSING: ffmpeg")
        return 1
    AUDIO = make_audio()
    failed = 0
    for fn in TESTS:
        try:
            fn()
            print(f"ok {fn.__name__}")
        except Exception as e:
            failed += 1
            print(f"FAIL {fn.__name__}: {type(e).__name__} {e}")
            if not isinstance(e, AssertionError):
                traceback.print_exc()
    shutil.rmtree(TMP, ignore_errors=True)
    print(f"{len(TESTS) - failed}/{len(TESTS)} passed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
