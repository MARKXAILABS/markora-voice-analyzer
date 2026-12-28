package com.markxailabs.markora.privacy

// Synthetic sentinel values (C-08, T-12): planted through the fakes, then asserted absent from logs,
// exception strings, UI state, the semantics tree and the DB bytes. Not credentials.
const val SENTINEL_RT = "rt_SENTINEL_9f3c" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_AT = "at_SENTINEL_51aa" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_KEY = "key_SENTINEL_c0de" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_URL_SIG = "X-Amz-Signature=SENTINEL" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_TITLE = "TITLE_SENTINEL_7b" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_NAME = "NAME_SENTINEL_e2.mp3" // pragma: allowlist secret gitleaks:allow

val ALL_SENTINELS = listOf(SENTINEL_RT, SENTINEL_AT, SENTINEL_KEY, SENTINEL_URL_SIG, SENTINEL_TITLE, SENTINEL_NAME)
