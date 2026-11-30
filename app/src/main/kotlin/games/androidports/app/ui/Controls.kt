package games.androidports.app.ui

import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.input.nestedscroll.nestedScroll

import androidx.compose.foundation.gestures.detectVerticalDragGestures

import androidx.compose.ui.input.key.type

import androidx.compose.ui.input.key.key

import androidx.compose.ui.input.key.onPreviewKeyEvent

import androidx.compose.ui.composed

import androidx.compose.ui.layout.onSizeChanged

import kotlin.math.roundToInt

import androidx.compose.ui.layout.layout

import androidx.compose.foundation.focusGroup

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.animation.togetherWith

import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import games.androidports.core.foldForSearch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import games.androidports.app.Haptic
import games.androidports.app.LocalHaptics
import games.androidports.app.ViewMode

/** Rounded search field with a gradient outline while focused and a clear button. */
@Composable
fun SearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    /** The controller's Search button opens this field (the page's main search). */
    activateOnSignal: Boolean = false,
) {
    val ap = LocalAp.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    // With a controller, landing on the field doesn't start typing (and doesn't pop up the keyboard): A does, or the
    // Search button. Until then the field itself can't take focus; the box around it does.
    // With a controller connected the field is gated too (a dialog can start out in touch mode).
    val keyboardMode = androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Keyboard || LocalGamepadConnected.current
    var editing by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val shell = remember { FocusRequester() }
    val ime = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val hostView = androidx.compose.ui.platform.LocalView.current
    val imeShown by androidx.compose.runtime.rememberUpdatedState(imeVisibleNow())
    val activate: () -> Unit = {
        editing = true
        scope.launch {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { field.requestFocus() }
            ime?.show()
            // Dual-screen handhelds (e.g. Retroid Duo): Android can ignore the request when the other screen was the
            // last one touched. If no keyboard has come up after a moment, ask Android's input manager directly, with
            // this window in front, and note what happened in the log (Settings > Debug > Share Logs).
            kotlinx.coroutines.delay(450)
            if (editing && !imeShown) {
                val imm = hostView.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                val connected = imm?.isActive(hostView) == true && imm.isAcceptingText
                games.androidports.app.AppLog.w(
                    "Keyboard",
                    "No keyboard over this screen after asking: windowFocus=${hostView.hasWindowFocus()} display=${hostView.display?.displayId} " +
                        "active=${imm?.isActive(hostView)} acceptingText=${imm?.isAcceptingText}" + if (connected) " (connected: left alone)" else " (asking again)",
                )
                // The keyboard is connected to this field but not over this screen: on a dual-screen handheld with the
                // keyboard pinned to the other screen (Retroid Pocket Duo), that's it working. Asking again there
                // (focusing the window and forcing the keyboard) knocked it straight back off the other screen.
                if (!connected) runCatching {
                    hostView.requestFocus()
                    @Suppress("DEPRECATION")
                    imm?.showSoftInput(hostView.findFocus() ?: hostView, android.view.inputmethod.InputMethodManager.SHOW_FORCED)
                }
            }
        }
    }
    if (activateOnSignal) {
        val signal = ToolbarSignals.searchActivations
        var seen by remember { mutableStateOf(signal) }
        LaunchedEffect(signal) { if (signal != seen) { seen = signal; activate() } }
    }
    // While typing, the controller's B button just puts the keyboard away and returns to the box.
    // (After a frame, once the box can take the selector again: asking straight away handed it to the first thing
    // inside the box that could take it, the clear button.)
    val exit = remember {
        {
            ime?.hide()
            editing = false
            scope.launch {
                androidx.compose.runtime.withFrameNanos { }
                runCatching { shell.requestFocus() }
            }
            Unit
        }
    }
    val clearFocus = remember { FocusRequester() }
    androidx.compose.runtime.DisposableEffect(focused) {
        if (focused) TextEditing.exit = exit
        onDispose { if (TextEditing.exit === exit) TextEditing.exit = null }
    }
    ImeClosesEditing(editing && keyboardMode, exit)
    // Dual-screen handhelds with the keyboard pinned to the other screen (Retroid Pocket Duo): for the first few seconds
    // of typing, note in the log every change of this window's focus, the field's focus and the keyboard over this
    // screen, to see what sends the keyboard away. If the window loses focus for a moment (the keyboard opening on the
    // other screen can take it) and gets it back while the field still wants to type, ask for the keyboard once more.
    val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    val fieldFocused by androidx.compose.runtime.rememberUpdatedState(focused)
    LaunchedEffect(editing) {
        if (!editing) return@LaunchedEffect
        val start = android.os.SystemClock.uptimeMillis()
        var asked = false
        var hadWindow = true
        kotlinx.coroutines.withTimeoutOrNull(6_000) {
            androidx.compose.runtime.snapshotFlow { Triple(windowInfo.isWindowFocused, fieldFocused, imeShown) }
                .collect { (win, field, here) ->
                    val t = android.os.SystemClock.uptimeMillis() - start
                    games.androidports.app.AppLog.i("Keyboard", "+${t}ms window=$win field=$field keyboardHere=$here")
                    // The window just got its focus back and the field still wants to type: ask once more.
                    if (!hadWindow && win && field && !asked) {
                        asked = true
                        games.androidports.app.AppLog.i("Keyboard", "Window focus came back: asking for the keyboard again")
                        ime?.show()
                    }
                    hadWindow = win
                }
        }
    }
    Box(
        modifier
            .height(46.dp)
            .tapToStartTyping(keyboardMode && !editing, activate)
            // Right from the box goes to the clear button (it sits inside the box, so the D-pad wouldn't find it).
            .then(if (value.isNotEmpty()) Modifier.focusProperties { right = clearFocus } else Modifier)
            .focusRequester(shell)
            // Rounded, with no press/focus overlay of its own (the selector outlines it), so no square corners show.
            .clip(shape)
            .then(
                if (keyboardMode && !editing) Modifier.padFocus(shape).clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = activate,
                ) else Modifier,
            ),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = ap.text, fontSize = 15.sp),
            cursorBrush = SolidColor(Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch?.invoke(); if (keyboardMode) exit() }),
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = editing || !keyboardMode }
                .onPreviewKeyEvent { e -> padBackCloses(e, editing && keyboardMode, exit) }
                .focusRequester(field)
                .onFocusChanged {
                    if (focused && !it.hasFocus && editing) games.androidports.app.AppLog.i("Keyboard", "Search field lost focus while typing")
                    focused = it.hasFocus
                    if (!it.hasFocus && keyboardMode) editing = false
                    onFocusChange?.invoke(it.hasFocus)
                }
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(ap.fieldBg)
                        .border(if (focused) 1.5.dp else 1.dp, if (focused) TitleBrush else SolidColor(ap.outline), shape)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = if (focused) Accent else ap.muted, modifier = Modifier.size(20.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(placeholder, color = ap.muted, fontSize = 15.sp, maxLines = 1)
                        inner()
                    }
                    // Room for the clear button, which sits over the field's end (outside the text field itself, so
                    // the controller can reach it and its left/right presses don't move the text cursor).
                    if (value.isNotEmpty()) Spacer(Modifier.width(22.dp))
                }
            },
        )
        if (value.isNotEmpty()) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "Clear search",
                tint = ap.muted,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(22.dp)
                    .focusRequester(clearFocus)
                    .focusProperties { left = if (editing) field else shell }
                    .clip(CircleShape).padFocus(CircleShape).clickable { onValueChange("") },
            )
        }
    }
}

