"""Правка 17: OSM-атрибуты 28 столбовых рек → rivers_russia.json (притоки не запрашиваются)."""
from __future__ import annotations
import collections, json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RIVER = ROOT / "app/src/main/assets/rivers_russia.json"
OSM = ROOT / ".tooling/river_osm_attrs.json"
ALIAS = {"Ergun": "Аргунь", "Ertis": "Иртыш", "Bykovskaya Protoka": "Быковская протока", "Olenekskaya Protoka": "Оленёкская протока"}


def main():
    data = json.loads(OSM.read_text(encoding="utf-8"))
    by = collections.defaultdict(list)
    for el in data.get("elements", []):
        tags = el.get("tags") or {}
        by[tags.get("name", "")].append(tags)
    asset = json.loads(RIVER.read_text(encoding="utf-8"))
    enriched = 0
    for river in asset["rivers"]:
        if river.get("c") != 1:
            continue
        qname = ALIAS.get(river["n"], river["n"])
        rows = by.get(qname, [])
        if not rows:
            continue
        widths = collections.Counter(str(t.get("width")).strip() for t in rows if t.get("width"))
        waterway = collections.Counter(t.get("waterway") for t in rows if t.get("waterway"))
        boat = [str(t.get("boat", "")).lower() for t in rows]
        motor = [str(t.get("motorboat", "")).lower() for t in rows]
        navigable = True if "yes" in boat or "yes" in motor else (False if "no" in boat or "no" in motor else None)
        name_ru = next((t.get("name:ru") for t in rows if t.get("name:ru")), None)
        river["nr"] = name_ru or river["n"]
        if widths:
            river["w"] = widths.most_common(1)[0][0]
        if navigable is not None:
            river["nav"] = navigable
        if waterway:
            river["wt"] = waterway.most_common(1)[0][0]
        enriched += 1
    RIVER.write_text(json.dumps(asset, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print("enriched major", enriched, "of", sum(1 for r in asset["rivers"] if r.get("c") == 1),
          "with width", sum("w" in r for r in asset["rivers"] if r.get("c") == 1),
          "with navigable", sum("nav" in r for r in asset["rivers"] if r.get("c") == 1))


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
