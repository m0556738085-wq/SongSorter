# -*- coding: utf-8 -*-
"""לוגיקת סידור השירים (ללא ממשק): סריקה, תעתיק, סידור, כפולים ותיקיות ריקות."""
import hashlib
import os
import re
import shutil

import mutagen

UNKNOWN_ARTIST = "זמר לא ידוע"
AUDIO_EXT = {".mp3", ".m4a", ".flac", ".wav", ".ogg", ".aac", ".wma", ".opus", ".amr", ".m4b"}
IMG_EXT = {".jpg", ".jpeg", ".png", ".webp"}
COVER_NAMES = {"cover", "folder", "front", "album", "albumart", "albumartsmall",
               "albumartlarge", "artwork", "thumb", "cover art"}
SKIP_DIRS = {"android", "whatsapp", "$recycle.bin", "system volume information"}
PROTECTED_TOP = {"dcim", "pictures", "music", "movies", "download", "downloads", "documents",
                 "alarms", "notifications", "ringtones", "podcasts", "audiobooks", "android"}

MEDLEY_WORDS = ["מחרוזת", "מחרוזות", "medley", "מדלי"]
HOLIDAY_WORDS = ["חגים", "חג ", "חג-", "פורים", "פסח", "סוכות", "שבועות", "חנוכה", "ראש השנה",
                 "יום כיפור", "שמחת תורה", "לג בעומר", "טו בשבט", "ימים נוראים", "סליחות",
                 "ספירת העומר", "תשעה באב", "בין המצרים"]
LOUD_WORDS = ["סוער", "סוערת", "סוערות", "מסעיר", "בוער"]
RHYTHM_WORDS = ["קצבי", "קצבית", "קצביים", "ריקודים", "מחולות", "שמח"]
QUIET_WORDS = ["שקט", "שקטה", "שקטות", "רגוע", "רגועה", "איטי", "איטית", "איטיים"]

# חותך כל מה שאחרי הזמר הראשון (מקף, סוגריים, פסיק, &, +, feat, "ו")
CUT_REGEX = re.compile(
    r"\s+[-–—]\s+|\s*[(\[{<]|\s*[,;/|]\s*|\s+[&+]\s+|\s+(?:feat\.?|ft\.?|featuring)\s+|\s+עם\s+|\s+ו\s+",
    re.IGNORECASE)

# ---------------------------------------------------------------- תעתיק
_DICT = {
    "avraham": "אברהם", "abraham": "אברהם", "avi": "אבי", "moshe": "משה", "moses": "משה",
    "yaakov": "יעקב", "yaacov": "יעקב", "jacob": "יעקב", "yitzchak": "יצחק", "yitzhak": "יצחק",
    "isaac": "יצחק", "shlomo": "שלמה", "solomon": "שלמה", "david": "דוד", "dovid": "דוד",
    "yossi": "יוסי", "yosef": "יוסף", "joseph": "יוסף", "mordechai": "מרדכי", "benny": "בני",
    "beni": "בני", "mendy": "מענדי", "menachem": "מנחם", "meir": "מאיר", "shmuel": "שמואל",
    "samuel": "שמואל", "uri": "אורי", "ari": "ארי", "eli": "אלי", "eliyahu": "אליהו",
    "yehuda": "יהודה", "yehudah": "יהודה", "israel": "ישראל", "yisrael": "ישראל",
    "daniel": "דניאל", "dan": "דן", "noam": "נועם", "nachman": "נחמן", "chaim": "חיים",
    "haim": "חיים", "motti": "מוטי", "motty": "מוטי", "shuli": "שולי", "yaniv": "יניב",
    "yoel": "יואל", "shimon": "שמעון", "simon": "שמעון", "aharon": "אהרן", "aaron": "אהרן",
    "ephraim": "אפרים", "efraim": "אפרים", "gad": "גד", "elad": "אלעד", "itzik": "איציק",
    "ido": "עידו", "omer": "עומר", "ohad": "אוהד", "nissim": "נסים", "refael": "רפאל",
    "rafael": "רפאל", "michael": "מיכאל", "gabriel": "גבריאל", "yoni": "יוני", "dudu": "דודו",
    "fried": "פריד", "friedman": "פרידמן", "schwartz": "שוורץ", "shwartz": "שוורץ",
    "katz": "כץ", "levi": "לוי", "cohen": "כהן", "kohen": "כהן", "klein": "קליין",
    "stern": "שטרן", "weiss": "וייס", "gold": "גולד", "rubin": "רובין", "berger": "ברגר",
    "band": "להקת", "choir": "מקהלת", "boys": "בנים", "orchestra": "תזמורת",
    "shabbat": "שבת", "shalom": "שלום", "medley": "מחרוזת", "hallel": "הלל", "baruch": "ברוך",
    "hashem": "השם", "olam": "עולם", "ata": "אתה", "ani": "אני", "yeshua": "ישועה",
    "love": "אהבה", "heart": "לב", "soul": "נשמה", "home": "בית", "mother": "אמא",
    "father": "אבא", "king": "מלך", "light": "אור", "peace": "שלום", "song": "שיר",
    "songs": "שירים", "wedding": "חתונה", "dance": "ריקוד", "the": "", "and": "ו",
    "live": "בהופעה", "remix": "רמיקס", "acoustic": "אקוסטי", "feat": "עם", "ft": "עם",
}
_DIGRAPHS = [("tch", "צ'"), ("sch", "ש"), ("sh", "ש"), ("ch", "ח"), ("kh", "ח"), ("tz", "צ"),
             ("ts", "צ"), ("th", "ת"), ("ph", "פ"), ("ck", "ק"), ("ee", "י"), ("oo", "ו"),
             ("ou", "ו"), ("ai", "י"), ("ay", "י"), ("ei", "י"), ("ey", "י"), ("ie", "י"),
             ("qu", "קו"), ("gh", "ג")]