/**
 * For text fields on a form: with a controller, up and down always move to the next field instead of moving the cursor
 * between lines, so the D-pad can never get stuck in a field.
 */
fun Modifier.dpadEscape(): Modifier = this.composed {
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    // With a controller connected the field is gated too (a dialog can start out in touch mode).
    val keyboardMode = androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Keyboard || LocalGamepadConnected.current
    Modifier.onPreviewKeyEvent { e ->
        if (!keyboardMode || e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.key) {
            androidx.compose.ui.input.key.Key.DirectionDown -> { fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Down); true }
            androidx.compose.ui.input.key.Key.DirectionUp -> { fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Up); true }
            else -> false
        }
    }
}

/**
 * Wraps a form's text field so a controller can't start typing (and pop up the keyboard) just by moving over it: the
 * highlight lands on the box, A starts typing, B puts the keyboard away. Touch works as normal. [content] gets the
 * modifier to put on the text field itself.
 */
@Composable
fun PadGatedField(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp),
    /** How far below the top the visible box starts (an OutlinedTextField with a label leaves 8.dp for it). */
    ringInsetTop: androidx.compose.ui.unit.Dp = 0.dp,
    content: @Composable (Modifier) -> Unit,
) {
    // With a controller connected the field is gated too (a dialog can start out in touch mode).
    val keyboardMode = androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Keyboard || LocalGamepadConnected.current
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val shell = remember { FocusRequester() }
    val ime = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val exit = remember {
        {
            ime?.hide()
            editing = false
            // After a frame, once the box can take the selector again (not something inside it).
            scope.launch {
                androidx.compose.runtime.withFrameNanos { }
                runCatching { shell.requestFocus() }
            }
            Unit
        }
    }
    androidx.compose.runtime.DisposableEffect(focused) {
        if (focused) TextEditing.exit = exit
        onDispose { if (TextEditing.exit === exit) TextEditing.exit = null }
    }
    val startTyping: () -> Unit = {
        editing = true
        scope.launch {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { field.requestFocus() }
            ime?.show()
        }
    }
    Box(
        modifier
            .tapToStartTyping(keyboardMode && !editing, startTyping)
            .focusRequester(shell)
            .clip(shape)
            .then(
                if (keyboardMode && !editing) Modifier.padFocus(shape, ringInsetTop).clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
                ) {
                    editing = true
                    scope.launch {
                        androidx.compose.runtime.withFrameNanos { }
                        runCatching { field.requestFocus() }
                        ime?.show()
                    }
                } else Modifier,
            ),
    ) {
        ImeClosesEditing(editing && keyboardMode, exit)
        content(
            Modifier
                .focusProperties { canFocus = editing || !keyboardMode }
                .onPreviewKeyEvent { e -> padBackCloses(e, editing && keyboardMode, exit) }
                .focusRequester(field)
                .onFocusChanged {
                    focused = it.isFocused
                    if (!it.isFocused && keyboardMode) editing = false
                },
        )
    }
}

/**
 * With a controller connected the text field can't take focus until it's activated, so the field's own tap handling
 * does nothing. This watches for a tap before the field sees it and starts typing, just like without a controller.
 */
private fun Modifier.tapToStartTyping(enabled: Boolean, onTap: () -> Unit): Modifier =
    if (!enabled) this else this.pointerInput(onTap) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val up = waitForUpOrCancellation(pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (up != null) onTap()
        }
    }

/** While typing with a controller: B (or Back) puts the keyboard away and returns to the box. */
private fun padBackCloses(e: androidx.compose.ui.input.key.KeyEvent, active: Boolean, exit: () -> Unit): Boolean {
    if (!active) return false
    val k = e.key
    if (k != androidx.compose.ui.input.key.Key.ButtonB && k != androidx.compose.ui.input.key.Key.Back && k != androidx.compose.ui.input.key.Key.Escape) return false
    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) exit()
    return true
}

