"""ТЗ-6 B3: суточные срезы 06:00/18:00 по времени РЕГИОНА (астрономические).

Коннектор формирует срез в снапшоте: chip_slices.by_region[<код>] = сущность
с меткой времени slice_at (ISO с смещением региона) и label (06:00|18:00).
Срезы не суммируются; метео — исключение (реальное время, срезы не применяются).

Реализация не зависит от системной tzdata (на Windows её нет): для регионов РФ
используются фиксированные смещения (перехода на летнее время в РФ нет).
"""
from __future__ import annotations

from datetime import datetime, time, timedelta, timezone
from typing import Iterable

SCHEDULE = "06:00/18:00"
DEFAULT_TZ = "Asia/Novosibirsk"

# IANA-имя -> смещение от UTC в часах.
TZ_OFFSET_HOURS: dict[str, int] = {
    "Europe/Kaliningrad": 2,
    "Europe/Moscow": 3,
    "Europe/Samara": 4,
    "Europe/Astrakhan": 4,
    "Europe/Ulyanovsk": 4,
    "Europe/Saratov": 4,
    "Asia/Yekaterinburg": 5,
    "Asia/Omsk": 6,
    "Asia/Novosibirsk": 7,
    "Asia/Tomsk": 7,
    "Asia/Krasnoyarsk": 7,
    "Asia/Irkutsk": 8,
    "Asia/Yakutsk": 9,
    "Asia/Chita": 9,
    "Asia/Vladivostok": 10,
    "Asia/Magadan": 11,
    "Asia/Sakhalin": 11,
    "Asia/Kamchatka": 12,
    "Asia/Anadyr": 12,
}

# Регион -> IANA-пояс (сверено с RegionCatalog.kt: 85 субъектов; территории — отдельно).
_TZ_GROUPS: dict[str, tuple[str, ...]] = {
    "Europe/Kaliningrad": ("RU-KGD",),
    "Europe/Moscow": (
        "RU-AD", "RU-BEL", "RU-BRY", "RU-VLA", "RU-VLG", "RU-VOR", "RU-IVA", "RU-KIR", "RU-KLU",
        "RU-KOS", "RU-KRS", "RU-LEN", "RU-LIP", "RU-MOS", "RU-MOW", "RU-MUR", "RU-NEN", "RU-NGR",
        "RU-NIZ", "RU-ORL", "RU-PNZ", "RU-PSK", "RU-ROS", "RU-RYA", "RU-SMO", "RU-SPE", "RU-TAM",
        "RU-TA", "RU-TVE", "RU-TUL", "RU-YAR", "RU-STA", "RU-KDA", "RU-KL", "RU-IN", "RU-KB",
        "RU-KC", "RU-CE", "RU-DA", "RU-SE", "RU-ME", "RU-MO", "RU-CU", "RU-CR", "RU-SEV",
        "RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP", "RU-KR", "RU-KO", "RU-ARK", "RU-VGG",
    ),
    "Europe/Samara": ("RU-SAM", "RU-UD"),
    "Europe/Astrakhan": ("RU-AST",),
    "Europe/Ulyanovsk": ("RU-ULY",),
    "Europe/Saratov": ("RU-SAR",),
    "Asia/Yekaterinburg": (
        "RU-SVE", "RU-CHE", "RU-KGN", "RU-TYU", "RU-KHM", "RU-YAN", "RU-PER", "RU-BA", "RU-ORE",
    ),
    "Asia/Omsk": ("RU-OMS",),
    "Asia/Novosibirsk": ("RU-NVS", "RU-ALT", "RU-AL", "RU-KEM"),
    "Asia/Tomsk": ("RU-TOM",),
    "Asia/Krasnoyarsk": ("RU-KYA", "RU-KK", "RU-TY"),
    "Asia/Irkutsk": ("RU-IRK", "RU-BU"),
    "Asia/Yakutsk": ("RU-SA", "RU-AMU"),
    "Asia/Chita": ("RU-ZAB",),
    "Asia/Vladivostok": ("RU-PRI", "RU-KHA", "RU-YEV"),
    "Asia/Magadan": ("RU-MAG",),
    "Asia/Sakhalin": ("RU-SAK",),
    "Asia/Kamchatka": ("RU-KAM",),
    "Asia/Anadyr": ("RU-CHU",),
}

REGION_TIMEZONES: dict[str, str] = {code: tz for tz, codes in _TZ_GROUPS.items() for code in codes}
REGION_CODES: tuple[str, ...] = tuple(sorted(REGION_TIMEZONES))
FEED_ONLY_CODES: tuple[str, ...] = ("RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP")
ALL_CODES: tuple[str, ...] = REGION_CODES


class RegionZone:
    """Лёгкий часовой пояс региона: IANA-имя + фиксированное смещение."""

    def __init__(self, key: str, hours: int) -> None:
        self.key = key
        self.hours = hours
        self.tz = timezone(timedelta(hours=hours), key)

    def utcoffset(self, dt: datetime | None) -> timedelta:
        return self.tz.utcoffset(dt)


def zone_for(region_code: str | None) -> RegionZone:
    code = (region_code or "").strip().upper()
    key = REGION_TIMEZONES.get(code, DEFAULT_TZ)
    return RegionZone(key, TZ_OFFSET_HOURS[key])


def astronomical_slice(now: datetime, region_code: str | None) -> dict:
    """Ближайшая прошедшая граница 06:00/18:00 по времени региона (не восход/закат).

    До 06:00 — вчерашние 18:00; 06:00–17:59 — сегодняшние 06:00; с 18:00 — сегодняшние 18:00.
    """
    code = (region_code or "").strip().upper()
    zone = zone_for(code)
    local = now.replace(tzinfo=zone.tz) if now.tzinfo is None else now.astimezone(zone.tz)
    today = local.date()
    today6 = datetime.combine(today, time(6, 0), tzinfo=zone.tz)
    today18 = datetime.combine(today, time(18, 0), tzinfo=zone.tz)
    if local >= today18:
        boundary = today18
    elif local >= today6:
        boundary = today6
    else:
        boundary = datetime.combine(today - timedelta(days=1), time(18, 0), tzinfo=zone.tz)
    return {
        "region_code": code,
        "tz": zone.key,
        "schedule": SCHEDULE,
        "slice_at": boundary.isoformat(),
        "label": boundary.strftime("%H:%M"),
    }


def chip_slices(now: datetime | None = None, region_codes: Iterable[str] | None = None) -> dict:
    """Структура chip_slices для корня snapshot_v2.json."""
    moment = now or datetime.now(timezone.utc)
    codes = sorted({str(c).strip().upper() for c in (region_codes if region_codes is not None else REGION_TIMEZONES)})
    return {
        "schedule": SCHEDULE,
        "generated_at": moment.astimezone(timezone.utc).isoformat(timespec="seconds"),
        "by_region": {code: astronomical_slice(moment, code) for code in codes},
    }


def attach_chip_entities(
    snapshot: dict,
    now: datetime | None = None,
    tz5_reports: dict | None = None,
    rhb_report: dict | None = None,
    rhb_background: dict | None = None,
    rhb_events: list | None = None,
) -> dict:
    """Добавить в снапшот сущности чипов: РХБ-слои, chip_slices, tz5_reports."""
    snapshot["rhb_report"] = rhb_report
    snapshot["rhb_background"] = rhb_background
    snapshot["rhb_events"] = list(rhb_events or [])
    snapshot["chip_slices"] = chip_slices(now)
    if tz5_reports is not None:
        snapshot["tz5_reports"] = tz5_reports
    return snapshot
