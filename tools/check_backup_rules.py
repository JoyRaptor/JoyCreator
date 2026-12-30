#!/usr/bin/env python3
"""What Android may copy off the phone (its cloud backup, a move to a new phone) is written down, and the rules follow it.

  the list:   tools/backup_inventory.txt            (kind | name | travels, transfer, stays or never | why)
  the rules:  app/src/main/res/xml/data_extraction_rules.xml   (Android 12 and newer: cloud-backup and device-transfer)
              app/src/main/res/xml/backup_rules.xml            (Android 11 and older: one set for both)

Fails when:
  - a rules file is still the sample, cannot be read, or lacks a section
  - the list says one thing and the rules do another: "travels" is in all three sets, "transfer" only in device-transfer,
    "stays" and "never" in none; a "never" store of settings is also left out by a line of its own in all three
  - a rule names something the list does not know
  - the app's code names a store of settings, a database, or a file or folder of its own that is not on the list
  - a store's name is made while the app runs and the file that does it is not on the list
  - the manifest no longer names the two rules files, or its allowBackup is not what the list says
A listed name the code no longer has is only told.

What it reads: the app's own Java and Kotlin (comments left out; code only for tests is not read).
What it CANNOT see:
  - a file or folder made from a folder handed on (a method that is given the files folder), or from a name put together
  - what the libraries the app brings along keep, and what a web page shown in the app keeps
  - what is inside a store: a new secret put into a store that travels is not seen. That is for the person who adds it.
  - whether a real backup or a real move does what the rules say; that needs a phone or an emulator
So green means "no new store, and the rules match the list", not "nothing private can travel".

Usage: python -B tools/check_backup_rules.py             exit 0 = the rules match the list and the code
       python -B tools/check_backup_rules.py --root DIR  another copy of the repository (for its test)
"""
import os
import re
import sys
import xml.etree.ElementTree as ET

LIST = "tools/backup_inventory.txt"
NEW, OLD = "app/src/main/res/xml/data_extraction_rules.xml", "app/src/main/res/xml/backup_rules.xml"
MANIFEST = "app/src/main/AndroidManifest.xml"
MODULES = ("app/src/main", "app/src/play", "app/src/release", "app/libs/AppLockLibrary/src/main",
           "joybrush-android/src/main", "studiokit/src/main", "joybrush")
SKIP = re.compile(r"build|\.gradle|\.git|\.cxx|node_modules|test|.*Test|(?:androidT|t)est[A-Z].*")
VERDICTS = ("travels", "transfer", "stays", "never")
# kind on the list -> domain in the rules
DOMAINS = {"prefs": "sharedpref", "database": "database", "file": "file", "external": "external"}
SETS = ("cloud-backup", "device-transfer", "the old rules")
DEFAULT_PREFS = "(default)"     # <application id>_preferences: its file name differs per build, so no rule can name it

TOKEN = re.compile(r'""".*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])*\'|//[^\n]*|/\*.*?\*/', re.S)
GIVEN = re.compile(r'=\s*"([^"\\]*)"')                                  # NAME = "words": the words, then the name before them
NAMED = re.compile(r"([A-Za-z_]\w*)\s*(?::\s*String\s*)?$")
TYPE = re.compile(r"\b(?:class|object|interface|enum)\s+([A-Z]\w*)")
IDENT = r"[A-Za-z_][\w.]*"
PREFS = re.compile(r"getSharedPreferences\s*\(\s*([^,()]*(?:\([^()]*\))?[^,()]*),")
DEFAULT = re.compile(r"getDefaultSharedPreferences\s*\(")
DB = re.compile(r'"([\w.-]+\.(?:db|sqlite3?))"')
ROOM = re.compile(r"databaseBuilder\s*\([^;]*?,\s*(" + IDENT + r")\s*\)")
ARG = r'\s*("[^"]*"|' + IDENT + ")"
FILES = re.compile(r"\bFile\(\s*[\w.()]*?(?:getFilesDir\(\)|\bfilesDir)\s*," + ARG + r"|DurableCache\.dir\([^,;\n]*," + ARG)
EXTERNAL = re.compile(r"getExternalFilesDirs?\(" + ARG + r"\)(?:\s*," + ARG + ")?")
# Only a file with one of these words can name a store; the others are read for the names they give to words.
MAY_NAME = ("SharedPreferences", "FilesDir", "filesDir", "databaseBuilder", "DurableCache", '.db"', '.sqlite"', '.sqlite3"')


def without_comments(code):
    """The same lines, with what a comment says taken out."""
    return TOKEN.sub(lambda m: "\n" * m.group(0).count("\n") if m.group(0)[:2] in ("//", "/*") else m.group(0), code)


