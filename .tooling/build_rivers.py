"""Д-18: Natural Earth 10m Rivers + Lake Centerlines (public domain) → реки РФ для APK."""
from __future__ import annotations
import json, math, sys, time
from pathlib import Path
from shapely.geometry import shape, LineString, MultiLineString, GeometryCollection
from shapely.ops import unary_union
from shapely.prepared import prep

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / ".tooling/ne_10m_rivers_lake_centerlines.geojson"
OUT = ROOT / "app/src/main/assets/rivers_russia.json"
RUSSIA = ROOT / "app/src/main/assets/rf-border-line.json"

RU = {
    "volga": "Волга", "ob": "Обь", "yenisey": "Енисей", "lena": "Лена", "amur": "Амур",
    "don": "Дон", "oka": "Ока", "kama": "Кама", "irtysh": "Иртыш", "angara": "Ангара",
    "dnieper": "Днепр", "northern dvina": "Северная Двина", "pechora": "Печора",
    "ural": "Урал", "kolyma": "Колыма", "indigirka": "Индигирка", "yana": "Яна",
    "khatanga": "Хатанга", "neva": "Нева", "kuban": "Кубань", "terek": "Терек",
    "mezen": "Мезень", "onega": "Онега", "volkhov": "Волхов", "sukhona": "Сухона",
    "vyatka": "Вятка", "belaya": "Белая", "chulym": "Чулым", "tobol": "Тобол",
    "ishim": "Ишим", "onon": "Онон", "shilka": "Шилка", "argun": "Аргунь",
    "zeya": "Зея", "bureya": "Бурея", "ussuri": "Уссури", "taz": "Таз",
    "alazeya": "Алазея", "anadyr": "Анадырь", "vilyuy": "Вилюй", "aldean": "Алдан",
    "selenga": "Селенга", "vitim": "Витим", "podkamennaya tunguska": "Подкаменная Тунгуска",
    "nizhnyaya tunguska": "Нижняя Тунгуска", "mologa": "Молога", "sura": "Сура",
    "moksha": "Мокша", "tsna": "Цна", "donets": "Северский Донец", "kuma": "Кума",
    "manych": "Маныч", "kalaus": "Калаус", "sal": "Сал", "hopor": "Хопёр", "khoper": "Хопёр",
    "medveditsa": "Медведица", "voronezh": "Воронеж", "tsaritsa": "Царица",
    "moskva": "Москва", "moskva river": "Москва", "moscow": "Москва",
}
MAJOR = {"volga", "ob", "yenisey", "lena", "amur", "don", "oka", "kama", "irtysh", "angara",
         "dnieper", "northern dvina", "pechora", "ural", "kolyma", "neva", "kuban", "terek",
         "mezen", "onega", "volkhov", "vilyuy", "aldean", "selenga", "vitim", "ishim", "tobol"}


def parts(geom):
    if geom.is_empty:
        return []
    if geom.geom_type == "LineString":
        return [geom]
    if geom.geom_type in ("MultiLineString", "GeometryCollection"):
        return [p for g in getattr(geom, "geoms", []) for p in parts(g)]
    return []


def main():
    data = json.loads(SRC.read_text(encoding="utf-8"))
    russia = shape(json.loads(RUSSIA.read_text(encoding="utf-8"))["geometry"])
    prepared = prep(russia)
    groups = {}
    started = time.time()
    for feature in data["features"]:
        props = feature.get("properties") or {}
        geom = shape(feature["geometry"])
        if not prepared.intersects(geom):
            continue
        clipped = geom.intersection(russia)
        key_name = (props.get("name_en") or props.get("name") or "").strip()
        key = key_name.lower() or f"unnamed:{props.get('id', len(groups))}:{props.get('rivernum', 0)}"
        major = key_name.lower() in MAJOR or float(props.get("scalerank") or 9) <= 3.0
        entry = groups.setdefault(key, {"name": key_name, "major": major, "rank": int(props.get("scalerank") or 9), "lines": []})
        if major:
            entry["major"] = True
        for line in parts(clipped):
            if line.length < 0.02:
                continue
            simp = line.simplify(0.012, preserve_topology=False)
            coords = [[round(x, 3), round(y, 3)] for x, y in simp.coords]
            if len(coords) >= 2:
                entry["lines"].append(coords)
    rivers = []
    for key, entry in groups.items():
        if not entry["lines"]:
            continue
        name_en = entry["name"]
        ru = RU.get(name_en.lower(), name_en)
        longest = max(entry["lines"], key=len)
        label = longest[len(longest) // 2]
        rivers.append({
            "n": ru, "c": 1 if entry["major"] else 2, "rank": entry["rank"],
            "label": label, "lines": entry["lines"],
        })
    rivers.sort(key=lambda r: (r["c"], -len(r["lines"]), r["n"]))
    payload = {
        "source": "Natural Earth 10m Rivers + Lake Centerlines (public domain); filtered/clipped to RF",
        "license": "Public domain (Natural Earth)",
        "generated_at": "2026-12-27",
        "rivers": rivers,
    }
    raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8") + b"\n"
    OUT.write_bytes(raw)
    print("rivers", len(rivers), "main", sum(1 for r in rivers if r["c"] == 1), "bytes", len(raw), "sec", round(time.time() - started, 1))
    print("major names", sorted({r["n"] for r in rivers if r["c"] == 1})[:40])


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
