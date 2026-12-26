"""Слой 2 «Ранний сигнал»: публичные посты → кластеры r_signals.

Только публичные HTML-страницы t.me/s/<канал> / MAX; без API, токенов и cookies.
Боевой слой не изменяется: результат — отдельный массив r_signals.
"""
from __future__ import annotations
from datetime import datetime, timezone, timedelta
from pathlib import Path
import html
import json
import re
import urllib.request
import urllib.error

TTL_DISPLAY = timedelta(minutes=15)
CLUSTER_WINDOW = timedelta(minutes=15)
LINK_WINDOW = timedelta(hours=3)
MAX_POSTS_PER_CHANNEL = 200
TYPE_PRIORITY = [("missile", r"ракет"), ("aviation", r"авиац|самол[её]т"), ("drone", r"бпла|беспилот|дрон|летит ударн"), ("fpv", r"фпв|fpv"), ("recon", r"разведк")]
TYPE_LABEL = {"drone": "БПЛА", "fpv": "ФПВ", "missile": "ракетная опасность", "aviation": "авиационная опасность", "recon": "разведка"}

def load_config(root: Path):
    return (json.loads((root / "early_sources.json").read_text(encoding="utf-8")),
            json.loads((root / "early_filters.json").read_text(encoding="utf-8")))

def parse_timestamp(value: str) -> datetime:
    return datetime.fromisoformat(value.replace("Z", "+00:00"))

def parse_telegram_html(page: str):
    """Публичная HTML-страница t.me/s: посты с timestamp сервера и текстом."""
    blocks = re.findall(r'<div class="tgme_widget_message[^>]*data-post="([^"]+)"[^>]*>(.*?)(?=<div class="tgme_widget_message[^>]*data-post=|\Z)', page, re.S)
    result = []
    for post_id, block in blocks:
        t = re.search(r'<time[^>]*datetime="([^"]+)"', block)
        txt = re.search(r'<div class="tgme_widget_message_text[^>]*>(.*?)</div>', block, re.S)
        if not t or not txt:
            continue
        text = html.unescape(re.sub(r"<br\s*/?>", "\n", txt.group(1), flags=re.I))
        text = html.unescape(re.sub(r"<[^>]+>", " ", text))
        result.append({"post_id": post_id, "at": parse_timestamp(t.group(1)).astimezone(timezone.utc), "text": re.sub(r"[ \t]+", " ", text).strip()})
    return sorted({(p["post_id"]): p for p in result}.values(), key=lambda p: p["at"])

def parse_max_html(page: str):
    """Публичная MAX-страница: li.channel-posts__item + time[datetime]; preview текста."""
    result = []
    blocks = re.findall(r'<li class="channel-posts__item.*?(?=<li class="channel-posts__item|</ul>)', page, re.S)
    for i, block in enumerate(blocks):
        t = re.search(r'<time[^>]*datetime="([^"]+)"', block)
        if not t:
            continue
        text = html.unescape(re.sub(r"<[^>]+>", " ", block))
        text = re.sub(r"\d{1,2} [а-яё]+ \d{4}, \d\d:\d\d", "", re.sub(r"\s+", " ", text)).strip()
        result.append({"post_id": f"max-{i}", "at": parse_timestamp(t.group(1)).astimezone(timezone.utc), "text": text})
    return sorted(result, key=lambda p: p["at"])

