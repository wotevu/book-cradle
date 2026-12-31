package io.github.wotevu.bookcradle.look

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The app's icons: line art on a 24 by 24 grid, stroke width 1.8, round caps. The caller tints
 * them. Each is created on first use.
 */
object Icons {
    private const val PEN = 1.8f

    /** [line] is stroked, [fill] is filled. */
    private fun icon(line: String = "", fill: String = ""): Lazy<ImageVector> =
        lazy(LazyThreadSafetyMode.NONE) {
            ImageVector.Builder(
                    defaultWidth = 24.dp,
                    defaultHeight = 24.dp,
                    viewportWidth = 24f,
                    viewportHeight = 24f,
                )
                .apply {
                    val ink = SolidColor(Color.Black)
                    if (line.isNotEmpty())
                        addPath(
                            addPathNodes(line),
                            stroke = ink,
                            strokeLineWidth = PEN,
                            strokeLineCap = StrokeCap.Round,
                            strokeLineJoin = StrokeJoin.Round,
                        )
                    if (fill.isNotEmpty()) addPath(addPathNodes(fill), fill = ink)
                }
                .build()
        }

    val home by icon("M4 11l8-7l8 7M6 10v9h12v-9M10 19v-5h4v5")
    val library by
        icon(
            "M5 4h2a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1h-2a1 1 0 0 1 -1 -1v-14a1 1 0 0 1 1 -1zM11 4h2a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1h-2a1 1 0 0 1 -1 -1v-14a1 1 0 0 1 1 -1zM16.6 6.6l3.4 12.8"
        )
    val journal by
        icon("M7 3h10a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM9 8h5M9 12h5")
    val bookmark by icon("M7 4h10v16l-5-4l-5 4z")
    val search by icon("M5 11a6 6 0 1 0 12 0a6 6 0 1 0 -12 0zM20 20l-4.5-4.5")
    val tune by
        icon(
            "M4 7h9M19 7h1M4 17h1M11 17h9M13.6 7a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0zM5.6 17a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z"
        )
    val sun by
        icon(
            "M8.5 12a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0zM12 3v2.5M12 18.5V21M3 12h2.5M18.5 12H21M5.6 5.6l1.8 1.8M16.6 16.6l1.8 1.8M5.6 18.4l1.8-1.8M16.6 7.4l1.8-1.8"
        )
    val moon by icon("M20 14.2A8 8 0 0 1 9.8 4A7.5 7.5 0 1 0 20 14.2z")
    val back by icon("M15 5l-7 7l7 7")
    val next by icon("M9 5l7 7l-7 7")
    val down by icon("M5 9l7 7l7-7")
    val more by
        icon(
            fill =
                "M10.5 5a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM10.5 19a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z"
        )
    val dots by
        icon(
            fill =
                "M3.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM17.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z"
        )
    val download by icon("M12 4v11M7 11l5 5l5-5M5 20h14")
    val check by icon("M5 12.5l4.5 4.5L19 7.5")
    val play by
        icon(
            fill =
                "M8 5.2v13.6a.6 .6 0 0 0 .9 .5l10.6-6.8a.6 .6 0 0 0 0-1L8.9 4.7a.6 .6 0 0 0-.9 .5z"
        )
    val pause by
        icon(
            fill =
                "M7.5 5h2a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1h-2a1 1 0 0 1 -1 -1v-12a1 1 0 0 1 1 -1zM14.5 5h2a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1h-2a1 1 0 0 1 -1 -1v-12a1 1 0 0 1 1 -1z"
        )
    val stop by
        icon(
            fill =
                "M8 6.5h8a1.5 1.5 0 0 1 1.5 1.5v8a1.5 1.5 0 0 1 -1.5 1.5h-8a1.5 1.5 0 0 1 -1.5 -1.5v-8a1.5 1.5 0 0 1 1.5 -1.5z"
        )
    /** Read aloud. */
    val listen by
        icon(
            "M4 14v-2a8 8 0 0 1 16 0v2M4 14h3v6h-1.5a1.5 1.5 0 0 1-1.5-1.5z" +
                "M20 14h-3v6h1.5a1.5 1.5 0 0 0 1.5-1.5z"
        )
    /** Autoscroll. */
    val rolling by icon("M6 6l6 6l6-6M6 13l6 6l6-6")
    /** The chapters of a book. */
    val contents by icon("M4 6h10M4 12h16M4 18h7")
    /** A speaker, for choosing the voice. */
    val voice by icon("M4 10v4h3l5 4V6l-5 4zM15.5 9.2a4 4 0 0 1 0 5.6M18 6.5a8 8 0 0 1 0 11")
    val list by
        icon(
            "M9 6h11M9 12h11M9 18h11",
            fill =
                "M3.3 6a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0zM3.3 12a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0zM3.3 18a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z",
        )
    val star by
        icon(fill = "M12 3.6l2.5 5.3l5.8 .8l-4.2 4l1 5.8l-5.1-2.8l-5.1 2.8l1-5.8l-4.2-4l5.8-.8z")
    val lock by
        icon(
            "M7.5 11h9a2 2 0 0 1 2 2v5a2 2 0 0 1 -2 2h-9a2 2 0 0 1 -2 -2v-5a2 2 0 0 1 2 -2zM8.5 11V8a3.5 3.5 0 0 1 7 0v3"
        )
    val unlock by
        icon(
            "M7.5 11h9a2 2 0 0 1 2 2v5a2 2 0 0 1 -2 2h-9a2 2 0 0 1 -2 -2v-5a2 2 0 0 1 2 -2zM8.5 11V8a3.5 3.5 0 0 1 6.6-1.6"
        )
    val edit by icon("M4 20l1-4L16.5 4.5l3 3L8 19zM14 7l3 3")
    val globe by
        icon(
            "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM3.5 12h17M12 3.5c3.2 3 3.2 14 0 17M12 3.5c-3.2 3-3.2 14 0 17"
        )
    val phone by
        icon(
            "M9.2 3h5.6a2.2 2.2 0 0 1 2.2 2.2v13.6a2.2 2.2 0 0 1 -2.2 2.2h-5.6a2.2 2.2 0 0 1 -2.2 -2.2v-13.6a2.2 2.2 0 0 1 2.2 -2.2zM11 18h2"
        )
    /** A hand with a stretched finger. */
    val hand by
        icon(
            "M9 14.6V5.2a1.5 1.5 0 0 1 3 0v5.6l4.8 1.1a2.2 2.2 0 0 1 1.7 2.3l-.3 3a4.4 4.4 0 0 1-4.4 3.8h-1.6a4.4 4.4 0 0 1-3.5-1.7l-3.5-4.6a1.5 1.5 0 0 1 2.2-2z"
        )
    val folder by
        icon(
            "M3 7.5a1.5 1.5 0 0 1 1.5-1.5H9l2 2h8.5A1.5 1.5 0 0 1 21 9.5v8a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 17.5z"
        )
    val server by
        icon(
            "M5.6 5h12.8a1.6 1.6 0 0 1 1.6 1.6v2.8a1.6 1.6 0 0 1 -1.6 1.6h-12.8a1.6 1.6 0 0 1 -1.6 -1.6v-2.8a1.6 1.6 0 0 1 1.6 -1.6zM5.6 13h12.8a1.6 1.6 0 0 1 1.6 1.6v2.8a1.6 1.6 0 0 1 -1.6 1.6h-12.8a1.6 1.6 0 0 1 -1.6 -1.6v-2.8a1.6 1.6 0 0 1 1.6 -1.6zM7.5 8h.01M7.5 16h.01"
        )
    val share by icon("M12 15V4M8 8l4-4l4 4M5 13v6h14v-6")
    val calendar by
        icon(
            "M6 5h12a2 2 0 0 1 2 2v11a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-11a2 2 0 0 1 2 -2zM4 10h16M8 3v4M16 3v4"
        )
    val chart by icon("M5 20V11M12 20V4M19 20v-6")
    /** The server gets something by itself. */
    val fetch by
        icon(
            "M7 17.5a4.2 4.2 0 0 1-.4-8.4A5.6 5.6 0 0 1 17.4 8.4a4.6 4.6 0 0 1 .4 9.1M12 11.5v9M8.8 17.3l3.2 3.2l3.2-3.2"
        )
    val shuffle by
        icon(
            "M3 7h3.5l10 10H21M3 17h3.5l3-3M13.5 10l3-3H21M18.5 4.5L21 7l-2.5 2.5M18.5 14.5L21 17l-2.5 2.5"
        )
    val filter by icon("M4 6h16M7 12h10M10 18h4")
    val sort by icon("M7 5v14M4 16l3 3l3-3M17 19V5M14 8l3-3l3 3")
    val pin by icon("M9 4h6l-1 6l3 3H7l3-3zM12 13v7")
    val plus by icon("M12 5v14M5 12h14")
    val minus by icon("M5 12h14")
    val x by icon("M6 6l12 12M18 6L6 18")
    val clock by icon("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM12 7v5l3 2")
    val marker by icon("M5 20h14M8 16l8.5-10.5l3 2.4L11 18.5H8z")
    val note by icon("M5 4h14v11l-5 5H5zM14 20v-5h5")
    val trash by icon("M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13")
    val refresh by icon("M19 12a7 7 0 1 1-2.2-5.1M19 4v4h-4")
    val eye by
        icon(
            "M2.5 12S6 5.5 12 5.5S21.5 12 21.5 12S18 18.5 12 18.5S2.5 12 2.5 12zM9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z"
        )
    /** Books on a board, the last one leaning. */
    val shelf by
        icon("M3 20.5h18M5 20.5V6h3.8v14.5M8.8 20.5V9h3.8v11.5M14.6 9.3l3.5-.9l3.1 11.6l-3.5 .9z")
    val image by
        icon(
            "M6 5h12a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2zM7.5 10a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0zM4 16l4.5-4l4 3.5l2.5-2L20 17"
        )
    val send by icon("M12 20V9M7 13l5-5l5 5M5 4h14")
    val touch by
        icon(
            "M9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0zM19 10A7 7 0 0 1 18.37 12.91M16.36 15.47A7 7 0 0 1 13.7 16.79M10.44 16.82A7 7 0 0 1 7.75 15.56M5.69 13.04A7 7 0 0 1 5 10.14M5.69 6.96A7 7 0 0 1 7.53 4.62M10.44 3.18A7 7 0 0 1 13.42 3.15M16.36 4.53A7 7 0 0 1 18.24 6.84M12 13v8"
        )
    val text by
        icon(
            "M4 19l5-13l5 13M6 14.5h6M16 19v-5.5a2.5 2.5 0 0 1 5 0V19M21 16.5h-2.5a1.7 1.7 0 0 0 0 3.4c1.5 0 2.5-1 2.5-2"
        )
    val names by
        icon(
            "M5.8 8a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0 -6.4 0zM3.5 19a5.5 5.5 0 0 1 11 0M16 8h5M16 12h5M17.5 16H21"
        )
    val pages by icon("M6 4h9l4 4v12H6zM15 4v4h4M9 13l3 3l3-3")
    val shield by icon("M12 3l7 3v5.5c0 4.5-3 8-7 9.5c-4-1.5-7-5-7-9.5V6z")
    val info by icon("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM12 11v6M12 7.5v.01")
    val heart by icon("M12 20s-7-4.4-7-9.8A4 4 0 0 1 12 7.5a4 4 0 0 1 7 2.7C19 15.6 12 20 12 20z")
    val prev1 by
        icon(
            "M7 5v14",
            fill =
                "M19 5.5v13a.5 .5 0 0 1-.8 .4L9.5 12.4a.5 .5 0 0 1 0-.8L18.2 5.1a.5 .5 0 0 1 .8 .4z",
        )
    val next1 by
        icon(
            "M17 5v14",
            fill =
                "M5 5.5v13a.5 .5 0 0 0 .8 .4l8.7-6.5a.5 .5 0 0 0 0-.8L5.8 5.1a.5 .5 0 0 0-.8 .4z",
        )
    val rew by
        icon(
            fill =
                "M11.5 6v12a.5 .5 0 0 1-.8 .4L3.2 12.4a.5 .5 0 0 1 0-.8L10.7 5.6a.5 .5 0 0 1 .8 .4zM20.5 6v12a.5 .5 0 0 1-.8 .4l-7.5-6a.5 .5 0 0 1 0-.8l7.5-6a.5 .5 0 0 1 .8 .4z"
        )
    val ffw by
        icon(
            fill =
                "M12.5 6v12a.5 .5 0 0 0 .8 .4l7.5-6a.5 .5 0 0 0 0-.8l-7.5-6a.5 .5 0 0 0-.8 .4zM3.5 6v12a.5 .5 0 0 0 .8 .4l7.5-6a.5 .5 0 0 0 0-.8l-7.5-6a.5 .5 0 0 0-.8 .4z"
        )
    val wifi by icon("M3 9a13 13 0 0 1 18 0M6.2 12.5a8.5 8.5 0 0 1 11.6 0M9.3 16a4 4 0 0 1 5.4 0")
    val rotate by
        icon(
            "M13.06 5.99L18.01 10.94A1.5 1.5 0 0 1 18.01 13.06L13.06 18.01A1.5 1.5 0 0 1 10.94 18.01L5.99 13.06A1.5 1.5 0 0 1 5.99 10.94L10.94 5.99A1.5 1.5 0 0 1 13.06 5.99z"
        )
    /** Automatic: arrows up and down from a dot. */
    val auto by
        icon(
            "M7 8l5-5l5 5M7 16l5 5l5-5",
            fill = "M10.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z",
        )
    /** Font size: a large and a small letter. */
    val letters by icon("M3 19l5-13l5 13M4.9 14.5h6.2M15 19l3-8l3 8M16.1 16.5h3.8")
    /** Brightness: a half-filled circle. The sun icon stands for the day theme. */
    val bright by
        icon(
            "M4.5 12a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0 -15 0z",
            fill = "M12 4.5a7.5 7.5 0 0 1 0 15z",
        )
    val file by icon("M7 3h7l4 4v14H7zM14 3v4h4")
    val up by icon("M5 15l7-7l7 7")
    val quote by
        icon(
            "M6 17c2-1 3-3 3-6H6V7h5v4c0 3-1.5 5.5-4 7zM14 17c2-1 3-3 3-6h-3V7h5v4c0 3-1.5 5.5-4 7z"
        )
    val copy by
        icon(
            "M9 9h9a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-7a2 2 0 0 1 -2 -2zM15 9V6a2 2 0 0 0 -2 -2H6a2 2 0 0 0 -2 2v7a2 2 0 0 0 2 2h3"
        )
}
