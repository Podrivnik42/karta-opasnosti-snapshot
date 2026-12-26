"""Волна 3б: публичный GET без cookies, 3 повторения на канал (только разведка)."""
import html
import json
import re
import sys
import time
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

OUT = Path(".tooling/ms3b")
OUT.mkdir(parents=True, exist_ok=True)
UA = "Python-urllib/3.13"

CHANNELS = [
    # id, label, regions, planned role, planned source_type, layers, poll, trust
    ("id5027285419_gos", "РСЧС Московская область", ["RU-MOS"], "official", "official", ["battle"], 60, 70),
    ("info_bpla_borisovka", "Оповещение БПЛА Борисовка", ["RU-BEL"], "primary", "official", ["early"], 60, 70),
    ("info_bpla_grayvoron", "Оповещение БПЛА Грайворон", ["RU-BEL"], "primary", "official", ["early"], 60, 70),
    ("CHUrazovo", "ЧС: Валуйский МО", ["RU-BEL"], "primary", "official", ["early"], 60, 70),
    ("p_volokonovka", "Район (БПЛА) Волоконовка", ["RU-BEL"], "primary", "official", ["early"], 60, 70),
    ("info_bpla_yaruga_rakitnoe", "Оповещение БПЛА Красная Яруга/Ракитное", ["RU-BEL"], "primary", "official", ["early"], 60, 70),
    ("Info_bpla_Shebekino", "Информация по БПЛА Шебекино", ["RU-BEL"], "primary", "official", ["early"], 60, 70),
    ("info_bpla_volokonovka", "Оповещение БПЛА Волоконовка", ["RU-BEL"], "primary", "official", ["early"], 60, 70),
    ("vrv_radar", "Радар ВРВ Оповещения по тылу", ["*"], "aggregator", "community", ["control"], 21600, 50),
    ("locatorru_max", "Локатор России (MAX)", ["*"], "aggregator", "community", ["control"], 21600, 50),
]
UNKNOWN = [
    ("РСЧС Татарстан", "official"),
    ("РСЧС Челябинская", "official"),
]


def fetch(url):
    at = datetime.now(timezone.utc)
    try:
        with urllib.request.urlopen(
            urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "text/html"}), timeout=40
        ) as r:
            body = r.read()
            status = r.status
            final = r.geturl()
        text = body.decode("utf-8", "replace")
        m = re.search(r"<title[^>]*>(.*?)</title>", text, re.S)
        title = html.unescape(m.group(1)).strip() if m else None
        if title and title.endswith(" в мессенджере MAX"):
            title = title[: -len(" в мессенджере MAX")]
        stamps = sorted({datetime.fromisoformat(x) for x in re.findall(r'datetime="([^"]+)"', text)}, reverse=True)
        return {
            "at_utc": at.isoformat(),
            "status": status,
            "bytes": len(body),
            "final_url": final,
            "title": title,
            "post_timestamps": [x.isoformat() for x in stamps],
        }
    except Exception as e:
        return {"at_utc": at.isoformat(), "error": f"{type(e).__name__}: {e}"}


def summarize(entry):
    reps = entry["gets"]
    now = datetime.now(timezone.utc)
    cutoff = now - timedelta(hours=72)
    stamps = sorted({s for r in reps for s in r.get("post_timestamps", [])}, reverse=True)
    in72 = [s for s in stamps if datetime.fromisoformat(s) >= cutoff]
    entry["observed_at_utc"] = now.isoformat()
    entry["statuses"] = [r.get("status") for r in reps]
    entry["stable_200"] = entry["statuses"] == [200, 200, 200]
    titles = [r.get("title") for r in reps if r.get("title")]
    entry["title"] = titles[0] if titles else None
    entry["title_is_generic_landing"] = bool(entry["title"] and entry["title"].startswith("MAX — быстрое"))
    entry["post_count_visible"] = len(stamps)
    entry["posts_last_72h"] = len(in72)
    entry["latest_post_at"] = stamps[0] if stamps else None
    entry["oldest_visible_post_at"] = stamps[-1] if stamps else None
    entry["activity"] = "живой" if in72 else "живой, пуст"
    return entry


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    result = {"wave": "3b", "observed_at_utc": datetime.now(timezone.utc).isoformat(), "channels": [], "not_verified": []}
    for cid, label, regions, role, source_type, layers, poll, trust in CHANNELS:
        url = "https://max.ru/locatorru" if cid == "locatorru_max" else f"https://max.ru/{cid}"
        gets = []
        for i in range(3):
            gets.append(fetch(url))
            if i < 2:
                time.sleep(3.0)
        entry = {"id": cid, "territory_label": label, "url": url, "region_codes": regions,
                 "role_planned": role, "source_type_planned": source_type, "layers_planned": layers,
                 "poll_planned": poll, "trust_planned": trust, "gets": gets}
        result["channels"].append(summarize(entry))
    for label, role in UNKNOWN:
        result["not_verified"].append({
            "label": label,
            "role_planned": role,
            "reason": "публичный MAX slug/URL не предоставлен; автоматический поиск по названию без входа не даёт SSR-результатов; кандидаты не подтверждены",
        })
    (OUT / "wave3b-verify.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for c in result["channels"]:
        print(c["id"], c["statuses"], "|", c["title"], "| posts72", c["posts_last_72h"], "| latest", c["latest_post_at"], "|", c["activity"])
    print("NOT_VERIFIED", result["not_verified"])


if __name__ == "__main__":
    main()
