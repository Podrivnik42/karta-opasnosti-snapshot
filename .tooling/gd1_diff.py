import json
import sys

sys.path.insert(0, ".tooling/pydeps_geo312")
from shapely import make_valid, union_all
from shapely.geometry import Polygon, shape
from shapely.ops import unary_union

sys.stdout.reconfigure(encoding="utf-8")

regions = json.load(open("app/src/main/assets/regions.json", encoding="utf-8"))
border = json.load(open("app/src/main/assets/rf-border-line.json", encoding="utf-8"))
geoms = [make_valid(shape(f["geometry"])) for f in regions["features"]]
u = union_all(geoms)
u_outer = unary_union([Polygon(p.exterior) for p in u.geoms])
border_polys = [Polygon(poly[0]) for poly in border["geometry"]["coordinates"]]
border_geom = unary_union(border_polys)
if not border_geom.is_valid:
    border_geom = make_valid(border_geom)
    border_geom = unary_union([g for g in getattr(border_geom, "geoms", [border_geom]) if g.geom_type == "Polygon"])

border_line = border_geom.boundary
union_line = u_outer.boundary
tol = 1e-6
line_missing = border_line.difference(union_line.buffer(tol)).length
line_extra = union_line.difference(border_line.buffer(tol)).length
area_sym = border_geom.symmetric_difference(u_outer).area
line_sym = border_line.symmetric_difference(union_line).length
line_off_subject_boundaries = border_line.difference(u.boundary.buffer(tol)).length
line_inside_subject_interior = border_line.intersection(u.buffer(-tol)).length

print("subject_features", len(regions["features"]))
print("subject_codes", sorted(f["properties"]["code"] for f in regions["features"]))
print("union_type", u.geom_type, "union_parts", len(u.geoms), "union_area", u.area)
print("border_type", border_geom.geom_type, "border_parts", len(getattr(border_geom, "geoms", [border_geom])))
print("border_vertices", sum(len(poly[0]) for poly in border["geometry"]["coordinates"]))
print("border_area", border_geom.area, "union_outer_area", u_outer.area)
print("area_symmetric_difference", area_sym)
print("line_symmetric_difference_length", line_sym)
print("border_line_not_on_union_boundary_length", line_missing)
print("union_boundary_not_on_border_line_length", line_extra)
print("border_line_not_on_any_subject_boundary_length", line_off_subject_boundaries)
print("border_line_inside_subject_interior_length", line_inside_subject_interior)
print("PASS", area_sym < 1e-5 and line_missing < 1e-4 and line_extra < 1e-4)

# territory presence checks in the new yellow perimeter
bboxes = {
    "Kaliningrad": (19.0, 54.0, 23.5, 55.7),
    "Novaya Zemlya": (51.0, 70.0, 70.0, 78.0),
    "Severnaya Zemlya": (89.0, 76.5, 106.0, 82.0),
    "Franz Josef Land": (44.0, 79.5, 66.0, 83.0),
    "Kolguev": (47.5, 68.3, 50.5, 69.7),
    "Wrangel": (177.0, 70.0, 180.5, 72.5),
    "Crimea": (32.0, 44.0, 37.0, 46.5),
}
for name, (x0, y0, x1, y1) in bboxes.items():
    count = sum(1 for p in border_polys if p.intersects(Polygon([(x0, y0), (x1, y0), (x1, y1), (x0, y1)])))
    print("territory", name, "border_parts_intersecting", count)

print("required_codes", {c: any(f["properties"]["code"] == c for f in regions["features"]) for c in ["RU-CR", "RU-SEV", "RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP"]})
print("source_attribution", regions.get("attribution"))
print("border_meta_source", border.get("meta", {}).get("source"))
