#!/usr/bin/env python3
"""SC-1 Plaud probe (stdlib only). CLI, facts and redaction rules: 01-CONTRACTS.md C-05 and C-01."""
import argparse
import base64
import hashlib
import http.client
import json
import os
import re
import secrets
import shlex
import shutil
import socket
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import webbrowser
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

DEFAULT_BASE = "https://mcp.plaud.ai"
LOOPBACK_PORT = 53682
CALLBACK_TIMEOUT = 180
SCOPES = "files-all file-sources file-notes file-audio"
MCP_PROTOCOL = "2025-06-18"
MAX_CALLS = 30
LIST_LIMIT = 20
MAX_RECORDINGS = 2
MAX_BYTES = 300 * 10**6
JSON_CAP = 10 * 2**20
COND_KEYS = ("client_id_issued", "scope_file_audio", "list_nonempty", "audio_downloaded",
             "sha256_recorded", "ffprobe_decodes", "duration_match", "refresh_rotation")
EXIT = {"WORKS": 0, "BLOCKED": 10, "INCONCLUSIVE": 11}

# C-01 refusal patterns (same list as tools/evidence.sh) and a whole-token variant for scrubbing.
REFUSAL = re.compile(r"Bearer |eyJ[A-Za-z0-9_-]{8,}\.|X-Amz-|Signature=|sk-ant-|Token [A-Za-z0-9]{20,}")
SCRUB = re.compile(r"(Bearer|Token) \S+|eyJ[\w-]+\.[\w.-]*|\S*(X-Amz-|Signature=|sk-ant-)\S*")
EMAIL = re.compile(r"([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+\.[A-Za-z]{2,})")
# A 12+ hex run is only allowed as a sha256= field (C-01 digest shapes).
BARE_HEX = re.compile(r"(?<![0-9A-Fa-f])(?<!sha256=)[0-9A-Fa-f]{12,}")
# Keys whose string values are user data (names, ids, urls, text); every such value is held as a secret.
SENSITIVE_KEY = re.compile(r"name|title|serial|(^|_)sn$|url|e-?mail|phone|summary|text|note|(^|_)id$|token", re.I)
NETWORK_ERRORS = (urllib.error.URLError, TimeoutError, socket.timeout, ConnectionError, http.client.HTTPException)


class Outcome(Exception):
    """A route verdict reached before the end of the run (BLOCKED or INCONCLUSIVE)."""

    def __init__(self, verdict, reason, status=None):
        super().__init__(reason)
        self.verdict, self.reason, self.status = verdict, reason, status


class Local(Exception):
    """A local problem (missing tool, busy port, unwritable dir): exit 2."""


def utc():
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def b64url(raw):
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode("ascii")


def pkce_challenge(verifier):
    return b64url(hashlib.sha256(verifier.encode("ascii")).digest())


def sha256_hex(text):
    return hashlib.sha256(text.encode()).hexdigest()


def duration_ok(api_s, probe_s):
    """D-02: |api - ffprobe| <= max(2.0 s, 1% of api); both bounds inclusive."""
    return abs(api_s - probe_s) <= max(2.0, api_s / 100)


class RpcError(Exception):
    pass


def parse_mcp_reply(content_type, body, want_id=None):
    """Return the JSON-RPC `result` from an application/json or text/event-stream MCP reply."""
    if content_type.split(";")[0].strip().lower() == "text/event-stream":
        msgs, data = [], []
        for line in body.splitlines() + [""]:
            if line.startswith("data:"):
                data.append(line[6:] if line[5:6] == " " else line[5:])
            elif not line.strip() and data:
                msgs.append(json.loads("\n".join(data)))
                data = []
    else:
        doc = json.loads(body)
        msgs = doc if isinstance(doc, list) else [doc]
    for m in msgs:
        if isinstance(m, dict) and ("result" in m or "error" in m) and (want_id is None or m.get("id") == want_id):
            if "error" in m:
                err = m["error"] or {}
                raise RpcError(f"{err.get('code')} {err.get('message', '')}")
            return m["result"]
    raise ValueError("no JSON-RPC response in MCP reply")


