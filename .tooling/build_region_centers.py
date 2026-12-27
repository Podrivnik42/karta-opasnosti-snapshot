"""Д-17: административные центры регионов → distance/zone до границы РФ—Украины (Д-10)."""
from __future__ import annotations
import json, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/src/main/assets/region_centers.json"
sys.path.insert(0, str(ROOT))
import border_distance as bd

CENTERS = {
    "RU-AD": "Майкоп", "RU-AL": "Горно-Алтайск", "RU-ALT": "Барнаул", "RU-AMU": "Благовещенск",
    "RU-ARK": "Архангельск", "RU-AST": "Астрахань", "RU-BA": "Уфа", "RU-BEL": "Белгород",
    "RU-BRY": "Брянск", "RU-BU": "Улан-Удэ", "RU-CE": "Грозный", "RU-CHE": "Челябинск",
    "RU-CHU": "Анадырь", "RU-CR": "Симферополь", "RU-CU": "Чебоксары", "RU-DA": "Махачкала",
    "RU-IN": "Магас", "RU-IRK": "Иркутск", "RU-IVA": "Иваново", "RU-KAM": "Петропавловск-Камчатский",
    "RU-KB": "Нальчик", "RU-KC": "Черкесск", "RU-KDA": "Краснодар", "RU-KEM": "Кемерово",
    "RU-KGD": "Калининград", "RU-KGN": "Курган", "RU-KHA": "Хабаровск", "RU-KHM": "Ханты-Мансийск",
    "RU-KIR": "Киров", "RU-KK": "Абакан", "RU-KL": "Элиста", "RU-KLU": "Калуга",
    "RU-KO": "Сыктывкар", "RU-KOS": "Кострома", "RU-KR": "Петрозаводск", "RU-KRS": "Курск",
    "RU-KYA": "Красноярск", "RU-LEN": "Гатчина", "RU-LIP": "Липецк", "RU-MAG": "Магадан",
    "RU-ME": "Йошкар-Ола", "RU-MO": "Саранск", "RU-MOS": "Красногорск", "RU-MOW": "Москва",
    "RU-MUR": "Мурманск", "RU-NEN": "Нарьян-Мар", "RU-NGR": "Великий Новгород", "RU-NIZ": "Нижний Новгород",
    "RU-NVS": "Новосибирск", "RU-OMS": "Омск", "RU-ORE": "Оренбург", "RU-ORL": "Орёл",
    "RU-PER": "Пермь", "RU-PNZ": "Пенза", "RU-PRI": "Владивосток", "RU-PSK": "Псков",
    "RU-ROS": "Ростов-на-Дону", "RU-RYA": "Рязань", "RU-SA": "Якутск", "RU-SAK": "Южно-Сахалинск",
    "RU-SAM": "Самара", "RU-SAR": "Саратов", "RU-SE": "Владикавказ", "RU-SEV": "Севастополь",
    "RU-SMO": "Смоленск", "RU-SPE": "Санкт-Петербург", "RU-STA": "Ставрополь", "RU-SVE": "Екатеринбург",
    "RU-TA": "Казань", "RU-TAM": "Тамбов", "RU-TOM": "Томск", "RU-TUL": "Тула",
    "RU-TVE": "Тверь", "RU-TY": "Кызыл", "RU-TYU": "Тюмень", "RU-UD": "Ижевск",
    "RU-ULY": "Ульяновск", "RU-VGG": "Волгоград", "RU-VLA": "Владимир", "RU-VLG": "Вологда",
    "RU-VOR": "Воронеж", "RU-YAN": "Салехард", "RU-YAR": "Ярославль", "RU-YEV": "Биробиджан",
    "RU-ZAB": "Чита", "RU-DNR": "Донецк", "RU-LNR": "Луганск", "RU-KHER": "Херсон", "RU-ZAP": "Запорожье",
}


def main():
    directory = {c["n"]: c for c in json.loads((ROOT / "app/src/main/assets/cities_russia.json").read_text(encoding="utf-8"))["cities"]}
    hot_rows = json.loads((ROOT / "app/src/main/assets/cities-hot-points.json").read_text(encoding="utf-8"))["cities"]
    segments = bd.load_boundary()
    rows = []
    for code, name in CENTERS.items():
        if code in ("RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP"):
            src = next(c for c in hot_rows if c.get("region_code") == code and c.get("name") == name)
            lat, lon = float(src["lat"]), float(src["lon"])
        else:
            src = directory[name]
            lat, lon = float(src["lat"]), float(src["lon"])
        km = bd.distance_to_border_km(lat, lon, segments)
        rows.append({"code": code, "center": name, "lat": lat, "lon": lon,
                     "distance_km": km, "zone": bd.zone_for_distance(km)})
    payload = {
        "source": "административные центры субъектов РФ; координаты — cities_russia.json / cities-hot-points.json; метрика Д-10 (РФ—Украина, OSM ODbL)",
        "license": "ODbL",
        "centers": rows,
    }
    raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8") + b"\n"
    OUT.write_bytes(raw)
    print("centers", len(rows), "bytes", len(raw))
    for code in ("RU-BEL", "RU-NVS", "RU-KGD", "RU-DNR"):
        print(next(r for r in rows if r["code"] == code))


if __name__ == "__main__":
    main()
