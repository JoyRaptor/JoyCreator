"""Offline checks of tools/cloud/apk_map.py + apk_delta.py with small made-up APKs.   python tools/tests/test_apk_delta.py"""
import os
import random
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "cloud"))
import apk_delta  # noqa: E402
import apk_map  # noqa: E402


def noise(seed, n):
    return random.Random(seed).randbytes(n)


def make_apk(path, parts):
    with zipfile.ZipFile(path, "w") as z:
        for name, data in parts.items():
            z.writestr(name, data, zipfile.ZIP_DEFLATED if name.endswith(".dex") else zipfile.ZIP_STORED)


class FakeStore:
    def __init__(self, blob, fail_after=None):
        self.blob, self.fail_after, self.fetched = blob, fail_after, 0

    def read(self, start, length, sink):
        if self.fail_after is not None and self.fetched >= self.fail_after:
            raise IOError("line cut")
        sink(0, self.blob[start:start + length])
        self.fetched += length


class DeltaTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        d = self.dir.name
        shared = {"joybrush/paper.png": noise(1, 3_000_000), "lib/a.so": noise(2, 500_000)}
        self.base, self.new, self.out = (os.path.join(d, n) for n in ("base.apk", "new.apk", "out.apk"))
        make_apk(self.base, {**shared, "classes.dex": noise(3, 100_000)})
        # new code, a renamed but unchanged file, and 10 MB nobody has
        make_apk(self.new, {"classes.dex": noise(4, 100_000), "res/renamed.so": shared["lib/a.so"],
                            "joybrush/paper.png": shared["joybrush/paper.png"], "assets/new.bin": noise(5, 10_000_000)})
        apk_map.make_map(self.new)
        with open(self.new, "rb") as f:
            self.blob = f.read()
        with open(self.new + ".map", "rb") as f:
            self.map = f.read()

    def tearDown(self):
        self.dir.cleanup()

    def result(self):
        with open(self.out, "rb") as f:
            return f.read()

    def test_exact_copy_and_only_the_changed_parts(self):
        store = FakeStore(self.blob)
        apk_delta.rebuild(store, 0, self.map, self.out, [self.base])
        self.assertEqual(self.result(), self.blob)
        self.assertLess(store.fetched, 10_300_000)

    def test_no_base_downloads_everything(self):
        apk_delta.rebuild(FakeStore(self.blob), 0, self.map, self.out, [])
        self.assertEqual(self.result(), self.blob)

    def test_a_cut_download_carries_on(self):
        with self.assertRaises(IOError):
            apk_delta.rebuild(FakeStore(self.blob, fail_after=4_000_000), 0, self.map, self.out, [self.base])
        self.assertFalse(os.path.exists(self.out))
        again = FakeStore(self.blob)
        apk_delta.rebuild(again, 0, self.map, self.out, [self.base])
        self.assertEqual(self.result(), self.blob)
        self.assertLess(again.fetched, 7_000_000)  # the first 4 MB chunk was kept

    def test_wrong_bytes_are_refused(self):
        with self.assertRaises(ValueError):
            apk_delta.rebuild(FakeStore(bytes(len(self.blob))), 0, self.map, self.out, [self.base])
        self.assertFalse(os.path.exists(self.out))


if __name__ == "__main__":
    unittest.main()
