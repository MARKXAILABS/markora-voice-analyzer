# Phase 2 — Security / AuthZ specialist resolution

Slice: D-01, D-02, D-14, D-17, D-18, D-19, D-26, D-27, D-28. Lens: OAuth (Plaud DCR + PKCE public
client, Google Drive), token storage/rotation/replay, per-platform secret storage, backup exclusion,
untrusted input (share target, Drive inbox), the no-delete guarantee.

Sources read this session (line numbers are from these reads): BRIEF.md; gray-areas.md; ROADMAP.md
Phase 2-5 (lines ~98-160); REQUIREMENTS.md:12-15,76,130; 01-CONTEXT.md:43-48 (D-01), :60 (D-04),
:164-165 (D-26/D-27), :181-185 (D-31); evidence/G1-ingest.md:14,17,41,42,51,82,84;
androidApp/src/main/AndroidManifest.xml (whole file, 29 lines); ImportCopier.kt (whole);
MainActivity.kt (grep of lines 33-143); DropImport.kt:41-62; tools/plaud-probe/probe.py:28-40,
340-436, 505-590; build.gradle.kts:14-24; scripts/app-name-scan.sh; scripts/licence-header-scan.sh;
scripts/test_licence_header_scan.py:1-40; .github/workflows/ci.yml:1-80; gradle/libs.versions.toml;
androidApp/desktopApp/shared build.gradle.kts (grep); PITFALLS.md:106-123,233-245,274-320;
ARCHITECTURE.md:153,255,280,380.

---

## D-01 — Plaud account connection per device

**Selected:**
- **One DCR client per install (per device), never shared.** Each install registers its own public
  client at `POST https://mcp.plaud.ai/register` (`token_endpoint_auth_method=none`, grant types
  `authorization_code`+`refresh_token`, `client_name` = `AppConfig.APP_NAME`), exactly as the probe did
  (probe.py:344-350). The `client_id` is stored with the grant in one SecretStore entry (D-26/T-02),
  reused for every re-authorisation, and replaced by a fresh DCR only on `invalid_client`. If the
  registration response carries `registration_access_token` (RFC 7592), it goes in the same entry or is
  dropped; it is never written to the DB.
- **Android redirect = reverse-DNS private-use scheme `com.markxailabs.markora:/oauth/callback`.**
  This is the exact string the server accepted with 201 (probe.py:40, G1:41). The scheme comes from the
  frozen applicationId (androidApp/build.gradle.kts:20), never from APP_NAME, so a rename cannot break
  sign-in.
  - *Interception analysis (public client):* another app can declare the same scheme and receive the
    code. It still cannot redeem the code without the `code_verifier`, which never leaves our process
    (PKCE S256, RFC 8252 §8.1). A code injected into our callback fails because it is bound to the
    attacker's challenge, not ours, and our `state` check fails first. Residual risk: a misleading
    chooser if a squatter exists. Accepted.
  - *Rejected, Android loopback:* any app can bind `127.0.0.1:<port>` first (port squatting gives the
    same exposure as a scheme squatter). Android may also kill our background process while the
    browser is in front, which takes the listener with it, so sign-in fails at random. It is more
    fragile and no safer.
  - *Rejected, App Links (verified https):* this is the strongest against interception, but it needs
    `/.well-known/assetlinks.json` on a MarkX domain with every signing fingerprint (debug and release).
    When verification fails (unverified debug key, OEM quirk), the browser opens the URL and the
    authorisation code lands in a MarkX web-server log. That breaks "nothing goes to MarkX servers"
    (CLAUDE.md Constraints) and adds hosting. Reconsider at public launch only if Plaud ever ships
    confidential-client requirements.
  - Browser: the system browser via Custom Tabs, or plain `ACTION_VIEW` if the planner wants zero new
    dependencies. **Never a WebView**: Plaud sign-in is Google (G1 ATTESTED sign_in_type), and Google
    blocks embedded user agents. A WebView would also let the app read the user's Plaud password.
  - Callback receiver: a dedicated exported `OAuthCallbackActivity` (VIEW + DEFAULT + BROWSABLE,
    `scheme="com.markxailabs.markora"`, `path="/oauth/callback"`), not MainActivity. It finishes
    immediately and hands off to the flow.
- **Mac redirect = loopback `http://127.0.0.1:<port>/callback`** (locked by P1 D-01, 01-CONTEXT.md:43).
  - The listener is the JDK `com.sun.net.httpserver.HttpServer`, a stdlib rung, with no Ktor server
    dependency. It binds `InetAddress.getByName("127.0.0.1")` explicitly (not `getLoopbackAddress()`,
    not `localhost`, not 0.0.0.0; RFC 8252 §8.3). It serves exactly one `GET /callback`, rejects a
    `Host` header other than `127.0.0.1:<port>` (DNS-rebinding hygiene), returns a static page with no
    external resources, stops at once, and times out after 5 min.
  - **Packaging trap:** add `jdk.httpserver` to `nativeDistributions.modules(...)` (and whatever
    `./gradlew suggestRuntimeModules` lists for JNA). Otherwise `./gradlew run` works and the packaged
    `.app` throws NoClassDefFoundError at sign-in.
  - Port: a random free port is chosen at DCR time and registered exactly, then stored with the client.
    At re-auth, bind that port. If the port is busy, do a fresh DCR with a new port. Do not depend on
    RFC 8252 §7.3 any-port matching: Plaud's behaviour is unmeasured (open question Q2).
- **Single Plaud account in v1.** The `SourceAccount` row (DB, non-secret) holds the Plaud user `id`,
  `region` and `workspace_id` from `get_current_user` (G1:51). On every (re)connect, a different
  account id **blocks sync** with "This is a different Plaud account. Disconnect the current one
  first." Two accounts never mix silently. Disconnecting never deletes recordings (T-12).
