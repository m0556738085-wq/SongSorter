# -*- coding: utf-8 -*-
"""סדרן השירים: גרסת Windows (ממשק)."""
import os
import queue
import threading
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

import core

BG, CARD, CHIP = "#F4F5FB", "#FFFFFF", "#EEF0FA"
PRIMARY, DARK = "#4F46E5", "#3730A3"
INK, MUTED = "#1F2330", "#6B7280"
DANGER, OK, AMBER = "#DC2626", "#059669", "#D97706"
RLM = "\u200f"  # מאלץ כיווניות מימין לשמאל בשורות עם עברית

MODE_NAMES = ["לפי זמרים", "מחרוזות ובודדים", "לפי סוג"]
SUB_NAMES = ["מחרוזות לפי זמר", "מחרוזות לפי סוג"]
MODE_DESC = [
    "זמרים ← אות ← שם הזמר. כל השירים (כולל מחרוזות וסטים) לפי זמר.",
    "מחרוזות וסטים בנפרד משירים בודדים. שירים בודדים לפי זמר. את המחרוזות בוחרים למטה.",
    "רגועים, סוערים, קצביים וחגים (לפי מילים בשם השיר). כל השאר לפי זמרים.",
]


class AskDialog(tk.Toplevel):
    """חלון לשיר בלי שם זמר: אישור / דלג / החל על כולם."""

    def __init__(self, parent, title, filename):
        super().__init__(parent)
        self.title(title)
        self.configure(bg=CARD, padx=20, pady=16)
        self.result = ("cancel", None)
        self.resizable(False, False)
        tk.Label(self, text=RLM + "לשיר הזה אין שם זמר:", bg=CARD, fg=INK,
                 font=("Segoe UI", 11, "bold"), anchor="e").pack(fill="x")
        tk.Label(self, text=filename, bg=CARD, fg=MUTED, font=("Segoe UI", 10),
                 wraplength=420, anchor="e", justify="right").pack(fill="x", pady=(2, 10))
        tk.Label(self, text=RLM + "שם זמר או שם תקייה:", bg=CARD, fg=INK,
                 font=("Segoe UI", 10), anchor="e").pack(fill="x")
        self.entry = tk.Entry(self, font=("Segoe UI", 12), justify="right", width=36)
        self.entry.pack(fill="x", pady=(2, 12))
        self.entry.focus_set()
        row = tk.Frame(self, bg=CARD)
        row.pack(fill="x")
        for text, action, color in (("אישור", "ok", PRIMARY), ("דלג", "skip", MUTED),
                                    ("החל על כולם", "all", AMBER)):
            tk.Button(row, text=text, bg=color, fg="white", relief="flat", font=("Segoe UI", 10, "bold"),
                      padx=12, pady=6, cursor="hand2",
                      command=lambda a=action: self.finish(a)).pack(side="right", padx=4)
        self.bind("<Return>", lambda e: self.finish("ok"))
        self.protocol("WM_DELETE_WINDOW", lambda: self.finish("cancel"))
        self.transient(parent)
        self.grab_set()
        self.wait_window()

    def finish(self, action):
        self.result = (action, self.entry.get().strip())
        self.destroy()


