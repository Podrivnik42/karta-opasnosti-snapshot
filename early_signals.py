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
import time

import max_adapter
import corroboration as corr

# Д-7: ранний сигнал живёт до 120 минут; окно связки LINK_WINDOW остаётся 3 часа.
TTL_DISPLAY = timedelta(minutes=120)
CLUSTER_WINDOW = timedelta(minutes=15)
LINK_WINDOW = timedelta(hours=3)
MAX_POSTS_PER_CHANNEL = 200
SIGNAL_RETENTION = timedelta(hours=24)
MAX_R_SIGNALS = 500
TYPE_PRIORITY = [("missile", r"ракет"), ("aviation", r"авиац|самол[её]т"), ("fpv", r"фпв|fpv"), ("recon", r"фиксац|активност|разведк"), ("drone", r"бпла|беспилот|дрон|летит ударн")]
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
    return max_adapter.parse_max_posts(page)

def fetch_public(url: str, timeout=20):
    ua = max_adapter.user_agent_for(url) if "max.ru" in url else "KartaOpasnosti-EarlySignal/1.0"
    req = urllib.request.Request(url, headers={"User-Agent": ua, "Accept": "text/html"})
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
    m = re.search(r"\bс\s+мор[яе]\b", text, re.I)
    if m:
        return {"kind": "from_sea", "text": m.group(0)}
    m = re.search(r"\bот\s+([А-ЯЁ][а-яё\-]+(?:ской|цкой|ской|ой)?\s+области)", text)
    if m:
        return {"kind": "from_region", "text": m.group(0)}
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
    if any(x.lower() in low for x in filters.get("block_info", [])):
        return {"blocked": "informational_or_reminder"}
    if any(re.search(pattern, low, re.I) for pattern in filters.get("block_patterns", [])):
        return {"blocked": "informational_or_reminder"}
    is_cancel = any(x.lower() in low for x in filters["cancel"])
    if any(x.lower() in low for x in filters["block_non_threat"]) and not any(x.lower() in low for x in filters["alert_roots"]):
        return {"blocked": "non_threat"}
    if not is_cancel and not any(x.lower() in low for x in filters["alert_patterns"]):
        return {"blocked": "no_threat_lexicon"}
    place = detect_place(text, source["regions"], places)
    region = detect_region(text, source, place["region_code"] if place else None)
    typ = detect_type(text) or "drone"
    return {"kind": "CANCEL" if is_cancel else "ALERT", "region": region, "type": typ, "place": place["name"] if place else None,
            "place_coords": [place["lat"], place["lon"]] if place else None, "direction": detect_direction(text),
            "at": post["at"], "source_id": source["id"], "source_label": source.get("source") or source.get("nsource") or source["id"],
            "text": text, "post_id": post["post_id"], "geo_missing": place is None,
            "role": source.get("role") or ("official" if source.get("source_type") == "official" else "primary")}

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