class Limiter:
    """At most max_calls HTTP calls per run, at least `interval` seconds apart (T-02-05)."""

    def __init__(self, interval, max_calls=MAX_CALLS, clock=time.monotonic, sleep=time.sleep):
        self.interval, self.max_calls, self.clock, self.sleep = interval, max_calls, clock, sleep
        self.calls, self.last = 0, None

    def wait(self):
        if self.calls >= self.max_calls:
            raise Local(f"HTTP call budget of {self.max_calls} reached")
        if self.last is not None:
            gap = self.interval - (self.clock() - self.last)
            if gap > 0:
                self.sleep(gap)
        self.last = self.clock()
        self.calls += 1


class Redactor:
    """Holds every live secret of the run; check() names what leaked, scrub() removes it from free text."""

    def __init__(self):
        self.held = []

    def hold(self, kind, value):
        # ponytail: values under 4 chars are not held (they would match ordinary evidence text).
        if isinstance(value, str) and len(value) >= 4:
            self.held.append((kind, value))
        return value

    def hold_tree(self, obj, kind, key=""):
        if isinstance(obj, dict):
            for k, v in obj.items():
                self.hold_tree(v, kind, str(k))
        elif isinstance(obj, list):
            for v in obj:
                self.hold_tree(v, kind, key)
        elif isinstance(obj, str) and SENSITIVE_KEY.search(key):
            self.hold(kind, obj)
            if "?" in obj:
                self.hold(kind, obj.split("?", 1)[1])

    def check(self, text):
        bad = sorted({kind for kind, value in self.held if value in text})
        return bad + (["refusal-pattern"] if REFUSAL.search(text) else [])

    def scrub(self, text):
        for _, value in sorted(self.held, key=lambda kv: -len(kv[1])):
            text = text.replace(value, "[REDACTED]")
        text = SCRUB.sub("[REDACTED]", text)
        return EMAIL.sub(r"\1***@\2", " ".join(text.split()))[:300]


def write_evidence(path, lines, redactor):
    """Append lines to the evidence file, or print REDACTION-SELF-CHECK FAILED and write nothing."""
    text = "\n".join(lines) + "\n"
    bad = redactor.check(text)
    if bad:
        print("REDACTION-SELF-CHECK FAILED: " + ", ".join(bad), file=sys.stderr)
        return False
    text = BARE_HEX.sub("[HEX]", text.replace(str(Path.home()), "~"))
    p = Path(path)
    p.parent.mkdir(parents=True, exist_ok=True)
    lead = "\n" if p.exists() and p.stat().st_size and not p.read_bytes().endswith(b"\n") else ""
    with open(p, "a", encoding="utf-8") as f:
        f.write(lead + text)
    return True


def ffprobe(path):
    p = subprocess.run(["ffprobe", "-v", "error", "-print_format", "json", "-show_format", "-show_streams", str(path)],
                       capture_output=True, text=True, timeout=120)
    try:
        doc = json.loads(p.stdout)
        codec = next(s["codec_name"] for s in doc["streams"] if s.get("codec_type") == "audio")
        info = {"container": doc["format"]["format_name"], "duration": float(doc["format"]["duration"]), "codec": codec}
    except (ValueError, KeyError, StopIteration, TypeError):
        return None
    return info if p.returncode == 0 else None


def is_loopback(url):
    return urllib.parse.urlsplit(url).hostname in ("127.0.0.1", "localhost", "::1")


