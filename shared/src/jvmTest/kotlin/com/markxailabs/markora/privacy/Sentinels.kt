package com.markxailabs.markora.privacy

// Synthetic sentinel values (C-08, T-12): planted through the fakes, then asserted absent from logs,
// exception strings, UI state, the semantics tree and the DB bytes. Not credentials.
const val SENTINEL_RT = "rt_SENTINEL_9f3c" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_AT = "at_SENTINEL_51aa" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_KEY = "key_SENTINEL_c0de" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_URL_SIG = "X-Amz-Signature=SENTINEL" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_TITLE = "TITLE_SENTINEL_7b" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_NAME = "NAME_SENTINEL_e2.mp3" // pragma: allowlist secret gitleaks:allow

// What a transcript holds (T-17, D-20).
const val SENTINEL_TEXT = "TEXT_SENTINEL_a4" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_SPEAKER = "SPEAKER_SENTINEL_d8" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_EDIT = "EDIT_SENTINEL_3c" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_ANSWER = "ANSWER_SENTINEL_90" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_REQUEST_ID = "REQUEST_SENTINEL_1f" // pragma: allowlist secret gitleaks:allow
const val SENTINEL_PARAMS = "keyterm=PARAMS_SENTINEL_b6" // pragma: allowlist secret gitleaks:allow

// The same in Hindi: made-up words that stand nowhere else in the app.
const val SENTINEL_TEXT_HI = "गुप्तवाक्यक्ष"
const val SENTINEL_SPEAKER_HI = "गुप्तनामज्ञ"
const val SENTINEL_EDIT_HI = "गुप्तसुधारत्र"
const val SENTINEL_ANSWER_HI = "गुप्तउत्तरश्र"
const val SENTINEL_REQUEST_ID_HI = "गुप्तक्रमांकद्य"

val ALL_SENTINELS = listOf(
    SENTINEL_RT, SENTINEL_AT, SENTINEL_KEY, SENTINEL_URL_SIG, SENTINEL_TITLE, SENTINEL_NAME,
    SENTINEL_TEXT, SENTINEL_SPEAKER, SENTINEL_EDIT, SENTINEL_ANSWER, SENTINEL_REQUEST_ID, SENTINEL_PARAMS,
    SENTINEL_TEXT_HI, SENTINEL_SPEAKER_HI, SENTINEL_EDIT_HI, SENTINEL_ANSWER_HI, SENTINEL_REQUEST_ID_HI,
)
