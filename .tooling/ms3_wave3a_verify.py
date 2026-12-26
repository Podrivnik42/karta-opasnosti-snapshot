"""Волна 3а: публичный GET без cookies, 3 повторения на канал (только разведка)."""
import html
import json
import re
import sys
import time
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

OUT = Path(".tooling/ms3a")
OUT.mkdir(parents=True, exist_ok=True)
PY_UA = "Python-urllib/3.13"
MOBILE_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
REFERER = "https://max.ru/LPRalarm"

# 11 территориальных каналов LPRalarm: ссылки из поста https://max.ru/LPRalarm/AaJexMCkMo4
LPR = [
    ("lpralarm_crimea", "Республика Крым и Севастополь", ["RU-CR", "RU-SEV"], "DOoizVuiuVLm-zeEMPCItWCODPhdCmN4T2M6o5qoN7g"),
    ("lpralarm_krasnodar", "Краснодарский край", ["RU-KDA"], "lu_tOyS1cXp_EC9k3jXYK5NQzjg6thUNQfiDwXxVfVM"),
    ("lpralarm_rostov", "Ростовская область", ["RU-ROS"], "_CGaToFGWNErDVRtK2cpRAHfJGk0gbjQsxbQGsHH2Dk"),
    ("lpralarm_belgorod", "Белгородская область", ["RU-BEL"], "FDb4xA3Vlf08CzD9GoZRucPqSoMPdls9SfZ-AQXM9sA"),
    ("lpralarm_kursk", "Курская область", ["RU-KRS"], "dI7wzWJIZllkZv-o_I80daMfe_sTRA7au1PNkET_Ic4"),
    ("lpralarm_bryansk", "Брянская область", ["RU-BRY"], "TVZX4MwEIC4hnIQHg7lksJorO3TqrHHmw1M8YIWE5Pc"),
    ("lpralarm_orlov", "Орловская область", ["RU-ORL"], "zYPcflRPh6s0tml9QhN8xJuYRgDJGvEuU1ozKOe1hvc"),
    ("lpralarm_voronezh", "Воронежская область", ["RU-VOR"], "pvwYeO2fRto6m6MLvs2pituMfdDHmVzUqVlHVionQmU"),
    ("lpralarm_kherson_zaporozhye", "Херсонская и Запорожская области", ["RU-KHER", "RU-ZAP"], "m8G4WK26u_2bRwnse9RLm6qbeNPLtWHlpaAoR0Z9WvU"),
    ("lpralarm_lnr_dnr", "Луганская и Донецкая Народные Республики", ["RU-LNR", "RU-DNR"], "bL2xNkbH4VezLWjJG2u5dVqLuXhiqm_7oxsjX9oJPKE"),
    ("lpralarm_kharkiv", "Харьковская область", ["*"], "omXMPiTrbKEDIiH-GUImSwW6UaSyMKkwet8FXGDw8tE"),
]

OFFICIAL = [
    ("id3328480152_gos", "Владимирская область", ["RU-VLA"]),
    ("id2721208619_gos2", "Хабаровский край", ["RU-KHA"]),
    ("opovspb", "Санкт-Петербург", ["RU-SPE"]),
]


def fetch(url, ua, referer=None):
    headers = {"User-Agent": ua, "Accept": "text/html"}
    if referer:
        headers["Referer"] = referer
    at = datetime.now(timezone.utc)
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=40) as r:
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
    all_stamps = sorted({s for r in reps for s in r.get("post_timestamps", [])}, reverse=True)
    in72 = [s for s in all_stamps if datetime.fromisoformat(s) >= cutoff]
    statuses = [r.get("status") for r in reps]
    titles = [r.get("title") for r in reps if r.get("title")]
    entry["observed_at_utc"] = now.isoformat()
    entry["statuses"] = statuses
    entry["stable_200"] = statuses == [200, 200, 200]
    entry["title"] = titles[0] if titles else None
    entry["post_count_visible"] = len(all_stamps)
    entry["posts_last_72h"] = len(in72)
    entry["latest_post_at"] = all_stamps[0] if all_stamps else None
    entry["oldest_visible_post_at"] = all_stamps[-1] if all_stamps else None
    entry["activity"] = "живой" if in72 else "живой, пуст"
    return entry


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    result = {"wave": "3a", "observed_at_utc": datetime.now(timezone.utc).isoformat(), "channels": [], "not_verified": []}
    for cid, label, regions, token in LPR:
        url = f"https://max.ru/join/{token}"
        gets = []
        for i in range(3):
            gets.append(fetch(url, MOBILE_UA, REFERER))
            if i < 2:
                time.sleep(2.0)
        entry = {"id": cid, "territory_label": label, "url": url, "url_kind": "join_landing", "region_codes": regions,
                 "role_planned": "primary", "gets": gets}
        result["channels"].append(summarize(entry))
    for cid, label, regions in OFFICIAL:
        url = f"https://max.ru/{cid}"
        gets = []
        for i in range(3):
            gets.append(fetch(url, PY_UA))
            if i < 2:
                time.sleep(2.0)
        entry = {"id": cid, "territory_label": label, "url": url, "url_kind": "channel_page", "region_codes": regions,
                 "role_planned": "official", "gets": gets}
        result["channels"].append(summarize(entry))
    # Четвёртый официальный канал волны 3а — название есть в И-5, публичный slug не предоставлен.
    result["not_verified"].append({
        "label": "Оповещение Рязанская область",
        "reason": "публичный MAX slug/URL не предоставлен; автоматический поиск MAX без входа не даёт SSR-результатов; кандидаты не подтверждены",
    })
    (OUT / "wave3a-verify.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for c in result["channels"]:
        print(c["id"], c["statuses"], "|", c["title"], "| posts72", c["posts_last_72h"], "| latest", c["latest_post_at"], "|", c["activity"])
    print("NOT_VERIFIED", result["not_verified"])


if __name__ == "__main__":
    main()