def sources(root):
    for module in MODULES:
        for folder, dirs, files in os.walk(os.path.join(root, module)):
            dirs[:] = [d for d in dirs if not SKIP.fullmatch(d)]
            for name in files:
                if name.endswith((".java", ".kt")) and not SKIP.fullmatch(os.path.splitext(name)[0]):
                    path = os.path.join(folder, name)
                    with open(path, encoding="utf-8", errors="replace") as f:
                        yield os.path.relpath(path, root).replace(os.sep, "/"), f.read()


class Names:
    """Words given a name in the code (NAME = "words"), by file and by the type they stand in."""

    def __init__(self, code):
        self.by_file, self.by_type, self.everywhere = {}, {}, {}
        for path, text in code.items():
            own = {}
            for m in GIVEN.finditer(text):
                name = NAMED.search(text, max(0, m.start() - 80), m.start())
                if name:
                    own.setdefault(name.group(1), set()).add(m.group(1))
                    self.everywhere.setdefault(name.group(1), set()).add(m.group(1))
            self.by_file[path] = own
            for t in TYPE.findall(text):
                self.by_type.setdefault(t, []).append(path)

    def of(self, path, words):
        """The one text a name stands for, or None."""
        if re.fullmatch(r'"[^"]*"', words):
            return words[1:-1]
        if not re.fullmatch(IDENT, words):
            return None
        parts = words.split(".")
        found = set(self.by_file[path].get(parts[-1], ()))
        if len(parts) > 1:
            found = set()
            for other in self.by_type.get(parts[-2], ()):
                found |= self.by_file[other].get(parts[-1], set())
        if not found and (len(parts) > 1 or parts[-1].isupper()):
            found = self.everywhere.get(parts[-1], set())
        return next(iter(found)) if len(found) == 1 else None


def in_code(root):
    """({(kind, name): [where]}, [(file, line, words)] of store names made while the app runs)."""
    code = dict(sources(root))
    names = Names(code)
    found, made = {}, []

    def add(kind, name, path, text, at):
        name = name.strip("/")
        if name and name != ".":
            found.setdefault((kind, name), []).append("%s:%d" % (path, text.count("\n", 0, at) + 1))

    for path, text in code.items():
        if not any(w in text for w in MAY_NAME):
            continue
        text = without_comments(text)
        for m in PREFS.finditer(text):
            words = " ".join(m.group(1).split())
            name = names.of(path, words)
            if name is None:
                made.append((path, text.count("\n", 0, m.start()) + 1, words))
            else:
                add("prefs", name, path, text, m.start())
        for m in DEFAULT.finditer(text):
            add("prefs", DEFAULT_PREFS, path, text, m.start())
        for m in DB.finditer(text):
            add("database", m.group(1), path, text, m.start())
        for m in ROOM.finditer(text):
            name = names.of(path, m.group(1))
            if name:
                add("database", name, path, text, m.start())
        for m in FILES.finditer(text):
            name = names.of(path, m.group(1) or m.group(2))
            if name:
                add("file", name, path, text, m.start())
        for m in EXTERNAL.finditer(text):
            parts = [names.of(path, w) for w in (m.group(1), m.group(2)) if w and w != "null"]
            if parts and parts[0]:
                add("external", "/".join(p.strip("/") for p in parts if p), path, text, m.start())
    return found, made


def read_list(root, bad):
    """{(kind, name): verdict}, {file whose store names are made while the app runs}, what the manifest must say."""
    entries, made, manifest = {}, set(), {}
    with open(os.path.join(root, LIST), encoding="utf-8") as f:
        for n, line in enumerate(f, 1):
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = [p.strip() for p in line.split("|")]
            if len(parts) != 4 or not all(parts):
                bad.append("%s:%d cannot be read (kind | name | verdict | why): %s" % (LIST, n, line[:80]))
            elif parts[0] == "made-in-code":
                made.add(parts[1])
            elif parts[0] == "manifest":
                manifest[parts[1]] = parts[2]
            elif parts[0] not in DOMAINS or parts[2] not in VERDICTS:
                bad.append("%s:%d has a kind or a verdict that is not known: %s" % (LIST, n, line[:80]))
            elif (parts[0], parts[1]) in entries:
                bad.append("%s:%d names %s twice" % (LIST, n, parts[1]))
            else:
                entries[(parts[0], parts[1])] = parts[2]
    return entries, made, manifest


