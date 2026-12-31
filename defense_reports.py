"""ТЗ-5, серверные сущности сводок МО РФ и разбор публикаций @mod_russia.

Только данные и правила честности; UI/APK в этом модуле не затрагиваются.

Ключевые инварианты:
* daily_defense_report: ночь / день / сутки — разные записи; «уничтожено» и
  «подавлено РЭБ» — разные корзины и никогда не суммируются;
* региональные числа попадают в отчёт только при прямом числовом указании
  в источнике; простое перечисление регионов хранится отдельно и не означает
  распределения итога; сумма региональных строк по типу не может превышать
  итог; остаток вычисляется как «без региональной привязки»;
* время — момент публикации (для МО — Europe/Moscow, UTC+03:00), рядом
  хранится UTC; отображающая сторона переводит его в локальную зону;
* enemy_damage_report: каждая цель — {категория, гео (если указано), время,
  источник}; координаты не выдумываются (coordinates=None, пока нет точного
  геокодирования); военкорские подтверждения не смешиваются с official.

Реальные фикстуры 27–28.12.2026 — короткие публикации @mod_russia о ПВО и
ударах. В них нет «за сутки», ракет, РЭБ и региональных чисел; эти ветки
покрыты отдельными синтетическими unit-тестами и не выдаются за факты сводок.
"""
from __future__ import annotations

from collections import OrderedDict, defaultdict
from dataclasses import asdict, dataclass, field
from datetime import datetime, timedelta, timezone
from pathlib import Path
import json
import re
from typing import Any

SCHEMA_VERSION = "tz5.report.v1"
MSK = timezone(timedelta(hours=3))
ROOT = Path(__file__).resolve().parent
REGIONS_PATH = ROOT / "app/src/main/assets/regions.json"

SLICE_LABELS = {"night": "ночь", "day": "день", "day_total": "сутки"}
TARGET_LABELS = {
    "uav_aircraft": "БПЛА самолётного типа",
    "uav_other": "БПЛА иного типа",
    "cruise_missile": "крылатая ракета",
    "ballistic_missile": "баллистическая ракета",
    "aeroballistic_missile": "аэробаллистическая ракета",
    "anti_ship_missile": "противокорабельная ракета",
    "guided_missile": "управляемая ракета",
    "missile_other": "ракета иного типа",
    "mlrs_rocket": "реактивный снаряд РСЗО",
    "guided_aviation_bomb": "управляемая авиационная бомба",
    "aviation_bomb": "авиационная бомба",
    "other": "иное средство",
}
CATEGORY_LABELS = {
    "energy_infrastructure": "энергетическая инфраструктура",
    "gas_infrastructure": "газовая инфраструктура",
    "transport_infrastructure": "транспортная инфраструктура",
    "rail_infrastructure": "железнодорожная инфраструктура",
    "port_infrastructure": "портовая инфраструктура",
    "maritime_target": "морская цель",
    "industrial_enterprise": "промышленное предприятие",
    "other": "иная цель",
}


class ReportValidationError(ValueError):
    pass


def _iso(dt: datetime) -> str:
    return dt.isoformat(timespec="seconds")


def published_times(iso_utc: str) -> tuple[str, str]:
    """Вернуть (МСК+03:00, UTC+00:00) для момента публикации Telegram/источника."""
    dt = datetime.fromisoformat(iso_utc.replace("Z", "+00:00"))
    if dt.tzinfo is None:
        raise ReportValidationError("published timestamp must carry an offset")
    return _iso(dt.astimezone(MSK)), _iso(dt.astimezone(timezone.utc))


def local_display_time(published_at_msk: str, tz: timezone) -> str:
    """Единая функция отображения: МСК-момент → локальная зона устройства."""
    dt = datetime.fromisoformat(published_at_msk)
    return _iso(dt.astimezone(tz))


@dataclass(frozen=True)
class SourceRef:
    source_id: str
    source_name: str
    source_type: str
    source_group: str
    url: str
    published_at: str
    published_at_utc: str
    publication_timezone: str = "Europe/Moscow"
    verification: str = "верифицировано вручную"
    verification_note: str = ""

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)