/**
 * If the keyboard is put away some other way (its own close key, Android's Back), typing ends too.
 *
 * Only a keyboard that has really been up over this screen counts: on dual-screen handhelds with the keyboard pinned to
 * the other screen (Retroid Pocket Duo), it shows over this screen for a split second and then moves to the other one.
 * That used to look like "the keyboard was closed", so typing ended and the keyboard was sent away as it arrived.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ImeClosesEditing(active: Boolean, exit: () -> Unit) {
    val visible = WindowInsets.isImeVisible
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(active, visible) {
        if (!active) { seen = false; return@LaunchedEffect }
        if (visible) {
            // Up for a moment first (going away again before then cancels this).
            kotlinx.coroutines.delay(500)
            seen = true
        } else if (seen) { seen = false; exit() }
    }
}

/** Whether the on-screen keyboard is showing in this window. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun imeVisibleNow(): Boolean = WindowInsets.isImeVisible

/** Set while a search field is being typed in: the controller's Back closes the keyboard instead of leaving the page. */
object TextEditing {
    var exit: (() -> Unit)? = null
}

/** Primary button in the website's pink-to-purple gradient. Sized to its label, not the full row. */
@Composable
fun GradientButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 44.dp) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .height(height)
            .onFocusChanged { focused = it.isFocused }
            .focusBorder(focused, shape)
            .clip(shape)
            .background(ButtonBrush)
            .clickable(onClick = onClick)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
    }
}

