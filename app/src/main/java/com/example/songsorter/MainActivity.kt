package com.example.songsorter

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File

class MainActivity : Activity() {

    private data class Song(
        val path: String, val root: String, val relDir: String,
        val newName: String?, val artist: String, val medley: Boolean
    )

    private companion object {
        const val REQ_PERMISSION = 1
        const val UNKNOWN_ARTIST = "זמר לא ידוע"

        val MEDLEY_WORDS = listOf("מחרוזת", "מחרוזות", "medley", "מדלי")
        val HOLIDAY_WORDS = listOf(
            "חגים", "חג ", "חג-", "פורים", "פסח", "סוכות", "שבועות", "חנוכה",
            "ראש השנה", "יום כיפור", "שמחת תורה", "לג בעומר", "טו בשבט",
            "ימים נוראים", "סליחות", "ספירת העומר", "תשעה באב", "בין המצרים"
        )
        val LOUD_WORDS = listOf("סוער", "סוערת", "סוערות", "מסעיר")
        val RHYTHM_WORDS = listOf("קצבי", "קצבית", "קצביים", "ריקודים", "מחולות", "שמח")
        val QUIET_WORDS = listOf("שקט", "שקטה", "שקטות", "רגוע", "רגועה", "איטי", "איטית", "איטיים")

        // חותך כל מה שאחרי הזמר הראשון (מקף, סוגריים, פסיק, &, +, feat, "ו")
        val CUT_REGEX = Regex(
            """\s+[-–—]\s+|\s*[(\[{<]|\s*[,;/|]\s*|\s+[&+]\s+|\s+(feat\.?|ft\.?|featuring)\s+|\s+עם\s+|\s+ו\s+""",
            RegexOption.IGNORE_CASE
        )
        val ROOT_REGEX = Regex("^(/storage/emulated/\\d+|/storage/[^/]+)/")
        val PROTECTED_TOP = setOf(
            "DCIM", "Pictures", "Music", "Movies", "Download", "Documents",
            "Alarms", "Notifications", "Ringtones", "Podcasts", "Audiobooks"
        )
        val MODE_DESC = listOf(
            "זמרים ← א/ב/ג... ← שם הזמר. כל השירים (גם מחרוזות) לפי זמר.",
            "שתי תקיות: מחרוזות, ושירים בודדים. בכל אחת לפי אות ושם הזמר.",
            "רגועים, סוערים, קצביים וחגים (לפי מילים בשם השיר). כל השאר לפי זמרים."
        )

        val PRIMARY = Color.parseColor("#4F46E5")
        val PRIMARY_DARK = Color.parseColor("#3730A3")
        val BG = Color.parseColor("#F4F5FB")
        val INK = Color.parseColor("#1F2330")
        val MUTED = Color.parseColor("#6B7280")
        val CHIP_BG = Color.parseColor("#EEF0FA")
        val DANGER = Color.parseColor("#DC2626")
        val OK = Color.parseColor("#059669")
    }

    private lateinit var statusText: TextView
    private lateinit var detailsText: TextView
    private lateinit var modeDesc: TextView
    private lateinit var numSongs: TextView
    private lateinit var numArtists: TextView
    private lateinit var numMedleys: TextView
    private lateinit var progress: ProgressBar
    private lateinit var scanBtn: Button
    private lateinit var sortBtn: Button
    private lateinit var cleanBtn: Button
    private lateinit var translateSwitch: Switch
    private val srcChips = mutableListOf<TextView>()
    private val modeChips = mutableListOf<TextView>()

    private var source = 0   // 0 כרטיס, 1 פנימי, 2 שניהם
    private var sortMode = 0 // 0 זמרים, 1 מחרוזות ובודדים, 2 לפי סוג
    private var songs: List<Song> = emptyList()
    private var artistExamples: Map<String, String> = emptyMap()
    private var titleExamples: List<Pair<String, String>> = emptyList()

