"""Сборщик единого HTML веб-панели v02. Только stdlib + Pillow для PWA-иконок."""
from pathlib import Path
import base64, io, json, math, re
from PIL import Image

W = Path(r"C:\Users\Turist\Documents\deepseek-harness\default-workspace")
ASSETS = W / "app/src/main/assets"
PANEL_VERSION = "02.4"
OUT = W / ".tooling/panel-v024-PREVIEW.html"
TEMPLATE = W / ".tooling/panel_v02_template.html"


def project(lon, lat):
    phi1, phi2, phi0 = map(math.radians, (50.0, 70.0, 56.0))
    n = (math.sin(phi1) + math.sin(phi2)) / 2
    c = math.cos(phi1) ** 2 + 2 * n * math.sin(phi1)
    rho0 = math.sqrt(c - 2 * n * math.sin(phi0)) / n
    rho = math.sqrt(max(0.0, c - 2 * n * math.sin(math.radians(max(-89.9, min(89.9, lat)))))) / n
    theta = n * math.radians(lon - 100.0)
    return rho * math.sin(theta), rho0 - rho * math.cos(theta)


raw = json.loads((ASSETS / "regions.json").read_text(encoding="utf-8"))
all_projected = []
for f in raw["features"]:
    for poly in f["geometry"]["coordinates"]:
        for ring in poly:
            all_projected.extend(project(lon, lat) for lon, lat in ring)
minx = min(x for x, y in all_projected); maxx = max(x for x, y in all_projected)
miny = min(y for x, y in all_projected); maxy = max(y for x, y in all_projected)
VW = 1000.0
VH = round(VW * (maxy - miny) / (maxx - minx), 2)


def normalized(lon, lat):
    x, y = project(lon, lat)
    return ((x - minx) / (maxx - minx) * VW, (maxy - y) / (maxy - miny) * VH)


def ring_path(points):
    pts = [normalized(lon, lat) for lon, lat in points]
    if len(pts) < 3:
        return "", pts
    return "M" + "L".join(f"{x:.1f},{y:.1f}" for x, y in pts) + "Z", pts


def centroid(points):
    n = len(points) - 1
    if n < 3:
        return None, 0.0
    area = cx = cy = 0.0
    for i in range(n):
        j = (i + 1) % n
        cross = points[i][0] * points[j][1] - points[j][0] * points[i][1]
        area += cross
        cx += (points[i][0] + points[j][0]) * cross
        cy += (points[i][1] + points[j][1]) * cross
    if abs(area) < 1e-12:
        return None, 0.0
    return (cx / (3 * area), cy / (3 * area)), abs(area)


regions = []
for f in raw["features"]:
    d = ""
    pts_all = []
    best_area = 0.0
    label = None
    for poly in f["geometry"]["coordinates"]:
        for ri, ring in enumerate(poly):
            part, pts = ring_path(ring)
            d += part
            pts_all.extend(pts)
            if ri == 0:
                c, area = centroid(pts)
                if area > best_area:
                    best_area = area
                    label = c
    xs = [p[0] for p in pts_all]; ys = [p[1] for p in pts_all]
    bounds = [round(min(xs), 2), round(min(ys), 2), round(max(xs), 2), round(max(ys), 2)]
    lp = [round(label[0], 2), round(label[1], 2)] if label else [round((bounds[0] + bounds[2]) / 2, 2), round((bounds[1] + bounds[3]) / 2, 2)]
    regions.append({"c": f["properties"]["code"], "n": f["properties"]["name"], "d": d, "b": bounds, "l": lp})

# 85 мониторируемых из RegionCatalog + 4 feedOnly остаются только геометрией/валидными кодами.
src = (W / "data/src/main/java/ru/kartaopasnosti/data/model/RegionCatalog.kt").read_text(encoding="utf-8")
all_block = src.split("val all: List<RegionInfo> = listOf(", 1)[1].split("private val byCode", 1)[0]
feed_block = src.split("val feedOnly: List<RegionInfo> = listOf(", 1)[1].split("private val feedByCode", 1)[0]
catalog = [{"c": c, "n": n} for c, n in re.findall(r'RegionInfo\("([^"]+)",\s*"([^"]+)"\)', all_block)]
feed_only = [{"c": c, "n": n} for c, n in re.findall(r'RegionInfo\("([^"]+)",\s*"([^"]+)"\)', feed_block)]
assert len(catalog) == 85 and len(feed_only) == 4, (len(catalog), len(feed_only))

border_raw = json.loads((ASSETS / "rf-border-line.json").read_text(encoding="utf-8"))
border = ""
for poly in border_raw["geometry"]["coordinates"]:
    for ring in poly:
        part, _ = ring_path(ring)
        border += part