_CONS = {"b": "ב", "d": "ד", "f": "פ", "g": "ג", "h": "ה", "j": "ג'", "k": "ק", "l": "ל",
         "m": "מ", "n": "נ", "p": "פ", "q": "ק", "r": "ר", "s": "ס", "t": "ט", "v": "ו",
         "w": "ו", "x": "קס", "z": "ז", "y": "י"}
_FINAL = {"כ": "ך", "מ": "ם", "נ": "ן", "פ": "ף", "צ": "ץ"}


def _is_latin(c):
    return ("a" <= c <= "z") or ("A" <= c <= "Z")


def _worth_translating(name):
    """שם קובץ מתורגם רק אם יש בו מילה באנגלית של 3 אותיות ומעלה (לא a1, x5 וכד')."""
    return re.search(r"[A-Za-z]{3,}", name) is not None


def has_latin(s):
    return any(_is_latin(c) for c in s)


def _translit(w):
    out, i = [], 0
    while i < len(w):
        dg = next((d for d in _DIGRAPHS if w.startswith(d[0], i)), None)
        if dg:
            out.append(dg[1]); i += len(dg[0]); continue
        c = w[i]
        at_start, at_end = i == 0, i == len(w) - 1
        if c in "ae":
            if at_start:
                out.append("א")
            elif at_end and c == "a":
                out.append("ה")
        elif c == "i":
            out.append("אי" if at_start else "י")
        elif c in "ou":
            out.append("או" if at_start else "ו")
        elif c == "c":
            out.append("ס" if i + 1 < len(w) and w[i + 1] in "eiy" else "ק")
        else:
            out.append(_CONS.get(c, c))
        i += 1
    s = re.sub(r"(.)\1+", r"\1", "".join(out))
    return s[:-1] + _FINAL.get(s[-1], s[-1]) if s else s


def to_hebrew(s):
    res, i = [], 0
    while i < len(s):
        if _is_latin(s[i]):
            j = i
            while j < len(s) and _is_latin(s[j]):
                j += 1
            w = s[i:j].lower()
            res.append(_DICT[w] if w in _DICT else _translit(w))
            i = j
        else:
            res.append(s[i]); i += 1
    return re.sub(r"\s+", " ", "".join(res)).strip()


# ---------------------------------------------------------------- עזרים
def sanitize(s):
    s = re.sub(r'[\\/:*?"<>|]', "_", s).strip()
    return s.rstrip(". ")


def clean_name(raw):
    if not raw or not raw.strip() or raw.strip().lower() in ("<unknown>", "unknown"):
        return UNKNOWN_ARTIST
    m = CUT_REGEX.search(raw)
    name = raw[:m.start()] if m else raw
    return sanitize(name) or UNKNOWN_ARTIST


