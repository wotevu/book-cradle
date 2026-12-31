package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Modal bottom sheet. Closed by swiping down, tapping outside or Back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(
        onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = Shapes.sheet,
        containerColor = Color.Transparent,
        contentColor = Look.colors.text,
        tonalElevation = 0.dp,
        scrimColor = Look.colors.scrim,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        SheetFrame(content = content)
    }

/** Sheet content with its drag handle. */
@Composable
fun SheetFrame(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    SheetRoom { frame ->
        Column(
            modifier
                .fillMaxWidth()
                .clip(Shapes.sheet)
                .background(Look.colors.card)
                .border(
                    1.dp,
                    Brush.verticalGradient(0f to Look.colors.rim, .12f to Color.Transparent),
                    Shapes.sheet,
                )
                .then(frame)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(start = EDGE, end = EDGE, top = 10.dp, bottom = 26.dp)
        ) {
            Handle()
            Rows { content() }
        }
    }

/**
 * Like [BottomSheet], but of a fixed height: for content that scrolls between something above and a
 * button below. [content] pads itself at the sides.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TallSheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(
        onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = Shapes.sheet,
        containerColor = Color.Transparent,
        contentColor = Look.colors.text,
        tonalElevation = 0.dp,
        scrimColor = Look.colors.scrim,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        TallFrame(content = content)
    }

/** The content of a [TallSheet], also for previews. */
@Composable
fun TallFrame(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().fillMaxHeight(.86f).sheet()) {
        Handle()
        content()
    }

@Composable
private fun Modifier.sheet() =
    clip(Shapes.sheet)
        .background(Look.colors.card)
        .border(
            1.dp,
            Brush.verticalGradient(0f to Look.colors.rim, .12f to Color.Transparent),
            Shapes.sheet,
        )
        .navigationBarsPadding()
        .imePadding()
        .padding(top = 10.dp)

@Composable
private fun ColumnScope.Handle() =
    Box(
        Modifier.align(Alignment.CenterHorizontally)
            .padding(bottom = 12.dp)
            .size(34.dp, 3.dp)
            .clip(Shapes.bar)
            .background(Look.colors.card3)
    )
