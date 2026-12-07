package com.markxailabs.markora

/**
 * C-01 `FACT WINDOW cover|inner` pairing (02-12). WindowManager's layout report (hinge or no hinge) and the window's
 * resize arrive separately during a fold or unfold, in either order, so a line is logged only once a fresh report
 * and a fresh size have both arrived since the last line: label and size then describe the same screen. A size is
 * fresh only when it changed (a theme or locale change keeps it). A fold that stops the app logs nothing, which is
 * the truth: no window was shown.
 */
internal class WindowFactPairing(private val log: (label: String, widthDp: Int, heightDp: Int) -> Unit) {
    private var inner = false
    private var widthDp = -1
    private var heightDp = -1
    private var freshReport = false
    private var freshSize = false

    fun report(inner: Boolean) {
        this.inner = inner
        freshReport = true
        emit()
    }

    fun size(widthDp: Int, heightDp: Int) {
        if (widthDp == this.widthDp && heightDp == this.heightDp) return
        this.widthDp = widthDp
        this.heightDp = heightDp
        freshSize = true
        emit()
    }

    private fun emit() {
        if (!freshReport || !freshSize) return
        freshReport = false
        freshSize = false
        log(if (inner) "inner" else "cover", widthDp, heightDp)
    }
}
