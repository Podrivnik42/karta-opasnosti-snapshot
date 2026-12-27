"""Д-16: OSM-полигоны административных границ городов → assets/city_boundaries.json.

OSM admin_level=6 (городские округа) + relation place=city/town boundary=administrative;
сопоставление с cities_russia.json по имени/вхождению точки; генерализация Shapely.
"""
from __future__ import annotations
import json, math, re, sys, time
from pathlib import Path
from shapely.geometry import LineString, Point, shape
from shapely.ops import unary_union, polygonize
from shapely.validation import make_valid

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/src/main/assets/city_boundaries.json"
ADMIN6 = ROOT / ".tooling/admin6_overpass.json"
CITYREL = ROOT / ".tooling/city_boundaries_overpass.json"
EXTRA = ROOT / ".tooling/admin7_10_named_overpass.json"
DIR = ROOT / "app/src/main/assets/cities_russia.json"
TOL = 0.004
RADIUS_KM = {1: 8.0, 2: 5.0, 3: 3.0, 4: 1.5, 5: 0.8}


def norm(text: str) -> str:
    text = text.lower().replace("ё", "е")
    text = re.sub(r"(городской|муниципальный|городское|муниципальное)?\s*(округ|поселение|район)", "", text)
    return re.sub(r"[^a-zа-я0-9]+", "", text)


def assemble(rel: dict):
    lines = []
    for member in rel.get("members", []):
        geom = member.get("geometry")
        if geom and len(geom) >= 2:
            lines.append(LineString([(p["lon"], p["lat"]) for p in geom]))
    if not lines:
        return None
    try:
        merged = unary_union(lines)
        parts = list(polygonize(merged))
        if not parts:
            return None
        geom = unary_union([make_valid(p) for p in parts])
        geom = make_valid(geom)
        return geom if not geom.is_empty else None
    except Exception:
        return None


def main():
    directory = json.loads(DIR.read_text(encoding="utf-8"))["cities"]
    cities = [c for c in directory if c.get("n") and c.get("lat") is not None]
    points = [(c, Point(c["lon"], c["lat"])) for c in cities]
    admin = json.loads(ADMIN6.read_text(encoding="utf-8"))
    rels = [e for e in admin.get("elements", []) if e.get("type") == "relation"]
    candidates = []
    for rel in rels:
        name = (rel.get("tags") or {}).get("name", "")
        low = name.lower()
        if ("городской округ" in low or "городское поселение" in low
                or not any(x in low for x in ("муниципальный", "район", "сельсовет"))):
            candidates.append(rel)
    cityrels = json.loads(CITYREL.read_text(encoding="utf-8")).get("elements", [])
    extrarels = json.loads(EXTRA.read_text(encoding="utf-8")).get("elements", []) if EXTRA.exists() else []
    all_rels = candidates + cityrels + extrarels
    dedup = []
    seen_ids = set()
    for rel in all_rels:
        key = rel.get("id")
        if key in seen_ids:
            continue
        seen_ids.add(key)
        dedup.append(rel)
    all_rels = dedup
    print("candidates admin6", len(candidates), "city rels", len(cityrels), "extra admin7-10", len(extrarels), flush=True)
    out = {}
    started = time.time()
    for index, rel in enumerate(all_rels):
        tags = rel.get("tags") or {}
        name = tags.get("name", "")
        geom = assemble(rel)
        if geom is None or geom.is_empty:
            continue
        minx, miny, maxx, maxy = geom.bounds
        inside = [(c, pt) for c, pt in points if minx <= pt.x <= maxx and miny <= pt.y <= maxy and geom.covers(pt)]
        if not inside:
            continue
        relnorm = norm(name)
        exact = [(c, pt) for c, pt in inside if relnorm.startswith(norm(c["n"])) or norm(c["n"]) in relnorm]
        chosen = exact if exact else (inside if len(inside) == 1 else [])
        if not chosen:
            continue
        # Генерализация и только внешние кольца.
        simplified = geom.simplify(TOL, preserve_topology=True)
        polys = list(simplified.geoms) if hasattr(simplified, "geoms") else [simplified]
        rings = []
        for poly in polys:
            if poly.geom_type != "Polygon" or poly.is_empty:
                continue
            ring = [[round(x, 5), round(y, 5)] for x, y in poly.exterior.coords]
            if len(ring) >= 4:
                rings.append(ring)
        if not rings:
            continue
        for c, _ in chosen:
            key = (c["n"], float(c["lat"]), float(c["lon"]))
            # Если городу уже назначен полигон, оставляем более крупный (основной округ).
            area = sum(abs(sum(x1 * y2 - x2 * y1 for (x1, y1), (x2, y2) in zip(r, r[1:] + r[:1]))) for r in rings)
            if key not in out or area > out[key]["area"]:
                out[key] = {"area": area, "rings": rings}
        if index % 50 == 0:
            print("progress", index, "matched", len(out), "sec", round(time.time() - started, 1), flush=True)
    actual = len(out)
    synthetic = 0
    for city in cities:
        name = city["n"]
        lat, lon = float(city["lat"]), float(city["lon"])
        key = (name, lat, lon)
        if key in out:
            continue
        radius_km = RADIUS_KM[int(city.get("t", 5))]
        dlat = radius_km / 111.32
        dlon = radius_km / (111.32 * max(0.05, math.cos(math.radians(lat))))
        ring = []
        for k in range(24):
            angle = 2 * math.pi * k / 24
            ring.append([round(lon + dlon * math.cos(angle), 5), round(lat + dlat * math.sin(angle), 5)])
        ring.append(ring[0])
        out[key] = {"area": 0.0, "rings": [ring], "synthetic": True}
        synthetic += 1
    polygons = []
    for (name, lat, lon) in sorted(out):
        entry = {"n": name, "lat": lat, "lon": lon, "rings": out[(name, lat, lon)]["rings"]}
        if out[(name, lat, lon)].get("synthetic"):
            entry["c"] = 1
        polygons.append(entry)
    payload = {
        "source": "OpenStreetMap: boundary=administrative (admin_level=6 городские округа + place=city/town relations), ODbL",
        "license": "ODbL",
        "simplify_tolerance_deg": TOL,
        "osm_base": admin.get("osm3s", {}).get("timestamp_osm_base"),
        "actual_polygons": actual,
        "conditional_polygons": synthetic,
        "conditional_radius_km": RADIUS_KM,
        "polygons": polygons,
    }
    raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8") + b"\n"
    OUT.write_bytes(raw)
    print("DONE polygons", len(polygons), "actual", actual, "conditional", synthetic, "bytes", len(raw), "sec", round(time.time() - started, 1))


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
