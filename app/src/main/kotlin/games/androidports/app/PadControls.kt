package games.androidports.app

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.input.key.Key

/** Every controller button the app can bind a shortcut to. Names follow the Xbox layout, which is what Android reports. */
enum class PadButton(val key: Key) {
    A(Key.ButtonA),
    B(Key.ButtonB),
    X(Key.ButtonX),
    Y(Key.ButtonY),
    L1(Key.ButtonL1),
    R1(Key.ButtonR1),
    L2(Key.ButtonL2),
    R2(Key.ButtonR2),
    Select(Key.ButtonSelect),
    Start(Key.ButtonStart),
    L3(Key.ButtonThumbLeft),
    R3(Key.ButtonThumbRight);

    val isFace: Boolean get() = this == A || this == B || this == X || this == Y
    /** Stick clicks: drawn as round buttons like the face buttons. */
    val isStick: Boolean get() = this == L3 || this == R3

    /** What this button is called on the chosen controller. */
    fun label(style: ControllerStyle): String = when (style) {
        ControllerStyle.Xbox -> when (this) {
            L1 -> "LB"; R1 -> "RB"; L2 -> "LT"; R2 -> "RT"; Select -> "Select"; Start -> "Start"; L3 -> "L3"; R3 -> "R3"
            else -> name
        }
        ControllerStyle.PlayStation -> when (this) {
            A -> "✕"; B -> "○"; X -> "□"; Y -> "△"; Select -> "Select"; Start -> "Start"
            else -> name
        }
        // Nintendo-style pads on Android report each face button by its printed letter (pressing A sends A), so the
        // letters match as they are; the shoulders are named L1/R1 and L2/R2 like the others; only Select/Start differ (− and +).
        ControllerStyle.Nintendo -> when (this) {
            A -> "A"; B -> "B"; X -> "X"; Y -> "Y"; L1 -> "L1"; R1 -> "R1"; L2 -> "L2"; R2 -> "R2"
            Select -> "−"; Start -> "+"; L3 -> "L3"; R3 -> "R3"
        }
    }
}

/** Things a controller button can do anywhere in the app. */
enum class PadAction(val title: String, val default: PadButton) {
    Confirm("Select", PadButton.A),
    Back("Back", PadButton.B),
    Save("Save For Later", PadButton.X),
    Search("Search", PadButton.Y),
    Refresh("Refresh page", PadButton.L3),
    Random("Random game", PadButton.R3),
    PrevTab("Previous tab", PadButton.L1),
    NextTab("Next tab", PadButton.R1),
    PrevSection("Previous section (All Games, Ready To Run…)", PadButton.L2),
    NextSection("Next section", PadButton.R2),
    OpenSettings("Open Settings", PadButton.Select),
    QuickMenu("Quick Menu", PadButton.Start),
}

/** Current action-to-button assignment: defaults plus whatever the user changed, shown in the chosen controller style. */
class PadMap(private val overrides: Map<String, String> = emptyMap(), val style: ControllerStyle = ControllerStyle.Xbox) {
    fun button(a: PadAction): PadButton =
        overrides[a.name]?.let { n -> PadButton.entries.firstOrNull { it.name == n } } ?: a.default

    /** What to print in on-screen hints, e.g. "X" or "□". */
    fun label(a: PadAction): String = button(a).label(style)

    /** False when the user cleared this action's button (Settings › Controller, Y in the remap window). */
    fun isBound(a: PadAction): Boolean = overrides[a.name] != UNBOUND

    fun actionFor(key: Key): PadAction? = PadAction.entries.firstOrNull { isBound(it) && button(it).key == key }

    /** Assigns [b] to [a]; an action that already had [b] gets [a]'s old button (or none), so no two actions share one. */
    fun assign(a: PadAction, b: PadButton): Map<String, String> {
        val oldName = if (isBound(a)) button(a).name else UNBOUND
        val result = PadAction.entries.associateWith { if (isBound(it)) button(it).name else UNBOUND }.toMutableMap()
        PadAction.entries.firstOrNull { it != a && result[it] == b.name }?.let { result[it] = oldName }
        result[a] = b.name
        return result.filter { (act, n) -> n != act.default.name }.mapKeys { it.key.name }
    }

    /** Leaves [a] with no button at all. */
    fun clear(a: PadAction): Map<String, String> =
        PadAction.entries.associateWith { if (isBound(it)) button(it).name else UNBOUND }.toMutableMap()
            .also { it[a] = UNBOUND }
            .filter { (act, n) -> n != act.default.name }.mapKeys { it.key.name }

    companion object { const val UNBOUND = "None" }
}

val LocalPadMap = compositionLocalOf { PadMap() }
