"""Refresh публичных сводок МО РФ в tz5_reports.json.

Пайплайн запускается коннектором при каждом формировании снапшота:

* читает публичное веб-превью https://t.me/s/mod_russia (без Telegram API);
* забирает посты за последние 48 часов с пагинацией;
* разбирает каждый пост ТОЛЬКО существующим defense_reports.parse_mod_post;
* дополняет daily/enemy-сущности, дедуп по report_id и post_id;
* пересчитывает горизонты и сообщает реальную дату последнего материала;
* пишет файл атомарно. При недоступности канала файл не изменяется.

Модуль использует только стандартную библиотеку Python и не меняет APK/веб.
"""
from __future__ import annotations

from collections import defaultdict
from copy import deepcopy
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
import html
import json
import os
import re
import time
import urllib.request

from defense_reports import MSK, parse_mod_post, published_times

ROOT = Path(__file__).resolve().parent
FEED_URL = "https://t.me/s/mod_russia"
FEED_CHANNEL = "mod_russia"
MAX_AGE_HOURS = 48
MAX_PAGES = 8
SCHEMA = "tz5.ui.v1"

MSG_WRAP = "tgme_widget_message_wrap"
POST_RE = re.compile(r'data-post="([^"]+)"')
POST_TEXT_RE = re.compile(r'tgme_widget_message_text[^>]*>(.*?)</div>', re.S)
POST_TIME_RE = re.compile(r'datetime="([^"]+)"')
TAG_RE = re.compile(r"<[^>]+>")

DEFAULT_BASE_PATH = ROOT / "ui/src/main/resources/tz5_reports.json"
DEFAULT_LEXICON_PATH = ROOT / "ui/src/main/resources/tz5_lexicon.json"
ROOT_LEXICON_PATH = ROOT / "tz5_lexicon.json"
HORIZON_SPECS = (("day", 1), ("week", 7), ("month", 30), ("quarter", 90), ("year", 365))
AUTO_VERIFICATION = "получено автоматически"
AUTO_VERIFICATION_NOTE = (
    "получено автоматически при refresh публичной ленты @mod_russia; "
    "ручная сверка не выполнялась"
)


class ModFeedUnavailable(RuntimeError):
    """Публичная лента @mod_russia недоступна или не разобрана."""


def _as_utc(now: datetime | None) -> datetime:
    if now is None:
        return datetime.now(timezone.utc)
    if now.tzinfo is None:
        return now.replace(tzinfo=timezone.utc)
    return now.astimezone(timezone.utc)


def _parse_dt(value: str | None) -> datetime | None:
    if not value:
        return None
    try:
        dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return None
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc)


def _fragment_text(fragment: str) -> str:
    """HTML-фрагмент поста -> текст с сохранёнными абзацами, без тегов."""
    text = re.sub(r"<br\s*/?>", "\n", fragment, flags=re.I)
    text = re.sub(r"</p\s*>", "\n", text, flags=re.I)
    # Как Telegram/BeautifulSoup stripped_strings: граница тега — отдельная
    # строка. Это важно существующему parse_mod_post: маркеры ▫/▪/🔹 должны
    # оказаться на своей строке, иначе списки целей не распознаются.
    text = html.unescape(TAG_RE.sub("\n", text))
    lines = [re.sub(r"[ \t]+", " ", line).strip() for line in text.splitlines()]
    return "\n".join(line for line in lines if line).strip()


def parse_feed_html(page_html: str) -> list[dict]:
    """Разобрать страницу t.me/s/<channel> в посты {id, datetime, text}."""
    posts = []
    for block in page_html.split(MSG_WRAP)[1:]:
        post_id = POST_RE.search(block)
        text_match = POST_TEXT_RE.search(block)
        time_match = POST_TIME_RE.search(block)
        if not post_id or not text_match or not time_match:
            continue
        raw_id = post_id.group(1).rsplit("/", 1)[-1]
        if not raw_id.isdigit():
            continue
        dt = time_match.group(1)
        text = _fragment_text(text_match.group(1))
        if not text:
            continue
        posts.append({"id": int(raw_id), "datetime": dt, "text": text})
    return posts


