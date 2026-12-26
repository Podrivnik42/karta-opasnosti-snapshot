import json
import sys
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
registry_path = Path("source_registry.json")
registry = json.loads(registry_path.read_text(encoding="utf-8"))
verify = json.loads(Path(".tooling/ms3b/wave3b-verify.json").read_text(encoding="utf-8"))
existing = {s["id"] for s in registry["sources"]}

added = []
for c in verify["channels"]:
    cid = c["id"]
    if cid in existing:
        raise SystemExit(f"duplicate id {cid}")
    if c["statuses"] != [200, 200, 200] or c.get("title_is_generic_landing"):
        continue
    title = c["title"]
    role = c["role_planned"]
    layers = c["layers_planned"]
    source_type = c["source_type_planned"]
    if role == "official":
        fields = {
            "source_type": "official", "role": "official", "trust_score": 70,
            "layers": ["battle"], "parser_profiles": {"battle": "max_html"},
            "poll_seconds": 60, "clear_rule": "standard_cancel_lexicon",
        }
    elif role == "primary":
        fields = {
            "source_type": "official", "role": "primary", "trust_score": 70,
            "layers": ["early"], "parser_profiles": {"early": "max_html"},
            "poll_seconds": 60, "clear_rule": "standard_cancel_lexicon",
        }
    elif role == "aggregator":
        fields = {
            "source_type": "community", "role": "aggregator", "trust_score": 50,
            "layers": ["control"], "parser_profiles": {"control": "max_html"},
            "poll_seconds": 21600, "clear_rule": "not_applicable",
        }
    else:
        raise SystemExit(f"unexpected role {role}")
    entry = {
        "id": cid,
        "display_name": title,
        "network": "max",
        "url": c["url"],
        "regions": c["region_codes"],
        **fields,
        "enabled": False,
        "added_at": "2026-12-27T05:35:00+07:00",
        "first_post_at": c["oldest_visible_post_at"],
        "aliases": [c["territory_label"]],
        "notes": (
            f"Верифицирован волна 3б: 3×GET 200, канал; постов за 72ч: {c['posts_last_72h']}; "
            f"последний пост: {c['latest_post_at']}; активность: {c['activity']}; "
            + ("только корроборация/контроль, самостоятельных событий не создаёт; " if role == "aggregator" else "")
            + "включение — отдельной командой."
        ),
    }
    registry["sources"].append(entry)
    added.append(cid)

registry["updated_at"] = "2026-12-27T05:35:00+07:00"
registry["notes"] = registry["notes"].replace(
    "волна 3а верифицирована (см. reports/multisrc-wave3a-report.md), волна 3б — отдельный отчёт;",
    "волна 3а верифицирована (reports/multisrc-wave3a-report.md), волна 3б верифицирована (reports/multisrc-wave3b-report.md);",
)
registry_path.write_text(json.dumps(registry, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("added", len(added), added)
print("total", len(registry["sources"]))
