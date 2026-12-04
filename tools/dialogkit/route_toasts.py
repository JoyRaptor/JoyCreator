"""Route stock toasts through the dialog kit's banner, room by room (UI-DIALOGS step 6).

    python tools/dialogkit/route_toasts.py <path-prefix> [--dry]

Rewrites `Toast.makeText(ctx, words, len)....show();` statements under <path-prefix> to
`JoyToast.<kind>(ctx, words, len)....show();`, where <kind> comes from the popup inventory
(tasks/audits/POPUP_INVENTORY_20261204_rows.tsv, by file and line):
    TOAST_ERROR -> error, TOAST_WARN -> warn ("select something first" -> selectFirst),
    TOAST_DONE -> done, anything else -> makeText (information, no Joybot).
Only whole statements that end in .show() and are not stored in a variable are touched; a
`Toast t = Toast.makeText(...)` stays a stock toast (listed at the end) so nothing stops compiling.
Lines drift, so a statement is matched to its inventory row by what it says (the literal, or the
R.string value from res/values), in the same file; then by line (+-3). A statement with no match
becomes plain makeText (information), never a guess at a louder kind.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TSV = ROOT / "tasks/audits/POPUP_INVENTORY_20261204_rows.tsv"
IMPORT = "import com.fadcam.ui.dialogkit.JoyToast;"
RES = {}


def norm(t):
    t = re.sub(r"%\d*\$?[sd]|[^a-z0-9 ]", " ", t.lower().replace("\\'", "'").replace("…", " "))
    return " ".join(t.split())


def strings():
    out = {}
    for f in (ROOT / "app/src/main/res/values").glob("*.xml"):
        for m in re.finditer(r'<string name="([\w.]+)"[^>]*>(.*?)</string>', f.read_text(encoding="utf-8"), re.S):
            out[m.group(1)] = m.group(2)
    return out


def kinds():
    out = {}
    for line in TSV.read_text(encoding="utf-8").splitlines()[1:]:
        cols = line.split("\t")
        if len(cols) < 6 or not cols[0].startswith("TOAST"):
            continue
        path, _, num = cols[3].rpartition(":")
        if not num.isdigit():
            continue
        k = {"TOAST_ERROR": "error", "TOAST_WARN": "warn", "TOAST_DONE": "done"}.get(cols[0], "makeText")
        if k == "warn" and "first" in cols[5].lower():
            k = "selectFirst"
        out[(path, int(num))] = k
        out.setdefault(path, []).append((norm(cols[4].replace("...", "")), k))
    return out


def said(stmt, res):
    """What a toast says: its R.string value or its first string literal, normalised."""
    m = re.search(r"R\.string\.(\w+)", stmt)
    if m and m.group(1) in res:
        return norm(res[m.group(1)])
    m = re.search(r'"((?:[^"\\]|\\.)*)"', stmt)
    return norm(m.group(1)) if m else ""


def by_words(rows, text):
    if not text:
        return None
    for t, k in rows:
        if t and len(t) >= 8 and (text.startswith(t[:40]) or t.startswith(text[:40])):
            return k
    return None


STMT = re.compile(r"(?<![\w.])(?:android\.widget\.)?Toast\.makeText\(")


def statement_end(text, start):
    """Index just past the ';' ending the statement that starts at `start`, honouring parens and strings."""
    depth, i, n = 0, start, len(text)
    while i < n:
        c = text[i]
        if c in "\"'":
            q = c
            i += 1
            while i < n and text[i] != q:
                i += 2 if text[i] == "\\" else 1
        elif c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        elif c == ";" and depth == 0:
            return i + 1
        elif c in "{}" and depth == 0:
            return -1
        i += 1
    return -1


def route(path, table, dry):
    rel = path.relative_to(ROOT).as_posix()
    raw = path.read_bytes()
    crlf = b"\r\n" in raw
    text = raw.decode("utf-8")
    out, pos, changed, kept = [], 0, 0, []
    for m in STMT.finditer(text):
        if m.start() < pos:
            continue
        end = statement_end(text, m.start())
        line = text.count("\n", 0, m.start()) + 1
        line_start = text.rfind("\n", 0, m.start()) + 1
        before = text[line_start:m.start()]
        stmt = text[m.start():end] if end > 0 else ""
        if end < 0 or not stmt.rstrip().endswith(".show();") or "=" in before or "return" in before:
            kept.append(line)
            continue
        kind = by_words(table.get(rel, []), said(stmt, RES))
        if kind is None:
            kind = "makeText"
            for dl in (0, 1, -1, 2, -2, 3, -3):
                if (rel, line + dl) in table:
                    kind = table[(rel, line + dl)]
                    break
        out.append(text[pos:m.start()])
        out.append("JoyToast." + kind + "(")
        pos = m.end()
        changed += 1
    if not changed:
        return 0, kept
    out.append(text[pos:])
    new = "".join(out)
    if IMPORT not in new:
        new = re.sub(r"^(package [\w.]+;\s*\n)", r"\1\n" + IMPORT + "\n", new, count=1, flags=re.M)
    if not dry:
        data = new.replace("\r\n", "\n")
        if crlf:
            data = data.replace("\n", "\r\n")
        path.write_bytes(data.encode("utf-8"))
    return changed, kept


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    prefix = ROOT / sys.argv[1]
    dry = "--dry" in sys.argv
    global RES
    RES = strings()
    table = kinds()
    total, files = 0, 0
    for p in sorted(prefix.rglob("*.java") if prefix.is_dir() else [prefix]):
        n, kept = route(p, table, dry)
        if n:
            files += 1
            total += n
        for k in kept:
            print(f"kept stock toast: {p.relative_to(ROOT).as_posix()}:{k}")
    print(f"{'would route' if dry else 'routed'} {total} toasts in {files} files")
    return 0


if __name__ == "__main__":
    sys.exit(main())