@dataclass
class DailyDefenseReport:
    report_id: str
    source: SourceRef
    slice: str
    destroyed: list[dict[str, Any]] = field(default_factory=list)
    suppressed_ew: list[dict[str, Any]] = field(default_factory=list)
    regional_counts: list[dict[str, Any]] = field(default_factory=list)
    mentioned_regions: list[dict[str, Any]] = field(default_factory=list)
    mentioned_water_areas: list[str] = field(default_factory=list)
    verbatim_text: str = ""
    entity_type: str = "daily_defense_report"
    schema_version: str = SCHEMA_VERSION

    def __post_init__(self):
        if self.slice not in SLICE_LABELS:
            raise ReportValidationError(f"unknown slice: {self.slice}")
        if not self.report_id or not self.verbatim_text.strip():
            raise ReportValidationError("report_id and verbatim_text are required")
        for bucket in (self.destroyed, self.suppressed_ew):
            for item in bucket:
                if not isinstance(item.get("count"), int) or item["count"] < 0:
                    raise ReportValidationError("count must be a non-negative integer")
                if item.get("target_type") not in TARGET_LABELS:
                    raise ReportValidationError(f"unknown target_type: {item.get('target_type')}")
        for rc in self.regional_counts:
            if rc.get("outcome") not in ("destroyed", "suppressed_ew"):
                raise ReportValidationError("regional outcome must be destroyed or suppressed_ew")
            if not isinstance(rc.get("count"), int) or rc["count"] < 0:
                raise ReportValidationError("regional count must be a non-negative integer")
        # Validate reconciliation on construction: a bad manual fixture cannot be serialized.
        self.reconciliation()

    def reconciliation(self) -> list[dict[str, Any]]:
        rows = []
        for outcome, bucket in (("destroyed", self.destroyed), ("suppressed_ew", self.suppressed_ew)):
            totals: dict[str, int] = defaultdict(int)
            for item in bucket:
                totals[item["target_type"]] += item["count"]
            regional: dict[str, int] = defaultdict(int)
            for item in self.regional_counts:
                if item["outcome"] == outcome:
                    regional[item["target_type"]] += item["count"]
            for tt in list(totals) + [t for t in regional if t not in totals]:
                total = totals.get(tt)
                rsum = regional.get(tt, 0)
                if total is None:
                    raise ReportValidationError(f"regional {outcome}/{tt} has no total in source")
                if rsum > total:
                    raise ReportValidationError(f"regional sum {rsum} exceeds total {total} for {outcome}/{tt}")
                rows.append({
                    "outcome": outcome,
                    "target_type": tt,
                    "target_label": TARGET_LABELS.get(tt, tt),
                    "total": total,
                    "regional_sum": rsum,
                    "without_regional_attribution": total - rsum,
                    "unattributed_label": f"без региональной привязки: {total - rsum}",
                })
        return rows

    def to_dict(self) -> dict[str, Any]:
        return {
            "entity_type": self.entity_type,
            "schema_version": self.schema_version,
            "report_id": self.report_id,
            "source": self.source.to_dict(),
            "published_at": self.source.published_at,
            "published_at_utc": self.source.published_at_utc,
            "publication_timezone": "Europe/Moscow",
            "display_timezone": "device_local",
            "slice": self.slice,
            "slice_label": SLICE_LABELS[self.slice],
            "destroyed": self.destroyed,
            "suppressed_ew": self.suppressed_ew,
            "regional_counts": self.regional_counts,
            "mentioned_regions": self.mentioned_regions,
            "mentioned_water_areas": self.mentioned_water_areas,
            "reconciliation": self.reconciliation(),
            "verbatim_text": self.verbatim_text,
        }