/** Round icon button, optionally with a small count badge (used for the filter button). */
@Composable
fun IconPill(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, badge: Int = 0, size: Dp = 46.dp) {
    val ap = LocalAp.current
    var focused by remember { mutableStateOf(false) }
    Box(modifier.size(size)) {
        Box(
            Modifier
                .size(size)
                .onFocusChanged { focused = it.isFocused }
                .focusBorder(focused, CircleShape)
                .clip(CircleShape)
                .background(if (badge > 0) ap.pillSelectedBg else ap.tagBg)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = description, tint = if (badge > 0) ap.pillSelectedFg else ap.text, modifier = Modifier.size(22.dp))
        }
        if (badge > 0) {
            Text(
                badge.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(Magenta)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

/** One button that flips between grid and list; it shows the view you're in now. */
@Composable
fun ViewToggle(mode: ViewMode, onChange: (ViewMode) -> Unit, modifier: Modifier = Modifier, size: Dp = 46.dp) {
    IconPill(
        if (mode == ViewMode.Grid) ApIcons.GridView else ApIcons.ViewList,
        if (mode == ViewMode.Grid) "Grid view (tap for list)" else "List view (tap for grid)",
        { onChange(if (mode == ViewMode.Grid) ViewMode.List else ViewMode.Grid) },
        modifier,
        size = size,
    )
}

/** Heart that saves a game for later. Not a D-pad stop: controllers use X, touch uses the tap. */
@Composable
fun HeartButton(saved: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 32.dp, scrim: Boolean = true) {
    val haptics = LocalHaptics.current
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    val popScope = rememberCoroutineScope()
    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .clip(CircleShape)
            .background(if (scrim) Color(0x99000000) else Color.Transparent)
            // Never focusable (A on the card saves with X instead), so no selector bookkeeping either: that was one
            // more tracked item per card for nothing.
            .focusProperties { canFocus = false }
            .clickable {
                haptics?.perform(if (saved) Haptic.Tick else Haptic.Heart)
                popScope.launch {
                    pop.animateTo(1.175f, androidx.compose.animation.core.tween(90))
                    pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 500f))
                }
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (saved) {
            Icon(Icons.Filled.Favorite, contentDescription = "Remove from saved", tint = Color(0xFFF081CF), modifier = Modifier.size(size * 0.6f))
        } else {
            Icon(ApIcons.FavoriteBorder, contentDescription = "Save for later", tint = if (scrim) Color.White else LocalAp.current.muted, modifier = Modifier.size(size * 0.6f))
        }
    }
}

sealed interface FilterGroup {
    class Chips(
        val title: String,
        val options: List<String>,
        val selected: Set<String>,
        val onToggle: (String) -> Unit,
        val label: (String) -> String = { it },
        /** Always show as a dropdown, however few options there are. */
        val dropdown: Boolean = false,
    ) : FilterGroup

    class Toggle(val title: String, val checked: Boolean, val onChange: (Boolean) -> Unit, val note: String? = null) : FilterGroup
}

/** Set while a filter sheet is up, so the dock can get out of the way. */
object UiFlags {
    var filterOpen by mutableStateOf(false)
}

/** Chip groups with more options than this become a searchable dropdown. */
private const val DROPDOWN_MIN = 8
private const val SEARCH_MIN = 12

/**
 * Bottom sheet that slides up over the whole screen width. The first [keyCount] groups are shown
 * under "Key Filters"; everything else follows under "More Filters".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterDialog(
    title: String,
    groups: List<FilterGroup>,
    resultText: String,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    keyCount: Int = 0,
) {
    val ap = LocalAp.current
    DisposableEffect(Unit) {
        UiFlags.filterOpen = true
        onDispose { UiFlags.filterOpen = false }
    }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val close: () -> Unit = { visible.targetState = false }
    // Swipe down to close: from the handle and title bar, or anywhere in the list once it's scrolled to the top. Let go
    // past a short distance (or with a quick flick) and it closes; otherwise it springs back.
    val sheetScope = rememberCoroutineScope()
    val drag = remember { androidx.compose.animation.core.Animatable(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val closeAt = with(density) { 110.dp.toPx() }
    val settle: (Float) -> Unit = { velocity ->
        sheetScope.launch {
            if (drag.value > closeAt || velocity > 1800f) close()
            else drag.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f))
        }
    }
    val sheetScroll = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                // Pulled down a bit and now pushing back up: lift the sheet first.
                if (available.y < 0 && drag.value > 0f) {
                    val used = maxOf(available.y, -drag.value)
                    sheetScope.launch { drag.snapTo(drag.value + used) }
                    return androidx.compose.ui.geometry.Offset(0f, used)
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
            override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                // The list is at the top and the finger keeps pulling down: the sheet follows.
                if (available.y > 0 && source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) {
                    sheetScope.launch { drag.snapTo(drag.value + available.y) }
                    return androidx.compose.ui.geometry.Offset(0f, available.y)
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (drag.value > 0f) { settle(available.y); return available }
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }
    // Once the slide-down has finished, actually remove the dialog.
    LaunchedEffect(visible.currentState, visible.targetState) {
        if (!visible.currentState && !visible.targetState) onDismiss()
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Controller: the sheet is its own window, so the sticks are handed over here (left stick moves the selector,
        // right stick scrolls), the selector starts on the first filter, and Back (B by default) closes it.
        PopupStickNav()
        val firstFilter = remember { androidx.compose.ui.focus.FocusRequester() }
        val padHere = LocalGamepadConnected.current
        if (padHere) LaunchedEffect(Unit) { kotlinx.coroutines.delay(320); runCatching { firstFilter.requestFocus() } }
        val backKey = games.androidports.app.LocalPadMap.current.button(games.androidports.app.PadAction.Back).key
        FocusRingHost {
        Box(
            Modifier.fillMaxSize()
                .onPreviewKeyEvent { e ->
                    if (e.key == backKey || e.key == androidx.compose.ui.input.key.Key.Back) {
                        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) close()
                        true
                    } else false
                }
                // The dimmed area behind the sheet closes it on a tap, but never takes the selector.
                .focusProperties { canFocus = false }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visibleState = visible,
                enter = slideInVertically(tween(300)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(200)),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    color = ap.sheetBg,
                    contentColor = ap.text,
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f)
                        .offset { androidx.compose.ui.unit.IntOffset(0, drag.value.toInt().coerceAtLeast(0)) }
                        .pointerInput(Unit) { detectTapGestures { } }
                        .nestedScroll(sheetScroll),
                ) {
                    Column(Modifier.fillMaxSize()) {
                        // Handle and title bar: drag down here to close.
                        Column(
                            Modifier.fillMaxWidth().pointerInput(Unit) {
                                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                                detectVerticalDragGestures(
                                    onDragStart = { tracker.resetTracking() },
                                    onVerticalDrag = { change, dy ->
                                        change.consume()
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        sheetScope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(0f)) }
                                    },
                                    onDragEnd = { settle(tracker.calculateVelocity().y) },
                                    onDragCancel = { settle(0f) },
                                )
                            },
                        ) {
                        Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(50)).background(ap.muted.copy(alpha = 0.5f)))
                        }
                        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = onClear) { Text("Clear All") }
                            IconButton(onClick = close) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                        }
                        }
                        HorizontalDivider(color = ap.outline)
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
                                .focusRequester(firstFilter),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (keyCount > 0) {
                                groups.take(keyCount).forEach { FilterGroupView(it) }
                                if (groups.size > keyCount) SheetLabel("More Filters")
                                groups.drop(keyCount).forEach { FilterGroupView(it) }
                            } else groups.forEach { FilterGroupView(it) }
                        }
                        HorizontalDivider(color = ap.outline)
                        // Extra room at the bottom so the system navigation bar never covers the button.
                        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 36.dp), contentAlignment = Alignment.Center) {
                            GradientButton(resultText, close, Modifier.widthIn(min = 220.dp))
                        }
                    }
                }
            }
        }
            }
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(text.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = AccentSoft)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroupView(g: FilterGroup) {
    val ap = LocalAp.current
    when (g) {
        is FilterGroup.Toggle -> Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(g.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                g.note?.let { Text(it, color = ap.muted, fontSize = 12.sp) }
            }
            Switch(checked = g.checked, onCheckedChange = g.onChange, modifier = Modifier.padFocus(RoundedCornerShape(50)))
        }
        is FilterGroup.Chips -> if (g.options.isNotEmpty()) {
            if (g.dropdown || g.options.size > DROPDOWN_MIN) MultiSelectDropdown(g)
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(g.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    g.options.forEach { o -> Pill(g.label(o), o in g.selected, { g.onToggle(o) }, compact = true) }
                }
            }
        }
    }
}

/** A closed field that expands into a checkbox list, with a search box when the list is long. */
@Composable
private fun MultiSelectDropdown(g: FilterGroup.Chips) {
    val ap = LocalAp.current
    var open by remember(g.title) { mutableStateOf(false) }
    var query by remember(g.title) { mutableStateOf("") }
    val summary = when {
        g.selected.isEmpty() -> "Any"
        g.selected.size <= 2 -> g.options.filter { it in g.selected }.joinToString(", ") { g.label(it) }
        else -> "${g.selected.size} selected"
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(g.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (g.selected.isEmpty()) ap.tagBg else ap.pillSelectedBg.copy(alpha = 0.35f))
                .padFocus(RoundedCornerShape(12.dp)).clickable { open = !open }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(summary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            Icon(if (open) ApIcons.ArrowUp else ApIcons.ArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        AnimatedVisibility(visible = open, enter = expandVertically(tween(200)) + fadeIn(), exit = shrinkVertically(tween(160)) + fadeOut()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ap.tagBg)) {
                if (g.options.size > SEARCH_MIN) {
                    SearchBar(query, { query = it }, "Search ${g.title.lowercase()}", Modifier.fillMaxWidth().padding(8.dp))
                }
                val q = foldForSearch(query.trim())
                val shown = g.options.filter { q.isEmpty() || q in foldForSearch(g.label(it)) }
                Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                    if (shown.isEmpty()) Text("No matches", color = ap.muted, modifier = Modifier.padding(14.dp), fontSize = 13.sp)
                    shown.forEach { o ->
                        Row(
                            Modifier.fillMaxWidth().padFocus(RoundedCornerShape(10.dp)).clickable { g.onToggle(o) }.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = o in g.selected, onCheckedChange = null, modifier = Modifier.padding(10.dp))
                            Text(g.label(o), fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

/** Small rounded status label ("Ready To Run", "Requires Game Files"). */
@Composable
fun StatusPill(label: String, color: Color, modifier: Modifier = Modifier, slot: String = "", onClick: (() -> Unit)? = null, fillAlpha: Float = 0.18f) {
    val premium = label == "Premium"
    // One line, never cut off: if the label doesn't fit the card, the text steps down in size until it does.
    // The size that fits is remembered per label and card width, so every other card starts at it straight away
    // instead of re-measuring while the list scrolls.
    val key = "$slot|$label|${androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp}"
    var size by remember(key) { mutableStateOf(PillSizes[key] ?: 10f) }
    Text(
        if (premium) "★ Premium" else label,
        modifier = modifier.clip(RoundedCornerShape(50))
            .background(if (premium) Brush.horizontalGradient(listOf(Color(0xFFF59E0B), Color(0xFFFF2E9F))) else Brush.horizontalGradient(listOf(color.copy(alpha = fillAlpha), color.copy(alpha = fillAlpha))))
            .then(if (onClick != null) Modifier.padFocus(RoundedCornerShape(50)).clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        color = if (premium) Color.White else color,
        fontSize = size.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false,
        onTextLayout = { r ->
            if (r.hasVisualOverflow && size > 7f) size -= 0.5f else PillSizes[key] = size
        },
    )
}

/** "3 reports" pill with the pen-and-paper icon. Sits on cover art, so it has its own dark backing. */
@Composable
fun ReportsPill(count: Int, modifier: Modifier = Modifier, special: Boolean = true) {
    Row(
        // A thin dark rim keeps the chip readable on light cover art (cheaper than a shadow on every card).
        modifier.clip(RoundedCornerShape(50))
            .background(if (special) Brush.horizontalGradient(listOf(SitePurple, SitePink)) else Brush.horizontalGradient(listOf(Color(0xCC000000), Color(0xCC000000))))
            .border(0.5.dp, Color(0x55000000), RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ReportIcon(11.dp, Color.White)
        Text(if (count == 1) "1 report" else "$count reports", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** One button showing the current sort and its direction; tapping opens a popup to change either. */
@Composable
fun <T> SortControl(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    descending: Boolean,
    onSelect: (T) -> Unit,
    onToggleDirection: () -> Unit,
    modifier: Modifier = Modifier,
    /** Optional per-sort wording for (ascending, descending), e.g. Oldest / Newest. */
    directionLabels: ((T) -> Pair<String, String>)? = null,
    compact: Boolean = false,
) {
    val ap = LocalAp.current
    var open by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val dirWords = directionLabels?.invoke(selected) ?: ("Ascending" to "Descending")
    Row(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .focusBorder(focused, shape)
            .clip(shape)
            .background(ap.tagBg)
            .clickable { open = true }
            .padding(start = if (compact) 11.dp else 14.dp, end = if (compact) 8.dp else 10.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp),
    ) {
        Text(label(selected), fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.Medium, color = ap.text, maxLines = 1)
        // The direction gets its own bright badge, and the arrow flips over when it changes.
        val flip by androidx.compose.animation.core.animateFloatAsState(if (descending) 0f else 180f, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 500f), label = "sortDir")
        Box(
            Modifier.size(if (compact) 20.dp else 22.dp).clip(CircleShape).background(ButtonBrush),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                ApIcons.ArrowDown, contentDescription = if (descending) "Descending" else "Ascending", tint = Color.White,
                modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = flip },
            )
        }
    }
    if (open) {
        Dialog(onDismissRequest = { open = false }) {
        FocusRingHost {
            Surface(shape = RoundedCornerShape(20.dp), color = ap.sheetBg, contentColor = ap.text, modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Sort By", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(ap.tagBg)) {
                        options.forEachIndexed { i, o ->
                            val sel = o == selected
                            Row(
                                Modifier.fillMaxWidth().padFocus(RoundedCornerShape(10.dp)).clickable { onSelect(o) }.padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(label(o), modifier = Modifier.weight(1f), fontSize = 15.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                                if (sel) Icon(ApIcons.CheckCircle, contentDescription = "Selected", tint = AccentSoft, modifier = Modifier.size(20.dp))
                            }
                            if (i < options.lastIndex) HorizontalDivider(color = ap.outline)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(false to dirWords.first, true to dirWords.second).forEach { (desc, text) ->
                            val sel = descending == desc
                            Row(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) ap.pillSelectedBg else ap.tagBg)
                                    .padFocus(RoundedCornerShape(12.dp)).clickable { if (!sel) onToggleDirection() }
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(if (desc) ApIcons.ArrowDown else ApIcons.ArrowUp, null, tint = if (sel) ap.pillSelectedFg else ap.text, modifier = Modifier.size(16.dp))
                                Text(text, modifier = Modifier.padding(start = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (sel) ap.pillSelectedFg else ap.text)
                            }
                        }
                    }
                    GradientButton("Done", { open = false }, Modifier.fillMaxWidth())
                }
            }
                }
    }
    }
}

/** Search, sort, view and filters on one row. On phones the buttons tighten up so the search bar keeps room. */
@Composable
fun ToolbarRow(
    search: @Composable (Modifier) -> Unit,
    sort: @Composable (compact: Boolean) -> Unit,
    view: ViewMode,
    onView: (ViewMode) -> Unit,
    filterCount: Int,
    onFilters: () -> Unit,
    modifier: Modifier = Modifier,
    /** Kept for callers; the slim row now shows the real controls, just smaller. */
    query: String = "",
    placeholder: String = "Search",
) {
    // Landscape with the dock at the bottom: the row moves up into the empty space in the top bar.
    if (LocalToolbarInTopBar.current) {
        TopBarContent { ToolbarRowContent(search, sort, view, onView, filterCount, onFilters, Modifier, query, placeholder) }
        return
    }
    ToolbarRowContent(search, sort, view, onView, filterCount, onFilters, modifier, query, placeholder)
}

/**
 * Puts [content] in the top bar (where the dock sits when it's at the top) while this page is the one being shown.
 * A page that's sliding away hands the bar back straight away, instead of only once its exit animation has finished.
 */
@Composable
fun TopBarContent(content: @Composable () -> Unit) {
    val owner = remember { Any() }
    val current = LocalPageCurrent.current
    androidx.compose.runtime.SideEffect {
        if (current) { TopBarToolbar.content = content; TopBarToolbar.owner = owner }
        else if (TopBarToolbar.owner === owner) { TopBarToolbar.content = null; TopBarToolbar.owner = null }
    }
    androidx.compose.runtime.DisposableEffect(owner) {
        onDispose { if (TopBarToolbar.owner === owner) { TopBarToolbar.content = null; TopBarToolbar.owner = null } }
    }
}

/** Settings › Appearance › Ultrawide View: the top bar, search rows and tabs are drawn slimmer. Set by the app's root. */
object Ultrawide {
    var on by mutableStateOf(false)
}

/** True where the page's search/sort/filter row (or its title) is shown in the top bar instead (landscape, dock at the bottom). */
val LocalToolbarInTopBar = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Portrait with the dock at the bottom: the PORTAL wordmark is already in the top bar, so pages leave theirs out. */
val LocalLogoInTopBar = androidx.compose.runtime.staticCompositionLocalOf { false }

/** False for a page that is on its way out (still drawn while the page transition runs). */
val LocalPageCurrent = androidx.compose.runtime.compositionLocalOf { true }

/**
 * A page heading: a gradient tile with the page's icon, a gradient title, and a short line under it, with optional
 * controls at the end. In landscape with the dock at the bottom it moves up into the top bar as one compact row.
 */
@Composable
fun PageTitle(
    title: String,
    subtitle: String?,
    colors: List<Color>,
    icon: @Composable (Dp) -> Unit,
    modifier: Modifier = Modifier,
    titleSize: androidx.compose.ui.unit.TextUnit = 26.sp,
    tileColors: List<Color> = colors,
    trailing: (@Composable () -> Unit)? = null,
) {
    if (LocalToolbarInTopBar.current) {
        TopBarContent {
            Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(tileColors)), contentAlignment = Alignment.Center) { icon(17.dp) }
                Text(title, style = TextStyle(brush = Brush.horizontalGradient(colors), fontSize = 19.sp, fontWeight = FontWeight.Black), maxLines = 1)
                subtitle?.let { Text(it, fontSize = 12.sp, color = LocalAp.current.muted, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
                trailing?.invoke()
            }
        }
        return
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(tileColors)), contentAlignment = Alignment.Center) { icon(24.dp) }
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(brush = Brush.horizontalGradient(colors), fontSize = titleSize, fontWeight = FontWeight.Black), maxLines = 1)
            subtitle?.let { Text(it, fontSize = 12.sp, color = LocalAp.current.muted, fontWeight = FontWeight.SemiBold, maxLines = 2) }
        }
        trailing?.invoke()
    }
}

/** The current page's search/sort/filter row, when it lives in the top bar. */
object TopBarToolbar {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
    internal var owner: Any? = null
}

@Composable
private fun ToolbarRowContent(
    search: @Composable (Modifier) -> Unit,
    sort: @Composable (compact: Boolean) -> Unit,
    view: ViewMode,
    onView: (ViewMode) -> Unit,
    filterCount: Int,
    onFilters: () -> Unit,
    modifier: Modifier = Modifier,
    query: String = "",
    placeholder: String = "Search",
) {
    val phone = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600
    val btn = if (phone) 42.dp else 46.dp
    // Slim until tapped or reached with the controller: every control stays visible, just smaller. It grows and shrinks
    // in one continuous motion; nothing is swapped out.
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val f by androidx.compose.animation.core.animateFloatAsState(
        if (expanded) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 520f, visibilityThreshold = 0.001f), label = "toolbar",
    )
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val window = androidx.compose.ui.platform.LocalWindowInfo.current
    val keyboardMode = androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Keyboard
    val scope = rememberCoroutineScope()
    val requests = ToolbarSignals.expandRequests
    var seenRequests by remember { mutableStateOf(requests) }
    LaunchedEffect(requests) { if (requests != seenRequests) { seenRequests = requests; expanded = true } }
    // Touch: tapping anywhere outside folds it back.
    androidx.compose.runtime.DisposableEffect(expanded) {
        if (!expanded) return@DisposableEffect onDispose { }
        val listener: (androidx.compose.ui.geometry.Offset) -> Unit = { p ->
            val b = bounds
            if (b != null && !b.contains(p)) { expanded = false; focusManager.clearFocus() }
        }
        ToolbarSignals.downListeners += listener
        onDispose { ToolbarSignals.downListeners -= listener }
    }
    var collapseJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    Row(
        modifier.fillMaxWidth().onGloballyPositioned { bounds = it.boundsInRoot() }
            .padding(horizontal = if (phone) 10.dp else 12.dp, vertical = if (Ultrawide.on) 1.dp else 4.dp)
            // Controller: grows while the selector is anywhere in it, shrinks again a moment after it leaves (not when
            // it went into a menu or dialog the row opened, and never while typing).
            .onFocusChanged { s ->
                collapseJob?.cancel()
                if (s.hasFocus) expanded = true
                else if (expanded && keyboardMode) collapseJob = scope.launch {
                    kotlinx.coroutines.delay(300)
                    if (window.isWindowFocused && TextEditing.exit == null) expanded = false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(if (phone) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Ultrawide View: the same row, a size smaller.
        val uw = Ultrawide.on
        search(Modifier.weight(1f).animatedHeight { if (uw) lerpPx(28f, 36f, f) else lerpPx(34f, 46f, f) })
        // Touching sort, view or filters also opens the row out (it folds back after the popup closes and you tap
        // somewhere else).
        val grow = Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) expanded = true
                }
            }
        }
        val k: () -> Float = { if (uw) 0.64f + 0.16f * f else 0.78f + 0.22f * f }
        Box(grow.scaledBy(k)) { sort(phone) }
        Box(grow.scaledBy(k)) { ViewToggle(view, onView, size = btn) }
        Box(grow.scaledBy(k)) { IconPill(ApIcons.Tune, "Filters", onFilters, badge = filterCount, size = btn) }
    }
}

/**
 * A row that stays slim until it's tapped or the controller selector goes into it, then grows to full size, and shrinks
 * again a moment after the selector leaves (or on a tap elsewhere): the same behaviour as the search row on the Games,
 * Devices and Compatibility pages. [content] gets a modifier to put on each control (scales it with the row, and opens
 * the row out when touched).
 */
@Composable
fun SlimRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(12.dp),
    content: @Composable androidx.compose.foundation.layout.RowScope.(control: Modifier) -> Unit,
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val f by androidx.compose.animation.core.animateFloatAsState(
        if (expanded) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 520f, visibilityThreshold = 0.001f), label = "slimRow",
    )
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val window = androidx.compose.ui.platform.LocalWindowInfo.current
    val keyboardMode = androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Keyboard
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.DisposableEffect(expanded) {
        if (!expanded) return@DisposableEffect onDispose { }
        val listener: (androidx.compose.ui.geometry.Offset) -> Unit = { p ->
            val b = bounds
            if (b != null && !b.contains(p)) { expanded = false; focusManager.clearFocus() }
        }
        ToolbarSignals.downListeners += listener
        onDispose { ToolbarSignals.downListeners -= listener }
    }
    var collapseJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val control = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) expanded = true
            }
        }
    }.scaledBy { 0.78f + 0.22f * f }
    Row(
        modifier.onGloballyPositioned { bounds = it.boundsInRoot() }
            .onFocusChanged { s ->
                collapseJob?.cancel()
                if (s.hasFocus) expanded = true
                else if (expanded && keyboardMode) collapseJob = scope.launch {
                    kotlinx.coroutines.delay(300)
                    if (window.isWindowFocused && TextEditing.exit == null) expanded = false
                }
            },
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
    ) { content(control) }
}

