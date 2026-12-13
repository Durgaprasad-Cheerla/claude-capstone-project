#!/usr/bin/env python3
"""Extract plain text from a .docx using only the standard library (read-only).

Usage: python -I .claude/scripts/docx_to_text.py <path-to.docx>
Prints paragraphs (one per line) and table rows (cells joined by " | ").
Exits non-zero with a clear message if the file is missing or not a valid .docx.
"""
import sys
import zipfile
import xml.etree.ElementTree as ET

W = "{http://schemas.openxmlformats.org/wordprocessingml/2006/main}"


def para_text(p):
    out = []
    for node in p.iter():
        if node.tag == W + "t" and node.text:
            out.append(node.text)
        elif node.tag == W + "tab":
            out.append("\t")
        elif node.tag in (W + "br", W + "cr"):
            out.append("\n")
    return "".join(out).strip()


def main(path):
    try:
        with zipfile.ZipFile(path) as z:
            root = ET.fromstring(z.read("word/document.xml"))
    except FileNotFoundError:
        sys.exit(f"ERROR: file not found: {path}")
    except (zipfile.BadZipFile, KeyError, ET.ParseError):
        sys.exit(f"ERROR: not a valid .docx file: {path}")
    body = root.find(W + "body")
    for el in body:
        if el.tag == W + "p":
            t = para_text(el)
            if t:
                print(t)
        elif el.tag == W + "tbl":
            for row in el.iter(W + "tr"):
                cells = [" ".join(para_text(p) for p in c.iter(W + "p")).strip()
                         for c in row.findall(W + "tc")]
                print(" | ".join(cells))


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: docx_to_text.py <file.docx>")
    main(sys.argv[1])
