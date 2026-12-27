"""Аудит APK v0.10.39 code69: R8/mapping, секреты, новые ассеты/классы, сравнение размера."""
from pathlib import Path
import hashlib
import json
import re
import subprocess
import sys
import zipfile

sys.stdout.reconfigure(encoding="utf-8")
ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / "dist/karta-opasnosti_v0.10.39_2026-12-27.apk"
PREV = ROOT / "dist/karta-opasnosti_v0.10.38_2026-12-27.apk"
REPORT = ROOT / ".tooling/v01039-audit.json"
GIT = ROOT / ".tooling/mingit/cmd/git.exe"


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest().upper()


def mutf8(text: str) -> bytes:
    """DEX string_data: modified UTF-8 (BMP characters 1/2/3 байта)."""
    out = bytearray()
    raw = text.encode("utf-16-be")
    for unit in [int.from_bytes(raw[i:i+2], "big") for i in range(0, len(raw), 2)]:
        if 0 < unit <= 0x7F:
            out.append(unit)
        elif unit <= 0x7FF:
            out += bytes([0xC0 | (unit >> 6), 0x80 | (unit & 0x3F)])
        else:
            out += bytes([0xE0 | (unit >> 12), 0x80 | ((unit >> 6) & 0x3F), 0x80 | (unit & 0x3F)])
    return bytes(out)


apk_bytes = APK.read_bytes()
result = {"apk": str(APK), "bytes": len(apk_bytes), "sha256": sha(apk_bytes)}

pats = [
    rb"gh[pousr]_[A-Za-z0-9]{20,}", rb"github_pat_[A-Za-z0-9_]{20,}",
    rb"AIza[0-9A-Za-z_-]{30,}", rb"AKIA[0-9A-Z]{16}",
    rb"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----",
    rb"Bearer\s+[A-Za-z0-9._~+/-]{12,}=*", rb"sk-[A-Za-z0-9]{20,}",
]
result["secret_hits_apk"] = sum(len(re.findall(p, apk_bytes)) for p in pats)

tracked = subprocess.run([str(GIT), "ls-files"], cwd=ROOT, capture_output=True).stdout.decode("utf-8", "replace").splitlines()
source_hits = 0
bad_files = []
for rel in tracked:
    p = ROOT / rel
    try:
        b = p.read_bytes()
    except OSError:
        continue
    n = sum(len(re.findall(pat, b)) for pat in pats)
    if n:
        source_hits += n
        bad_files.append((rel, n))
result["tracked_files"] = len(tracked)
result["secret_hits_tracked_source"] = source_hits
result["secret_files_source"] = bad_files[:20]

mapping = ROOT / "app/build/outputs/mapping/release/mapping.txt"
mapping_text = mapping.read_text(encoding="utf-8", errors="replace")
rows = []
for line in mapping_text.splitlines():
    m = re.match(r"^(\S+) -> (\S+):$", line)
    if m:
        rows.append(m.groups())
renamed = [a for a, b in rows if a != b]
names = [a for a, _ in rows]
result["r8"] = {
    "classes_total": len(rows),
    "renamed": len(renamed),
    "kept": len(rows) - len(renamed),
    "mapping_bytes": mapping.stat().st_size,
    "early_classes_in_mapping": sum(1 for a in names if "Early" in a),
    "has_federal_roads": any("FederalRoads" in a for a in names),
    "has_route_threat_policy": any("RouteThreatPolicy" in a for a in names),
    "has_route_picker": any("RoutePickerDialog" in a for a in names),
    "has_corroboration": any("Corroboration" in a for a in names),
    "has_route_speech_helper": "routeThreatSpeechText" in mapping_text,
    "has_city_directory": any("CityDirectory" in a for a in names),
    "has_city_search": any("CitySearch" in a for a in names),
    "has_statistics_export": any("StatisticsExport" in a for a in names),
    "has_city_card": any("CityCard" in a for a in names),
    "has_route_city_binding": "RouteCityBindingKt" in mapping_text,
    "has_city_boundaries": any("CityBoundaries" in a for a in names),
    "has_rivers": any("Rivers" in a for a in names) or "RiversAssetLoader" in mapping_text,
    "has_utm": "wgs84ToUtm" in mapping_text,
    "has_river_card": "RiverCard" in mapping_text,
    "has_region_centers": "RegionCenters" in mapping_text,
    "has_scrollable_sheet": "ScrollableSheet" in mapping_text,
}