def make_signals(events, official=None, now=None, source_roles=None):
    """Слабый=1 источник; уверенный≥2. Отбой источника гасит; официальный ALERT в окне3ч связывает."""
    official = official or []
    now = now or datetime.now(timezone.utc)
    source_roles = source_roles or {}
    result = []
    for c in cluster_events(events, now):
        if c["kind"] != "ALERT":
            continue
        # Гигиена объёма: храним только сигналы не старше24ч и не более500 (что сработает раньше).
        if c["first_at"] < now - SIGNAL_RETENTION:
            continue
        base_roles = []
        for ev in c["events"]:
            role = ev.get("role") or source_roles.get(ev.get("source_id"))
            if role:
                base_roles.append(role)
        # v0.10.45: исходные слова первого поста кластера — только для выбора живой формулировки.
        # type/region/confidence/статистика остаются прежними.
        source_text = next((ev.get("text", "") for ev in c["events"] if ev.get("text")), "")[:4000]
        sig = {"id": f'{c["region"]}:{c["type"]}:{int(c["first_at"].timestamp())}', "region": c["region"], "type": c["type"], "place": c["place"], "source_ids": c["sources"], "confirmations": len(c["sources"]), "confidence": "confident" if len(c["sources"]) >= 2 else "weak", "first_at": c["first_at"], "last_at": c["last_at"], "display_until": c["last_at"] + TTL_DISPLAY, "link_until": c["first_at"] + LINK_WINDOW, "status": "active", "confirmed_by": None, "confirmed_at": None, "delay_minutes": None, "corroboration": corr.corroborate(base_roles), "source_text": source_text}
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
                official_types = list((o.get("corroboration") or {}).get("types") or [])
                if not official_types:
                    role = o.get("role") or source_roles.get(o.get("source_id"))
                    if not role and o.get("source_type") == "official":
                        role = "official"
                    if role:
                        official_types = [role]
                sig["corroboration"] = corr.corroborate(base_roles + official_types)
                break
        if sig["status"] == "active" and now >= sig["display_until"]:
            sig["status"] = "expired_unconfirmed"
        result.append(sig)
    return sorted(result, key=lambda s: s["first_at"], reverse=True)[:MAX_R_SIGNALS]

def to_jsonable(signals):
    out = []
    for s in signals:
        x = dict(s)
        for k in ("first_at", "last_at", "display_until", "link_until", "cleared_at"):
            if k in x and isinstance(x[k], datetime):
                x[k] = x[k].astimezone(timezone.utc).isoformat()
        out.append(x)
    return out

def log_rsignal(callback, level, event, **fields):
    if callback is not None:
        callback(level, "R-SIGNAL", event, fields)

def load_store(directory: Path, source_id: str, keep=MAX_POSTS_PER_CHANNEL):
    path = directory / (re.sub(r"[^A-Za-z0-9_.-]", "_", source_id) + ".json")
    if not path.exists():
        return []
    try:
        rows = json.loads(path.read_text(encoding="utf-8"))
    except (ValueError, OSError):
        return []
    out = []
    for p in rows if isinstance(rows, list) else []:
        try:
            out.append({"post_id": str(p["post_id"]), "at": parse_timestamp(p["at"]).astimezone(timezone.utc), "text": str(p["text"])})
        except (KeyError, ValueError, TypeError):
            continue
    return sorted(out, key=lambda p: p["at"])[-keep:]

def save_store(directory: Path, source_id: str, posts):
    directory.mkdir(parents=True, exist_ok=True)
    path = directory / (re.sub(r"[^A-Za-z0-9_.-]", "_", source_id) + ".json")
    tmp = path.with_suffix(".tmp")
    rows = [{"post_id": p["post_id"], "at": p["at"].astimezone(timezone.utc).isoformat(), "text": p["text"]} for p in posts[-MAX_POSTS_PER_CHANNEL:]]
    tmp.write_text(json.dumps(rows, ensure_ascii=False, indent=1), encoding="utf-8")
    tmp.replace(path)

def collect_source(source, directory: Path, fetch=fetch_public, sleep=time.sleep, log=None, attempts=4):
    """GET одной публичной страницы, только новые посты по timestamp; 429/сеть — backoff канала."""
    old = load_store(directory, source["id"])
    last_at = max((p["at"] for p in old), default=None)
    last_ids = {p["post_id"] for p in old}
    for attempt in range(attempts):
        try:
            page = fetch(source["url"])
            posts = parse_max_html(page) if source.get("parser") == "max_html" or "/max.ru/" in source["url"] else parse_telegram_html(page)
            fresh = [p for p in posts if (last_at is None or p["at"] > last_at) and p["post_id"] not in last_ids]
            if last_at is not None:
                # Пост с тем же timestamp, но новым id может быть уточнением/дублем; текст изменений не создаёт сигнал.
                fresh = [p for p in fresh if p["at"] > last_at]
            merged = sorted(old + fresh, key=lambda p: p["at"])[-MAX_POSTS_PER_CHANNEL:]
            save_store(directory, source["id"], merged)
            log_rsignal(log, "INFO", "poll_ok", source=source["id"], fetched=len(posts), fresh=len(fresh), stored=len(merged))
            return fresh, merged
        except urllib.error.HTTPError as e:
            if e.code == 429 or 500 <= e.code < 600:
                delay = min(300, 2 ** attempt)
                log_rsignal(log, "WARN", "rate_limit_backoff", source=source["id"], status=e.code, delay_seconds=delay)
                if attempt + 1 < attempts:
                    sleep(delay)
                    continue
            log_rsignal(log, "ERROR", "fetch_error", source=source["id"], status=e.code)
            break
        except (urllib.error.URLError, TimeoutError, OSError) as e:
            delay = min(300, 2 ** attempt)
            log_rsignal(log, "WARN", "network_backoff", source=source["id"], error=type(e).__name__, delay_seconds=delay)
            if attempt + 1 < attempts:
                sleep(delay)
                continue
            break
    return [], old