def _open_page(url: str, timeout: int, opener, retries: int, retry_delay: float) -> str:
    last_error: Exception | None = None
    attempts = max(1, int(retries))
    for attempt in range(attempts):
        request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        try:
            with opener(request, timeout=timeout) as response:
                status = getattr(response, "status", 200)
                if status != 200:
                    raise ModFeedUnavailable(f"HTTP {status}")
                return response.read().decode("utf-8", "ignore")
        except Exception as ex:  # сеть, TLS, таймаут, HTTP-код
            last_error = ex
            if attempt + 1 < attempts and retry_delay > 0:
                time.sleep(retry_delay * (attempt + 1))
    raise ModFeedUnavailable(f"{type(last_error).__name__}: {last_error}" if last_error else "feed read failed")


def fetch_mod_russia_posts(
    now: datetime | None = None,
    max_age_hours: int = MAX_AGE_HOURS,
    max_pages: int = MAX_PAGES,
    timeout: int = 30,
    opener=None,
    retries: int = 2,
    retry_delay: float = 0.8,
    pause_seconds: float = 0.5,
) -> tuple[list[dict], bool]:
    """Вернуть (посты за окно, partial). Ошибка первой страницы — исключение.

    Ошибка последующей страницы не затирает уже полученные данные: возвращается
    накопленный результат с partial=True. Это штатное «частичные данные пишутся».
    """
    moment = _as_utc(now)
    cutoff = moment - timedelta(hours=max_age_hours)
    opener = opener or urllib.request.urlopen
    collected: dict[int, dict] = {}
    before: int | None = None
    partial = False
    saw_older_than_cutoff = False

    for page in range(1, max(1, int(max_pages)) + 1):
        url = FEED_URL + (f"?before={before}" if before else "")
        try:
            page_html = _open_page(url, timeout, opener, retries, retry_delay)
        except Exception as ex:
            if page == 1:
                raise ModFeedUnavailable(str(ex)) from ex
            partial = True
            break

        page_posts = parse_feed_html(page_html)
        if not page_posts:
            if page == 1:
                raise ModFeedUnavailable("empty or unrecognised feed page")
            break

        page_ids = []
        for post in page_posts:
            page_ids.append(post["id"])
            dt = _parse_dt(post["datetime"])
            if dt is None:
                continue
            if dt < cutoff:
                saw_older_than_cutoff = True
                continue
            collected[post["id"]] = post

        if saw_older_than_cutoff:
            break
        next_before = min(page_ids)
        if before is not None and next_before >= before:
            break
        before = next_before
        if page < max_pages and pause_seconds > 0:
            time.sleep(pause_seconds)

    return sorted(collected.values(), key=lambda p: p["id"]), partial


def report_post_id(report: dict) -> str | None:
    """post_id из source.url; fallback — хвост report_id."""
    url = ((report.get("source") or {}).get("url") or "").strip()
    match = re.search(r"/(?:mod_russia/)?(\d+)$", url)
    if match:
        return match.group(1)
    report_id = str(report.get("report_id") or "")
    match = re.search(r":(\d+)$", report_id)
    return match.group(1) if match else None


def merge_reports(existing: list[dict], incoming: list[dict]) -> tuple[list[dict], int, int]:
    """Дополнить список, дедуп по post_id и report_id. Вернуть (список, добавлено, дублей)."""
    merged: list[dict] = []
    seen_posts: set[str] = set()
    seen_ids: set[str] = set()
    added = duplicates = 0

    for source, is_incoming in ((existing, False), (incoming, True)):
        for report in source:
            report_id = str(report.get("report_id") or "")
            post_id = report_post_id(report)
            if not report_id:
                continue
            if report_id in seen_ids or (post_id and post_id in seen_posts):
                duplicates += 1
                continue
            if not post_id:
                duplicates += 1
                continue
            seen_ids.add(report_id)
            seen_posts.add(post_id)
            merged.append(report)
            if is_incoming:
                added += 1

    merged.sort(key=lambda r: str(r.get("published_at") or (r.get("source") or {}).get("published_at") or ""))
    return merged, added, duplicates


def mark_auto_verified(report: dict) -> None:
    """Не выдавать автоматически полученную сводку за ручную фикстуру.

    parse_mod_post — существующий парсер и его результат не меняется; это
    только честная пометка источника в refresh-слое. Вложенные source у целей
    enemy_damage_report обновляются так же.
    """
    def mark(source: dict | None) -> None:
        if isinstance(source, dict) and source.get("source_id") == FEED_CHANNEL:
            source["verification"] = AUTO_VERIFICATION
            source["verification_note"] = AUTO_VERIFICATION_NOTE

    mark(report.get("source"))
    for target in report.get("targets") or []:
        mark(target.get("source"))