with zipfile.ZipFile(APK) as z:
    names_in_zip = set(z.namelist())
    info = z.getinfo("assets/federal_roads.json")
    road = z.read("assets/federal_roads.json")
    result["roads_asset"] = {
        "present": True,
        "raw_bytes": info.file_size,
        "compressed_bytes": info.compress_size,
        "sha256": sha(road),
    }
    result["has_early_sources_asset"] = "assets/early_sources.json" in names_in_zip
    city_info = z.getinfo("assets/cities_russia.json")
    city_raw = z.read("assets/cities_russia.json")
    city_data = json.loads(city_raw.decode("utf-8"))
    result["cities_asset"] = {
        "present": True,
        "raw_bytes": city_info.file_size,
        "compressed_bytes": city_info.compress_size,
        "sha256": sha(city_raw),
        "count": len(city_data["cities"]),
        "tiers": {str(t): sum(1 for c in city_data["cities"] if c.get("t", 5) == t) for t in range(1, 6)},
        "major": sum(1 for c in city_data["cities"] if c.get("m")),
        "population_present": sum(1 for c in city_data["cities"] if c.get("p")),
        "types": {str(k): sum(1 for c in city_data["cities"] if c.get("k", 3) == k) for k in (1, 2, 3)},
        "elevation_present": sum(1 for c in city_data["cities"] if "elev" in c),
    }
    result["has_manifest"] = "AndroidManifest.xml" in names_in_zip
    for asset_name in ("city_boundaries.json", "russia-ukraine-border.json", "rivers_russia.json", "region_centers.json"):
        info = z.getinfo("assets/" + asset_name)
        raw_asset = z.read("assets/" + asset_name)
        result[asset_name] = {
            "raw_bytes": info.file_size, "compressed_bytes": info.compress_size,
            "sha256": sha(raw_asset),
        }
        if asset_name == "city_boundaries.json":
            cb = json.loads(raw_asset.decode("utf-8"))
            result[asset_name]["polygons"] = len(cb["polygons"])
            result[asset_name]["actual"] = cb.get("actual_polygons")
            result[asset_name]["conditional"] = cb.get("conditional_polygons")
        elif asset_name == "rivers_russia.json":
            rd = json.loads(raw_asset.decode("utf-8"))
            result[asset_name]["rivers"] = len(rd["rivers"])
            result[asset_name]["major"] = sum(1 for r in rd["rivers"] if r.get("c") == 1)
        elif asset_name == "region_centers.json":
            rc = json.loads(raw_asset.decode("utf-8"))
            result[asset_name]["centers"] = len(rc["centers"])
        else:
            result[asset_name]["segments"] = len(json.loads(raw_asset.decode("utf-8"))["segments"])
    road_data = json.loads(z.read("assets/federal_roads.json").decode("utf-8"))
    result["roads_asset"]["routes"] = len(road_data["routes"])
    result["roads_asset"]["city_bindings"] = sum(len(r.get("cities", [])) for r in road_data["routes"])
    dex_blob = b"".join(z.read(n) for n in names_in_zip if n.endswith(".dex"))
    result["dex_strings"] = {
        "roads_attribution": mutf8("Данные дорожной сети © участники OpenStreetMap (лицензия ODbL)") in dex_blob,
        "route_speech": mutf8("Угроза на выбранной трассе ") in dex_blob,
        "selected_route_chip": mutf8("ТРАССА: ") in dex_blob,
        "official_badge": mutf8("ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО") in dex_blob,
        "weak_badge": mutf8("ЧАСТИЧНО ПОДТВЕРЖДЕНО") in dex_blob,
        "confirmed_chip": mutf8("ПОДТВЕРЖДЁННЫХ: ") in dex_blob,
        "clear_feed_dialog": mutf8("Очистить ленту событий?") in dex_blob,
        "monitoring_disabled": mutf8("Фоновый режим выключен в настройках приложения") in dex_blob,
        "monitoring_suspended": mutf8("Фоновый сервис приостановлен системой") in dex_blob,
        "monitoring_working": mutf8("Работает") in dex_blob,
        "settlement_attribution": mutf8("Справочник населённых пунктов © участники OpenStreetMap (лицензия ODbL)") in dex_blob,
        "distance_tab": mutf8("Удалённость") in dex_blob,
        "ukraine_caption": mutf8("Расстояния считаются от границы с Украиной") in dex_blob,
        "export_button": mutf8("ВЫГРУЗИТЬ СТАТИСТИКУ") in dex_blob,
        "export_csv_comment": mutf8("# Расстояния считаются от границы с Украиной") in dex_blob,
        "export_distance_header": mutf8("Расстояние до границы с Украиной, км") in dex_blob,
        "city_search_chip": mutf8("ПОИСК ГОРОДА") in dex_blob,
        "city_search_region_fallback": mutf8("Регион не определён") in dex_blob,
        "city_search_not_found": mutf8("Ничего не найдено") in dex_blob,
        "city_card_close": mutf8("Закрыть карточку") in dex_blob,
        "city_card_border": mutf8("До границы с Украиной") in dex_blob,
        "city_card_events": mutf8("События: ") in dex_blob,
        "city_card_area": mutf8("Площадь") in dex_blob,
        "city_card_routes": mutf8("Трассы") in dex_blob,
        "feed_city_focus": mutf8("ГОРОД: ") in dex_blob,
        "route_tts_city": mutf8("Угроза на выбранной трассе ") in dex_blob,
        "utm_row": mutf8("Плоские координаты (UTM)") in dex_blob,
        "elevation_row": mutf8("Высота") in dex_blob,
        "river_card_row": mutf8("Река") in dex_blob,
        "conditional_boundary_note": mutf8("Граница условная (в OSM не нанесена)") in dex_blob,
        "river_card_close": mutf8("Закрыть карточку реки") in dex_blob,
        "river_card_cities": mutf8("Города на реке") in dex_blob,
        "river_card_speed": mutf8("Скорость течения") in dex_blob,
        "river_card_navigable": mutf8("Судоходная") in dex_blob,
        "d17_type_cuts": mutf8("РАЗРЕЗЫ ПО ТИПАМ И РЕГИОНАМ (24/48 ч)") in dex_blob,
        "d17_route_regions": mutf8("По регионам") in dex_blob,
        "d17_selected_subtitle": mutf8("Выбранные регионы: ") in dex_blob,
        "d17_old_journal": mutf8("Нет данных о удалённости в старом журнале") in dex_blob,
    }
    # Полный листинг ключевых сжатых размеров для объяснения дельты.
    cur = {i.filename: (i.file_size, i.compress_size) for i in z.infolist()}

with zipfile.ZipFile(PREV) as z:
    prev = {i.filename: (i.file_size, i.compress_size) for i in z.infolist()}
    prev_apk_size = PREV.stat().st_size

keys = ["classes.dex", "resources.arsc", "AndroidManifest.xml", "assets/federal_roads.json",
        "assets/cities_russia.json", "assets/city_boundaries.json", "assets/russia-ukraine-border.json",
        "assets/rivers_russia.json",
        "assets/region_centers.json",
        "assets/rf-border-line.json", "assets/regions.json", "assets/cities-hot-points.json",
        "assets/early_sources.json"]
delta = {}
for key in keys:
    a = prev.get(key, (0, 0))
    b = cur.get(key, (0, 0))
    delta[key] = {"prev": a, "cur": b, "raw_delta": b[0] - a[0], "compressed_delta": b[1] - a[1]}
result["delta"] = {
    "prev_apk_bytes": prev_apk_size,
    "cur_apk_bytes": len(apk_bytes),
    "delta_bytes": len(apk_bytes) - prev_apk_size,
    "delta_percent": round((len(apk_bytes) - prev_apk_size) / prev_apk_size * 100, 2),
    "entries": delta,
}

REPORT.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(result, ensure_ascii=False, indent=2))
