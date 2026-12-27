"""MS-3a: контрольный пересчёт corroboration на последнем полном baseline (без сети/публикации)."""
import json
import sys
from collections import Counter
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import corroboration as corr

registry = json.loads(Path("source_registry.json").read_text(encoding="utf-8"))
lookup = corr.roles_lookup(registry)
source = Path(".tooling/baseline-multisrc/snapshot_v2.json")
data = json.loads(source.read_text(encoding="utf-8"))
for event in data["events"]:
    role = corr.resolve_role(event, lookup)
    event["corroboration"] = corr.corroborate([role] if role else [])
for signal in data.get("r_signals", []):
    roles = [lookup[sid] for sid in signal.get("source_ids", []) if sid in lookup]
    if signal.get("status") == "confirmed_official":
        roles.append("official")
    signal["corroboration"] = corr.corroborate(roles)
out = Path(".tooling/ms3a/baseline-annotated-snapshot_v2.json")
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
summary = {
    "source_generated_at": data.get("generated_at"),
    "validator_errors": corr.validate_snapshot_v2(data),
    "events_strength": dict(Counter(e["corroboration"]["strength"] for e in data["events"])),
    "events_types": {",".join(k): v for k, v in Counter(tuple(e["corroboration"]["types"]) for e in data["events"]).items()},
    "r_signals_strength": dict(Counter(s["corroboration"]["strength"] for s in data.get("r_signals", []))),
    "r_signals_types": {",".join(k): v for k, v in Counter(tuple(s["corroboration"]["types"]) for s in data.get("r_signals", [])).items()},
    "r_signals_status": dict(Counter(s["status"] for s in data.get("r_signals", []))),
}
Path(".tooling/ms3a/baseline-annotation-summary.json").write_text(
    json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(summary, ensure_ascii=False))
