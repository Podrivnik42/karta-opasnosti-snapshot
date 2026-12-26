import json
import sys
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
registry_path = Path("source_registry.json")
registry = json.loads(registry_path.read_text(encoding="utf-8"))
verify = json.loads(Path(".tooling/ms3a/wave3a-verify.json").read_text(encoding="utf-8"))
existing = {s["id"] for s in registry["sources"]}

added = []
for c in verify["channels"]:
    cid = c["id"]
    if cid in existing:
        raise SystemExit(f"duplicate id {cid}")
    title = c["title"]
    if title and title.startswith("MAX — быстрое и легкое приложение"):
        continue  # не канал: общая заглавная MAX (например, недействительный join)
    if c["statuses"] != [200, 200, 200]:
        continue
    is_join = c["url_kind"] == "join_landing"
    if is_join:
        entry = {
            "id": cid,
            "display_name": title,
            "network": "max",
            "url": c["url"],
            "regions": c["region_codes"],
            "source_type": "community",
            "role": "primary",
            "trust_score": 80,
            "layers": ["early"],
            "parser_profiles": {"early": "max_html"},
            "clear_rule": "standard_cancel_lexicon",
            "enabled": False,
            "poll_seconds": 120,
            "added_at": "2026-12-27T05:25:00+07:00",
            "first_post_at": None,
            "aliases": [c["territory_label"]],
            "notes": (
                "Верифицирован волна 3а: 3×GET 200 (join-лендинг LPRalarm, title канала); "
                "0 видимых постов без вступления; активность не подтверждена (живой, пуст); "
                "источник ссылки — https://max.ru/LPRalarm/AaJexMCkMo4; парсинг/включение — отдельной командой."
            ),
        }
    else:
        entry = {
            "id": cid,
            "display_name": title,
            "network": "max",
            "url": c["url"],
            "regions": c["region_codes"],
            "source_type": "official",
            "role": "official",
            "trust_score": 70,
            "layers": ["battle"],
            "parser_profiles": {"battle": "max_html"},
            "clear_rule": "standard_cancel_lexicon",
            "enabled": False,
            "poll_seconds": 60,
            "added_at": "2026-12-27T05:25:00+07:00",
            "first_post_at": c["oldest_visible_post_at"],
            "aliases": [c["territory_label"]],
            "notes": (
                f"Верифицирован волна 3а: 3×GET 200, канал; постов за 72ч: {c['posts_last_72h']}; "
                f"последний пост: {c['latest_post_at']}; активность: {c['activity']}; включение — отдельной командой."
            ),
        }
    registry["sources"].append(entry)
    added.append(cid)

registry["updated_at"] = "2026-12-27T05:25:00+07:00"
registry["notes"] = registry["notes"].replace(
    "runtime-проводка и суточный trust-job — последующие подшаги; верификация волны 3 не начиналась.",
    "runtime-проводка и суточный trust-job — последующие подшаги; волна 3а верифицирована (см. reports/multisrc-wave3a-report.md), волна 3б — отдельный отчёт; в прод-пул каналы не включены (enabled=false).",
)
registry_path.write_text(json.dumps(registry, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("added", len(added), added)
print("total", len(registry["sources"]))
