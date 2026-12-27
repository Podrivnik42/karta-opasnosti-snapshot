"""MAX public HTML adapter (MS-2b/MS-2c).

GET без cookies/API-ключей: прямые страницы max.ru/<slug> отдают SSR-ленту
с time[datetime] и li.channel-posts__item при не-браузерном UA; для /join/*
используется мобильный UA. Парсер идемпотентен по post_id (href поста).
"""
from __future__ import annotations

import html
import re
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Callable, Iterable

MAX_POLL_INTERVAL_SECONDS = 60
MAX_POSTS_PER_CHANNEL = 200
MAX_DIRECT_UA = "Python-urllib/3.13"
MAX_JOIN_UA = (
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
    "Chrome/120 Mobile Safari/537.36"
)

_POST_BLOCK_RE = re.compile(
    r'<li class="channel-posts__item.*?(?=<li class="channel-posts__item|</ul>)',
    re.S,
)
_TIME_RE = re.compile(r'<time[^>]*datetime="([^"]+)"')
_POST_HREF_RE = re.compile(r'href="(https://max\.ru/[^"#?]+)"')
_CONTENT_RE = re.compile(
    r'<p[^>]*class="[^"]*channel-post__content[^"]*"[^>]*>(.*?)</p>', re.S
)


def user_agent_for(url: str) -> str:
    return MAX_JOIN_UA if "/join/" in url else MAX_DIRECT_UA


def parse_max_timestamp(value: str) -> datetime:
    """ISO-8601 MAX -> aware UTC; naive считается UTC (нормализация в UTC)."""
    dt = datetime.fromisoformat(value.strip().replace("Z", "+00:00"))
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc)


def parse_max_posts(page: str) -> list[dict]:
    """Вернуть посты MAX: [{post_id, at: aware UTC, text}] по возрастанию времени.

    Разметка: li.channel-posts__item → a[href=.../post] → p.channel-post__content,
    time[datetime]. Повторный разбор того же HTML даёт тот же результат.
    """
    result: dict[str, dict] = {}
    for index, block in enumerate(_POST_BLOCK_RE.findall(page or "")):
        tm = _TIME_RE.search(block)
        if not tm:
            continue
        try:
            at = parse_max_timestamp(tm.group(1))
        except (TypeError, ValueError):
            continue
        href_m = _POST_HREF_RE.search(block)
        post_id = href_m.group(1) if href_m else f"max-{int(at.timestamp())}-{index}"
        content_m = _CONTENT_RE.search(block)
        raw = content_m.group(1) if content_m else block
        text = html.unescape(re.sub(r"<[^>]+>", " ", raw))
        text = re.sub(r"\s+", " ", text).strip()
        if not text:
            continue
        result[post_id] = {"post_id": post_id, "at": at, "text": text}
    return sorted(result.values(), key=lambda p: p["at"])


def fetch_channel_messages(page: str) -> list[tuple[datetime, str]]:
    """Совместимый с mchs_connector формат [(datetime, text)] (старые → новые)."""
    return [(p["at"], p["text"]) for p in parse_max_posts(page)]


def max_page_url(channel_or_url: str) -> str:
    return channel_or_url if channel_or_url.startswith(("http://", "https://")) else f"https://max.ru/{channel_or_url}"


@dataclass
class MaxRequestStats:
    requests: int = 0
    ok: int = 0
    http_429: int = 0
    http_5xx: int = 0
    http_other: int = 0
    network_errors: int = 0
    bytes: int = 0
    by_channel: dict[str, dict] = field(default_factory=dict)

    def record(self, channel: str, status: int | None, nbytes: int = 0, error: bool = False) -> None:
        self.requests += 1
        self.bytes += nbytes
        row = self.by_channel.setdefault(channel, {"requests": 0, "ok": 0, "http_429": 0, "http_5xx": 0, "errors": 0})
        row["requests"] += 1
        if status == 200:
            self.ok += 1
            row["ok"] += 1
        elif status == 429:
            self.http_429 += 1
            row["http_429"] += 1
        elif status is not None and 500 <= status < 600:
            self.http_5xx += 1
            row["http_5xx"] += 1
        elif error:
            self.network_errors += 1
            row["errors"] += 1
        else:
            self.http_other += 1
            row["errors"] += 1

    def summary(self) -> dict:
        n = self.requests
        return {
            "requests": n,
            "ok": self.ok,
            "http_429": self.http_429,
            "http_5xx": self.http_5xx,
            "http_other": self.http_other,
            "network_errors": self.network_errors,
            "bytes": self.bytes,
            "share_429": round(self.http_429 / n, 4) if n else 0.0,
            "share_5xx": round(self.http_5xx / n, 4) if n else 0.0,
            "by_channel": self.by_channel,
        }


