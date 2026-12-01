package il.deni.tracker.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import il.deni.tracker.update.Changelog

@Composable
fun UpdatesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ui by vm.update.collectAsState()
    val s by vm.updateSettings.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { if (ui is MainViewModel.UpdateUi.Idle) vm.checkUpdate(manual = false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)) {
        item {
            TextButton(onClick = onBack) { Text("‹ חזרה") }
            Text("עדכוני האפליקציה", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Text("הגרסה המותקנת: ${vm.installedVersion}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    when (val u = ui) {
                        is MainViewModel.UpdateUi.Idle -> Text("עוד לא נבדק עדכון.")
                        is MainViewModel.UpdateUi.Checking -> { Text("בודק…"); LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp)) }
                        is MainViewModel.UpdateUi.UpToDate -> Text("האפליקציה מעודכנת ✅", fontWeight = FontWeight.Bold)
                        is MainViewModel.UpdateUi.Failed -> Text(u.message, color = MaterialTheme.colorScheme.error)
                        is MainViewModel.UpdateUi.Available -> {
                            Text("גרסה ${u.info.versionName} זמינה 🆕", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (u.info.notes.isNotBlank()) Text(u.info.notes, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                            Button(onClick = { vm.downloadUpdate(u.info) }, Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("הורד") }
                        }
                        is MainViewModel.UpdateUi.Downloading -> {
                            Text(if (u.progress >= 0) "מוריד… ${(u.progress * 100).toInt()}%" else "מוריד…")
                            if (u.progress >= 0) LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                            else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                        }
                        is MainViewModel.UpdateUi.Ready -> {
                            Text("גרסה ${u.info.versionName} הורדה ומוכנה להתקנה ✅", fontWeight = FontWeight.Bold)
                            if (!vm.updater.canInstall()) {
                                Text("בפעם הראשונה צריך לאשר לאפליקציה להתקין עדכונים.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                                OutlinedButton(onClick = { ctx.startActivity(vm.updater.permissionIntent()) }, Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("אפשר התקנה מהאפליקציה") }
                            }
                            Button(onClick = {
                                if (vm.updater.canInstall()) ctx.startActivity(vm.updater.installIntent(u.file))
                                else Toast.makeText(ctx, "קודם יש לאשר התקנה (הכפתור שמעל)", Toast.LENGTH_LONG).show()
                            }, Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("התקן עכשיו") }
                        }
                    }
                    OutlinedButton(onClick = { vm.checkUpdate(manual = true) }, Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("בדוק עדכון עכשיו") }
                }
            }
        }
        item { SectionTitle("היסטוריית גרסאות") }
        items(Changelog.all, key = { it.version }) { r ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("גרסה ${r.version} · ${r.date}" + if (r.version == vm.installedVersion) "  (מותקנת)" else "", fontWeight = FontWeight.Bold)
                    r.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp)) }
                }
            }
        }
        item {
            SectionTitle("הגדרות עדכון")
            SwitchRow("בדוק עדכונים אוטומטית (פעם ביום) והתראה כשיש גרסה חדשה", s.autoCheck) { v -> vm.saveUpdateSettings(s.copy(autoCheck = v)) }
            OutlinedTextField(s.source, { v -> vm.saveUpdateSettings(s.copy(source = v.trim())) }, label = { Text("כתובת העדכונים") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            OutlinedTextField(s.token, { v -> vm.saveUpdateSettings(s.copy(token = v.trim())) }, label = { Text("טוקן GitHub (רק אם הריפו פרטי)") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
            Text("כל עדכון מתפרסם כ-Release בריפו, עם קובץ ה-APK מצורף. האפליקציה מורידה אותו ומעבירה למתקין של אנדרואיד, ואתה רק לוחץ \"התקן\". העדכון נשמר מעל הגרסה הקיימת עם כל ההגדרות.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
