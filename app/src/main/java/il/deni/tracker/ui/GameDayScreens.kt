package il.deni.tracker.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import il.deni.tracker.gameday.CanvasSize
import il.deni.tracker.gameday.GameDayMessage
import il.deni.tracker.gameday.GameDayTemplates
import il.deni.tracker.track.WhatsAppShare
import kotlinx.coroutines.launch

/** The game-day graphic + message for one upcoming game (opened from the notification or the schedule). */
@Composable
fun GameDayScreen(vm: MainViewModel, gameId: String, onEdit: () -> Unit = {}, onBack: () -> Unit) {
    val schedule by vm.schedule.collectAsState()
    val identity by vm.identity.collectAsState()
    val gd by vm.gameDay.collectAsState()
    val news by vm.newsSettings.collectAsState()
    val game = schedule?.value?.firstOrNull { it.id == gameId }
    val me = identity?.value
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(game?.id, game?.startUtcMs, gd, news.image, rev) {
        game?.let { bitmap = null; bitmap = runCatching { BitmapFactory.decodeFile(vm.renderGameDay(it).path) }.getOrNull() }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item { TextButton(onClick = onBack) { Text("‹ חזרה") } }
        if (game == null || me == null) { item { Text("המשחק לא נמצא") }; return@LazyColumn }
        val code = me.team.code.takeIf { game.involves(it) } ?: game.home.team.code
        val text = GameDayMessage.format(game, code, gd)
        item {
            Text("גיים דיי 🏀", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.FillWidth) }
                ?: Box(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            SectionTitle("ההודעה")
            Card(Modifier.fillMaxWidth()) { Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { clipboard.setText(AnnotatedString(text)); Toast.makeText(ctx, "הועתק", Toast.LENGTH_SHORT).show() }, Modifier.fillMaxWidth()) { Text("העתק") }
            OutlinedButton(
                onClick = { scope.launch { WhatsAppShare.sendImage(ctx, vm.newsImage.uriFor(vm.renderGameDay(game)), text) } },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("שלח לערוץ 💬 (תמונה + טקסט)") }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val ok = runCatching { vm.newsImage.saveToGallery(vm.renderGameDay(game)) }.getOrDefault(false)
                        Toast.makeText(ctx, if (ok) "התמונה נשמרה בגלריה" else "השמירה נכשלה (נדרש אנדרואיד 10+)", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("שמור תמונה לגלריה 🖼️") }
            SectionTitle("תבנית")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameDayTemplates.all.forEach { t ->
                    FilterChip(selected = gd.style.templateId == t.id, onClick = { vm.saveGameDay(gd.copy(style = t.defaults.copy(canvas = gd.style.canvas, label = gd.style.label, nameLang = gd.style.nameLang))) }, label = { Text(t.name) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CanvasSize.entries.forEach { c -> FilterChip(selected = gd.style.canvas == c, onClick = { vm.saveGameDay(gd.copy(style = gd.style.copy(canvas = c))) }, label = { Text(c.label) }) }
            }
            OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("עריכה מלאה (צבעים, טקסט, מה להציג) ›") }
            Text("סמלי הקבוצות מ-ESPN. הבאנר לפי תבנית התמונה בהגדרות.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
