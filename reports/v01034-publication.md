# Публикация v0.10.34 (code 64) — GitHub Release, latest.json, Pages

Дата: 27.12.2026 (05:01–05:03 НСК / 2026-12-26 22:01–22:03 UTC). Основание: явное одобрение владельца **«да, одобряю публикацию v0.10.34»**.

## Результат

- **GitHub Release:** https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/tag/v0.10.34
  - tag `v0.10.34`, title `v0.10.34 (code 64)`, draft=false, prerelease=false, published_at `2026-12-26T22:01:56Z`;
  - API `releases/latest` → `v0.10.34`.
- **Asset:** `karta-opasnosti_v0.10.34_2026-12-27.apk`, **3 201 183 Б**, digest `sha256:ca9fd2f01c4a29bf4edf51a17c3a39a1c57428cd8ad838501727437375061b3a`.
  - URL: https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.34/karta-opasnosti_v0.10.34_2026-12-27.apk
- **Release notes** (`.tooling/v01034-release-notes.md`): содержат `code=64` (workflow regex подтвердил), описание серии v0.10.30–v0.10.34, тесты 283, SHA/размер APK.

## Workflow/Pages

- `update-snapshot` run **52015105521** (событие `release published`) → **success**; job `latest-manifest` success; `update` skipped.
- Auto-commit main: **`efa7edf3e69ff9b61cef91add8c40a9eabbee12c`** — `Update latest.json for verified published release`.
- `pages-build-deployment` run **52015130270** → **success**; Pages status **built**; URL https://podrivnik42.github.io/karta-opasnosti-snapshot/.
- **Pages `latest.json`:** 3141 Б, SHA-256 файла `821301ec965b5e70f69d8af0cdd3ed93ab008a2b442c80c77a13f44184f15148`;
  - `code=64`, `versionName=0.10.34`, `sha256=ca9fd2f0…1b3a`, `size_bytes=3201183`, URL = release asset;
  - notes содержат `code=64`.
- **Проверка скачивания:** APK по URL из Pages latest.json скачан: 3 201 183 Б, SHA-256 `ca9fd2f01c4a29bf4edf51a17c3a39a1c57428cd8ad838501727437375061b3a` → **verifyApkSha256=True**, `VERIFIED_OK` (`.tooling/v01034-publish-verify.log`).

## Что НЕ выполнялось

- `02_Релизы`/архив-синхронизация (Шаг 7) — отдельный шаг, не начинался.
- RuStore, push локальных коммитов, изменения исходников/APK после публикации, MS-2b — не выполнялись.
- Опубликован ровно один APK-ассет v0.10.34 (workflow требует один `*.apk`).

## Доказательства

- `.tooling/v01034-release-create.log` — URL созданного релиза, EXIT 0;
- `.tooling/v01034-release-notes.md` — release notes;
- `.tooling/v01034-release-runs1.json`, `v01034-release-runs2.json` — состояние workflow;
- `.tooling/v01034-latest-main.json` — latest.json из main;
- `.tooling/v01034-latest-pages.json` — latest.json с Pages;
- `.tooling/v01034-pages-download.apk` — скачанный по Pages URL APK (SHA совпал);
- `.tooling/v01034-publish-verify.log` — VERIFIED_OK + метаданные релиза/workflow/Pages.

## Токены

DSH `tokenUsage`, снимок seq 7153 (turn=21, steps=1061): uncached input **9 746 143** + cache read **474 795 520** + output **1 000 805** + cache write 0 = **485 542 468** за сессию №2 (накопленно; снимок до публикации).

Финальный снимок после публикации, seq 7342 (turn=22, steps=1089): uncached input **9 842 950** + cache read **491 213 952** + output **1 023 431** + cache write 0 = **502 080 333** за сессию №2 (накопленно).
