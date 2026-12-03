package il.deni.tracker.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.filter

/**
 * A "roulette" picker: scroll the wheel, it snaps, and the item in the highlighted middle is the choice.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WheelPicker(items: List<String>, selectedIndex: Int, onSelected: (Int) -> Unit, modifier: Modifier = Modifier, width: Dp = 84.dp) {
    val itemH = 44.dp
    val itemPx = with(LocalDensity.current) { itemH.toPx() }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
    val fling = rememberSnapFlingBehavior(lazyListState = state)
    // the item whose centre is in the middle band right now (also while scrolling)
    val centered by remember { derivedStateOf { (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0).coerceIn(0, items.lastIndex) } }

    // report the choice when the wheel has stopped
    LaunchedEffect(state, items.size) {
        snapshotFlow { state.isScrollInProgress }.filter { !it }.collect { if (centered != selectedIndex) onSelected(centered) }
    }
    // a change from outside (a shortcut button, switching mode) moves the wheel
    LaunchedEffect(selectedIndex) {
        if (!state.isScrollInProgress && centered != selectedIndex) state.animateScrollToItem(selectedIndex.coerceIn(0, items.lastIndex))
    }

    Box(modifier.height(itemH * 5).width(width)) {
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(itemH).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)))
        LazyColumn(state = state, flingBehavior = fling, contentPadding = PaddingValues(vertical = itemH * 2), modifier = Modifier.fillMaxSize()) {
            items(items.size) { i ->
                val d = kotlin.math.abs(i - centered)
                Box(Modifier.height(itemH).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        items[i], fontSize = if (d == 0) 26.sp else 19.sp, fontWeight = if (d == 0) FontWeight.ExtraBold else FontWeight.Normal,
                        color = if (d == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.alpha(when (d) { 0 -> 1f; 1 -> 0.65f; else -> 0.35f }),
                    )
                }
            }
        }
    }
}
