"""MS-3a: живой локальный snapshot_v2 с corroboration (только MAX-часть, без публикации)."""
import json
import shutil
import sys
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import corroboration as corr
import early_signals as es
import mchs_connector as mc

OUT = Path(".tooling/ms3a-live")
shutil.rmtree(OUT, ignore_errors=True)
OUT.mkdir(parents=True)
registry = json.loads(Path("source_registry.json").read_text(encoding="utf-8"))
lookup = corr.roles_lookup(registry)
enabled = [s for s in registry["sources"] if s["network"] == "max" and s["enabled"]]
official_ids = [s["id"] for s in enabled if s["role"] == "official"]
district_ids = [s["id"] for s in enabled if s["role"] == "primary" and "early" in s["layers"]]
candidates = mc.build_candidates()
official_items, report = [], []
for cid in official_ids:
    items, entry = mc.scan_channel(cid, candidates[cid])
    official_items.extend(items)
    report.append(entry)
    print("OFFICIAL", cid, entry["status"], "posts", entry["posts"], "events", entry["events"], "active", entry["regions"])

early_cfg = json.loads(Path("early_sources.json").read_text(encoding="utf-8"))
filters = json.loads(Path("early_filters.json").read_text(encoding="utf-8"))
places = json.loads(Path("cities-hot-points.json").read_text(encoding="utf-8"))["cities"]
district_sources = [s for s in early_cfg["sources"] if s["id"] in district_ids and s.get("enabled")]
store = OUT / "early-store"
store.mkdir()
for source in district_sources:
    fresh, stored = es.collect_source(source, store, sleep=lambda x: None)
    print("DISTRICT", source["id"], "fresh", len(fresh), "stored", len(stored))
now = datetime.now(timezone.utc)
early = es.build_from_store(store, district_sources, filters, places, official=official_items, now=now)
dedup_items = mc.dedup(official_items, role_lookup=lookup)
legacy_items = [{k: v for k, v in e.items() if k != "corroboration"} for e in dedup_items]
enriched = {"schema_version": 2, "generated_at": early["generated_at"], "events": dedup_items,
            "r_signals": early["r_signals"], "stats": early["stats"]}
errors = corr.validate_snapshot_v2(enriched)
r_errors = [err for i, s in enumerate(early["r_signals"])
            for err in corr.validate_corroboration(s.get("corroboration"))]
(OUT / "snapshot.json").write_text(json.dumps(legacy_items, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(OUT / "snapshot_v2.json").write_text(json.dumps(enriched, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(OUT / "r_signals.json").write_text(json.dumps(early, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(OUT / "official_report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
summary = {
    "observed_at_utc": now.isoformat(),
    "enabled_max": [s["id"] for s in enabled],
    "official_report": report,
    "official_active_events": len(dedup_items),
    "legacy_has_corroboration": any("corroboration" in e for e in legacy_items),
    "validator_errors": errors,
    "r_signal_validator_errors": r_errors,
    "events_strength": dict(Counter(e["corroboration"]["strength"] for e in dedup_items)),
    "events_types": {",".join(k): v for k, v in Counter(tuple(e["corroboration"]["types"]) for e in dedup_items).items()},
    "r_signals_strength": dict(Counter(s["corroboration"]["strength"] for s in early["r_signals"])),
    "r_signals_types": {",".join(k): v for k, v in Counter(tuple(s["corroboration"]["types"]) for s in early["r_signals"]).items()},
    "r_signals_status": dict(Counter(s["status"] for s in early["r_signals"])),
    "early_stats": early["stats"],
}
(OUT / "run_summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("SUMMARY", json.dumps({k: summary[k] for k in ("official_active_events", "validator_errors", "r_signal_validator_errors", "events_strength", "r_signals_strength", "r_signals_status")}, ensure_ascii=False))
