package com.markxailabs.markora.ui.transcript

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyLayoutScrollScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val GLIDE_MS = 200

/** How long the line of before may still be reported after the user moved the position: the engine first has to get there. */
private const val SEEK_MS = 500L

/**
 * Where [list] goes while a recording plays (D-15, UI-SPEC "Follow"). When the next current line is not whole on screen, its
 * header is put a quarter down; when it is, nothing moves. A scroll that is neither the list's own nor its editor's ends
 * it; [back] and a move of the position begin it again. It waits while the user has a hand on the list or is busy with a line.
 */
class FollowState(val list: LazyListState, following: Boolean = true) {
    var following by mutableStateOf(following)
        private set

    /** The index of the line being played; null when there is none, or nothing to play or to show. */
    var line by mutableStateOf<Int?>(null)

    /** Line `i` of the transcript is item `i + itemsBefore` of the list: the title is before the lines, and the card while there is one. */
    var itemsBefore by mutableStateOf(1)

    /** The menu of a line is open. */
    var menuOpen by mutableStateOf(false)

    /** The editor or the find bar is open: the list waits, and there is no way back to the line on screen. */
    var editing by mutableStateOf(false)

    /** A finger or a mouse button is down on the list. */
    var touched by mutableStateOf(false)

    /** The field of the open editor has the keyboard. */
    internal var typing = false

    /** The open editor is being brought in whole, with its buttons. */
    internal var showing = false

    private var brought = false // the scroll that is under way is the editor's
    private var asked by mutableStateOf(0) // counts the calls of [resume], so that one more is a change
    private var moving by mutableStateOf(false)
    private var reached: Int? = null // the line that was last brought here, or was here when its turn came
    private var leaving: Int? = null // the current line when the user moved the position
    private var aimedAt: Int? = null // the line of a tapped word, until it is the current one
    private var justTapped = false
    private var rest: Pair<Int, Int>? = null // where the list last stood before the user scrolled: a finger that only stops it is no scroll

    /** The line being played is out of sight and the list does not go there by itself. A line in part on screen is in sight. */
    val lost: Boolean
        get() = !following && !editing && line?.let { it + itemsBefore < list.layoutInfo.totalItemsCount && !inSight(it) } == true

    /** The user has just pointed at a place in the list, so nothing else may scroll it either. */
    val aiming: Boolean get() = touched || justTapped

    /** "Back to current line". */
    fun back() = resume(leaving = null)

    /** The find bar takes the list to a match: that is where the user wants to be, as after a scroll. */
    fun left() {
        following = false
    }

    /**
     * The list is scrolled to bring something in. Compose reports that as the user's own scroll, and only asks for the distance
     * here. What the editor brings in, over the phone's keyboard or for one more row, is no scroll of the user's.
     */
    internal fun brings() {
        if ((typing || showing) && list.isScrollInProgress) brought = true
    }

    /** A finger, the wheel or a trackpad is at the list: from here on the scroll is the user's, also one that began as the editor's. */
    internal fun taken() {
        if (!brought) return
        rest = place()
        brought = false
    }

    /** The user moved the position with the slider, a skip or a key. */
    fun moved() = resume(leaving = line)

    /** The user moved the position by a tap on line [to]: that text is on screen, under the finger, and stays there. */
    fun tapped(to: Int) = resume(leaving = line, aimedAt = to)

    private fun resume(leaving: Int?, aimedAt: Int? = null) {
        this.leaving = leaving
        this.aimedAt = aimedAt
        justTapped = aimedAt != null
        following = true
        asked++
    }

    private data class Wish(val line: Int?, val free: Boolean, val asked: Int)

    /** Follows for as long as the list is on screen. */
    suspend fun keep() = coroutineScope {
        launch {
            snapshotFlow { (list.isScrollInProgress && !moving) to place() }
                .collect { (scrolls, place) ->
                    if (!scrolls) {
                        rest = place
                        brought = false
                    } else if (place != rest && !brought) {
                        following = false
                    }
                }
        }
        // Whatever changes ends the move that is under way; what it did not reach is still to be reached.
        snapshotFlow { Wish(line, following && !touched && !menuOpen && !editing, asked) }.collectLatest { wish ->
            if (wish.line == null) reached = null else if (wish.free) follow(wish.line)
            delay(SEEK_MS)
            justTapped = false
        }
    }

    private suspend fun follow(to: Int) {
        snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > to + itemsBefore } // the text was just opened
        val old = leaving == to
        leaving = null
        if (old && aimedAt != to) {
            delay(SEEK_MS) // ends at once when another line is reported
            if (aimedAt != null) return // that one is still to come, however long the engine takes; the old one is not wanted
        }
        val stays = when (to) {
            aimedAt -> true
            reached -> inSight(to)
            else -> isWhole(to)
        }
        aimedAt = null
        while (!stays && !bring(to)) {
            withFrameNanos {} // lets the one who took the list begin: without a pause this would turn on the spot for ever
            snapshotFlow { list.isScrollInProgress }.first { !it } // a finger that did not scroll it still lets it roll out
        }
        reached = to
    }

    private fun place() = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset

    private fun item(line: Int): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == line + itemsBefore }

    private fun inSight(line: Int) = item(line)?.let { it.offset + it.size > top && it.offset < bottom } == true

    private fun isWhole(line: Int) = item(line)?.let { it.offset >= top && it.offset + it.size <= bottom } == true

    private val top get() = list.layoutInfo.viewportStartOffset
    private val bottom get() = list.layoutInfo.viewportEndOffset

    /** Puts the header of [line] a quarter down. False when something with more right to the list took it away. */
    private suspend fun bring(line: Int): Boolean {
        val height = bottom - top
        val offset = -(top + height / 4)
        moving = true
        try {
            list.scroll {
                val at = LazyLayoutScrollScope(list, this)
                fun left() = at.calculateDistanceTo(line + itemsBefore, offset).toFloat()
                if (abs(left()) < 2 * height) { // one step, a jump, where the system has motion turned off: animate sees to that
                    var done = 0f
                    // Of what is left, not of what was left at first: that was a guess for a line that was not on screen.
                    animate(0f, 1f, animationSpec = tween(GLIDE_MS)) { now, _ ->
                        if (now > done) scrollBy(left() * (now - done) / (1 - done))
                        done = now
                    }
                }
                at.snapToItem(line + itemsBefore, offset)
            }
            return true
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // not this move alone, but the whole following
            return false
        } finally {
            rest = place()
            moving = false
        }
    }
}