- **Host: global `https://mcp.plaud.ai`, issuer pinned.** Region (ap-southeast-1) is the account's
  storage region (G1 account.region_host, presigned host G1:82), not an API host to pick. Discovery
  documents are fetched, but every endpoint in them must be `https://mcp.plaud.ai/...`. Any other
  host aborts the connect: no metadata-driven redirection of the token or the code.

**Rationale:** Refresh tokens rotate (G1:84), and P1 D-01 records replay detection
(01-CONTEXT.md:47). Two devices sharing one grant would each replay the other's spent token and kill
the family. A client per install also gives per-device identity on Plaud's side and per-device
revocation.

**Claude's discretion:** Custom Tabs vs ACTION_VIEW. Whether `client_name` gets a platform suffix
(the operator can tell the two grants apart on any Plaud "connected apps" page). Callback-activity
launch flags (`noHistory`, `taskAffinity=""`). Loopback page copy.

---

## D-02 — Token lifecycle

**Selected:**
- **Storage:** one SecretStore entry `plaud.grant`, holding JSON
  `{clientId, redirectUri, refreshToken, accessToken, accessExpiresAtMs, scope, accountIdHash, generation}`.
  Token fields use the `Secret` type (T-01). The access token is persisted too, so a cold start does
  not force a refresh: fewer rotations mean fewer chances to lose one.
- **Single-flight refresh, persist-before-use** (`PlaudTokenManager`, one per process):
  ```kotlin
  // ponytail: one process-wide Mutex; correct because every component runs in the default process (T-03)
  suspend fun freshAccess(failed: Secret?): Secret = mutex.withLock {
      val g = store.plaudGrant() ?: throw NeedsReconnect(Reason.NO_GRANT)
      if (failed == null && g.accessExpiresAtMs - now() > 60_000) return g.accessToken
      if (failed != null && g.accessToken != failed) return g.accessToken   // someone else already refreshed
      val n = tokenEndpoint.refresh(g)            // invalid_grant -> NeedsReconnect, never a silent stop
      store.putPlaudGrant(n.copy(generation = g.generation + 1))   // commit()/SecItemUpdate, checked, BEFORE use
      n.accessToken
  }
  ```
  - Proactive refresh when the access token has 60 s or less left. Reactive refresh on 401: exactly one
    refresh and one retry per request. A 403 never triggers a refresh (that is scope, not expiry).
  - **Retry rule for ambiguous failures (timeout after send, 5xx, connection reset):** retry with the
    *same* refresh token under exponential backoff. The old token is the only credential we hold, so
    replaying it can never lose more than is already lost. Either the server never rotated, and the
    retry works, or it did, and the grant is gone either way. Any `invalid_grant` means NeedsReconnect.
  - If persisting fails (`commit()` returns false, or a Keychain error), keep the new grant in memory,
    raise a visible "Plaud sign-in could not be saved" state, and retry the write. Never fall back to
    a file or plaintext.
- **Concurrency boundaries that make one Mutex correct:**
  - Android: no `android:process` attribute anywhere. WorkManager, the callback activity and any
    future media service all run in the default process. A manifest test enforces this (T-03).
  - Mac: **single-instance lock.** `FileChannel.tryLock()` on `<AppSupport>/instance.lock`. A second
    launch shows "already running" and exits. Two JVMs refreshing the same Keychain grant would replay
    and revoke the family. The lock file is never deleted; the OS releases the lock on exit.
- **Pending authorisation state:** the PKCE verifier and `state` live in SecretStore entry
  `oauth.pending.plaud` with a 10-min expiry. They are single-use, removed on first read, so they
  survive Android killing the process while the browser is in front. On Mac they stay in memory.
  State is checked first, with a constant-time compare (as probe.py:404-407 does). Only then is an
  `error` parameter read and the code exchanged.
- Every authorize, token and refresh request carries `resource=https://mcp.plaud.ai/mcp`
  (probe.py:359,422,434; RFC 8707).
