package do_.linux.lindo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.FloorNavigatorMode
import do_.linux.lindo.core.copy.LinDoReaderCopy
import do_.linux.lindo.ui.components.LinDoIcons
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TopicFloorNavigator(
    currentFloor: Int,
    lastFloor: Int,
    onDismiss: () -> Unit,
    onJump: (floor: Int, exact: Boolean) -> Unit
) {
    val palette = LocalPalette.current
    val safeLastFloor = lastFloor.coerceAtLeast(1)
    var targetFloor by remember { mutableIntStateOf(currentFloor.coerceIn(1, safeLastFloor)) }
    var mode by remember { mutableStateOf(FloorNavigatorMode.SLIDER) }
    val target = targetFloor.coerceIn(1, safeLastFloor)

    if (do_.linux.lindo.ui.components.LocalIsWebModalActive.current) return

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.cardSurface,
        contentColor = palette.inkPrimary
    ) {
        LinDoScaledPopupContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (safeLastFloor > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    mode = when (mode) {
                                        FloorNavigatorMode.SLIDER -> FloorNavigatorMode.EXACT_INPUT
                                        FloorNavigatorMode.EXACT_INPUT -> FloorNavigatorMode.SLIDER
                                    }
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = LinDoReaderCopy.FLOOR_COUNTER.format(target, safeLastFloor),
                                color = palette.inkPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = when (mode) {
                                    FloorNavigatorMode.SLIDER -> LinDoIcons.Edit
                                    FloorNavigatorMode.EXACT_INPUT -> LinDoIcons.Sliders
                                },
                                contentDescription = when (mode) {
                                    FloorNavigatorMode.SLIDER -> LinDoReaderCopy.FLOOR_ENTER_NUMBER_DESC.text
                                    FloorNavigatorMode.EXACT_INPUT -> LinDoReaderCopy.FLOOR_BACK_TO_SLIDER_DESC.text
                                },
                                modifier = Modifier.size(13.5.dp),
                                tint = palette.inkSecondary
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { onJump(1, false) },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(LinDoReaderCopy.FIRST_FLOOR.text, color = palette.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        TextButton(
                            onClick = { onJump(safeLastFloor, false) },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(LinDoReaderCopy.LAST_FLOOR.text, color = palette.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        if (mode == FloorNavigatorMode.SLIDER) {
                            TextButton(
                                onClick = { onJump(target, false) },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(LinDoReaderCopy.JUMP_ACTION.text, color = palette.activeChipText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LinDoIcons.Close, LinDoReaderCopy.CLOSE_FLOOR_NAV_DESC.text, Modifier.size(15.dp), tint = palette.inkSecondary)
                        }
                    }

                    when (mode) {
                        FloorNavigatorMode.EXACT_INPUT -> {
                            ExactFloorInput(target, safeLastFloor, onJump = { onJump(it, true) })
                        }
                        FloorNavigatorMode.SLIDER -> {
                            val sliderColors = SliderDefaults.colors(
                                thumbColor = palette.brandGold,
                                activeTrackColor = palette.brandGold,
                                inactiveTrackColor = palette.inkTertiary.copy(alpha = 0.35f)
                            )
                            Slider(
                                value = target.toFloat(),
                                onValueChange = { targetFloor = it.roundToInt() },
                                valueRange = 1f..safeLastFloor.toFloat(),
                                modifier = Modifier.fillMaxWidth().semantics { contentDescription = LinDoReaderCopy.TARGET_FLOOR_SEMANTICS.text },
                                colors = sliderColors,
                                track = {
                                    SliderDefaults.Track(
                                        sliderState = it, modifier = Modifier.height(4.dp),
                                        colors = sliderColors, drawStopIndicator = null
                                    )
                                }
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(LinDoReaderCopy.SINGLE_FLOOR_TEXT.text, Modifier.weight(1f), color = palette.inkSecondary, fontSize = 13.5.sp)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LinDoIcons.Close, LinDoReaderCopy.CLOSE_FLOOR_NAV_DESC.text, Modifier.size(15.dp), tint = palette.inkSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExactFloorInput(initialFloor: Int, lastFloor: Int, onJump: (Int) -> Unit) {
    val palette = LocalPalette.current
    val safeLastFloor = lastFloor.coerceAtLeast(1)
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var input by remember {
        val initial = initialFloor.coerceIn(1, safeLastFloor).toString()
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val selected = input.text.toIntOrNull()?.takeIf { it > 0 }
    val style = TextStyle(color = palette.inkPrimary, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BasicTextField(
            value = input,
            onValueChange = { next ->
                if (next.text.length <= 10 && next.text.all(Char::isDigit)) input = next
            },
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.subtleSurface.copy(alpha = 0.7f))
                .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp)
                .focusRequester(focusRequester)
                .semantics { contentDescription = LinDoReaderCopy.FLOOR_NUMBER_SEMANTICS.text },
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(palette.brandGold),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { selected?.let(onJump) }),
            decorationBox = { inner ->
                LinDoInputDecoration(
                    empty = input.text.isEmpty(),
                    placeholder = LinDoReaderCopy.FLOOR_INPUT_PLACEHOLDER.text,
                    textStyle = style,
                    placeholderColor = palette.inkSecondary,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    innerTextField = inner
                )
            }
        )
        TextButton(enabled = selected != null, onClick = { selected?.let(onJump) }) {
            Text(
                LinDoReaderCopy.GO_TO_FLOOR_ACTION.text,
                color = if (selected != null) palette.activeChipText else palette.inkTertiary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
    Spacer(Modifier.height(4.dp))
}

/**
 * Right-side liquid-glass vertical floor scrubber & vertically stacked editable floor input
 * (`10` / `/` / `1000`) for mobile/foldable floating readers.
 */
@Composable
internal fun TopicVerticalGlassFloorRail(
    visible: Boolean,
    currentFloor: Int,
    lastFloor: Int,
    topClearance: Dp,
    bottomClearance: Dp,
    endMargin: Dp = 12.dp,
    onDismiss: () -> Unit,
    onJump: (floor: Int, exact: Boolean) -> Unit
) {
    if (do_.linux.lindo.ui.components.LocalIsWebModalActive.current) return
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val safeLastFloor = lastFloor.coerceAtLeast(1)
    val animate = LocalLinDoAnimations.current && !palette.isLightweight

    var inputField by remember(safeLastFloor) {
        val initial = currentFloor.coerceIn(1, safeLastFloor).toString()
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    var inputFocused by remember { mutableStateOf(false) }
    var inputDirty by remember { mutableStateOf(false) }
    var scrubFloor by remember(safeLastFloor) { mutableStateOf<Int?>(null) }

    val trackDefaultHeight = 168.dp
    val thumbSize = 20.dp
    val centeredLineHeightStyle = remember {
        LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both
        )
    }
    var trackHeightPx by remember { mutableFloatStateOf(with(density) { trackDefaultHeight.toPx() }) }

    LaunchedEffect(visible) {
        if (!visible) {
            inputDirty = false
            scrubFloor = null
        }
    }
    LaunchedEffect(visible, currentFloor, inputFocused, inputDirty, scrubFloor) {
        if (visible && !inputFocused && !inputDirty && scrubFloor == null) {
            val nextText = currentFloor.coerceIn(1, safeLastFloor).toString()
            if (inputField.text != nextText) {
                inputField = TextFieldValue(nextText, TextRange(nextText.length))
            }
        }
    }

    fun commitTypedJump() {
        val parsed = inputField.text.toIntOrNull()?.takeIf { it > 0 }?.coerceIn(1, safeLastFloor) ?: return
        inputDirty = false
        focusManager.clearFocus()
        keyboard?.hide()
        onJump(parsed, true)
        onDismiss()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (visible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("vertical_floor_nav_backdrop")
                    .pointerInput(Unit) {
                        detectTapGestures {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            onDismiss()
                        }
                    }
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.ime)
                .padding(top = topClearance + 8.dp, end = endMargin, bottom = bottomClearance)
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = if (animate) slideInHorizontally { it / 2 } + fadeIn() else EnterTransition.None,
                exit = if (animate) slideOutHorizontally { it / 2 } + fadeOut() else ExitTransition.None
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val previewFloor = scrubFloor
                    if (previewFloor != null) {
                        Box(
                            modifier = Modifier
                                .testTag("vertical_floor_nav_preview_bubble")
                                .floatingGlass(palette, CircleShape)
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Bài #$previewFloor",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.brandGold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    val railShape = RoundedCornerShape(30.dp)
                    Column(
                        modifier = Modifier
                            .width(60.dp)
                            .testTag("vertical_floor_nav_rail")
                            .floatingGlass(palette, shape = railShape)
                            .clip(railShape)
                            .pointerInput(Unit) { detectTapGestures { } }
                            .padding(horizontal = 7.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val inputFontSize = when {
                            inputField.text.length >= 5 -> 11.sp
                            inputField.text.length == 4 -> 12.5.sp
                            else -> 13.5.sp
                        }
                        val inputLineHeight = when {
                            inputField.text.length >= 5 -> 13.sp
                            inputField.text.length == 4 -> 14.5.sp
                            else -> 16.sp
                        }
                        val inputTextStyle = TextStyle(
                            color = palette.inkPrimary,
                            fontSize = inputFontSize,
                            lineHeight = inputLineHeight,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            lineHeightStyle = centeredLineHeightStyle
                        )
                        BasicTextField(
                            value = inputField,
                            onValueChange = { next ->
                                if (next.text.length <= 10 && next.text.all(Char::isDigit)) {
                                    inputField = next
                                    inputDirty = true
                                }
                            },
                            singleLine = true,
                            textStyle = inputTextStyle,
                            cursorBrush = SolidColor(palette.brandGold),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = { commitTypedJump() },
                                onDone = { commitTypedJump() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .testTag("vertical_floor_nav_input")
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.subtleSurface.copy(alpha = if (inputFocused) 0.95f else 0.55f))
                                .border(
                                    width = if (inputFocused) 0.85.dp else 0.65.dp,
                                    color = if (inputFocused) palette.brandGold else palette.hairline,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .focusRequester(focusRequester)
                                .onFocusChanged { st ->
                                    val gained = st.isFocused && !inputFocused
                                    inputFocused = st.isFocused
                                    if (gained) {
                                        inputField = inputField.copy(selection = TextRange(0, inputField.text.length))
                                    }
                                }
                                .semantics { contentDescription = LinDoReaderCopy.FLOOR_NUMBER_SEMANTICS.text },
                            decorationBox = { inner ->
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    inner()
                                }
                            }
                        )

                        Spacer(Modifier.height(3.dp))

                        Text(
                            text = "/",
                            style = TextStyle(
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp,
                                color = palette.inkTertiary,
                                textAlign = TextAlign.Center,
                                lineHeightStyle = centeredLineHeightStyle
                            ),
                            maxLines = 1,
                            softWrap = false
                        )

                        Text(
                            text = safeLastFloor.toString(),
                            style = TextStyle(
                                fontSize = if (safeLastFloor >= 10_000) 10.5.sp else 11.5.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkSecondary,
                                textAlign = TextAlign.Center,
                                lineHeightStyle = centeredLineHeightStyle
                            ),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag("vertical_floor_nav_total")
                        )

                        if (inputFocused || inputDirty) {
                            val validTyped = inputField.text.toIntOrNull()?.takeIf { it > 0 }
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .testTag("vertical_floor_nav_go_btn")
                                    .clip(CircleShape)
                                    .background(
                                        if (validTyped != null) palette.brandGold.copy(alpha = 0.22f)
                                        else palette.subtleSurface
                                    )
                                    .border(
                                        width = 0.7.dp,
                                        color = if (validTyped != null) palette.brandGold.copy(alpha = 0.72f) else palette.hairline,
                                        shape = CircleShape
                                    )
                                    .clickable(enabled = validTyped != null, role = Role.Button) {
                                        commitTypedJump()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Đến",
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (validTyped != null) palette.brandGold else palette.inkTertiary,
                                        textAlign = TextAlign.Center,
                                        lineHeightStyle = centeredLineHeightStyle
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (safeLastFloor > 1) {
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .height(0.5.dp)
                                    .background(palette.hairline)
                            )
                            Spacer(Modifier.height(8.dp))

                            val activeFloor = scrubFloor
                                ?: inputField.text.toIntOrNull()?.coerceIn(1, safeLastFloor)
                                ?: currentFloor.coerceIn(1, safeLastFloor)
                            val thumbHeightPx = with(density) { thumbSize.toPx() }
                            val activeFraction = verticalScrubberFractionForFloor(activeFloor, safeLastFloor)
                            val usableRangePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
                            val thumbOffsetY = (activeFraction * usableRangePx).roundToInt()

                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .width(42.dp)
                                    .height(trackDefaultHeight)
                                    .testTag("vertical_floor_nav_track")
                                    .semantics { contentDescription = LinDoReaderCopy.TARGET_FLOOR_SEMANTICS.text }
                                    .onSizeChanged { size ->
                                        if (size.height > 0) trackHeightPx = size.height.toFloat()
                                    }
                                    .pointerInput(safeLastFloor) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            down.consume()
                                            focusManager.clearFocus()
                                            keyboard?.hide()
                                            inputDirty = false
                                            fun floorAt(y: Float): Int {
                                                val usable = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
                                                return floorForVerticalScrubberFraction(
                                                    (y - thumbHeightPx / 2f) / usable,
                                                    safeLastFloor
                                                )
                                            }
                                            var latest = floorAt(down.position.y)
                                            scrubFloor = latest
                                            val initText = latest.toString()
                                            inputField = TextFieldValue(initText, TextRange(initText.length))
                                            var completed = false
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) {
                                                    change.consume()
                                                    completed = true
                                                    break
                                                }
                                                change.consume()
                                                latest = floorAt(change.position.y)
                                                scrubFloor = latest
                                                val nextText = latest.toString()
                                                inputField = TextFieldValue(nextText, TextRange(nextText.length))
                                            }
                                            scrubFloor = null
                                            if (completed) {
                                                onJump(latest, latest <= 1 || latest >= safeLastFloor)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(5.dp)
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(palette.inkTertiary.copy(alpha = if (scrubFloor != null) 0.30f else 0.20f))
                                )
                                Box(
                                    modifier = Modifier
                                        .width(5.dp)
                                        .height(with(density) { (thumbOffsetY + thumbHeightPx / 2f).coerceAtLeast(0f).toDp() })
                                        .clip(CircleShape)
                                        .background(palette.brandGold.copy(alpha = 0.85f))
                                )
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(0, thumbOffsetY) }
                                        .size(thumbSize)
                                        .clip(CircleShape)
                                        .background(palette.brandGold)
                                        .border(1.5.dp, palette.cardSurface.copy(alpha = 0.90f), CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
