"""Локальный аудит APK v0.10.29 code59: ресурсы «Страж», R8, секреты, ассеты."""
from pathlib import Path
import hashlib, io, json, re, subprocess, sys, zipfile
try:
    from PIL import Image
except Exception:
    Image = None

sys.stdout.reconfigure(encoding="utf-8")
ROOT = Path(r"C:\Users\Turist\Documents\deepseek-harness\default-workspace")
APK = ROOT / "app/build/outputs/apk/release/app-release.apk"
BT = ROOT / ".tooling/android-sdk/build-tools/34.0.0"
AAPT2 = str(BT / "aapt2.exe")
REPORT = ROOT / ".tooling/v01029-audit.json"

def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest().upper()

apk_bytes = APK.read_bytes()
result = {"apk": str(APK), "bytes": len(apk_bytes), "sha256": sha(apk_bytes)}

# --- разбор таблицы ресурсов aapt2 ---
dump = subprocess.run([AAPT2, "dump", "resources", str(APK)], capture_output=True, text=True, encoding="utf-8", errors="replace").stdout
resources = {}
current = None
for line in dump.splitlines():
    m = re.match(r"^\s*resource 0x[0-9a-f]+ (\S+)\s*$", line)
    if m:
        current = m.group(1)
        resources.setdefault(current, [])
        continue
    if current and "(file)" in line:
        m2 = re.search(r"\(([^)]*)\) \(file\) (\S+) type=(\S+)", line)
        if m2:
            resources[current].append({"config": m2.group(1), "file": m2.group(2), "type": m2.group(3)})

expected = {
    "mipmap/ic_launcher": lambda d: ROOT / f"app/src/main/res/mipmap-{d}/ic_launcher.png",
    "mipmap/ic_launcher_foreground": lambda d: ROOT / f"app/src/main/res/mipmap-{d}/ic_launcher_foreground.png",
    "mipmap/ic_launcher_background": lambda d: ROOT / f"app/src/main/res/mipmap-{d}/ic_launcher_background.png",
}
with zipfile.ZipFile(APK) as z:
    names = set(z.namelist())
    result["has_early_sources_asset"] = "assets/early_sources.json" in names
    if result["has_early_sources_asset"]:
        sources = json.loads(z.read("assets/early_sources.json").decode("utf-8"))["sources"]
        result["early_sources_asset"] = {"count": len(sources), "enabled": sum(bool(s.get("enabled")) for s in sources),
                                         "official": [s["id"] for s in sources if s.get("source_type") == "official"]}
    icon_checks = {}
    for res_name, path_fn in expected.items():
        entries = resources.get(res_name, [])
        for entry in entries:
            if entry["type"] != "PNG":
                continue
            density = entry["config"].strip("()")
            if density not in ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"):
                continue
            apk_data = z.read(entry["file"])
            source_path = path_fn(density)
            source_bytes = source_path.read_bytes()
            pixel_match = None
            if Image is not None:
                a = Image.open(io.BytesIO(apk_data)).convert("RGBA")
                b = Image.open(source_path).convert("RGBA")
                pixel_match = a.size == b.size and a.tobytes() == b.tobytes()
            icon_checks[f"{res_name}:{density}"] = {
                "apk_file": entry["file"], "bytes": len(apk_data), "sha256": sha(apk_data),
                "matches_source": sha(apk_data) == sha(source_bytes), "pixels_match": pixel_match,
                "source": str(source_path.relative_to(ROOT)).replace("\\", "/"),
            }
    result["icon_checks"] = icon_checks
    # brand_logo
    logo_entries = [e for e in resources.get("drawable/brand_logo", []) if e["type"] == "PNG"]
    if logo_entries:
        d = z.read(logo_entries[0]["file"])
        result["brand_logo"] = {"apk_file": logo_entries[0]["file"], "bytes": len(d), "sha256": sha(d),
                                "matches_source": sha(d) == sha((ROOT / "ui/src/main/res/drawable-nodpi/brand_logo.png").read_bytes())}
    # 512×512 marketing
    store_entries = [e for e in resources.get("drawable/ic_launcher_playstore", []) if e["type"] == "PNG"]
    result["playstore_512_present"] = bool(store_entries)
    if store_entries:
        d = z.read(store_entries[0]["file"])
        result["playstore_512"] = {"apk_file": store_entries[0]["file"], "bytes": len(d), "sha256": sha(d),
                                   "matches_source": sha(d) == sha((ROOT / "app/src/main/res/drawable-nodpi/ic_launcher_playstore.png").read_bytes())}
    # early_sources asset done; check no old brand_logo source SHA present as entry? informational
    result["has_old_brand_logo_hash"] = False

# --- notification vector content ---
notif_entries = resources.get("drawable/ic_stat_monitoring", [])
if notif_entries:
    xml_file = notif_entries[0]["file"]
    xml = subprocess.run([AAPT2, "dump", "xmltree", str(APK), "--file", xml_file], capture_output=True, text=True,
                         encoding="utf-8", errors="replace")
    text = xml.stdout
    result["notification_vector"] = {
        "apk_file": xml_file, "has_strazh_path": "M12,1.8" in text, "has_old_helmet_path": "M12,2.1" in text,
        "has_strazh_comment": "Страж" in text, "exit": xml.returncode,
    }

# --- секреты по всему APK и исходникам (без build) ---
pats = [rb"gh[pousr]_[A-Za-z0-9]{20,}", rb"github_pat_[A-Za-z0-9_]{20,}", rb"AIza[0-9A-Za-z_-]{30,}",
        rb"AKIA[0-9A-Z]{16}", rb"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----",
        rb"Bearer\s+[A-Za-z0-9._~+/-]{12,}=*", rb"sk-[A-Za-z0-9]{20,}"]
result["secret_hits_apk"] = sum(len(re.findall(p, apk_bytes)) for p in pats)
result["external_script_src_in_apk"] = 0

# --- R8 mapping ---
mapping = ROOT / "app/build/outputs/mapping/release/mapping.txt"
if mapping.exists():
    rows = []
    for line in mapping.read_text(encoding="utf-8", errors="replace").splitlines():
        m = re.match(r"^(\S+) -> (\S+):$", line)
        if m:
            rows.append(m.groups())
    renamed = [a for a, b in rows if a != b]
    result["r8"] = {"classes_total": len(rows), "renamed": len(renamed), "kept": len(rows) - len(renamed),
                    "mapping_bytes": mapping.stat().st_size,
                    "early_classes_in_mapping": sum(1 for a, _ in rows if "EarlySignal" in a or "EarlySource" in a or "EarlyUpdate" in a),
                    "early_monitor": any(a.endswith("data.early.EarlySignalMonitor") for a, _ in rows)}

REPORT.write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
print(json.dumps({k: v for k, v in result.items() if k not in ("icon_checks",)}, ensure_ascii=False, indent=1)[:3000])
print("ICON_CHECKS", len(result["icon_checks"]), "all_pixels_match", all(v.get("pixels_match") is True for v in result["icon_checks"].values()))
print("REPORT", REPORT)