- **Scope check after every token response:** the granted scope must include `file-audio` (the
  server's defaults omit it, P1 D-01). If it is missing, the state is NeedsReconnect("Audio access
  was not granted").
- **Revocation / Disconnect:** best-effort `POST /revoke` with `client_id` and the token, then remove
  the local entries whatever the result. Note: the server advertises
  `revocation_endpoint_auth_methods_supported: ["client_secret_post"]` (G1:17), so a public client's
  revoke may be refused (open question Q1). Disconnect copy must therefore say the grant may remain on
  Plaud's side until it expires or is removed there. Disconnect never deletes recordings or the
  SourceAccount row (those rows go to a "disconnected" state).
- **What the user sees:** one connection state per source:
  `Connected · Refreshing · Offline · NeedsReconnect(reason, since)`.
  - NeedsReconnect shows a persistent library banner and a Settings row: "Plaud sign-in expired. New
    recordings are not being fetched since <time>", with a [Reconnect] button. It uses an icon plus
    text, never hue alone (measured-interface rule).
  - Sync jobs move to `waiting_for_auth` (not `failed`) and resume after reconnect.
  - Android shows a notification when this happens in the background; Mac uses the banner and a dock
    badge.
  - "Last successful sync" is always visible. This feeds SYNC-05's visible-alert machinery: a dead
    grant is never "success with 0 new".

**Rationale:** G1:84 shows rotation. A crash between the server rotating and our write is the only
client-side window we can close, and persisting before use closes it. A response lost in transit
cannot be fixed by the client; it ends in NeedsReconnect, never silence (PITFALLS.md:312).

**Claude's discretion:** Ktor `Auth` bearer plugin as the transport with `refreshTokens` delegating to
`PlaudTokenManager`, or a hand-rolled interceptor. Never rely on Ktor's internal refresh
de-duplication as the single-flight guarantee. Backoff constants. Notification channel naming.

---

## D-14 — Automated no-delete check (SC-3)

**Selected: four layers. The static scan is the CI gate, proven red by a planted delete.**

1. **Static scan `scripts/no-delete-scan.sh`**, registered as Gradle Exec task `noDeleteScan`, which
   joins `check` the same way `appNameScan`/`licenceHeaderScan` do (build.gradle.kts:14-24). So CI's
   `./gradlew check` (ci.yml:67-68) fails on a hit. Exit codes 0/1/2 and `git grep --untracked`, as in
   licence-header-scan.sh.
   - **Scope:** `*.kt *.kts *.java *.sql *.xml` under `shared androidApp desktopApp`, *main* source sets
     only. Test source sets (`src/*Test*/`, `src/androidTest/`) are excluded: they delete temp dirs
     legitimately (OpusPlayerTest.kt:16, AnthropicSdkSpikeTest.kt:136), and main code cannot call
     test code.
   - **Forbidden patterns (case-sensitive ERE):**
     - File system: `\.delete([^A-Za-z0-9_]|$)` (File.delete, ContentResolver.delete, Okio/Room/Ktor
       `.delete(`, `import ….delete as x`), `::delete`, `deleteIfExists`, `deleteRecursively`,
       `deleteOnExit`, `deleteFile\(`, `deleteDatabase\(`, `deleteSharedPreferences\(`,
       `deleteDocument\(`, `createDeleteRequest`, `createTrashRequest`, `moveToTrash`, `\.truncate\(`,
       `setLength\(`, `REPLACE_EXISTING`, `ATOMIC_MOVE`, `atomicMove`, `renameTo\(`, `Files\.move\(`.
       A move or rename onto an existing name replaces it, which is a delete.
     - HTTP: `HttpMethod\.Delete`, `(^|[^A-Za-z_])DELETE([^A-Za-z_]|$)` (also catches SQL `DELETE FROM`
       and trigger SQL), `trashed`, `emptyTrash`.
     - DB: `@Delete([^A-Za-z]|$)`, `DROP TABLE`.
     - MCP: `"(delete|remove|trash|purge|archive|update|write)_` (a tool-name string literal).
     - Processes: `ProcessBuilder`, `Runtime\.getRuntime\(\)\.exec` (no `rm` by shell-out).
     - One HTTP client: `HttpClient\(` outside the single factory file (makes layer 3 impossible to skip).
   - **Allowlist `scripts/no-delete-allow.txt`:** `path<TAB>pattern<TAB>reason`. An entry that no
     longer matches anything **fails** the scan, so stale exemptions cannot pile up. Expected entries:
     - the vault commit file (ATOMIC_MOVE / renameTo for staging→vault and for →quarantine);
     - the one staging-discard function (`deleteIfExists` on `.part`);
     - the trigger SQL (`DELETE`);
     - the HttpClient factory.
     Hand-written Room migrations that rebuild a table (`DROP TABLE`) each need their own entry *and* a
     migration test proving `audio_blob` rows survive.
   - **Existing code the scan will flag now:** ImportCopier.kt:67,70 and DropImport.kt:45,53,56. They
     move into the sanctioned VaultStore/staging files during spike retirement (D-32), and
     `REPLACE_EXISTING` on the temp copy (DropImport.kt:45) is dropped (the temp file is fresh from
     `createTempFile`).
   - **Ceiling, stated:** deliberate obfuscation (reflection on a string assembled from "del"+"ete") is
     not caught. Layers 2-4 and review cover it. The upgrade path, if it ever matters, is a detekt
     `ForbiddenMethodCall` rule on resolved symbols.
2. **Architecture.**
   - `VaultStore` exposes `stage() / commit(staged, sha256) / open(sha256) / exists / verify`. There
     is no delete, overwrite or move-out.
   - Committed vault files are made read-only (`setReadOnly()` / POSIX 0444), so an accidental
     `FileOutputStream` on a vault path throws instead of truncating audio.
   - **A corrupt existing hash-named file is quarantined, never overwritten.** It is moved to
     `vault/quarantine/<sha>.<ext>.<epochMs>` before the verified copy is committed. This tightens the
     WR-03 behaviour (ImportCopier.kt:62-67 / DropImport.kt:49-53 replace in place), so not even
     corrupt bytes are destroyed.
   - `Staging.discard(path)` checks that the real path's parent equals the staging dir and that the
     name matches `^[A-Za-z0-9-]+\.part$`, else it throws. Staging is a sibling dir of the vault on the
     same filesystem, so rename stays atomic.
   - Import is **copy-only**: user source files (share, drag-drop, Drive) are never moved or deleted.
3. **Runtime guards, one test each.**
   - (a) The single HttpClient factory installs a plugin that throws on method DELETE, and on any
     PATCH/PUT body containing `"trashed"`, for every host.
   - (b) Plaud MCP calls take a closed `enum class PlaudTool` holding only the read tools D-03
     chooses. The call site cannot pass a free string. G1 shows every exposed tool is read-only
     (BRIEF VERIFIED FACTS), and the enum keeps it that way if Plaud adds write tools.
   - (c) DB triggers created in schema v1: `CREATE TRIGGER audio_blob_no_delete BEFORE DELETE ON
     audio_blob BEGIN SELECT RAISE(ABORT,'audio is never deleted'); END;` and the same on `recording`
     (deletion is a tombstone, ARCHITECTURE.md:255,280). A Room test asserts that a raw DELETE raises.
4. **Red proof.**
   - **Permanent, every CI run:** `scripts/test_no_delete_scan.py`, a red/green self-test in the
     style of test_licence_header_scan.py, added to ci.yml next to it. In a temp git repo it plants
     each forbidden form (`File(vault,"x").delete()`, `Files.deleteIfExists(p)`, `import
     java.nio.file.Files.delete as zap`, `val d = File::delete`, `client.delete(url)`, `@Delete fun`,
     `"DELETE FROM audio_blob"`, `"delete_file"`, `Files.move(a,b,REPLACE_EXISTING)`) and expects exit 1
     for each. It also checks:
     - a sanctioned call inside the allowlisted file gives exit 0;
     - the same call in a non-allowlisted file gives exit 1;
     - a stale allowlist entry gives exit 1;
     - test source sets are ignored.
     Planted strings are assembled at run time, so the test file never trips the scan.
   - **One-off, captured in evidence:** a PR commit adds `File(vaultDir, name).delete()` to shared
     main. CI goes red on `noDeleteScan`; the run URL and output are recorded, then the commit is
     reverted (the same pattern as the P1 D-30 AGPL canary). This is the "planted delete fails CI"
     proof SC-3 asks for.

**Rationale:** PITFALLS.md:114,121,320 ("grep for delete calls") and the Init no-delete decision. A
grep alone is the weak form. The architectural, runtime and trigger layers make the scan a tripwire
over a design that already has no delete verb.

**Claude's discretion:** shell vs Python for the scanner itself (match the repo's bash scanners). Exact
regex spelling. Quarantine dir name. Whether `recording` gets the trigger in v1 or with the tombstone
column (it must exist before Phase 8).

