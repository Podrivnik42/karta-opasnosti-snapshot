"""Д-10 (уточнение): выделить границу РФ—Украина из OSM admin boundary Ukraine.

Вход: .tooling/ukraine_boundary_overpass.json (Overpass rel ISO3166-1=UA, out geom)
и app/src/main/assets/regions.json (полигоны субъектов РФ, включая новые территории/Крым).
Выход: russia-ukraine-border.json — сегменты [lon1,lat1,lon2,lat2] для border_distance.py.
Запуск: PYTHONPATH=.tooling/pydeps_geo312 <python312> .tooling/build_russia_ukraine_border.py
"""
from __future__ import annotations
import hashlib
import json
from pathlib import Path
from shapely.geometry import LineString, shape
from shapely.ops import unary_union
from shapely.validation import make_valid

ROOT = Path(__file__).resolve().parents[1]
RAW = ROOT / ".tooling/ukraine_boundary_overpass.json"
REGIONS = ROOT / "app/src/main/assets/regions.json"
OUT = ROOT / "russia-ukraine-border.json"


def main():
    raw_data = json.loads(RAW.read_text(encoding="utf-8"))
    relation = raw_data["elements"][0]
    lines = []
    for member in relation.get("members", []):
        geometry = member.get("geometry")
        if geometry and len(geometry) >= 2:
            lines.append(LineString([(p["lon"], p["lat"]) for p in geometry]))
    ukraine_boundary = unary_union(lines)
    regions = [
        make_valid(shape(feature["geometry"]))
        for feature in json.loads(REGIONS.read_text(encoding="utf-8"))["features"]
    ]
    russia = unary_union(regions)
    # Небольшой допуск сшивает совпадающие линии разных OSM-объектов; берег Крыма/новые
    # территории входят в пересечение границы Украины с полигонами субъектов РФ.
    shared = ukraine_boundary.intersection(russia.buffer(0.0005))
    # Генерализация 0.002° (~200 м): убирает дубли/микросегменты, метрика зон не меняется.
    shared = shared.simplify(0.002, preserve_topology=False)
    parts = list(shared.geoms) if hasattr(shared, "geoms") else [shared]
    segments = []
    for part in parts:
        if part.geom_type != "LineString":
            continue
        coords = list(part.coords)
        for a, b in zip(coords, coords[1:]):
            if a != b:
                segments.append([round(a[0], 6), round(a[1], 6), round(b[0], 6), round(b[1], 6)])
    payload = {
        "meta": {
            "purpose": "Граница Россия—Украина для Д-10 (расстояние события до ближайшей точки)",
            "source": "OpenStreetMap: relation 60199 (Ukraine, boundary=administrative, admin_level=2), out geom; ODbL",
            "osm_base": (raw_data.get("osm3s") or {}).get("timestamp_osm_base"),
            "method": "unary_union(member lines) ∩ unary_union(regions.json); buffer 0.0005°",
            "license": "ODbL (OpenStreetMap)",
        },
        "segments": segments,
    }
    raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8") + b"\n"
    OUT.write_bytes(raw)
    print("segments", len(segments), "bytes", len(raw), "sha", hashlib.sha256(raw).hexdigest().upper())
    print("bounds", shared.bounds)


if __name__ == "__main__":
    main()
