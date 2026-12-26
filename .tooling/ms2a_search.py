"""MS-2a: только поисковая разведка публичных ссылок MAX (без парсера/интеграции)."""
import argparse
import hashlib
import html
import json
import re
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

OUT = Path(__file__).resolve().parent / "ms2a" / "search"
OUT.mkdir(parents=True, exist_ok=True)
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124 Safari/537.36"


def fetch_ddg(query: str) -> list[dict]:
    key = hashlib.sha256(query.encode("utf-8")).hexdigest()[:16]
    path = OUT / f"{key}.html"
    if path.exists():
        body = path.read_text(encoding="utf-8", errors="replace")
    else:
        url = "https://html.duckduckgo.com/html/?q=" + urllib.parse.quote(query)
        req = urllib.request.Request(
            url, headers={"User-Agent": UA, "Accept-Language": "ru-RU,ru;q=0.9"}
        )
        with urllib.request.urlopen(req, timeout=40) as r:
            body = r.read().decode("utf-8", "replace")
        path.write_text(body, encoding="utf-8")
        time.sleep(2.0)
    results = []
    # DDG HTML: <a rel="nofollow" class="result__a" href="...">title</a>
    pattern = re.compile(
        r'<a[^>]+class="result__a"[^>]+href="([^"]+)"[^>]*>(.*?)</a>', re.S
    )
    for href, title_html in pattern.findall(body):
        href = html.unescape(href)
        if "uddg=" in href:
            m = re.search(r"[?&]uddg=([^&]+)", href)
            if m:
                href = urllib.parse.unquote(m.group(1))
        title = html.unescape(re.sub(r"<[^>]+>", "", title_html)).strip()
        results.append({"title": title, "url": href})
    return results


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("queries", nargs="*")
    ap.add_argument("--file")
    ap.add_argument("--json", action="store_true")
    args = ap.parse_args()
    sys.stdout.reconfigure(encoding="utf-8")
    queries = list(args.queries)
    if args.file:
        queries += [
            line.strip()
            for line in Path(args.file).read_text(encoding="utf-8").splitlines()
            if line.strip()
        ]
    for q in queries:
        try:
            rs = fetch_ddg(q)
        except Exception as e:
            print("\nQUERY:", q, "ERROR", repr(e))
            continue
        print("\nQUERY:", q, "results:", len(rs))
        if args.json:
            print(json.dumps(rs, ensure_ascii=False))
        else:
            for r in rs[:12]:
                print(" -", r["title"][:140], "|", r["url"])


if __name__ == "__main__":
    main()