---

## D-17 — Import entry points (security of untrusted input)

**Selected:**
- **Android share:**
  - Accepts `ACTION_SEND` and `ACTION_SEND_MULTIPLE` (`audio/*`, plus `application/ogg` and
    `application/octet-stream`, because some senders mislabel Ogg). The type is decided by sniffing
    (D-16), not by the MIME string.
  - URIs are read from `EXTRA_STREAM` (single Uri / `ArrayList<Uri>`) **and** from `ClipData`, with
    de-duplication. A batch is capped at 100 URIs.
  - Every URI passes `isShareableScheme` (ImportCopier.kt:26; content only, WR-04).
  - **New gate:** refuse any `content://` URI whose authority resolves to **our own package**
    (`packageManager.resolveContentProvider(authority, 0)?.packageName == packageName`). Our process
    can open our own non-exported providers (androidx-startup now, WorkManager, a FileProvider for
    Phase 5 export), so a hostile sender could make us copy our own private files into the vault and
    later Drive. This is the same confused-deputy that WR-04 closed for `file://`, reached through
    `content://`.
- **Android in-app picker: yes.** `ACTION_OPEN_DOCUMENT` (multiple, `audio/*`). The URIs go through
  the same gate. No persistable permission is taken, because the file is copied at once.
  - **URI-grant lifetime:** a share grant is tied to the receiving component. The copy from the
    content URI must finish while that grant is alive. Either copy in the activity-scoped job, or
    start the foreground service with the URIs in `ClipData` plus `FLAG_GRANT_READ_URI_PERMISSION`.
    Never queue a bare URI string into WorkManager for later.
- **Mac:** drag-drop (existing) plus File > Import… with the native `FileDialog` (multi-select). Only
  regular files are accepted (`Files.isRegularFile`); directories are refused in v1. The source is
  read through NIO and never moved, renamed or deleted.
- **Untrusted metadata on every path:**
  - The display name is used only as a sanitised title: strip C0/C1 control characters and bidi
    overrides (U+202A-202E, U+2066-2069), trim, cap at 200 chars.
  - It never appears in a path: storage names are `<sha256>.<ext>` with `safeExt` (ImportCopier.kt:16-19).
  - It is never logged (C-03, ImportCopier.kt:29).
  - The declared `SIZE` is a progress hint only. A disk-free check before the copy and clean ENOSPC
    handling (the staging file is discarded and the item is shown "not imported — disk full") are the
    real guard.
- **Decoders parse attacker-chosen bytes** (Concentus, the own Ogg reader, whatever D-21 picks):
  - They bound every allocation from header fields (Ogg page/segment sizes, channel count, header
    lengths).
  - A truncated/corrupt fixture test per format asserts "playback error, app alive".
  - A playback failure never changes the blob's `safe` state.

**Rationale:** WR-04 (01-REVIEW-FIX.md:81) shows the confused-deputy class is real here. Android's
own-process provider access is the remaining hole.

**Claude's discretion:** the batch cap value; activity-scoped copy vs a foreground service
(coordinate with D-30); title sanitiser details beyond the listed ranges.

---

## D-18 — Google Drive inbox under drive.file

**Selected:**
- **Scope `drive.file` only**, which is locked. Security adds a reason beyond verification cost: a
  leaked `drive.readonly` token exposes the operator's *entire* Drive, while a leaked `drive.file`
  token exposes only Markora's files. drive.readonly stays rejected for personal builds too.
