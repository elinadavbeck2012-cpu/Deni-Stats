package il.deni.tracker.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import il.deni.tracker.domain.*

@Composable
fun SectionTitle(text: String) = Text(
    text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
)

fun pct(made: Int, att: Int) = if (att <= 0) "—" else MessageFormatter.percent(made, att) + "%"

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, sub: String? = null) {
    // whole numbers count up from 0 when the tile appears / changes
    val n = value.toIntOrNull()
    var target by remember { mutableIntStateOf(0) }
    LaunchedEffect(n) { if (n != null) target = n }
    val shown by animateIntAsState(target, tween(700, easing = FastOutSlowInEasing), label = "count")
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(10.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (n != null) shown.toString() else value, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium)
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Pulsing red "live" badge. */
@Composable
fun LiveBadge() {
    val t = rememberInfiniteTransition(label = "live")
    val a by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFD32F2F)).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).alpha(a).clip(CircleShape).background(Color.White))
        Spacer(Modifier.width(6.dp))
        Text("חי", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
    }
}

/** Score that rolls up when it changes. */
@Composable
fun AnimatedScore(score: Int, fontSize: androidx.compose.ui.unit.TextUnit = 44.sp) {
    AnimatedContent(
        targetState = score,
        transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
        label = "score",
    ) { v -> Text(v.toString(), fontSize = fontSize, fontWeight = FontWeight.ExtraBold) }
}

/** tiles = (label, value, sub) */
@Composable
fun TileGrid(tiles: List<Triple<String, String, String?>>, perRow: Int = 3) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (l, v, s) -> StatTile(l, v, Modifier.weight(1f), s) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Deni's full stat line: MIN PTS REB(OFF/DEF) AST STL BLK TO PF FG 3PT FT +/- */
@Composable
fun DeniStatsCard(p: PlayerLine) {
    val pm = p.plusMinus?.let { "\u200E" + if (it > 0) "+$it" else "$it" } ?: "—" // LRM: "-1" must not show as "1-"
    TileGrid(
        listOf(
            Triple("דקות", p.minutes.toString(), null),
            Triple("נקודות", p.pts.toString(), null),
            Triple("ריבאונדים", p.reb.toString(), "התקפה ${p.oreb} · הגנה ${p.dreb}"),
            Triple("אסיסטים", p.ast.toString(), null),
            Triple("חטיפות", p.stl.toString(), null),
            Triple("חסימות", p.blk.toString(), null),
            Triple("איבודים", p.tov.toString(), null),
            Triple("עבירות", p.pf.toString(), null),
            Triple("פלוס/מינוס", pm, null),
            Triple("מהשדה", "${p.fgm}/${p.fga}", pct(p.fgm, p.fga)),
            Triple("מהשלוש", "${p.tpm}/${p.tpa}", pct(p.tpm, p.tpa)),
            Triple("מהקו", "${p.ftm}/${p.fta}", pct(p.ftm, p.fta)),
        )
    )
}