class Probe:
    def __init__(self, base, out_dir, no_browser, app_name):
        self.base, self.out_dir, self.no_browser, self.app_name = base.rstrip("/"), Path(out_dir), no_browser, app_name
        self.resource = self.mcp_url = self.base + "/mcp"
        self.limiter = Limiter(0.0 if is_loopback(base) else 1.0)
        self.redactor = Redactor()
        self.facts, self.cond = [], dict.fromkeys(COND_KEYS, False)
        self.step, self.last_status, self.last_date = "start", None, None
        self.access = self.refresh_token = self.client_id = self.session = self.proto = None
        self.rpc_id, self.ratelimit, self.downloaded = 0, {}, 0

    def fact(self, key, value):
        self.facts.append(f"FACT {key}: " + " ".join(str(value).split()))

    # ---- HTTP -----------------------------------------------------------------------------------
    def http(self, method, url, data=None, headers=None, bearer=None, form=False, timeout=30):
        self.limiter.wait()
        h, body = dict(headers or {}), None
        if data is not None:
            body = urllib.parse.urlencode(data).encode() if form else json.dumps(data).encode()
            h["Content-Type"] = "application/x-www-form-urlencoded" if form else "application/json"
        req = urllib.request.Request(url, data=body, method=method, headers=h)
        if bearer:
            req.add_unredirected_header("Authorization", "Bearer " + bearer)
        try:
            resp = urllib.request.urlopen(req, timeout=timeout)
        except urllib.error.HTTPError as e:
            self.note_headers(e.headers)
            try:
                err = e.read(2000).decode("utf-8", "replace")
            except NETWORK_ERRORS:
                err = ""
            verdict = "INCONCLUSIVE" if e.code >= 500 or e.code == 429 else "BLOCKED"
            raise Outcome(verdict, f"{self.step}: HTTP {e.code} {self.redactor.scrub(err)}".strip(), e.code) from None
        except NETWORK_ERRORS as e:
            raise Outcome("INCONCLUSIVE", f"{self.step}: network {type(e).__name__}") from None
        self.last_status = resp.status
        self.note_headers(resp.headers)
        return resp

    def note_headers(self, headers):
        if not headers:
            return
        self.last_date = headers.get("Date") or self.last_date
        for k, v in headers.items():
            if re.match(r"(x-)?ratelimit|retry-after", k, re.I):
                self.ratelimit[k] = v

    def read(self, resp, cap=JSON_CAP):
        try:
            body = resp.read(cap + 1)
        except NETWORK_ERRORS as e:
            raise Outcome("INCONCLUSIVE", f"{self.step}: network {type(e).__name__}") from None
        finally:
            resp.close()
        if len(body) > cap:
            raise ValueError(f"{self.step}: response over {cap} bytes")
        return body

    def get_json(self, url):
        return json.loads(self.read(self.http("GET", url)))

    def post(self, url, data, form=False):
        return json.loads(self.read(self.http("POST", url, data=data, form=form)))

    # ---- OAuth ----------------------------------------------------------------------------------
    def discover(self):
        self.step = "discover"
        return self.get_json(self.base + "/.well-known/oauth-authorization-server")

    def register(self, reg_endpoint, redirect_uri):
        self.step = f"register {redirect_uri.split(':', 1)[0]}"
        doc = self.post(reg_endpoint, {
            "client_name": self.app_name, "redirect_uris": [redirect_uri],
            "grant_types": ["authorization_code", "refresh_token"], "response_types": ["code"],
            "token_endpoint_auth_method": "none"})
        return self.redactor.hold("client_id", doc["client_id"])

    def authorize(self, auth_endpoint, client_id, redirect_uri):
        self.step = "authorize"
        verifier = self.redactor.hold("code_verifier", b64url(secrets.token_bytes(32)))
        state = self.redactor.hold("state", b64url(secrets.token_bytes(16)))
        query = urllib.parse.urlencode({
            "response_type": "code", "client_id": client_id, "redirect_uri": redirect_uri,
            "code_challenge": pkce_challenge(verifier), "code_challenge_method": "S256", "state": state,
            "scope": SCOPES, "resource": self.resource}, quote_via=urllib.parse.quote)
        got, stop = {}, threading.Event()

        class Callback(BaseHTTPRequestHandler):
            def do_GET(h):
                u = urllib.parse.urlsplit(h.path)
                ok = u.path == "/callback" and not got
                if ok:
                    got.update({k: v[0] for k, v in urllib.parse.parse_qs(u.query).items()})
                h.send_response(200 if ok else 404)
                h.send_header("Content-Type", "text/plain; charset=utf-8")
                h.end_headers()
                if ok:
                    h.wfile.write(b"Signed in. You can close this tab and return to the Terminal.\n")

            def log_message(h, *args):
                pass

        try:
            srv = HTTPServer(("127.0.0.1", LOOPBACK_PORT), Callback)
        except OSError as e:
            raise Local(f"loopback port {LOOPBACK_PORT} is not free ({e.strerror})") from None
        deadline = time.monotonic() + CALLBACK_TIMEOUT

        def serve():
            while not got and not stop.is_set() and (left := deadline - time.monotonic()) > 0:
                srv.timeout = min(0.5, left)
                srv.handle_request()

        t = threading.Thread(target=serve, daemon=True)
        t.start()
        try:
            if self.no_browser:
                self.read(self.http("GET", f"{auth_endpoint}?{query}"))
            else:
                print("Opening your browser to sign in to Plaud (the URL is not shown: it carries the client id).")
                if not webbrowser.open(f"{auth_endpoint}?{query}"):
                    raise Local("could not open a browser")
            t.join(CALLBACK_TIMEOUT + 5)
        finally:
            stop.set()
            t.join(2)
            srv.server_close()
        if not got:
            raise Outcome("INCONCLUSIVE", f"authorize: no callback within {CALLBACK_TIMEOUT} s")
        if "error" in got:
            raise Outcome("BLOCKED", "authorize: " + self.redactor.scrub(f"{got['error']} {got.get('error_description', '')}"))
        if not secrets.compare_digest(got.get("state", "").encode(), state.encode()):
            raise Local("callback state mismatch; nothing was exchanged")
        return self.redactor.hold("code", got.get("code", "")), verifier

    def take_tokens(self, doc):
        self.access = self.redactor.hold("access_token", doc["access_token"])
        if doc.get("refresh_token"):
            self.redactor.hold("refresh_token", doc["refresh_token"])
        return doc.get("refresh_token")

    def exchange_code(self, token_endpoint, code, verifier, redirect_uri):
        self.step = "token"
        doc = self.post(token_endpoint, {
            "grant_type": "authorization_code", "code": code, "redirect_uri": redirect_uri,
            "client_id": self.client_id, "code_verifier": verifier, "resource": self.resource}, form=True)
        self.refresh_token = self.take_tokens(doc)
        return doc

    def refresh(self, token_endpoint):
        """One refresh grant; the old refresh token is never sent again (replay detection, T-02-06)."""
        self.step = "refresh"
        old = self.refresh_token
        if not old:
            raise Outcome("BLOCKED", "refresh: no refresh_token was issued")
        doc = self.post(token_endpoint, {
            "grant_type": "refresh_token", "refresh_token": old,
            "client_id": self.client_id, "resource": self.resource}, form=True)
        new = self.take_tokens(doc)
        self.refresh_token = new
        return old, new

    # ---- MCP ------------------------------------------------------------------------------------
    def mcp_call(self, method, params=None, notify=False):
        msg = {"jsonrpc": "2.0", "method": method}
        if params is not None:
            msg["params"] = params
        if not notify:
            self.rpc_id += 1
            msg["id"] = self.rpc_id
        h = {"Accept": "application/json, text/event-stream"}
        if self.proto:
            h["MCP-Protocol-Version"] = self.proto
        if self.session:
            h["Mcp-Session-Id"] = self.session
        resp = self.http("POST", self.mcp_url, data=msg, headers=h, bearer=self.access)
        if resp.headers.get("Mcp-Session-Id"):
            self.session = self.redactor.hold("mcp_session", resp.headers["Mcp-Session-Id"])
        body = self.read(resp)
        if notify:
            return None
        try:
            return parse_mcp_reply(resp.headers.get("Content-Type", ""), body.decode("utf-8"), msg["id"])
        except RpcError as e:
            raise Outcome("BLOCKED", f"{self.step}: JSON-RPC error {self.redactor.scrub(str(e))}") from None

    def tool(self, name, args):
        self.step = f"tools/call {name}"
        res = self.mcp_call("tools/call", {"name": name, "arguments": args})
        sc = res.get("structuredContent") or {}
        if res.get("isError"):
            code = str((sc.get("error") or {}).get("code", "unknown"))
            raise Outcome("INCONCLUSIVE" if code == "RATE_LIMITED" else "BLOCKED",
                          f"{self.step}: tool error {self.redactor.scrub(code)}")
        return res["structuredContent"]

    # ---- audio ----------------------------------------------------------------------------------
    def download(self, url):
        """Stream the presigned URL (a bearer capability: no Authorization header) into out-dir, hashing it."""
        self.step = "download"
        if urllib.parse.urlsplit(url).scheme != "https" and not is_loopback(self.base):
            raise Outcome("BLOCKED", "download: URL is not https")
        resp = self.http("GET", url, timeout=120)
        digest, n = hashlib.sha256(), 0
        tmp = self.out_dir / f".partial-{secrets.token_hex(4)}"
        try:
            with open(tmp, "wb") as f:
                while chunk := resp.read(1 << 20):
                    n += len(chunk)
                    if self.downloaded + n > MAX_BYTES:
                        raise Local(f"{MAX_BYTES // 10**6} MB download cap reached")
                    digest.update(chunk)
                    f.write(chunk)
        except NETWORK_ERRORS as e:
            tmp.unlink(missing_ok=True)
            raise Outcome("INCONCLUSIVE", f"download: network {type(e).__name__}") from None
        except BaseException:
            tmp.unlink(missing_ok=True)
            raise
        finally:
            resp.close()
        self.downloaded += n
        return tmp, digest.hexdigest(), n

    @staticmethod
    def pick_audio(rec):
        audio = [c for c in rec.get("contents") or [] if isinstance(c, dict)
                 and c.get("content_type") in ("AUDIO", "AUDIO_TRANSCODED") and c.get("download_available") and c.get("download_url")]
        audio.sort(key=lambda c: c["content_type"] != "AUDIO")  # original before transcoded
        return audio[0] if audio else None

    # ---- the official route ---------------------------------------------------------------------
    def official(self):
        meta = self.discover()
        redirect_uri = f"http://127.0.0.1:{LOOPBACK_PORT}/callback"
        self.client_id = self.register(meta["registration_endpoint"], redirect_uri)
        self.cond["client_id_issued"] = True
        self.fact("client_id_issued", f"yes (length {len(self.client_id)})")

        code, verifier = self.authorize(meta["authorization_endpoint"], self.client_id, redirect_uri)
        tok = self.exchange_code(meta["token_endpoint"], code, verifier, redirect_uri)
        scope = tok.get("scope")
        if scope is not None:
            self.fact("token.scope_granted", scope)
            if "file-audio" not in scope.split():
                raise Outcome("BLOCKED", "token: granted scope lacks file-audio")
            self.cond["scope_file_audio"] = True
        else:
            self.fact("token.scope_granted", "not returned (RFC 6749 5.1: equals requested; confirmed only by an audio download)")

        self.step = "mcp initialize"
        init = self.mcp_call("initialize", {"protocolVersion": MCP_PROTOCOL, "capabilities": {},
                                            "clientInfo": {"name": self.app_name, "version": "phase1-probe"}})
        self.proto = init.get("protocolVersion")
        self.fact("mcp.protocol_version", self.proto)
        self.mcp_call("notifications/initialized", notify=True)
        self.step = "mcp tools/list"
        tools = sorted(t["name"] for t in self.mcp_call("tools/list", {}).get("tools", []))
        self.fact("mcp.tools", ",".join(tools))

        page = self.tool("list_recordings", {"limit": LIST_LIMIT})
        self.redactor.hold_tree(page, "recording_field")
        recs = [r for r in page.get("recordings") or [] if isinstance(r, dict)]
        if not recs:
            raise Outcome("BLOCKED", "list_recordings: 0 recordings")
        self.cond["list_nonempty"] = True

        got = []
        for n, item in enumerate(recs[:MAX_RECORDINGS], 1):
            rec = self.tool("get_recording", {"file_id": item["file_id"], "include_downloads": True})
            self.redactor.hold_tree(rec, "recording_field")
            audio = self.pick_audio(rec)
            if not audio:
                self.fact(f"recording[{n}].audio", "no downloadable AUDIO or AUDIO_TRANSCODED content")
                continue
            got.append(self.fetch(n, item, rec, audio))
        if not got:
            raise Outcome("BLOCKED", "get_recording: no downloadable audio in the first recordings")
        self.cond["audio_downloaded"] = self.cond["sha256_recorded"] = self.cond["ffprobe_decodes"] = True
        self.cond["duration_match"] = all(g["match"] for g in got)
        if scope is None:
            self.cond["scope_file_audio"] = True

        self.refresh(meta["token_endpoint"])
        self.cond["refresh_rotation"] = True
        return got

    def fetch(self, n, item, rec, audio):
        meta = rec.get("metadata") or {}
        tmp, digest, size = self.download(audio["download_url"])
        info = ffprobe(tmp)
        if info is None:
            raise Outcome("BLOCKED", f"ffprobe could not decode recording[{n}]")
        ext = info["container"].split(",")[0]
        ext = {"mov": "m4a", "matroska": "mka"}.get(ext, ext)
        tmp.replace(self.out_dir / f"{digest[:12]}.{ext}")
        api_ms = meta.get("duration_ms", item.get("duration_ms"))
        api_s = float(api_ms) / 1000 if isinstance(api_ms, (int, float)) else None
        match = api_s is not None and duration_ok(api_s, info["duration"])
        p = f"recording[{n}]"
        self.fact(f"{p}.audio", f"sha256={digest}")
        self.fact(f"{p}.file_id_h8", sha256_hex(str(item["file_id"]))[:8])
        self.fact(f"{p}.bytes", size)
        self.fact(f"{p}.content_type", audio["content_type"])
        self.fact(f"{p}.file_type", meta.get("file_type", "not given"))
        self.fact(f"{p}.codec", info["codec"])
        self.fact(f"{p}.container", info["container"])
        self.fact(f"{p}.duration_api_s", f"{api_s:.3f}" if api_s is not None else "not given")
        self.fact(f"{p}.duration_ffprobe_s", f"{info['duration']:.3f}")
        self.fact(f"{p}.duration_match", "true" if match else "false")
        self.fact(f"{p}.route", "official")
        return {"n": n, "sha": digest, "bytes": size, "api_s": api_s, "match": match, "audio": audio}


