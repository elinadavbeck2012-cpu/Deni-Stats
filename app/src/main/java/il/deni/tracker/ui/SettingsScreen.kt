package il.deni.tracker.ui

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import il.deni.tracker.domain.*
import il.deni.tracker.gameday.*
import il.deni.tracker.news.*
import il.deni.tracker.trade.PlayerNames

/** Sample game for the live preview (same numbers as the example in the spec, with a season high on points). */
private val sampleLine = PlayerLine(
    espnId = "4683021", name = "Deni Avdija", teamCode = "POR", minutes = 37, pts = 26, reb = 7, ast = 7, stl = 2, blk = 1,
    fgm = 9, fga = 21, tpm = 0, tpa = 6, ftm = 8, fta = 9, tov = 5, plusMinus = 24,
)
private val sampleHighs = Highs(StatMaxes(43, 20, 14, 4, 4), StatMaxes(25, 9, 9, 3, 2), 19)

private fun preview(style: MessageStyle, played: Boolean = true) =
    MessageFormatter.format("פורטלנד", "גולדן סטייט", 116, 94, 12, 8, if (played) sampleLine else null, sampleHighs, style)

/**
 * Every settings screen has the same layout: the live preview is PINNED at the top and the
 * controls scroll underneath, so you always see what each change does.
 */
/** how tall the pinned preview may be: the whole preview is always visible, nothing to scroll */
internal val LocalPreviewMaxHeight = compositionLocalOf { 300.dp }

@Composable
private fun PinnedPreviewScreen(
    title: String,
    onBack: () -> Unit,
    previewSwitcher: @Composable ColumnScope.() -> Unit = {},
    preview: @Composable ColumnScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
) {
    val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
    val maxPreview = screenH * 0.40f
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ חזרה") }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("תצוגה מקדימה חיה", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                previewSwitcher()
                CompositionLocalProvider(LocalPreviewMaxHeight provides maxPreview) { preview() }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 110.dp)) { controls() }
    }
}

/** A whole image, scaled down to fit the preview area (no scrolling). */
@Composable
internal fun PreviewImage(bitmap: androidx.compose.ui.graphics.ImageBitmap) {
    Image(bitmap, null, Modifier.heightIn(max = LocalPreviewMaxHeight.current).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Fit)
}

/** A message preview: long messages use a smaller font so the whole text is visible. */
@Composable
internal fun PreviewText(text: String) {
    val lines = text.count { it == '\n' } + 1
    val size = when { lines > 13 -> 11.sp; lines > 9 -> 13.sp; else -> 15.sp }
    Text(text, fontSize = size, lineHeight = size * 1.25f, modifier = Modifier.fillMaxWidth())
}

// ================================ settings home ====================================================

