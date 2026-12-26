"""Публикация panel-v02.html (v02.4) в Podrivnik42/karta-opasnosti-snapshot через gh CLI.
Меняется только panel-v02.html; panel.html (v01) не трогается.
"""
from pathlib import Path
import base64, json, subprocess, sys, time

ROOT = Path(r"C:\Users\Turist\Documents\deepseek-harness\default-workspace")
SRC = ROOT / ".tooling/karta-opasnosti-panel_v02.4_2026-12-26.html"
GH = r"C:\Program Files\GitHub CLI\gh.exe"
REPO = "repos/Podrivnik42/karta-opasnosti-snapshot"
PAYLOAD = ROOT / ".tooling/panel-v02-shots/publish-v024-payload.json"
MESSAGE = "Panel v02.4: early-signal layer (24/48h stats, R-SIGNAL journal, lifecycle, official link badge)"


def run(args, input_path=None):
    return subprocess.run([GH] + args, input=open(input_path, "rb") if input_path else None,
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE)


def api(method, path, payload=None):
    args = ["api", "--method", method, REPO + "/" + path]
    if payload is not None:
        PAYLOAD.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
        args += ["--input", str(PAYLOAD)]
    r = run(args)
    if r.returncode != 0:
        raise RuntimeError(f"{method} {path}: {r.stderr.decode('utf-8', 'replace')[:1200]}")
    out = r.stdout.decode("utf-8", "replace").strip()
    return json.loads(out) if out else {}


content = base64.b64encode(SRC.read_bytes()).decode("ascii")
for attempt in range(1, 6):
    ref = run(["api", REPO + "/git/ref/heads/main", "--jq", ".object.sha"])
    if ref.returncode != 0:
        raise RuntimeError(ref.stderr.decode("utf-8", "replace")[:1200])
    base = ref.stdout.decode().strip()
    print("attempt", attempt, "base", base)
    try:
        blob = api("POST", "git/blobs", {"content": content, "encoding": "base64"})
        tree = api("POST", "git/trees", {"base_tree": base, "tree": [{"path": "panel-v02.html", "mode": "100644", "type": "blob", "sha": blob["sha"]}]})
        commit = api("POST", "git/commits", {"message": MESSAGE, "tree": tree["sha"], "parents": [base]})
        newref = api("PATCH", "git/refs/heads/main", {"sha": commit["sha"], "force": False})
    except RuntimeError as e:
        print("retry after", str(e)[:500])
        time.sleep(2)
        continue
    result = {"base": base, "blob": blob["sha"], "tree": tree["sha"], "commit": commit["sha"],
              "ref": newref.get("object", {}).get("sha"), "source_sha256": __import__("hashlib").sha256(SRC.read_bytes()).hexdigest().upper(),
              "source_bytes": SRC.stat().st_size}
    (ROOT / ".tooling/v024-publish.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False))
    sys.exit(0)
print("PUBLISH_FAILED")
sys.exit(1)
