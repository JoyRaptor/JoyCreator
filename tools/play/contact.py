#!/usr/bin/env python3
"""The owner's contact address, in one place (SH2-c). It lives in AboutContent.CONTACT_EMAIL; About, "Report this reply" and
the website read it from there, and this writes it there and into the privacy policy.

  python -B tools/play/contact.py                         is everything ready for the store? exit 1 and a list when not
  python -B tools/play/contact.py set <address>           the owner's address, once he has confirmed that mail arrives there
  python -B tools/play/contact.py policy "<publish date>" the owner has approved tasks/launch/store/privacy-policy.md: it takes
                                                          the place of PRIVACY.md, with the address and the date filled in
Both write files only and rebuild the pages in docs/; publishing them is the owner's own step."""
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
ABOUT = "app/src/main/java/com/fadcam/ui/AboutContent.java"
DRAFT, POLICY = "tasks/launch/store/privacy-policy.md", "PRIVACY.md"
STAND_IN = "studio@joycreator.cc"
FIELD = re.compile(r'(CONTACT_EMAIL = ")([^"]*)(")')
BLANK = re.compile(r"\[[A-Z][A-Z ]{5,}\]")


def read(root, p):
    return (root / p).read_bytes().decode("utf-8")


def address(root=ROOT):
    """The owner's address, or an empty text while there is none."""
    return FIELD.search(read(root, ABOUT)).group(2).strip()


def missing(root=ROOT):
    out = []
    a = address(root)
    if not a:
        out.append("no contact address yet: About hides its contact row, and a reported reply would go to the stand-in " + STAND_IN)
    published = "\n".join(l for l in read(root, POLICY).splitlines() if not l.startswith(">"))
    if BLANK.search(published):
        out.append("the policy still has blanks: " + ", ".join(sorted(set(BLANK.findall(published)))))
    if not a or a not in published:
        out.append("the policy does not name the contact address")
    if STAND_IN in published and a != STAND_IN:
        out.append("the policy still names the stand-in address")
    return out


def set_address(a, root=ROOT):
    if not re.fullmatch(r"[^@\s\"\\]+@[^@\s\"\\]+\.[^@\s\"\\]+", a):
        raise SystemExit("not an address: " + a)
    (root / ABOUT).write_bytes(FIELD.sub(lambda m: m.group(1) + a + m.group(3), read(root, ABOUT)).encode("utf-8"))


def take_policy(date, root=ROOT):
    a = address(root)
    if not a:
        raise SystemExit("set the address first")
    text = read(root, DRAFT).replace("[PUBLISH DATE]", date).replace("[CONTACT EMAIL]", a)
    lines = [l for l in text.splitlines() if not l.startswith(">")]            # the notes to ourselves stay behind
    text = re.sub(r"\n{3,}", "\n\n", "\n".join(lines)).strip() + "\n"
    left = BLANK.findall(text)
    if left:
        raise SystemExit("blanks nobody has filled: %s" % left)
    (root / POLICY).write_bytes(text.encode("utf-8"))


def main(args):
    if args[:1] == ["set"] and len(args) == 2:
        set_address(args[1])
    elif args[:1] == ["policy"] and len(args) == 2:
        take_policy(args[1])
    elif args:
        raise SystemExit(__doc__)
    if args:
        subprocess.check_call([sys.executable, "-B", str(ROOT / "tools" / "make_site.py")])
    left = missing()
    print("\n".join("NOT READY: " + m for m in left) or "ready: %s in the app, the policy and the site" % address())
    return 1 if left else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
