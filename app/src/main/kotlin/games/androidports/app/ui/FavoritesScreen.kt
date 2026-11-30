package games.androidports.app.ui

import androidx.compose.material.icons.filled.Favorite
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import games.androidports.app.UiState
import games.androidports.app.LocalPadMap
import games.androidports.app.PadAction
import games.androidports.app.ViewMode
import games.androidports.core.GameFilter
import games.androidports.core.GameSort
import games.androidports.core.filtered

/** "Saved for later" (the internal name is still Favorites). Opened from the heart in the top bar. */
@Composable
fun FavoritesScreen(
    state: UiState,
    gridState: LazyGridState,
    onOpen: (String) -> Unit,
    onFocusedGame: (String?) -> Unit,
    onToggleSaved: (String) -> Unit,
    modifier: Modifier = Modifier,
    onViewMode: (ViewMode) -> Unit = {},
) {
    val catalog = state.catalog ?: return
    val games = remember(catalog, state.favorites) {
        // Delisted games stay visible so people can see (and remove) them.
        catalog.games.filtered(GameFilter(includeDelisted = true, sort = GameSort.Name)).filter { it.id in state.favorites }
    }
    Column(modifier.fillMaxSize()) {
        // Small header: the title in the brand gradient, and how to save games.
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape).background(ButtonBrush),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Favorite, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(18.dp)) }
            Column(Modifier.weight(1f)) {
                GradientTitle("Saved", 20.sp)
                Text(
                    "Tap the heart on a game, or press ${LocalPadMap.current.label(PadAction.Save)} on a controller.",
                    color = Muted, fontSize = 12.sp,
                )
            }
            // Grid or rows, the same switch (and setting) as the Games page.
            ViewToggle(state.settings.gamesView, onViewMode, size = 40.dp)
        }
        if (games.isEmpty()) {
            Text("Nothing saved yet.", color = Muted, modifier = Modifier.padding(16.dp))
        }
        GameGrid(
            games, catalog, state.favorites, gridState, state.settings.gamesView == ViewMode.List,
            onOpen, onFocusedGame, onToggleSaved, Modifier.weight(1f),
            minCell = state.settings.gridSize.minCellDp.dp, bottomPadding = 16.dp,
        )
    }
}