private fun lerpPx(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Forces this element's height to [dp] (read during layout, so animating it doesn't recompose). */
private fun Modifier.animatedHeight(dp: () -> Float): Modifier = this.layout { m, c ->
    val h = dp().dp.roundToPx()
    val p = m.measure(c.copy(minHeight = h, maxHeight = h))
    layout(p.width, h) { p.place(0, 0) }
}

/** Draws and lays out the content at [scale] of its size (read during layout, so animating it doesn't recompose). */
private fun Modifier.scaledBy(scale: () -> Float): Modifier = this.layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
    val k = scale()
    layout((p.width * k).roundToInt(), (p.height * k).roundToInt()) {
        p.placeWithLayer(0, 0) {
            scaleX = k; scaleY = k
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
        }
    }
}

/** Lets the app open the toolbar (controller Search) and tell it about taps anywhere on screen. */
object ToolbarSignals {
    var expandRequests by mutableStateOf(0)
    /** Bumped by the controller's Search button: the page's main search field starts typing. */
    var searchActivations by mutableStateOf(0)
    fun activateSearch() { searchActivations++ }
    internal val downListeners = mutableListOf<(androidx.compose.ui.geometry.Offset) -> Unit>()
    fun requestExpand() { expandRequests++ }
    /** Called by the app's root for every finger down, in root coordinates. */
    fun onDown(p: androidx.compose.ui.geometry.Offset) { downListeners.toList().forEach { it(p) } }
}