def normalize(s):
    s = s.lower()
    s = re.sub(r'["״\'׳]', "", s)
    s = re.sub(r"[_\-.]+", " ", s)
    return s + " "


def contains_any(text, words):
    return any(w in text for w in words)


def mood_of(t):
    if contains_any(t, HOLIDAY_WORDS): return "חגים"
    if contains_any(t, LOUD_WORDS): return "סוערים"
    if contains_any(t, RHYTHM_WORDS): return "קצביים"
    if contains_any(t, QUIET_WORDS): return "רגועים"
    return None


def letter_of(artist):
    if artist == UNKNOWN_ARTIST:
        return "אחר"
    a = artist.strip()
    if not a:
        return "אחר"
    c = {"ך": "כ", "ם": "מ", "ן": "נ", "ף": "פ", "ץ": "צ"}.get(a[0], a[0])
    return c if "א" <= c <= "ת" else "אחר"


class Song:
    def __init__(self, path, artist, medley, mood, new_name, unknown):
        self.path, self.artist, self.medley = path, artist, medley
        self.mood, self.new_name, self.unknown = mood, new_name, unknown


def read_tags(path):
    """מחזיר (artist, title, album) או None לשדות חסרים."""
    tags = None
    try:
        f = mutagen.File(path, easy=True)
        tags = f.tags if f is not None else None
    except Exception:
        tags = None
    if tags is None:
        try:
            from mutagen.easyid3 import EasyID3
            tags = EasyID3(path)
        except Exception:
            return None, None, None

    def first(key):
        try:
            v = tags.get(key)
            return str(v[0]) if v else None
        except Exception:
            return None
    return first("artist") or first("albumartist"), first("title"), first("album")


# ---------------------------------------------------------------- סריקה
def scan(root, translate, progress=None):
    files = []
    for dp, dns, fns in os.walk(root):
        dns[:] = [d for d in dns if not d.startswith(".") and d.lower() not in SKIP_DIRS]
        for fn in fns:
            if os.path.splitext(fn)[1].lower() in AUDIO_EXT:
                files.append(os.path.join(dp, fn))
    songs, artist_ex, title_ex = [], {}, []
    for i, path in enumerate(files):
        artist_raw, title, album = read_tags(path)
        raw = clean_name(artist_raw)
        unknown = raw == UNKNOWN_ARTIST
        artist = raw
        if translate and not unknown and has_latin(raw):
            artist = sanitize(to_hebrew(raw)) or raw
            artist_ex[raw] = artist
        fname = os.path.basename(path)
        text = normalize(" ".join([title or "", fname, album or ""]))
        medley = contains_any(text, MEDLEY_WORDS) or (" " + text).find(" סט ") >= 0
        new_name = None
        if translate and _worth_translating(fname):
            base, ext = os.path.splitext(fname)
            heb = sanitize(to_hebrew(base.replace("_", " ")))
            if heb and heb != base:
                new_name = heb + ext
                title_ex.append((base, heb))
        songs.append(Song(path, artist, medley, mood_of(text), new_name, unknown))
        if progress and i % 20 == 0:
            progress(i + 1, len(files))
    return songs, artist_ex, title_ex


def rel_dir(s, mode, medley_sub):
    by_artist = "%s/%s" % (letter_of(s.artist), s.artist)
    if mode == 0:
        return "זמרים/" + by_artist
    if mode == 1:
        if s.medley:
            return "מחרוזות/" + (by_artist if medley_sub == 0 else (s.mood or "לא מסווג"))
        return "שירים בודדים/" + by_artist
    return s.mood or ("זמרים/" + by_artist)


# ---------------------------------------------------------------- העברה
def _unique(directory, name):
    base, ext = os.path.splitext(name)
    p, i = os.path.join(directory, name), 1
    while os.path.exists(p):
        p = os.path.join(directory, "%s (%d)%s" % (base, i, ext)); i += 1
    return p


def _is_cover(path):
    if not os.path.isfile(path):
        return False
    base, ext = os.path.splitext(os.path.basename(path))
    if ext.lower() not in IMG_EXT:
        return False
    b = base.lower()
    return b in COVER_NAMES or b.startswith("albumart")


