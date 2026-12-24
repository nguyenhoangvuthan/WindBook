#!/usr/bin/env python3
"""Finds the EPUBs in a library that pdftohtml made from a PDF, and sorts links to them into a folder.

    survey.py LIBRARY OUT [--jobs N]

The library is only read. OUT gets one folder of symbolic links per group and `books.csv`; it names books, so
keep it out of git. The faults are counted by `flow`, taken from the app's own ConvertedPdf.kt and run by node,
so the numbers are what the reader repairs. Books with the same content are listed once.
"""
import argparse, csv, hashlib, html, json, os, re, subprocess, sys, tempfile, zipfile
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

SOURCE = Path(__file__).parents[2] / "reader/src/main/kotlin/dev/kent/windbook/reader/ConvertedPdf.kt"
MARKER = "converted-pdf-survey"
HEAVY, MEDIUM = "1-nang", "2-vua"
GROUPS = {HEAVY: 150, MEDIUM: 50, "3-nhe": 0}
OTHER = "4-nguon-khac-can-xem"
RUNNER = """
const flow=require(process.argv[2]),lines=require('fs').readFileSync(0,'utf8').split('\\n').filter(Boolean);
for(const line of lines){const b=JSON.parse(line),r={i:b.i,p:0,join:0,page:0,contents:0,cells:0};
 for(const t of b.c)flow(t).forEach((m,i)=>{if(t[i])r.p++;if(m==='join'||m==='tight')r.join++;else if(m==='page'||m==='gap')r.page++;
  else if(m==='start')r.contents++;else if(m==='cell'||m==='cells')r.cells++;});
 console.log(JSON.stringify(r));}
"""


def flow_source(kotlin: str) -> str:
    code = kotlin[kotlin.index("function flow("):kotlin.index("// end of flow")]
    return code.replace("${'$'}", "$") + "\nmodule.exports=flow;\n"


def paragraphs(page: str) -> list:
    """Texts of the paragraphs in order; None where something else stands between two of them."""
    page = re.sub(r"<(table|pre|li)\b.*?</\1>", "<hr/>", page, flags=re.S | re.I)
    rows = []
    for m in re.finditer(r"<p\b[^>]*?(?:/>|>(.*?)</p>)|<(?!/?(?:p|a|span|b|i|em|strong)\b)[a-z][^>]*>|</(?:div|blockquote|section|body)>", page, re.S | re.I):
        if m.group(0)[:2].lower() == "<p":
            inner = m.group(1) or ""
            picture = re.search(r"<(img|svg)\b", inner, re.I)
            rows.append(None if picture else re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", "", inner))).strip())
        elif rows and rows[-1] is not None:
            rows.append(None)
    return rows


def digest(path: Path) -> str:
    with open(path, "rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def read(path: Path):
    try:
        with zipfile.ZipFile(path) as z:
            pages = [z.read(n).decode("utf-8", "replace") for n in z.namelist() if n.lower().endswith((".html", ".xhtml", ".htm"))]
    except (OSError, zipfile.BadZipFile, RuntimeError, NotImplementedError, EOFError) as e:
        return None, [], type(e).__name__
    made = any(re.search(r"<meta\b[^>]*content=[\"']pdftohtml", p[:3000], re.I) for p in pages)
    return made, [paragraphs(p) for p in pages], ""


def count(job):
    script, paths = job
    books, lines = [], []
    for i, path in enumerate(paths):
        made, chapters, error = read(path)
        books.append(dict(path=path, converted=made, error=error))
        lines.append(json.dumps(dict(i=i, c=chapters)))
    out = subprocess.run(["node", script + "/run.js", script + "/flow.js"], input="\n".join(lines), text=True, capture_output=True, check=True).stdout
    for line in out.splitlines():
        r = json.loads(line)
        books[r.pop("i")].update(r)
    return books


def group(book) -> str | None:
    if book["error"] or not book["p"]:
        return None
    if book["converted"]:
        return next(name for name, least in GROUPS.items() if book["rate"] >= least)
    return OTHER if book["join"] >= 20 and book["join"] * 1000 / book["p"] >= 10 else None


def stem(path: Path) -> str:
    return re.sub(r"[\W_]+", " ", path.stem).strip().lower()


def main():
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("library", type=Path)
    a.add_argument("out", type=Path)
    a.add_argument("--jobs", type=int, default=6)
    o = a.parse_args()
    library, out = o.library.resolve(), o.out.absolute()
    if out.resolve().is_relative_to(library):
        sys.exit("OUT must be outside the library")
    if out.exists() and any(out.iterdir()) and not (out / ("." + MARKER)).exists():
        sys.exit(f"{out} holds something else; give a new folder")
    # The shortest path wins when the same book is there twice.
    files = sorted((p for p in library.rglob("*") if p.suffix.lower() == ".epub" and p.is_file()), key=lambda p: (p.relative_to(library).parts[0] in ("en", "vi"), str(p)))
    pdfs = {}
    for p in library.rglob("*"):
        if p.suffix.lower() == ".pdf":
            pdfs.setdefault(stem(p), p)
    with tempfile.TemporaryDirectory() as tmp, ProcessPoolExecutor(o.jobs) as pool:
        Path(tmp, "flow.js").write_text(flow_source(SOURCE.read_text()))
        Path(tmp, "run.js").write_text(RUNNER)
        unique = list({d: p for d, p in reversed(list(zip(pool.map(digest, files, chunksize=16), files)))}.values())[::-1]
        books = [b for part in pool.map(count, [(tmp, unique[i:i + 12]) for i in range(0, len(unique), 12)]) for b in part]
    for b in books:
        b["rate"] = 0 if b["error"] or not b["p"] else round((b["join"] + b["page"] + b["cells"]) * 1000 / b["p"])
        b["group"] = group(b)
        b["pdf"] = pdfs.get(stem(b["path"]))
    out.mkdir(parents=True, exist_ok=True)
    (out / ("." + MARKER)).touch()
    chosen = sorted((b for b in books if b["group"]), key=lambda b: (b["group"], -b["rate"]))
    for name in [*GROUPS, OTHER]:
        folder = out / name
        folder.mkdir(exist_ok=True)
        for old in folder.iterdir():
            if old.is_symlink():
                old.unlink()
    for b in chosen:
        link, n = out / b["group"] / b["path"].name, 2
        while link.is_symlink():
            link, n = link.with_name(f"{b['path'].stem} ({n}).epub"), n + 1
        link.symlink_to(b["path"])
    with open(out / "books.csv", "w", newline="", encoding="utf-8-sig") as f:
        w = csv.writer(f)
        w.writerow(["group", "faults per 1000 paragraphs", "cut sentences", "page headers", "contents rows", "loose cells", "paragraphs", "same book as PDF", "file"])
        for b in chosen:
            w.writerow([b["group"], b["rate"], b["join"], b["page"], b["contents"], b["cells"], b["p"], b["pdf"] or "", b["path"]])
    print(f"{len(files)} EPUB files, {len(books)} different, {sum(bool(b['error']) for b in books)} unreadable")
    for name in [*GROUPS, OTHER]:
        some = [b for b in chosen if b["group"] == name]
        print(f"{name}: {len(some)} books, {sum(bool(b['pdf']) for b in some)} with a PDF of the same name")


if __name__ == "__main__":
    main()
