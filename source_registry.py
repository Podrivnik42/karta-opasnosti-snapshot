"""Валидатор единого реестра источников TZ-MULTISRC-V3-6601 (MS-1 + волна 3 «Конвейер доверия»).

Только стандартная библиотека; runtime-коннекторы этот модуль пока не используют.
"""
from __future__ import annotations

import json
import re
import sys
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent
DEFAULT_PATH = ROOT / "source_registry.json"

ALLOWED_NETWORKS = {"tg", "max", "web"}
ALLOWED_SOURCE_TYPES = {"official", "community"}
ALLOWED_ROLES = {"primary", "official", "aggregator", "control"}
ROLE_PRIORITY = {"official": 0, "primary": 1, "aggregator": 2, "control": 3}
ALLOWED_LAYERS = {"battle", "early", "control"}
POLL_POLICY = {"official": 60, "community": 120, "control": 21600}
ID_RE = re.compile(r"^[A-Za-z0-9_]+$")
REQUIRED_FIELDS = (
    "id",
    "display_name",
    "network",
    "url",
    "regions",
    "source_type",
    "role",
    "layers",
    "parser_profiles",
    "clear_rule",
    "enabled",
    "poll_seconds",
    "added_at",
    "first_post_at",
    "trust_score",
)


def load_registry(path: Path | str = DEFAULT_PATH) -> dict:
    return json.loads(Path(path).read_text(encoding="utf-8"))


def _is_iso_or_null(value) -> bool:
    if value is None:
        return True
    if not isinstance(value, str):
        return False
    try:
        datetime.fromisoformat(value.replace("Z", "+00:00"))
        return True
    except ValueError:
        return False


