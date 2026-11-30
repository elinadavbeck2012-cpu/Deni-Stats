package il.deni.tracker.domain

import kotlinx.serialization.Serializable

/** WhatsApp text markers: *bold*, _italic_. */
enum class Wrap(val open: String, val close: String, val label: String) {
    NONE("", "", "רגיל"), ITALIC("_", "_", "נטוי"), BOLD("*", "*", "מודגש"), BOLD_ITALIC("*_", "_*", "מודגש + נטוי");

    fun apply(s: String) = if (s.isEmpty()) s else open + s + close
}

enum class IconMode(val label: String) { NONE("ללא"), EMOJI("אימוג'י"), BULLET("נקודה") }

enum class Layout(val label: String) {
    LIST("שורה לכל נתון"), COMPACT("קומפקטי"), MONO("טבלה (גופן קבוע)")
}

enum class StatKey(val emoji: String) {
    MIN("⏱️"), PTS("🏀"), REB("💪"), AST("🤝"), STL("✋"), BLK("🛡️"),
    FG("🎯"), TPT("🏹"), FT("✅"), TOV("❌"), PM("📈"), REC("📊"),
}

/**
 * How the WhatsApp message looks. [CLASSIC] is the exact format that was specified and is the default;
 * every other style only changes decoration (markers, emoji, layout, header text) – never the numbers,
 * the zero-hiding rules, singular forms or the RLM score/record formatting.
 */
@Serializable
data class MessageStyle(
    val presetId: String = "classic",
    val headerText: String = "דני במשחק היום🇮🇱🔥:",
    val dnpText: String = "דני לא שיחק הלילה",
    val headerWrap: Wrap = Wrap.BOLD,
    val lineWrap: Wrap = Wrap.ITALIC,
    val icons: IconMode = IconMode.NONE,
    val layout: Layout = Layout.LIST,
    val showRecord: Boolean = true,
    val showMarks: Boolean = true,
    /** line under the header: "דאבל דאבל" / "טריפל דאבל" */
    val showDoubles: Boolean = true,
    val linePrefix: String = " ",
    /** optional decorative line above the header / below the last line */
    val frameTop: String = "",
    val frameBottom: String = "",
) {
    companion object {
        val CLASSIC = MessageStyle()
    }
}

data class StylePreset(val id: String, val name: String, val description: String, val style: MessageStyle)

object MessageStyles {
    private val c = MessageStyle.CLASSIC

    val all: List<StylePreset> = listOf(
        StylePreset("classic", "קלאסי", "הפורמט המקורי (ברירת מחדל)", c),
        StylePreset("plain", "פשוט", "בלי עיצוב ובלי אימוג'י", c.copy(presetId = "plain", headerText = "דני במשחק היום:", headerWrap = Wrap.NONE, lineWrap = Wrap.NONE, linePrefix = "")),
        StylePreset("bold", "מודגש", "כל השורות מודגשות", c.copy(presetId = "bold", lineWrap = Wrap.BOLD)),
        StylePreset("emoji", "אימוג'ים", "אימוג'י לכל נתון", c.copy(presetId = "emoji", icons = IconMode.EMOJI)),
        StylePreset("fire", "אש 🔥", "אימוג'ים ומסגרת להבות", c.copy(presetId = "fire", headerText = "🔥 דני במשחק היום 🔥", icons = IconMode.EMOJI, headerWrap = Wrap.BOLD, lineWrap = Wrap.BOLD_ITALIC, frameTop = "🔥🔥🔥🔥🔥🔥🔥🔥🔥🔥", frameBottom = "🔥🔥🔥🔥🔥🔥🔥🔥🔥🔥")),
        StylePreset("israel", "ישראלי 🇮🇱", "דגלים והרבה גאווה", c.copy(presetId = "israel", headerText = "🇮🇱 דני אבדיה במשחק היום 🇮🇱", icons = IconMode.BULLET, frameTop = "🇮🇱🇮🇱🇮🇱🇮🇱🇮🇱🇮🇱🇮🇱🇮🇱", frameBottom = "🇮🇱🇮🇱🇮🇱🇮🇱🇮🇱🇮🇱🇮🇱🇮🇱")),
        StylePreset("news", "מבזק 🚨", "סגנון מבזקי חדשות", c.copy(presetId = "news", headerText = "🚨 מבזק: דני במשחק היום 🚨", lineWrap = Wrap.BOLD, icons = IconMode.BULLET, linePrefix = "")),
        StylePreset("compact", "קומפקטי", "מעט שורות, הכול בצפיפות", c.copy(presetId = "compact", layout = Layout.COMPACT)),
        StylePreset("compact_emoji", "קומפקטי + אימוג'י", "מעט שורות עם אימוג'ים", c.copy(presetId = "compact_emoji", layout = Layout.COMPACT, icons = IconMode.EMOJI)),
        StylePreset("mono", "טבלה", "בלוק בגופן קבוע", c.copy(presetId = "mono", layout = Layout.MONO, lineWrap = Wrap.NONE, linePrefix = "")),
        StylePreset("bullets", "רשימה", "נקודות בתחילת כל שורה", c.copy(presetId = "bullets", icons = IconMode.BULLET, lineWrap = Wrap.NONE)),
        StylePreset("star", "כוכב", "כוכבים סביב הכותרת", c.copy(presetId = "star", headerText = "⭐ דני במשחק היום ⭐", icons = IconMode.BULLET, headerWrap = Wrap.BOLD_ITALIC, lineWrap = Wrap.NONE, frameTop = "⭐━━━━━━━━⭐", frameBottom = "⭐━━━━━━━━⭐")),
        StylePreset("clean", "נקי", "בלי נטוי, בלי אימוג'י בכותרת", c.copy(presetId = "clean", headerText = "דני במשחק היום:", lineWrap = Wrap.NONE, icons = IconMode.BULLET)),
    )

    fun byId(id: String): StylePreset? = all.firstOrNull { it.id == id }
}