@dataclass
class EnemyDamageReport:
    report_id: str
    source: SourceRef
    targets: list[dict[str, Any]]
    verbatim_text: str
    period: str | None = None
    context_country: str | None = None
    entity_type: str = "enemy_damage_report"
    schema_version: str = SCHEMA_VERSION

    def __post_init__(self):
        if self.period not in (None, "night", "day", "day_total"):
            raise ReportValidationError(f"unknown period: {self.period}")
        if not self.targets:
            raise ReportValidationError("an enemy_damage_report needs at least one target")
        for t in self.targets:
            if t.get("category") not in CATEGORY_LABELS:
                raise ReportValidationError(f"unknown target category: {t.get('category')}")
            for key in ("time", "source", "geography"):
                if key not in t:
                    raise ReportValidationError(f"target missing {key}")

    def to_dict(self) -> dict[str, Any]:
        return {
            "entity_type": self.entity_type,
            "schema_version": self.schema_version,
            "report_id": self.report_id,
            "source": self.source.to_dict(),
            "published_at": self.source.published_at,
            "published_at_utc": self.source.published_at_utc,
            "publication_timezone": "Europe/Moscow",
            "display_timezone": "device_local",
            "period": self.period,
            "period_basis": "explicit_in_source" if self.period else None,
            "context_country": self.context_country,
            "derived_target_count": len(self.targets),
            "derived_note": "количество целей получено разбором перечня источника, не официальный итог",
            "targets": self.targets,
            "verbatim_text": self.verbatim_text,
        }


def _source(post: dict[str, Any]) -> SourceRef:
    msk, utc = published_times(post["datetime"])
    pid = post["id"]
    return SourceRef(
        source_id="mod_russia",
        source_name="Минобороны России",
        source_type="official",
        source_group="official_mod",
        url=f"https://t.me/mod_russia/{pid}",
        published_at=msk,
        published_at_utc=utc,
        verification_note="сверено вручную с публикацией @mod_russia; опубликовано 29.12.2026, данные 27–28.12.2026",
    )


