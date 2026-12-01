package il.deni.tracker.ui

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import il.deni.tracker.domain.*

/** Sample game for the live preview (same numbers as the example in the spec, with a season high on points). */
private val sampleLine = PlayerLine(
    espnId = "4683021", name = "Deni Avdija", teamCode = "POR", minutes = 37, pts = 26, reb = 7, ast = 7, stl = 2, blk = 1,
    fgm = 9, fga = 21, tpm = 0, tpa = 6, ftm = 8, fta = 9, tov = 5, plusMinus = 24,
)
private val sampleHighs = Highs(StatMaxes(43, 20, 14, 4, 4), StatMaxes(25, 9, 9, 3, 2), 19)

private fun preview(style: MessageStyle, played: Boolean = true) =
    MessageFormatter.format("פורטלנד", "גולדן סטייט", 116, 94, 12, 8, if (played) sampleLine else null, sampleHighs, style)

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val style by vm.style.collectAsState()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    fun update(s: MessageStyle) = vm.saveStyle(s)
    fun custom(f: (MessageStyle) -> MessageStyle) = update(f(style).copy(presetId = "custom"))
    var showDnp by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            Text("הגדרות ⚙️", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            SectionTitle("עיצוב ההודעה לוואטסאפ")
            Text("בחר עיצוב מוכן, או התאם בעצמך למטה. המספרים והכללים (הסתרת אפסים, צורת יחיד, מאזן, שיאים) נשארים תמיד אותו דבר.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MessageStyles.all.forEach { p ->
                    FilterChip(selected = style.presetId == p.id, onClick = { update(p.style) }, label = { Text(p.name) })
                }
                if (style.presetId == "custom") FilterChip(selected = true, onClick = {}, label = { Text("מותאם אישית") })
            }
            MessageStyles.byId(style.presetId)?.let { Text(it.description, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
        }
        item {
            SectionTitle("תצוגה מקדימה")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showDnp, onClick = { showDnp = false }, label = { Text("דני שיחק") })
                FilterChip(selected = showDnp, onClick = { showDnp = true }, label = { Text("דני לא שיחק") })
            }
            val text = preview(style, !showDnp)
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                    Text("(דוגמה בלבד)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(text)); Toast.makeText(ctx, "הועתק", Toast.LENGTH_SHORT).show() }, modifier = Modifier.padding(top = 8.dp)) { Text("העתק דוגמה") }
                }
            }
        }
        item {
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
            TextButton(onClick = { update(MessageStyle.CLASSIC) }) { Text("איפוס לעיצוב הקלאסי") }
        }
        item { NewsSettingsBlock(vm) }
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
private fun <T> ChoiceRow(title: String, options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onPick(o) }, label = { Text(label(o)) }) }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}
