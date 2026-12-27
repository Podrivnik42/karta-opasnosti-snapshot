# Публикация v0.10.38 (code 68) — GitHub Release, latest.json, Pages

Дата: 27.12.2026 (23:15–23:16 НСК / 16:15–16:16 UTC). Основание: явное одобрение владельца **«да, одобряю публикацию v0.10.38»**.

## Результат

- **GitHub Release:** https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/tag/v0.10.38
  - tag `v0.10.38`, title `v0.10.38 (code 68)`, draft=false, prerelease=false;
  - published_at **2026-12-27T16:15:26Z** (23:15:26 НСК);
  - API `releases/latest` → **v0.10.38**.
- **Asset:** `karta-opasnosti_v0.10.38_2026-12-27.apk`, **4 296 000 Б**, digest `sha256:cb3460d4d9b06b3431d71eef0abf9aeda67c1bb5e703fa43ac15ca29eb57808e`.
  - URL: https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.38/karta-opasnosti_v0.10.38_2026-12-27.apk
  - это ровно проверенный APK: SHA-256 **`CB3460D4D9B06B3431D71EEF0ABF9AEDA67C1BB5E703FA43AC15CA29EB57808E`**, 4 296 000 Б (совпал с `.tooling/v01038-audit.json`).
- **Release notes:** `.tooling/v01038-release-notes.md`; содержит `code=68`; описание Д-17 правок 1–5 (разрезы статистики, кликабельные зоны, скролл, скролл карточек, UI выше подписей), тесты 392, размер/SHA APK.

## Workflow/Pages

- `update-snapshot` run **52136096611** (событие release, headSha `618f148b…`, title `v0.10.38 (code 68)`) → **completed success**; job `latest-manifest` success; job `update` skipped (`.tooling/v01038-release-run-details.json`, `.tooling/v01038-release-jobs.json`).
- Auto-commit remote main: **`a86d88613ab66d752821576e01ba9a10bef3054b`** — `Update latest.json for verified published release`, 2026-12-27T16:15:39Z.
- `pages-build-deployment` run **52136126888** → **completed success**, headSha `a86d8861…` (`.tooling/v01038-pages-run-details.json`).
- **main latest.json:** 3050 Б, SHA-256 файла `A4B9EA79C41C22F41780CBEC0458680EA023653126B009D9E5CE893FFF6CC4C7`; `code=68`, `versionName=0.10.38`, `sha256=cb3460d4d9b06b3431d71eef0abf9aeda67c1bb5e703fa43ac15ca29eb57808e`, `size_bytes=4296000`, URL = release asset.
- **Pages latest.json:** https://podrivnik42.github.io/karta-opasnosti-snapshot/latest.json — 3050 Б, SHA-256 файла `A4B9EA79C41C22F41780CBEC0458680EA023653126B009D9E5CE893FFF6CC4C7`, поля совпадают с main (`.tooling/v01038-latest-main.json`, `.tooling/v01038-latest-pages.json`).
- **Проверка скачивания APK по URL из Pages latest.json:** 4 296 000 Б, SHA-256 `cb3460d4d9b06b3431d71eef0abf9aeda67c1bb5e703fa43ac15ca29eb57808e` → **VERIFY_SIZE True, VERIFY_SHA True** (`.tooling/v01038-pages-download.apk`, `.tooling/v01038-publish-verify.log`).

## Что НЕ выполнялось

- `02_Релизы` / архив-синхронизация (Шаг 7) — не начинались.
- RuStore — не выполнялся.
- push локальных коммитов — не выполнялся (remote main обновлён штатным workflow auto-commit).
- Исходники/APK после публикации не изменялись; опубликован один APK-ассет v0.10.38.

## Доказательства

- `.tooling/v01038-release-create.log` — URL созданного релиза, EXIT 0;
- `.tooling/v01038-release.json` — ответ API релиза (asset digest/size/URL, code=68 в body);
- `.tooling/v01038-release-notes.md` — release notes;
- `.tooling/v01038-release-runs1.json`, `.tooling/v01038-release-run-details.json`, `.tooling/v01038-release-jobs.json` — workflow `update-snapshot`;
- `.tooling/v01038-latest-main-api.json`, `.tooling/v01038-latest-main.json` — latest.json из main;
- `.tooling/v01038-pages-runs.json`, `.tooling/v01038-pages-run-details.json` — Pages run;
- `.tooling/v01038-latest-pages.json` — latest.json с Pages;
- `.tooling/v01038-pages-download.apk` — скачанный APK (SHA совпал);
- `.tooling/v01038-publish-verify.log` — VERIFY_SIZE/VERIFY_SHA True.
