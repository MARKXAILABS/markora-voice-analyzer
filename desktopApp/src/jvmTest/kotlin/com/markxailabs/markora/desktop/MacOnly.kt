package com.markxailabs.markora.desktop

import org.junit.Assume

/**
 * T-19 / C-12: a test that needs macOS calls this first. On macOS it returns. Elsewhere it skips (JUnit
 * Assume) unless REQUIRE_MACOS_AUDIO=1, where it FAILS, so the desktop-macos CI lane can never go green by
 * skipping. [required] defaults to the environment and is a parameter only so the guard itself is testable.
 */
fun requireMacOs(
    osName: String = System.getProperty("os.name"),
    required: Boolean = System.getenv("REQUIRE_MACOS_AUDIO") == "1",
) {
    if (osName.startsWith("Mac")) return
    if (required) throw AssertionError("macOS required (REQUIRE_MACOS_AUDIO=1) but os.name is $osName")
    Assume.assumeTrue("macOS-only test", false)
}

/**
 * T-19, the same rule for a test that plays on the real line: no output device skips it, but FAILS it under
 * REQUIRE_MACOS_AUDIO=1. [available] is `AudioSystem.isLineSupported` for the format under test.
 */
fun requireAudioOutput(available: Boolean, required: Boolean = System.getenv("REQUIRE_MACOS_AUDIO") == "1") {
    if (available) return
    if (required) throw AssertionError("audio output required (REQUIRE_MACOS_AUDIO=1) but this machine has no output device")
    Assume.assumeTrue("no audio output device on this machine", false)
}