def validate_registry(data: dict) -> list[str]:
    """Возвращает список ошибок; пустой список — реестр валиден."""
    errors: list[str] = []
    if not isinstance(data, dict):
        return ["registry must be a JSON object"]
    if data.get("schema_version") != 1:
        errors.append("schema_version must be 1")
    if data.get("poll_policy_seconds") != POLL_POLICY:
        errors.append(f"poll_policy_seconds must equal {POLL_POLICY}")
    if not _is_iso_or_null(data.get("updated_at")):
        errors.append("updated_at must be ISO-8601")
    sources = data.get("sources")
    if not isinstance(sources, list) or not sources:
        errors.append("sources must be a non-empty array")
        return errors

    seen_ids: set[str] = set()
    seen_urls: set[str] = set()
    all_ids = {
        e.get("id")
        for e in sources
        if isinstance(e, dict) and isinstance(e.get("id"), str)
    }
    for index, entry in enumerate(sources):
        prefix = f"sources[{index}]"
        if not isinstance(entry, dict):
            errors.append(f"{prefix} must be an object")
            continue
        for field in REQUIRED_FIELDS:
            if field not in entry:
                errors.append(f"{prefix}: missing required field {field}")
        sid = entry.get("id")
        if not isinstance(sid, str) or not ID_RE.fullmatch(sid):
            errors.append(f"{prefix}: invalid id {sid!r}")
        else:
            if sid in seen_ids:
                errors.append(f"{prefix}: duplicate id {sid}")
            seen_ids.add(sid)
            prefix = f"sources[{index}:{sid}]"
        if not isinstance(entry.get("display_name"), str) or not entry["display_name"].strip():
            errors.append(f"{prefix}: display_name must be non-empty")
        network = entry.get("network")
        if network not in ALLOWED_NETWORKS:
            errors.append(f"{prefix}: unknown network {network!r}")
        url = entry.get("url")
        if not isinstance(url, str):
            errors.append(f"{prefix}: url must be a string")
        else:
            if url in seen_urls:
                errors.append(f"{prefix}: duplicate url {url}")
            seen_urls.add(url)
            if network == "tg" and not url.startswith("https://t.me/s/"):
                errors.append(f"{prefix}: tg url must start https://t.me/s/")
            elif network == "max" and not url.startswith("https://max.ru/"):
                errors.append(f"{prefix}: max url must start https://max.ru/")
            elif network == "web" and not url.startswith(("https://", "http://")):
                errors.append(f"{prefix}: web url must be http(s)")
        regions = entry.get("regions")
        if (
            not isinstance(regions, list)
            or not regions
            or not all(isinstance(r, str) and r for r in regions)
            or ("*" in regions and len(regions) != 1)
        ):
            errors.append(f"{prefix}: regions must be non-empty list or ['*']")
        source_type = entry.get("source_type")
        role = entry.get("role")
        if source_type not in ALLOWED_SOURCE_TYPES:
            errors.append(f"{prefix}: unknown source_type {source_type!r}")
        if role not in ALLOWED_ROLES:
            errors.append(f"{prefix}: unknown role {role!r}")
        trust_score = entry.get("trust_score")
        if (
            isinstance(trust_score, bool)
            or not isinstance(trust_score, int)
            or not 0 <= trust_score <= 100
        ):
            errors.append(f"{prefix}: trust_score must be integer 0..100, got {trust_score!r}")
        if role == "official" and source_type != "official":
            errors.append(f"{prefix}: official role requires source_type=official")
        layers = entry.get("layers")
        if not isinstance(layers, list) or not layers:
            errors.append(f"{prefix}: layers must be non-empty")
            layers = []
        else:
            if any(layer not in ALLOWED_LAYERS for layer in layers):
                errors.append(f"{prefix}: unknown layer in {layers}")
            if len(set(layers)) != len(layers):
                errors.append(f"{prefix}: duplicate layer")
            if role == "control" and layers != ["control"]:
                errors.append(f"{prefix}: control role must have exactly layers=['control']")
            if role in {"primary", "official"} and (set(layers) - {"battle", "early"}):
                errors.append(f"{prefix}: {role} role may only have battle/early layers")
        parsers = entry.get("parser_profiles")
        if not isinstance(parsers, dict) or set(parsers) != set(layers):
            errors.append(f"{prefix}: parser_profiles keys must equal layers")
        elif any(not isinstance(v, str) or not v.strip() for v in parsers.values()):
            errors.append(f"{prefix}: parser_profiles values must be non-empty strings")
        if not isinstance(entry.get("clear_rule"), str) or not entry["clear_rule"].strip():
            errors.append(f"{prefix}: clear_rule must be non-empty")
        if not isinstance(entry.get("enabled"), bool):
            errors.append(f"{prefix}: enabled must be boolean")
        expected_poll = POLL_POLICY["control"] if "control" in layers else POLL_POLICY.get(source_type)
        if entry.get("poll_seconds") != expected_poll:
            errors.append(
                f"{prefix}: poll_seconds={entry.get('poll_seconds')!r}, expected {expected_poll}"
            )
        for field in ("added_at", "first_post_at"):
            if not _is_iso_or_null(entry.get(field)):
                errors.append(f"{prefix}: {field} must be ISO-8601 or null")
        aliases = entry.get("aliases", [])
        if not isinstance(aliases, list) or not all(isinstance(a, str) and a for a in aliases):
            errors.append(f"{prefix}: aliases must be list of non-empty strings")
        else:
            for alias in aliases:
                if alias in all_ids:
                    errors.append(f"{prefix}: alias {alias} collides with source id")
    return errors


def main() -> int:
    data = load_registry()
    errors = validate_registry(data)
    if errors:
        for error in errors:
            print("ERROR:", error)
        return 1
    sources = data["sources"]
    role_counts = {role: sum(e["role"] == role for e in sources) for role in ROLE_PRIORITY}
    print(
        f"OK sources={len(sources)} "
        + " ".join(f"{role}={count}" for role, count in role_counts.items())
        + f" trust_scored={sum(isinstance(e.get('trust_score'), int) for e in sources)}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
