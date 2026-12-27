import json
import sys
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
OFFICIAL = ["id5027285419_gos", "id3328480152_gos", "opovspb", "id2721208619_gos2"]
DISTRICT = ["info_bpla_borisovka", "info_bpla_grayvoron", "CHUrazovo", "p_volokonovka",
            "info_bpla_yaruga_rakitnoe", "Info_bpla_Shebekino", "info_bpla_volokonovka"]

reg_path = Path("source_registry.json")
reg = json.loads(reg_path.read_text(encoding="utf-8"))
by_id = {s["id"]: s for s in reg["sources"]}
for sid in OFFICIAL + DISTRICT:
    if sid not in by_id:
        raise SystemExit(f"missing {sid}")
    by_id[sid]["enabled"] = True
for sid in OFFICIAL:
    assert by_id[sid]["role"] == "official" and "battle" in by_id[sid]["layers"]
for sid in DISTRICT:
    assert by_id[sid]["role"] == "primary" and by_id[sid]["layers"] == ["early"]
needle = "MS-2b: не включается в сбор — join-лендинг без публичных постов"
for s in reg["sources"]:
    if s["id"].startswith("lpralarm_") and not s["enabled"] and needle not in s.get("notes", ""):
        s["notes"] = s.get("notes", "") + " " + needle + "; остаётся «картой источников» до решения MS-5/фазы 2."
reg["updated_at"] = "2026-12-27T11:45:00+07:00"
reg["notes"] = reg.get("notes", "") + (
    " MS-2b: включены 4 official MAX (battle) + 7 районных MAX Белгородской (primary/early); "
    "LPRalarm join-каналы остаются enabled=false (join-заглушки без постов). "
    "Публикуемый снапшот/пуш — отдельной командой владельца."
)
reg_path.write_text(json.dumps(reg, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

early_path = Path("early_sources.json")
early = json.loads(early_path.read_text(encoding="utf-8"))
existing = {s["id"] for s in early["sources"]}
for sid in DISTRICT:
    if sid in existing:
        continue
    s = by_id[sid]
    early["sources"].append({
        "id": sid,
        "url": s["url"],
        "label": "Белгородская область",
        "regions": s["regions"],
        "enabled": True,
        "parser": "max_html",
        "source_type": "official",
        "role": "primary",
        "source": s["display_name"],
    })
early_path.write_text(json.dumps(early, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("enabled MAX", len(OFFICIAL) + len(DISTRICT), "early sources", len(early["sources"]))
