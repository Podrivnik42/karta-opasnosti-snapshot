"""Д-15: привязка НП справочника к трассам (Shapely intersects + порядок вдоль оси маршрута)."""
from __future__ import annotations
import json, math, sys
from pathlib import Path
from shapely.geometry import LineString, Point
from shapely.ops import nearest_points, unary_union
from shapely.prepared import prep

ROOT = Path(__file__).resolve().parents[1]
ROADS = ROOT / "app/src/main/assets/federal_roads.json"
CITIES = ROOT / "app/src/main/assets/cities_russia.json"
THRESHOLD_KM = 15.0
DEG_KM = 111.32


def local_xy(lon, lat, lon0, lat0):
    return ((lon - lon0) * math.cos(math.radians(lat0)), lat - lat0)


def main():
    roads_data = json.loads(ROADS.read_text(encoding="utf-8"))
    cities = json.loads(CITIES.read_text(encoding="utf-8"))["cities"]
    total = 0
    for route in roads_data["routes"]:
        all_points = [p for line in route["lines"] for p in line]
        lon0 = sum(p[0] for p in all_points) / len(all_points)
        lat0 = sum(p[1] for p in all_points) / len(all_points)
        lines = []
        for line in route["lines"]:
            xy = [local_xy(lon, lat, lon0, lat0) for lon, lat in line]
            if len(xy) >= 2:
                lines.append(LineString(xy))
        if not lines:
            route["cities"] = []
            continue
        geom = unary_union(lines)
        prepared = prep(geom)
        threshold_deg = THRESHOLD_KM / DEG_KM
        bound = []
        for city in cities:
            lx, ly = local_xy(city["lon"], city["lat"], lon0, lat0)
            point = Point(lx, ly)
            if point.distance(geom) > threshold_deg:
                continue
            nearest = nearest_points(geom, point)[0]
            bound.append((city["n"], nearest.x, nearest.y))
        # Ось маршрута — первая главная компонента; направление берём по самой длинной линии.
        xs = [x for line in lines for x, y in line.coords]
        ys = [y for line in lines for x, y in line.coords]
        mx, my = sum(xs) / len(xs), sum(ys) / len(ys)
        sxx = sum((x - mx) ** 2 for x in xs)
        syy = sum((y - my) ** 2 for y in ys)
        sxy = sum((x - mx) * (y - my) for x, y in zip(xs, ys))
        angle = 0.5 * math.atan2(2 * sxy, sxx - syy)
        ax, ay = math.cos(angle), math.sin(angle)
        longest = max(lines, key=lambda line: line.length)
        p0, p1 = longest.coords[0], longest.coords[-1]
        if (p1[0] - p0[0]) * ax + (p1[1] - p0[1]) * ay < 0:
            ax, ay = -ax, -ay
        bound.sort(key=lambda row: (row[1] - mx) * ax + (row[2] - my) * ay)
        route["cities"] = [row[0] for row in bound]
        total += len(route["cities"])
        if route["ref"] in ("М-4", "Р-22"):
            print(route["ref"], route["name"], "cities", len(route["cities"]), route["cities"][:30])
    raw = json.dumps(roads_data, ensure_ascii=False, separators=(",", ":")).encode("utf-8") + b"\n"
    ROADS.write_bytes(raw)
    print("routes", len(roads_data["routes"]), "bindings", total, "bytes", len(raw))


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
