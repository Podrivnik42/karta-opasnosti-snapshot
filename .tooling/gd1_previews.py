import json
import math
import os
from PIL import Image, ImageDraw

ROOT = "app/src/main/assets"
os.makedirs(".tooling/gd1-previews", exist_ok=True)

regions = json.load(open(f"{ROOT}/regions.json", encoding="utf-8"))
border = json.load(open(f"{ROOT}/rf-border-line.json", encoding="utf-8"))

phi1 = math.radians(50.0)
phi2 = math.radians(70.0)
phi0 = math.radians(56.0)
n = (math.sin(phi1) + math.sin(phi2)) / 2.0
c = math.cos(phi1) ** 2 + 2.0 * n * math.sin(phi1)
rho0 = math.sqrt(c - 2.0 * n * math.sin(phi0)) / n


def project(lon, lat):
    phi = math.radians(lat)
    theta = n * math.radians(lon - 100.0)
    rho = math.sqrt(max(0.0, c - 2.0 * n * math.sin(phi))) / n
    return rho * math.sin(theta), rho0 - rho * math.cos(theta)


region_rings = []
for feature in regions["features"]:
    for poly in feature["geometry"]["coordinates"]:
        region_rings.append([project(x, y) for x, y in poly[0]])
border_rings = []
for poly in border["geometry"]["coordinates"]:
    border_rings.append([project(x, y) for x, y in poly[0]])

all_pts = [p for ring in region_rings for p in ring]
minx = min(p[0] for p in all_pts)
maxx = max(p[0] for p in all_pts)
miny = min(p[1] for p in all_pts)
maxy = max(p[1] for p in all_pts)
cx = (minx + maxx) / 2
cy = (miny + maxy) / 2

configs = {
    "phone-portrait": (540, 1200),
    "phone-landscape": (1200, 540),
    "tablet-portrait": (800, 1280),
    "tablet-landscape": (1280, 800),
}
for name, (w, h) in configs.items():
    rect = (int(w * 0.03), int(h * 0.06), int(w * 0.97), int(h * 0.94))
    scale = min((rect[2] - rect[0]) / (maxx - minx), (rect[3] - rect[1]) / (maxy - miny)) * 0.96
    def scr(p):
        return (w / 2 + (p[0] - cx) * scale, h / 2 - (p[1] - cy) * scale)
    img = Image.new("RGB", (w, h), (9, 22, 34))
    d = ImageDraw.Draw(img)
    for ring in region_rings:
        d.polygon([scr(p) for p in ring], fill=(18, 42, 62), outline=(66, 104, 130))
    for ring in border_rings:
        pts = [scr(p) for p in ring]
        if len(pts) >= 2:
            d.line(pts, fill=(235, 190, 65), width=2)
    img.save(f".tooling/gd1-previews/{name}.png")
    print(name, w, h, "scale", round(scale, 4))