- **Wave-0 measurement decides the inbox shape** (operator account, no code shipped): two checks with
  a drive.file token, each recorded as evidence:
  - **M1:** the app creates folder `<APP_NAME> Inbox`. The operator uploads a file into it from the
    Drive web UI. Does `files.list q="'<id>' in parents and trashed=false"` return it?
  - **M2:** the operator selects a folder through the Picker (desktop: system browser, BRIEF fact).
    Are its existing children, and a file added afterwards, visible?
  - If **M1 or M2 is yes**, build a zero-touch inbox on that mechanism.
  - If **both are no** (my prior, and the BRIEF's), the "inbox" is a **pick-to-import** action:
    - Mac: the Google Picker in the system browser (drive.file grant per picked file).
    - Android: the SAF `ACTION_OPEN_DOCUMENT` picker, where Drive appears as a DocumentsProvider.
      Files arrive as `content://` through the D-17 gate, with **no** Drive token.
    - Report the SC-2 wording gap to the operator explicitly. Never paper over it.
- **Inbox files are read-only to us.** No delete, no trash, no move to a "Processed" folder, no
  rename, no `appProperties` writes on user files. "Processed" is a **local ledger** row
  `(driveFileId, driveSha256OrMd5, importedSha256, importedAt)` per device. Each device importing the
  same Drive file is *correct* (both vaults should hold it), and the D-09 audio-hash dedupe collapses
  identity.
- **Untrusted Drive input:**
  - List with an explicit `fields=` set.
  - Skip Google-native types and shortcuts (`application/vnd.google-apps.*`).
  - Drive `mimeType` and `name` are hints only. Sniffing decides the type; names get the D-17
    sanitiser.
  - Download `alt=media` into staging.
  - **Verify against Drive's `sha256Checksum`** (fall back to `md5Checksum` if absent) before commit.
    On a mismatch, discard the staging file and retry.
  - The Google bearer is sent only to `https://www.googleapis.com` (T-04).

**Rationale:** BRIEF VERIFIED FACTS (drive.file per-file semantics; app-created-folder visibility
UNVERIFIED); STACK §5 / PITFALLS.md:233-245.

**Claude's discretion:** inbox folder naming beyond `APP_NAME`; poll cadence (D-04 owner); whether
Mac also offers the Drive-for-Desktop local folder through ordinary drag-drop (it needs no code).

---

## D-19 — Drive OAuth in Phase 2

**Selected:**
- **Android:** `Identity.getAuthorizationClient(ctx).authorize(...)` with the single scope
  `https://www.googleapis.com/auth/drive.file`, as a string (no google-api-services-drive dependency).
  - Started from a user action. **The app stores no Google token:** Play services caches and refreshes
    it, and every Drive call asks `authorize()` for a fresh access token.
  - In a worker, `hasResolution()==true` means the state becomes `Drive: NeedsReconnect`. The worker
    never tries to show UI.
  - Console setup: an Android OAuth client bound to `com.markxailabs.markora` plus the SHA-1 of
    *each* signing key (debug and release), in the same GCP project as the consent screen.
  - Licensee: `play-services-auth` ships under the Android SDK licence. It needs an explicit
    `allowUrl`, not an SPDX id. Check this in the plan.
- **Mac:** a Google "Desktop app" OAuth client. System browser, loopback on `127.0.0.1` with an
  ephemeral port (Google accepts any loopback port for Desktop clients), PKCE S256 and `state`. The
  same `OAuthPkceFlow` in commonMain serves Plaud, with a different authorisation server config.
  - The refresh token lives in SecretStore entry `drive.grant` (Keychain).
  - The Desktop client "secret" is not confidential by Google's own definition for installed apps,
    but it stays **out of git** (gitleaks/detect-secrets would flag `GOCSPX-`). It is injected at
    build time from a Keychain item into a generated constant. CI builds get an empty value and show
    "Drive not configured in this build".
  - Disconnect: `POST https://oauth2.googleapis.com/revoke`, then remove the entry.
- **Granular consent:** after every grant, check that the token's scopes include `drive.file`. The
  user can untick the box on Google's consent screen. If it is missing, show "Drive access wasn't
  granted", not a broken connected state.
- **Consent screen "In production" is a precondition of the Phase 2 Drive smoke run**, recorded in
  evidence (a screenshot of the console status, typed by the operator). Testing mode gives 7-day
  refresh tokens (PITFALLS.md:236). drive.file is non-sensitive, so no verification is needed for
  personal use.
- **Shared with Phase 5:** one `DriveAuth` with `suspend fun accessToken(interactive: Boolean)`, which
  returns a token or a NeedsReconnect result. Phase 5 backup reuses it unchanged.
- Show the connected Google account using `about.get?fields=user(emailAddress,permissionId)`, with no
  extra scopes. Store `permissionId` in the DB so Phase 5/8 can warn when Mac and Android are signed
  in to different Google accounts.

**Rationale:** BRIEF VERIFIED FACTS; STACK §5; PITFALLS.md:243 ("never fail backups silently").

**Claude's discretion:** exact play-services-auth version; whether Android uses
`revokeAccess` (if the pinned version has it) or only forgets locally; loopback page copy.

---

## D-26 — SecretStore expect/actual

**Selected:**
- **Interface (commonMain):**
  ```kotlin
  interface SecretStore {
      suspend fun get(key: SecretKey): SecretRead      // Present(Secret) | Missing | Unavailable(transient) | Corrupt
      suspend fun put(key: SecretKey, value: Secret)   // atomic replace, durable before return
      suspend fun remove(key: SecretKey)
  }
  ```
  `SecretKey` is a closed enum: `DEEPGRAM_KEY, ANTHROPIC_KEY, PLAUD_GRANT, OAUTH_PENDING_PLAUD,
  DRIVE_GRANT` (Mac only). Adding a provider means adding a row.
  - **`Unavailable` is not `Missing`.** A locked Keychain (`errSecInteractionNotAllowed`) or a
    transient Keystore error must never be read as "no token". Otherwise the app would start a fresh
    DCR or a reconnect and orphan a good grant.
- **Naming:** derived from the frozen app id `com.markxailabs.markora`, **never from APP_NAME**, so a
  rename cannot orphan secrets. The lowercase id also passes the case-sensitive APP_NAME scan
  (app-name-scan.sh:18). The Phase 1 dev items `markora-deepgram` / `markora-anthropic` are **not**
  reused. They were created by `/usr/bin/security`, whose ACL trusts the `security` binary itself, so
  any same-user process can read them silently. They stay the stt-eval harness's items. The app's
  keys are typed once in Settings (that entry UX is SC-5 anyway).
- **Android actual: platform Keystore only, no Tink, no Jetpack Security.**
  `androidx.security:security-crypto` (EncryptedSharedPreferences/EncryptedFile) is deprecated
  upstream. Tink would be a new dependency for what about 60 lines of platform API do (STACK
  Supporting Libraries: "No third-party library needed").
  - Key: `KeyGenParameterSpec("com.markxailabs.markora.secretstore.v1", PURPOSE_ENCRYPT|PURPOSE_DECRYPT)`,
    `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, `setKeySize(256)`,
    `setRandomizedEncryptionRequired(true)`, `setUserAuthenticationRequired(false)` and
    `setUnlockedDeviceRequired(false)`. Background sync must read the Plaud grant while the phone is
    locked. TEE-backed; **no StrongBox** (its latency, and failures on some Samsung firmware, buy
    nothing at this threat level).
  - Values: `AES/GCM/NoPadding`, Keystore-generated IV, **AAD = the SecretKey name**, which binds a
    ciphertext to its slot so entries cannot be swapped. Stored as base64(`v1`‖iv‖ct) in a private
    `SharedPreferences` file `secretstore` written with `commit()`. `commit()` is atomic and returns
    success, which D-02 checks. `remove()` is `Editor.remove`, so there is no file delete and nothing
    for the no-delete scan to exempt.
  - `KeyPermanentlyInvalidatedException` / `AEADBadTagException` / a missing key alias all map to
    `Corrupt`. The UI shows "re-enter key" or "reconnect". Never crash, never fall back to plaintext.
- **Mac actual: JNA to Security.framework, `SecItem*` API** (`SecItemAdd`, `SecItemCopyMatching`,
  `SecItemUpdate`, `SecItemDelete`, with CFDictionary built through CoreFoundation). The deprecated
  `SecKeychain*GenericPassword` calls are rejected (permanence).
  - Attributes: `kSecClass=kSecClassGenericPassword`, `kSecAttrService="com.markxailabs.markora"`
    (**`com.markxailabs.markora.dev`** when not running from the packaged `.app`, e.g. `./gradlew
    run`), `kSecAttrAccount=<SecretKey name>`, `kSecAttrLabel="<APP_NAME> <human name>"` (cosmetic,
    never used for lookup), `kSecAttrSynchronizable=false`, `kSecValueData=UTF-8 bytes`.
    `kSecAttrAccessible` is **omitted**. Without a Team-ID keychain-access-group entitlement the app
    cannot use the data-protection keychain, so items go to the file-based login keychain, where that
    attribute does not apply.
  - Writes: `SecItemUpdate`, falling back to `SecItemAdd` on `errSecItemNotFound`. One call, which
    meets D-02's persist-before-use.
  - **Why a separate dev service:** a `./gradlew run` process is the JDK's `java` binary. The item ACL
    then trusts `java`, which means any Java program on the Mac (a Gradle daemon running another
    project's build script) can read it silently. Keeping dev secrets apart limits that exposure to
    dev keys. The packaged app's process is its own launcher, so production items trust only the app.
  - **Code-signing caveat:** with ad-hoc signing every rebuild changes the code hash, so macOS asks
    "allow access?" after each update. A stable self-signed code-signing identity, or a Developer ID,
    fixes this (open question Q5). Never tell the operator to choose "Always allow" for `java`.
  - JNA is dual-licensed LGPL-2.1 / Apache-2.0. Confirm Licensee accepts it through the Apache-2.0
    choice (open question Q8). JNA is a runtime dependency, not source, so the licence-header scan is
    unaffected.
- **Backup exclusion:**
  - Keep `android:allowBackup="false"` (AndroidManifest.xml:8). **Add `android:dataExtractionRules=
    "@xml/data_extraction_rules"`.** On Android 12+ (targetSdk 37 here), `allowBackup="false"` stops
    cloud backup but **does not stop device-to-device transfer**.
  - The rules file excludes every domain in **both** `<cloud-backup>` and `<device-transfer>`: `root`,
    `file`, `database`, `sharedpref`, `external`, and the `device_*` variants.
  - Excluding the vault and DB from device-to-device is deliberate, not only for secrets. A cloned
    install would carry the same device/HLC node id into Phase 8 two-device sync, and that corrupts
    sync. The designed restore path is Phase 5 Drive.
  - Test: a JVM unit test parses `res/xml/data_extraction_rules.xml` and asserts all domains are
    excluded in both sections. A second test reads the merged manifest (`processDebugMainManifest`
    output) and asserts `allowBackup=false`, the `dataExtractionRules` reference, and no
    `android:process` anywhere (T-03).
  - Mac: Time Machine copies `login.keychain-db`, but encrypted by the login password. It is the
    platform secret store, not an app backup. This residual should be stated in the SC-5 evidence,
    not hidden.

**Rationale:** P1 D-31 (01-CONTEXT.md:181-185); PITFALLS.md:274,302; STACK Supporting Libraries.

**Claude's discretion:** expect/actual vs an interface injected per platform (D-29 owner); the
CFDictionary helper shape; whether to add `android:hasFragileUserData="true"` (offers to keep
the vault on uninstall, which fits the core value; the restored install sees Keystore-orphaned
secrets as `Corrupt`, which is already handled).

---

## D-27 — Providers in Phase 2 and the zero-spend one-tap test

**Selected:**
- **Deepgram and Anthropic only.** REQUIREMENTS.md:130 makes Deepgram the only STT provider in v1,
  and Claude is the only LLM (CLAUDE.md). Voyage is not in REQUIREMENTS and is added as a registry row
  when its phase needs it (YAGNI). The registry is data: `{id, secretKey, testRequest, classify}`.
- **Zero-spend tests (GET metadata endpoints, no billable work):**
  - **Deepgram:** `GET https://api.deepgram.com/v1/projects`, `Authorization: Token <key>`.
    401 → Invalid. **403 → "Key accepted, limited permissions"**, counted as a pass with a note,
    because member- or usage-scoped keys may be denied project listing yet still transcribe. This
    is UNVERIFIED (Q7) and must be confirmed with a real scoped key at plan time.
  - **Anthropic:** `GET https://api.anthropic.com/v1/models?limit=1` with `x-api-key` and
    `anthropic-version: 2023-06-01`. Free.
  - **Rule for any future provider without a free metadata endpoint:** send a deliberately invalid
    body (unknown model) and treat 401/403 as Invalid and 400/404/422 as Valid. This is accepted only
    after a known-bad key is measured to return 401 *before* body validation for that provider.
- **Classification (shared):**
  - 2xx → Works.
  - 401 → Rejected.
  - 403 → provider-specific, as above.
  - 429 → "Rate limited, try later", with no judgement on the key.
  - 5xx → "Provider problem (HTTP n)", no judgement.
  - IOException → "Can't reach provider".
  - The key is trimmed of whitespace. Internal whitespace or a length over 512 is refused before any
    request.
- **Tests:** MockEngine unit tests for every classification branch. A test asserts the request
  method is GET and the path is the free endpoint, so a refactor cannot silently point the test at a
  billable route.

**Rationale:** SC-5 ("test it with one tap"); P1 D-33 spend discipline (01-CONTEXT.md:193).

**Claude's discretion:** timeouts (10 s suggested); whether Save runs the test automatically.

---

## D-28 — Plaud/Drive tokens in SecretStore; key change, removal and failure UX

**Selected:**
- **Entries:** `PLAUD_GRANT` and `OAUTH_PENDING_PLAUD` on both platforms; `DRIVE_GRANT` on Mac only
  (Android holds no Google token, D-19). Nothing token-shaped goes in Room, files, logs, Drive or
  backups. The DB holds only non-secret state: connection status, `since`, `lastSyncAt`, account id
  hash/region, Google `permissionId`, last test result `{status, checkedAt}` per provider.
- **Key field UX:**
  - Password field (`KeyboardType.Password` + `PasswordVisualTransformation`, autocorrect off, so the
    IME does not learn the key).
  - After saving, the full key is **never shown again**. The row shows `•••• last4`, with
    [Test] [Replace] [Remove].
  - Replace overwrites atomically and resets the stored test result. Remove asks for confirmation;
    jobs that need the key then wait in "needs <provider> key" and do not fail.
  - The status carries icon + text + time ("Works · checked 14:02"), never hue alone.
- **Failure display:** the mapped text from D-27 plus the HTTP status. **Never the raw response
  body**: some providers echo part of the key in error messages.
- **Plaud / Drive rows:** "Connected · account ••8c94 · last sync <t>" with [Disconnect], or
  "NeedsReconnect since <t>" with [Reconnect]. Disconnect copy: "Recordings already in your library
  stay. <APP_NAME> stops fetching new ones." It also includes the D-02 revoke caveat.

**Claude's discretion:** layout, copy wording (the operator approves), whether to show a Plaud grant age.

---

## Trust contracts (other plans must honour)

- **T-01 Secret type and no-log rule.**
  - `@JvmInline value class Secret(private val v: String)` with `toString() = "Secret(***)"`. Keys,
    access/refresh tokens, auth codes, PKCE verifier, `state`, `client_id` and
    `registration_access_token` are typed `Secret` end to end, so `data class` toString and string
    templates mask them.
  - **Never logged, shown or thrown:**
    - those values;
    - `Authorization` / `x-api-key` / `xi-api-key` headers;
    - **presigned download URLs**: a URL is a one-hour bearer capability, so log the host only;
    - recording titles, display names, transcript text, full content URIs, file paths that contain
      names, Plaud user id/email (an 8-hex hash at most, as the probe does);
    - Drive file names.
  - Exceptions from HTTP code are logged as `e::class.simpleName` + status only. Ktor
    `ResponseException.message` embeds the URL and body text, so it is never logged or shown (the
    pattern already exists at ImportCopier.kt:44-45).
  - Ktor `Logging` plugin: banned in main source sets (add it to the scan).
  - No crash-reporting SDK.
  - **Test:** a JVM test runs the fake-Plaud connect → refresh → list → download flow with sentinel
    values (`SENTINEL-RT-…`, `SENTINEL-AT-…`, a presigned URL carrying `X-Amz-Signature=SENTINEL`)
    through the single `Log` facade with a capturing sink. It asserts that no sentinel appears in
    the logs, in any thrown exception's `toString()`, or in UI state strings. The Android device
    smoke reuses the WR-02 logcat leak count (01-REVIEW-FIX.md:50-62).
- **T-02 SecretStore.**
  - The closed `SecretKey` enum; the namespace comes from the frozen app id, never APP_NAME.
  - `put` is durable before it returns.
  - `Unavailable` ≠ `Missing` ≠ `Corrupt`, and callers treat them differently.
  - Secrets never go to Drive in Phase 5 or two-device sync in Phase 8. Each device signs in and
    enters keys itself (ARCHITECTURE.md:380).
- **T-03 Token concurrency.**
  - All Plaud token access goes through the one `PlaudTokenManager` Mutex, with persist-before-use and
    the same-token retry rule.
  - Android: no `android:process` anywhere (merged-manifest test).
  - Mac: single-instance file lock taken before any network call.
- **T-04 Bearer audience pinning.**
  - The Plaud bearer goes only to `https://mcp.plaud.ai`; the Google bearer only to
    `https://www.googleapis.com` / `oauth2.googleapis.com`.
  - **Presigned S3 downloads use an unauthenticated client** (no Auth plugin, no default headers),
    https only, IP-literal and loopback hosts refused.
  - OAuth discovery endpoints must stay on the pinned issuer host.
  - No custom TrustManager, no cleartext (Android default for targetSdk ≥ 28 stays). No certificate
    pinning: rotation breakage is worse than the rogue-CA risk at this threat level.
- **T-05 One HttpClient factory.** Every `HttpClient` is built by one factory file. It installs the
  DELETE/`trashed` refusal plugin and response-size caps (16 MiB for JSON-RPC/metadata bodies; audio
  is streamed). The scan forbids `HttpClient(` elsewhere.
- **T-06 Plaud tool allowlist.** MCP calls take `enum class PlaudTool` (read tools only). Adding a
  value is a reviewed change, and the scan rejects destructive-looking tool-name literals.
- **T-07 VaultStore has no destructive verb.**
  - stage / commit / open / verify only.
  - Committed files are read-only.
  - Corrupt existing copies are quarantined, never overwritten.
  - `.part` files are discarded only through the guarded `Staging.discard`.
  - Imports copy and never move the user's source.
- **T-08 No-delete gate.**
  - `noDeleteScan` in `check`, with the allowlist failing on stale entries.
  - `test_no_delete_scan.py` red/green in CI.
  - `audio_blob` and `recording` BEFORE DELETE triggers, with a test.
  - The one-off planted-delete CI-red evidence.
  - A plan that adds a delete-like call must add an allowlist row with a reason in the same diff.
- **T-09 Untrusted import input.**
  - `content://` only, and never our own authority.
  - Batch cap; copy completes while the URI grant is alive.
  - Display names: sanitised titles only, never paths or logs.
  - Type by sniffing.
  - Drive downloads verified against Drive `sha256Checksum`/`md5Checksum`.
  - Decoders bound their allocations and fail closed without touching `safe`.
- **T-10 Backup exclusion.** `allowBackup=false` + `dataExtractionRules` excluding every domain in
  cloud-backup and device-transfer, with tests. Device identity (Phase 8 node id) is never cloned.
- **T-11 OAuth flow invariants** (one `OAuthPkceFlow` in commonMain for Plaud and Mac Drive):
  - PKCE S256 with a 32-byte verifier; 16-byte `state` compared constant-time and checked before
    `error`/code.
  - `resource` parameter for Plaud.
  - Exact redirect constants: `com.markxailabs.markora:/oauth/callback` (Android Plaud) and
    `http://127.0.0.1:<registered port>/callback` (Mac).
  - Pending state is single-use with a 10-min expiry; an unsolicited callback is dropped.
  - Granted scope verified: `file-audio` for Plaud, `drive.file` for Drive.
- **T-12 Never silent.**
  - Auth loss is a visible `NeedsReconnect(reason, since)` per source; dependent jobs wait, they do
    not fail.
  - "Last successful sync" is always shown.
  - Disconnect never deletes recordings, rows or Drive files.
- **T-13 Zero-spend key tests.** GET free endpoints only, with the method/path pinned by a test.
  Classification as in D-27. Never display raw provider bodies.
- **T-14 Drive scope and writes.**
  - `drive.file` only, with the granted scope checked.
  - Inbox files are never written, moved, renamed, trashed or deleted; "processed" lives in a local
    ledger.
  - Consent screen "In production" before any Drive evidence run.

## Canonical refs
- RFC 8252 (OAuth for native apps): §7.1 private-use scheme, §7.3 loopback, §8.1 PKCE, §8.3 loopback IP literal.
- RFC 7636 (PKCE), RFC 8707 (resource indicators), RFC 7009 (revocation), RFC 7591/7592 (DCR / management).
- OAuth 2.0 Security BCP (RFC 9700): refresh-token rotation and replay detection for public clients.
- developer.android.com/guide/topics/data/autobackup and /about/versions/12/behavior-changes-12#backup-restore (dataExtractionRules; allowBackup=false does not stop device-to-device on 12+).
- developer.android.com/privacy-and-security/keystore (KeyGenParameterSpec, GCM).
- developer.android.com/identity/authorization (AuthorizationClient + drive.file).
- developers.google.com/identity/protocols/oauth2/native-app (Desktop loopback + PKCE); developers.google.com/workspace/drive/api/guides/api-specific-auth (drive.file non-sensitive).
- Apple Security.framework: SecItemAdd / SecItemCopyMatching / SecItemUpdate; kSecUseDataProtectionKeychain (needs entitlement, hence not used).
- Repo: G1-ingest.md:14,17,41,42,51,82,84; probe.py:40,344-436; AndroidManifest.xml:8; ImportCopier.kt:16-26,62-70; DropImport.kt:45-56; build.gradle.kts:14-24; scripts/licence-header-scan.sh + test_licence_header_scan.py (pattern for the new scan); 01-CONTEXT.md:43-48,181-185; PITFALLS.md:114,121,233-245,302,320.

## Open questions (not answered by any governing doc)
- **Q1** Does `POST https://mcp.plaud.ai/revoke` accept a public client (`client_id` only), given it
  advertises only `client_secret_post` (G1:17)? Measure in the operator smoke run. It decides the
  Disconnect copy.
- **Q2** Does Plaud match loopback redirects port-exactly or any-port (RFC 8252 §7.3)? It decides
  whether a busy port forces a new DCR on Mac.
- **Q3** What are Plaud's refresh-token idle and absolute lifetimes, and is there a reuse grace window
  after rotation? This sets the minimum background refresh cadence (assume ≥ 1 refresh per 24 h
  until measured).
- **Q4** M1/M2 drive.file visibility (D-18). It decides between a zero-touch inbox and
  pick-to-import, and whether SC-2's wording needs an operator decision.
- **Q5** Mac signing: does the operator have an Apple Developer ID, or should a stable self-signed
  code-signing identity be created, so Keychain ACLs survive app updates without prompts?
- **Q6** Does Samsung Smart Switch honour `dataExtractionRules` device-transfer exclusions? An optional
  device check; the rules are correct regardless.
- **Q7** Does Deepgram return 403 on `/v1/projects` for transcription-only scoped keys?
- **Q8** Does Licensee accept JNA's dual LGPL-2.1/Apache-2.0 declaration (and play-services-auth's
  Android SDK licence URL) under the current config?
