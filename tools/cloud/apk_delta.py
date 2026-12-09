"""Fetch a cloud debug build while downloading only what this PC does not already have. Used by tools/cloud-build.ps1.

Usage:  python -I apk_delta.py <owner/repo> <artifact id> <out dir> [<base apk> ...]
        GitHub token in the environment variable JC_GH_TOKEN (never on the command line, never printed).

The artifact is a zip that STORES the APK unchanged plus <apk>.map (tools/cloud/apk_map.py). Single parts of such a
zip can be asked for by byte range. Every entry that an APK already on this PC holds (same CRC, size and method:
the papers, native libraries, most assets) is copied from there; the rest is downloaded. The finished file must have
the runner's SHA-256, so it is byte for byte the APK the runner built.

Exit codes: 0 done; 3 this artifact cannot be fetched this way (use the whole download); 1 the line failed (run it
again: finished parts are kept).
"""
import gzip
import hashlib
import http.client
import io
import json
import os
import sys
import time
import urllib.parse
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))  # python -I does not add the script's folder
from apk_map import data_offset  # noqa: E402

CHUNK = 4 << 20        # a finished chunk is remembered, so a killed fetch resumes there
JOIN_GAP = 64 << 10    # two missing parts closer than this are asked for in one request
EXIT_WHOLE = 3


class Store:
    """Byte ranges of one artifact zip. The signed link is short-lived and is asked for again when refused."""

    def __init__(self, repo, artifact, token):
        self.path = f"/repos/{repo}/actions/artifacts/{artifact}/zip"
        self.token = token
        self.url = None
        self.conn = None
        self.fetched = 0

    def _link(self):
        api = http.client.HTTPSConnection("api.github.com", timeout=60)
        api.request("GET", self.path, headers={
            "Authorization": f"Bearer {self.token}", "User-Agent": "joycreator-cloud-build",
            "Accept": "application/vnd.github+json", "X-GitHub-Api-Version": "2022-11-28"})
        res = api.getresponse()
        where = res.getheader("Location")
        status = res.status
        api.close()
        if status != 302 or not where:
            raise IOError(f"GitHub answered {status} to the download request")
        self.url = urllib.parse.urlsplit(where)
        self._drop()

    def _drop(self):
        if self.conn:
            self.conn.close()
        self.conn = None

    def _request(self, first, last):
        if self.url is None:
            self._link()
        if self.conn is None:
            self.conn = http.client.HTTPSConnection(self.url.netloc, timeout=60)
        # No login goes to the storage host: the link is signed.
        self.conn.request("GET", f"{self.url.path}?{self.url.query}",
                          headers={"Range": f"bytes={first}-{last}", "User-Agent": "joycreator-cloud-build"})
        return self.conn.getresponse()

    def read(self, start, length, sink):
        """Calls sink(offset_within_range, bytes) until the whole range has arrived."""
        got = 0
        stuck = 0
        while got < length:
            before = got
            try:
                res = self._request(start + got, start + length - 1)
                if res.status != 206:
                    self.url = None  # an expired link: ask for a new one
                    self._drop()
                    raise IOError(f"download answered {res.status}")
                while got < length:
                    block = res.read(min(1 << 18, length - got))
                    if not block:
                        raise IOError("connection closed early")
                    sink(got, block)
                    got += len(block)
                    self.fetched += len(block)
                res.read()
            except (OSError, http.client.HTTPException) as e:
                self._drop()
                stuck = 0 if got > before else stuck + 1
                if stuck >= 8:
                    raise IOError(f"download got nowhere 8 times in a row: {e}")
                time.sleep(2 + 3 * stuck)

    def bytes(self, start, length):
        buf = bytearray(length)

        def sink(at, block):
            buf[at:at + len(block)] = block
        if length:
            self.read(start, length, sink)
        return bytes(buf)

    def size(self):
        for attempt in range(5):
            try:
                res = self._request(0, 0)
                res.read()
                if res.status == 206:
                    return int(res.getheader("Content-Range").rsplit("/", 1)[1])
                self.url = None
                self._drop()
            except (OSError, http.client.HTTPException):
                self._drop()
            time.sleep(2 + 2 * attempt)
        raise IOError("could not reach the download")


class RemoteFile(io.RawIOBase):
    """Just enough of a file for zipfile to read the artifact's directory."""

    def __init__(self, store):
        self.store = store
        self.length = store.size()
        self.at = 0
        tail = min(self.length, 1 << 16)
        self.tail_start = self.length - tail
        self.tail = store.bytes(self.tail_start, tail)

    def seekable(self):
        return True

    def readable(self):
        return True

    def seek(self, offset, whence=0):
        self.at = offset + (0 if whence == 0 else self.at if whence == 1 else self.length)
        return self.at

    def tell(self):
        return self.at

    def read(self, n=-1):
        n = self.length - self.at if n is None or n < 0 else max(0, min(n, self.length - self.at))
        if self.at >= self.tail_start:
            out = self.tail[self.at - self.tail_start:self.at - self.tail_start + n]
        else:
            out = self.store.bytes(self.at, n)
        self.at += len(out)
        return out


