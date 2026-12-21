# -*- coding: utf-8 -*-
"""
mchs_connector.py — коннектор «Карта опасности» (v0.2)
t.me/s/<канал> -> парсер -> snapshot.json (канон МЧС: drone|missile|air|aviation, warning|attack, active|cancel)

Запуск на узле с доступом к Telegram:
    python mchs_connector.py                 # все каналы из CHANNELS
    python mchs_connector.py --channel mchs31 --out snapshot.json
    python mchs_connector.py --raw "ПОСТ ОПАСНОСТЬ АТАКИ БПЛА в Шебекинском ГО 21:13"   # проверка одной строки
Зависимости: только стандартная библиотека Python 3.8+.
"""
import re, json, sys, argparse, urllib.request
from datetime import datetime, timezone, timedelta

TZ = timezone(timedelta(hours=3))

CHANNELS = {
    "mchs31": {
                "region_code": "RU-BEL",
        "source": "ГУ МЧС по Белгородской области (@mchs31)",
    },
    # добавляй каналы по регионам: "mchs46": {"region_code": "46", "source": "..."}
}

DANGER_PATTERNS = [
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
NOISE = re.compile(r"план\s+«?\s*ковер|ковра", re.I)
DIV_RE = re.compile(r'tgme_widget_message_text[^>]*>(.*?)</div>', re.S)
TAG_RE = re.compile(r"<[^>]+>")
IN_RE = re.compile(r"\bв\s+([А-ЯЁ][^.,!:]{4,120}?)(?=\s+\d{1,2}:\d{2}\b|\s*[.!?]|$)")


def parse_post(text):
    events = []
    for seg in re.split(r"(?<=[.!?])\s+|\n+", text.strip()):
        if not seg.strip() or NOISE.search(seg):
            continue
        found = [(d, l) for d, l, p in DANGER_PATTERNS if p.search(seg)]
        if not found:
            continue
        cancel = bool(CANCEL_BEFORE.search(seg)) or bool(re.match(r"^\s*(отбой|отмен\w+)", seg, re.I))
        tm = TIME_PAT.search(seg)
        time_str = f"{int(tm.group(1)):02d}:{tm.group(2)}" if tm else None
        m_in = IN_RE.search(seg)
        for d, l in found:
            events.append({"danger_type": d, "level": l,
                           "status": "cancel" if cancel else "active",
                           "time": time_str,
                           "regions_raw": m_in.group(1).strip() if m_in else None})
    return events


def fetch_channel_posts(channel):
    url = f"https://t.me/s/{channel}"
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    html = urllib.request.urlopen(req, timeout=30).read().decode("utf-8", "ignore")
    return [TAG_RE.sub(" ", m).strip() for m in DIV_RE.findall(html)]


def consolidate(events, cfg):
    """Активные/отбой -> активное состояние. Отбой снимает парный активный сигнал того же типа."""
    state = {}
    for e in events:
        if e["status"] == "cancel":
            state.pop(e["danger_type"], None)
        else:
            state[e["danger_type"]] = e
        now = datetime.now(TZ).isoformat(timespec="seconds")
        out = []
    for d, e in state.items():
        level = e["level"] or "attack"
        out.append({"region_code": cfg["region_code"], "danger_type": d, "level": level,
                    "status": "active", "updated_at": now, "source": cfg["source"],
                    "note": e["regions_raw"]})
    return out


def build_snapshot(channels=None, out="snapshot.json"):
    channels = channels or CHANNELS
    items = []
    for ch, cfg in channels.items():
        try:
            texts = fetch_channel_posts(ch)
        except Exception as ex:
            print(f"[WARN] канал @{ch}: {ex}", file=sys.stderr)
            continue
        events = []
        for t in texts:
            events.extend(parse_post(t))
        items.extend(consolidate(events, cfg))
        print(f"[INFO] @{ch}: постов {len(texts)}, событий {len(events)}")
    with open(out, "w", encoding="utf-8") as f:
        json.dump(items, f, ensure_ascii=False, indent=2)
    print(f"[OK] {out}: активных сигналов {len(items)} (формат: массив записей)")
    return items


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--channel", help="один канал (без @)")
    ap.add_argument("--out", default="snapshot.json")
    ap.add_argument("--raw", help="проверка одной строки текста поста")
    args = ap.parse_args()
    if args.raw:
        print(json.dumps(parse_post(args.raw), ensure_ascii=False, indent=2))
    else:
        chs = {args.channel: CHANNELS[args.channel]} if args.channel else None
        build_snapshot(chs, args.out)