/**
 * Dock-style tab strip: one pill container with a gradient fill that slides to the chosen tab, white text throughout,
 * and sideways scrolling when it runs long. [visible] lets tabs fold away (they shrink out and the rest close up).
 */
@Composable
fun RailTabs(
    labels: List<String>,
    selected: Int,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    indicator: Brush = ButtonBrush,
    visible: (Int) -> Boolean = { true },
    scroll: androidx.compose.foundation.ScrollState = rememberScrollState(),
    /** Compact version (bottom bar). */
    small: Boolean = false,
    /** Index of a tab to set apart with a small curved line before it (-1 for none). */
    dividerBefore: Int = -1,
    /** Bump this to put the controller highlight on the selected tab (e.g. after a button outside the rail moved it). */
    focusSelected: Int = 0,
) {
    val ap = LocalAp.current
    val shape = RoundedCornerShape(50)
    val quiet = remember { MutableInteractionSource() }
    val slim = small || Ultrawide.on
    // The outline stays put while the tabs scroll inside it, clipped to the inner rounded edge, so labels scrolled
    // to the end never run over the outline.
    // Keeps the chosen tab in view: when it changes (shoulder buttons, triggers, swipes), the strip glides so the tab
    // sits near the middle.
    val bounds = remember(labels.size) { FloatArray(labels.size * 2) }
    var viewport by remember { mutableStateOf(0) }
    // Tabs folding in or out (Systems opening) move everything for about 300 ms, so it centres once right away and
    // again after they've settled, from wherever they ended up.
    val visibleKey = labels.indices.map { visible(it) }
    LaunchedEffect(selected, labels.size, visibleKey) {
        if (selected < 0) return@LaunchedEffect
        // Follows the tab every frame while the tabs are still folding in or out, easing toward the centre, so it
        // glides straight there (no wait for the tabs to settle first, then a second slow scroll).
        val start = androidx.compose.runtime.withFrameNanos { it }
        while (true) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            val x = bounds.getOrNull(selected * 2) ?: return@LaunchedEffect
            val w = bounds.getOrNull(selected * 2 + 1) ?: return@LaunchedEffect
            val elapsed = (now - start) / 1_000_000L
            if (viewport > 0 && w > 0f) {
                val target = (x - (viewport - w) / 2f).coerceIn(0f, scroll.maxValue.toFloat())
                val cur = scroll.value.toFloat()
                val diff = target - cur
                if (kotlin.math.abs(diff) >= 1f) scroll.scrollTo((cur + diff * 0.22f + kotlin.math.sign(diff)).toInt())
                // Done once the tabs have settled (they take about 300 ms) and the strip has arrived.
                if (elapsed > 350L && kotlin.math.abs(diff) < 1.5f) break
            }
            if (elapsed > 1500L) break
        }
    }
    // Controller: when the selection changes (triggers) while a tab holds the highlight, the highlight moves to the
    // newly selected tab too.
    val tabFocus = remember(labels.size) { List(labels.size) { FocusRequester() } }
    var railFocused by remember { mutableStateOf(false) }
    LaunchedEffect(selected) {
        if (railFocused && selected in tabFocus.indices) runCatching { tabFocus[selected].requestFocus() }
    }
    LaunchedEffect(focusSelected) {
        if (focusSelected > 0 && selected in tabFocus.indices) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { tabFocus[selected].requestFocus() }
        }
    }
    Box(modifier.clip(shape).background(ap.dockBg).border(1.dp, ap.outline, shape).padding(if (slim) 2.dp else 3.dp).onSizeChanged { viewport = it.width }.onFocusChanged { railFocused = it.hasFocus }) {
    Box(Modifier.clip(shape).horizontalScroll(scroll)) {
        // With the controller on the rail the fill moves exactly like the highlight outline, so the two stay together.
        SlidingTabRow(labels.size, selected, indicator, spacing = 0.dp, damping = if (railFocused) 0.78f else 0.88f, stiffness = if (railFocused) 900f else 480f, tabBounds = bounds, dividerBefore = dividerBefore, dividerColor = ap.muted.copy(alpha = 0.55f)) { i ->
            AnimatedVisibility(
                visible = visible(i),
                enter = androidx.compose.animation.expandHorizontally(tween(300)) + fadeIn(tween(220)),
                exit = androidx.compose.animation.shrinkHorizontally(tween(300)) + fadeOut(tween(160)),
            ) {
                val sel = i == selected
                var focused by remember { mutableStateOf(false) }
                Text(
                    labels[i],
                    modifier = Modifier
                        .padding(horizontal = 1.dp)
                        .focusRequester(tabFocus[i])
                        .onFocusChanged { focused = it.isFocused }
                        .focusBorder(focused, shape)
                        .clip(shape)
                        .clickable(interactionSource = quiet, indication = null) { onPick(i) }
                        .padding(horizontal = if (slim) 11.dp else 14.dp, vertical = if (small) 5.dp else if (slim) 4.dp else 8.dp),
                    fontSize = if (slim) 12.sp else 14.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    color = if (sel || ap.dark) Color.White else ap.text,
                    maxLines = 1,
                )
            }
        }
    }
    }
}

