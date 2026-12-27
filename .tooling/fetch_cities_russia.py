"""Д-12: собрать полный слой НП РФ (place=city/town) из OSM Overpass → cities_russia.json.

Запуск: python .tooling/fetch_cities_russia.py [--fetch]
Сырой ответ сохраняется в .tooling/cities_russia_overpass.json (в APK не входит).
Лицензия данных: OpenStreetMap ODbL.
"""
from __future__ import annotations
import argparse
import json
import re
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RAW = ROOT / ".tooling/cities_russia_overpass.json"
ASSET = ROOT / "app/src/main/assets/cities_russia.json"
ELEVATIONS = ROOT / ".tooling/cities_elevations_map.json"
QUERY = (
    '[out:json][timeout:240];'
    'area["ISO3166-1"="RU"][admin_level=2]->.a;'
    '(node["place"~"^(city|town)$"](area.a););out body;'
)
ENDPOINTS = [
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
]

# 85 субъектов РФ + территории в составе РФ (столицы/центры).
REGIONAL_CENTERS = {
    "Москва", "Санкт-Петербург", "Севастополь", "Симферополь", "Белгород",
    "Брянск", "Владимир", "Воронеж", "Иваново", "Калуга", "Кострома", "Курск",
    "Липецк", "Орёл", "Рязань", "Смоленск", "Тамбов", "Тверь", "Тула", "Ярославль",
    "Петрозаводск", "Сыктывкар", "Архангельск", "Вологда", "Калининград",
    "Мурманск", "Великий Новгород", "Псков", "Ростов-на-Дону", "Краснодар",
    "Волгоград", "Астрахань", "Элиста", "Майкоп", "Ставрополь", "Черкесск",
    "Нальчик", "Владикавказ", "Магас", "Грозный", "Махачкала", "Нижний Новгород",
    "Киров", "Саранск", "Йошкар-Ола", "Чебоксары", "Пенза", "Саратов", "Самара",
    "Ульяновск", "Оренбург", "Уфа", "Ижевск", "Пермь", "Екатеринбург", "Курган",
    "Тюмень", "Ханты-Мансийск", "Салехард", "Челябинск", "Омск", "Новосибирск",
    "Томск", "Кемерово", "Барнаул", "Красноярск", "Абакан", "Кызыл", "Иркутск",
    "Улан-Удэ", "Чита", "Якутск", "Хабаровск", "Биробиджан", "Анадырь", "Магадан",
    "Южно-Сахалинск", "Петропавловск-Камчатский", "Владивосток", "Благовещенск",
    "Горно-Алтайск", "Луганск", "Донецк", "Херсон", "Запорожье",
}
MILLION_CITIES = {
    "Москва", "Санкт-Петербург", "Новосибирск", "Екатеринбург", "Казань",
    "Нижний Новгород", "Челябинск", "Красноярск", "Самара", "Уфа",
    "Ростов-на-Дону", "Омск", "Краснодар", "Воронеж", "Пермь", "Волгоград",
}
FEDERAL_DISTRICT_CENTERS = {
    "Москва", "Санкт-Петербург", "Ростов-на-Дону", "Пятигорск", "Нижний Новгород",
    "Екатеринбург", "Новосибирск", "Владивосток",
}
HERO_CITIES = {
    "Москва", "Санкт-Петербург", "Волгоград", "Керчь", "Севастополь",
    "Смоленск", "Мурманск", "Тула", "Новороссийск",
}

TIER1_MIN_LOG_ZOOM = 1.0
TIER2_MIN_LOG_ZOOM = 1.5
TIER3_MIN_LOG_ZOOM = 2.5
TIER4_MIN_LOG_ZOOM = 3.5
TIER5_MIN_LOG_ZOOM = 4.5


def _population(tags: dict) -> int | None:
    raw = str(tags.get("population", "")).replace(" ", "").replace(",", "")
    return int(raw) if raw.isdigit() else None


def _is_city(tags: dict) -> bool:
    status = (tags.get("official_status") or "").lower()
    return tags.get("place") == "city" or status == "ru:город"


def settlement_kind(tags: dict) -> int:
    """1 — город, 2 — ПГТ/рабочий/городской посёлок, 3 — прочий НП."""
    status = (tags.get("official_status") or "").lower()
    if "посёлок городского типа" in status or "рабочий посёлок" in status or "городской посёлок" in status:
        return 2
    if _is_city(tags):
        return 1
    return 3


