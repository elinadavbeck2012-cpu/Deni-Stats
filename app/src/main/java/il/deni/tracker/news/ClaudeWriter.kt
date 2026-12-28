package il.deni.tracker.news

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/** Writes a report as ONE logical Hebrew sentence (not a word-by-word translation). Optional: needs your own API key. */
interface HebrewWriter {
    suspend fun write(apiKey: String, english: String, namesHe: Map<String, String>): String?
}

class ClaudeWriter(
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build(),
    private val url: String = "https://api.anthropic.com/v1/messages",
) : HebrewWriter {
    companion object {
        const val MODEL = "claude-opus-5-5"
        val SYSTEM = """
אתה כותב דיווחי NBA קצרים בעברית לערוץ וואטסאפ של אוהד כדורסל ישראלי.
קיבלת דיווח באנגלית. כתוב אותו כמשפט אחד (לכל היותר שניים) בעברית טבעית וברורה, בסגנון עיתונאי קצר, כמו אדם שמספר לחבר: מי עשה מה למי ובאיזה תנאים.
כללים:
- אל תתרגם מילה במילה. הבן את הדיווח וכתוב אותו מחדש בעברית תקנית שנשמעת הגיונית.
- שמות שחקנים ומאמנים: כתוב איך שהם נשמעים בעברית (ג'יילן גרין, דז'אנטה מארי). לעולם אל תתרגם שם למילה (Green זה לא "ירוק").
- שמות קבוצות בעברית כמו שאומרים אותם (לייקרס, קליפרס, סקרמנטו קינגס).
- שמור על כל המספרים, הסכומים, השנים והמאזנים בדיוק.
- לפני שאתה עונה, בדוק בראש: האם המשפט הגיוני? האם ברור מי עושה ומי מקבל? האם שום עובדה לא הומצאה או נשמטה? אם לא, תקן.
- אל תוסיף מידע שלא נאמר. בלי הקדמות, בלי הסברים, בלי מרכאות.
- סגנון: כמו כתב NBA ישראלי בטוויטר – קצר, ישיר, פועל פעיל בהווה או בעבר ("הנטס מעבירים", "הקינגס פיטרו"), בלי "על פי מקורות", בלי מילות קישור מיותרות, מספרים כספרות. בטרייד – תמיד לפרט הכול: כל שחקן וכל בחירת דראפט (כולל סיבוב וכמות) והחלפות בחירות, משני הצדדים.
- תואר לפני הקבוצה: תמיד "כוכב הרוקטס", "כוכב הספרס" – אף פעם לא "הרוקטס כוכב".
- ה-76ers: "ה76רס" (לא "הסבנטי סיקסרס"). "כוכב ה76רס", לא "ה76רס כוכב".
- אם מתאים, אימוג'י אחד בסוף (😬 פיטורים, 💰 חוזה, 🤕 פציעה).
דוגמאות לסגנון:
 • סקרמנטו קינגס פיטרו את המאמן הראשי שלהם - דאג קריסטי לאחר שהתחיל את העונה עם הקינגס על 2-19😬
 • הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'אנטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני
 • כוכב הספרס - דיארון פוקס צפוי לפספס כמה שבועות עקב מתיחה בשריר הירך האחורי הימני
 • כוכב המג'יק - פרנץ ואגנר יוערך מחדש לחזרה כ7-10 ימים עקב מתיחה בקרסול השמאלי
 • נייקי סיימה את השותפות שלה עם כוכב הרוקטס קווין דוראנט
 • כוכב ה76רס ג'יילן בראון חתם על שותפות עם החברה הסינית אנטה
 • מילוואקי באקס שחררו את גארי טרנט ג'וניור שיחתום רשמית בפורטלנד על שכר מינימום
 • דמאר דרוזן והנאגטס סיכמו על פרידה והשחקן לא ימשיך בקבוצה
 • טוביאס האריס צפוי לערוך את הופעת הבכורה שלו העונה ביום ראשון נגד הקליפרס
 • הנטס מעבירים את מייקל פורטר ג'וניור, טראנס מאן, שתי בחירות סיבוב ראשון ושתי בחירות סיבוב שני בטרייד לפליקנס תמורת טריי מרפי וג'ורדן פול
- החזר רק את המשפט עצמו.
""".trim()
    }

    override suspend fun write(apiKey: String, english: String, namesHe: Map<String, String>): String? = withContext(Dispatchers.IO) {
        try {
            val names = if (namesHe.isEmpty()) "" else "\n\nכתיב עברי לשמות (השתמש בדיוק בהם):\n" + namesHe.entries.joinToString("\n") { "${it.key} = ${it.value}" }
            val body = buildJsonObject {
                put("model", MODEL)
                put("max_tokens", 1000)
                put("system", SYSTEM)
                putJsonArray("messages") { addJsonObject { put("role", "user"); put("content", "הדיווח באנגלית:\n$english$names") } }
            }.toString()
            val req = Request.Builder().url(url)
                .header("x-api-key", apiKey).header("anthropic-version", "2023-06-01")
                .post(body.toRequestBody("application/json".toMediaType())).build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@withContext null
                val j = Json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                if (j["stop_reason"]?.jsonPrimitive?.contentOrNull == "refusal") return@withContext null
                j["content"]?.jsonArray?.filter { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "text" }
                    ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
                    ?.trim()?.trim('"', '“', '”')?.ifBlank { null }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }
}
