package com.example.songsorter

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private data class Song(val uri: Uri, val targetPath: String)

    private companion object {
        const val REQ_PERMISSION = 1
        const val REQ_WRITE = 2
        const val CHUNK = 300

        // ---- תקיות יעד ----
        const val ARTISTS_ROOT = "Music/ממוין לפי זמרים"
        const val MEDLEYS_ROOT = "Music/מחרוזות"
        const val UNKNOWN_ARTIST = "זמר לא ידוע"

        // ---- מילות זיהוי (אפשר להוסיף ולערוך כאן) ----
        val MEDLEY_WORDS = listOf("מחרוזת", "מחרוזות", "medley", "מדלי")

        // סדר הבדיקה: חגים קודם, אחר כך סוער, אחר כך שקט
        val HOLIDAY_WORDS = listOf(
            "חגים", "חג ", "חג-", "פורים", "פסח", "סוכות", "שבועות", "חנוכה",
            "ראש השנה", "יום כיפור", "שמחת תורה", "לג בעומר", "טו בשבט",
            "ימים נוראים", "סליחות", "ספירת העומר", "תשעה באב", "בין המצרים"
        )
        val LOUD_WORDS = listOf(
            "סוער", "סוערת", "סוערות", "מסעיר", "ריקודים", "מחולות", "קצבי", "קצבית", "שמח"
        )
        val QUIET_WORDS = listOf(
            "שקט", "שקטה", "שקטות", "רגוע", "רגועה", "איטי", "איטית", "איטיים"
        )

        const val CAT_HOLIDAYS = "חגים"
        const val CAT_LOUD = "סוער"
        const val CAT_QUIET = "שקט"
        const val CAT_OTHER = "לא מסווג"
    }

    private lateinit var status: TextView
    private lateinit var scanBtn: Button
    private lateinit var sortBtn: Button

    private var songs: List<Song> = emptyList()
    private val queue = ArrayDeque<List<Song>>()
    private var currentChunk: List<Song> = emptyList()
    private var moved = 0
    private var failed = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        scanBtn = Button(this).apply {
            text = "סרוק את כרטיס הזיכרון"
            setOnClickListener { ensurePermissionThenScan() }
        }
        sortBtn = Button(this).apply {
            text = "סדר לתקיות"
            isEnabled = false
            setOnClickListener { startSorting() }
        }
        status = TextView(this).apply {
            textSize = 16f
            text = "לחץ על \"סרוק את כרטיס הזיכרון\" כדי להתחיל."
            setPadding(0, 32, 0, 0)
        }
        root.addView(scanBtn)
        root.addView(sortBtn)
        root.addView(ScrollView(this).apply { addView(status) })
        setContentView(root)
    }

    // ---------- הרשאות ----------

    private fun audioPermission() =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun ensurePermissionThenScan() {
        if (checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED) scan()
        else requestPermissions(arrayOf(audioPermission()), REQ_PERMISSION)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMISSION) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) scan()
            else status.text = "ללא הרשאת גישה לשמע לא ניתן לסרוק."
        }
    }

    // ---------- סריקה ----------

    private fun scan() {
        val allVolumes = MediaStore.getExternalVolumeNames(this)
        val sdVolumes = allVolumes.filter { it != MediaStore.VOLUME_EXTERNAL_PRIMARY }
        val usingSd = sdVolumes.isNotEmpty()
        val volumes = if (usingSd) sdVolumes else listOf(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        val found = mutableListOf<Song>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ALBUM
        )
        val selection = "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
            "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND " +
            "${MediaStore.Audio.Media.IS_ALARM} = 0"

        for (vol in volumes) {
            val base = MediaStore.Audio.Media.getContentUri(vol)
            contentResolver.query(base, projection, selection, null, null)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                while (c.moveToNext()) {
                    val uri = ContentUris.withAppendedId(base, c.getLong(idCol))
                    val artist = cleanName(c.getString(artistCol))
                    val haystack = normalize(
                        listOf(c.getString(titleCol), c.getString(nameCol), c.getString(albumCol))
                            .joinToString(" ")
                    )
                    val target = if (containsAny(haystack, MEDLEY_WORDS)) {
                        "$MEDLEYS_ROOT/${medleyCategory(haystack)}"
                    } else {
                        "$ARTISTS_ROOT/$artist"
                    }
                    found += Song(uri, target)
                }
            }
        }

        songs = found
        val grouped = found.groupBy { it.targetPath }
        val medleys = grouped.filterKeys { it.startsWith(MEDLEYS_ROOT) }
        val artists = grouped.filterKeys { it.startsWith(ARTISTS_ROOT) }

        status.text = buildString {
            if (!usingSd) appendLine("⚠ לא זוהה כרטיס זיכרון חיצוני, נסרק האחסון הפנימי.\n")
            appendLine("נמצאו ${found.size} שירים.\n")
            appendLine("מחרוזות (${medleys.values.sumOf { it.size }}):")
            listOf(CAT_QUIET, CAT_LOUD, CAT_HOLIDAYS, CAT_OTHER).forEach { cat ->
                appendLine("  • $cat: ${medleys["$MEDLEYS_ROOT/$cat"]?.size ?: 0}")
            }
            appendLine("\nזמרים (${artists.size}):")
            artists.entries.sortedByDescending { it.value.size }.forEach {
                appendLine("  • ${it.key.substringAfterLast('/')} (${it.value.size})")
            }
        }
        sortBtn.isEnabled = found.isNotEmpty()
    }

    private fun medleyCategory(text: String): String = when {
        containsAny(text, HOLIDAY_WORDS) -> CAT_HOLIDAYS
        containsAny(text, LOUD_WORDS) -> CAT_LOUD
        containsAny(text, QUIET_WORDS) -> CAT_QUIET
        else -> CAT_OTHER
    }

    // ---------- העברה ----------

    private fun startSorting() {
        queue.clear()
        songs.chunked(CHUNK).forEach { queue.addLast(it) }
        moved = 0
        failed = 0
        sortBtn.isEnabled = false
        scanBtn.isEnabled = false
        nextChunk()
    }

    private fun nextChunk() {
        if (queue.isEmpty()) {
            status.text = "הסתיים. הועברו $moved שירים" +
                (if (failed > 0) ", $failed נכשלו." else ".") +
                "\n\nתקיות: $ARTISTS_ROOT  ו-  $MEDLEYS_ROOT"
            scanBtn.isEnabled = true
            return
        }
        currentChunk = queue.removeFirst()
        status.text = "ממתין לאישור שינוי קבצים... (נותרו ${queue.size} מקבצים נוספים)"
        val pending = MediaStore.createWriteRequest(contentResolver, currentChunk.map { it.uri })
        startIntentSenderForResult(pending.intentSender, REQ_WRITE, null, 0, 0, 0)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_WRITE) return
        if (resultCode != RESULT_OK) {
            status.text = "הפעולה בוטלה. הועברו עד כה $moved שירים."
            scanBtn.isEnabled = true
            sortBtn.isEnabled = true
            return
        }
        Thread {
            for (song in currentChunk) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.RELATIVE_PATH, song.targetPath + "/")
                }
                try {
                    if (contentResolver.update(song.uri, values, null, null) > 0) moved++ else failed++
                } catch (e: Exception) {
                    failed++
                }
            }
            runOnUiThread { nextChunk() }
        }.start()
    }

    // ---------- עזר ----------

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[\"״'׳]"), "").replace(Regex("[_\\-.]+"), " ") + " "

    private fun containsAny(text: String, words: List<String>) = words.any { text.contains(it) }

      private val CUT_REGEX = Regex(
        """\s+[-–—]\s+|\s*[(\[{<]|\s*[,;/|]\s*|\s+(feat\.?|ft\.?|featuring)\s+|\s+עם\s+""",
        RegexOption.IGNORE_CASE
    )

    // משאיר רק את שם הזמר: חותך כל מה שבא אחריו
    private fun cleanName(raw: String?): String {
        if (raw.isNullOrBlank() || raw == MediaStore.UNKNOWN_STRING || raw == "<unknown>") return UNKNOWN_ARTIST
        var name: String = raw
        CUT_REGEX.find(name)?.let { name = name.substring(0, it.range.first) }
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.')
        return cleaned.ifBlank { UNKNOWN_ARTIST }
    }
}