def settlement_tier(tags: dict) -> int:
    """Д-12 clarification: population первичен для городов; ПГТ/не-города — tier 5.

    Fallback без population — по статусу: федеральные центры/миллионники > областные
    центры > прочие города > ПГТ.
    """
    name = (tags.get("name") or "").strip()
    pop = _population(tags)
    is_city = _is_city(tags)
    if name in FEDERAL_DISTRICT_CENTERS or name in MILLION_CITIES or (pop is not None and pop >= 1_000_000):
        return 1
    if name in REGIONAL_CENTERS or (pop is not None and pop >= 500_000):
        return 2
    if not is_city:
        return 5
    if pop is not None and pop >= 100_000:
        return 3
    if pop is not None:
        return 4
    # population отсутствует: федеральные центры/миллионники и областные уже обработаны выше.
    return 4 if is_city else 5


def fetch_raw() -> None:
    for endpoint in ENDPOINTS:
        try:
            print("TRY", endpoint, flush=True)
            request = urllib.request.Request(
                endpoint,
                data=urllib.parse.urlencode({"data": QUERY}).encode(),
                headers={"User-Agent": "dsh-cities-russia/1.0 (ODbL data build)", "Accept": "application/json"},
            )
            started = time.time()
            raw = urllib.request.urlopen(request, timeout=260).read()
            RAW.write_bytes(raw)
            print("OK", len(raw), "sec", round(time.time() - started, 1))
            return
        except Exception as error:  # noqa: BLE001 - перебираем mirrors
            print("ERR", type(error).__name__, error, flush=True)
    raise SystemExit("Overpass недоступен; нужен запасной источник (ФИАС/ГАР)")


def existing_major_names() -> set[str]:
    path = ROOT / "ui/src/main/java/ru/kartaopasnosti/ui/map/CityLabelZoom.kt"
    text = path.read_text(encoding="utf-8")
    start = text.index("val CITY_LABEL_MAJOR_NAMES")
    end = text.index("\n)", start)
    return set(re.findall(r'"([^"]+)"', text[start:end]))


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--fetch", action="store_true")
    args = parser.parse_args()
    if args.fetch or not RAW.exists():
        fetch_raw()
    data = json.loads(RAW.read_text(encoding="utf-8"))
    major = REGIONAL_CENTERS | MILLION_CITIES | FEDERAL_DISTRICT_CENTERS | HERO_CITIES | existing_major_names()
    seen: set[tuple[str, float, float]] = set()
    elevations = json.loads(ELEVATIONS.read_text(encoding="utf-8")) if ELEVATIONS.exists() else {}
    rows = []
    for element in data.get("elements", []):
        tags = element.get("tags") or {}
        if tags.get("place") not in ("city", "town"):
            continue
        name = (tags.get("name") or "").strip()
        lat, lon = element.get("lat"), element.get("lon")
        if not name or not isinstance(lat, (int, float)) or not isinstance(lon, (int, float)):
            continue
        lat, lon = round(lat, 4), round(lon, 4)
        key = (name.lower(), lat, lon)
        if key in seen:
            continue
        seen.add(key)
        tier = settlement_tier(tags)
        # tier 5 — значение по умолчанию для компактности ассета (parser: t по умолчанию 5).
        item = {"n": name, "lat": lat, "lon": lon}
        if tier != 5:
            item["t"] = tier
        if name in major:
            item["m"] = 1
        pop = _population(tags)
        if pop is not None and pop > 0:
            item["p"] = pop
        kind = settlement_kind(tags)
        if kind != 3:
            item["k"] = kind
        elev = elevations.get(f"{name}|{lat}|{lon}")
        if isinstance(elev, (int, float)):
            item["elev"] = int(round(elev))
        rows.append(item)
    rows.sort(key=lambda row: (row["n"].lower(), row["lat"], row["lon"]))
    payload = {
        "source": "OpenStreetMap Overpass API: place=city/town, ISO3166-1=RU",
        "license": "ODbL",
        "osm_base": (data.get("osm3s") or {}).get("timestamp_osm_base"),
        "cities": rows,
    }
    encoded = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8") + b"\n"
    ASSET.write_bytes(encoded)
    print("asset", ASSET, len(encoded), "bytes; cities", len(rows), "major", sum(1 for r in rows if r.get("m")),
          "tiers", {tier: sum(1 for r in rows if r.get("t", 5) == tier) for tier in range(1, 6)})
    print("major names", len(major), "in_directory", sum(1 for r in rows if r.get("m")))


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