def header(mode, argv):
    try:
        git = subprocess.run(["git", "rev-parse", "--short", "HEAD"], cwd=Path(__file__).parent,
                             capture_output=True, text=True, timeout=5).stdout.strip() or "no-git"
    except (OSError, subprocess.SubprocessError):
        git = "no-git"
    probe_sha = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    return ["", f"### plaud-probe {mode}", f"- utc: {utc()}", f"- probe: tools/plaud-probe/probe.py sha256={probe_sha}",
            f"- argv: {shlex.join(argv)}", f"- git: {git}", ""]


def preflight(args, app_name):
    u = urllib.parse.urlsplit(args.base_url)
    if not (u.scheme == "https" or (u.scheme == "http" and is_loopback(args.base_url))):
        raise Local("--base-url must be https (http only for a loopback test server)")
    if not re.fullmatch(r"[\w ._-]{1,40}", app_name):
        raise Local("APP_NAME must be 1-40 letters, digits, space, dot, underscore or dash")
    if not shutil.which("ffprobe"):
        raise Local("ffprobe (brew install ffmpeg)")
    out = Path(args.out_dir).expanduser()
    try:
        out.mkdir(mode=0o700, parents=True, exist_ok=True)
    except OSError:
        raise Local(f"writable --out-dir ({args.out_dir})") from None
    if not os.access(out, os.W_OK):
        raise Local(f"writable --out-dir ({args.out_dir})")
    return out


