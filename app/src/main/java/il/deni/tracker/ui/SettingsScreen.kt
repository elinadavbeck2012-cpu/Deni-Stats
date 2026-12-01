package il.deni.tracker.ui

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import il.deni.tracker.domain.*
import il.deni.tracker.news.*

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
@Composable
private fun PinnedPreviewScreen(
    title: String,
    onBack: () -> Unit,
    previewSwitcher: @Composable ColumnScope.() -> Unit = {},
    preview: @Composable ColumnScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ חזרה") }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(12.dp)) {
                Text("תצוגה מקדימה חיה", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                previewSwitcher()
                Column(Modifier.heightIn(max = 270.dp).verticalScroll(rememberScrollState())) { preview() }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 110.dp)) { controls() }
    }
}

// ================================ settings home ====================================================

@Composable
fun SettingsScreen(vm: MainViewModel, onOpen: (String) -> Unit) {
    val style by vm.style.collectAsState()
    val news by vm.newsSettings.collectAsState()
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            Text("הגדרות ⚙️", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            Text("בכל מסך יש תצוגה מקדימה שמתעדכנת מיד כשאתה משנה משהו.", style = MaterialTheme.typography.bodyMedium)
        }
        item {
            val styleName = MessageStyles.byId(style.presetId)?.name ?: "מותאם אישית"
            NavCard("עיצוב הודעת המשחק", "עכשיו: $styleName") { onOpen("settings/message") }
            NavCard("דיווחי שאמז צ'רניה", if (news.enabled) "פעיל · בדיקה כל ${news.intervalMin} דק׳" else "כבוי") { onOpen("settings/news") }
            NavCard("תבנית התמונה (באנר)", "\"${news.image.bannerText}\"") { onOpen("settings/image") }
        }
        item {
            SectionTitle("האפליקציה")
            Button(onClick = { vm.testNotification() }, modifier = Modifier.fillMaxWidth()) { Text("שלח התראת בדיקה 🔔") }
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
        preview = { Text(text, style = MaterialTheme.typography.bodyLarge) },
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
    "s1", 0, "Sources: Deni Avdija signs", "Deni Avdija has agreed to a four-year, \$156 million contract extension with the Portland Trail Blazers.",
    NewsKind.REPORT, "דני אבדיה חתם על חוזה של 156 מיליון דולר ל4 שנים עם הבלייזרס",
)
private val sampleTrade = NewsItem(
    "s2", 0, "Sources: Lakers acquire Doncic", "The Lakers and Mavericks have agreed to a trade that sends Luka Doncic to Los Angeles.",
    NewsKind.TRADE, "הלייקרס והמאבריקס הסכימו על טרייד: לוקה דונציץ עובר ללייקרס",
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
            if (!asNotification) Text(NewsMessage.format(item, s), style = MaterialTheme.typography.bodyLarge)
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
            Image(bitmap, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth)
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
