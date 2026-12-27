"""MS-2b/MS-2c: один живой прогон 11 включённых MAX-каналов (без публикации)."""
import json
import shutil
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import early_signals as es
import max_adapter as ma
import mchs_connector as mc

OUT = Path(".tooling/ms2-live")
shutil.rmtree(OUT, ignore_errors=True)
OUT.mkdir(parents=True)
registry = json.loads(Path("source_registry.json").read_text(encoding="utf-8"))
enabled_max = [s for s in registry["sources"] if s["network"] == "max" and s["enabled"]]
official_ids = [s["id"] for s in enabled_max if s["role"] == "official"]
district_ids = [s["id"] for s in enabled_max if s["role"] == "primary" and "early" in s["layers"]]
assert len(enabled_max) == 11 and len(official_ids) == 4 and len(district_ids) == 7, (len(enabled_max), official_ids, district_ids)

stats = ma.MaxRequestStats()
orig_fetch = ma.fetch_max_html


def fetch_with_stats(url, **kw):
    kw["stats"] = stats
    return orig_fetch(url, **kw)


ma.fetch_max_html = fetch_with_stats
started = time.perf_counter()
official_items = []
official_report = []
candidates = mc.build_candidates()
for cid in official_ids:
    items, entry = mc.scan_channel(cid, candidates[cid])
    official_items.extend(items)
    official_report.append(entry)
    print("OFFICIAL", cid, entry["status"], "posts", entry["posts"], "events", entry["events"], "active", entry["regions"])

early_cfg = json.loads(Path("early_sources.json").read_text(encoding="utf-8"))
district_sources = [s for s in early_cfg["sources"] if s["id"] in district_ids and s.get("enabled")]
filters = json.loads(Path("early_filters.json").read_text(encoding="utf-8"))
places = json.loads(Path("cities-hot-points.json").read_text(encoding="utf-8"))["cities"]
store = OUT / "early-store"
store.mkdir()
for source in district_sources:
    fresh, stored = es.collect_source(
        source, store, fetch=lambda url, sid=source["id"]: orig_fetch(url, stats=stats, channel=sid),
        sleep=time.sleep,
    )
    print("DISTRICT", source["id"], "fresh", len(fresh), "stored", len(stored))
now = datetime.now(timezone.utc)
early = es.build_from_store(store, district_sources, filters, places, official=official_items, now=now)
official_dedup = mc.dedup(official_items)
elapsed = time.perf_counter() - started
result = {
    "observed_at_utc": now.isoformat(),
    "enabled_max": [s["id"] for s in enabled_max],
    "official_channels": official_ids,
    "district_channels": district_ids,
    "official_report": official_report,
    "official_active_items": len(official_items),
    "official_dedup_items": len(official_dedup),
    "early_stats": early["stats"],
    "early_signals": len(early["r_signals"]),
    "stats": stats.summary(),
    "elapsed_seconds": round(elapsed, 3),
    "budget": ma.poll_interval_summary(len(enabled_max)),
}
(OUT / "official_snapshot.json").write_text(json.dumps(official_dedup, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(OUT / "official_report.json").write_text(json.dumps(official_report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(OUT / "r_signals_max.json").write_text(json.dumps(early, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(OUT / "run_summary.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("SUMMARY", json.dumps({k: result[k] for k in ("official_active_items", "official_dedup_items", "early_stats", "early_signals", "stats", "elapsed_seconds")}, ensure_ascii=False))
