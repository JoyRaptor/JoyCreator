"""Run: python -B tools/play/test_contact.py   (a copy of the few files in a temporary folder; the repository is not touched)"""
import pathlib
import shutil
import tempfile

import contact as c

with tempfile.TemporaryDirectory() as t:
    root = pathlib.Path(t)
    for p in (c.ABOUT, c.DRAFT, c.POLICY):
        (root / p).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(c.ROOT / p, root / p)
    (root / c.ABOUT).write_text('public static final String CONTACT_EMAIL = "";', encoding="utf-8")
    assert any("no contact address" in m for m in c.missing(root)), "an empty address must be told"
    for bad in ("somebody", "a b@c.de", 'x"@y.zz', "a@b"):
        try:
            c.set_address(bad, root)
        except SystemExit:
            continue
        raise AssertionError("took " + bad)
    c.set_address("hello@example.org", root)
    assert c.address(root) == "hello@example.org"
    if "hello@example.org" not in (root / c.POLICY).read_text(encoding="utf-8"):
        assert c.missing(root), "the address alone is not enough: the policy still has to be approved"
    c.take_policy("1 January 2027", root)
    said = (root / c.POLICY).read_text(encoding="utf-8")
    assert c.missing(root) == [], c.missing(root)
    assert "hello@example.org" in said and "1 January 2027" in said and "Internal note" not in said and "[CONTACT" not in said
print("contact: ok")