def index_bases(paths):
    """(crc, stored length, method) -> (apk path, zip entry), first (newest) APK wins."""
    found = {}
    for path in paths:
        try:
            with zipfile.ZipFile(path) as z:
                for i in z.infolist():
                    found.setdefault((i.CRC, i.compress_size, i.compress_type), (path, i))
        except (OSError, zipfile.BadZipFile):
            pass
    return found


def sha256_of(path):
    sha = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            sha.update(block)
    return sha.hexdigest()


def rebuild(store, apk_at, map_bytes, out_path, bases):
    head, skeleton = gzip.decompress(map_bytes).split(b"\n", 1)
    head = json.loads(head)
    size, want, entries = head["size"], head["sha256"], head["entries"]
    if os.path.exists(out_path) and os.path.getsize(out_path) == size and sha256_of(out_path) == want:
        return 0, size
    part, log = out_path + ".part", out_path + ".have"
    done = set()
    try:
        with open(log) as f:
            lines = f.read().split()
        if lines and lines[0] == want and os.path.getsize(part) == size:
            done = set(lines[1:])
    except OSError:
        pass
    index = index_bases(bases)
    with open(part, "r+b" if done else "w+b") as out:
        out.truncate(size)
        at = used = 0
        for off, length, _, _ in entries:  # the skeleton fills every gap between entries
            out.seek(at)
            out.write(skeleton[used:used + off - at])
            used += off - at
            at = off + length
        out.seek(at)
        out.write(skeleton[used:])
        missing = []
        handles = {}
        for off, length, crc, method in entries:
            have = index.get((crc, length, method))
            if not have:
                if length:
                    missing.append((off, off + length))
                continue
            path, info = have
            f = handles.get(path) or handles.setdefault(path, open(path, "rb"))
            f.seek(data_offset(f, info))
            out.seek(off)
            left = length
            while left:
                block = f.read(min(left, 1 << 20))
                if not block:
                    raise ValueError(f"{path} is cut short")
                out.write(block)
                left -= len(block)
        for f in handles.values():
            f.close()

        ranges = []
        for a, b in missing:
            if ranges and a - ranges[-1][1] <= JOIN_GAP:
                ranges[-1][1] = b
            else:
                ranges.append([a, b])
        chunks = [(c, min(c + CHUNK, b)) for a, b in ranges for c in range(a, b, CHUNK)]
        todo = [(a, b) for a, b in chunks if f"{a}-{b}" not in done]
        total = sum(b - a for a, b in todo)
        print(f"  {total / 1048576:.1f} MB to download of {size / 1048576:.0f} MB; the rest is already on this PC", flush=True)
        got = 0
        mark = 25 << 20
        with open(log, "a" if done else "w") as have_log:
            if not done:
                have_log.write(want + "\n")
            for a, b in todo:
                def sink(rel, block, a=a):
                    out.seek(a + rel)
                    out.write(block)
                store.read(apk_at + a, b - a, sink)
                out.flush()
                have_log.write(f"{a}-{b}\n")
                have_log.flush()
                got += b - a
                if got >= mark:
                    print(f"  {got / 1048576:.0f} MB of {total / 1048576:.0f} MB", flush=True)
                    mark += 25 << 20
    if sha256_of(part) != want:
        os.remove(part)
        os.remove(log)
        raise ValueError("the rebuilt APK does not match the runner's")
    os.replace(part, out_path)
    os.remove(log)
    return total, size


def main(repo, artifact, out_dir, *bases):
    token = os.environ.get("JC_GH_TOKEN")
    if not token:
        print("no JC_GH_TOKEN")
        return EXIT_WHOLE
    store = Store(repo, artifact, token)
    remote = RemoteFile(store)
    with zipfile.ZipFile(remote) as z:
        members = {i.filename: i for i in z.infolist()}
    if not any(n + ".map" in members for n in members):
        return EXIT_WHOLE
    if any(i.compress_type != zipfile.ZIP_STORED for i in members.values()):
        print("  the artifact is compressed, so parts of it cannot be asked for")
        return EXIT_WHOLE

    def start_of(info):
        remote.seek(info.header_offset)
        head = remote.read(30)
        return info.header_offset + 30 + int.from_bytes(head[26:28], "little") + int.from_bytes(head[28:30], "little")

    os.makedirs(out_dir, exist_ok=True)
    for name, info in members.items():
        if name.endswith(".map"):
            continue
        if os.path.basename(name) != name:
            raise ValueError(f"unexpected path in the artifact: {name}")
        out_path = os.path.join(out_dir, name)
        mapped = members.get(name + ".map")
        if mapped:
            map_bytes = store.bytes(start_of(mapped), mapped.file_size)
            rebuild(store, start_of(info), map_bytes, out_path, bases)
        else:
            with open(out_path, "wb") as f:
                f.write(store.bytes(start_of(info), info.file_size))
    print(f"  downloaded {store.fetched / 1048576:.1f} MB; every APK matches the runner's exactly")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(*sys.argv[1:]))
    except ValueError as e:
        print(f"  {e}")
        sys.exit(EXIT_WHOLE)
    except (IOError, OSError, http.client.HTTPException) as e:
        print(f"  {e}")
        sys.exit(1)