@Composable
fun SettingsScreen(vm: MainViewModel, onOpen: (String) -> Unit) {
    val style by vm.style.collectAsState()
    val news by vm.newsSettings.collectAsState()
    val ctx = LocalContext.current
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { vm.reselect.collect { if (it == "settings") listState.animateScrollToItem(0) } }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = listState, contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            Text("הגדרות ⚙️", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            Text("בכל מסך יש תצוגה מקדימה שמתעדכנת מיד כשאתה משנה משהו.", style = MaterialTheme.typography.bodyMedium)
        }
        item {
            val styleName = MessageStyles.byId(style.presetId)?.name ?: "מותאם אישית"
            NavCard("עיצוב הודעת המשחק", "עכשיו: $styleName") { onOpen("settings/message") }
            NavCard("דיווחי שאמז צ'רניה", if (news.enabled) "פעיל · בדיקה כל ${news.intervalMin} דק׳" else "כבוי") { onOpen("settings/news") }
            val gd by vm.gameDay.collectAsState()
            NavCard("גיים דיי (הודעה + תמונה לפני משחק)", if (gd.enabled) "התראה ${GameDayTiming.label(gd)}" else "כבוי") { onOpen("settings/gameday") }
            val asv by vm.allStar.collectAsState()
            NavCard("הצבעה לאולסטאר ⭐", if (asv.enabled) "כל יום ${"%02d:%02d".format(asv.hour, asv.minute)} · שבת ${"%02d:%02d".format(asv.satHour, asv.satMinute)}" else "כבוי") { onOpen("settings/allstar") }
            val al by vm.alarm.collectAsState()
            NavCard("שעון מעורר – תחילת וסיום משחק ⏰", listOfNotNull("בתחילה".takeIf { al.onStart }, "בסיום".takeIf { al.onEnd }).joinToString(" + ").ifBlank { "כבוי" }) { onOpen("settings/alarm") }
            val upd by vm.update.collectAsState()
            NavCard("עדכוני האפליקציה והיסטוריית גרסאות",
                "גרסה ${vm.installedVersion}" + if (upd is MainViewModel.UpdateUi.Available) " · עדכון זמין 🆕" else "") { onOpen("settings/updates") }
            NavCard("תמונת טרייד (שני שחקנים ופס לבן)", tradePresetName(news.tradeImage)) { onOpen("settings/trade") }
            NavCard("מילון שמות שחקנים בעברית", "תיקון איות שנשמר לטרייד הבא") { onOpen("settings/names") }
            NavCard("תבנית התמונה (באנר)", "\"${news.image.bannerText}\"") { onOpen("settings/image") }
        }
        item {
            NavCard("בדיקת התראות 🔔", "שלח לעצמך התראה אמיתית מכל סוג, עם תוכן") { onOpen("settings/notifications") }
            SectionTitle("האפליקציה")
            OutlinedButton(onClick = { vm.refreshAll(); Toast.makeText(ctx, "מרענן נתונים…", Toast.LENGTH_SHORT).show() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("רענן נתונים עכשיו") }
            Text("מקור נתונים אחרון: ${vm.repo.lastSourceUsed}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
            Text("גרסה 1.0 · כל השעות לפי שעון ישראל", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NavCard(title: String, subtitle: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(top = 10.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineMedium)
        }
    }
}

// ================================ notification tests ====================================================

@Composable
fun NotificationTestScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun send(kind: String) = vm.testNotification(kind) { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
    val items = listOf(
        Triple("report", "🚨 דיווח של שאמז", "דיווח לדוגמה: דני אבדיה חתם על חוזה… לחיצה פותחת את מסך הדיווח."),
        Triple("trade", "🔁 טרייד", "טרייד לדוגמה (הלייקרס והמאבריקס)."),
        Triple("gameday", "🏀 גיים דיי", "לפי המשחק הבא בלוח. לחיצה פותחת את תמונת הגיים דיי."),
        Triple("start", "▶️ תחילת משחק", "\"המשחק התחיל: …\" לפי המשחק הבא."),
        Triple("end", "🏁 סוף משחק", "\"המשחק נגמר, ההודעה מוכנה\" לפי המשחק האחרון, עם כפתור שלח לערוץ."),
        Triple("update", "🆕 עדכון זמין", "התראה לדוגמה על גרסה חדשה."),
        Triple("plain", "🔔 התראה פשוטה", "לבדוק שהתראות בכלל מגיעות."),
    )
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            TextButton(onClick = onBack) { Text("‹ חזרה") }
            Text("בדיקת התראות", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Text("כל כפתור שולח התראה אמיתית עם תוכן, בדיוק כמו שתקבל. אפשר ללחוץ עליה ולראות לאן היא מובילה.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
        }
        items(items.size) { i ->
            val (kind, title, desc) = items[i]
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, fontWeight = FontWeight.Bold)
                        Text(desc, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = { send(kind) }) { Text("שלח") }
                }
            }
        }
    }
}

// ================================ message design ====================================================

