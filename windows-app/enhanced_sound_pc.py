import json
import os
import threading
import urllib.parse
import urllib.request
import tkinter as tk
from tkinter import ttk

APP_NAME = "Enhanced Sound — ПК"
CONFIG_DIR = os.path.join(os.environ.get("APPDATA", os.path.expanduser("~")), "EnhancedSoundPC")
CONFIG_FILE = os.path.join(CONFIG_DIR, "settings.json")
DEFAULT_URL = "http://127.0.0.1:8000"
BG, PANEL, PURPLE, TEXT, MUTED = "#100B18", "#1B1326", "#7C3AED", "#F7F1FF", "#B7BDC6"


class EnhancedSoundPC(tk.Tk):
    def __init__(self):
        super().__init__()
        self.title(APP_NAME)
        self.geometry("920x680")
        self.minsize(760, 560)
        self.configure(bg=BG)
        self.config_data = self.load_config()
        self.build_shell()
        self.show_home()

    def load_config(self):
        try:
            with open(CONFIG_FILE, "r", encoding="utf-8") as f:
                d = json.load(f)
            return {"server_url": d.get("server_url", DEFAULT_URL), "local_token": d.get("local_token", "")}
        except (OSError, ValueError, TypeError):
            return {"server_url": DEFAULT_URL, "local_token": ""}

    def save_config(self):
        os.makedirs(CONFIG_DIR, exist_ok=True)
        with open(CONFIG_FILE, "w", encoding="utf-8") as f:
            json.dump(self.config_data, f, ensure_ascii=False, indent=2)

    def build_shell(self):
        s = ttk.Style(self)
        s.theme_use("clam")
        s.configure("TFrame", background=BG)
        s.configure("Panel.TFrame", background=PANEL)
        s.configure("TLabel", background=BG, foreground=TEXT, font=("Segoe UI", 10))
        s.configure("Muted.TLabel", background=BG, foreground=MUTED, font=("Segoe UI", 10))
        s.configure("Title.TLabel", background=BG, foreground=TEXT, font=("Segoe UI", 23, "bold"))
        s.configure("Card.TButton", background=PANEL, foreground=TEXT, font=("Segoe UI", 12, "bold"), padding=18)
        s.map("Card.TButton", background=[("active", "#302044")])
        s.configure("Primary.TButton", background=PURPLE, foreground="white", font=("Segoe UI", 10, "bold"), padding=10)
        s.map("Primary.TButton", background=[("active", "#6D28D9")])
        s.configure("TEntry", fieldbackground="#241832", foreground=TEXT, insertcolor=TEXT, padding=8)
        header = ttk.Frame(self)
        header.pack(fill="x", padx=28, pady=(22, 8))
        ttk.Label(header, text="ENHANCED SOUND", style="Title.TLabel").pack(anchor="w")
        ttk.Label(header, text="ПК-ВЕРСИЯ  •  БЕЗ МУЗЫКАЛЬНОГО ПЛЕЕРА", style="Muted.TLabel").pack(anchor="w", pady=(3, 0))
        self.body = ttk.Frame(self)
        self.body.pack(fill="both", expand=True, padx=28, pady=18)

    def clear(self):
        for w in self.body.winfo_children():
            w.destroy()

    def section_header(self, title, subtitle=""):
        top = ttk.Frame(self.body)
        top.pack(fill="x", pady=(0, 14))
        ttk.Button(top, text="‹ Все разделы", command=self.show_home).pack(side="left")
        ttk.Label(top, text=title, style="Title.TLabel").pack(side="left", padx=18)
        if subtitle:
            ttk.Label(self.body, text=subtitle, style="Muted.TLabel").pack(anchor="w", pady=(0, 12))

    def show_home(self):
        self.clear()
        ttk.Label(self.body, text="Все разделы", style="Title.TLabel").pack(anchor="w", pady=(0, 5))
        ttk.Label(self.body, text="Отдельная версия для Windows. Выбери нужный раздел.", style="Muted.TLabel").pack(anchor="w", pady=(0, 18))
        grid = ttk.Frame(self.body)
        grid.pack(fill="x", pady=12)
        grid.columnconfigure((0, 1), weight=1)
        cards = [
            ("✦  Вайолет — ИИ-помощник", "Чат с Вайолет через локальный сервер", self.show_chat),
            ("⌕  Поиск музыки онлайн", "Поиск композиций и информации о треках", self.show_music),
            ("⚙  Настройки сервера", "Адрес локального сервера и токен", self.show_settings),
            ("ⓘ  О программе", "Возможности ПК-версии", self.show_about),
        ]
        for i, (title, desc, command) in enumerate(cards):
            cell = ttk.Frame(grid, style="Panel.TFrame", padding=14)
            cell.grid(row=i // 2, column=i % 2, sticky="nsew", padx=7, pady=7)
            ttk.Button(cell, text=title, style="Card.TButton", command=command).pack(fill="x")
            ttk.Label(cell, text=desc, background=PANEL, foreground=MUTED, wraplength=330).pack(anchor="w", padx=8, pady=(8, 3))
        ttk.Label(self.body, text="Музыкального плеера и функций воспроизведения здесь нет.", style="Muted.TLabel").pack(anchor="w", pady=(18, 0))

    def request_json(self, url, method="GET", payload=None, token=None, timeout=25):
        data = None if payload is None else json.dumps(payload).encode("utf-8")
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = "Bearer " + token
        req = urllib.request.Request(url, data=data, headers=headers, method=method)
        with urllib.request.urlopen(req, timeout=timeout) as response:
            return json.loads(response.read().decode("utf-8"))

    def show_chat(self):
        self.clear()
        self.section_header("Вайолет", "Для ответов нужен запущенный сервер и настроенный API-ключ.")
        self.chat_log = tk.Text(self.body, bg=PANEL, fg=TEXT, insertbackground=TEXT, wrap="word",
                                relief="flat", padx=14, pady=12, font=("Segoe UI", 11), state="disabled")
        self.chat_log.pack(fill="both", expand=True)
        row = ttk.Frame(self.body)
        row.pack(fill="x", pady=(12, 0))
        self.chat_input = ttk.Entry(row)
        self.chat_input.pack(side="left", fill="x", expand=True, padx=(0, 8))
        self.chat_input.bind("<Return>", lambda _e: self.send_chat())
        ttk.Button(row, text="Отправить", style="Primary.TButton", command=self.send_chat).pack(side="right")
        self.chat_write("Вайолет", "Привет! Я Вайолет. Чем могу помочь?")

    def chat_write(self, who, message):
        self.chat_log.configure(state="normal")
        self.chat_log.insert("end", f"{who}\n{message}\n\n")
        self.chat_log.see("end")
        self.chat_log.configure(state="disabled")

    def send_chat(self):
        msg = self.chat_input.get().strip()
        if not msg:
            return
        self.chat_input.delete(0, "end")
        self.chat_write("Ты", msg)
        self.chat_write("Вайолет", "Отправляю запрос…")
        def work():
            try:
                base = self.config_data["server_url"].rstrip("/")
                result = self.request_json(base + "/chat", "POST", {"message": msg},
                                           self.config_data.get("local_token", ""), 55)
                answer = result.get("reply", "Сервер не вернул ответ.")
            except Exception as e:
                answer = "Не удалось получить ответ. Проверь сервер, токен и API-ключ. (" + str(e) + ")"
            self.after(0, lambda: self.chat_write("Вайолет", answer))
        threading.Thread(target=work, daemon=True).start()

    def show_settings(self):
        self.clear()
        self.section_header("Настройки сервера", "Адрес компьютера, на котором запущен сервер Вайолет.")
        form = ttk.Frame(self.body, style="Panel.TFrame", padding=20)
        form.pack(fill="x", anchor="n")
        ttk.Label(form, text="Адрес сервера", background=PANEL, foreground=TEXT).pack(anchor="w")
        url = tk.StringVar(value=self.config_data.get("server_url", DEFAULT_URL))
        ttk.Entry(form, textvariable=url).pack(fill="x", pady=(6, 16))
        ttk.Label(form, text="Локальный токен (значение VIOLET_LOCAL_TOKEN)", background=PANEL, foreground=TEXT).pack(anchor="w")
        token = tk.StringVar(value=self.config_data.get("local_token", ""))
        ttk.Entry(form, textvariable=token, show="•").pack(fill="x", pady=(6, 16))
        status = ttk.Label(form, text="Токен хранится локально в профиле Windows.", background=PANEL, foreground=MUTED)
        status.pack(anchor="w", pady=(0, 12))
        def save():
            self.config_data["server_url"] = url.get().strip().rstrip("/")
            self.config_data["local_token"] = token.get().strip()
            self.save_config()
            status.configure(text="Настройки сохранены на этом компьютере.")
        def check():
            save()
            status.configure(text="Проверяю соединение…")
            def work():
                try:
                    r = self.request_json(self.config_data["server_url"] + "/health")
                    result = "Сервер доступен: " + str(r.get("ok"))
                except Exception as e:
                    result = "Нет соединения: " + str(e)
                self.after(0, lambda: status.configure(text=result))
            threading.Thread(target=work, daemon=True).start()
        buttons = ttk.Frame(form, style="Panel.TFrame")
        buttons.pack(anchor="w")
        ttk.Button(buttons, text="Сохранить", style="Primary.TButton", command=save).pack(side="left", padx=(0, 8))
        ttk.Button(buttons, text="Проверить соединение", command=check).pack(side="left")
        ttk.Label(self.body, text="Не публикуй токен и не открывай порт сервера в интернет.", style="Muted.TLabel").pack(anchor="w", pady=14)

    def show_music(self):
        self.clear()
        self.section_header("Поиск музыки онлайн", "Поиск по каталогу iTunes. Воспроизведения в этой версии нет.")
        row = ttk.Frame(self.body)
        row.pack(fill="x")
        query = ttk.Entry(row)
        query.pack(side="left", fill="x", expand=True, padx=(0, 8))
        result_box = tk.Text(self.body, bg=PANEL, fg=TEXT, insertbackground=TEXT, wrap="word",
                             relief="flat", padx=14, pady=12, font=("Segoe UI", 10), state="disabled")
        result_box.pack(fill="both", expand=True, pady=(12, 0))
        def display(text):
            result_box.configure(state="normal")
            result_box.delete("1.0", "end")
            result_box.insert("end", text)
            result_box.configure(state="disabled")
        def search():
            term = query.get().strip()
            if not term:
                return
            display("Ищу…")
            def work():
                try:
                    params = urllib.parse.urlencode({"term": term, "entity": "song", "limit": 25})
                    data = self.request_json("https://itunes.apple.com/search?" + params, timeout=25)
                    rows = [f"{i}. {x.get('trackName', 'Без названия')}\n   Исполнитель: {x.get('artistName', 'Неизвестен')}\n   Альбом: {x.get('collectionName', '—')}\n"
                            for i, x in enumerate(data.get("results", []), 1)]
                    output = "\n".join(rows) if rows else "Ничего не найдено."
                except Exception as e:
                    output = "Ошибка поиска: " + str(e)
                self.after(0, lambda: display(output))
            threading.Thread(target=work, daemon=True).start()
        query.bind("<Return>", lambda _e: search())
        ttk.Button(row, text="Найти", style="Primary.TButton", command=search).pack(side="right")

    def show_about(self):
        self.clear()
        self.section_header("О программе")
        text = ("Enhanced Sound — отдельная настольная оболочка для Windows.\n\n"
                "• Вайолет — чат через твой локальный сервер.\n"
                "• Поиск музыки онлайн — поиск информации о композициях.\n"
                "• Настройки сервера — адрес и локальный токен.\n\n"
                "В этой версии нет музыкального плеера, управления громкостью или управления Android. "
                "Сервер Вайолет запускается отдельно. API оплачивается отдельно от ChatGPT; настройку "
                "аккаунта и расходов должен контролировать взрослый.")
        ttk.Label(self.body, text=text, style="Muted.TLabel", justify="left", wraplength=780).pack(anchor="nw", pady=12)


if __name__ == "__main__":
    EnhancedSoundPC().mainloop()