/** Font sizes that fit, per StatusPill label and slot (see StatusPill). */
private val PillSizes = java.util.concurrent.ConcurrentHashMap<String, Float>()

/** The Premium tag's amber-to-pink gradient. */
val PremiumBrush = Brush.horizontalGradient(listOf(Color(0xFFF59E0B), Color(0xFFFF2E9F)))

/** A switch whose "on" track is a gradient (the Premium amber/pink by default) with a sliding white knob. */
@Composable
fun GradientSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, brush: Brush = PremiumBrush) {
    val ap = LocalAp.current
    val knob by androidx.compose.animation.core.animateDpAsState(if (checked) 22.dp else 2.dp, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 500f), label = "knob")
    val shape = RoundedCornerShape(50)
    Box(
        modifier.size(width = 50.dp, height = 30.dp).clip(shape)
            .background(if (checked) brush else Brush.horizontalGradient(listOf(ap.tagBg, ap.tagBg)))
            .border(1.dp, if (checked) Color.Transparent else ap.outline, shape)
            .padFocus(shape).clickable { onChange(!checked) },
    ) {
        Box(Modifier.offset(x = knob, y = 3.dp).size(24.dp).clip(CircleShape).background(if (checked) Color.White else ap.muted))
    }
}

/**
 * Recent searches, kept per page on the device (the newest first, up to 8). Searches are remembered once the user stops
 * typing for a moment, presses Search, or leaves the field.
 */