def fetch_public(url: str, timeout=20):
    req = urllib.request.Request(url, headers={"User-Agent": "KartaOpasnosti-EarlySignal/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read().decode("utf-8", "replace")

def detect_region(text, cfg, place_region=None):
    regions = cfg["regions"]
    if len(regions) == 1:
        return regions[0]
    roots = {"RU-LNR": r"ЛНР|Луганск", "RU-DNR": r"ДНР|Донецк", "RU-KHER": r"Херсон", "RU-ZAP": r"Запорож", "RU-CR": r"Крым|Севастопол", "RU-SEV": r"Севастопол"}
    found = [code for code in regions if re.search(roots.get(code, r"(?!)"), text, re.I)]
    return found[0] if found else (place_region if place_region in regions else regions[0])

def detect_type(text):
    for code, pat in TYPE_PRIORITY:
        if re.search(pat, text, re.I):
            return code
    return None

def detect_place(text, regions, places):
    low = text.lower().replace("ё", "е")
    found = []
    for c in places:
        if c["region_code"] not in regions:
            continue
        for name in [c["name"].split(" (")[0], *c.get("aliases", [])]:
            needle = name.lower().replace("ё", "е")
            if len(needle) >= 4 and re.search(r"(?<![а-яa-z])" + re.escape(needle) + r"(?![а-яa-z])", low):
                found.append((len(needle), c))
    return max(found, key=lambda x: x[0])[1] if found else None

def detect_direction(text):
    m = re.search(r"(?:в\s+направлении|направлением\s+на|курсом\s+на|курс\s+на|летит\s+на|в\s+сторону)\s+([А-ЯЁA-Z][\wЁё\-]+(?:\s+[А-ЯЁA-Z][\wЁё\-]+)?)", text)
    if m:
        return {"kind": "toward", "text": m.group(1)}
    m = re.search(r"\b(?:с|от)\s+(север[а-я]*|юг[а-я]*|запад[а-я]*|восток[а-я]*|северо-[а-я]+|юго-[а-я]+)", text, re.I)
    return {"kind": "from", "text": m.group(0)} if m else None

def extract(post, source, filters, places):
    text = post["text"]
    low = text.lower().replace("ё", "е")
    if any(x.lower() in low for x in filters["block_ad"]):
        return {"blocked": "ad"}
    is_cancel = any(x.lower() in low for x in filters["cancel"])
    if any(x.lower() in low for x in filters["block_non_threat"]) and not any(x.lower() in low for x in filters["alert_roots"]):
        return {"blocked": "non_threat"}
    if not is_cancel and not any(x.lower() in low for x in filters["alert_roots"]):
        return {"blocked": "no_threat_lexicon"}
    place = detect_place(text, source["regions"], places)
    region = detect_region(text, source, place["region_code"] if place else None)
    typ = detect_type(text) or "drone"
    return {"kind": "CANCEL" if is_cancel else "ALERT", "region": region, "type": typ, "place": place["name"] if place else None,
            "place_coords": [place["lat"], place["lon"]] if place else None, "direction": detect_direction(text),
            "at": post["at"], "source_id": source["id"], "source_label": source.get("source") or source.get("nsource") or source["id"],
            "text": text, "post_id": post["post_id"], "geo_missing": place is None}

def cluster_key(event):
    return (event["region"], event["type"], event.get("place") or "без геопривязки")

def cluster_events(events, now=None):
    """Окно15мин; всё в кластере — одно событие; независимые источники считаются один раз."""
    ordered = sorted(events, key=lambda e: e["at"])
    clusters = []
    for e in ordered:
        key = cluster_key(e)
        target = next((c for c in reversed(clusters) if c["key"] == key and timedelta(0) <= e["at"] - c["last_at"] <= CLUSTER_WINDOW and c["kind"] == e["kind"]), None)
        if target is None:
            target = {"key": key, "region": e["region"], "type": e["type"], "place": e.get("place"), "kind": e["kind"], "first_at": e["at"], "last_at": e["at"], "sources": [], "events": []}
            clusters.append(target)
        target["last_at"] = e["at"]
        if e["source_id"] not in target["sources"]:
            target["sources"].append(e["source_id"])
        target["events"].append(e)
    return clusters

def make_signals(events, official=None, now=None):
    """Слабый=1 источник; уверенный≥2. Отбой источника гасит; официальный ALERT в окне3ч связывает."""
    official = official or []
    now = now or datetime.now(timezone.utc)
    result = []
    for c in cluster_events(events, now):
        if c["kind"] != "ALERT":
            continue
        sig = {"id": f'{c["region"]}:{c["type"]}:{int(c["first_at"].timestamp())}', "region": c["region"], "type": c["type"], "place": c["place"], "source_ids": c["sources"], "confirmations": len(c["sources"]), "confidence": "confident" if len(c["sources"]) >= 2 else "weak", "first_at": c["first_at"], "last_at": c["last_at"], "display_until": c["last_at"] + TTL_DISPLAY, "link_until": c["first_at"] + LINK_WINDOW, "status": "active", "confirmed_by": None, "confirmed_at": None, "delay_minutes": None}
        for ce in cluster_events(events):
            if ce["kind"] == "CANCEL" and ce["key"] == c["key"] and c["first_at"] <= ce["first_at"] <= sig["display_until"]:
                sig["status"] = "cleared_by_source"
                sig["cleared_at"] = ce["first_at"]
                break
        for o in sorted(official, key=lambda x: x.get("activated_at", "")):
            if o.get("region_code") != c["region"] or o.get("danger_type") != c["type"]:
                continue
            try:
                oat = parse_timestamp(o["activated_at"])
            except Exception:
                continue
            if c["first_at"] <= oat <= sig["link_until"]:
                sig.update(status="confirmed_official", confirmed_at=oat.isoformat(), confirmed_by=o.get("source"), delay_minutes=round((oat - c["first_at"]).total_seconds() / 60, 1))
                break
        if sig["status"] == "active" and now >= sig["display_until"]:
            sig["status"] = "expired_display"
        if now >= sig["link_until"] and sig["status"] == "expired_display":
            sig["status"] = "expired_unconfirmed"
        result.append(sig)
    return result

def to_jsonable(signals):
    out = []
    for s in signals:
        x = dict(s)
        for k in ("first_at", "last_at", "display_until", "link_until", "cleared_at"):
            if k in x and isinstance(x[k], datetime):
                x[k] = x[k].astimezone(timezone.utc).isoformat()
        out.append(x)
    return out
