package il.deni.tracker.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import il.deni.tracker.domain.Time
import il.deni.tracker.news.*
import il.deni.tracker.track.WhatsAppShare
import kotlinx.coroutines.launch

private fun kindLabel(k: NewsKind) = if (k == NewsKind.TRADE) "טרייד 🚨" else "דיווח 🚨"

/** Latest Shams reports on the home screen. */
@Composable
fun NewsHomeSection(vm: MainViewModel, onOpen: (String) -> Unit) {
    val items = vm.news.collectAsState().value.filter { !it.id.startsWith("test-") }
    val settings by vm.newsSettings.collectAsState()
    SectionTitle("דיווחי שאמז 🚨")
    if (!settings.enabled) { Text("ההתראות על דיווחים כבויות (הגדרות)", style = MaterialTheme.typography.bodyMedium); return }
    if (items.isEmpty()) {
        Text("עוד לא התקבל דיווח. האפליקציה בודקת כל ${settings.intervalMin} דקות, ורק דיווחים שיתפרסמו מעכשיו יופיעו כאן.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    items.take(5).forEach { n ->
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onOpen(n.id) }) {
            Column(Modifier.padding(12.dp)) {
                Text("${kindLabel(n.kind)} · ${Time.shortDay(n.publishedMs)} ${Time.hour(n.publishedMs)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(NewsMessage.preview(n), maxLines = 3, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun NewsDetailScreen(vm: MainViewModel, id: String, onBack: () -> Unit) {
    val items by vm.news.collectAsState()
    val settings by vm.newsSettings.collectAsState()
    val item = items.firstOrNull { it.id == id }
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rev by remember { mutableIntStateOf(0) } // bumped when the user picks another photo
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && item != null) {
            val ok = vm.newsImage.setCustomImage(item.id, uri)
            Toast.makeText(ctx, if (ok) "התמונה הוחלפה" else "לא הצלחתי לטעון את התמונה", Toast.LENGTH_SHORT).show()
            rev++
        }
    }
    LaunchedEffect(item?.id, settings.image, settings.tradeImage, item?.trade, rev) {
        item?.let { bitmap = runCatching { BitmapFactory.decodeFile(vm.renderNewsImage(it).path) }.getOrNull() }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item { TextButton(onClick = onBack) { Text("‹ חזרה") } }
        if (item == null) { item { Text("הדיווח לא נמצא") }; return@LazyColumn }
        item {
            val auto = NewsMessage.formatAuto(item, settings)
            var draft by remember(item.id) { mutableStateOf(item.customMessage ?: auto) }
            LaunchedEffect(auto) { if (item.customMessage == null) draft = auto } // template / settings changed
            val text = draft
            Text("${kindLabel(item.kind)} · ${Time.day(item.publishedMs)} ${Time.hour(item.publishedMs)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.FillWidth) }
                ?: Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            SectionTitle("ההודעה (אפשר לערוך)")
            OutlinedTextField(
                value = draft,
                onValueChange = { v -> draft = v; vm.setCustomMessage(item.id, if (v == auto) null else v) },
                modifier = Modifier.fillMaxWidth(), minLines = 4,
            )
            if (item.customMessage != null) {
                TextButton(onClick = { draft = auto; vm.setCustomMessage(item.id, null) }) { Text("שחזר את הטקסט האוטומטי") }
            }
            if (item.hebrew == null) {
                Text("התרגום לא זמין (מודל התרגום לא הורד, או אין אינטרנט). מוצג הטקסט המקורי.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                OutlinedButton(onClick = { vm.retranslate(item.id) }) { Text("נסה לתרגם שוב") }
            }
            if (item.kind == NewsKind.TRADE) TradeControls(vm, item, onChanged = { rev++ })
            Spacer(Modifier.height(12.dp))
            Button(onClick = { clipboard.setText(AnnotatedString(text)); Toast.makeText(ctx, "הועתק", Toast.LENGTH_SHORT).show() }, Modifier.fillMaxWidth()) { Text("העתק") }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val f = vm.renderNewsImage(item)
                        WhatsAppShare.sendImage(ctx, vm.newsImage.uriFor(f), text) // image + text together
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("שלח לערוץ 💬 (תמונה + טקסט)") }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val ok = runCatching { vm.newsImage.saveToGallery(vm.renderNewsImage(item)) }.getOrDefault(false)
                        Toast.makeText(ctx, if (ok) "התמונה נשמרה בגלריה" else "השמירה נכשלה (נדרש אנדרואיד 10+)", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("שמור תמונה לגלריה 🖼️") }
            OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("בחר תמונה אחרת מהגלריה 📷") }
            if (vm.newsImage.customFile(item.id).exists()) {
                var clean by remember(item.id, rev) { mutableStateOf(vm.newsImage.cleanCustom(item.id)) }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("הסר את הפס האדום והלוגו של ESPN (חיתוך)", Modifier.weight(1f))
                    Switch(clean, { v -> clean = v; vm.newsImage.setCleanCustom(item.id, v); rev++ })
                }
                TextButton(onClick = { vm.newsImage.clearCustomImage(item.id); rev++ }) { Text("חזור לתמונה של ESPN") }
            }
            Text("מקור: ESPN · ${item.headline}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

internal val bannerColors = listOf(0xFFC8102E, 0xFF000000, 0xFF0B1F3A, 0xFF1D428A, 0xFF1B8A3E, 0xFF552583, 0xFFF58426, 0xFFFDB927)
internal val textColors = listOf(0xFFFFFFFF, 0xFF000000, 0xFFFDB927)

@Composable
internal fun ColorRow(title: String, colors: List<Long>, selected: Long, onPick: (Long) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.forEach { c ->
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Color(c.toInt()))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

/** Controls for the Shams-report settings screen (the preview is pinned above them). */
@Composable
fun NewsControls(vm: MainViewModel) {
    val s by vm.newsSettings.collectAsState()
    val modelReady by vm.modelReady.collectAsState()
    val busy by vm.modelBusy.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.checkModel() }
    fun upd(f: (NewsSettings) -> NewsSettings) = vm.saveNewsSettings(f(s))
    var editTrade by remember { mutableStateOf(false) }

    Text("מקור: ESPN (דיווחים של שאמז שמתפרסמים שם). תרגום לעברית במכשיר.", style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("התראה על כל דיווח", Modifier.weight(1f)); Switch(s.enabled, { v -> upd { it.copy(enabled = v) } })
    }
    Text("תדירות בדיקה", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(3, 5, 10, 15).forEach { m -> FilterChip(selected = s.intervalMin == m, onClick = { upd { it.copy(intervalMin = m) } }, label = { Text("כל $m דק׳") }) }
    }
    Text("כשהטלפון ישן זמן רב, אנדרואיד עלול למתוח את הבדיקה לכ-10-15 דקות.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("רק דיווחים על דני או על הקבוצה שלו", Modifier.weight(1f)); Switch(s.onlyDeniAndTeam, { v -> upd { it.copy(onlyDeniAndTeam = v) } })
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("אימוג'י קטן בסוף דיווח קצר (😬 פיטורים, 🤕 פציעה, 💰 חוזה...)", Modifier.weight(1f)); Switch(s.reportEmoji, { v -> upd { it.copy(reportEmoji = v) } })
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("הוסף את הטקסט המקורי באנגלית מתחת", Modifier.weight(1f)); Switch(s.includeEnglish, { v -> upd { it.copy(includeEnglish = v) } })
    }
    OutlinedTextField(s.claudeKey, { v -> upd { it.copy(claudeKey = v.trim()) } }, label = { Text("מפתח Claude (אופציונלי) – ניסוח חכם בעברית") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
    Text("עם מפתח (console.anthropic.com) כל דיווח נכתב מחדש כמשפט הגיוני אחד במקום תרגום מילה במילה, ונבדק לפני שליחה. עלות: אגורות בודדות לדיווח. בלי מפתח – תרגום במכשיר, ואם הוא יוצא לא הגיוני יוצג המקור באנגלית.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(s.reportHeader, { v -> upd { it.copy(reportHeader = v) } }, label = { Text("כותרת דיווח (בין כוכביות)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
    OutlinedTextField(s.tradeHeader, { v -> upd { it.copy(tradeHeader = v) } }, label = { Text("כותרת טרייד") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)

    SectionTitle("מבנה ההודעה")
    Text("כתוב בדיוק איך ההודעה תיראה. אפשר לשלב את המשתנים (לחיצה מוסיפה אותם בסוף):", style = MaterialTheme.typography.labelMedium)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NewsMessage.placeholders.forEach { (ph, desc) ->
            AssistChip(onClick = { upd { if (editTrade) it.copy(tradeTemplate = it.tradeTemplate + ph) else it.copy(reportTemplate = it.reportTemplate + ph) } }, label = { Text("$ph $desc", fontSize = 11.sp) })
        }
    }
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !editTrade, onClick = { editTrade = false }, label = { Text("מבנה דיווח") })
        FilterChip(selected = editTrade, onClick = { editTrade = true }, label = { Text("מבנה טרייד") })
    }
    OutlinedTextField(
        if (editTrade) s.tradeTemplate else s.reportTemplate,
        { v -> upd { if (editTrade) it.copy(tradeTemplate = v) else it.copy(reportTemplate = v) } },
        label = { Text(if (editTrade) "איך הודעת הטרייד בנויה" else "איך הודעת הדיווח בנויה") },
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp), minLines = 3,
    )
    TextButton(onClick = { upd { if (editTrade) it.copy(tradeTemplate = NewsMessage.DEFAULT_TEMPLATE) else it.copy(reportTemplate = NewsMessage.DEFAULT_TEMPLATE) } }) { Text("איפוס המבנה") }
    Text("לכל דיווח אפשר גם לערוך את ההודעה ידנית (במסך הדיווח), ואז היא נשלחת בדיוק כפי שכתבת.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    Text(
        when (modelReady) { true -> "מודל התרגום מותקן ✅"; false -> "מודל התרגום עוד לא הורד (דורש אינטרנט, פעם אחת)"; null -> "בודק מודל תרגום…" },
        modifier = Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium,
    )
    if (modelReady != true) OutlinedButton(onClick = { vm.downloadModel() }, enabled = !busy) { Text(if (busy) "מוריד…" else "הורד מודל תרגום") }
    OutlinedButton(onClick = { vm.checkNowForNews(); Toast.makeText(ctx, "בודק דיווחים…", Toast.LENGTH_SHORT).show() }, modifier = Modifier.padding(top = 4.dp)) { Text("בדוק דיווחים עכשיו") }
}

/** Controls for the image-template settings screen (the preview is pinned above them). */
@Composable
fun ImageControls(vm: MainViewModel) {
    val s by vm.newsSettings.collectAsState()
    fun img(f: (ImageStyle) -> ImageStyle) = vm.saveNewsSettings(s.copy(image = f(s.image)))
    OutlinedTextField(s.image.bannerText, { v -> img { it.copy(bannerText = v) } }, label = { Text("הטקסט בבאנר") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
    Text("מיקום הבאנר", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BannerPosition.entries.forEach { p -> FilterChip(selected = s.image.position == p, onClick = { img { it.copy(position = p) } }, label = { Text(p.label) }) }
    }
    Text("גובה הבאנר: ${s.image.heightPct}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    Slider(s.image.heightPct.toFloat(), { v -> img { it.copy(heightPct = v.toInt()) } }, valueRange = 8f..26f)
    ColorRow("צבע הבאנר", bannerColors, s.image.bannerColor) { c -> img { it.copy(bannerColor = c) } }
    ColorRow("צבע הטקסט", textColors, s.image.textColor) { c -> img { it.copy(textColor = c) } }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("הצללה כהה מאחורי הבאנר", Modifier.weight(1f)); Switch(s.image.darkGradient, { v -> img { it.copy(darkGradient = v) } })
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("פס לבן דק", Modifier.weight(1f)); Switch(s.image.accentStripe, { v -> img { it.copy(accentStripe = v) } })
    }
    SectionTitle("סימן מים")
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("סימן מים בתוך התמונה (הטקסט שבבאנר, בחזרה על כל התמונה)", Modifier.weight(1f)); Switch(s.image.watermark, { v -> img { it.copy(watermark = v) } })
    }
    if (s.image.watermark) {
        Text("עוצמה: ${s.image.watermarkOpacity}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        Slider(s.image.watermarkOpacity.toFloat(), { v -> img { it.copy(watermarkOpacity = v.toInt()) } }, valueRange = 3f..30f)
    }
    SectionTitle("ניקוי גרפיקה של ESPN (לתמונות שבוחרים מהגלריה)")
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("חתוך את הפס האדום", Modifier.weight(1f)); Switch(s.image.cleanEnabled, { v -> img { it.copy(cleanEnabled = v) } })
    }
    if (s.image.cleanEnabled) {
        Text("חיתוך מלמטה: ${s.image.cropBottomPct}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        Slider(s.image.cropBottomPct.toFloat(), { v -> img { it.copy(cropBottomPct = v.toInt()) } }, valueRange = 0f..40f)
        Text("חיתוך מלמעלה: ${s.image.cropTopPct}%", style = MaterialTheme.typography.labelLarge)
        Slider(s.image.cropTopPct.toFloat(), { v -> img { it.copy(cropTopPct = v.toInt()) } }, valueRange = 0f..20f)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("הסתר את הלוגו של ESPN (פינה ימנית עליונה)", Modifier.weight(1f)); Switch(s.image.hideLogo, { v -> img { it.copy(hideLogo = v) } })
        }
    }
    TextButton(onClick = { img { ImageStyle() } }) { Text("איפוס התבנית") }
}


/** Trade-only controls: fix Hebrew player names (remembered for next time) and pick the two players' photos. */
@Composable
private fun TradeControls(vm: MainViewModel, item: NewsItem, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val overrides by vm.playerNames.collectAsState()
    val trade = item.trade
    if (trade == null) {
        Text("לא הצלחתי לפרק את הטרייד הזה לקבוצות ושחקנים, לכן מוצג תרגום אוטומטי ואין תמונת שני שחקנים. אפשר לערוך את ההודעה ידנית למעלה.",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        return
    }
    SectionTitle("שמות השחקנים בעברית")
    val names = trade.allPlayers()
    val drafts = remember(item.id) { mutableStateMapOf<String, String>() }
    names.forEach { en ->
        val current = il.deni.tracker.trade.PlayerNames.lookup(en, overrides) ?: en
        OutlinedTextField(
            value = drafts[en] ?: current, onValueChange = { drafts[en] = it },
            label = { Text(en) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
    OutlinedButton(
        onClick = {
            val changed = names.filter { drafts[it] != null && drafts[it]!!.isNotBlank() }.associateWith { drafts[it]!!.trim() }
            vm.savePlayerNames(overrides + changed)
            vm.rebuildTradeAfterNames(item.id)
            Toast.makeText(ctx, "נשמר בזיכרון, והטקסט נבנה מחדש", Toast.LENGTH_SHORT).show()
        },
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    ) { Text("שמור שמות ובנה מחדש את ההודעה") }
    Text("שמות שתתקן נשמרים, ובטרייד הבא הם יהיו נכונים מראש (אפשר לראות הכול בהגדרות ← מילון שמות).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    SectionTitle("תמונות השחקנים")
    val rightPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { Toast.makeText(ctx, if (vm.newsImage.trades.setCustom(item.id, true, uri)) "התמונה הוחלפה" else "לא הצלחתי לטעון", Toast.LENGTH_SHORT).show(); onChanged() }
    }
    val leftPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { Toast.makeText(ctx, if (vm.newsImage.trades.setCustom(item.id, false, uri)) "התמונה הוחלפה" else "לא הצלחתי לטעון", Toast.LENGTH_SHORT).show(); onChanged() }
    }
    val (rightName, leftName) = vm.newsImage.trades.keyPlayers(trade)
    Text("הימני: ${rightName ?: "—"} · השמאלי: ${leftName ?: "—"}", style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        OutlinedButton(onClick = { rightPicker.launch("image/*") }, modifier = Modifier.weight(1f)) { Text("תמונה לימני 📷") }
        OutlinedButton(onClick = { leftPicker.launch("image/*") }, modifier = Modifier.weight(1f)) { Text("תמונה לשמאלי 📷") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vm.newsImage.trades.hasCustom(item.id, true)) TextButton(onClick = { vm.newsImage.trades.clearCustom(item.id, true); onChanged() }) { Text("איפוס ימני") }
        if (vm.newsImage.trades.hasCustom(item.id, false)) TextButton(onClick = { vm.newsImage.trades.clearCustom(item.id, false); onChanged() }) { Text("איפוס שמאלי") }
    }
    Text("התמונות מ-ESPN (חיתוך שחקן שקוף). עיצוב הפס והצבעים: הגדרות ← תמונת טרייד.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