class App:
    def __init__(self, root):
        self.root = root
        root.title("סדרן השירים")
        root.geometry("780x860")
        root.minsize(680, 640)
        root.configure(bg=BG)
        self.q = queue.Queue()
        self.folder = tk.StringVar()
        self.translate = tk.BooleanVar(value=True)
        self.mode = 0
        self.sub = 0
        self.songs = []
        self.artist_ex = {}
        self.title_ex = []
        self.scan_root = None
        self.scanned = False
        self.build_ui()
        self.refresh_chips()
        self.refresh_buttons()
        self.poll()

    # ---------- בניית הממשק ----------
    def card(self, parent, title):
        f = tk.Frame(parent, bg=CARD, highlightthickness=1, highlightbackground="#E5E7EB")
        f.pack(fill="x", pady=6)
        tk.Label(f, text=RLM + title, bg=CARD, fg=INK, font=("Segoe UI", 12, "bold"),
                 anchor="e").pack(fill="x", padx=14, pady=(10, 4))
        return f

    def button(self, parent, text, color, command):
        return tk.Button(parent, text=text, bg=color, fg="white", activebackground=DARK,
                         activeforeground="white", relief="flat", font=("Segoe UI", 11, "bold"),
                         pady=9, cursor="hand2", command=command, disabledforeground="#E5E7EB")

    def chip_row(self, parent, names, on_pick):
        row = tk.Frame(parent, bg=CARD)
        labels = []
        for i, n in enumerate(names):
            lab = tk.Label(row, text=n, font=("Segoe UI", 11, "bold"), bg=CHIP, fg=INK,
                           padx=10, pady=8, cursor="hand2")
            lab.pack(side="right", expand=True, fill="x", padx=3)
            lab.bind("<Button-1>", lambda e, i=i: on_pick(i))
            labels.append(lab)
        return row, labels

    def build_ui(self):
        header = tk.Frame(self.root, bg=PRIMARY)
        header.pack(fill="x")
        tk.Label(header, text="סדרן השירים", bg=PRIMARY, fg="white",
                 font=("Segoe UI", 26, "bold"), anchor="e").pack(fill="x", padx=24, pady=(18, 0))
        tk.Label(header, text=RLM + "מסדר את המוזיקה לתקיות לפי זמרים, מחרוזות וסוגים", bg=PRIMARY,
                 fg="#DDE0FF", font=("Segoe UI", 11), anchor="e").pack(fill="x", padx=24, pady=(0, 16))

        body = tk.Frame(self.root, bg=BG)
        body.pack(fill="both", expand=True, padx=16, pady=6)

        # תיקייה
        c1 = self.card(body, "איזו תיקייה לסדר? (אפשר לבחור גם כרטיס זיכרון)")
        row = tk.Frame(c1, bg=CARD)
        row.pack(fill="x", padx=14, pady=(0, 12))
        tk.Button(row, text="בחר...", bg=PRIMARY, fg="white", relief="flat", padx=14, pady=5,
                  font=("Segoe UI", 10, "bold"), cursor="hand2",
                  command=self.pick_folder).pack(side="right", padx=(8, 0))
        tk.Entry(row, textvariable=self.folder, font=("Segoe UI", 11), justify="left").pack(
            side="right", fill="x", expand=True, ipady=4)

        # אופן סידור
        c2 = self.card(body, "איך לסדר?")
        self.mode_row, self.mode_labels = self.chip_row(c2, MODE_NAMES, self.pick_mode)
        self.mode_row.pack(fill="x", padx=11, pady=(0, 6))
        self.sub_row, self.sub_labels = self.chip_row(c2, SUB_NAMES, self.pick_sub)
        self.desc = tk.Label(c2, text="", bg=CARD, fg=MUTED, font=("Segoe UI", 10), anchor="e",
                             justify="right", wraplength=700)
        self.desc.pack(fill="x", padx=14, pady=(2, 4))
        tk.Checkbutton(c2, text=RLM + "תרגם שמות מאנגלית לעברית (זמרים ושירים)", variable=self.translate,
                       bg=CARD, activebackground=CARD, fg=INK, font=("Segoe UI", 11),
                       anchor="e").pack(fill="x", padx=14, pady=(2, 10))

        # פעולות
        c3 = self.card(body, "סריקה וסידור")
        self.actions_row = tk.Frame(c3, bg=CARD)
        self.actions_row.pack(fill="x", padx=14, pady=(0, 8))
        self.sort_btn = self.button(self.actions_row, "סדר לתקיות", OK, self.do_sort)
        self.sort_btn.pack(side="right", expand=True, fill="x", padx=(6, 0))
        self.scan_btn = self.button(self.actions_row, "סרוק שירים", PRIMARY, self.do_scan)
        self.scan_btn.pack(side="right", expand=True, fill="x")
        self.unknown_btn = self.button(c3, "בחר תקייה לשירים ללא זמר", AMBER, self.resolve_unknown)

        # ניקוי
        c4 = self.card(body, "ניקוי")
        tk.Label(c4, text=RLM + "כפולים: נמחקים העותקים הנוספים ונשאר אחד. תיקיות ריקות: נמחקות.",
                 bg=CARD, fg=MUTED, font=("Segoe UI", 10), anchor="e").pack(fill="x", padx=14)
        row4 = tk.Frame(c4, bg=CARD)
        row4.pack(fill="x", padx=14, pady=(6, 12))
        self.empty_btn = self.button(row4, "מחק תיקיות ריקות", DANGER, self.do_empty)
        self.empty_btn.pack(side="right", expand=True, fill="x", padx=(6, 0))
        self.dup_btn = self.button(row4, "מחק שירים כפולים", DANGER, self.do_dups)
        self.dup_btn.pack(side="right", expand=True, fill="x")
        self.buttons = [self.scan_btn, self.sort_btn, self.unknown_btn, self.empty_btn, self.dup_btn]

        # התקדמות ופלט
        self.bar = ttk.Progressbar(body, mode="determinate")
        self.bar.pack(fill="x", pady=(8, 4))
        frame = tk.Frame(body, bg=BG)
        frame.pack(fill="both", expand=True)
        sb = tk.Scrollbar(frame)
        sb.pack(side="left", fill="y")
        self.out = tk.Text(frame, height=9, font=("Segoe UI", 11), wrap="word", bg=CARD, fg=INK,
                           relief="flat", yscrollcommand=sb.set, state="disabled", padx=10, pady=8)
        self.out.pack(side="right", fill="both", expand=True)
        sb.config(command=self.out.yview)
        self.out.tag_configure("r", justify="right")

    # ---------- עזרים ----------
    def set_text(self, s):
        self.out.config(state="normal")
        self.out.delete("1.0", "end")
        self.out.insert("end", "\n".join(RLM + ln for ln in s.split("\n")), "r")
        self.out.config(state="disabled")

    def refresh_chips(self):
        for labels, selected in ((self.mode_labels, self.mode), (self.sub_labels, self.sub)):
            for i, lab in enumerate(labels):
                lab.config(bg=PRIMARY if i == selected else CHIP, fg="white" if i == selected else INK)
        if self.mode == 1:
            self.sub_row.pack(fill="x", padx=11, pady=(0, 6), after=self.mode_row)
        else:
            self.sub_row.pack_forget()
        self.desc.config(text=RLM + MODE_DESC[self.mode])
        if self.songs:
            self.render_details()

    def pick_mode(self, i):
        self.mode = i
        self.refresh_chips()

    def pick_sub(self, i):
        self.sub = i
        self.refresh_chips()

    def refresh_buttons(self, busy=False):
        state = "disabled" if busy else "normal"
        for b in self.buttons:
            b.config(state=state)
        if not busy and not self.songs:
            self.sort_btn.config(state="disabled")

    def pick_folder(self):
        d = filedialog.askdirectory(title="בחר תיקייה או כרטיס זיכרון")
        if d:
            self.folder.set(os.path.normpath(d))

    def get_folder(self):
        p = self.folder.get().strip()
        if not p or not os.path.isdir(p):
            messagebox.showwarning("סדרן השירים", "בחר קודם תיקייה (כפתור \"בחר...\").")
            return None
        return p

    # ---------- הרצה ברקע ----------
    def progress_cb(self, i, n):
        self.q.put(("progress", i, n))

    def run_bg(self, fn, done):
        self.refresh_buttons(busy=True)
        self.bar.config(value=0, maximum=1)

        def work():
            try:
                self.q.put(("done", done, fn(), None))
            except Exception as e:  # noqa
                self.q.put(("done", done, None, e))
        threading.Thread(target=work, daemon=True).start()

    def poll(self):
        try:
            while True:
                item = self.q.get_nowait()
                if item[0] == "progress":
                    self.bar.config(maximum=max(item[2], 1), value=item[1])
                else:
                    _, done, res, err = item
                    self.refresh_buttons(busy=False)
                    if err is not None:
                        self.set_text("שגיאה: %s" % err)
                    else:
                        done(res)
        except queue.Empty:
            pass
        self.root.after(100, self.poll)

    # ---------- סריקה ----------
    def do_scan(self):
        folder = self.get_folder()
        if not folder:
            return
        self.scan_root = folder
        tr = self.translate.get()
        self.set_text("סורק...")
        self.run_bg(lambda: core.scan(folder, tr, self.progress_cb), self.show_scan)

    def show_scan(self, res):
        self.songs, self.artist_ex, self.title_ex = res
        self.scanned = True
        self.render_details()
        self.refresh_buttons()

    def render_details(self):
        unknown = sum(1 for s in self.songs if s.unknown)
        if unknown:
            self.unknown_btn.pack(fill="x", padx=14, pady=(0, 12), after=self.actions_row)
        else:
            self.unknown_btn.pack_forget()
        if not self.songs:
            self.set_text("לא נמצאו שירים בתיקייה שנבחרה." if self.scanned else "")
            return
        groups = {}
        for s in self.songs:
            top = core.rel_dir(s, self.mode, self.sub).split("/")[0]
            groups[top] = groups.get(top, 0) + 1
        artists = len({s.artist for s in self.songs})
        medleys = sum(1 for s in self.songs if s.medley)
        lines = ["נמצאו %d שירים, %d זמרים, %d מחרוזות." % (len(self.songs), artists, medleys),
                 "", "יועברו לתקיות בתוך התיקייה שבחרת:"]
        for top, n in sorted(groups.items(), key=lambda kv: -kv[1]):
            lines.append("  • %s: %d" % (top, n))
        if unknown:
            lines += ["", "%d שירים בלי שם זמר. אפשר לבחור להם תקייה." % unknown]
        if self.artist_ex or self.title_ex:
            lines += ["", "יתורגמו לעברית: %d שמות זמרים, %d שמות שירים" % (len(self.artist_ex), len(self.title_ex))]
        self.set_text("\n".join(lines))

    # ---------- שירים בלי זמר ----------
    def resolve_unknown(self):
        todo = [s for s in self.songs if s.unknown]
        for i, s in enumerate(todo):
            d = AskDialog(self.root, "שיר %d מתוך %d" % (i + 1, len(todo)), os.path.basename(s.path))
            action, name = d.result
            if action == "cancel":
                break
            if action == "ok" and name:
                self.assign(s, name)
            elif action == "all" and name:
                for t in todo[i:]:
                    self.assign(t, name)
                break
        self.render_details()

    @staticmethod
    def assign(song, name):
        n = core.sanitize(name)
        if n:
            song.artist, song.unknown = n, False

    # ---------- סידור ----------
    def do_sort(self):
        if not self.songs or not self.scan_root:
            return
        plan = [(s, core.rel_dir(s, self.mode, self.sub)) for s in self.songs]
        sample = [("%s  ←  %s" % kv) for kv in list(self.artist_ex.items())[:6]]
        sample += [("%s  ←  %s" % kv) for kv in self.title_ex[:6]]
        msg = ("יועברו %d שירים לתקיות בתוך:\n%s\n\nיחד עם תמונות האלבום שלהם. הפעולה אינה הפיכה."
               % (len(plan), self.scan_root))
        if sample:
            msg += "\n\nדוגמאות לתרגום (התעתיק אוטומטי ויכול להיות לא מדויק):\n" + "\n".join(sample)
        if not messagebox.askyesno("אישור סידור", msg + "\n\nלהמשיך?"):
            return
        root = self.scan_root
        self.set_text("מעביר שירים...")
        self.run_bg(lambda: core.execute_plan(plan, root, self.progress_cb), self.after_sort)

    def after_sort(self, res):
        moved, failed, errors = res
        text = "✓ הסתיים. הועברו %d שירים" % moved + (", %d נכשלו" % failed if failed else "")
        text += ".\nמומלץ עכשיו ללחוץ על \"מחק תיקיות ריקות\"."
        if errors:
            text += "\n\nשגיאות ראשונות:\n" + "\n".join(errors[:5])
        self.songs, self.scanned = [], False
        self.render_details()
        self.set_text(text)
        self.refresh_buttons()

    # ---------- כפולים ----------
    def do_dups(self):
        folder = self.get_folder()
        if not folder:
            return
        self.set_text("מחפש שירים כפולים... (עשוי לקחת זמן)")
        self.run_bg(lambda: core.find_duplicates(folder, self.progress_cb), self.confirm_dups)

    def confirm_dups(self, res):
        dups, saved = res
        if not dups:
            self.set_text("✓ לא נמצאו שירים כפולים.")
            return
        self.set_text("")
        if messagebox.askyesno("שירים כפולים", "נמצאו %d עותקים כפולים. יימחקו העותקים הנוספים ויישאר "
                               "עותק אחד מכל שיר (חיסכון של %.1f MB). פעולה זו אינה הפיכה.\n\nלמחוק?"
                               % (len(dups), saved / 1048576.0)):
            self.run_bg(lambda: core.delete_files(dups), self.after_dups)

    def after_dups(self, n):
        self.songs, self.scanned = [], False
        self.render_details()
        self.set_text("✓ נמחקו %d עותקים כפולים." % n)
        self.refresh_buttons()

    # ---------- תיקיות ריקות ----------
    def do_empty(self):
        folder = self.get_folder()
        if not folder:
            return
        self.set_text("מחפש תיקיות ריקות...")
        self.run_bg(lambda: core.find_empty_dirs(folder), self.confirm_empty)

    def confirm_empty(self, dirs):
        if not dirs:
            self.set_text("✓ לא נמצאו תיקיות ריקות.")
            return
        self.set_text("")
        if messagebox.askyesno("תיקיות ריקות", "נמצאו %d תיקיות ריקות. למחוק אותן? פעולה זו אינה הפיכה."
                               % len(dirs)):
            self.run_bg(lambda: core.delete_dirs(dirs),
                        lambda n: self.set_text("✓ נמחקו %d תיקיות ריקות." % n))


def main():
    root = tk.Tk()
    App(root)
    root.mainloop()


if __name__ == "__main__":
    main()