cities_raw = json.loads((ASSETS / "cities-hot-points.json").read_text(encoding="utf-8"))
cities = []
for c in cities_raw["cities"]:
    x, y = normalized(c["lon"], c["lat"])
    cities.append({"n": c["name"], "a": [a.lower() for a in c.get("aliases", [])], "r": c["region_code"], "x": round(x, 2), "y": round(y, 2)})

logo_bytes = (W / "ui/src/main/res/drawable-nodpi/brand_logo.png").read_bytes()
logo = base64.b64encode(logo_bytes).decode("ascii")
# S2: PWA-иконки из брендированных adaptive-ресурсов APK (шлем мандалорца на тёмном фоне).
fg_path = W / "app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png"
bg_path = W / "app/src/main/res/mipmap-xxxhdpi/ic_launcher_background.png"
foreground = Image.open(fg_path).convert("RGBA")
background = Image.open(bg_path).convert("RGBA")
assert foreground.size == (432, 432) and background.size == (432, 432)
branded_full = Image.alpha_composite(background, foreground).convert("RGB")

def png_uri(image):
    buf = io.BytesIO()
    image.save(buf, "PNG", optimize=True)
    return "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode("ascii")

icons = []
for side in (192, 512):
    resized = branded_full.resize((side, side), Image.Resampling.LANCZOS)
    icons.append({"src": png_uri(resized), "sizes": f"{side}x{side}", "type": "image/png", "purpose": "any"})

# Maskable: тот же шлем, но уменьшенный в центральную безопасную зону 80% (410px из 512).
mask_side, inner = 512, 410
maskable = Image.new("RGBA", (mask_side, mask_side), (11, 17, 33, 255))
scaled_fg = foreground.resize((inner, inner), Image.Resampling.LANCZOS)
maskable.alpha_composite(scaled_fg, ((mask_side - inner) // 2, (mask_side - inner) // 2))
maskable_rgb = maskable.convert("RGB")
icons.append({"src": png_uri(maskable_rgb), "sizes": "512x512", "type": "image/png", "purpose": "maskable"})

# Векторная обёртка maskable также несёт брендированный шлем APK (встроенный PNG, без внешних файлов).
fg_b64 = base64.b64encode(fg_path.read_bytes()).decode("ascii")
pwa_svg = ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512">'
           '<rect width="512" height="512" fill="#0b1121"/>'
           '<image x="51.2" y="51.2" width="409.6" height="409.6" '
           f'href="data:image/png;base64,{fg_b64}"/></svg>')
icons.append({"src": "data:image/svg+xml;base64," + base64.b64encode(pwa_svg.encode()).decode("ascii"), "sizes": "any", "type": "image/svg+xml", "purpose": "maskable"})
PANEL_URL = "https://podrivnik42.github.io/karta-opasnosti-snapshot/panel-v02.html"
manifest = {
    "id": PANEL_URL, "name": "Карта опасности", "short_name": "Карта опасности",
    "description": "Веб-панель ИНФОРМ БЮРО: тревожный мониторинг и карта регионов России.",
    "lang": "ru", "dir": "ltr", "start_url": PANEL_URL,
    "scope": "https://podrivnik42.github.io/karta-opasnosti-snapshot/",
    "display": "standalone", "orientation": "any", "theme_color": "#06101b", "background_color": "#06101b", "icons": icons,
}
manifest_href = "data:application/manifest+json;base64," + base64.b64encode(json.dumps(manifest, ensure_ascii=False, separators=(",", ":")).encode()).decode()

html = TEMPLATE.read_text(encoding="utf-8")
repl = {
    "__LOGO__": logo, "__MANIFEST__": manifest_href, "__VW__": str(VW), "__VH__": str(VH), "__PANEL_VERSION__": PANEL_VERSION,
    "__REGIONS__": json.dumps(regions, ensure_ascii=False, separators=(",", ":")),
    "__CATALOG__": json.dumps(catalog, ensure_ascii=False, separators=(",", ":")),
    "__FEED_ONLY__": json.dumps(feed_only, ensure_ascii=False, separators=(",", ":")),
    "__CITIES__": json.dumps(cities, ensure_ascii=False, separators=(",", ":")),
    "__BORDER__": json.dumps(border, ensure_ascii=False),
    "__SNAPSHOT_URL__": "https://podrivnik42.github.io/karta-opasnosti-snapshot/snapshot.json",
}
for key, val in repl.items():
    html = html.replace(key, val)
OUT.write_text(html, encoding="utf-8")
print("OUTPUT", OUT, "bytes", OUT.stat().st_size, "view", VW, VH, "regions", len(regions), "catalog", len(catalog), "feedOnly", len(feed_only), "cities", len(cities), "manifestChars", len(manifest_href), "icons", [(i["sizes"], i["type"], i["purpose"], len(i["src"])) for i in icons])