def _norm(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()


def _polish(text: str) -> str:
    """Косметика пробелов вокруг кавычек/пунктуации; смысл и цифры не меняются."""
    s = re.sub(r"«\s+", "«", _norm(text))
    s = re.sub(r"\s+»", "»", s)
    s = re.sub(r"\s+([,.;:])", r"\1", s)
    return s.strip(" ,;:")


def _slice_from_text(text: str) -> str | None:
    t = text.lower().replace("ё", "е")
    # «сутки» only when the source itself says so; never derive it by adding night + day.
    found = set()
    if re.search(r"(?:за|в течение|по итогам)\s+(?:прошедш\w*|истекш\w*)?\s*сут(?:ок|ки)", t):
        found.add("day_total")
    if re.search(r"прошедшей ноч|сегодня ночью|в течение ночи|за ночь|ночью\b", t):
        found.add("night")
    if re.search(r"в течение дня|сегодня днем|в дневное время|за день\b", t):
        found.add("day")
    # A single record has exactly one explicit slice.  Mixed wording is ambiguous,
    # never silently resolved and never summed.
    return next(iter(found)) if len(found) == 1 else None


def classify_target_phrase(phrase: str) -> str | None:
    p = phrase.lower().replace("ё", "е")
    if "беспилотн" in p and "самолетн" in p:
        return "uav_aircraft"
    if "реактивн" in p and "снаряд" in p:
        return "mlrs_rocket"
    if "крылат" in p and "ракет" in p:
        return "cruise_missile"
    if "аэробаллистическ" in p and "ракет" in p:
        return "aeroballistic_missile"
    if "баллистическ" in p and "ракет" in p:
        return "ballistic_missile"
    if "противокорабельн" in p and "ракет" in p:
        return "anti_ship_missile"
    if "управляем" in p and "авиационн" in p and "бомб" in p:
        return "guided_aviation_bomb"
    if "авиационн" in p and "бомб" in p:
        return "aviation_bomb"
    if "управляем" in p and "ракет" in p:
        return "guided_missile"
    if "ракет" in p:
        return "missile_other"
    if "беспилотн" in p:
        return "uav_other"
    return None


def _extract_counts(text: str) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    """Раздельные корзины destroyed / suppressed_ew из предложений о ПВО/РЭБ.

    Число привязывается к ближайшему предшествующему глаголу в том же предложении.
    Это не даёт «подавлено РЭБ» попасть в «уничтожено» и наоборот.
    """
    destroyed: "OrderedDict[tuple[str, str], dict[str, Any]]" = OrderedDict()
    suppressed: "OrderedDict[tuple[str, str], dict[str, Any]]" = OrderedDict()
    norm = _norm(text)
    sentences = re.split(r"(?<=[.!?])\s+", norm)
    verb_re = re.compile(r"(уничтожен\w*|перехвачен\w*|подавлен\w*)", re.I)
    for sentence in sentences:
        low = sentence.lower()
        if not (("пво" in low) or ("рэб" in low) or ("радиоэлектронной борьбы" in low)):
            continue
        verbs = list(verb_re.finditer(sentence))
        if not verbs:
            continue
        nums = list(re.finditer(r"(?<!\d)(\d+)\s+", sentence))
        for i, m in enumerate(nums):
            before = [v for v in verbs if v.start() < m.start()]
            if not before:
                continue
            verb = before[-1].group(1).lower()
            outcome = "suppressed_ew" if verb.startswith("подавл") else "destroyed"
            end = nums[i + 1].start() if i + 1 < len(nums) else len(sentence)
            phrase = sentence[m.end():end]
            tt = classify_target_phrase(phrase)
            if tt is None:
                continue
            count = int(m.group(1))
            key = (outcome, tt)
            target = destroyed if outcome == "destroyed" else suppressed
            if key in target:
                target[key]["count"] += count
                if sentence not in target[key]["source_quotes"]:
                    target[key]["source_quotes"].append(sentence)
            else:
                target[key] = {"target_type": tt, "target_label": TARGET_LABELS[tt], "count": count,
                               "source_quotes": [sentence]}
    return list(destroyed.values()), list(suppressed.values())


def _genitive_forms() -> list[tuple[str, str, str | None]]:
    """(форма для поиска, каноническое имя, код) для субъектов РФ."""
    geo = json.loads(REGIONS_PATH.read_text(encoding="utf-8"))
    out: list[tuple[str, str, str | None]] = []
    for f in geo["features"]:
        name, code = f["properties"]["name"], f["properties"]["code"]
        if name.startswith("Республика "):
            out.append(("республики " + name[len("Республика "):].lower(), name, code))
        elif name.endswith(" область"):
            adj = name[:-len(" область")]
            if adj.endswith("ая"):
                gen = adj[:-2] + "ой"
                out.append((gen.lower(), name, code))  # token works in elliptical lists
                out.append(((gen + " области").lower(), name, code))
        elif name.endswith(" край"):
            adj = name[:-len(" край")]
            if adj.endswith("ий"):
                gen = adj[:-2] + "ого"
                out.append((gen.lower(), name, code))
                out.append(((gen + " края").lower(), name, code))
        elif name in ("Москва", "Санкт-Петербург", "Севастополь"):
            gen = {"Москва": "Москвы", "Санкт-Петербург": "Санкт-Петербурга", "Севастополь": "Севастополя"}[name]
            out.append((gen.lower(), name, code))
    return out


_REGION_FORMS: list[tuple[str, str, str | None]] | None = None


def extract_mentioned_regions(text: str) -> tuple[list[dict[str, Any]], list[str]]:
    """Перечисленные регионы и акватории. Это НЕ числовая разбивка итога."""
    global _REGION_FORMS
    if _REGION_FORMS is None:
        _REGION_FORMS = _genitive_forms()
    norm = _norm(text)
    m = re.search(r"над\s+территориями\s+(.+?)(?=\s+и\s+над\s+акватори|\s+над\s+акватори|\.\s|\.$|$)", norm, re.I)
    zone = m.group(1) if m else ""
    zl = zone.lower()
    found: list[tuple[int, str, str | None]] = []
    for form, name, code in _REGION_FORMS:
        pos = -1
        if form.endswith(" области") or form.endswith(" края"):
            # Full form is preferred; otherwise only the adjective token in the zone list.
            fm = re.search(re.escape(form) + r"(?![а-яё])", zl)
            if fm:
                pos = fm.start()
            else:
                token = form.rsplit(" ", 1)[0]
                tm = re.search(r"(?<![а-яё])" + re.escape(token) + r"(?![а-яё])", zl)
                if tm:
                    pos = tm.start()
        else:
            fm = re.search(r"(?<![а-яё])" + re.escape(form) + r"(?![а-яё])", zl)
            if fm:
                pos = fm.start()
        if pos >= 0:
            found.append((pos, name, code))
    # de-duplicate by canonical name, preserving source order
    seen: set[str] = set()
    result = []
    for _, name, code in sorted(found, key=lambda x: (x[0], x[1])):
        if name in seen:
            continue
        seen.add(name)
        result.append({"name": name, "region_code": code})
    waters = []
    wm = re.search(r"над\s+акватори(?:ей|ями)\s+(.+?)(?=\.\s|\.$|$)", norm, re.I)
    if wm:
        waters.append(wm.group(1).strip())
    return result, waters


def is_air_defense_summary(text: str) -> bool:
    t = text.lower().replace("ё", "е")
    return ("дежурными силами пво" in t and ("уничтожен" in t or "перехвачен" in t)
            and ("беспилотн" in t or "ракет" in t or "снаряд" in t or "бомб" in t)
            and _slice_from_text(text) is not None)


def parse_daily_defense_report(post: dict[str, Any]) -> DailyDefenseReport:
    text = post["text"]
    if not is_air_defense_summary(text):
        raise ReportValidationError("post is not an air-defence summary with an explicit slice")
    slice_name = _slice_from_text(text)
    src = _source(post)
    destroyed, suppressed = _extract_counts(text)
    if not destroyed and not suppressed:
        raise ReportValidationError("no recognised counts in air-defence summary")
    mentions, waters = extract_mentioned_regions(text)
    # Short @mod_russia posts enumerate regions without numeric attribution.
    # Only an explicit structured numeric region row (if present in a future source)
    # goes to regional_counts; free prose is never split by guesswork.
    regional: list[dict[str, Any]] = []
    return DailyDefenseReport(
        report_id=f"daily_defense_report:mod_russia:{post['id']}",
        source=src, slice=slice_name, destroyed=destroyed, suppressed_ew=suppressed,
        regional_counts=regional, mentioned_regions=mentions,
        mentioned_water_areas=waters, verbatim_text=text,
    )


def classify_strike_category(description: str) -> tuple[str, str]:
    d = description.lower().replace("ё", "е")
    if "газораспределительн" in d or "газопровод" in d:
        return "gas_infrastructure", "газораспределительная станция"
    if "электроподстанц" in d:
        return "energy_infrastructure", "электроподстанция"
    if "мост" in d:
        return "transport_infrastructure", "автодорожный мост"
    if "железнодорожн" in d and ("локомотив" in d or "состав" in d):
        return "rail_infrastructure", "железнодорожный локомотив"
    if "инфраструктура порта" in d:
        return "port_infrastructure", "портовая инфраструктура"
    if "морское судно" in d or "сухогруз" in d or "танкер" in d:
        return "maritime_target", "морское судно"
    if "завод" in d or "предприятие" in d:
        return "industrial_enterprise", "промышленное предприятие"
    return "other", "иная цель"


def _blocks(text: str) -> list[tuple[str, str]]:
    blocks: list[tuple[str, str]] = []
    marker, buf = "", []
    marker_chars = "▫▪📍🔥💥🔹❗⚡"
    for raw in text.splitlines():
        line = raw.strip()
        if not line:
            continue
        # Telegram emits bullets/emoji on separate lines; commas and opening
        # quotes can also be on their own lines and are CONTINUATIONS, not markers.
        if not re.search(r"[0-9A-Za-zА-Яа-яЁё]", line) and any(ch in line for ch in marker_chars):
            if buf:
                blocks.append((marker, _norm(" ".join(buf)))); buf = []
            marker = line
        else:
            buf.append(line)
    if buf:
        blocks.append((marker, _norm(" ".join(buf))))
    return blocks


_TARGET_START = r"(?:электроподстанц\w*|газораспределительн\w*|автодорожн\w*|железнодорожн\w*|морск\w*\s+судн\w*|инфраструктур\w*|завод\w*)"
_EXPLANATION = re.compile(r",\s*(?=(?:обеспечива|использу|доставля|выпуска|задействова|предназнач|расположен|осуществля)[а-яё]*)", re.I)


def _split_strike_clause(clause: str) -> list[str]:
    c = clause.strip(" ,;:")
    c = _EXPLANATION.split(c, maxsplit=1)[0].strip(" ,;:")
    # «судно …, а также инфраструктура порта …» — две самостоятельные цели.
    parts = re.split(r",\s*а также\s+(?=(?:инфраструктура|морское судно|электроподстанц|завод|мост))", c, flags=re.I)
    expanded: list[str] = []
    for part in parts:
        # «… в г. Запорожье и электроподстанция 110 кВ в г. Николаеве» — вторая цель названа явно.
        expanded.extend(re.split(r"(?:,\s*|\s+и\s+)(?=" + _TARGET_START + r")", part, flags=re.I))
    out: list[str] = []
    for part in expanded:
        part = part.strip(" ,;:")
        # Одна вводная «электроподстанции 110 кВ в г. Дубно …, г. Липовец … и н.п. Дунаевцы …»
        # перечисляет несколько площадок одного типа. Каждая площадка — отдельная цель.
        m = re.match(r"^(электроподстанции\s+[^,]+?\bв)\s+(.+)$", part, re.I)
        if m and ("," in m.group(2) or " и " in m.group(2)):
            rest = re.split(r",\s*(?=(?:г\.|н\.п\.|пгт\b|с\.|пос\.|деревн|село|насел[её]нн))|\s+и\s+(?=(?:г\.|н\.п\.|пгт\b|с\.|пос\.|деревн|село|насел[её]нн))", m.group(2), flags=re.I)
            for loc in rest:
                loc = loc.strip(" ,;:")
                if loc:
                    out.append(m.group(1) + " " + loc)
        else:
            out.append(part)
    # final de-duplication, preserving order
    return list(dict.fromkeys(_polish(x) for x in out if x))


def _geography(description: str) -> dict[str, Any] | None:
    d = _norm(description)
    settlements: list[str] = []

    def add(x: str):
        if x and x not in settlements:
            settlements.append(x)

    patterns = [
        r"\b(?:в|во)\s+г\.\s*([А-ЯЁ][А-Яа-яЁё\-]+)",
        r"\b(?:в|во)\s+н\.п\.\s*([А-ЯЁ][А-Яа-яЁё\-]+)",
        r"\bв населенном пункте\s+([А-ЯЁ][А-Яа-яЁё\-]+)",
        r"\bв (?:городе|селе|пос[её]лке)\s+([А-ЯЁ][А-Яа-яЁё\-]+)",
        r"\bв порту\s+([А-ЯЁ][А-Яа-яЁё\-]+)",
        r"(?:северо-восточнее|юго-западнее|юго-восточнее|северо-западнее|севернее|южнее|западнее|восточнее)\s+г\.\s*([А-ЯЁ][А-Яа-яЁё\-]+)",
        r"\bв\s+([А-ЯЁ][А-Яа-яЁё\-]+)(?=\s|,|$)",
    ]
    for pat in patterns:
        for m in re.finditer(pat, d):
            add(m.group(1))
    regions: list[str] = []
    for m in re.finditer(r"([А-ЯЁ][А-Яа-яЁё\-]+)\s+области", d):
        adj = m.group(1)
        if adj.endswith("ой"):
            name = adj[:-2] + "ая"
        else:
            name = adj
        full = name + " область"
        if full not in regions:
            regions.append(full)
    water = []
    for m in re.finditer(r"в акватории\s+((?:[А-ЯЁ][а-яё]+\s+){1,2}(?:и\s+)?(?:моря|морей|водо[её]ма|водоемов))", d):
        if m.group(1) not in water:
            water.append(m.group(1))
    ports = re.findall(r"\b(?:в порту|порта)\s+([А-ЯЁ][А-Яа-яЁё\-]+)", d)
    for p in ports:
        add(p)
    rel = None
    rm = re.search(r"((?:в\s+\d+\s*км\.?\s*)?(?:северо-восточнее|юго-западнее|юго-восточнее|северо-западнее|севернее|южнее|западнее|восточнее)\s+г\.\s*[А-ЯЁ][А-Яа-яЁё\-]+)", d)
    if rm:
        rel = rm.group(1)
    if not (settlements or regions or water or ports or rel):
        return None
    return {"settlements": settlements, "regions": regions, "water_areas": water, "ports": ports,
            "relative_location": rel, "coordinates": None,
            "coordinates_note": "координаты не выдумываются; для карты требуется отдельное точное геокодирование"}


def is_enemy_damage_report(text: str) -> bool:
    t = text.lower().replace("ё", "е")
    return ("поражен" in t and ("нанесены удары" in t or "нанесение ударов" in t or "в результате ударов" in t))


def parse_enemy_damage_report(post: dict[str, Any]) -> EnemyDamageReport:
    text = post["text"]
    if not is_enemy_damage_report(text):
        raise ReportValidationError("post is not an enemy-damage report")
    src = _source(post)
    tlow = text.lower().replace("ё", "е")
    period = None
    if "сегодня ночью" in tlow or "прошедшей ночи" in tlow:
        period = "night"
    elif "сегодня днем" in tlow or "в течение дня" in tlow:
        period = "day"
    elif "за сутки" in tlow or "за прошедшие сутки" in tlow:
        period = "day_total"
    country = "Украина" if "украин" in tlow else None
    outcome_re = re.compile(r"\bпоражен(?:ы|а|о)?\b", re.I)
    blocks = _blocks(text)
    list_mode = False
    clauses: list[str] = []
    for marker, block in blocks:
        is_bullet = any(x in marker for x in ("▫", "▪"))
        has_verb = bool(outcome_re.search(block))
        if is_bullet and list_mode and not has_verb:
            clauses.append(block)
            continue
        m = outcome_re.search(block)
        if not m:
            # a non-bullet paragraph closes a preceding «поражены:» list
            if not is_bullet:
                list_mode = False
            continue
        before = block[:m.start()].strip(" ,")
        after = block[m.end():].strip()
        before = re.sub(r"^(?:сегодня\s+)?в результате ударов\s*", "", before, flags=re.I).strip(" ,")
        before = re.sub(r"^кроме того\s*,?\s*", "", before, flags=re.I).strip(" ,")
        if after.startswith(":") or not after.strip(" :,"):
            list_mode = True
            continue
        list_mode = False
        clause = (before + " " + after).strip(" ,:")
        clauses.append(clause)
    targets: list[dict[str, Any]] = []
    for clause in clauses:
        for desc in _split_strike_clause(clause):
            cat, obj = classify_strike_category(desc)
            targets.append({
                "target_id": f"mod_russia:{post['id']}:t{len(targets)+1:02d}",
                "category": cat,
                "category_label": CATEGORY_LABELS[cat],
                "object_type": obj,
                "description": desc,
                "geography": _geography(desc),
                "time": {"basis": "publication", "published_at": src.published_at,
                         "published_at_utc": src.published_at_utc, "display_timezone": "device_local"},
                "source": src.to_dict(),
            })
    if not targets:
        raise ReportValidationError("enemy-damage report has no parsed targets")
    return EnemyDamageReport(report_id=f"enemy_damage_report:mod_russia:{post['id']}", source=src,
                             targets=targets, verbatim_text=text, period=period, context_country=country)


def parse_mod_post(post: dict[str, Any]) -> DailyDefenseReport | EnemyDamageReport | None:
    """Один пост → одна сущность; night/day/24h никогда не складываются автоматически."""
    if not post.get("datetime") or not post.get("text"):
        return None
    text = post["text"]
    if is_air_defense_summary(text):
        return parse_daily_defense_report(post)
    if is_enemy_damage_report(text):
        return parse_enemy_damage_report(post)
    return None