def record_stats(signals):
    return {"total": len(signals), "confident": sum(s["confidence"] == "confident" for s in signals),
            "weak": sum(s["confidence"] == "weak" for s in signals),
            "confirmed_official": sum(s["status"] == "confirmed_official" for s in signals),
            "cleared_by_source": sum(s["status"] == "cleared_by_source" for s in signals),
            "expired_unconfirmed": sum(s["status"] == "expired_unconfirmed" for s in signals),
            "active": sum(s["status"] == "active" for s in signals)}

def build_from_store(directory: Path, sources, filters, places, official=None, now=None, source_roles=None):
    """Собрать r_signals из сохранённых постов; боевой массив не смешивается."""
    if source_roles is None:
        source_roles = {}
        try:
            registry = json.loads(Path(__file__).resolve().with_name("source_registry.json").read_text(encoding="utf-8"))
            source_roles = corr.roles_lookup(registry)
        except (OSError, ValueError):
            pass
    events = []
    official = list(official or [])
    for source in sources:
        if not source.get("enabled"):
            continue
        # role=primary у районной MAX-сети: source_type=official в реестре, но
        # события идут в ранний слой, а не в боевой official-поток (как у губернатора).
        is_official = source.get("source_type") == "official" and source.get("role", "official") == "official"
        for post in load_store(directory, source["id"]):
            item = extract(post, source, filters, places)
            if "blocked" in item:
                continue
            if is_official:
                # Официальный канал губернатора: в боевой поток с маркировкой, не в r_signals.
                if item["kind"] == "ALERT":
                    official.append({"region_code": item["region"], "danger_type": item["type"],
                                     "activated_at": post["at"].astimezone(timezone.utc).isoformat(),
                                     "source": source.get("source") or source["id"], "source_type": "official"})
            else:
                events.append(item)
    now = now or datetime.now(timezone.utc)
    signals = make_signals(events, official, now, source_roles=source_roles)
    return {"generated_at": now.astimezone(timezone.utc).isoformat(), "r_signals": to_jsonable(signals), "stats": record_stats(signals)}

if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description="Ранний сигнал: публичные посты → r_signals")
    parser.add_argument("--root", default=str(Path(__file__).resolve().parent))
    parser.add_argument("--store", required=True, help="каталог сохранённых постов по каналам")
    parser.add_argument("--official", default="", help="JSON-массив боевого снапшота для связки")
    parser.add_argument("--out", default="r_signals.json")
    parser.add_argument("--now", default="", help="ISO UTC для детерминированной проверки")
    args = parser.parse_args()
    root = Path(args.root)
    sources, filters = load_config(root)
    places = json.loads((root / "cities-hot-points.json").read_text(encoding="utf-8"))["cities"]
    official = json.loads(Path(args.official).read_text(encoding="utf-8")) if args.official else []
    now = parse_timestamp(args.now) if args.now else None
    result = build_from_store(Path(args.store), sources["sources"], filters, places, official, now)
    Path(args.out).write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result["stats"], ensure_ascii=True))
