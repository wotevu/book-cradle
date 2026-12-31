package io.github.wotevu.bookcradle

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.robolectric.Shadows.shadowOf

private fun composed(v: View): Boolean =
    v is AbstractComposeView ||
        v is ViewGroup && (0 until v.childCount).any { composed(v.getChildAt(it)) }

/** On the screen; a sheet also knows the rows it only keeps room for. */
val there = SemanticsMatcher("has a place") { it.layoutInfo.isPlaced }

/**
 * Presses what lies over the page the way a finger does: by its word or its name, the one on top
 * first.
 */
class Pressing(
    val rule: ComposeTestRule,
    /**
     * Whether anything written in Compose is on the screen. Without it the rule waits seconds for
     * something to come.
     */
    private val any: () -> Boolean = { WindowInspector.getGlobalWindowViews().any(::composed) },
) {
    fun idle(millis: Long = 600) {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(millis))
        if (any()) rule.waitForIdle()
    }

    private fun named(s: String) = (hasText(s) or hasContentDescription(s)) and there

    fun shows(s: String): Boolean {
        idle()
        if (!any()) return false
        return rule.onAllNodes(named(s), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    fun has(part: String): Boolean {
        idle()
        return rule
            .onAllNodes(hasText(part, substring = true) and there, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()
    }

    fun node(
        s: String,
        also: SemanticsMatcher = SemanticsMatcher("anything") { true },
    ): SemanticsNodeInteraction {
        idle()
        return rule.onAllNodes(named(s) and also).onLast()
    }

    fun press(s: String) {
        val n = node(s, hasClickAction() or isToggleable())
        try {
            n.performScrollTo()
        } catch (_: AssertionError) {} // a button that is not in a list stands where it is
        lower(n)
        idle()
        val at = switchAt(n)
        n.performClick()
        idle()
        // Whatever a switch shows or hides, it stays under the finger; see [SheetRoom].
        if (at != null)
            switchAt(n)?.let {
                check(it - at in -1f..1f) { "The switch \"$s\" moved by ${it - at}" }
            }
    }

    /** How far down a switch is; null for anything else, and if it is gone. */
    private fun switchAt(n: SemanticsNodeInteraction): Float? =
        try {
            n.fetchSemanticsNode()
                .takeIf { SemanticsProperties.ToggleableState in it.config }
                ?.positionInWindow
                ?.y
        } catch (_: AssertionError) {
            null
        }

    /**
     * A button in a row that scrolls sideways may still lie below the edge of the list the row is
     * in.
     */
    private fun lower(n: SemanticsNodeInteraction) {
        val s = n.fetchSemanticsNode()
        var up = s.parent
        while (up != null) {
            val by = up.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.ScrollBy)
            val low = s.positionInRoot.y + s.size.height - up.boundsInRoot.bottom
            if (by != null && low > 0 && SemanticsProperties.VerticalScrollAxisRange in up.config)
                rule.runOnUiThread { by.action?.invoke(0f, low) }
            up = up.parent
        }
    }

    fun on(s: String) =
        node(s, isToggleable()).fetchSemanticsNode().config[SemanticsProperties.ToggleableState] ==
            androidx.compose.ui.state.ToggleableState.On

    fun chosen(s: String) =
        node(s, SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
            .fetchSemanticsNode()
            .config[SemanticsProperties.Selected]

    fun type(field: String, text: String) {
        node(field, hasSetTextAction()).performTextReplacement(text)
        idle()
    }

    fun hold(s: String) {
        val n = node(s)
        try {
            n.performScrollTo()
        } catch (_: AssertionError) {}
        n.performTouchInput { longClick() }
        idle()
    }

    @Suppress("unused")
    val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
}
