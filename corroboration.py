"""Схема и расчёт гетерогенной корроборации TZ-MULTISRC-V3 (волна 3, И-2).

Только стандартная библиотека; runtime-снапшоты подключают слой отдельным подшагом.
"""
from __future__ import annotations

ALLOWED_ROLES = ("official", "primary", "aggregator", "control")
ALLOWED_STRENGTHS = {"strong", "weak", "none"}


def corroborate(roles) -> dict:
    """Возвращает объект corroboration по ролям источников события.

    Повторы одной роли (эхо-агрегаторы) не усиливают подтверждение.
    """
    unknown = [role for role in roles if role not in ALLOWED_ROLES]
    if unknown:
        raise ValueError(f"unknown corroboration role(s): {unknown!r}")
    types = sorted(set(roles), key=ALLOWED_ROLES.index)
    role_set = set(types)
    if len(types) >= 2 and "official" in role_set:
        strength = "strong"
    elif len(types) >= 2:
        strength = "weak"
    else:
        strength = "none"
    return {"types": types, "strength": strength}


def validate_corroboration(value) -> list[str]:
    errors: list[str] = []
    if not isinstance(value, dict):
        return ["corroboration must be an object"]
    if set(value) != {"types", "strength"}:
        errors.append("corroboration must contain exactly types and strength")
    types = value.get("types")
    if not isinstance(types, list) or not types:
        errors.append("corroboration.types must be a non-empty array")
        return errors
    if any(not isinstance(role, str) or role not in ALLOWED_ROLES for role in types):
        errors.append(f"corroboration.types contains unknown roles: {types!r}")
        return errors
    if len(types) != len(set(types)):
        errors.append("corroboration.types must not repeat a role")
    strength = value.get("strength")
    if strength not in ALLOWED_STRENGTHS:
        errors.append(f"corroboration.strength must be one of {sorted(ALLOWED_STRENGTHS)}, got {strength!r}")
        return errors
    expected = corroborate(types)["strength"]
    if strength != expected:
        errors.append(f"corroboration.strength={strength!r}, expected {expected!r} for types={types!r}")
    return errors


def validate_snapshot_v2(data) -> list[str]:
    """Минимальная схема snapshot_v2 с обязательным corroboration у каждого события."""
    errors: list[str] = []
    if not isinstance(data, dict):
        return ["snapshot_v2 must be an object"]
    if data.get("schema_version") != 2:
        errors.append("snapshot_v2.schema_version must be 2")
    if not isinstance(data.get("generated_at"), str) or not data["generated_at"]:
        errors.append("snapshot_v2.generated_at must be a non-empty string")
    events = data.get("events")
    if not isinstance(events, list):
        errors.append("snapshot_v2.events must be an array")
        return errors
    for index, event in enumerate(events):
        prefix = f"events[{index}]"
        if not isinstance(event, dict):
            errors.append(f"{prefix} must be an object")
            continue
        if "sources_count" in event:
            errors.append(f"{prefix}: sources_count is replaced by corroboration")
        if "corroboration" not in event:
            errors.append(f"{prefix}: missing corroboration")
            continue
        for error in validate_corroboration(event["corroboration"]):
            errors.append(f"{prefix}.corroboration: {error}")
    return errors
