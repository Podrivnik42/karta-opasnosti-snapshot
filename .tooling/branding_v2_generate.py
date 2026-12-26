"""Генерация всех растровых носителей бренда «Страж» из единственного исходника.

TZ-BRANDING-V2-5501, Шаг A (APK). Источник: утверждённая карточка
icon-karta-opasnosti-v2-concept1.png (JPEG 1024×1024, копия — .tooling/branding-v2/source-concept1.jpg).
"""
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(r"C:\Users\Turist\Documents\deepseek-harness\default-workspace")
SRC = ROOT / ".tooling/branding-v2/source-concept1.jpg"
BRAND_BG = (11, 17, 33)  # #0B1121
DENSITIES = {
    "mdpi": (48, 108),
    "hdpi": (72, 162),
    "xhdpi": (96, 216),
    "xxhdpi": (144, 324),
    "xxxhdpi": (192, 432),
}

source = Image.open(SRC).convert("RGB")
assert source.size == (1024, 1024), source.size


def rgb(size):
    return source.resize((size, size), Image.Resampling.LANCZOS).convert("RGB")


def maskable(size):
    """Фон #0B1121 целиком; исходник (включая его фирменный тёмный фон) — в центральной зоне 80%."""
    canvas = Image.new("RGB", (size, size), BRAND_BG)
    inner = round(size * 0.80)
    art = source.resize((inner, inner), Image.Resampling.LANCZOS).convert("RGB")
    offset = (size - inner) // 2
    canvas.paste(art, (offset, offset))
    return canvas


def foreground(size):
    """Передний слой adaptive icon: прозрачный холст, исходник в центральной зоне 80%."""
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    inner = round(size * 0.80)
    art = source.resize((inner, inner), Image.Resampling.LANCZOS).convert("RGBA")
    offset = (size - inner) // 2
    canvas.alpha_composite(art, (offset, offset))
    return canvas


def background(size):
    return Image.new("RGB", (size, size), BRAND_BG)


changed = []
for module in ("app", "bootstrap"):
    res = ROOT / module / "src/main/res"
    for density, (legacy_size, adaptive_size) in DENSITIES.items():
        d = res / f"mipmap-{density}"
        d.mkdir(parents=True, exist_ok=True)
        out = d / "ic_launcher.png"
        rgb(legacy_size).save(out, "PNG", optimize=True)
        changed.append(out)
        out = d / "ic_launcher_foreground.png"
        foreground(adaptive_size).save(out, "PNG", optimize=True)
        changed.append(out)
        out = d / "ic_launcher_background.png"
        background(adaptive_size).save(out, "PNG", optimize=True)
        changed.append(out)
# brand_logo живёт в ui (основной потребитель) и в bootstrap; в app его не дублируем.
for module in ("ui", "bootstrap"):
    logo_dir = ROOT / module / "src/main/res/drawable-nodpi"
    logo_dir.mkdir(parents=True, exist_ok=True)
    out = logo_dir / "brand_logo.png"
    rgb(256).save(out, "PNG", optimize=True)
    changed.append(out)

# 512×512 маркетинговая иконка RuStore/Play: maskable-правило 80%, фон #0B1121 целиком.
store_dir = ROOT / "app/src/main/res/drawable-nodpi"
store_dir.mkdir(parents=True, exist_ok=True)
store_icon = store_dir / "ic_launcher_playstore.png"
maskable(512).save(store_icon, "PNG", optimize=True)
changed.append(store_icon)

# Контрольный лист для отчёта/приёмки (не входит в APK).
preview_dir = ROOT / ".tooling/branding-v2"
preview_dir.mkdir(parents=True, exist_ok=True)
sheet = Image.new("RGB", (1440, 900), (5, 11, 20))
draw = ImageDraw.Draw(sheet)
tile = 360
comp = maskable(tile)
sheet.paste(comp, (40, 60))
draw.text((40, 30), "Strazh / maskable 80% / #0B1121", fill=(240, 248, 255))
# adaptive composite: background + foreground
fg = foreground(432).resize((tile, tile), Image.Resampling.LANCZOS)
bg = background(tile)
bg_rgba = bg.convert("RGBA")
bg_rgba.alpha_composite(fg)
sheet.paste(bg_rgba.convert("RGB"), (430, 60))
draw.text((430, 30), "adaptive: background + foreground", fill=(240, 248, 255))
sheet.paste(maskable(512).resize((360, 360), Image.Resampling.LANCZOS), (820, 60))
draw.text((820, 30), "ic_launcher_playstore.png 512→preview", fill=(240, 248, 255))

# legacy sizes row
x = 40
for density, (legacy, _) in DENSITIES.items():
    im = rgb(192).resize((legacy * 2, legacy * 2), Image.Resampling.LANCZOS)
    sheet.paste(im, (x, 520))
    draw.text((x, 498), f"{density} {legacy}px ×2", fill=(200, 220, 240))
    x += legacy * 2 + 28

# notification vector preview substitute: simple mask-like badge drawn from source silhouette luminance
notif = Image.new("RGB", (120, 120), (15, 25, 40))
nd = ImageDraw.Draw(notif)
nd.ellipse((22, 12, 98, 108), fill=(255, 255, 255))
nd.rounded_rectangle((28, 42, 92, 76), radius=18, fill=(15, 25, 40))
nd.rectangle((52, 62, 68, 78), fill=(15, 25, 40))
sheet.paste(notif.resize((180, 180), Image.Resampling.NEAREST), (1220, 500))
draw.text((1210, 690), "notification: mono (vector in APK)", fill=(200, 220, 240))
preview = preview_dir / "strazh-preview.png"
sheet.save(preview, "PNG", optimize=True)
changed.append(preview)

print("changed", len(changed))
for p in changed:
    print(p.relative_to(ROOT), p.stat().st_size)