def fetch_max_html(
    url: str,
    *,
    timeout: float = 20.0,
    attempts: int = 4,
    sleep: Callable[[float], None] = time.sleep,
    stats: MaxRequestStats | None = None,
    channel: str | None = None,
    opener: Callable[[str, str, float], str] | None = None,
) -> str:
    """GET без cookies с backoff на 429/5xx/сеть; вернуть HTML или поднять ошибку."""
    channel = channel or url
    last_exc: Exception | None = None
    for attempt in range(attempts):
        try:
            if opener is not None:
                body = opener(url, user_agent_for(url), timeout)
            else:
                req = urllib.request.Request(
                    url, headers={"User-Agent": user_agent_for(url), "Accept": "text/html"}
                )
                with urllib.request.urlopen(req, timeout=timeout) as response:
                    body = response.read().decode("utf-8", "replace")
                    if stats is not None:
                        stats.record(channel, response.status, len(body))
            if opener is not None and stats is not None:
                stats.record(channel, 200, len(body))
            return body
        except urllib.error.HTTPError as exc:
            last_exc = exc
            if stats is not None:
                stats.record(channel, exc.code)
            if exc.code in (429,) or 500 <= exc.code < 600:
                if attempt + 1 < attempts:
                    sleep(min(300.0, float(2 ** attempt)))
                    continue
            raise
        except (urllib.error.URLError, TimeoutError, OSError) as exc:
            last_exc = exc
            if stats is not None:
                stats.record(channel, None, error=True)
            if attempt + 1 < attempts:
                sleep(min(300.0, float(2 ** attempt)))
                continue
            raise
    raise RuntimeError(f"MAX GET failed: {last_exc}")


@dataclass
class MaxPostRing:
    """Кольцевой буфер последних 200 постов канала (ключ — post_id)."""
    limit: int = MAX_POSTS_PER_CHANNEL
    posts: list[dict] = field(default_factory=list)

    def merge(self, fresh: Iterable[dict]) -> list[dict]:
        by_id = {p["post_id"]: p for p in self.posts}
        for p in fresh:
            by_id[p["post_id"]] = p
        self.posts = sorted(by_id.values(), key=lambda p: p["at"])[-self.limit :]
        return self.posts

    def fresh(self, posts: Iterable[dict]) -> list[dict]:
        known = {p["post_id"] for p in self.posts}
        last_at = max((p["at"] for p in self.posts), default=None)
        out = []
        for p in posts:
            if p["post_id"] in known:
                continue
            if last_at is not None and p["at"] <= last_at:
                continue
            out.append(p)
        return out


@dataclass
class MaxPollAttempt:
    channel_id: str
    url: str
    polled_at: float
    status: int | None = None
    posts: list[dict] = field(default_factory=list)
    fresh: list[dict] = field(default_factory=list)
    error: str | None = None
    latency_seconds: float | None = None


class MaxPoller:
    """Тестируемый планировщик MAX: каждый канал не чаще interval_seconds (60с)."""

    def __init__(
        self,
        channels: list[dict],
        *,
        interval_seconds: float = MAX_POLL_INTERVAL_SECONDS,
        fetch_html: Callable[..., str] | None = None,
        parse: Callable[[str], list[dict]] = parse_max_posts,
        sleep: Callable[[float], None] = time.sleep,
        stats: MaxRequestStats | None = None,
        ring_limit: int = MAX_POSTS_PER_CHANNEL,
        attempts: int = 4,
    ):
        self.channels = {c["id"]: c for c in channels}
        self.interval_seconds = interval_seconds
        self.fetch_html = fetch_html or (lambda url, **kw: fetch_max_html(url, **kw))
        self.parse = parse
        self.sleep = sleep
        self.stats = stats or MaxRequestStats()
        self.rings = {c["id"]: MaxPostRing(ring_limit) for c in channels}
        self.next_due: dict[str, float] = {c["id"]: 0.0 for c in channels}
        self.attempts_log: list[MaxPollAttempt] = []
        self._attempts = attempts

    def due(self, now: float) -> list[str]:
        return [cid for cid, due in self.next_due.items() if now >= due]

    def poll_due(self, now: float) -> list[MaxPollAttempt]:
        out: list[MaxPollAttempt] = []
        for cid in self.due(now):
            self.next_due[cid] = now + self.interval_seconds
            ch = self.channels[cid]
            attempt = MaxPollAttempt(channel_id=cid, url=ch["url"], polled_at=now)
            try:
                page = self.fetch_html(
                    ch["url"], sleep=self.sleep, stats=self.stats, channel=cid, attempts=self._attempts
                )
                attempt.status = 200
                attempt.posts = self.parse(page)
                attempt.fresh = self.rings[cid].fresh(attempt.posts)
                self.rings[cid].merge(attempt.posts)
                if attempt.fresh:
                    attempt.latency_seconds = max(0.0, now - max(p["at"].timestamp() for p in attempt.fresh))
            except Exception as exc:  # один канал не валит остальные
                attempt.error = f"{type(exc).__name__}: {exc}"
            self.attempts_log.append(attempt)
            out.append(attempt)
        return out

    def run_for(self, duration_seconds: float, *, start: float = 0.0, step: float = 1.0) -> list[MaxPollAttempt]:
        """Имитация цикла: тики по step секунд от start до start+duration."""
        attempts: list[MaxPollAttempt] = []
        t = start
        end = start + duration_seconds
        while t <= end + 1e-9:
            attempts.extend(self.poll_due(t))
            t += step
        return attempts


def poll_interval_summary(enabled_channels: int, interval_seconds: int = MAX_POLL_INTERVAL_SECONDS) -> dict:
    per_hour = enabled_channels * (3600 / interval_seconds)
    return {
        "enabled_channels": enabled_channels,
        "interval_seconds": interval_seconds,
        "requests_per_hour": int(per_hour),
        "average_requests_per_second": round(per_hour / 3600, 4),
        "max_latency_target_seconds": 180,
        "poll_interval_seconds": interval_seconds,
    }