    // ---------- עיצוב ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun label(s: String, size: Float = 15f, color: Int = INK, bold: Boolean = false) =
        TextView(this).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.WHITE, 20)
        elevation = dp(2).toFloat()
        setPadding(dp(18), dp(16), dp(18), dp(16))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(12), dp(16), 0) }
    }

    private fun button(s: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTypeface(typeface, Typeface.BOLD)
        background = rounded(color, 14)
        stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(12) }
        setOnClickListener { onClick() }
    }

    private fun tile(caption: String): Pair<View, TextView> {
        val num = label("0", 26f, PRIMARY, true).apply { gravity = Gravity.CENTER }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CHIP_BG, 14)
            setPadding(dp(8), dp(12), dp(8), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) }
            addView(num)
            addView(label(caption, 12f, MUTED).apply { gravity = Gravity.CENTER })
        }
        return box to num
    }

    private fun chipRow(names: List<String>, group: MutableList<TextView>, pick: (Int) -> Unit) =
        LinearLayout(this).apply {
            setPadding(0, dp(10), 0, 0)
            names.forEachIndexed { i, n ->
                val c = label(n, 13f, INK, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), 0, dp(3), 0) }
                    setOnClickListener { pick(i); refreshChips() }
                }
                group += c; addView(c)
            }
        }

    private fun refreshChips() {
        fun style(list: List<TextView>, selected: Int) = list.forEachIndexed { i, c ->
            val sel = i == selected
            c.background = rounded(if (sel) PRIMARY else CHIP_BG, 12)
            c.setTextColor(if (sel) Color.WHITE else INK)
        }
        style(srcChips, source)
        style(modeChips, sortMode)
        modeDesc.text = MODE_DESC[sortMode]
    }

    private fun updateButtons(busy: Boolean) {
        scanBtn.isEnabled = !busy; cleanBtn.isEnabled = !busy
        sortBtn.isEnabled = !busy && songs.isNotEmpty()
        listOf(scanBtn, cleanBtn, sortBtn).forEach { it.alpha = if (it.isEnabled) 1f else 0.4f }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = PRIMARY_DARK
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val r = dp(28).toFloat()
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR, intArrayOf(PRIMARY, Color.parseColor("#7C3AED"))
            ).apply { cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r) }
            setPadding(dp(24), dp(36), dp(24), dp(28))
            addView(label("סדרן השירים", 28f, Color.WHITE, true))
            addView(label("מסדר את המוזיקה לתקיות בראש הכרטיס", 14f, Color.parseColor("#DDE0FF")))
        })
        root.addView(card().apply {
            addView(label("מה לסרוק?", 16f, INK, true))
            addView(chipRow(listOf("כרטיס זיכרון", "זיכרון פנימי", "שניהם"), srcChips) { source = it })
            addView(label("איך לסדר?", 16f, INK, true).apply { setPadding(0, dp(16), 0, 0) })
            addView(chipRow(listOf("לפי זמרים", "מחרוזות ובודדים", "לפי סוג"), modeChips) { sortMode = it })
            modeDesc = label("", 13f, MUTED).apply { setPadding(0, dp(8), 0, 0) }
            addView(modeDesc)
            translateSwitch = Switch(this@MainActivity).apply {
                text = "תרגם שמות מאנגלית לעברית (זמרים ושירים)"
                isChecked = true
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(INK)
                setPadding(0, dp(14), 0, 0)
            }
            addView(translateSwitch)
            scanBtn = button("סרוק שירים", PRIMARY) { ensurePermissionThenScan() }
            addView(scanBtn)
        })
        refreshChips()
        root.addView(card().apply {
            addView(label("תוצאות הסריקה", 16f, INK, true))
            addView(LinearLayout(this@MainActivity).apply {
                setPadding(0, dp(10), 0, dp(6))
                val a = tile("שירים"); val b = tile("זמרים"); val c = tile("מחרוזות")
                numSongs = a.second; numArtists = b.second; numMedleys = c.second
                addView(a.first); addView(b.first); addView(c.first)
            })
            detailsText = label("עוד לא בוצעה סריקה.", 14f, MUTED)
            addView(detailsText)
            sortBtn = button("סדר לתקיות", OK) { startSorting() }
            addView(sortBtn)
            progress = ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                visibility = View.GONE
                progressTintList = ColorStateList.valueOf(PRIMARY)
                layoutParams = LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(12) }
            }
            addView(progress)
        })
        root.addView(card().apply {
            addView(label("ניקוי", 16f, INK, true))
            addView(label("מחיקת כל התיקיות הריקות במקור שנבחר (תיקיות המערכת נשארות).", 13f, MUTED))
            cleanBtn = button("מחק תיקיות ריקות", DANGER) { startCleanup() }
            addView(cleanBtn)
        })
        statusText = label("", 14f, INK).apply { setPadding(dp(24), dp(14), dp(24), dp(28)) }
        root.addView(statusText)
        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(root) })
        updateButtons(false)
    }

    // ---------- הרשאות ----------

    private fun audioPermission() =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun ensurePermissionThenScan() {
        if (checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED) scan()
        else requestPermissions(arrayOf(audioPermission()), REQ_PERMISSION)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == REQ_PERMISSION) {
            if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) scan()
            else statusText.text = "ללא הרשאת גישה לשמע לא ניתן לסרוק."
        }
    }

    // מחזיר true אם יש הרשאת "גישה לכל הקבצים". אחרת מציג הסבר ופותח את ההגדרות.
    private fun hasAllFilesAccess(): Boolean {
        if (Environment.isExternalStorageManager()) return true
        AlertDialog.Builder(this)
            .setTitle("נדרשת הרשאה")
            .setMessage("כדי ליצור תיקיות בראש הכרטיס ולמחוק תיקיות ריקות צריך לאשר \"גישה לכל הקבצים\" לאפליקציה. לחץ על המשך, הפעל את האפשרות, וחזור ללחוץ על הכפתור.")
            .setPositiveButton("המשך") { _, _ ->
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            }
            .setNegativeButton("ביטול", null).show()
        return false
    }

    // ---------- סריקה ----------

    private fun volumesForSource(): List<String>? {
        val all = MediaStore.getExternalVolumeNames(this)
        val sd = all.filter { it != MediaStore.VOLUME_EXTERNAL_PRIMARY }
        val internal = listOf(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return when (source) {
            0 -> sd.ifEmpty { statusText.text = "לא זוהה כרטיס זיכרון חיצוני."; null }
            1 -> internal
            else -> sd + internal
        }
    }

    private fun scan() {
        val volumes = volumesForSource() ?: return
        statusText.text = "סורק..."
        updateButtons(true)
        val translate = translateSwitch.isChecked
        val mode = sortMode
        Thread {
            val found = mutableListOf<Song>()
            val artistEx = linkedMapOf<String, String>()
            val titleEx = mutableListOf<Pair<String, String>>()
            val projection = arrayOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DATA
            )
            val selection = "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
                "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND ${MediaStore.Audio.Media.IS_ALARM} = 0"
            for (vol in volumes) {
                val base = MediaStore.Audio.Media.getContentUri(vol)
                contentResolver.query(base, projection, selection, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val path = c.getString(5) ?: continue
                        if (path.contains("/Android/") || path.contains("WhatsApp")) continue
                        val root = ROOT_REGEX.find(path)?.groupValues?.get(1) ?: continue

                        val rawArtist = cleanName(c.getString(1))
                        var artist = rawArtist
                        if (translate && Translit.hasLatin(rawArtist)) {
                            artist = sanitize(Translit.toHebrew(rawArtist)).ifBlank { rawArtist }
                            artistEx[rawArtist] = artist
                        }
                        val text = normalize(listOf(c.getString(2), c.getString(3), c.getString(4)).joinToString(" ") { it ?: "" })
                        val medley = containsAny(text, MEDLEY_WORDS)
                        val byArtist = "זמרים/${letterOf(artist)}/$artist"
                        val relDir = when (mode) {
                            0 -> byArtist
                            1 -> (if (medley) "מחרוזות" else "שירים בודדים") + "/${letterOf(artist)}/$artist"
                            else -> moodOf(text) ?: byArtist
                        }
                        var newName: String? = null
                        val displayName = c.getString(3) ?: ""
                        if (translate && Translit.hasLatin(displayName)) {
                            val dot = displayName.lastIndexOf('.')
                            val baseName = if (dot > 0) displayName.substring(0, dot) else displayName
                            val ext = if (dot > 0) displayName.substring(dot) else ""
                            val heb = sanitize(Translit.toHebrew(baseName))
                            if (heb.isNotBlank() && heb != baseName) {
                                newName = heb + ext
                                titleEx += baseName to heb
                            }
                        }
                        found += Song(path, root, relDir, newName, artist, medley)
                    }
                }
            }
            runOnUiThread { showScan(found, artistEx, titleEx) }
        }.start()
    }

    private fun showScan(found: List<Song>, artistEx: Map<String, String>, titleEx: List<Pair<String, String>>) {
        songs = found
        artistExamples = artistEx
        titleExamples = titleEx
        numSongs.text = found.size.toString()
        numArtists.text = found.map { it.artist }.distinct().size.toString()
        numMedleys.text = found.count { it.medley }.toString()
        detailsText.setTextColor(INK)
        detailsText.text = buildString {
            appendLine("יועברו לתקיות בראש האחסון:")
            found.groupBy { it.relDir.substringBefore('/') }.entries
                .sortedByDescending { it.value.size }
                .forEach { appendLine("  • ${it.key}: ${it.value.size}") }
            if (artistEx.isNotEmpty() || titleEx.isNotEmpty())
                appendLine("\nיתורגמו לעברית: ${artistEx.size} שמות זמרים, ${titleEx.size} שמות שירים")
        }
        statusText.text = ""
        updateButtons(false)
    }

    private fun moodOf(t: String): String? = when {
        containsAny(t, HOLIDAY_WORDS) -> "חגים"
        containsAny(t, LOUD_WORDS) -> "סוערים"
        containsAny(t, RHYTHM_WORDS) -> "קצביים"
        containsAny(t, QUIET_WORDS) -> "רגועים"
        else -> null
    }

    // ---------- העברה ----------

    private fun startSorting() {
        if (!hasAllFilesAccess()) return
        val sample = buildString {
            artistExamples.entries.take(6).forEach { appendLine("${it.key}  ←  ${it.value}") }
            titleExamples.take(6).forEach { appendLine("${it.first}  ←  ${it.second}") }
        }
        val msg = "יועברו ${songs.size} שירים לתקיות בראש האחסון (לא בתוך Music). הפעולה אינה הפיכה." +
            (if (sample.isNotEmpty()) "\n\nדוגמאות לתרגום (התעתיק אוטומטי ויכול להיות לא מדויק):\n\n$sample" else "") +
            "\nלהמשיך?"
        AlertDialog.Builder(this)
            .setTitle("אישור סידור")
            .setMessage(msg)
            .setPositiveButton("המשך") { _, _ -> beginSorting() }
            .setNegativeButton("ביטול", null).show()
    }

    private fun uniqueFile(dir: File, name: String): File {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var f = File(dir, name)
        var i = 1
        while (f.exists()) { f = File(dir, "$base ($i)$ext"); i++ }
        return f
    }

    private fun beginSorting() {
        val list = songs
        progress.max = list.size; progress.progress = 0; progress.visibility = View.VISIBLE
        statusText.text = "מעביר שירים..."
        updateButtons(true)
        Thread {
            var moved = 0
            var failed = 0
            val touched = mutableListOf<String>()
            list.forEachIndexed { idx, s ->
                try {
                    val src = File(s.path)
                    val dir = File(s.root, s.relDir)
                    dir.mkdirs()
                    val name = s.newName ?: src.name
                    if (src.parentFile == dir && src.name == name) {
                        moved++
                    } else {
                        val dest = uniqueFile(dir, name)
                        if (src.renameTo(dest)) { moved++; touched += src.path; touched += dest.path } else failed++
                    }
                } catch (e: Exception) { failed++ }
                if (idx % 10 == 0) runOnUiThread { progress.progress = idx + 1 }
            }
            if (touched.isNotEmpty()) MediaScannerConnection.scanFile(this, touched.toTypedArray(), null, null)
            runOnUiThread {
                progress.progress = list.size
                statusText.text = "✓ הסתיים. הועברו $moved שירים" + (if (failed > 0) ", $failed נכשלו" else "") +
                    ".\nמומלץ עכשיו ללחוץ על \"מחק תיקיות ריקות\"."
                songs = emptyList()
                updateButtons(false)
            }
        }.start()
    }

    // ---------- מחיקת תיקיות ריקות ----------

    private fun rootsForSource(): List<File> {
        val sm = getSystemService(StorageManager::class.java)
        val sd = sm.storageVolumes.filter { !it.isPrimary }.mapNotNull { it.directory }
        val internal = Environment.getExternalStorageDirectory()
        return when (source) { 0 -> sd; 1 -> listOf(internal); else -> sd + internal }
    }

    private fun startCleanup() {
        if (!hasAllFilesAccess()) return
        val roots = rootsForSource()
        if (roots.isEmpty()) { statusText.text = "לא זוהה כרטיס זיכרון חיצוני."; return }
        statusText.text = "מחפש תיקיות ריקות..."
        updateButtons(true)
        Thread {
            val empties = mutableListOf<File>()
            roots.forEach { collectEmpty(it, empties, 0) }
            runOnUiThread { updateButtons(false); confirmDelete(empties) }
        }.start()
    }

    // true אם התיקייה ריקה לגמרי (כולל תת-תיקיות ריקות). הרשימה בסדר מהפנים החוצה.
    private fun collectEmpty(dir: File, out: MutableList<File>, depth: Int): Boolean {
        val children = dir.listFiles() ?: return false
        var allEmpty = true
        for (c in children) {
            if (!c.isDirectory || c.name.startsWith(".") || (depth == 0 && c.name == "Android")) {
                allEmpty = false; continue
            }
            if (!collectEmpty(c, out, depth + 1)) allEmpty = false
        }
        if (!allEmpty || depth == 0) return allEmpty
        if (depth == 1 && dir.name in PROTECTED_TOP) return false
        out += dir
        return true
    }

    private fun confirmDelete(empties: List<File>) {
        if (empties.isEmpty()) { statusText.text = "✓ לא נמצאו תיקיות ריקות."; return }
        AlertDialog.Builder(this)
            .setTitle("נמצאו ${empties.size} תיקיות ריקות")
            .setMessage("למחוק אותן? פעולה זו אינה הפיכה.")
            .setPositiveButton("מחק") { _, _ ->
                updateButtons(true)
                Thread {
                    val deleted = empties.count { it.delete() }
                    runOnUiThread {
                        statusText.text = "✓ נמחקו $deleted תיקיות ריקות."
                        updateButtons(false)
                    }
                }.start()
            }
            .setNegativeButton("ביטול", null).show()
    }

    // ---------- עזר ----------

    private fun normalize(s: String) =
        s.lowercase().replace(Regex("[\"״'׳]"), "").replace(Regex("[_\\-.]+"), " ") + " "

    private fun containsAny(text: String, words: List<String>) = words.any { text.contains(it) }

    // האות הראשונה של שם הזמר (אותיות סופיות הופכות לרגילות). כל השאר: "אחר"
    private fun letterOf(artist: String): String {
        if (artist == UNKNOWN_ARTIST) return "אחר"
        val c = artist.trim().firstOrNull() ?: return "אחר"
        val fixed = when (c) { 'ך' -> 'כ'; 'ם' -> 'מ'; 'ן' -> 'נ'; 'ף' -> 'פ'; 'ץ' -> 'צ'; else -> c }
        return if (fixed in 'א'..'ת') fixed.toString() else "אחר"
    }

    private fun sanitize(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.')

    private fun cleanName(raw: String?): String {
        if (raw.isNullOrBlank() || raw == MediaStore.UNKNOWN_STRING || raw == "<unknown>") return UNKNOWN_ARTIST
        var name: String = raw
        CUT_REGEX.find(name)?.let { name = name.substring(0, it.range.first) }
        return sanitize(name).ifBlank { UNKNOWN_ARTIST }
    }
}