# Освобождённые/перешедшие под контроль НП: формулировка в quote остаётся
# ровно как в источнике; region нормализуется в именительный падеж для UI.
LIBERATED_REGION_TAIL = (
    r"((?:[А-ЯЁ][А-Яа-яЁё\-]+\s+){1,3}"
    r"(?:области|область|края|край|Республики|Республике))"
)
LIBERATED_PATTERNS = (
    (re.compile(r"освобождением\s+населенного\s+пункта\s+(.+?)\s+" + LIBERATED_REGION_TAIL + r"\.", re.I), False),
    (re.compile(r"освободили\s+населенные\s+пункты\s+(.+?)\s+в\s+" + LIBERATED_REGION_TAIL + r"\.", re.I), True),
    (re.compile(r"освободили\s+населенный\s+пункт\s+(.+?)\s+в\s+" + LIBERATED_REGION_TAIL + r"\.", re.I), False),
    (re.compile(r"установили\s+контроль\s+над\s+населенным\s+пунктом\s+(.+?)\s+в\s+" + LIBERATED_REGION_TAIL + r"\.", re.I), False),
    (re.compile(r"взяли\s+под\s+контроль\s+населенный\s+пункт\s+(.+?)\s+в\s+" + LIBERATED_REGION_TAIL + r"\.", re.I), False),
)
LIBERATED_GROUP_RE = re.compile(r"группировки(?:\s+войск)?\s+«([^»]+)»", re.I)


def _normalize_region(region: str) -> str:
    words = region.strip().split()
    if not words:
        return region
    out = []
    for word in words[:-1]:
        if word.endswith("ой"):
            word = word[:-2] + "ая"
        elif word.endswith("ого"):
            word = word[:-3] + "ий"
        elif word.endswith("ей"):
            word = word[:-2] + "яя"
        out.append(word)
    last = words[-1]
    if last == "области":
        last = "область"
    elif last in ("Республики", "Республике"):
        last = "Республика"
    elif last == "края":
        last = "край"
    out.append(last)
    return " ".join(out)


def extract_liberated_settlements(posts: list[dict] | None) -> list[dict]:
    """Извлечь liberated/control НП из постов, не привязываясь к id постов."""
    found: list[dict] = []
    seen: set[tuple[str, str]] = set()
    ordered = sorted(posts or [], key=lambda p: int(p.get("id") or 0))
    for post in ordered:
        text = re.sub(r"\s+", " ", str(post.get("text") or "")).strip()
        if not text or not post.get("datetime"):
            continue
        group_match = LIBERATED_GROUP_RE.search(text)
        group = group_match.group(1).strip() if group_match else None
        try:
            published_at, _ = published_times(post["datetime"])
        except Exception:
            continue
        for pattern, multiple in LIBERATED_PATTERNS:
            match = pattern.search(text)
            if not match:
                continue
            names_raw = match.group(1).strip()
            names = (
                [x.strip() for x in re.split(r"\s*,\s*|\s+и\s+", names_raw) if x.strip()]
                if multiple else [names_raw]
            )
            region = _normalize_region(match.group(2).strip())
            quote = match.group(0)
            for name in names:
                key = (name, region)
                if key in seen:
                    continue
                seen.add(key)
                found.append({
                    "name": name,
                    "region": region,
                    "group": group,
                    "published_at": published_at,
                    "source_name": "Минобороны России",
                    "source_url": f"https://t.me/mod_russia/{post.get('id')}",
                    "quote": quote,
                })
    return found


def merge_liberated(existing: list[dict], incoming: list[dict]) -> list[dict]:
    """Дополнить liberated без дублей по (name, region); файл — ASC."""
    merged: list[dict] = []
    seen: set[tuple[str, str]] = set()
    for item in list(existing) + list(incoming):
        name = str(item.get("name") or "").strip()
        region = str(item.get("region") or "").strip()
        if not name or not region:
            continue
        key = (name, region)
        if key in seen:
            continue
        seen.add(key)
        merged.append(item)
    merged.sort(key=lambda x: str(x.get("published_at") or ""))
    return merged


def _fmt_date(day: date) -> str:
    return day.strftime("%d.%m.%Y")