def execute_plan(plan, root, progress=None):
    """plan: רשימת (Song, יחסי). מחזיר (הועברו, נכשלו, רשימת שגיאות)."""
    moved = failed = 0
    errors, copied, src_dirs = [], set(), set()
    for i, (s, rel) in enumerate(plan):
        try:
            src_dir = os.path.dirname(s.path)
            dest_dir = os.path.join(root, *rel.split("/"))
            os.makedirs(dest_dir, exist_ok=True)
            name = s.new_name or os.path.basename(s.path)
            if os.path.normcase(src_dir) == os.path.normcase(dest_dir) and name == os.path.basename(s.path):
                moved += 1
            else:
                dest = _unique(dest_dir, name)
                shutil.move(s.path, dest)
                moved += 1
                if os.path.normcase(src_dir) != os.path.normcase(dest_dir):
                    src_dirs.add(src_dir)
                    key = (os.path.normcase(src_dir), os.path.normcase(dest_dir))
                    if key not in copied:
                        copied.add(key)
                        for fn in os.listdir(src_dir):
                            fp = os.path.join(src_dir, fn)
                            if _is_cover(fp) and not os.path.exists(os.path.join(dest_dir, fn)):
                                try:
                                    shutil.copy2(fp, os.path.join(dest_dir, fn))
                                except Exception:
                                    pass
        except Exception as e:  # noqa
            failed += 1
            errors.append("%s: %s" % (os.path.basename(s.path), e))
        if progress and i % 10 == 0:
            progress(i + 1, len(plan))
    # אם לא נשארו שירים בתיקייה המקורית, תמונות האלבום המקוריות נמחקות (הועברו)
    for d in src_dirs:
        try:
            left = any(os.path.splitext(f)[1].lower() in AUDIO_EXT for f in os.listdir(d))
            if not left:
                for fn in os.listdir(d):
                    fp = os.path.join(d, fn)
                    if _is_cover(fp):
                        os.remove(fp)
        except Exception:
            pass
    return moved, failed, errors


# ---------------------------------------------------------------- כפולים
def _md5(path):
    h = hashlib.md5()
    try:
        with open(path, "rb") as f:
            for chunk in iter(lambda: f.read(1 << 16), b""):
                h.update(chunk)
        return h.hexdigest()
    except Exception:
        return "err:" + path


def find_duplicates(root, progress=None):
    """מחזיר (רשימת קבצים למחיקה, בייטים שייחסכו). נשאר עותק אחד: הנתיב הקצר ביותר."""
    by_size = {}
    for dp, dns, fns in os.walk(root):
        dns[:] = [d for d in dns if not d.startswith(".") and d.lower() not in SKIP_DIRS]
        for fn in fns:
            if os.path.splitext(fn)[1].lower() in AUDIO_EXT:
                p = os.path.join(dp, fn)
                try:
                    by_size.setdefault(os.path.getsize(p), []).append(p)
                except OSError:
                    pass
    groups = [(sz, g) for sz, g in by_size.items() if len(g) > 1]
    to_delete, saved, done = [], 0, 0
    for sz, g in groups:
        by_hash = {}
        for p in g:
            by_hash.setdefault(_md5(p), []).append(p)
        for same in by_hash.values():
            if len(same) > 1:
                same.sort(key=lambda p: (len(p), p))
                for p in same[1:]:
                    to_delete.append(p); saved += sz
        done += 1
        if progress:
            progress(done, len(groups))
    return to_delete, saved


def delete_files(paths):
    n = 0
    for p in paths:
        try:
            os.remove(p); n += 1
        except Exception:
            pass
    return n


# ---------------------------------------------------------------- תיקיות ריקות
def find_empty_dirs(root):
    """תיקיות ריקות (כולל תיקיות שיש בהן רק ריקות), מסודרות מהפנים החוצה."""
    out = []

    def walk(d, depth):
        try:
            entries = os.listdir(d)
        except OSError:
            return False
        all_empty = True
        for e in entries:
            p = os.path.join(d, e)
            if (not os.path.isdir(p) or e.startswith(".") or e.lower() in SKIP_DIRS
                    or os.path.islink(p)):
                all_empty = False; continue
            if not walk(p, depth + 1):
                all_empty = False
        if not all_empty or depth == 0:
            return all_empty
        if depth == 1 and os.path.basename(d).lower() in PROTECTED_TOP:
            return False
        out.append(d)
        return True

    walk(root, 0)
    return out


def delete_dirs(dirs):
    n = 0
    for d in dirs:
        try:
            os.rmdir(d); n += 1
        except Exception:
            pass
    return n
