# Pitfalls Research

**Domain:** Companion app for a third-party voice recorder (Plaud Note Pro) on Android + macOS: device or cloud ingest, BYOK speech-to-text, LLM summaries, chat over your own recordings, Google Drive backup. Personal tool first, public launch later.
**Researched:** 2026-12-01
**Confidence:** MEDIUM overall. Platform and API limits are HIGH, taken from official docs. Plaud-side behaviour is MEDIUM, taken from open-source issue trackers and READMEs. Legal items are LOW to MEDIUM: they come from secondary sources and are **not legal advice**.

> **Phase key used below.** The roadmap is not written yet, so pitfalls map to these working phase names:
> **P0 Ingest spike** (choose and prove the device-access route) · **P1 Audio vault** (import, local store, integrity checks, never lose audio) · **P2 Transcription** · **P3 Summaries and templates** · **P4 Drive backup** · **P5 Ask and memory** (chat across recordings, citations, entities) · **P6 Platform hardening** (Android background work, macOS signing) · **PL Public launch** (legal, store, OAuth verification, consent UX).

---

## Critical Pitfalls

### Pitfall 1: Building on a reverse-engineered Plaud API when an official route now exists

**What goes wrong:**
The team copies plaud-toolkit or Riffado's calls to Plaud's internal web API. Plaud then changes the API and sync silently imports zero recordings. Or Plaud treats the access as a terms-of-service violation and suspends the account.