def build_horizons(daily: list[dict], lex: dict, feature_start: str | date) -> list[dict]:
    """Горизонты от даты запуска; только явные сводки slice=day_total."""
    start = date.fromisoformat(feature_start) if isinstance(feature_start, str) else feature_start
    out = []
    for key, days in HORIZON_SPECS:
        end = start + timedelta(days=days - 1)
        period = _fmt_date(start) if days == 1 else f"{_fmt_date(start)}–{_fmt_date(end)}"
        destroyed: dict[str, int] = defaultdict(int)
        suppressed: dict[str, int] = defaultdict(int)
        used = []
        for report in daily:
            if report.get("slice") != "day_total":
                continue
            published = _parse_dt(report.get("published_at"))
            if published is None:
                continue
            day = published.astimezone(MSK).date()
            if not (start <= day <= end):
                continue
            used.append(report.get("report_id"))
            for item in report.get("destroyed") or []:
                destroyed[item["target_type"]] += int(item["count"])
            for item in report.get("suppressed_ew") or []:
                suppressed[item["target_type"]] += int(item["count"])
        out.append({
            "key": key,
            "label": (lex.get("horizon_labels") or {}).get(key, key),
            "period": period,
            "source_name": "Минобороны России",
            "reports_count": len(used),
            "destroyed": [
                {
                    "target_type": tt,
                    "label": (lex.get("target_labels") or {}).get(tt, tt),
                    "unit": (lex.get("units") or {}).get(tt, ""),
                    "count": count,
                }
                for tt, count in sorted(destroyed.items())
            ],
            "suppressed_ew": [
                {
                    "target_type": tt,
                    "label": (lex.get("target_labels") or {}).get(tt, tt),
                    "unit": (lex.get("units") or {}).get(tt, ""),
                    "count": count,
                }
                for tt, count in sorted(suppressed.items())
            ],
        })
    return out


def _latest_material_date(payload: dict) -> str | None:
    latest: datetime | None = None
    for key in ("daily_defense_reports", "enemy_damage_reports"):
        for report in payload.get(key) or []:
            dt = _parse_dt(report.get("published_at"))
            if dt is not None and (latest is None or dt > latest):
                latest = dt
    return latest.astimezone(MSK).date().isoformat() if latest is not None else None


def _empty_payload(now: datetime) -> dict:
    day = now.astimezone(MSK).date().isoformat()
    return {
        "schema": SCHEMA,
        "generated_for": day,
        "feature_start": day,
        "source_name": "Минобороны России",
        "daily_defense_reports": [],
        "enemy_damage_reports": [],
        "horizons": [],
        "enemy_context": {
            "scale_districts": None,
            "cumulative_losses": None,
            "group_losses": [],
            "liberated_settlements": [],
        },
    }


def _load_payload(path: Path, base_path: Path | None, now: datetime) -> dict:
    source = path if path.is_file() else (Path(base_path) if base_path and Path(base_path).is_file() else None)
    if source is None:
        return _empty_payload(now)
    return json.loads(source.read_text(encoding="utf-8-sig"))


