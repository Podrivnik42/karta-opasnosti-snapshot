# Публикация v0.10.35 (code 65) — GitHub Release, latest.json, Pages

Дата: 27.12.2026 (17:45–17:48 НСК / 10:45–10:48 UTC). Основание: явное одобрение владельца **«да, одобряю публикацию v0.10.35»**.

## Результат

- **GitHub Release:** https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/tag/v0.10.35
  - tag `v0.10.35`, title `v0.10.35 (code 65)`, draft=false, prerelease=false;
  - published_at **2026-12-27T10:45:12Z** (17:45:12 НСК);
  - API `releases/latest` → **`v0.10.35`**.
- **Asset:** `karta-opasnosti_v0.10.35_2026-12-27.apk`, **3 297 910 Б**, digest `sha256:af54b278e079ad50e8c5d8fb510e468f7d78b38e2a61d8d0370cbe21cec69ada`.
  - URL: https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.35/karta-opasnosti_v0.10.35_2026-12-27.apk
  - это ровно проверенный APK приёмки: SHA-256 **`AF54B278E079AD50E8C5D8FB510E468F7D78B38E2A61D8D0370CBE21CEC69ADA`**, 3 297 910 Б (совпал с `.tooling/v01035-audit.json`).
- **Release notes** (`.tooling/v01035-release-notes.md`): код `code=65` (workflow regex подтвердил), описание серии v0.10.35 (трассы, выбранная трасса, corroboration, правки 1–8), тесты 308, размер/SHA APK.

## Workflow/Pages

- `update-snapshot` run **52096851206** (событие `release published`, headSha `bcc78328…`) → **success**; job `latest-manifest` success; job `update` skipped.
- Auto-commit remote main: **`d5dfa8b34bfe346e10fc3f736d6e6602c1f6a9ee`** — `Update latest.json for verified published release`.
- `pages-build-deployment` run **52096880403** → **success** (headSha `d5dfa8b34bfe346e10fc3f736d6e6602c1f6a9ee`); Pages URL https://podrivnik42.github.io/karta-opasnosti-snapshot/.
- **Pages `latest.json`:** 3818 Б, SHA-256 файла `76639a9f08606f9a4ac7e28d6bf126372be0f9e5af638dd0dbb5c45033ea6061`;
  - `code=65`, `versionName=0.10.35`, `sha256=af54b278e079ad50e8c5d8fb510e468f7d78b38e2a61d8d0370cbe21cec69ada`, `size_bytes=3297910`, URL = release asset;
  - notes содержат `code=65`; поля main `latest.json` и Pages `latest.json` совпадают (main сохранён локально в UTF-16 после PowerShell-редиректа — декодирован и сверён).
- **Проверка скачивания:** APK по URL из Pages latest.json скачан: 3 297 910 Б, SHA-256 `af54b278e079ad50e8c5d8fb510e468f7d78b38e2a61d8d0370cbe21cec69ada` → `VERIFY_SIZE True`, `VERIFY_SHA True` (`.tooling/v01035-publish-verify.log`, `.tooling/v01035-pages-download.apk`).

## Что НЕ выполнялось

- `02_Релизы`/архив-синхронизация (Шаг 7) — отдельный шаг, не начинался.
- RuStore, push локальных коммитов, изменения исходников/APK после публикации — не выполнялись.
- Опубликован ровно один APK-ассет v0.10.35 (workflow требует один `*.apk`).

## Доказательства

- `.tooling/v01035-release-create.log` — URL созданного релиза, EXIT 0;
- `.tooling/v01035-release-notes.md` — release notes;
- `.tooling/v01035-release.json` — ответ API релиза (asset digest/size/URL, code=65 в body);
- `.tooling/v01035-release-runs1.json`, `.tooling/v01035-release-run-details.json` — workflow `update-snapshot` и job’ы;
- `.tooling/v01035-autocommit.json` — auto-commit main;
- `.tooling/v01035-pages-runs1.json`, `.tooling/v01035-pages-runs2.json` — Pages runs;
- `.tooling/v01035-latest-main.json` — latest.json из main;
- `.tooling/v01035-latest-pages.json` — latest.json с Pages;
- `.tooling/v01035-pages-download.apk` — скачанный по Pages URL APK (SHA совпал);
- `.tooling/v01035-publish-verify.log` — VERIFY_SIZE/VERIFY_SHA True + метаданные.
