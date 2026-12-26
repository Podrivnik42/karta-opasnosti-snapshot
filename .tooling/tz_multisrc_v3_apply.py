import json
from pathlib import Path

path = Path("source_registry.json")
data = json.loads(path.read_text(encoding="utf-8"))
sources = data["sources"]

official = {s["id"] for s in sources if s["source_type"] == "official"}
lpr_network = {
    "lpr1Bryansk_alarm", "Lpr1LDPR_alarm", "lpr1Kherson_alarm",
    "lpr1_Belgorod_alarm", "lpr1_Kursk_alarm", "lpr1_LDPR_alarm",
    "lpr1_Kherson_alarm", "lpr1_Crimea_Alarm", "LPRalarm",
}
marketly_radar = {
    "radar_russia_monitor", "bplarussiaru", "radarrussiia", "radar_plus_bpla",
    "radar_ru_russiaa", "radar_moscoww", "radar_peterburg", "radar_rostovv",
    "radar_bryanskk", "radar_ru_smolensk", "radarb31",
}
web_controls = {"bplarussia_web", "maxln_web", "bplaalert_web", "bpla911_web"}
other_primary = {"BelgorodDRONE", "radar_lnr", "crimea_radar82"}

assert len(sources) == 53
for s in sources:
    sid = s["id"]
    if sid in official:
        s["role"], s["trust_score"] = "official", 70
    elif sid in lpr_network:
        s["role"], s["trust_score"] = "primary", 80
    elif sid in marketly_radar:
        s["role"], s["trust_score"] = "aggregator", 0
    elif sid == "locatorru":
        s["role"], s["trust_score"] = "aggregator", 50
    elif sid in web_controls:
        s["role"], s["trust_score"] = "control", 50
    elif sid in other_primary:
        s["role"], s["trust_score"] = "primary", 50
    else:
        raise SystemExit(f"unclassified source: {sid}")

nc_added_at = "2026-12-27T04:50:00+07:00"
sources.append({
    "id": "nc1_airports",
    "display_name": "NC-1 airports — NOTAM/статусы аэропортов",
    "network": "web",
    "url": "https://www.favt.gov.ru/",
    "regions": ["*"],
    "source_type": "official",
    "role": "control",
    "trust_score": 50,
    "layers": ["control"],
    "parser_profiles": {"control": "notam_airport_status"},
    "clear_rule": "not_applicable",
    "enabled": True,
    "poll_seconds": 21600,
    "added_at": nc_added_at,
    "first_post_at": None,
    "notes": "NC-1 airports: NOTAM/статусы аэропортов; окно сопоставления ±60 мин к событию. Только корроборация, самостоятельных событий не создаёт; парсинг — MS-5. trust_score 50 — стартовое значение control до суточного scoring.",
})
sources.append({
    "id": "nc2_map_aggregator",
    "display_name": "NC-2 map-aggregator — gdeletit.ru",
    "network": "web",
    "url": "https://gdeletit.ru/",
    "regions": ["*"],
    "source_type": "community",
    "role": "control",
    "trust_score": 50,
    "layers": ["control"],
    "parser_profiles": {"control": "map_aggregator_5min"},
    "clear_rule": "not_applicable",
    "enabled": True,
    "poll_seconds": 21600,
    "added_at": nc_added_at,
    "first_post_at": None,
    "notes": "NC-2 map-aggregator: выбран gdeletit.ru — HTML/JS с JSON fetch-клиентом (удобнее для кванта 5 мин); квант 5 мин. Только корроборация, самостоятельных событий не создаёт; парсинг — MS-5. trust_score 50 — стартовое значение control до суточного scoring.",
})
data["updated_at"] = nc_added_at
data["notes"] = (
    "Единый реестр источников TZ-MULTISRC-V3-6601 (MS-1) + волна 3 «Конвейер доверия» (27.12.2026 04:21). "
    "role: primary|official|aggregator|control; trust_score 0–100 — стартовые значения (official 70, lpr1 80, aggregators 50, marketly Radar 0; "
    "прочие community-primary 50, control 50). control/aggregator с layers=['control'] — только корроборация/контроль, самостоятельных событий не создают. "
    "runtime-проводка и суточный trust-job — последующие подшаги; верификация волны 3 не начиналась."
)
path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("sources", len(sources))
from collections import Counter
print("roles", Counter(s["role"] for s in sources))
print("trust", Counter(s["trust_score"] for s in sources))
