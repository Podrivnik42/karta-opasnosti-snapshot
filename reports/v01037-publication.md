# Публикация v0.10.37 (code 67) — GitHub Release, latest.json, Pages

Дата: 27.12.2026 (21:15–21:16 НСК / 14:15–14:16 UTC). Основание: явное одобрение владельца **«да, одобряю публикацию v0.10.37»**.

## Результат

- **GitHub Release:** https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/tag/v0.10.37
  - tag `v0.10.37`, title `v0.10.37 (code 67)`, draft=false, prerelease=false;
  - published_at **2026-12-27T14:15:47Z** (21:15:47 НСК);
  - API `releases/latest` → **v0.10.37**.
- **Asset:** `karta-opasnosti_v0.10.37_2026-12-27.apk`, **4 276 592 Б**, digest `sha256:a5d088f874daa56bfe48a0d54583cb0829b2f503dce66c46eea9774dede1716c`.
  - URL: https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.37/karta-opasnosti_v0.10.37_2026-12-27.apk
  - это ровно проверенный APK приёмки: SHA-256 **`A5D088F874DAA56BFE48A0D54583CB0829B2F503DCE66C46EEA9774DEDE1716C`**, 4 276 592 Б (совпал с `.tooling/v01037-audit.json`).
- **Release notes:** `.tooling/v01037-release-notes.md`; содержит `code=67`; описание правок 14–17 (карточка города, трассы к НП, границы городов 516+2157, реки, UTM/высота), тесты 384, размер/SHA APK.

## Workflow/Pages

- `update-snapshot` run **52121300449** (событие release, headSha `1a7bd798…`, title `v0.10.37 (code 67)`) → **completed success**; job `latest-manifest` success; job `update` skipped (`.tooling/v01037-release-run-details.json`, `.tooling/v01037-release-jobs.json`).
- Auto-commit remote main: **`01ae538fd22caed8347dc300cf0a480f2b6ebaf3`** — `Update latest.json for verified published release`, 2026-12-27T14:15:59Z.
- `pages-build-deployment` run **52121324689** → **completed success**, headSha `01ae538f…` (`.tooling/v01037-pages-run-details.json`).
- **main latest.json:** 3212 Б, SHA-256 файла `EA69BFF630160CA3A72C2DC1EAE284E76D1C2967383E2F517936E3846F49FD1B`; `code=67`, `versionName=0.10.37`, `sha256=a5d088f874daa56bfe48a0d54583cb0829b2f503dce66c46eea9774dede1716c`, `size_bytes=4276592`, URL = release asset.
- **Pages latest.json:** https://podrivnik42.github.io/karta-opasnosti-snapshot/latest.json — 3212 Б, SHA-256 файла `EA69BFF630160CA3A72C2DC1EAE284E76D1C2967383E2F517936E3846F49FD1B`, поля совпадают с main (`.tooling/v01037-latest-main.json`, `.tooling/v01037-latest-pages.json`).
- **Проверка скачивания APK по URL из Pages latest.json:** 4 276 592 Б, SHA-256 `a5d088f874daa56bfe48a0d54583cb0829b2f503dce66c46eea9774dede1716c` → **VERIFY_SIZE True, VERIFY_SHA True** (`.tooling/v01037-pages-download.apk`, `.tooling/v01037-publish-verify.log`).

## Что НЕ выполнялось

- `02_Релизы` / архив-синхронизация (Шаг 7) — не начинались.
- RuStore — не выполнялся.
- push локальных коммитов — не выполнялся (remote main обновлён штатным workflow auto-commit).
- Исходники/APK после публикации не изменялись; опубликован один APK-ассет v0.10.37.

## Доказательства

- `.tooling/v01037-release-create.log` — URL созданного релиза, EXIT 0;
- `.tooling/v01037-release.json` — ответ API релиза (asset digest/size/URL, code=67 в body);
- `.tooling/v01037-release-notes.md` — release notes;
- `.tooling/v01037-release-runs1.json`, `.tooling/v01037-release-run-details.json`, `.tooling/v01037-release-jobs.json` — workflow `update-snapshot`;
- `.tooling/v01037-latest-main-api.json`, `.tooling/v01037-latest-main.json` — latest.json из main;
- `.tooling/v01037-pages-runs.json`, `.tooling/v01037-pages-run-details.json` — Pages runs;
- `.tooling/v01037-latest-pages.json` — latest.json с Pages;
- `.tooling/v01037-pages-download.apk` — скачанный APK (SHA совпал);
- `.tooling/v01037-publish-verify.log` — VERIFY_SIZE/VERIFY_SHA True.
