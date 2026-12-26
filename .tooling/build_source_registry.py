"""Сборка канонического source_registry.json для TZ-MULTISRC-V3-6601 (MS-1).

Источник существующих primary-записей — mchs_connector.build_candidates() и early_sources.json.
Целевые классификации/интервалы — решения владельца и ревью Алисы 27.12.2026.
"""
from pathlib import Path
import json
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import mchs_connector as mc

OFFICIAL_SPECIAL = {"gubernator_46", "operativno31", "gusev_36", "tularegion71"}
CONTROL_TG = {"radarrussiia", "radar_plus_bpla"}
EARLY_BOTH = {"operativno31", "gubernator_46", "lpr1Bryansk_alarm"}
KNOWN_REGIONS = {
    "gubernator_46": ["RU-KRS"],
    "operativno31": ["RU-BEL"],
    "gusev_36": ["RU-VOR"],
    "tularegion71": ["RU-TUL"],
    "lpr1Bryansk_alarm": ["RU-BRY"],
    "Lpr1LDPR_alarm": ["RU-LNR", "RU-DNR"],
    "lpr1Kherson_alarm": ["RU-KHER", "RU-ZAP"],
}

early_doc = json.loads((ROOT / "early_sources.json").read_text(encoding="utf-8"))
early_by_id = {s["id"]: s for s in early_doc["sources"]}
battle = mc.build_candidates()

entries = {}
for sid, cfg in battle.items():
    if sid.startswith("mchs"):
        regions = [mc.ISO_BY_CODE[sid[4:]]]
        source_type = "official"
        parser = "mchs_single"
    else:
        regions = KNOWN_REGIONS.get(sid, ["*"])
        source_type = "official" if sid in OFFICIAL_SPECIAL else "community"
        parser = "tg_names"
    role = "control" if sid in CONTROL_TG else "primary"
    layers = ["control"] if role == "control" else ["battle"]
    if role == "primary" and sid in EARLY_BOTH:
        layers.append("early")
    parsers = {"control": "control_report"} if role == "control" else {"battle": parser}
    if role == "primary" and sid in EARLY_BOTH and sid in early_by_id:
        parsers["early"] = early_by_id[sid]["parser"]
    if role == "primary" and sid == "lpr1Bryansk_alarm":
        parsers["early"] = "lpr1"
    poll = 21600 if role == "control" else (60 if source_type == "official" else 120)
    legacy_battle_type = "official" if sid.startswith("mchs") or cfg.get("source_type") == "official" else "aggregator"
    legacy = {"battle_source": cfg["source"], "battle_source_type": legacy_battle_type}
    if sid in early_by_id:
        legacy["early_label"] = early_by_id[sid].get("label")
        legacy["early_source_type"] = early_by_id[sid].get("source_type")
    notes = []
    if sid in {"tularegion71", "gusev_36", "operativno31"}:
        notes.append("Целевой source_type=official по TZ 2.1; текущий runtime до миграции — aggregator.")
    if sid in CONTROL_TG:
        notes.append("Только контроль полноты (решение владельца 27.12); в боевую FIFO не входит. В текущем runtime ещё присутствует в боевом снапшоте — вывод при внедрении MS-3/MS-5.")
    if sid == "lpr1Bryansk_alarm":
        notes.append("Запрошенное имя lpr1_Bryansk_alarm; фактический публичный канал после переименования — lpr1Bryansk_alarm (см. mchs_connector.py). community; включается также в ранний слой по ревью Алисы.")
    if role == "primary" and source_type == "community" and sid not in {"lpr1Bryansk_alarm"} and sid not in early_by_id:
        notes.append("Текущий runtime помечает как aggregator; целевая классификация TZ 2.1 — community primary.")
    entry = {
        "id": sid,
        "display_name": cfg["source"],
        "network": "tg",
        "url": f"https://t.me/s/{sid}",
        "regions": regions,
        "source_type": source_type,
        "role": role,
        "layers": layers,
        "parser_profiles": parsers,
        "clear_rule": "not_applicable" if role == "control" else "standard_cancel_lexicon",
        "enabled": True,
        "poll_seconds": poll,
        "added_at": None,
        "first_post_at": None,
        "legacy": legacy,
    }
    if sid == "lpr1Bryansk_alarm":
        entry["aliases"] = ["lpr1_Bryansk_alarm"]
    if notes:
        entry["notes"] = " ".join(notes)
    entries[sid] = entry

for sid, src in early_by_id.items():
    if sid in entries:
        continue
    url = src["url"]
    network = "max" if "max.ru/" in url else "tg"
    regions = ["RU-KRS" if r == "RU-KUR" else r for r in src.get("regions", [])]
    st = "official" if src.get("source_type") == "official" else "community"
    entry = {
        "id": sid,
        "display_name": f"{sid} ({src.get('label', '')})",
        "network": network,
        "url": url,
        "regions": regions,
        "source_type": st,
        "role": "primary",
        "layers": ["early"],
        "parser_profiles": {"early": src.get("parser", "lpr1")},
        "clear_rule": "standard_cancel_lexicon",
        "enabled": bool(src.get("enabled", False)),
        "poll_seconds": 60 if st == "official" else 120,
        "added_at": None,
        "first_post_at": None,
        "legacy": {"early_label": src.get("label"), "early_source_type": src.get("source_type")},
    }
    if src.get("note"):
        entry["notes"] = src["note"]
    entries[sid] = entry

for sid, name, url in [
    ("locatorru", "Локатор (@locatorru)", "https://t.me/s/locatorru"),
    ("bplarussia_web", "bplarussia.ru — контроль", "https://bplarussia.ru/"),
    ("maxln_web", "app.maxln.ru (Радар России) — контроль", "https://app.maxln.ru/"),
    ("bplaalert_web", "bplaalert.ru — контроль", "https://bplaalert.ru/"),
    ("bpla911_web", "bpla911.com — контроль", "https://bpla911.com/"),
]:
    entries[sid] = {
        "id": sid,
        "display_name": name,
        "network": "tg" if sid == "locatorru" else "web",
        "url": url,
        "regions": ["*"],
        "source_type": "community",
        "role": "control",
        "layers": ["control"],
        "parser_profiles": {"control": "control_report" if sid == "locatorru" else "control_web"},
        "clear_rule": "not_applicable",
        "enabled": True,
        "poll_seconds": 21600,
        "added_at": None,
        "first_post_at": None,
        "notes": "Контрольный агрегатор (решение владельца 27.12): только сверка полноты/латентности, в боевую FIFO не входит, резервом не назначается.",
    }

doc = {
    "schema_version": 1,
    "updated_at": "2026-12-27T01:20:00+07:00",
    "notes": "Единый реестр источников TZ-MULTISRC-V3-6601 (MS-1). Целевые классификации; runtime-проводка в mchs_connector/early_signals — последующие подшаги. official > community; role=control только контроль полноты, не генерирует события ленты.",
    "poll_policy_seconds": {"official": 60, "community": 120, "control": 21600},
    "sources": list(entries.values()),
}
(ROOT / "source_registry.json").write_text(json.dumps(doc, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("wrote source_registry.json sources=", len(entries), "primary=", sum(1 for e in entries.values() if e["role"] == "primary"), "control=", sum(1 for e in entries.values() if e["role"] == "control"))