**Evidence (checked 2026-12-01):**
- Riffado issue #373, opened 2026-11-23, still in Backlog: on Plaud **4.0** accounts the legacy `/file/simple/web` endpoint returns HTTP 200 with zero files, and the v4 endpoint returns `"Please re-align version"`. The result is a sync that looks healthy and imports nothing. #327 reports the same in the BR region. https://github.com/riffado/riffado/issues/373
- Riffado's open issues also cover multiple Plaud regions (mainland China vs Global, #330), 403 errors from custom API hosts (#350) and v4 paging (#349). https://github.com/riffado/riffado/issues
- **Plaud now ships an official MCP server and CLI**, generally available since 2026-05-12 (v1.0.0). They use OAuth browser sign-in and expose `list_files`, `get_file`, `get_note` and `get_transcript`. `get_file` returns a "Temporary audio download URL (valid 24 hours)". The server is hosted in the US. https://docs.plaud.ai/plaud-mcp-cli/mcp.md and https://www.plaud.ai/blogs/news/introducing-plaud-mcp-and-cli
- Plaud's help centre says there is "no public, general-purpose Plaud API" today and points individuals to MCP/CLI. https://support.plaud.ai/hc/en-us/articles/60726890231449 (HTTP 403 when fetched directly; content taken from a search snippet, so treat as MEDIUM)
- The official OAuth API for third-party apps is "early beta / waitlist". The Partner API (client-credentials) has a rate limit of 10 requests/min on the token endpoint, and its regions are US and JP, with EU and SG "coming soon". (Search snippets of https://docs.plaud.ai/documentation/get_started/quickstart. The direct fetch of that page did not show the OAuth wording, so treat as MEDIUM.)

**Why it happens:** The open-source projects predate the official MCP/OAuth route, so copying them feels like the fastest start.

**How to avoid:**
- In P0, test the **official Plaud MCP OAuth route first**: OAuth, `list_files`, then `get_file`, giving a presigned audio URL that we download. It is sanctioned, account-scoped, read-only and survives 4.0 migrations. Use the reverse-engineered web API only as a fallback, kept behind one `PlaudSource` interface.
- Never treat "sync succeeded, 0 new files" as success when the device or app shows recordings. Raise a loud "source returned empty; reconnect?" state, which Riffado #373 explicitly lacks.
- Record the Plaud account's sign-in type early. Google- and Apple-linked accounts get no recordings through Riffado's email-code flow (https://github.com/riffado/riffado), and plaud-toolkit requires a password set via "Forgot password" (https://github.com/sergivalverde/plaud-toolkit).
- Store the API region per account. Plaud runs at least US, EU (`api-euc1.plaud.ai` per #373), APAC and CN.

**Warning signs:** HTTP 200 responses with empty lists; `status` codes below 0 in JSON bodies; a new "Plaud 4.0" banner in the Plaud app; recordings that appear in the Plaud app but not in ours.

**Phase to address:** P0 (route decision, with the empty-result alarm as a must-have). P1 (a reconciliation count of device or cloud recordings against imported ones).

---

### Pitfall 2: Direct BLE import treated as "free and independent" when it depends on a Plaud-issued key and fights the Plaud app

**What goes wrong:**
- Direct BLE needs a one-time key fetch from Plaud: a device signature plus your account's RSA key, obtained through Plaud's `gen_key` endpoint. Plaud also keeps a copy of that key, so the device's "end-to-end" encryption is not private from Plaud. https://github.com/roopen219/plaude-archiver (MIT, Note Pro verified on hardware 2026-10-24)
- "A device connected to the Plaud phone app does not advertise." The Plaud app must be disconnected before our app can see the device (same source). Running both on one phone means connection fights.
- Plaud's **official Embedded SDK binds a device to one app**: "Plaud devices can only be bound to one mobile application". Unbinding goes through cloud plus BLE (`POST /sdk/unbind`). https://docs.plaud.ai/plaud-embedded/device-binding-api-overview. Plaud support says unbinding **permanently deletes recordings on the device that were not synced**. https://support.plaud.ai/hc/en-us/articles/50938789884953-Unbind-device
- OpenPlod (MIT, 1.1.0 dated 2026-11-15) warns "do not reset or rebind a device to work around authorization errors". Its extraction is verified on **one** Note Pro, its Android path is experimental with no public APK, and its macOS build is not notarized. https://github.com/RemiPelloux/OpenPlod
- The device cipher has no integrity tag. Downloads are checked against Ogg page checksums instead (plaude-archiver).
- Protocol variants already exist (protocol-20 RSA vs protocol-30 ECC, plaude-archiver), so a firmware update can switch the scheme. No public report of a firmware update breaking third-party BLE was found. **UNVERIFIED either way.**

**Why it happens:** BLE looks like the "no cloud, no subscription" route, but it still has a Plaud-account dependency and adds the hardest engineering in the project: BLE on two OSes, a custom crypto handshake and firmware drift.

**How to avoid:**
- Do **not** use the Plaud Embedded SDK binding for the personal build. Rebinding moves the device away from the Plaud app and the unbind step can wipe unsynced audio.
- If BLE is pursued, make it macOS-first (two working MIT reference implementations exist), keep it read-only, never delete, and log the firmware version with every transfer.
- Treat BLE as a P0 spike with a kill criterion. Example: "lists and downloads 3 recordings, byte-verified, on the operator's device, in ≤ 3 days, or fall back to the cloud/MCP route."

**Warning signs:** The device never shows up in scans (the Plaud app is holding it); a "device bound to another account/app" error; a firmware update notice in the Plaud app; Ogg checksum failures.

**Phase to address:** P0 (decision and spike). P6 (firmware-drift monitoring). PL (anti-circumvention review, see Pitfall 3).

---

### Pitfall 3: Shipping publicly with decryption, "Plaud" branding and ToS exposure that were fine for personal use

**What goes wrong:** Things a single owner can reasonably do with their own device and account become legal exposure once they ship to strangers.

| Issue | What we found (checked 2026-12-01) | Personal use | Public launch |
|---|---|---|---|
| Plaud consumer ToS | Last updated 2025-11-14. The visible text allows suspension "immediately, without prior notice" at Plaud's sole discretion. The **reverse-engineering clause was not visible** in the truncated fetch. https://www.plaud.ai/pages/user-service-agreement | Account-suspension risk on the operator's own account. The official MCP route lowers it. | Needs a lawyer to read the full consumer ToS for every region |
| Plaud App User Agreement | "may not reverse-engineer, modify, or attempt to bypass the APP's security mechanisms" (search snippet of https://business-gamma.plaud.ai/terms/user, MEDIUM) | We don't touch the Plaud app binary. Using key material obtained via `gen_key` is arguably "bypassing security". **Lawyer.** | High risk if we redistribute a BLE decryptor |
| Commercial ToS | Last updated 2026-05-01. Bars reverse engineering or decompiling the Services "except where prohibited by law", and bars training competing transcription services. https://www.plaud.ai/pages/commercial-terms-of-service | N/A | Applies if we ever use Plaud business accounts |
| US DMCA §1201 | Decrypting an encrypted work without authority counts as "circumvention". The §1201(f) interoperability exception covers *computer programs*, and user audio files likely aren't one. https://www.law.cornell.edu/uscode/text/17/1201 | Low practical risk (own recordings, own key) | **Lawyer before distributing any BLE decryption code.** India (Copyright Act s.65A) and the EU have their own anti-circumvention rules, **UNVERIFIED** here. |
| Trademark | Plaud ToS: "Our trademarks and trade dress may not be used in connection with any product or service without the prior written consent of PLAUD LLC" (link above). Google Play: disclaimers don't cure trademark misuse, and the impersonation policy bans misleading names or icons. https://support.google.com/googleplay/android-developer/answer/9888072 | None | Don't put "Plaud" in the app name or icon. "Works with Plaud Note Pro" in the description only is the usual nominative-use pattern, but **needs a lawyer plus Plaud's consent or the Play team's view**. |
| Copied code licences | Riffado is **AGPL-3.0** (https://github.com/riffado/riffado). plaud-toolkit, plaude-archiver and OpenPlod are MIT. | Fine | Never paste Riffado code into a closed-source app. MIT code needs its notice kept. |

**How to avoid:** Keep the public-launch go/no-go as a legal gate in milestone PL with a written legal review. Prefer routes Plaud sanctions (MCP/OAuth, or the Plaud partner programme) for anything shipped publicly. Keep BLE decryption out of public builds unless counsel clears it. Track code provenance from day one, e.g. a `THIRD_PARTY.md` listing file, origin, licence and commit.

**Warning signs:** Any copied file without a provenance note; "Plaud" in a bundle ID, app name or icon; Plaud sending a C&D letter to any of the reference repos.

**Phase to address:** P0 (licence and provenance log). PL (legal review: blocking).

---

### Pitfall 4: Recording-consent obligations land on the app at public launch

**What goes wrong:** The recorder is passive, but a public app that transcribes and summarises other people's speech makes the publisher part of the processing chain.

- **US:** Most states are one-party consent. About 11–12 are all-party, generally including CA, FL, IL, WA and PA, and some apply the rule only to phone calls or only to in-person conversations. For calls across states, the stricter rule generally applies. https://www.justia.com/50-state-surveys/recording-phone-calls-and-conversations and https://www.rcfp.org/reporters-recording-sections/summary (secondary sources, MEDIUM)
- **India:** DPDP Act 2023 s.3(c)(i): the Act does "not apply" to "personal data processed by an individual for any personal or domestic purpose". https://dpdpa.com/dpdpa2023/chapter-1/section3.html. The DPDP Rules were notified on 2025-11-13/14, with main obligations phased in over about 18 months (≈ May 2027). Consent-notice duties sit on Data Fiduciaries. https://static.pib.gov.in/WriteReadData/specificdocs/documents/2025/nov/doc20251117695301.pdf. Work recordings may fall outside "personal or domestic". **Lawyer.** No specific Indian statute on recording in-person conversations was found. **UNVERIFIED.**
- **EU/GDPR:** Art. 2(2)(c) household exemption, "purely personal or household activity" (https://gdpr-info.eu/art-2-gdpr/, from known text; not fetched this session). It does not cover business meetings. A public app that processes EU users' recordings raises controller/processor and DPA questions.
- **v1 (personal, BYOK, no server):** MarkX processes nothing. The operator is the only user, under personal-use exemptions where they apply. The operator remains responsible for their own recording practice.

**How to avoid:**
- v1: show a one-time, non-blocking notice: "You are responsible for consent laws where you record". Keep a per-recording `consent_noted` flag as an optional field, since it is cheap now and costly to backfill.
- PL: first-run consent education (jurisdiction-aware copy), a privacy policy, a list of sub-processors (the user's chosen STT/LLM vendors), delete-everywhere (local, Drive, provider-side retention notes), and a DPA posture if a managed-key tier exists. **Lawyer for India, US and EU before launch.**

**Warning signs:** Marketing copy like "record meetings secretly / discreetly"; Play's Data safety form answered "no data shared" while audio goes to Deepgram or Anthropic.

**Phase to address:** P1 (schema field). PL (consent UX, privacy policy, Data safety form).

---

### Pitfall 5: Losing audio, the one failure the core value forbids

**What goes wrong:** Typical paths to loss:
1. "Delete from device after import" runs on a partial transfer.
2. A Plaud **unbind** wipes unsynced device recordings (Plaud support, Pitfall 2).
3. The local store is wiped (app uninstall on Android removes app-private storage) before the Drive upload finishes.
4. The Drive upload "succeeds" but stores a truncated file.
5. Plaud's presigned URL expires after 24 h during a long backlog.
6. The only copy lives in Plaud cloud and Plaud deletes or migrates it.

**How to avoid:**
- **v1 never deletes from the device or Plaud cloud.** If delete is ever added, copy plaude-archiver's guard: delete only when the integrity check passes **and** the device still lists the file at the size received, and refuse "delete all" when an unseen file exists or a recording is in progress (https://github.com/roopen219/plaude-archiver).
- Use a content-addressed vault: SHA-256 of the original bytes, kept immutable. Transcripts and summaries are derived artifacts that can be regenerated.
- Run a state machine per recording: `discovered → downloaded(verified) → backed_up(verified: Drive md5Checksum == local) → processed`. The UI shows "not yet backed up" counts in red-free text plus an icon. Never mark backed-up without a checksum match.
- Use resumable Drive uploads. Re-fetch Plaud presigned URLs on demand, never cache them for more than a few hours.
- On Android, store the vault where an uninstall doesn't silently erase it, or warn before uninstall. Mirror to Drive as the second copy.
- Write a "restore drill" test: wipe the local DB, rebuild from Drive, and get identical hashes.

**Warning signs:** Any code path that calls delete; backed-up counts derived from "upload returned 200" alone; no hash column in the schema.

**Phase to address:** P1 (vault plus state machine, the first must-have). P4 (verified backup plus restore drill).

---

### Pitfall 6: Hindi/Hinglish transcription quality assumed instead of measured

**What goes wrong:** The team picks a provider from English benchmarks. Hinglish output then comes back as Devanagari mixed with garbled romanisation, or with English words transliterated badly. Speaker labels swap mid-meeting. Summaries built on top amplify the errors.

**Evidence:**
- Deepgram's own Hinglish article reports WER from **26.97% to 69.53%** across models on identical Hinglish audio (vendor material, May 2026). https://deepgram.com/learn/hinglish-voice-ai-speech-recognition
- Academic work cites a 30–50% relative WER increase on code-switched vs monolingual input. https://arxiv.org/pdf/2203.16578
- AssemblyAI deprecated Universal-3.5 Pro on 2026-11-17. Its replacement, AssemblyAI-STT-3.7, does in-model code-switching across 32 languages including Hindi, and the old `code_switching` options now apply only to Universal-2. https://assemblyai.com/blog/universal-3-5-pro-code-switching-contextual-prompting. **Provider models churn monthly.**
- Multi-vendor code-switching benchmarks put ElevenLabs Scribe v2 and AssemblyAI at the top, but **none covered Hindi-English** (https://huggingface.co/blog/ServiceNow-AI/code-switching). No head-to-head Hinglish benchmark including Sarvam was found. **UNVERIFIED gap.**
- OpenAI's `gpt-4o-transcribe-diarize` is deprecated, with shutdown on 2027-02-26. https://developers.openai.com/api/docs/guides/speech-to-text

**How to avoid:**
- In P2, build a **20–30 minute golden set from the operator's own recordings** (English, Hindi, Hinglish; 1-speaker and multi-speaker). Hand-correct it once. Score every candidate provider on WER, script consistency, speaker-attribution accuracy and cost per hour. Re-run the set whenever a provider changes models.
- Choose an output-script policy up front (romanised Hinglish vs Devanagari for Hindi words) and normalise before indexing, or search breaks.
- Let the user rename speakers, and keep the mapping per recording, since diarization only gives "Speaker 0/1".
- Pin model versions in config and alert on deprecation headers or emails.

**Warning signs:** Choosing a provider before the golden set exists; mixed scripts in search results; summaries naming the wrong person.

**Phase to address:** P2 (golden set and provider adapter, must-have). P5 (script-normalised search).

---

### Pitfall 7: Long recordings (2–8 h) hit provider limits, timeouts and chunk-seam errors

**Limits found (checked 2026-12-01):**

| Provider | Limit | Source / confidence |
|---|---|---|
| OpenAI transcription | 25 MB per file; community reports a 1,500 s cap on gpt-4o-transcribe and truncation after ~8–9 min | https://developers.openai.com/api/docs/guides/speech-to-text (HIGH for 25 MB); community threads (LOW for the rest) |
| AssemblyAI | 5 GB / 10 h per file via URL; 2.2 GB via `/v2/upload` (FAQ may predate STT-3.7) | https://assemblyai.com/docs/faq/are-there-any-limits-on-file-size-or-file-duration-for-files-submitted-to-the-api (MEDIUM) |
| ElevenLabs Scribe | Docs conflict: < 5 GB (API ref) vs 3 GB (help); 10 h (third-party); 32 speakers; batch concurrency `min(4, ceil(duration/480 s))` | https://elevenlabs.io/docs/api-reference/speech-to-text/convert (MEDIUM) |
| Deepgram | 2 GB (third-party only, **UNVERIFIED**); pre-recorded concurrency "up to 50" depending on plan; SDK default timeouts need raising | https://developers.deepgram.com/reference/api-rate-limits (MEDIUM) |

**What goes wrong:** An 8 h Opus/Ogg file passes the size check but the synchronous HTTP call times out. Chunking at fixed 10-min marks splits words and sentences and resets speaker IDs, so "Speaker 1" in chunk 3 is a different person from "Speaker 1" in chunk 4. Timestamps drift by the chunk offset. Retries re-bill the whole file.

**How to avoid:**
- Prefer providers with async or URL-based jobs and callbacks/polling (AssemblyAI, Deepgram callback, ElevenLabs async) so whole files go up without client-side chunking. Upload from a file, never by base64-in-JSON.
- If chunking is unavoidable (Whisper-class 25 MB limits): cut at silence (VAD) with 1–2 s overlap, deduplicate the overlap by word timestamps, re-add chunk offsets, and re-cluster speakers across chunks (or accept per-chunk labels and say so in the UI).
- Make jobs idempotent: a job key is `audio_sha256 + provider + model + params`. Persist the provider job ID, resume polling after an app restart, and never re-submit a job that is still running.

**Warning signs:** Transcripts that end early; duplicated sentences at chunk seams; timestamps beyond the audio length; provider bills larger than the minutes uploaded.

**Phase to address:** P2. Test with a real ≥ 4 h recording, not a 5-minute clip.

---

### Pitfall 8: LLM summaries that hallucinate, and citations that point to the wrong moment

**What goes wrong:** Action items are invented ("Rahul will send the deck" when nobody said it). Owners and dates are guessed. Summaries of 8 h transcripts lose the middle. "Ask" answers cite a timestamp that doesn't contain the quote.

**Why it happens:** Free-text prompts with no grounding contract. Citations returned as character offsets into one big transcript string, then mapped to time by approximation.

**How to avoid:**
- Pass the transcript as **one custom-content document whose content blocks are the transcript segments** (each with `[seg_id, start, end, speaker]`), with `citations: {enabled: true}`. Claude then returns `content_block_location` citations, so a citation maps to an exact segment and its timestamp by index, with no offset maths. Citations are **incompatible with structured outputs (`output_config.format`) and return a 400**, so run summaries/action items (structured) and cited answers (citations) as separate calls. (Anthropic Claude API skill reference, cached 2026-11-03; confirm on the live docs.)
- For action items, require a supporting `seg_id` quote for every item. Drop any item whose quote isn't found verbatim (fuzzy-matched) in that segment. Show "unsupported" instead of silently keeping it.
- Hinglish: tell the model to keep names and terms as spoken. Test summary quality on the golden set from Pitfall 6.

**Warning signs:** Action items with no quote; citations whose segment text doesn't contain the claim; summaries of long recordings that only mention the first and last hour.

**Phase to address:** P3 (grounded structured summaries). P5 (cited Ask, with a citation-validity check as a test).

---

### Pitfall 9: Blowing the US$200/month Claude credit, or hitting a hard stop mid-month

**Facts (checked 2026-12-01):** The Ultra plan includes a **US$200 monthly API credit** on one linked Console org. Credits expire at the end of each cycle, are spent before purchased credits, and "if the organization has no other credits, API requests stop until your next monthly credits arrive". https://support.claude.com/en/articles/17154008-monthly-api-credits-for-max-ultra-and-team-plans

Current prices (Anthropic skill reference, cached 2026-11-03): Opus 5.5 is $4 in / $20 out per MTok; Sonnet 5.5 is $2 / $10; Haiku 5.5 is $0.10 / $0.50 (≤ 100K prompt). All three have 1M context. Cache writes cost 1.25× (5-min TTL) or 2× (1-h TTL), and cache reads are 0.05× on Opus 5.5 and Sonnet 5.5. Batch API is 50% off, and the discount stacks with caching. The minimum cacheable prefix is model-dependent, and shorter prefixes **silently don't cache**.

**Back-of-envelope (estimate, not measured):** 1 h of speech ≈ 9,000 words ≈ 12–15K tokens, so an 8 h day ≈ 100–120K tokens. One Opus 5.5 pass over 8 h ≈ $0.45 input. Summary, actions and mind map as three uncached passes ≈ $1.50/day before output. Library-wide "ask" that stuffs many transcripts into context grows linearly: 20 × 8 h ≈ 2.4M tokens, which exceeds the 1M context and costs about $10 per question.

**How to avoid:**
- Produce one structured call that returns summary, action items and mind-map JSON together, or cache the transcript prefix and run several cheap calls against it within 5 minutes.
- Library-wide Ask uses retrieval (embedding/BM25 over segments), sends only the top-k segments, and never stuffs the whole library.
- Use Batch API for non-urgent backfills (importing the historical backlog).
- Keep a **local spend ledger** from `response.usage` (including `cache_read_input_tokens`). Set a monthly soft cap (e.g. 70% means auto-downgrade to Sonnet or Haiku for background jobs) and a hard cap. Surface "credit exhausted" as a distinct, recoverable error state that queues jobs instead of failing them.
- Route by task: Haiku 5.5 for titles and tags, Sonnet 5.5 or Opus 5.5 for summaries and Ask. Measure quality on the golden set before downgrading.

**Warning signs:** `cache_read_input_tokens` stays 0 across repeated calls (a silent invalidator such as timestamps in the system prompt); the ledger shows more than $5 on a single day; Ask latency or cost rising with library size.

**Phase to address:** P3 (ledger plus caching from the first LLM call). P5 (retrieval, not context-stuffing).

---

### Pitfall 10: Android kills the import/transcribe job

**Facts (official docs, checked 2026-12-01):**
- Android 14+ requires a declared FGS type plus its permission. `connectedDevice` needs `FOREGROUND_SERVICE_CONNECTED_DEVICE` and a granted `BLUETOOTH_CONNECT`/`BLUETOOTH_SCAN`. Play Console requires a declaration of FGS types. https://developer.android.com/develop/background-work/services/fgs/service-types
- Apps targeting Android 15+ get **6 h per 24 h** for `dataSync`, and separately for `mediaProcessing`. On timeout, `onTimeout()` gives "a few seconds" to call `stopSelf()` or the app crashes with `RemoteServiceException`/ANR. `dataSync` cannot start from `BOOT_COMPLETED`. The timer resets when the user brings the app to the foreground. https://developer.android.com/develop/background-work/services/fgs/timeout
- Android 16 changes are mostly Companion Device Manager: CDM no longer notifies "device not found", and new presence-based service binding. No new background BLE-scan restriction was found. https://developer.android.com/about/versions/16/behavior-changes-16 (MEDIUM)

**What goes wrong:** A long BLE transfer or a backlog upload runs under `dataSync`, hits 6 h and crashes. A WorkManager job is deferred by Doze for hours. OEM battery killers (Xiaomi, Samsung, etc.) stop the process mid-transfer. Scanning without `neverForLocation` triggers a location-permission prompt.

**How to avoid:**
- Note that STT and LLM work is **server-side**, so the phone only uploads and polls. Use WorkManager with network constraints for uploads and polling, plus expedited work for user-initiated imports.
- Use a `connectedDevice` FGS only while actually talking to the device (if BLE is used). Implement `onTimeout()` everywhere. Make every step resumable from the P1 state machine.
- Use CompanionDeviceManager association for the recorder (if BLE) instead of raw background scanning. Declare `BLUETOOTH_SCAN` with `neverForLocation`.
- Run tests with `adb shell am compat enable FGS_INTRODUCE_TIME_LIMITS <pkg>` and a shortened timeout (commands on the timeout page above).

**Warning signs:** Jobs that only finish while the screen is on; `ForegroundServiceStartNotAllowedException` in logs; bug reports from Samsung or Xiaomi only.

**Phase to address:** P1 (resumable steps). P6 (FGS types, OEM testing, Play FGS declaration).

---

### Pitfall 11: Google Drive OAuth: the 7-day token trap now, verification later

**Facts:**
- Apps in **Testing** publishing status: up to 100 test users, and "Authorizations by a test user will expire seven days from the time of consent", **including refresh tokens**. https://support.google.com/cloud/answer/15549945 (via search snippet; MEDIUM-HIGH)
- `drive.file` is **non-sensitive** (it covers files the app creates or the user picks). Full `drive` and `drive.readonly` are **restricted** and need restricted-scope verification, with a security assessment if data is stored or transmitted on servers. https://developers.google.com/workspace/drive/api/guides/api-specific-auth

**What goes wrong:** The personal build uses a Testing-mode OAuth client, so backup silently stops every 7 days. Or the team requests full `drive` scope "to be safe" and faces a restricted-scope review (with security-assessment cost) at public launch.

**How to avoid:**
- Use **`drive.file` only**: the app creates its own `MarkX Recall/` folder tree and only touches files it created. That stays non-sensitive for the public launch too.
- For personal use, either publish the OAuth app to "In production" (unverified, which shows a warning screen but avoids the 7-day expiry for a non-sensitive scope; confirm in the console) or handle `invalid_grant` with a clear "Reconnect Drive" prompt. Never fail backups silently.
- Account for quota: 8 h of Opus audio is roughly 100–250 MB (**estimate**; measure real Plaud files). Check `about.storageQuota` before upload and warn at 90%.

**Warning signs:** `invalid_grant` exactly 7 days after setup; a scope list containing `.../auth/drive`; Drive "storage full" errors.

**Phase to address:** P4 (scope, reconnect flow, quota). PL (OAuth brand verification, privacy policy URL, domain verification).

---

### Pitfall 12: "Ultra advanced, all features" means nothing ships

**What goes wrong:** Mind maps, memory graphs, idea chat, two native platforms and five STT providers all start in parallel. Months pass without import → transcribe → summarise → store running reliably, which is the stated core value.

**How to avoid:**
- Order phases strictly: P0 ingest spike → P1 vault → P2 transcription (1 provider plus golden set) → P3 summaries (1 template) → P4 Drive backup. **This is the MVP.** The operator should use it daily for 2 weeks before P5.
- Build one platform first for the pipeline. macOS is where the BLE references and the operator's workstation are. Keep the core logic shared, but don't polish both UIs before the pipeline is proven.
- A provider adapter interface is fine. Ship **one** STT implementation, plus a second only once the golden set shows it wins on Hinglish.
- Mind map, memory, idea chat, extra LLM vendors, custom templates: each is a later phase with its own success criterion.
- Honour the WIP cap: at most 2 open phases.

**Warning signs:** More than one STT or LLM vendor before the first daily-use week; UI design work before a 4 h recording survives the pipeline; "memory" schema design before transcripts are searchable.

**Phase to address:** Roadmap structure itself, enforced by the P1–P4 success criteria.

---

## Technical Debt Patterns

| Shortcut | Immediate Benefit | Long-term Cost | When Acceptable |
|----------|-------------------|----------------|-----------------|
| Copy Riffado/plaud-toolkit internal API calls | Recordings flowing in hours | Breaks on Plaud 4.0 (#373); ToS risk; AGPL contamination if Riffado code is pasted | Only behind `PlaudSource`, as fallback, and with MIT code only |
| Store keys in prefs or plist | Faster setup | Key theft from a backup or rooted device | Never: use Keystore/Keychain from day one |
| Transcript as one big string | Simple prompts | Citations can't map to time; no speaker edits | Never: store segments `{start, end, speaker, text}` |
| Backed-up = HTTP 200 | Simple | Silent truncated backups | Never: compare checksums |
| Testing-mode Google OAuth | No console work | Backup dies every 7 days | Only during the first-week spike |

## Integration Gotchas

| Integration | Common Mistake | Correct Approach |
|-------------|----------------|------------------|
| Plaud cloud | Treating an empty 200 as "no new recordings" | Compare against the expected count; detect `"Please re-align version"` / negative status; prompt reconnect |
| Plaud MCP OAuth | Assuming non-US data stays regional | The MCP server is US-hosted; note it in the privacy text for EU/IN users |
| STT providers | Sync HTTP for multi-hour files | Async job plus persisted job ID plus resume |
| Claude | Citations together with structured output | Separate calls (400 otherwise) |
| Claude | Timestamp or date in the system prompt | Put volatile text after the cache breakpoint; verify `cache_read_input_tokens > 0` |
| Google Drive | Full `drive` scope | `drive.file` plus an app-created folder |

## Performance Traps

| Trap | Symptoms | Prevention | When It Breaks |
|------|----------|------------|----------------|
| Context-stuffing the whole library into Ask | Cost and latency grow per question | Segment retrieval, top-k | Around 10 × 8 h recordings exceeds 1M tokens |
| Re-summarising on every app open | Credit drain | Cache derived artifacts keyed by transcript hash plus prompt version | Immediately |
| Full-text search without script normalisation | Hinglish queries miss | Normalise or transliterate at index time | First Hinglish search |

## Security Mistakes

| Mistake | Risk | Prevention |
|---------|------|------------|
| BYOK keys in plain prefs, logs or crash reports | Billing theft on Deepgram or Anthropic accounts | Android Keystore-wrapped encryption / macOS Keychain; redact keys in logs |
| Plaud RSA/device key stored like any setting | Anyone holding it can decrypt the device's audio | Keychain/Keystore only; never sync it to Drive |
| Audio and transcripts unencrypted at rest | Exposure on a lost laptop or phone | v1: rely on FileVault / Android FBE plus app-private storage. Optional SQLCipher for the DB. OpenPlod leaves recordings unencrypted (noted in its README) |
| Unencrypted Drive mirror | Exposure if the Google account is compromised | Optional client-side encryption (AES-GCM) with the key in Keychain; warn that losing the key means losing the backup |
| A local REST or MCP server on the LAN (like OpenPlod's plain-HTTP pairing) | Anyone on café Wi-Fi reads transcripts | Bind to localhost only, or authenticate the pairing |

## UX Pitfalls

| Pitfall | User Impact | Better Approach |
|---------|-------------|-----------------|
| Silent sync failure | User believes recordings are safe | A per-recording status pipeline that is always visible; "Last verified backup" timestamp |
| Speaker 0/1 labels only | Summaries are unreadable | Rename speakers once per recording; suggest from memory later |
| Summary with no link back to audio | User can't trust it | Every bullet and action item tappable to its segment and audio time |

## "Looks Done But Isn't" Checklist

- [ ] **Import:** test a Plaud **4.0** account and a Google-sign-in account; the empty result raises an alarm.
- [ ] **Import:** the count in our app equals the count in the Plaud app/device after sync.
- [ ] **Vault:** SHA-256 recorded; no code path deletes from device or cloud in v1 (grep for delete calls).
- [ ] **Transcription:** a real ≥ 4 h Hinglish recording completes, and the timestamps of its last segment ≤ audio duration.
- [ ] **Transcription:** an app kill mid-job resumes the same provider job without resubmitting.
- [ ] **Summaries:** every action item has a verbatim supporting quote; tested on the golden set.
- [ ] **Ask:** a citation-validity test where the cited segment contains the quoted text, ≥ 95% on a test set.
- [ ] **Cost:** the ledger matches the Console usage within 5% for a test day; `cache_read_input_tokens > 0` on repeat calls.
- [ ] **Credit exhaustion:** a simulated "credit exhausted" queues jobs and resumes next cycle.
- [ ] **Drive:** backup still works on day 8 (no Testing-mode 7-day expiry); md5 verified; restore drill passes.
- [ ] **Android:** a 6 h FGS timeout is simulated via adb and handled; tested on at least one Samsung or Xiaomi device.
- [ ] **macOS:** a signed, notarized build keeps its Bluetooth permission across updates (ad-hoc signing re-prompts on every rebuild, per plaude-archiver).
- [ ] **Licences:** `THIRD_PARTY.md` lists every borrowed file; zero Riffado (AGPL) code in the tree.

## Recovery Strategies

| Pitfall | Recovery Cost | Recovery Steps |
|---------|---------------|----------------|
| Plaud API change breaks sync | LOW if behind `PlaudSource` | Switch to the MCP route or the BLE fallback; device and Plaud cloud still hold the audio |
| Account suspended by Plaud | MEDIUM | Device audio remains; BLE still needs the already-fetched key (works offline once fetched, per plaude-archiver); appeal; stop unofficial calls |
| Wrong STT provider for Hinglish | LOW | Re-transcribe from the vault (original audio kept); the golden set picks the replacement |
| Hallucinated summaries already in Drive | LOW | Derived artifacts are versioned by prompt version; regenerate |
| Credit exhausted mid-month | LOW | Jobs queue; optionally switch background jobs to Haiku or another BYOK LLM |
| Drive token expired | LOW | Reconnect prompt; the upload queue is persisted |
| Audio actually lost | **Unrecoverable** | Prevention only (Pitfall 5) |
| Public-launch legal challenge | HIGH | Pull BLE decryption from public builds; rebrand; rely on official routes only |

## Pitfall-to-Phase Mapping

| Pitfall | Prevention Phase | Verification |
|---------|------------------|--------------|
| 1 Unofficial API breakage | P0, P1 | Official MCP route proven; empty-result alarm test; reconciliation count |
| 2 BLE key/binding/app conflict | P0, P6 | Spike kill criterion met or route dropped; firmware logged per transfer |
| 3 Public-launch legal and trademark | P0 (provenance), PL | `THIRD_PARTY.md`; written legal review before PL go |
| 4 Recording consent | P1 (field), PL | Consent UX, privacy policy, Data safety form reviewed by a lawyer |
| 5 Audio loss | P1, P4 | No delete paths; checksum-verified state machine; restore drill |
| 6 Hinglish accuracy | P2 | Golden-set scores recorded per provider |
| 7 Long-file limits | P2 | ≥ 4 h real file end-to-end; resume-after-kill test |
| 8 Hallucination and citations | P3, P5 | Quote-verification and citation-validity tests |
| 9 Credit budget | P3, P5 | Spend ledger; cache-hit check; retrieval-based Ask |
| 10 Android background | P1, P6 | adb timeout simulation; OEM device test |
| 11 Drive OAuth | P4, PL | Day-8 backup works; `drive.file` only |
| 12 Scope creep | Roadmap | MVP = P0–P4 used daily for 2 weeks before P5 |

## Items Requiring a Lawyer Before Public Launch (go/no-go inputs)

1. The full Plaud consumer ToS and App User Agreement (all regions): does using `gen_key`-derived keys or the internal web API breach them? Is MCP use by a third-party app permitted?
2. Distributing BLE decryption code: DMCA §1201 (US), Copyright Act s.65A (India), the EU InfoSoc Art. 6 equivalents.
3. Using "Plaud" in store listing text (nominative fair use) vs Plaud's no-use clause and Play's impersonation policy.
4. Recording-consent and data-protection posture: DPDP (once the Rules' obligations commence ≈ May 2027), GDPR controller/processor roles, US all-party states.
5. Licence compliance of any reused code (AGPL boundary).

## Sources

All checked 2026-12-01 unless noted.

**Plaud and prior art**
- Riffado repo: https://github.com/riffado/riffado
- Riffado issues list and #373: https://github.com/riffado/riffado/issues, https://github.com/riffado/riffado/issues/373
- plaud-toolkit: https://github.com/sergivalverde/plaud-toolkit
- plaude-archiver: https://github.com/roopen219/plaude-archiver
- OpenPlod: https://github.com/RemiPelloux/OpenPlod
- Plaud MCP/CLI docs: https://docs.plaud.ai/plaud-mcp-cli/mcp.md ; announcement: https://www.plaud.ai/blogs/news/introducing-plaud-mcp-and-cli
- Plaud developer quickstart: https://docs.plaud.ai/documentation/get_started/quickstart ; OAuth beta, regions and rate limit via search snippets (MEDIUM)
- Plaud device binding: https://docs.plaud.ai/plaud-embedded/device-binding-api-overview ; unbind deletes unsynced audio: https://support.plaud.ai/hc/en-us/articles/50938789884953-Unbind-device
- Plaud "no public API" help article: https://support.plaud.ai/hc/en-us/articles/60726890231449 (403 on fetch; snippet only, MEDIUM)
- Plaud Terms of Service: https://www.plaud.ai/pages/user-service-agreement , https://www.plaud.ai/pages/plaud-terms-of-service
- Plaud Commercial ToS: https://www.plaud.ai/pages/commercial-terms-of-service
- Plaud App User Agreement: https://business-gamma.plaud.ai/terms/user

**Legal**
- 17 U.S.C. §1201: https://www.law.cornell.edu/uscode/text/17/1201
- DPDP Act s.3(c): https://dpdpa.com/dpdpa2023/chapter-1/section3.html ; DPDP Rules notification: https://static.pib.gov.in/WriteReadData/specificdocs/documents/2025/nov/doc20251117695301.pdf ; phased timeline: https://yourstory.com/2025/11/digital-personal-data-protection-dpdp-rules-2025-rollout-over-18-months
- US recording consent surveys: https://www.justia.com/50-state-surveys/recording-phone-calls-and-conversations , https://www.rcfp.org/reporters-recording-sections/summary
- GDPR Art. 2: https://gdpr-info.eu/art-2-gdpr/
- Google Play IP / impersonation: https://support.google.com/googleplay/android-developer/answer/9888072 , https://support.google.com/googleplay/android-developer/answer/9888374

**Platform**
- Android FGS types: https://developer.android.com/develop/background-work/services/fgs/service-types
- Android FGS timeouts: https://developer.android.com/develop/background-work/services/fgs/timeout
- Android 16 behaviour changes: https://developer.android.com/about/versions/16/behavior-changes-16
- macOS Bluetooth entitlement / review: https://developer.apple.com/forums/thread/769362
- Google Drive scope classification: https://developers.google.com/workspace/drive/api/guides/api-specific-auth
- Google OAuth Testing-mode 7-day expiry: https://support.google.com/cloud/answer/15549945

**STT and LLM**
- OpenAI speech-to-text: https://developers.openai.com/api/docs/guides/speech-to-text
- AssemblyAI limits FAQ: https://assemblyai.com/docs/faq/are-there-any-limits-on-file-size-or-file-duration-for-files-submitted-to-the-api ; STT-3.7 / code-switching: https://assemblyai.com/blog/universal-3-5-pro-code-switching-contextual-prompting
- ElevenLabs STT API: https://elevenlabs.io/docs/api-reference/speech-to-text/convert
- Deepgram rate limits: https://developers.deepgram.com/reference/api-rate-limits ; Hinglish WER article: https://deepgram.com/learn/hinglish-voice-ai-speech-recognition
- Code-switching benchmark: https://huggingface.co/blog/ServiceNow-AI/code-switching ; Indic code-switch paper: https://arxiv.org/pdf/2203.16578
- Claude monthly API credits: https://support.claude.com/en/articles/17154008-monthly-api-credits-for-max-ultra-and-team-plans
- Claude pricing, caching, citations, batch: Anthropic `claude-api` skill reference (model table cached 2026-11-03); confirm at https://platform.claude.com/docs before any budget sign-off

**Unverified / gaps:** a Plaud firmware update breaking third-party BLE (no report found either way); Deepgram's 2 GB limit; a head-to-head Hinglish benchmark including Sarvam; whether Plaud's free tier keeps cloud sync (needed for the MCP route) without a subscription; whether Plaud's consumer ToS contains a reverse-engineering clause (fetched text was truncated); Indian law on recording in-person conversations.

---
*Pitfalls research for: Plaud Note Pro companion app (BYOK STT + Claude, Android + macOS)*
*Researched: 2026-12-01*
