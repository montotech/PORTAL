package games.androidports.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.androidports.app.ApkChooser
import games.androidports.app.formatBytes

/**
 * "Which version?" when an update's release has several APKs (e.g. US / EU / JP builds): one row per file, the
 * recommended one first with a green tag saying why, and files built for another CPU marked. Shows the first waiting
 * question; Update All can queue more.
 */
@Composable
fun ApkChoiceDialog() {
    val req = ApkChooser.queue.firstOrNull() ?: return
    val context = LocalContext.current
    val ap = LocalAp.current
    val first = remember(req) { FocusRequester() }
    val pad = LocalGamepadConnected.current
    val verb = if (req.update) "Update" else "Install"
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { ApkChooser.dismiss(req) },
        containerColor = ap.sheetBg,
        title = { Text("$verb ${req.game.name}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${req.release.tag} has more than one version. Pick the one you want.", color = Muted, fontSize = 13.sp)
                req.options.forEachIndexed { i, o ->
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.fillMaxWidth()
                            .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                            .clip(shape)
                            .background(if (o.recommended) Color(0x2216A34A) else TagBg)
                            .then(if (o.recommended) Modifier.border(1.dp, Color(0x8816A34A), shape) else Modifier)
                            .padFocus(shape)
                            .clickable { ApkChooser.pick(context, req, o.apk) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(o.apk.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val sub = listOfNotNull(
                                formatBytes(o.apk.bytes).takeIf { o.apk.bytes > 0 },
                                if (o.apk.zipped) "Zip (unzipped for you)" else null,
                                if (!o.fits) "Not built for this device" else null,
                            ).joinToString(" · ")
                            if (sub.isNotEmpty()) Text(sub, fontSize = 11.sp, color = if (!o.fits) Color(0xFFF87171) else Muted)
                            o.reason?.let {
                                Text(
                                    "Recommended · $it", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4ADE80),
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x2916A34A)).padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            verb, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50))
                                .background(Brush.linearGradient(listOf(Color(0xFF16A34A), Color(0xFF0EA5A4))))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            Text(
                "Not now", fontWeight = FontWeight.Bold, color = AccentSoft,
                modifier = Modifier.clip(RoundedCornerShape(50)).padFocus(RoundedCornerShape(50)).clickable { ApkChooser.dismiss(req) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        },
    )
    // With a controller, the highlight starts on the recommended file.
    if (pad) LaunchedEffect(req) { kotlinx.coroutines.delay(120); runCatching { first.requestFocus() } }
}
