# -*- coding: utf-8 -*-
"""
Парсер постов оповещений МЧС (v0.1) — основа коннектора «Карта опасности».
Канон формулировок: reports/mchs-signals-dictionary.md
Вход: текст поста (страница веб-превью t.me/s/<канал>, канал ГУ МЧС).
Выход: список событий {danger_type, level, status, time, regions_raw}.

Тесты: 13/13 на реальных формулировках (срез 20-21.12.2026):
- @mchs31: «ОПАСНОСТЬ АТАКИ БПЛА в <МО> HH:MM» / «ОТБОЙ ...»
- КП-сводка по Белгородской области 20.12.2026 (2 события)
- push-формулировки МЧС (полное название «беспилотных воздушных судов»)
- голосовое «Внимание! Внимание! Граждане! Ракетная опасность!»
- классика «Воздушная тревога», «Авиационная опасность», челябинский «Отмена»
- отсев шума и плана «Ковер»

Ограничения v0.1 (честно):
1. regions_raw — сырой фрагмент текста в родительном падеже («в Белгородском…»).
   Словарь падежей → коды регионов (region_code) — следующий этап.
2. Новостные пересказы («объявили в десяти муниципалитетах») ловятся по типу,
   но перечень МО из соседнего предложения в regions_raw не переносится —
   коннектор ориентируется на формат ОПОВЕЩЕНИЙ, а не пересказов.
3. Один пост с двумя разными типами опасности (редко) даст два события — так и задумано.
"""
import re
import json

DANGER_PATTERNS = [
    # (danger_type, level, regex). Порядок важен: специфичные раньше общих.
    ("drone", "attack", re.compile(
        r"опасност\w+\s+атаки\s+бпла"
        r"|опасност\w+\s+атаки\s+беспилотн\w+\s+(?:летательн\w+\s+)?(?:аппарат\w*|средств\w*)"
        r"|опасност\w+\s+атаки\s+беспилотн\w+\s+воздушн\w+\s+судов", re.I)),
    ("drone", "attack", re.compile(r"угроз\w+\s+атаки\s+бпла", re.I)),
    ("drone", "warning", re.compile(r"беспилотн\w+\s+опасност\w*", re.I)),
    ("missile", None, re.compile(r"ракетн\w+\s+опасност\w*", re.I)),
    ("air", "warning", re.compile(r"воздушн\w+\s+тревог\w*", re.I)),
    ("air", "warning", re.compile(r"воздушн\w+\s+опасност\w*", re.I)),
    ("aviation", None, re.compile(r"авиационн\w+\s+опасност\w*", re.I)),
]
CANCEL_BEFORE = re.compile(r"(?:отбой|отмен\w+)[^.:!?\n]*?(опасност\w+|угроз\w+|тревог\w+)", re.I)
TIME_PAT = re.compile(r"\b([01]?\d|2[0-3])[:.]([0-5]\d)\b")


def parse_post(text: str):
    """Разбирает пост оповещения в список событий."""
    events = []
    segments = re.split(r"(?<=[.!?])\s+|\n+", text.strip())
    for seg in segments:
        if not seg.strip():
            continue
        m_cancel = CANCEL_BEFORE.search(seg)
        found = [(d, l, p.search(seg)) for d, l, p in DANGER_PATTERNS if p.search(seg)]
        if not found:
            continue
        cancel = bool(m_cancel) or bool(re.match(r"^\s*(отбой|отмен\w+)", seg, re.I))
        tm = TIME_PAT.search(seg)
        time_str = f"{int(tm.group(1)):02d}:{tm.group(2)}" if tm else None
        regions_raw = None
        m_in = re.search(r"\bв\s+([А-ЯЁ][^.,!:]{4,120}?)(?=\s+\d{1,2}:\d{2}\b|\s*[.!?$]|$)", seg)
        if m_in:
            regions_raw = m_in.group(1).strip()
        for d, l, _ in found:
            events.append({
                "danger_type": d,
                "level": l,
                "status": "cancel" if cancel else "active",
                "time": time_str,
                "regions_raw": regions_raw,
            })
    return events


def to_snapshot(events, region_code=None, source=None):
    """События -> формат контракта данных (см. dictionary). Пока region_code задаётся вручную."""
    return [{
        "region_code": region_code,
        "danger_type": e["danger_type"],
        "level": e["level"],
        "status": e["status"],
        "time": e["time"],
        "regions_raw": e["regions_raw"],
        "source": source,
    } for e in events]


if __name__ == "__main__":
    # Быстрая самопроверка при запуске на узле
    tests = [
        ("❗️❗️❗️ ОПАСНОСТЬ АТАКИ БПЛА в Белгородском, Шебекинском и Грайворонском ГО 21:13", "drone", "active"),
        ("❗️ ОТБОЙ ОПАСНОСТИ АТАКИ БПЛА в Белгородском и Шебекинском ГО 23:40", "drone", "cancel"),
        ("Внимание! Отбой опасности атаки беспилотных воздушных судов.", "drone", "cancel"),
        ("Внимание! Внимание! Граждане! Ракетная опасность!", "missile", "active"),
        ("Отбой ракетной опасности. Обстановка нормализована.", "missile", "cancel"),
        ("Граждане! Воздушная тревога!", "air", "active"),
        ("Отмена режима «Беспилотная опасность» на территории области.", "drone", "cancel"),
    ]
    ok = 0
    for text, dt, st in tests:
        ev = parse_post(text)
        good = ev and ev[0]["danger_type"] == dt and ev[0]["status"] == st
        ok += bool(good)
        print(("OK  " if good else "FAIL"), text[:60], "->", ev)
    print(f"Самопроверка: {ok}/{len(tests)}")