@Composable
fun MessageSettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val style by vm.style.collectAsState()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showDnp by remember { mutableStateOf(false) }
    fun update(s: MessageStyle) = vm.saveStyle(s)
    fun custom(f: (MessageStyle) -> MessageStyle) = update(f(style).copy(presetId = "custom"))
    val text = preview(style, !showDnp)

    PinnedPreviewScreen(
        title = "עיצוב הודעת המשחק", onBack = onBack,
        previewSwitcher = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showDnp, onClick = { showDnp = false }, label = { Text("דני שיחק") })
                FilterChip(selected = showDnp, onClick = { showDnp = true }, label = { Text("דני לא שיחק") })
            }
        },
        preview = { PreviewText(text) },
    ) {
        Text("בחר עיצוב מוכן, או התאם בעצמך. המספרים והכללים (הסתרת אפסים, צורת יחיד, מאזן, שיאים) נשארים תמיד אותו דבר.", style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MessageStyles.all.forEach { p -> FilterChip(selected = style.presetId == p.id, onClick = { update(p.style) }, label = { Text(p.name) }) }
            if (style.presetId == "custom") FilterChip(selected = true, onClick = {}, label = { Text("מותאם אישית") })
        }
        MessageStyles.byId(style.presetId)?.let { Text(it.description, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }

        SectionTitle("התאמה אישית")
        ChoiceRow("סגנון השורות", Wrap.entries, style.lineWrap, { it.label }) { w -> custom { it.copy(lineWrap = w, linePrefix = if (w == Wrap.NONE && it.layout != Layout.LIST) "" else it.linePrefix) } }
        ChoiceRow("סגנון הכותרת", Wrap.entries, style.headerWrap, { it.label }) { w -> custom { it.copy(headerWrap = w) } }
        ChoiceRow("סמלים", IconMode.entries, style.icons, { it.label }) { m -> custom { it.copy(icons = m) } }
        ChoiceRow("פריסה", Layout.entries, style.layout, { it.label }) { l -> custom { it.copy(layout = l) } }
        SwitchRow("הצג מאזן קבוצה", style.showRecord) { v -> custom { it.copy(showRecord = v) } }
        SwitchRow("ציין דאבל דאבל / טריפל דאבל", style.showDoubles) { v -> custom { it.copy(showDoubles = v) } }
        SwitchRow("הצג שיאים (שיא קריירה / שיא עונתי)", style.showMarks) { v -> custom { it.copy(showMarks = v) } }
        OutlinedTextField(style.headerText, { v -> custom { it.copy(headerText = v) } }, label = { Text("טקסט הכותרת") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
        OutlinedTextField(style.dnpText, { v -> custom { it.copy(dnpText = v) } }, label = { Text("טקסט כשדני לא שיחק") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
        OutlinedTextField(style.frameTop, { v -> custom { it.copy(frameTop = v) } }, label = { Text("קישוט מעל הכותרת (אופציונלי)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
        OutlinedTextField(style.frameBottom, { v -> custom { it.copy(frameBottom = v) } }, label = { Text("קישוט בסוף ההודעה (אופציונלי)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(text)); Toast.makeText(ctx, "הועתק", Toast.LENGTH_SHORT).show() }, modifier = Modifier.padding(top = 8.dp)) { Text("העתק את הדוגמה") }
        TextButton(onClick = { update(MessageStyle.CLASSIC) }) { Text("איפוס לעיצוב הקלאסי") }
    }
}

// ================================ Shams reports ====================================================

private val sampleReport = NewsItem(
    "s1", 0, "Sources: Kings fire Doug Christie", "The Sacramento Kings have fired head coach Doug Christie after a disappointing 2-19 start to the season.",
    NewsKind.REPORT, "סקרמנטו קינגס פיטרו את המאמן הראשי שלהם - דאג קריסטי לאחר שהתחיל את העונה עם הקינגס על 2-19😬", teamCodes = listOf("SAC"),
)
private val sampleTrade = NewsItem(
    "s2", 0, "Sources: Lakers acquire Doncic", "The Lakers and Mavericks have agreed to a trade that sends Luka Doncic to Los Angeles.",
    NewsKind.TRADE, "הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'נטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני", teamCodes = listOf("PHX", "NOP"),
)

@Composable
fun NewsSettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val s by vm.newsSettings.collectAsState()
    var trade by remember { mutableStateOf(false) }
    var asNotification by remember { mutableStateOf(false) }
    val item = if (trade) sampleTrade else sampleReport
    PinnedPreviewScreen(
        title = "דיווחי שאמז צ'רניה", onBack = onBack,
        previewSwitcher = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !trade, onClick = { trade = false }, label = { Text("דיווח") })
                FilterChip(selected = trade, onClick = { trade = true }, label = { Text("טרייד") })
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = !asNotification, onClick = { asNotification = false }, label = { Text("ההודעה") })
                FilterChip(selected = asNotification, onClick = { asNotification = true }, label = { Text("ההתראה") })
            }
        },
        preview = {
            if (!asNotification) PreviewText(NewsMessage.format(item, s))
            else {
                // what the notification will look like
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("🔴 דני אבדיה · עכשיו", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (item.kind == NewsKind.TRADE) "טרייד בNBA 🚨" else "דיווח 🚨", fontWeight = FontWeight.Bold)
                        Text(NewsMessage.preview(item), style = MaterialTheme.typography.bodyMedium)
                        Text("שלח לערוץ", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            Text(
                (if (s.enabled) "פעיל" else "כבוי (לא יישלחו התראות)") + " · בדיקה כל ${s.intervalMin} דק׳ · " +
                    (if (s.onlyDeniAndTeam) "רק דיווחים על דני והקבוצה שלו" else "כל הדיווחים של שאמז"),
                style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp),
            )
            Text("(דוגמה בלבד)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        },
    ) { NewsControls(vm) }
}

// ================================ game day ====================================================

internal fun leadLabel(min: Int): String {
    val h = min / 60; val m = min % 60
    return when { h == 0 -> "$m דק׳"; m == 0 -> "$h שעות"; else -> "$h שעות ו-$m דק׳" }
}

private val bgColors = listOf(0xFF0B1220, 0xFF000000, 0xFF1A0F06, 0xFF0A0805, 0xFF1B2A41, 0xFF3A0F1A, 0xFFF3F5F9, 0xFFFFFFFF)
private val accentColors = listOf(0xFFD7263D, 0xFF00E5FF, 0xFFFF6B1A, 0xFFD4AF37, 0xFFFFC857, 0xFF3A86FF, 0xFF2EC4B6, 0xFFFF2D95, 0xFF8338EC, 0xFFFFFFFF)

@Composable
fun GameDaySettingsScreen(vm: MainViewModel, onBack: () -> Unit, onOpenImageSettings: () -> Unit) {
    val g by vm.gameDay.collectAsState()
    val news by vm.newsSettings.collectAsState()
    val schedule by vm.schedule.collectAsState()
    val identity by vm.identity.collectAsState()
    var showImage by remember { mutableStateOf(true) }
    val st = g.style
    fun style(f: (GameDayStyle) -> GameDayStyle) = vm.saveGameDay(g.copy(style = f(st)))
    // preview = the real next game (with its cached logos), or a sample
    val nextGame = schedule?.value?.firstOrNull { it.status == GameStatus.SCHEDULED }
    val bitmap = remember(g, news.image, nextGame?.id) { vm.gameDayImage.preview(g, news.image, nextGame, identity?.value?.team?.code).asImageBitmap() }
    val sampleGame = nextGame ?: remember {
        GameSummary("sample", Time.parseIso("2026-12-03T03:00Z"), GameStatus.SCHEDULED, home = Side(TeamRef("POR")), away = Side(TeamRef("GSW")))
    }
    PinnedPreviewScreen(
        title = "גיים דיי", onBack = onBack,
        previewSwitcher = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = showImage, onClick = { showImage = true }, label = { Text("התמונה") })
                FilterChip(selected = !showImage, onClick = { showImage = false }, label = { Text("ההודעה והתראה") })
            }
        },
        preview = {
            if (showImage) {
                PreviewImage(bitmap)
                Text("(הסמלים האמיתיים נטענים מ-ESPN כשיוצרים את התמונה בפועל)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            } else {
                val code = identity?.value?.team?.code ?: "POR"
                PreviewText(il.deni.tracker.gameday.GameDayMessage.format(sampleGame, code, g))
                Card(Modifier.padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("🔴 דני אבדיה · ${if (g.enabled) GameDayTiming.label(g) else "כבוי"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("יום משחק 🏀🇮🇱", fontWeight = FontWeight.Bold)
                        Text(il.deni.tracker.gameday.GameDayMessage.notificationText(sampleGame, code))
                        Text("שלח לערוץ", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                Text("(דוגמה בלבד)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        },
    ) {
        SectionTitle("תבנית")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameDayTemplates.all.forEach { t ->
                FilterChip(selected = st.templateId == t.id, onClick = { vm.saveGameDay(g.copy(style = t.defaults.copy(canvas = st.canvas, label = st.label, nameLang = st.nameLang))) }, label = { Text(t.name) })
            }
        }
        GameDayTemplates.all.firstOrNull { it.id == st.templateId }?.let { Text(it.description, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
        ChoiceRow("גודל התמונה", CanvasSize.entries, st.canvas, { it.label }) { c -> style { it.copy(canvas = c) } }

        SectionTitle("צבעים")
        SwitchRow("צבעי הקבוצות (במקום צבעים אישיים)", st.useTeamColors) { v -> style { it.copy(useTeamColors = v) } }
        if (!st.useTeamColors) {
            ColorRow("צבע ראשי (דגש)", accentColors, st.accent) { c -> style { it.copy(accent = c) } }
            ColorRow("צבע משני", accentColors, st.accent2) { c -> style { it.copy(accent2 = c) } }
        }
        ColorRow("רקע", bgColors, st.background) { c -> style { it.copy(background = c, text = if (il.deni.tracker.gameday.Col.lum(c) > 0.5) 0xFF0B1220 else 0xFFFFFFFF) } }
        ColorRow("צבע הטקסט", textColors, st.text) { c -> style { it.copy(text = c) } }

        SectionTitle("מה להציג")
        SwitchRow("תאריך", st.showDate) { v -> style { it.copy(showDate = v) } }
        SwitchRow("אולם / שלב (גביע, פלייאוף)", st.showVenue) { v -> style { it.copy(showVenue = v, showStage = v) } }
        SwitchRow("מאזן הקבוצות", st.showRecords) { v -> style { it.copy(showRecords = v) } }
        SwitchRow("הבאנר DENI AVDIJA|EB", st.showBanner) { v -> style { it.copy(showBanner = v) } }
        ChoiceRow("שמות הקבוצות", NameLang.entries, st.nameLang, { it.label }) { n -> style { it.copy(nameLang = n) } }
        ChoiceRow("גופן", FontChoice.entries, st.font, { it.label }) { f -> style { it.copy(font = f) } }
        OutlinedTextField(st.label, { v -> style { it.copy(label = v) } }, label = { Text("הכיתוב בתמונה") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
        OutlinedTextField(st.vsText, { v -> style { it.copy(vsText = v) } }, label = { Text("הטקסט שבין הקבוצות") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
        OutlinedButton(onClick = onOpenImageSettings, modifier = Modifier.padding(top = 8.dp)) { Text("צבע וגודל הבאנר: תבנית התמונה ›") }
        TextButton(onClick = { GameDayTemplates.byId(st.templateId).let { t -> style { t.defaults.copy(canvas = it.canvas) } } }) { Text("איפוס התבנית הנוכחית") }

        SectionTitle("התראה והודעה")
        SwitchRow("התראת גיים דיי לפני כל משחק", g.enabled) { v -> vm.saveGameDay(g.copy(enabled = v)) }
        ChoiceRow("מתי תגיע ההתראה", GameDayTimingMode.entries, g.timing, { it.label }) { m -> vm.saveGameDay(g.copy(timing = m)) }
        GameDayTimingPicker(g, nextGame) { vm.saveGameDay(it) }
        OutlinedTextField(g.messageHeader, { v -> vm.saveGameDay(g.copy(messageHeader = v)) }, label = { Text("כותרת ההודעה (בין כוכביות)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
    }
}

// ================================ trade graphic + player names ==========================================

private fun tradePresetName(t: TradeStyle) = TradeTemplates.presets.firstOrNull { it.id == t.templateId }?.name ?: "מותאם אישית"
private val stripColors = listOf(0xFFFFFFFF, 0xFFFDB927, 0xFFD7263D, 0xFF000000, 0xFF3A86FF, 0xFF2EC4B6)

@Composable
fun TradeSettingsScreen(vm: MainViewModel, onBack: () -> Unit, onOpenImageSettings: () -> Unit) {
    val n by vm.newsSettings.collectAsState()
    val st = n.tradeImage
    fun style(f: (TradeStyle) -> TradeStyle) = vm.saveNewsSettings(n.copy(tradeImage = f(st)))
    val bitmap = remember(st, n.image) { vm.newsImage.trades.preview(st, n.image).asImageBitmap() }
    PinnedPreviewScreen(
        title = "תמונת טרייד", onBack = onBack,
        preview = {
            PreviewImage(bitmap)
            Text("(דוגמה: בטרייד אמיתי יופיעו התמונות והלוגואים של השחקנים והקבוצות)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        },
    ) {
        SectionTitle("עיצוב מוכן")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TradeTemplates.presets.forEach { p ->
                FilterChip(selected = st.templateId == p.id, onClick = { style { p.style.copy(canvas = it.canvas, label = it.label, font = it.font) } }, label = { Text(p.name) })
            }
        }
        ChoiceRow("גודל התמונה", CanvasSize.entries, st.canvas, { it.label }) { c -> style { it.copy(canvas = c) } }

        SectionTitle("הפס שבין השחקנים")
        Text("רוחב הפס: ${st.stripWidth}%", style = MaterialTheme.typography.labelLarge)
        Slider(st.stripWidth.toFloat(), { v -> style { it.copy(stripWidth = v.toInt()) } }, valueRange = 1f..12f)
        Text(if (st.angle == 0) "נטייה: ישר" else "נטייה: ${st.angle}°", style = MaterialTheme.typography.labelLarge)
        Slider(st.angle.toFloat(), { v -> style { it.copy(angle = v.toInt()) } }, valueRange = 0f..30f)
        ColorRow("צבע הפס", stripColors, st.stripColor) { c -> style { it.copy(stripColor = c) } }

        SectionTitle("צבעים")
        SwitchRow("צבעי הקבוצות ברקע", st.useTeamColors) { v -> style { it.copy(useTeamColors = v) } }
        if (!st.useTeamColors) ColorRow("רקע", bgColors, st.background) { c -> style { it.copy(background = c, text = if (Col.lum(c) > 0.5) 0xFF0B1220 else 0xFFFFFFFF) } }
        ColorRow("צבע התווית", accentColors, st.accent) { c -> style { it.copy(accent = c) } }
        ColorRow("צבע הטקסט", textColors, st.text) { c -> style { it.copy(text = c) } }

        SectionTitle("מה להציג")
        SwitchRow("שמות השחקנים", st.showNames) { v -> style { it.copy(showNames = v) } }
        SwitchRow("לוגו ושם הקבוצה", st.showLogos) { v -> style { it.copy(showLogos = v) } }
        SwitchRow("חצים (החלפה)", st.showArrows) { v -> style { it.copy(showArrows = v) } }
        ChoiceRow("גופן", FontChoice.entries, st.font, { it.label }) { f -> style { it.copy(font = f) } }
        OutlinedTextField(st.label, { v -> style { it.copy(label = v) } }, label = { Text("הכיתוב בתמונה") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
        OutlinedButton(onClick = onOpenImageSettings, modifier = Modifier.padding(top = 8.dp)) { Text("הבאנר וסימן המים: תבנית התמונה ›") }
        TextButton(onClick = { style { TradeTemplates.byId(it.templateId).style.copy(canvas = it.canvas) } }) { Text("איפוס העיצוב הנוכחי") }
    }
}

@Composable
fun PlayerNamesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val names by vm.playerNames.collectAsState()
    var en by remember { mutableStateOf("") }
    var he by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            TextButton(onClick = onBack) { Text("‹ חזרה") }
            Text("מילון שמות שחקנים", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Text("בהודעות טרייד שמות השחקנים נכתבים בעברית. יש מילון מובנה של ${PlayerNames.builtIn.size} שחקנים. שחקן שלא במילון מופיע באנגלית (או בתעתיק אוטומטי), ואפשר לתקן אותו כאן או ישירות במסך הדיווח. מה שתכתוב נשמר לתמיד ומנצח את המילון המובנה.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
            OutlinedTextField(en, { en = it }, label = { Text("השם באנגלית (למשל Jalen Green)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(he, { he = it }, label = { Text("השם בעברית") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true)
            Button(
                onClick = { if (en.isNotBlank() && he.isNotBlank()) { vm.savePlayerNames(names + (en.trim() to he.trim())); en = ""; he = "" } },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), enabled = en.isNotBlank() && he.isNotBlank(),
            ) { Text("הוסף / עדכן") }
            SectionTitle("התיקונים שלך (${names.size})")
            if (names.isEmpty()) Text("עוד אין תיקונים.", style = MaterialTheme.typography.bodyMedium)
        }
        items(names.entries.sortedBy { it.key }, key = { it.key }) { e ->
            Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(e.value, fontWeight = FontWeight.Bold); Text(e.key, style = MaterialTheme.typography.labelMedium) }
                    TextButton(onClick = { vm.savePlayerNames(names - e.key) }) { Text("מחק") }
                }
            }
        }
    }
}

/** Roulette wheels: hours + minutes BEFORE the game, or a fixed clock time (Israel time). */
@Composable
private fun GameDayTimingPicker(g: GameDaySettings, nextGame: GameSummary?, onChange: (GameDaySettings) -> Unit) {
    val before = g.timing == GameDayTimingMode.BEFORE
    val hours = remember(before) { (0..(if (before) 24 else 23)).map { if (before) "$it" else "%02d".format(it) } }
    val minutes = remember { (0..55 step 5).map { "%02d".format(it) } }
    val h = if (before) g.leadMinutes / 60 else g.clockHour
    val m = if (before) g.leadMinutes % 60 else g.clockMinute
    fun set(nh: Int, nm: Int) = onChange(
        if (before) g.copy(leadMinutes = (nh * 60 + nm).coerceAtLeast(5)) else g.copy(clockHour = nh, clockMinute = nm)
    )
    Text(if (before) "כמה שעות ודקות לפני תחילת המשחק:" else "באיזו שעה (שעון ישראל) תגיע ההתראה:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
    // hours:minutes always read left to right
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        key(before) { // new wheels when the mode changes (different number of hours)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (before) "שעות" else "שעה", style = MaterialTheme.typography.labelMedium)
                WheelPicker(hours, h.coerceIn(0, hours.lastIndex), { set(it, m) })
            }
            Text(":", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 6.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("דקות", style = MaterialTheme.typography.labelMedium)
                WheelPicker(minutes, (m / 5).coerceIn(0, minutes.lastIndex), { set(h, it * 5) })
            }
        }
        }
    }
    if (before) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(365, 240, 180, 120, 60, 30).forEach { mins ->
                AssistChip(onClick = { onChange(g.copy(leadMinutes = mins)) }, label = { Text("%d:%02d".format(mins / 60, mins % 60)) })
            }
        }
    }
    Text("ההתראה תגיע: ${GameDayTiming.label(g)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
    nextGame?.let {
        val fire = GameDayTiming.fireTime(it.startUtcMs, g)
        Text("למשחק הבא (${Time.shortDay(it.startUtcMs)} ${Time.hour(it.startUtcMs)}): ${Time.shortDay(fire)} ב-${Time.hour(fire)}", style = MaterialTheme.typography.bodyMedium)
    }
    if (!before) Text("בשעה הזו, בפעם האחרונה שהיא מגיעה לפני המשחק. למשל משחק ב-05:00 עם 20:00 = 20:00 בערב שלפני.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ================================ image template ====================================================

@Composable
fun ImageSettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val s by vm.newsSettings.collectAsState()
    var graphic by remember { mutableStateOf(true) }
    val sample = remember { vm.newsImage.placeholder() }
    val sampleGraphic = remember { vm.newsImage.placeholderGraphic() }
    // photo picked from the gallery (ESPN graphic) goes through the cleanup; ESPN's own story photo does not
    val bitmap = remember(s.image, graphic) {
        vm.newsImage.compose(if (graphic) vm.newsImage.clean(sampleGraphic, s.image) else sample, s.image).asImageBitmap()
    }
    PinnedPreviewScreen(
        title = "תבנית התמונה", onBack = onBack,
        previewSwitcher = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = graphic, onClick = { graphic = true }, label = { Text("תמונה מהגלריה (גרפיקת ESPN)") })
                FilterChip(selected = !graphic, onClick = { graphic = false }, label = { Text("תמונת כתבה רגילה") })
            }
        },
        preview = {
            PreviewImage(bitmap)
            Text("(דוגמה בלבד. הניקוי חל רק על תמונה שבוחרים מהגלריה)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        },
    ) { ImageControls(vm) }
}

@Composable
internal fun <T> ChoiceRow(title: String, options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onPick(o) }, label = { Text(label(o)) }) }
    }
}

@Composable
internal fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}


@Composable
fun AlarmSettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val a by vm.alarm.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        TextButton(onClick = onBack) { Text("→ חזרה") }
        Text("שעון מעורר ⏰", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text("מצלצל כמו שעון מעורר (גם כשהמסך נעול ובעוצמת ״שעון מעורר״) עד שתלחץ ״עצור״. שתי ההתראות עצמאיות – אפשר להדליק רק אחת.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
        AlarmRow("כשהמשחק של דני מתחיל", a.onStart, { vm.saveAlarm(a.copy(onStart = it)) }) { vm.testAlarm(il.deni.tracker.alarm.AlarmKind.START) }
        AlarmRow("כשהמשחק של דני נגמר", a.onEnd, { vm.saveAlarm(a.copy(onEnd = it)) }) { vm.testAlarm(il.deni.tracker.alarm.AlarmKind.END) }
        Text("הצלצול מופעל ממעקב המשחק שרץ ברקע, לכן עדיף להשאיר את ההתראות והרשאת ״שעון מעורר והתראות מלאות״ מופעלות לאפליקציה. אם הטלפון על שקט – צלצול ״שעון מעורר״ עדיין יישמע לפי עוצמת השעון.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun AlarmRow(label: String, on: Boolean, set: (Boolean) -> Unit, test: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f), fontWeight = FontWeight.Bold); Switch(on, set) }
            OutlinedButton(onClick = test, modifier = Modifier.padding(top = 6.dp)) { Text("נסה עכשיו 🔔") }
        }
    }
}


@Composable
fun AllStarSettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val a by vm.allStar.collectAsState()
    val ctx = LocalContext.current
    val hours = remember { (0..23).map { "%02d".format(it) } }
    val minutes = remember { (0..55 step 5).map { "%02d".format(it) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        TextButton(onClick = onBack) { Text("→ חזרה") }
        Text("הצבעה לדני לאולסטאר ⭐", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("התראה יומית עם הודעה מוכנה לשיתוף", Modifier.weight(1f)); Switch(a.enabled, { vm.saveAllStar(a.copy(enabled = it)) })
        }
        Text("הצבעה פתוחה מ-${a.startDate} עד ${a.endDate}. אחרי התאריך האחרון ההתראה נעצרת לבד.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SectionTitle("ימים א׳–ו׳")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            WheelPicker(minutes, (a.minute / 5).coerceIn(0, minutes.lastIndex), { vm.saveAllStar(a.copy(minute = it * 5)) })
            Text(":", style = MaterialTheme.typography.headlineMedium)
            WheelPicker(hours, a.hour.coerceIn(0, 23), { vm.saveAllStar(a.copy(hour = it)) })
        }
        SectionTitle("שבת")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            WheelPicker(minutes, (a.satMinute / 5).coerceIn(0, minutes.lastIndex), { vm.saveAllStar(a.copy(satMinute = it * 5)) })
            Text(":", style = MaterialTheme.typography.headlineMedium)
            WheelPicker(hours, a.satHour.coerceIn(0, 23), { vm.saveAllStar(a.copy(satHour = it)) })
        }
        SectionTitle("ההודעה")
        OutlinedTextField(a.text, { vm.saveAllStar(a.copy(text = it)) }, label = { Text("יום רגיל") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(a.tripleText, { vm.saveAllStar(a.copy(tripleText = it)) }, label = { Text("יום הכפול 3") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(a.url, { vm.saveAllStar(a.copy(url = it.trim())) }, label = { Text("קישור להצבעה") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(a.tripleDays.joinToString(", "), { v -> vm.saveAllStar(a.copy(tripleDays = v.split(",", " ", "\n").map { it.trim() }.filter { it.isNotEmpty() })) },
            label = { Text("ימי הכפול 3 (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Text("ברירת מחדל: 22.12, 25.12, 29.12, 5.1, 12.1, 18.1 לפי ההודעה של ה-NBA.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SectionTitle("תצוגה מקדימה")
        listOf(false to "יום רגיל", true to "יום הכפול 3").forEach { (triple, label) ->
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(label, fontWeight = FontWeight.Bold)
                    Text(il.deni.tracker.allstar.AllStar.message(a, triple), modifier = Modifier.padding(top = 4.dp))
                    OutlinedButton(onClick = { vm.testAllStar(triple); Toast.makeText(ctx, "נשלחה התראת ניסיון", Toast.LENGTH_SHORT).show() }, modifier = Modifier.padding(top = 6.dp)) { Text("שלח לי התראת ניסיון") }
                }
            }
        }
    }
}
