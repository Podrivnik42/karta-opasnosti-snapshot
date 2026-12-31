"""R4: слой 1 «Радиационный фон» по открытым данным ФИАЦ Росгидромета.

Публичный JSON feerc.ru: источник=1 (Росгидромет), параметр=1 (МЭД),
единица источника — мкР/ч. Внутри храним и мкР/ч, и мкЗв/ч (value/100).
Свежесть определяется датой последнего ЗАМЕРА в постах, а не временем опроса.
"""
from __future__ import annotations

from datetime import datetime, timedelta, timezone
import json
import re
import statistics
import urllib.error
import urllib.request

MSK = timezone(timedelta(hours=3))
FEERC_PAGE_URL = "https://feerc.ru/RadiationMonitoring/"
FEERC_DATA_URL = (
    "https://feerc.ru/radiationmonitoring/application/services/getData.php"
    "?lang=ru&source=1&type=1&tind=0&valid={valid}"
)
NORMAL_LIMIT_MKR = 35.0  # ориентир владельца: 0,30 мкЗв/ч ≈ 35 мкР/ч
SUPPORTED_VALID_HOURS = (3, 12, 24)


def _as_msk(value: str | None) -> datetime | None:
    if not value:
        return None
    try:
        dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return None
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(MSK)


def normalize_feerc_posts(items: list[dict]) -> list[dict]:
    posts: list[dict] = []
    for item in items or []:
        if not isinstance(item, dict):
            continue
        name = str(item.get("name") or "").strip()
        ind = str(item.get("ind") or "").strip()
        date = str(item.get("date") or "").strip()
        time = str(item.get("time") or "").strip()
        try:
            measured = datetime.strptime(f"{date} {time}", "%d.%m.%Y %H:%M").replace(tzinfo=MSK)
        except ValueError:
            continue
        try:
            value = float(str(item.get("value", "")).replace(",", "."))
            lat = float(str(item.get("lat", "")).replace(",", "."))
            lon = float(str(item.get("lng", "")).replace(",", "."))
        except (TypeError, ValueError):
            continue
        if not name or not (-90.0 <= lat <= 90.0 and -180.0 <= lon <= 180.0):
            continue
        posts.append({
            "id": ind or f"{name}@{lat},{lon}",
            "name": name,
            "lat": lat,
            "lon": lon,
            "value_mkr_h": value,
            "value_usv_h": round(value / 100.0, 4),
            "date": date,
            "time": time,
            "measured_at": measured.isoformat(timespec="seconds"),
        })
    return posts


def build_rhb_background(
    raw_posts: list[dict],
    fetched_at: datetime | None = None,
    valid_hours: int = 24,
) -> dict | None:
    posts = normalize_feerc_posts(raw_posts)
    if not posts:
        return None
    measured = max(_as_msk(p["measured_at"]) for p in posts)
    values = [p["value_mkr_h"] for p in posts]
    fetched = fetched_at or datetime.now(timezone.utc)
    if fetched.tzinfo is None:
        fetched = fetched.replace(tzinfo=timezone.utc)
    return {
        "schema": "rhb.background.v1",
        "source": "Росгидромет (ФИАЦ)",
        "source_url": FEERC_PAGE_URL,
        "unit": "мкР/ч",
        "valid_hours": int(valid_hours),
        "measured_at": measured.strftime("%d.%m.%Y %H:%M"),
        "measured_at_iso": measured.isoformat(timespec="seconds"),
        "fetched_at": fetched.astimezone(timezone.utc).isoformat(timespec="seconds"),
        "normal_limit_mkr": NORMAL_LIMIT_MKR,
        "normal_limit_usv_h": 0.30,
        "posts": sorted(posts, key=lambda p: (p["name"], p["id"])),
        "stats": {
            "count": len(posts),
            "min_mkr": min(values),
            "max_mkr": max(values),
            "median_mkr": statistics.median(values),
            "above_norm": sum(1 for v in values if v > NORMAL_LIMIT_MKR),
        },
    }


def fetch_feerc_posts(valid_hours: int = 24, timeout: int = 40) -> list[dict]:
    if valid_hours not in SUPPORTED_VALID_HOURS:
        raise ValueError(f"valid_hours must be one of {SUPPORTED_VALID_HOURS}")
    url = FEERC_DATA_URL.format(valid=valid_hours)
    req = urllib.request.Request(url, headers={
        "User-Agent": "Mozilla/5.0 (compatible; inform-byuro/1.0)",
        "Accept": "application/json, text/plain, */*",
        "Cache-Control": "no-cache",
    })
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        data = json.loads(resp.read().decode("utf-8-sig"))
    if not isinstance(data, dict) or int(data.get("status", 0)) != 1 or not isinstance(data.get("data"), list):
        raise RuntimeError("FEERC getData: неожиданный формат ответа")
    return data["data"]


def fetch_rhb_background(valid_hours: int = 24, now: datetime | None = None, timeout: int = 40) -> dict | None:
    return build_rhb_background(fetch_feerc_posts(valid_hours, timeout), fetched_at=now, valid_hours=valid_hours)


_EXPLICIT_CHEM_TYPES = {"chemical", "radiation", "radiological", "bio", "biological", "nuclear", "rhb"}
_CHEM_TEXT = re.compile(
    r"химическ\w*\s+(?:опасност|заражен)|радиационн\w*\s+(?:опасност|обстановк)|"
    r"бактериологическ\w*\s+опасност|выброс\w*\s+(?:хлора|аммиака)|РХБ\s+обстановк",
    re.IGNORECASE,
)


def build_rhb_events(events: list[dict] | None) -> list[dict]:
    """R4-2: только явные химические/радиационные/биологические события.

    Ничего не достраиваем: если явных совпадений нет, список пуст, и UI
    показывает честную строку «изменений не зафиксировано…».
    """
    out: list[dict] = []
    for event in events or []:
        if not isinstance(event, dict):
            continue
        dtype = str(event.get("danger_type") or event.get("dangerType") or "").lower()
        text = " ".join(str(event.get(k) or "") for k in ("place", "source_text", "title", "detail"))
        if dtype not in _EXPLICIT_CHEM_TYPES and not _CHEM_TEXT.search(text):
            continue
        out.append({
            "region_code": event.get("region_code") or event.get("regionCode"),
            "danger_type": dtype or "chemical",
            "level": event.get("level"),
            "status": event.get("status"),
            "place": event.get("place"),
            "occurred_at": event.get("occurred_at") or event.get("occurredAt"),
            "source": event.get("source") or event.get("source_group"),
            "quote": (event.get("source_text") or event.get("title") or text).strip()[:600],
        })
    return out


__all__ = [
    "FEERC_PAGE_URL",
    "FEERC_DATA_URL",
    "NORMAL_LIMIT_MKR",
    "SUPPORTED_VALID_HOURS",
    "normalize_feerc_posts",
    "build_rhb_background",
    "fetch_feerc_posts",
    "fetch_rhb_background",
    "build_rhb_events",
]
