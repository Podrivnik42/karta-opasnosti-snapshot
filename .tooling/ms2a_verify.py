"""MS-2a: разведка/верификация публичных страниц MAX (не код парсера для конвейера)."""
import argparse
import html
import json
import re
import sys
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

BASE = Path(__file__).resolve().parent / "ms2a"
PAGES = BASE / "pages"
PAGES.mkdir(parents=True, exist_ok=True)
UA = "Python-urllib/3.13"  # non-browser UA получает SSR-ленту; Chrome UA — SPA без постов


def get(url: str) -> dict:
    slug = re.sub(r"[^A-Za-z0-9_]+", "_", url.split("://", 1)[1].rstrip("/"))[:120]
    path = PAGES / (slug + ".html")
    fetched_at = datetime.now(timezone.utc).isoformat()
    try:
        req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "text/html"})
        with urllib.request.urlopen(req, timeout=35) as r:
            body = r.read()
            status = r.status
            final_url = r.geturl()
        path.write_bytes(body)
        text = body.decode("utf-8", "replace")
        title_m = re.search(r"<title[^>]*>(.*?)</title>", text, re.S)
        title = html.unescape(title_m.group(1)).strip() if title_m else None
        if title and title.endswith(" в мессенджере MAX"):
            title = title[: -len(" в мессенджере MAX")]
        posts = re.findall(r'datetime="([^"]+)"', text)
        parsed = sorted({datetime.fromisoformat(t) for t in posts}, reverse=True)
        # Organization JSON-LD provides followers/description for channel pages.
        followers = None
        description = None
        for m in re.finditer(
            r'<script[^>]*type="application/ld\+json"[^>]*>(.*?)</script>', text, re.S
        ):
            try:
                j = json.loads(m.group(1))
            except ValueError:
                continue
            if isinstance(j, dict) and j.get("@type") == "Organization":
                followers = (j.get("interactionStatistic") or {}).get("userInteractionCount")
                description = j.get("description")
        return {
            "url": url,
            "final_url": final_url,
            "http_status": status,
            "bytes": len(body),
            "fetched_at_utc": fetched_at,
            "title": title,
            "description": description,
            "followers": followers,
            "timestamps_count": len(posts),
            "latest_post_at": parsed[0].isoformat() if parsed else None,
            "oldest_visible_post_at": parsed[-1].isoformat() if parsed else None,
            "post_timestamps": [p.isoformat() for p in parsed],
            "html_file": str(path),
        }
    except Exception as e:
        return {
            "url": url,
            "fetched_at_utc": fetched_at,
            "error": f"{type(e).__name__}: {e}",
        }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("urls", nargs="*")
    ap.add_argument("--out")
    args = ap.parse_args()
    sys.stdout.reconfigure(encoding="utf-8")
    result = []
    for u in args.urls:
        r = get(u)
        result.append(r)
        if "error" in r:
            print("ERR", u, r["error"])
        else:
            print(
                r["http_status"],
                u,
                "|",
                r["title"],
                "| latest",
                r["latest_post_at"],
                "| oldest",
                r["oldest_visible_post_at"],
                "| posts",
                r["timestamps_count"],
                "| followers",
                r["followers"],
            )
    if args.out:
        Path(args.out).write_text(
            json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )


if __name__ == "__main__":
    main()
