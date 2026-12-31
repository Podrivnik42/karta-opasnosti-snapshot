"""Д-10 (уточнение): расстояние от события до ближайшей точки границы РФ—Украина (OSM ODbL).

Граница берётся из russia-ukraine-border.json — полный контур Россия—Украина из OSM
(relation 60199 + субъектные полигоны РФ, включая Донбасс и Крым).
Скомпилированные сегменты кешируются отдельно в .border-ua-distance-cache.json и
пересобираются только при изменении исходного файла (sha256). Расчёт — ближайшая точка
сегмента в локальной равнопромежуточной проекции + haversine до неё.
"""
from __future__ import annotations

import hashlib
import json
import math
import os
from pathlib import Path
from typing import Iterable

ROOT = Path(__file__).resolve().parent
# Отдельный контур именно Россия—Украина; общий rf-border-line.json не используется.
BORDER_SOURCE = ROOT / "russia-ukraine-border.json"
BORDER_CACHE = ROOT / ".border-ua-distance-cache.json"
BORDER_ZONES = ("0-100", "100-500", "500-1000", ">1000")
EARTH_RADIUS_KM = 6371.0088


def zone_for_distance(distance_km: float) -> str:
    """Границы зон: <=100 → 0-100; <=500 → 100-500; <=1000 → 500-1000; иначе >1000."""
    if distance_km <= 100.0:
        return "0-100"
    if distance_km <= 500.0:
        return "100-500"
    if distance_km <= 1000.0:
        return "500-1000"
    return ">1000"


def _sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _compile_segments(raw_bytes: bytes) -> list[list[float]]:
    data = json.loads(raw_bytes.decode("utf-8"))
    if "segments" in data:
        return [[float(v) for v in segment] for segment in data["segments"] if len(segment) == 4]
    raise ValueError("russia-ukraine-border.json должен содержать segments")


def load_boundary(
    source_path: Path | None = None,
    cache_path: Path | None = None,
) -> list[list[float]]:
    """Загрузить сегменты границы; полигон компилируется один раз и кешируется на диск."""
    source = Path(source_path) if source_path is not None else BORDER_SOURCE
    cache = Path(cache_path) if cache_path is not None else BORDER_CACHE
    raw = source.read_bytes()
    digest = _sha256(raw)
    if cache.exists():
        try:
            cached = json.loads(cache.read_text(encoding="utf-8"))
            if cached.get("source_sha256") == digest and cached.get("segments"):
                return cached["segments"]
        except (OSError, ValueError):
            pass
    segments = _compile_segments(raw)
    payload = {
        "source": source.name,
        "source_sha256": digest,
        "metric": "Russia-Ukraine border (OSM)",
        "license": "ODbL (OpenStreetMap)",
        "segments": segments,
    }
    tmp = cache.with_name(cache.name + ".tmp")
    tmp.write_text(json.dumps(payload, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    os.replace(tmp, cache)
    return segments


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlambda = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2.0) ** 2 + math.cos(phi1) * math.cos(phi2) * math.sin(dlambda / 2.0) ** 2
    return 2.0 * EARTH_RADIUS_KM * math.asin(min(1.0, math.sqrt(a)))


def distance_to_border_km(lat: float, lon: float, segments: Iterable[list[float]]) -> float:
    """Ближайшая точка сегментов полигона (локальная проекция) + haversine до неё."""
    cos_lat = max(1e-6, math.cos(math.radians(lat)))
    best = math.inf
    for lon1, lat1, lon2, lat2 in segments:
        ax, ay = (lon1 - lon) * cos_lat, lat1 - lat
        bx, by = (lon2 - lon) * cos_lat, lat2 - lat
        dx, dy = bx - ax, by - ay
        length2 = dx * dx + dy * dy
        t = 0.0 if length2 == 0.0 else max(0.0, min(1.0, -(ax * dx + ay * dy) / length2))
        qx, qy = ax + t * dx, ay + t * dy
        q_lat = lat + qy
        q_lon = lon + qx / cos_lat
        km = haversine_km(lat, lon, q_lat, q_lon)
        if km < best:
            best = km
    return round(best, 2)


def load_city_points(path: Path | None = None) -> dict[str, tuple[float, float]]:
    source = Path(path) if path is not None else ROOT / "cities-hot-points.json"
    try:
        rows = json.loads(source.read_text(encoding="utf-8")).get("cities", [])
    except (OSError, ValueError):
        return {}
    points: dict[str, tuple[float, float]] = {}
    for row in rows:
        name = str(row.get("name", "")).strip().lower()
        if name and row.get("lat") is not None and row.get("lon") is not None:
            points.setdefault(name, (float(row["lat"]), float(row["lon"])))
        for alias in row.get("aliases") or []:
            key = str(alias).strip().lower()
            if key:
                points.setdefault(key, (float(row["lat"]), float(row["lon"])))
    return points


def load_region_centroids(path: Path | None = None) -> dict[str, tuple[float, float]]:
    """Fallback для событий без place: центр bbox региона из региональных полигонов."""
    source = Path(path) if path is not None else ROOT / "app/src/main/assets/regions.json"
    try:
        features = json.loads(source.read_text(encoding="utf-8")).get("features", [])
    except (OSError, ValueError):
        return {}
    result: dict[str, tuple[float, float]] = {}
    for feature in features:
        code = feature.get("id")
        geometry = feature.get("geometry") or {}
        coords = geometry.get("coordinates") or []
        rings: list = []
        if geometry.get("type") == "Polygon":
            rings = coords[:1]
        elif geometry.get("type") == "MultiPolygon":
            rings = [poly[0] for poly in coords if poly]
        pts = [pt for ring in rings for pt in ring if len(pt) >= 2]
        if code and pts:
            lons = [float(pt[0]) for pt in pts]
            lats = [float(pt[1]) for pt in pts]
            result[str(code)] = ((min(lats) + max(lats)) / 2.0, (min(lons) + max(lons)) / 2.0)
    return result


def event_point(
    event: dict,
    city_points: dict[str, tuple[float, float]],
    region_centroids: dict[str, tuple[float, float]],
) -> tuple[float, float] | None:
    place = str(event.get("place") or "").strip().lower()
    if place and place in city_points:
        return city_points[place]
    return region_centroids.get(str(event.get("region_code") or ""))


def enrich_events_with_border(
    events: Iterable[dict],
    segments: list[list[float]] | None = None,
    city_points: dict[str, tuple[float, float]] | None = None,
    region_centroids: dict[str, tuple[float, float]] | None = None,
) -> list[dict]:
    """Добавочные border_distance_km/border_zone каждому боевому событию snapshot_v2."""
    boundary = segments if segments is not None else load_boundary()
    cities = city_points if city_points is not None else load_city_points()
    centers = region_centroids if region_centroids is not None else load_region_centroids()
    enriched: list[dict] = []
    distance_cache: dict[tuple[float, float], tuple[float, str]] = {}
    for event in events:
        item = dict(event)
        point = event_point(item, cities, centers)
        if point is not None:
            key = (round(point[0], 4), round(point[1], 4))
            if key not in distance_cache:
                distance = distance_to_border_km(point[0], point[1], boundary)
                distance_cache[key] = (distance, zone_for_distance(distance))
            distance, zone = distance_cache[key]
            item["border_distance_km"] = distance
            item["border_zone"] = zone
        enriched.append(item)
    return enriched
