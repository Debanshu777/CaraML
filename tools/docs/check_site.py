#!/usr/bin/env python3
"""Check the published product page, documentation, local assets and metadata."""

import gzip
from html.parser import HTMLParser
import json
from pathlib import Path
import re
import sys
from urllib.parse import unquote, urljoin, urlsplit
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
SITE = ROOT / "build/site"
BASE = "https://debanshu777.github.io/CaraML/"


class Page(HTMLParser):
    def __init__(self, path):
        super().__init__(convert_charrefs=True)
        self.ids = set()
        self.links = []
        self.meta = {}
        self.canonical = None
        self.title = ""
        self.headings = 0
        self.in_title = False
        self.in_schema = False
        self.schemas = []
        self.feed(path.read_text(encoding="utf-8"))

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "h1":
            self.headings += 1
        if attrs.get("id"):
            self.ids.add(attrs["id"])
        for key in ("href", "src", "data-src", "poster", "data-poster", "data-end"):
            if attrs.get(key):
                self.links.append(attrs[key])
        if tag in ("img", "source") and attrs.get("srcset"):
            for candidate in attrs["srcset"].split(","):
                if candidate.strip():
                    self.links.append(candidate.strip().split()[0])
        if tag == "meta":
            self.meta[attrs.get("name", attrs.get("property", ""))] = attrs.get("content", "")
        if tag == "link" and attrs.get("rel") == "canonical":
            self.canonical = attrs.get("href")
        self.in_title |= tag == "title"
        if tag == "script" and attrs.get("type") == "application/ld+json":
            self.in_schema = True
            self.schemas.append("")

    def handle_endtag(self, tag):
        if tag == "title":
            self.in_title = False
        if tag == "script":
            self.in_schema = False

    def handle_data(self, data):
        if self.in_title:
            self.title += data
        if self.in_schema:
            self.schemas[-1] += data


def main():
    if not (SITE / "index.html").is_file():
        sys.exit("Build first: python -m mkdocs build --strict")
    pages = {path: Page(path) for path in SITE.rglob("*.html")}
    errors = []
    titles = set()
    descriptions = set()
    for path, page in pages.items():
        rel = path.relative_to(SITE).as_posix()
        url = BASE + (rel[:-10] if rel.endswith("index.html") else rel)
        if rel != "404.html":
            for field in ("description", "og:title", "og:description", "og:image", "twitter:card"):
                if not page.meta.get(field):
                    errors.append(f"{rel}: missing {field}")
            if page.canonical != url:
                errors.append(f"{rel}: expected canonical {url}, got {page.canonical}")
            if not page.title or page.title in titles:
                errors.append(f"{rel}: missing or duplicate title")
            if page.meta.get("description") in descriptions:
                errors.append(f"{rel}: duplicate description")
            titles.add(page.title)
            descriptions.add(page.meta.get("description"))
        for link in page.links + [page.meta.get("og:image", "")]:
            target = urlsplit(urljoin(url, link))
            if target.scheme not in ("http", "https") or target.netloc != urlsplit(BASE).netloc:
                continue
            if not target.path.startswith("/CaraML/"):
                errors.append(f"{rel}: link escapes project base: {link}")
                continue
            local = SITE / unquote(target.path.removeprefix("/CaraML/"))
            if local.is_dir():
                local /= "index.html"
            if not local.is_file():
                errors.append(f"{rel}: missing local target {link}")
            elif target.fragment and local in pages and unquote(target.fragment) not in pages[local].ids:
                errors.append(f"{rel}: missing anchor {link}")
    home = pages[SITE / "index.html"]
    if home.meta.get("og:title") != home.title:
        errors.append("Landing page social title must match the page title")
    for anchor in ("chat-and-create-offline", "before-your-first-chat", "what-works-today",
                   "local-inference-shared-kotlin", "project-status",
                   "source-available-with-clear-commercial-terms", "features", "privacy", "models", "voice"):
        if anchor not in home.ids:
            errors.append(f"Homepage is missing #{anchor}")
    if home.headings != 1:
        errors.append("Expected one main heading on the homepage")
    for key, expected in {
        "og:url": BASE, "twitter:title": home.title, "og:description": home.meta.get("description"),
        "twitter:description": home.meta.get("description"), "twitter:image": home.meta.get("og:image"),
    }.items():
        if home.meta.get(key) != expected:
            errors.append(f"Homepage metadata mismatch for {key}")
    for link in ("docs/", "getting-started/", "landing/main.css", "landing/home.js"):
        if link not in home.links:
            errors.append(f"Landing page is missing {link}")
    for name in ("assets/type.css", "landing/main.css"):
        sheet = SITE / name
        if not sheet.is_file():
            errors.append(f"Missing stylesheet {name}")
            continue
        for match in re.finditer(r"""url\((['"]?)(.*?)\1\)""", sheet.read_text(encoding="utf-8")):
            target = match[2]
            if target.startswith("data:"):
                continue
            asset = (sheet.parent / target).resolve()
            if not asset.is_relative_to(SITE) or not asset.is_file():
                errors.append(f"{name}: missing local asset {target}")
    # Keep the production homepage free of Next hydration, including after upgrades.
    landing = SITE / "landing"
    html = (SITE / "index.html").read_text(encoding="utf-8")
    if "__NEXT_DATA__" in html or "/_next/" in html:
        errors.append("Unexpected Next runtime or asset on the static homepage")
    scripts = list(landing.glob("*.js"))
    if not any(path.name.startswith("motion-") for path in scripts):
        errors.append("Missing deferred motion module")
    js_size = sum(len(gzip.compress(path.read_bytes())) for path in scripts)
    bundle = sum(path.stat().st_size for path in landing.glob("*") if path.is_file())
    if js_size > 28 * 1024 or bundle > 760 * 1024:
        errors.append(f"Landing budget exceeded: {js_size} gzip JS bytes, {bundle} total asset bytes")
    print(f"Landing assets: {js_size:,} gzip JS bytes, {bundle:,} bytes including images and fonts.")
    for preview in (SITE / "assets/previews").glob("*"):
        if preview.stat().st_size > 320 * 1024:
            errors.append(f"Preview exceeds 320 KiB: {preview.name}")
    for family in ("bricolage_grotesque", "dm_sans"):
        if not (SITE / f"assets/fonts/{family}_OFL.txt").is_file():
            errors.append(f"Missing font license for {family}")
    schema = [json.loads(s) for s in home.schemas]
    if not any(s.get("@type") == "SoftwareSourceCode" for s in schema):
        errors.append("Homepage is missing SoftwareSourceCode structured data")
    sitemap = SITE / "sitemap.xml"
    if not sitemap.is_file():
        errors.append("Missing sitemap.xml")
    else:
        urls = {e.text for e in ET.parse(sitemap).iter() if e.tag.endswith("}loc")}
        expected = {page.canonical for path, page in pages.items() if path.name != "404.html"}
        if urls != expected:
            errors.append(f"Sitemap/canonical mismatch: {urls ^ expected}")
    search = SITE / "search/search_index.json"
    if not search.is_file():
        errors.append("Missing documentation search index")
    else:
        entries = json.loads(search.read_text(encoding="utf-8"))["docs"]
        if not any(entry["location"] == "docs/" for entry in entries):
            errors.append("Documentation overview is missing from search")
    if errors:
        sys.exit("\n".join(sorted(set(errors))))
    print(f"Checked {len(pages)} HTML pages: local links, anchors, unique metadata, schema, sitemap, and search OK.")


if __name__ == "__main__":
    main()