@Composable
fun OnCourtBanner(p: PlayerLine?, method: OnCourtMethod) {
    val (text, target, emoji) = when {
        p == null || p.dnp -> Triple("לא במשחק", BenchGrey, "💤")
        p.ejected -> Triple("הורחק", EjectedRed, "🟥")
        p.onCourt == true -> Triple("על המגרש", OnCourtGreen, "🏀")
        p.onCourt == false -> Triple("על הספסל", BenchGrey, "🪑")
        else -> Triple("סטטוס לא ידוע", BenchGrey, "❔")
    }
    val color by animateColorAsState(target, tween(500), label = "banner")
    val pulse = rememberInfiniteTransition(label = "pulse")
    val scale by pulse.animateFloat(1f, if (p?.onCourt == true) 1.04f else 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "scale")
    Column(
        Modifier.fillMaxWidth().scale(scale).clip(RoundedCornerShape(16.dp)).background(color).padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("$emoji $text", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        val how = when (method) {
            OnCourtMethod.NBA_FLAG -> "מקור: דגל on-court של NBA.com"
            OnCourtMethod.ESPN_PBP_DERIVED -> "מקור: חישוב מהחלפות (play-by-play)"
            OnCourtMethod.UNKNOWN -> null
        }
        if (how != null) Text(how, color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun StageChip(stage: Stage, note: String?) {
    if (stage == Stage.REGULAR) return
    Text(
        Hebrew.stageLabel(stage, note), style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
}

fun statusLine(g: GameSummary): String = when (g.status) {
    GameStatus.SCHEDULED -> "${Time.day(g.startUtcMs)} · ${Time.hour(g.startUtcMs)} (שעון ישראל)"
    GameStatus.LIVE -> when {
        g.onBreak && g.period == 2 -> "מחצית"
        g.onBreak -> "סוף ${Hebrew.periodLabel(g.period)}"
        g.period <= 0 -> "המשחק מתחיל"
        else -> "${Hebrew.periodLabel(g.period)} · ${g.clock}"
    }
    GameStatus.FINAL -> if (g.period > 4) "הסתיים (אחרי ${Hebrew.periodLabel(g.period)})" else "הסתיים"
    GameStatus.POSTPONED -> "המשחק נדחה"
    GameStatus.CANCELED -> "המשחק בוטל"
}

/** Big scoreboard: his team always on the right (first in RTL), opponent on the left. */
@Composable
fun Scoreboard(g: GameSummary, myCode: String) {
    val mine = g.side(myCode) ?: g.home
    val opp = g.opponentOf(mine.team.code) ?: g.away
    val brush = Brush.horizontalGradient(listOf(Color(0xFF8E0B21), Color(0xFFC8102E), Color(0xFFE5483B)))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(brush)) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (g.status == GameStatus.LIVE) LiveBadge()
                    if (g.stage != Stage.REGULAR) Text(Hebrew.stageLabel(g.stage, g.stageNote), style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TeamScore(mine, Modifier.weight(1f), g.status != GameStatus.SCHEDULED)
                    Text(if (g.home.team.code == mine.team.code) "🏠" else "✈️", fontSize = 22.sp)
                    TeamScore(opp, Modifier.weight(1f), g.status != GameStatus.SCHEDULED)
                }
                Spacer(Modifier.height(6.dp))
                Text(statusLine(g), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                if (g.status != GameStatus.SCHEDULED) Text("${Time.day(g.startUtcMs)} · ${Time.hour(g.startUtcMs)}", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun TeamScore(s: Side, modifier: Modifier, showScore: Boolean) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(TeamNames.he(s.team), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (showScore) AnimatedScore(s.score ?: 0)
        s.record?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    }
}

// ---- box score ---------------------------------------------------------------------------------------

private val cols = listOf<Pair<String, (PlayerLine) -> String>>(
    "MIN" to { it.minutes.toString() }, "PTS" to { it.pts.toString() }, "REB" to { it.reb.toString() },
    "OFF" to { it.oreb.toString() }, "DEF" to { it.dreb.toString() }, "AST" to { it.ast.toString() },
    "STL" to { it.stl.toString() }, "BLK" to { it.blk.toString() }, "TO" to { it.tov.toString() },
    "PF" to { it.pf.toString() }, "FG" to { "${it.fgm}-${it.fga}" }, "3PT" to { "${it.tpm}-${it.tpa}" },
    "FT" to { "${it.ftm}-${it.fta}" }, "+/-" to { p -> p.plusMinus?.let { "\u200E" + if (it > 0) "+$it" else "$it" } ?: "" },
)

private val NAME_W: Dp = 128.dp
private val CELL_W: Dp = 46.dp

@Composable
fun BoxScoreTable(title: String, players: List<PlayerLine>, highlight: (PlayerLine) -> Boolean, showOnCourt: Boolean) {
    // most points first, least points last (ties: more minutes first)
    val played = players.filter { it.played }.sortedWith(compareByDescending<PlayerLine> { it.pts }.thenByDescending { it.minutes })
    val out = players.filter { !it.played }
    SectionTitle(title)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp)) {
            TableRow("שחקן", cols.map { it.first }, header = true)
            played.forEach { p ->
                TableRow(
                    (if (showOnCourt && p.onCourt == true) "● " else "") + p.name + (if (p.ejected) " (הורחק)" else ""),
                    cols.map { it.second(p) }, highlight = highlight(p),
                )
            }
        }
    }
    if (out.isNotEmpty()) {
        Text(
            "לא שיחקו: " + out.joinToString(", ") { it.name + (it.dnpReason?.takeIf { r -> r.isNotBlank() }?.let { r -> " ($r)" } ?: "") },
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun TableRow(name: String, cells: List<String>, header: Boolean = false, highlight: Boolean = false) {
    val weight = if (header || highlight) FontWeight.Bold else FontWeight.Normal
    val bg = if (highlight) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Row(Modifier.background(bg).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(NAME_W), fontWeight = weight, fontSize = 13.sp, maxLines = 1)
        cells.forEach { Text(it, Modifier.width(CELL_W), textAlign = TextAlign.Center, fontWeight = weight, fontSize = 13.sp, maxLines = 1) }
    }
}

@Composable
fun Dot(color: Color) = Box(Modifier.size(10.dp).clip(CircleShape).background(color))