object RecentSearches {
    private val lists = androidx.compose.runtime.mutableStateMapOf<String, List<String>>()
    private fun prefs(context: android.content.Context) = context.getSharedPreferences("recent_searches", android.content.Context.MODE_PRIVATE)

    fun get(context: android.content.Context, key: String): List<String> =
        lists.getOrPut(key) { prefs(context).getString(key, "").orEmpty().split('\n').filter { it.isNotBlank() } }

    fun add(context: android.content.Context, key: String, query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val next = (listOf(q) + get(context, key).filterNot { it.equals(q, ignoreCase = true) }).take(8)
        lists[key] = next
        prefs(context).edit().putString(key, next.joinToString("\n")).apply()
    }

    fun clear(context: android.content.Context, key: String) {
        lists[key] = emptyList()
        prefs(context).edit().remove(key).apply()
    }
}

/**
 * A small row of recent searches that slides open under a search bar while it's active. Tapping one runs it again.
 * Also remembers the current query once typing pauses.
 */
@Composable
fun RecentSearchStrip(key: String, visible: Boolean, query: String, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(query) {
        if (query.trim().length >= 2) { kotlinx.coroutines.delay(1500); RecentSearches.add(context, key, query) }
    }
    val items = RecentSearches.get(context, key).filterNot { it.equals(query.trim(), ignoreCase = true) }
    val ap = LocalAp.current
    AnimatedVisibility(
        visible = visible && items.isNotEmpty(),
        modifier = modifier,
        enter = androidx.compose.animation.expandVertically(tween(180)) + fadeIn(tween(150)),
        exit = androidx.compose.animation.shrinkVertically(tween(160)) + fadeOut(tween(120)),
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Recent", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ap.muted)
            items.forEach { q ->
                Text(
                    "↺  $q",
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(ap.tagBg).padFocus(RoundedCornerShape(50)).clickable { onPick(q) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 12.sp, maxLines = 1, color = ap.text,
                )
            }
            Text(
                "Clear",
                modifier = Modifier.clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable { RecentSearches.clear(context, key) }.padding(horizontal = 8.dp, vertical = 5.dp),
                fontSize = 11.sp, color = ap.muted,
            )
        }
    }
}
