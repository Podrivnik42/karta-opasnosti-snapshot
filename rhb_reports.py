"""TZ-EVENING-FINAL-1540: строгий разбор РХБ-строк из постов.

Парсер принимает только явную строку вида
«РХБ обстановка: нормальная» / «Радиационная, химическая и биологическая
обстановка — не нормальная». Ничего не додумывает: нет явной строки — нет записи.
"""
from __future__ import annotations

from datetime import datetime, timezone
import re
from typing import Iterable

from defense_reports import MSK

RHB_STATUS_NORMAL = "нормальная"
RHB_STATUS_NOT_NORMAL = "не нормальная"

_PHRASE = (
    r"(?:РХБ(?:\s*-\s*)?\s+обстановк[а-я]*"
    r"|радиационная\s*,?\s*химическая\s+и\s+биологическая\s+обстановк[а-я]*"
    r"|радиационная\s+обстановк[а-я]*"
    r"|химическая\s+обстановк[а-я]*"
    r"|биологическая\s+обстановк[а-я]*)"
)
RHB_LINE_RE = re.compile(
    _PHRASE + r"\s*(?::|-|–|—)?\s*(?P<status>не\s+нормальная|нормальная)",
    re.IGNORECASE,
)


def _post_datetime(post: dict) -> datetime | None:
    value = post.get("datetime", post.get("at"))
    if isinstance(value, datetime):
        dt = value
    elif isinstance(value, str) and value.strip():
        try:
            dt = datetime.fromisoformat(value.strip().replace("Z", "+00:00"))
        except ValueError:
            return None
    else:
        return None
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc)


def _source_time(dt: datetime) -> str:
    return dt.astimezone(MSK).strftime("%d.%m.%Y %H:%M")


def _slice_label(dt: datetime) -> str:
    local = dt.astimezone(MSK)
    return ("утро " if local.hour < 12 else "вечер ") + local.strftime("%d.%m")


def _normalize_status(raw: str) -> str:
    value = re.sub(r"\s+", " ", raw.strip().lower())
    return RHB_STATUS_NOT_NORMAL if value.startswith("не") else RHB_STATUS_NORMAL


def extract_rhb_entries(
    posts: Iterable[dict] | None,
    source_name: str | None = None,
) -> list[dict]:
    """Вернуть найденные РХБ-записи с внутренним post_id и datetime."""
    out: list[dict] = []
    for post in posts or []:
        if not isinstance(post, dict):
            continue
        text = str(post.get("text") or "")
        if not text:
            continue
        post_id = post.get("post_id", post.get("id"))
        if post_id is None or str(post_id).strip() == "":
            continue
        dt = _post_datetime(post)
        if dt is None:
            continue
        match = RHB_LINE_RE.search(text)
        if not match:
            continue
        name = str(post.get("source_name") or source_name or "").strip()
        if not name:
            continue
        quote = re.sub(r"\s+", " ", match.group(0)).strip()
        out.append({
            "post_id": str(post_id),
            "datetime": dt,
            "slice": _slice_label(dt),
            "source_time": _source_time(dt),
            "status": _normalize_status(match.group("status")),
            "source_name": name,
            "quote": quote,
        })
    return out


def build_rhb_report(
    posts: Iterable[dict] | None,
    source_name: str | None = None,
) -> dict | None:
    """Собрать rhb_report; дубли одного post_id схлопываются, история ASC."""
    entries = extract_rhb_entries(posts, source_name=source_name)
    by_post: dict[str, dict] = {}
    for entry in sorted(entries, key=lambda e: (e["datetime"], e["post_id"])):
        by_post[entry["post_id"]] = entry
    if not by_post:
        return None
    ordered = sorted(by_post.values(), key=lambda e: (e["datetime"], e["post_id"]))
    latest = ordered[-1]
    history = [
        {
            "slice": e["slice"],
            "source_time": e["source_time"],
            "status": e["status"],
            "source_name": e["source_name"],
        }
        for e in ordered
    ]
    return {
        "source_time": latest["source_time"],
        "source_name": latest["source_name"],
        "status": latest["status"],
        "quote": latest["quote"],
        "slice_at": latest["datetime"].astimezone(MSK).isoformat(timespec="seconds"),
        "history": history,
    }


__all__ = [
    "RHB_STATUS_NORMAL",
    "RHB_STATUS_NOT_NORMAL",
    "RHB_LINE_RE",
    "extract_rhb_entries",
    "build_rhb_report",
]
