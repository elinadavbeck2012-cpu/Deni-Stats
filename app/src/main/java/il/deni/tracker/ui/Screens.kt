package il.deni.tracker.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import il.deni.tracker.data.Cached
import il.deni.tracker.domain.*

private fun lastUpdated(ms: Long?) = ms?.let { "עודכן לאחרונה: ${Time.full(it)}" } ?: ""

@Composable
fun OfflineBanner(error: String?, updatedAt: Long?) {
    if (error == null) return
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(12.dp)) {
            Text("אין חיבור או שהמקור לא זמין – מוצגים נתונים שמורים", fontWeight = FontWeight.SemiBold)
            if (updatedAt != null) Text(lastUpdated(updatedAt), style = MaterialTheme.typography.labelMedium)
        }
    }
}

// ================================ Home ================================================================

@Composable
fun HomeScreen(vm: MainViewModel, onOpenNews: (String) -> Unit = {}, onOpenGameDay: (String) -> Unit = {}, onOpenUpdates: () -> Unit = {}, onOpenGame: (String) -> Unit) {
    val identity by vm.identity.collectAsState()
    val schedule by vm.schedule.collectAsState()
    val err by vm.offlineError.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val ctx = LocalContext.current
    val me = identity?.value
    val games = schedule?.value.orEmpty()
    val live = games.firstOrNull { it.status == GameStatus.LIVE }
    val next = live ?: games.firstOrNull { it.status == GameStatus.SCHEDULED }
    val last = games.lastOrNull { it.status == GameStatus.FINAL }

    val homeState = rememberLazyListState()
    LaunchedEffect(Unit) { vm.reselect.collect { if (it == "home") homeState.animateScrollToItem(0) } }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = homeState, contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("דני אבדיה 🇮🇱", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                    Text(greeting(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else TextButton(onClick = { vm.refreshAll() }) { Text("רענן") }
            }
            if (me != null) Text(TeamNames.he(me.team), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            OfflineBanner(err, schedule?.updatedAtMs)
            val upd by vm.update.collectAsState()
            val updCtx = androidx.compose.ui.platform.LocalContext.current
            // one tap: download, then the system installer opens by itself (first time it asks once to allow installs)
            when (val u = upd) {
                is MainViewModel.UpdateUi.Available -> Card(Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { vm.downloadUpdate(u.info) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("עדכון זמין: גרסה ${u.info.versionName} 🆕", fontWeight = FontWeight.Bold)
                        Text("לחץ כאן – ההורדה וההתקנה מתחילות מעצמן", style = MaterialTheme.typography.labelMedium)
                    }
                }
                is MainViewModel.UpdateUi.Downloading -> Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(if (u.progress > 0f) "מוריד עדכון… ${(u.progress * 100).toInt()}%" else "מוריד עדכון…", fontWeight = FontWeight.Bold)
                        if (u.progress > 0f) LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                }
                is MainViewModel.UpdateUi.Ready -> {
                    LaunchedEffect(u.file) { if (vm.updater.canInstall()) updCtx.startActivity(vm.updater.installIntent(u.file)) else updCtx.startActivity(vm.updater.permissionIntent()) }
                    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { if (vm.updater.canInstall()) updCtx.startActivity(vm.updater.installIntent(u.file)) else updCtx.startActivity(vm.updater.permissionIntent()) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("העדכון הורד ✅", fontWeight = FontWeight.Bold)
                            Text("לחץ כאן אם חלון ההתקנה לא נפתח", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                else -> {}
            }
            BatteryHint()
        }
        if (me == null) {
            item {
                Text(
                    if (err != null) "נדרש חיבור לאינטרנט בהפעלה הראשונה כדי לזהות את דני." else "טוען…",
                    modifier = Modifier.padding(vertical = 32.dp), style = MaterialTheme.typography.titleMedium,
                )
            }
            return@LazyColumn
        }
        if (next != null) item { NextGameCard(vm, next, me.team.code, onOpenGame, onOpenGameDay) }
        else item { Text("אין משחקים קרובים בלוח", Modifier.padding(vertical = 24.dp)) }
        if (last != null) {
            item { SectionTitle("הסטטיסטיקה מהמשחק האחרון") }
            item { LastGameCard(vm, last, me.team.code, onOpenGame) }
        }
        item { NewsHomeSection(vm, onOpenNews) }
        item {
            Text(lastUpdated(schedule?.updatedAtMs), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 16.dp))
            Text("מקור נתונים אחרון: ${vm.repo.lastSourceUsed}", style = MaterialTheme.typography.labelSmall)
        }
        item { NewsCheckCard(vm) }
    }
}

/** The button at the bottom of the home screen: checks for new Shams reports right now. */
@Composable
private fun NewsCheckCard(vm: MainViewModel) {
    val st by vm.newsCheck.collectAsState()
    Card(Modifier.fillMaxWidth().padding(top = 16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onClick = { vm.checkNews(manual = true) }, enabled = st !is MainViewModel.NewsCheckUi.Checking, modifier = Modifier.fillMaxWidth()) {
                if (st is MainViewModel.NewsCheckUi.Checking) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary); Spacer(Modifier.width(8.dp)); Text("בודק…") }
                else Text("🚨 בדוק דיווחים של שאמז עכשיו")
            }
            val msg = when (val x = st) {
                is MainViewModel.NewsCheckUi.Done -> "נבדק ב-${Time.hour(x.atMs)} · " + if (x.found == 0) "אין דיווחים חדשים" else "נמצאו ${x.found} דיווחים חדשים ⬆️"
                is MainViewModel.NewsCheckUi.Failed -> "הבדיקה נכשלה (אין חיבור?) · ${Time.hour(x.atMs)}"
                else -> "בודק אוטומטית בכל כניסה לאפליקציה"
            }
            Text(msg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun greeting(): String {
    val h = Time.israel(System.currentTimeMillis()).hour
    val hello = when (h) { in 5..11 -> "בוקר טוב"; in 12..17 -> "צהריים טובים"; in 18..21 -> "ערב טוב"; else -> "לילה טוב" }
    return "$hello 🏀 יאללה דני!"
}

/** Deni's full line from the most recent finished game; always on the home screen. */
@Composable
private fun LastGameCard(vm: MainViewModel, g: GameSummary, myCode: String, onOpen: (String) -> Unit) {
    val detail by remember(g.id) { vm.game(g.id) }.collectAsState(null)
    val me by vm.identity.collectAsState()
    var asked by remember(g.id) { mutableStateOf(false) }
    LaunchedEffect(g.id, detail == null) { if (detail == null && !asked) { asked = true; vm.refreshGame(g.id) } }
    val mine = g.side(myCode) ?: g.home
    val opp = g.opponentOf(mine.team.code) ?: g.away
    val win = (mine.score ?: 0) > (opp.score ?: 0)
    val line = detail?.value?.let { vm.repo.findDeni(it, me?.value) }
    Card(Modifier.fillMaxWidth().clickable { onOpen(g.id) }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${if (g.home.team.code == mine.team.code) "מול" else "אצל"} ${TeamNames.he(opp.team)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${Time.shortDay(g.startUtcMs)} · ${Time.hour(g.startUtcMs)}", style = MaterialTheme.typography.bodyMedium)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (win) "ניצחון 🔥" else "הפסד", color = if (win) WinGreen else LossRed, fontWeight = FontWeight.Bold)
                    Text("${mine.score}${MessageFormatter.RLM}-${MessageFormatter.RLM}${opp.score}", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            when {
                line != null && line.played -> DeniStatsCard(line)
                line != null -> Text("דני לא שיחק במשחק הזה", style = MaterialTheme.typography.titleMedium)
                else -> Text("טוען סטטיסטיקה…", style = MaterialTheme.typography.bodyMedium)
            }
            Text("לחיצה לפתיחת המשחק וההודעה לוואטסאפ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Per-game switch: a summary message at the end of every quarter. */
@Composable
fun QuarterSwitch(vm: MainViewModel, gameId: String) {
    var on by remember(gameId) { mutableStateOf(false) }
    LaunchedEffect(gameId) { on = vm.repo.quartersOn(gameId) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("סיכומי רבעים", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("בסוף כל רבע (עד סוף הרבע השלישי) תגיע הודעה כמו סיכום המשחק, עם העתק ושלח לערוץ", style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = on, onCheckedChange = { on = it; vm.setQuarters(gameId, it) })
    }
}

/** The quarter summaries already sent for this game, each ready to copy / send to the channel. */
@Composable
private fun QuarterMessages(vm: MainViewModel, gameId: String, period: Int, status: GameStatus) {
    var msgs by remember(gameId) { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    LaunchedEffect(gameId, period, status) { msgs = (1..3).mapNotNull { q -> vm.repo.text("qmsg:$gameId:$q")?.let { q to it } } }
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current
    msgs.forEach { (q, text) ->
        SectionTitle(MessageFormatter.quarterTitle(q))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Start)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { clipboard.setText(AnnotatedString(text)); Toast.makeText(ctx, "הועתק", Toast.LENGTH_SHORT).show() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("העתק")
                }
                OutlinedButton(onClick = { il.deni.tracker.track.WhatsAppShare.send(ctx, text) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("שלח לערוץ 💬") }
            }
        }
    }
}

@Composable
private fun NextGameCard(vm: MainViewModel, g: GameSummary, myCode: String, onOpen: (String) -> Unit, onGameDay: (String) -> Unit) {
    val opp = g.opponentOf(myCode) ?: g.away
    val home = g.home.team.code == myCode
    Card(Modifier.fillMaxWidth().clickable { onOpen(g.id) }) {
        Column(Modifier.padding(16.dp).fillMaxWidth()) {
            if (g.status == GameStatus.LIVE) LiveBadge()
            else Text("המשחק הבא 🏀", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text("מול ${TeamNames.he(opp.team)}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(if (home) "משחק בית" else "משחק חוץ", style = MaterialTheme.typography.bodyMedium)
            StageChip(g.stage, g.stageNote)
            Text("${Time.day(g.startUtcMs)} · ${Time.hour(g.startUtcMs)} (שעון ישראל)", style = MaterialTheme.typography.titleMedium)
            if (g.status == GameStatus.SCHEDULED) OutlinedButton(onClick = { onGameDay(g.id) }, modifier = Modifier.padding(top = 8.dp)) { Text("🏀 גיים דיי: תמונה והודעה") }
            if (g.status == GameStatus.SCHEDULED || g.status == GameStatus.LIVE) QuarterSwitch(vm, g.id)
            if (g.status == GameStatus.LIVE) {
                val mine = g.side(myCode)!!
                Spacer(Modifier.height(8.dp))
                Text(
                    "${TeamNames.he(mine.team)} ${mine.score ?: 0}${MessageFormatter.RLM}-${MessageFormatter.RLM}${opp.score ?: 0} ${TeamNames.he(opp.team)}",
                    fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
                )
                Text(statusLine(g), style = MaterialTheme.typography.titleMedium)
                val detail by remember(g.id) { vm.game(g.id) }.collectAsState(null)
                val d = detail?.value
                val me by vm.identity.collectAsState()
                val line = d?.let { vm.repo.findDeni(it, me?.value) }
                Spacer(Modifier.height(10.dp))
                OnCourtBanner(line, d?.onCourtMethod ?: OnCourtMethod.UNKNOWN)
                if (line != null && line.played) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${line.minutes} דק׳ · ${line.pts} נק׳ · ${line.reb} ריב׳ · ${line.ast} אס׳ · ${line.stl} חט׳ · ${line.blk} חס׳",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    )
                    Text("${line.fgm}/${line.fga} מהשדה · ${line.tpm}/${line.tpa} מהשלוש · ${line.ftm}/${line.fta} מהקו", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun BatteryHint() {
    val ctx = LocalContext.current
    val pm = ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
    var ignoring by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(ctx.packageName)) }
    if (ignoring) return
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp)) {
            Text("כדי שהמעקב יעבוד גם כשהמסך כבוי, מומלץ לבטל חיסכון בסוללה לאפליקציה.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                runCatching {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        .setData(android.net.Uri.parse("package:${ctx.packageName}")))
                }
                ignoring = pm.isIgnoringBatteryOptimizations(ctx.packageName)
            }) { Text("ביטול חיסכון בסוללה") }
        }
    }
}

// ================================ Game (live + finished) ====================================================

@Composable
fun GameScreen(vm: MainViewModel, gameId: String, onGameDay: (String) -> Unit = {}, onBack: () -> Unit) {
    val cached by remember(gameId) { vm.game(gameId) }.collectAsState(null)
    val schedule by vm.schedule.collectAsState()
    val identity by vm.identity.collectAsState()
    val err by vm.offlineError.collectAsState()
    val me = identity?.value
    LaunchedEffect(gameId) { vm.refreshGame(gameId) }

    val summary = cached?.value?.summary ?: schedule?.value?.firstOrNull { it.id == gameId }
    if (summary == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val detail = cached?.value
    val myCode = me?.team?.code?.takeIf { summary.involves(it) } ?: summary.home.team.code
    val deni = detail?.let { vm.repo.findDeni(it, me) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            TextButton(onClick = onBack) { Text("‹ חזרה") }
            OfflineBanner(err, cached?.updatedAtMs)
            Scoreboard(summary, myCode)
        }
        if (summary.status == GameStatus.LIVE) {
            item { Spacer(Modifier.height(12.dp)); OnCourtBanner(deni, detail?.onCourtMethod ?: OnCourtMethod.UNKNOWN) }
        }
        if (summary.status == GameStatus.SCHEDULED || summary.status == GameStatus.LIVE) item { QuarterSwitch(vm, summary.id) }
        if (summary.status != GameStatus.SCHEDULED) item(key = "quarter-messages") { QuarterMessages(vm, summary.id, summary.period, summary.status) }
        if (summary.status == GameStatus.SCHEDULED) {
            item { Button(onClick = { onGameDay(summary.id) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("🏀 גיים דיי: תמונה והודעה") } }
        }
        if (detail == null) {
            item { Text(if (summary.status == GameStatus.SCHEDULED) "המשחק עוד לא התחיל" else "טוען נתוני משחק…", Modifier.padding(vertical = 24.dp)) }
            return@LazyColumn
        }
        if (summary.status == GameStatus.SCHEDULED || summary.status == GameStatus.POSTPONED || summary.status == GameStatus.CANCELED) return@LazyColumn

        item {
            SectionTitle(if (summary.status == GameStatus.FINAL) "הסטטיסטיקה של דני" else "הסטטיסטיקה של דני עד כה")
            if (deni != null && deni.played) DeniStatsCard(deni)
            else Text(if (summary.status == GameStatus.FINAL) "דני לא שיחק" else "דני עוד לא שיחק", style = MaterialTheme.typography.titleMedium)
        }
        if (summary.status == GameStatus.FINAL) item { MessageCard(vm, detail) }

        val mineFirst = listOf(myCode, summary.opponentOf(myCode)?.team?.code ?: "")
        mineFirst.forEach { code ->
            val side = summary.side(code) ?: return@forEach
            item(key = "box-$code") {
                BoxScoreTable(
                    "${TeamNames.he(side.team)} · ${side.score ?: 0}", detail.playersOf(code),
                    highlight = { p -> deni != null && p.name == deni.name && p.teamCode == deni.teamCode },
                    showOnCourt = summary.status == GameStatus.LIVE,
                )
            }
        }
        item { Text(lastUpdated(cached?.updatedAtMs) + " · מקור: ${detail.source}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 12.dp)) }
    }
}

@Composable
private fun MessageCard(vm: MainViewModel, detail: GameDetail) {
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(detail) { message = vm.messageFor(detail) }
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current
    SectionTitle("ההודעה לוואטסאפ")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(message ?: "מכין הודעה…", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Start)
            Spacer(Modifier.height(12.dp))
            Button(
                enabled = message != null,
                onClick = {
                    clipboard.setText(AnnotatedString(message!!))
                    Toast.makeText(ctx, "הועתק", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("העתק")
            }
            OutlinedButton(
                enabled = message != null,
                onClick = { il.deni.tracker.track.WhatsAppShare.send(ctx, message!!) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("שלח לערוץ 💬") }
        }
    }
}

// ================================ Schedule ====================================================================

@Composable
fun ScheduleScreen(vm: MainViewModel, onOpenGameDay: (String) -> Unit = {}, onOpenGame: (String) -> Unit) {
    val schedule by vm.schedule.collectAsState()
    val identity by vm.identity.collectAsState()
    val career by vm.career.collectAsState()
    val err by vm.offlineError.collectAsState()
    val me = identity?.value
    val games = schedule?.value.orEmpty().filter { it.stage != Stage.PRESEASON }
    val byId = remember(career) { career.associateBy { it.eventId } }
    val seasonsLoaded = remember(career) { career.map { it.season }.toSet() }

    // flat list: month headers + games, so we can open the list at the current month
    val monthFmt = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale("he", "IL"))
    val entries: List<Any> = remember(games) {
        buildList {
            games.groupBy { Time.israel(it.startUtcMs).let { d -> d.year * 100 + d.monthValue } }.toSortedMap().forEach { (_, list) ->
                add(Time.israel(list.first().startUtcMs).format(monthFmt) to list.first().startUtcMs)
                addAll(list)
            }
        }
    }
    val listState = rememberLazyListState()
    var scrolled by remember { mutableStateOf(false) }
    suspend fun scrollToCurrentMonth() {
        if (entries.isEmpty()) return
        val nowKey = Time.israel(System.currentTimeMillis()).let { it.year * 100 + it.monthValue }
        val idx = entries.indexOfFirst { e -> e is Pair<*, *> && Time.israel(e.second as Long).let { it.year * 100 + it.monthValue } >= nowKey }
        listState.animateScrollToItem(if (idx >= 0) idx + 1 else entries.lastIndex.coerceAtLeast(0))
    }
    LaunchedEffect(Unit) { vm.reselect.collect { if (it == "schedule") scrollToCurrentMonth() } }
    LaunchedEffect(entries) {
        if (!scrolled && entries.isNotEmpty()) {
            // header of the current month (or the next month that has games); earlier months are above
            val nowKey = Time.israel(System.currentTimeMillis()).let { it.year * 100 + it.monthValue }
            val idx = entries.indexOfFirst { e ->
                e is Pair<*, *> && Time.israel(e.second as Long).let { it.year * 100 + it.monthValue } >= nowKey
            }
            listState.scrollToItem(if (idx >= 0) idx + 1 else entries.lastIndex.coerceAtLeast(0)) // +1: header row of the title block
            scrolled = true
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = listState, contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            Text("לוח משחקים", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            OfflineBanner(err, schedule?.updatedAtMs)
            Text(lastUpdated(schedule?.updatedAtMs), style = MaterialTheme.typography.labelSmall)
        }
        if (me == null || games.isEmpty()) { item { Text("אין נתונים עדיין", Modifier.padding(24.dp)) }; return@LazyColumn }
        items(entries, key = { if (it is GameSummary) it.id else "month-${(it as Pair<*, *>).second}" }) { e ->
            if (e is GameSummary) {
                val line = byId[e.id]
                val seasonKnown = Time.seasonOf(e.startUtcMs) in seasonsLoaded
                val deniText = when {
                    e.status != GameStatus.FINAL -> null
                    line != null -> "${line.pts} נק׳ · ${line.reb} ריב׳ · ${line.ast} אס׳"
                    seasonKnown -> "לא שיחק"
                    else -> null
                }
                GameRow(e, me.team.code, deniText, onGameDay = { onOpenGameDay(e.id) }, onClick = { onOpenGame(e.id) })
            } else {
                SectionTitle((e as Pair<*, *>).first as String)
            }
        }
    }
}

@Composable
fun GameRow(g: GameSummary, myCode: String, deniText: String?, onGameDay: (() -> Unit)? = null, onClick: () -> Unit) {
    val mine = g.side(myCode) ?: g.home
    val opp = g.opponentOf(mine.team.code) ?: g.away
    val home = g.home.team.code == mine.team.code
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${if (home) "מול" else "אצל"} ${TeamNames.he(opp.team)}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${Time.shortDay(g.startUtcMs)} · ${Time.hour(g.startUtcMs)}" +
                        if (g.status == GameStatus.SCHEDULED) " (שעון ישראל)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                StageChip(g.stage, g.stageNote)
                if (deniText != null) Text("דני: $deniText", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                if (onGameDay != null && g.status == GameStatus.SCHEDULED) TextButton(onClick = onGameDay, contentPadding = PaddingValues(0.dp)) { Text("🏀 גיים דיי (תמונה + הודעה)") }
            }
            when (g.status) {
                GameStatus.FINAL -> {
                    val win = (mine.score ?: 0) > (opp.score ?: 0)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (win) "ניצחון" else "הפסד", color = if (win) WinGreen else LossRed, fontWeight = FontWeight.Bold)
                        Text("${mine.score}${MessageFormatter.RLM}-${MessageFormatter.RLM}${opp.score}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                }
                GameStatus.LIVE -> Text("חי · ${mine.score ?: 0}${MessageFormatter.RLM}-${MessageFormatter.RLM}${opp.score ?: 0}", color = OnCourtGreen, fontWeight = FontWeight.Bold)
                GameStatus.POSTPONED -> Text("נדחה", color = LossRed, fontWeight = FontWeight.Bold)
                GameStatus.CANCELED -> Text("בוטל", color = LossRed, fontWeight = FontWeight.Bold)
                GameStatus.SCHEDULED -> {}
            }
        }
    }
}

// ================================ Averages ====================================================================

@Composable
fun AveragesScreen(vm: MainViewModel) {
    val cached by vm.averages.collectAsState()
    val err by vm.offlineError.collectAsState()
    val a = cached?.value
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            Text("ממוצעי העונה", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            OfflineBanner(err, cached?.updatedAtMs)
            if (a != null) Text("עונת ${a.season - 1}-${a.season.toString().takeLast(2)} · " + lastUpdated(cached?.updatedAtMs), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(12.dp))
        }
        if (a == null) { item { Text("אין נתונים עדיין") }; return@LazyColumn }
        fun v(k: String) = a.values[k] ?: "—"
        item {
            TileGrid(
                listOf(
                    Triple("משחקים (GP)", v("GP"), null), Triple("דקות (MPG)", v("MIN"), null), Triple("נקודות (PPG)", v("PTS"), null),
                    Triple("ריבאונדים (RPG)", v("REB"), null), Triple("אסיסטים (APG)", v("AST"), null), Triple("חטיפות (SPG)", v("STL"), null),
                    Triple("חסימות (BPG)", v("BLK"), null), Triple("איבודים (TOV)", v("TO"), null), Triple("FG%", v("FG%"), null),
                    Triple("3P%", v("3P%"), null), Triple("FT%", v("FT%"), null),
                )
            )
        }
    }
}

// ================================ Standings ===================================================================

@Composable
fun StandingsScreen(vm: MainViewModel) {
    val cached by vm.standings.collectAsState()
    val identity by vm.identity.collectAsState()
    val err by vm.offlineError.collectAsState()
    val all = cached?.value.orEmpty()
    val west = all.firstOrNull { it.conference.startsWith("West", true) }
    val east = all.firstOrNull { it.conference.startsWith("East", true) }
    val myCode = identity?.value?.team?.code
    val stState = rememberLazyListState()
    LaunchedEffect(Unit) { vm.reselect.collect { if (it == "standings") stState.animateScrollToItem(0) } }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = stState, contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            Text("טבלאות", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            OfflineBanner(err, cached?.updatedAtMs)
            Text(lastUpdated(cached?.updatedAtMs), style = MaterialTheme.typography.labelSmall)
        }
        if (west == null && east == null) { item { Text("אין נתונים עדיין") }; return@LazyColumn }
        listOf("טבלת המערב" to west, "טבלת המזרח" to east).forEach { (title, conf) ->
            if (conf == null) return@forEach
            item(key = "title-$title") { SectionTitle(title); StandingsHeader() }
            items(conf.rows, key = { "${title}-${it.team.code}" }) { r -> StandingRowView(r, r.team.code == myCode) }
        }
    }
}

@Composable
private fun StandingRowView(r: StandingRow, mine: Boolean) {
    Surface(color = if (mine) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent, shape = MaterialTheme.shapes.small) {
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val w = if (mine) FontWeight.Bold else FontWeight.Normal
            Text(r.seed.toString(), Modifier.width(28.dp), fontWeight = w)
            Text(TeamNames.he(r.team), Modifier.weight(1f), fontWeight = w)
            Text("${r.wins}-${r.losses}", Modifier.width(60.dp), textAlign = TextAlign.Center, fontWeight = w)
            Text(r.gamesBehind, Modifier.width(40.dp), textAlign = TextAlign.Center, fontWeight = w)
            Text(r.streak, Modifier.width(40.dp), textAlign = TextAlign.Center, fontWeight = w)
        }
    }
}

@Composable
private fun StandingsHeader() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
        val s = MaterialTheme.typography.labelMedium
        Text("#", Modifier.width(28.dp), style = s)
        Text("קבוצה", Modifier.weight(1f), style = s)
        Text("מאזן", Modifier.width(60.dp), style = s, textAlign = TextAlign.Center)
        Text("פער", Modifier.width(40.dp), style = s, textAlign = TextAlign.Center)
        Text("רצף", Modifier.width(40.dp), style = s, textAlign = TextAlign.Center)
    }
    HorizontalDivider()
}