def read_rules(root, bad):
    """{set: [(include or exclude, domain, path)]} for the three sets; a missing one is told and left out."""
    sets = {}
    for path, top in ((NEW, "data-extraction-rules"), (OLD, "full-backup-content")):
        try:
            with open(os.path.join(root, path), encoding="utf-8") as f:
                words = f.read()
            tree = ET.fromstring(words.encode("utf-8"))
        except (OSError, ET.ParseError) as e:
            bad.append("%s cannot be read: %s" % (path, e))
            continue
        if re.search(r"Sample (?:backup|data extraction) rules|uncomment and customize|TODO", words):
            bad.append("%s is still the sample" % path)
        if tree.tag != top:
            bad.append("%s does not begin with <%s>" % (path, top))
            continue
        nodes = [(SETS[2], tree)] if path == OLD else [(s, tree.find(s)) for s in SETS[:2]]
        for name, node in nodes:
            if node is None:
                bad.append("%s has no <%s> section" % (path, name))
                continue
            rules = [(r.tag, r.get("domain", ""), r.get("path", "").strip("/") or ".") for r in node
                     if r.tag in ("include", "exclude")]
            if not rules:
                bad.append("%s: %s has no rule at all, so everything would travel" % (path, name))
            sets[name] = rules
    return sets


def under(path, folder):
    return folder == "." or path == folder or path.startswith(folder + "/")


def rule_path(kind, name):
    return name + ".xml" if kind == "prefs" else name


def goes(rules, kind, name):
    """Whether these rules let it travel: nothing is taken unless a line takes it, and a line that leaves it out wins."""
    domain, path = DOMAINS[kind], rule_path(kind, name)
    takes = [r for r in rules if r[0] == "include"]
    taken = not takes or any(r[1] == domain and under(path, r[2]) for r in takes)
    return taken and not any(r[0] == "exclude" and r[1] == domain and under(path, r[2]) for r in rules)


def known(entries, kind, name):
    return any(k == kind and under(name, n) for k, n in entries)


def main(argv):
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    if "--root" in argv:
        root = argv[argv.index("--root") + 1]
    bad = []
    entries, made_listed, manifest = read_list(root, bad)
    sets = read_rules(root, bad)

    for (kind, name), verdict in sorted(entries.items()):
        if name == DEFAULT_PREFS:
            continue
        for s, rules in sets.items():
            want = verdict == "travels" or (verdict == "transfer" and s == SETS[1])
            if goes(rules, kind, name) != want:
                bad.append("%s %s is '%s' on the list, but %s %s" % (kind, name, verdict, s,
                           "would take it" if not want else "leaves it out"))
            line = ("exclude", DOMAINS[kind], rule_path(kind, name))
            if verdict == "never" and kind == "prefs" and line not in rules:
                bad.append("%s %s must never travel: %s needs its own line that leaves it out" % (kind, name, s))
    for s, rules in sets.items():
        for tag, domain, path in rules:
            kinds = [k for k, d in DOMAINS.items() if d == domain]
            name = path[:-4] if domain == "sharedpref" and path.endswith(".xml") else path
            if path != "." and not any((k, name) in entries for k in kinds):
                bad.append("%s: <%s domain=\"%s\" path=\"%s\"> names what the list does not know" % (s, tag, domain, path))

    found, made = in_code(root)
    for (kind, name), where in sorted(found.items()):
        if not known(entries, kind, name):
            bad.append("NEW STORE %s %s is not on the list (%s)" % (kind, name, ", ".join(where[:3])))
    for path, line, words in made:
        if path not in made_listed:
            bad.append("NEW STORE a store of settings named while the app runs (%s) is not on the list: %s:%d" % (words, path, line))
    for kind, name in sorted(entries):
        if kind in ("prefs", "database") and (kind, name) not in found:
            print("told: %s %s is on the list, and the code no longer names it" % (kind, name))

    try:
        with open(os.path.join(root, MANIFEST), encoding="utf-8") as f:
            words = f.read()
        app = re.search(r"<application\b[^>]*>", words, re.S)
        app = app.group(0) if app else ""
        for name, value in (("dataExtractionRules", "@xml/data_extraction_rules"), ("fullBackupContent", "@xml/backup_rules")):
            if 'android:%s="%s"' % (name, value) not in app:
                bad.append("%s: android:%s no longer names %s" % (MANIFEST, name, value))
        for name, value in sorted(manifest.items()):
            if 'android:%s="%s"' % (name, value) not in app:
                bad.append("%s: android:%s is not \"%s\" as the list says. Change both together, with a yes" % (MANIFEST, name, value))
        if "allowBackup" not in manifest:
            bad.append("%s does not say what android:allowBackup is (manifest | allowBackup | false | why)" % LIST)
    except OSError as e:
        bad.append("%s cannot be read: %s" % (MANIFEST, e))

    for line in bad:
        print(line)
    if bad:
        print("backup rules: %d to mend. The list is %s; the rules are %s and %s" % (len(bad), LIST, NEW, OLD))
        return 1
    counts = {v: sum(1 for x in entries.values() if x == v) for v in VERDICTS}
    print("backup rules: %d on the list (%s), the rules match, no new store in the code"
          % (len(entries), ", ".join("%d %s" % (counts[v], v) for v in VERDICTS)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