def run_official(args, argv):
    app_name = os.environ.get("APP_NAME") or "Holo"
    out = preflight(args, app_name)
    p = Probe(args.base_url, out, args.no_browser, app_name)
    try:
        p.official()
        false = [k for k, v in p.cond.items() if not v]
        verdict, reason = ("WORKS", "all eight D-02 conditions true") if not false else ("BLOCKED", "false: " + ",".join(false))
    except Outcome as o:
        verdict, reason = o.verdict, o.reason
    except Local:
        raise
    except Exception as e:  # a server shape the probe did not expect: record it, never a verdict
        err = f"PROBE-ERROR at {p.step}: {type(e).__name__} {p.redactor.scrub(str(e))}"
        lines = header("official", argv) + [err] + [f"FACT cond.{k}: {str(v).lower()}" for k, v in p.cond.items()] + p.facts
        if not write_evidence(args.evidence, lines, p.redactor):
            return 3
        print(err, file=sys.stderr)
        return 2
    verdict_line = f"ROUTE-VERDICT official: {verdict} — {reason}"
    lines = header("official", argv) + [verdict_line]
    lines += [f"FACT cond.{k}: {str(v).lower()}" for k, v in p.cond.items()] + p.facts
    if not write_evidence(args.evidence, lines, p.redactor):
        return 3
    print(verdict_line)
    return EXIT[verdict]


def main(argv=None):
    argv = sys.argv[1:] if argv is None else argv
    ap = argparse.ArgumentParser(description="SC-1 Plaud probe (C-05). Exit 0 WORKS, 10 BLOCKED, 11 INCONCLUSIVE, 2 local, 3 redaction.")
    ap.add_argument("--evidence", required=True, help="evidence file to append to")
    ap.add_argument("--base-url", default=DEFAULT_BASE)
    ap.add_argument("--out-dir", default=str(Path.home() / "Holo-private" / "phase1" / "ingest"))
    ap.add_argument("--no-browser", action="store_true", help="test only: GET the authorize URL instead of opening a browser")
    args = ap.parse_args(argv)
    try:
        return run_official(args, argv)
    except Local as e:
        print(f"MISSING: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