def _atomic_write(path: Path, payload: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_name(f".{path.name}.{os.getpid()}.tmp")
    body = json.dumps(payload, ensure_ascii=False, indent=1) + "\n"
    try:
        temp.write_text(body, encoding="utf-8")
        os.replace(temp, path)
    finally:
        if temp.exists():
            try:
                temp.unlink()
            except OSError:
                pass


def refresh_tz5_reports(
    path: Path | str = ROOT / "tz5_reports.json",
    posts: list[dict] | None = None,
    now: datetime | None = None,
    max_age_hours: int = MAX_AGE_HOURS,
    feed_fetcher=fetch_mod_russia_posts,
    base_path: Path | str | None = DEFAULT_BASE_PATH,
    lexicon_path: Path | str | None = None,
    log=print,
) -> dict:
    """Дополнить tz5_reports.json и вернуть сводку операции.

    ``posts`` можно передать для детерминированного теста/повторного разбора.
    При сбое канала (feed_fetcher бросил исключение) файл не изменяется,
    возвращается ok=False и пишется ровно одна строка лога.
    """
    moment = _as_utc(now)
    path = Path(path)
    base = Path(base_path) if base_path else None

    try:
        payload = _load_payload(path, base, moment)
    except Exception as ex:
        message = f"[TZ5] файл сводок не прочитан ({type(ex).__name__}: {ex}); файл не изменён"
        if log:
            log(message)
        return {"ok": False, "written": False, "message": message}

    if posts is None:
        try:
            posts, partial = feed_fetcher(now=moment, max_age_hours=max_age_hours)
        except Exception as ex:
            existing_daily = len(payload.get("daily_defense_reports") or [])
            existing_enemy = len(payload.get("enemy_damage_reports") or [])
            error = re.sub(r"\s+", " ", f"{type(ex).__name__}: {ex}")[:220]
            message = (
                f"[TZ5] @mod_russia недоступен: {error}; сводки сохранены "
                f"(daily={existing_daily}, enemy={existing_enemy})"
            )
            if log:
                log(message)
            return {"ok": False, "written": False, "message": message, "partial": False}
    else:
        partial = False

    incoming_daily: list[dict] = []
    incoming_enemy: list[dict] = []
    parse_errors = 0
    for post in posts:
        try:
            report = parse_mod_post(post)
        except Exception:
            parse_errors += 1
            continue
        if report is None:
            continue
        data = report.to_dict()
        mark_auto_verified(data)
        if data.get("entity_type") == "daily_defense_report":
            incoming_daily.append(data)
        elif data.get("entity_type") == "enemy_damage_report":
            incoming_enemy.append(data)

    incoming_liberated = extract_liberated_settlements(posts)
    daily, added_daily, duplicates_daily = merge_reports(
        payload.get("daily_defense_reports") or [], incoming_daily
    )
    enemy, added_enemy, duplicates_enemy = merge_reports(
        payload.get("enemy_damage_reports") or [], incoming_enemy
    )
    payload["daily_defense_reports"] = daily
    payload["enemy_damage_reports"] = enemy
    context = payload.get("enemy_context")
    if not isinstance(context, dict):
        context = {}
        payload["enemy_context"] = context
    context.setdefault("scale_districts", None)
    context.setdefault("cumulative_losses", None)
    context.setdefault("group_losses", [])
    existing_liberated = list(context.get("liberated_settlements") or [])
    context["liberated_settlements"] = merge_liberated(existing_liberated, incoming_liberated)
    added_liberated = len(context["liberated_settlements"]) - len(existing_liberated)
    payload.setdefault("schema", SCHEMA)
    payload.setdefault("source_name", "Минобороны России")
    payload.setdefault("feature_start", _latest_material_date(payload) or moment.astimezone(MSK).date().isoformat())
    latest_date = _latest_material_date(payload)
    if latest_date:
        payload["generated_for"] = latest_date

    if lexicon_path is None:
        # В полном локальном репозитории лексикон лежит в ui/src/main/resources,
        # в плоском snapshot-репозитории CI — в корне рядом с коннектором.
        for candidate in (DEFAULT_LEXICON_PATH, ROOT_LEXICON_PATH):
            if candidate.is_file():
                lexicon_path = candidate
                break

    lex = None
    if lexicon_path and Path(lexicon_path).is_file():
        try:
            lex = json.loads(Path(lexicon_path).read_text(encoding="utf-8-sig"))
        except Exception:
            lex = None
    if lex is not None:
        payload["horizons"] = build_horizons(daily, lex, payload["feature_start"])

    try:
        _atomic_write(path, payload)
    except Exception as ex:
        message = f"[TZ5] не удалось записать {path.name}: {type(ex).__name__}: {ex}; прежние сводки сохранены"
        if log:
            log(message)
        return {"ok": False, "written": False, "message": message, "partial": partial}

    return {
        "ok": True,
        "written": True,
        "path": str(path),
        "daily": len(daily),
        "enemy": len(enemy),
        "added_daily": added_daily,
        "added_enemy": added_enemy,
        "duplicates": duplicates_daily + duplicates_enemy,
        "liberated": len(context["liberated_settlements"]),
        "added_liberated": added_liberated,
        "parse_errors": parse_errors,
        "partial": partial,
        "generated_for": payload.get("generated_for"),
        "feature_start": payload.get("feature_start"),
        "horizons": [
            {"key": h.get("key"), "period": h.get("period"), "reports_count": h.get("reports_count")}
            for h in payload.get("horizons") or []
        ],
    }


__all__ = [
    "FEED_URL", "FEED_CHANNEL", "MAX_AGE_HOURS", "ModFeedUnavailable",
    "parse_feed_html", "fetch_mod_russia_posts", "report_post_id",
    "merge_reports", "mark_auto_verified", "extract_liberated_settlements",
    "merge_liberated", "build_horizons", "refresh_tz5_reports",
]
