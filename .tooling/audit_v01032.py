"""Локальный аудит APK v0.10.30 code60: R8/mapping, секреты, наличие ключевых early-классов."""
from pathlib import Path
import hashlib
import json
import re
import subprocess
import sys
import zipfile

sys.stdout.reconfigure(encoding="utf-8")
ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / "app/build/outputs/apk/release/app-release.apk"
REPORT = ROOT / ".tooling/v01032-audit.json"
GIT = ROOT / ".tooling/mingit/cmd/git.exe"

def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest().upper()

apk_bytes = APK.read_bytes()
result = {"apk": str(APK), "bytes": len(apk_bytes), "sha256": sha(apk_bytes)}

pats = [
    rb"gh[pousr]_[A-Za-z0-9]{20,}", rb"github_pat_[A-Za-z0-9_]{20,}",
    rb"AIza[0-9A-Za-z_-]{30,}", rb"AKIA[0-9A-Z]{16}",
    rb"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----",
    rb"Bearer\s+[A-Za-z0-9._~+/-]{12,}=*", rb"sk-[A-Za-z0-9]{20,}",
]
result["secret_hits_apk"] = sum(len(re.findall(p, apk_bytes)) for p in pats)

tracked = subprocess.run([str(GIT), "ls-files"], cwd=ROOT, capture_output=True).stdout.decode("utf-8", "replace").splitlines()
source_hits = 0
bad_files = []
for rel in tracked:
    p = ROOT / rel
    try:
        b = p.read_bytes()
    except OSError:
        continue
    n = sum(len(re.findall(pat, b)) for pat in pats)
    if n:
        source_hits += n
        bad_files.append((rel, n))
result["tracked_files"] = len(tracked)
result["secret_hits_tracked_source"] = source_hits
result["secret_files_source"] = bad_files[:20]

mapping = ROOT / "app/build/outputs/mapping/release/mapping.txt"
mapping_text = mapping.read_text(encoding="utf-8", errors="replace")
rows = []
for line in mapping_text.splitlines():
    m = re.match(r"^(\S+) -> (\S+):$", line)
    if m:
        rows.append(m.groups())
renamed = [a for a, b in rows if a != b]
names = [a for a, _ in rows]
result["r8"] = {
    "classes_total": len(rows),
    "renamed": len(renamed),
    "kept": len(rows) - len(renamed),
    "mapping_bytes": mapping.stat().st_size,
    "early_classes_in_mapping": sum(1 for a in names if "Early" in a),
    "early_monitor": any(a.endswith("data.early.EarlySignalMonitor") for a in names),
    "early_banner_controller": any(a.endswith("ui.alerts.EarlyBannerController") for a in names),
    "early_notification_log_methods": "EarlyNotificationLog.sync" in mapping_text,
}
with zipfile.ZipFile(APK) as z:
    names_in_zip = set(z.namelist())
    result["has_early_sources_asset"] = "assets/early_sources.json" in names_in_zip
    result["has_manifest"] = "AndroidManifest.xml" in names_in_zip

REPORT.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(result, ensure_ascii=False, indent=2))
