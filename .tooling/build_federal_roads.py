"""Build generalized local federal-road asset from OSM ru:national route geometry."""
import json
import math
import sys
from collections import defaultdict
from datetime import datetime, timezone
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
SRC = Path(".tooling/roads-overpass-geom.json")
OUT = Path("app/src/main/assets/federal_roads.json")


def perp_distance(p, a, b):
    ax, ay = a
    bx, by = b
    px, py = p
    dx, dy = bx - ax, by - ay
    if dx == 0 and dy == 0:
        return math.hypot(px - ax, py - ay)
    t = ((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)
    t = max(0.0, min(1.0, t))
    return math.hypot(px - (ax + t * dx), py - (ay + t * dy))


def simplify(points, tolerance):
    if len(points) <= 2:
        return points
    # equirectangular local scale: longitude degrees weighted by cos(lat)
    lat0 = math.radians(sum(p[1] for p in points) / len(points))
    scale_x = max(0.05, math.cos(lat0))
    xy = [(p[0] * scale_x, p[1]) for p in points]
    keep = [False] * len(points)
    keep[0] = keep[-1] = True
    stack = [(0, len(points) - 1)]
    while stack:
        i, j = stack.pop()
        if j <= i + 1:
            continue
        a, b = xy[i], xy[j]
        best_d, best_k = -1.0, -1
        for k in range(i + 1, j):
            d = perp_distance(xy[k], a, b)
            if d > best_d:
                best_d, best_k = d, k
        if best_d > tolerance:
            keep[best_k] = True
            stack.append((i, best_k))
            stack.append((best_k, j))
    return [p for p, k in zip(points, keep) if k]


def point_eq(a, b):
    return abs(a[0] - b[0]) < 1e-7 and abs(a[1] - b[1]) < 1e-7


def chain_ways(ways):
    """Greedy stitch ways sharing endpoints into longer polylines."""
    pts = []
    for way in ways:
        p = [(round(float(x["lon"]), 6), round(float(x["lat"]), 6)) for x in way]
        # drop consecutive duplicates
        q = []
        for x in p:
            if not q or x != q[-1]:
                q.append(x)
        if len(q) >= 2:
            pts.append(q)
    unused = set(range(len(pts)))
    endpoint = defaultdict(list)
    for i, p in enumerate(pts):
        endpoint[p[0]].append((i, False))
        endpoint[p[-1]].append((i, True))
    chains = []
    while unused:
        seed = min(unused)
        unused.remove(seed)
        chain = list(pts[seed])
        changed = True
        while changed:
            changed = False
            # extend at the end
            for idx, reversed_ in list(endpoint.get(chain[-1], [])):
                if idx in unused:
                    unused.remove(idx)
                    add = list(reversed(pts[idx])) if reversed_ else list(pts[idx])
                    # if reversed_ then pts[idx] ends at chain[-1], reversed starts there
                    if point_eq(chain[-1], add[0]):
                        chain.extend(add[1:])
                        changed = True
                        break
            if changed:
                continue
            # extend at the start
            for idx, reversed_ in list(endpoint.get(chain[0], [])):
                if idx in unused:
                    unused.remove(idx)
                    add = list(pts[idx]) if reversed_ else list(reversed(pts[idx]))
                    if point_eq(chain[0], add[-1]):
                        chain = add[:-1] + chain
                        changed = True
                        break
        chains.append(chain)
    return chains


def main():
    data = json.loads(SRC.read_text(encoding="utf-8"))
    try:
        from shapely.geometry import shape, LineString
        from shapely.ops import unary_union
    except ImportError:
        shape = None
        unary_union = None
    region_shapes = []
    if shape is not None:
        geo = json.loads(Path("app/src/main/assets/regions.json").read_text(encoding="utf-8"))
        region_shapes = [(f["properties"]["code"], shape(f["geometry"])) for f in geo["features"]]
    by_ref = defaultdict(list)
    import re
    for rel in data["elements"]:
        tags = rel.get("tags", {})
        ref = tags.get("ref", "")
        if not re.match(r"^[МРАНA-Za-z]-?\d", ref):
            continue
        if ref.startswith("47") or ref.startswith("С"):
            continue
        by_ref[ref].append(rel)
    routes = []
    stats = []
    for ref in sorted(by_ref):
        rels = by_ref[ref]
        ways_by_id = {}
        for rel in rels:
            for m in rel.get("members", []):
                if m.get("type") == "way" and m.get("geometry") and len(m["geometry"]) >= 2:
                    ways_by_id[m.get("ref")] = m["geometry"]
        if not ways_by_id:
            continue
        names = []
        for rel in sorted(rels, key=lambda r: -len(r.get("members", []))):
            n = rel.get("tags", {}).get("name") or rel.get("tags", {}).get("name:ru")
            if n and n not in names:
                names.append(n)
        name = names[0] if names else ref
        # skip explicit spur/underpass? keep route segments; names do not affect geometry
        chains = chain_ways(list(ways_by_id.values()))
        lines = []
        for chain in chains:
            simp = simplify(chain, TOLERANCE)
            if len(simp) >= 2:
                lines.append([[round(x, 4), round(y, 4)] for x, y in simp])
        if not lines:
            continue
        regions = []
        if region_shapes:
            geom = unary_union([LineString(line) for line in lines])
            regions = sorted(code for code, region_geom in region_shapes if geom.intersects(region_geom))
        routes.append({"ref": ref, "name": name, "lines": lines, "regions": regions})
        stats.append((ref, len(ways_by_id), sum(len(x) for x in lines), len(lines)))
    if shape is not None:
        geoms = [unary_union([LineString(line) for line in r["lines"]]) for r in routes]
        intersect_sets = [set() for _ in routes]
        for i in range(len(routes)):
            for j in range(i + 1, len(routes)):
                if geoms[i].intersects(geoms[j]):
                    intersect_sets[i].add(routes[j]["ref"])
                    intersect_sets[j].add(routes[i]["ref"])
        for route, refs in zip(routes, intersect_sets):
            route["intersects"] = sorted(refs)
    out = {
        "schema_version": 1,
        "source": "OpenStreetMap contributors, ODbL 1.0",
        "source_note": "route=road, network=ru:national; generalized polylines; coordinates [lon,lat]",
        "generated_at": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "TOLERANCE": TOLERANCE,
        "routes": routes,
    }
    PAYLOAD = json.dumps(out, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    OUT.write_bytes(PAYLOAD + b"\n")
    print("routes", len(routes), "bytes", len(PAYLOAD), "points", sum(x[2] for x in stats), "lines", sum(x[3] for x in stats))
    print("top points", sorted(stats, key=lambda x: -x[2])[:12])
    print("missing names", [(r["ref"], r["name"]) for r in routes if r["name"] in ("", r["ref"])][:20])
    print("refs sample", [r["ref"] for r in routes[:20]], "...", [r["ref"] for r in routes[-8:]])


if __name__ == "__main__":
    TOLERANCE = float(sys.argv[1]) if len(sys.argv) > 1 else 0.02
    main()
