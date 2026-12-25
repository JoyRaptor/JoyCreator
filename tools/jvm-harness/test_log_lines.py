"""make_log_lines.py writes the list only when it is asked for nothing else: --help and a word it doesn't know leave it alone."""
import io
import contextlib
import pathlib
import sys
import tempfile

sys.dont_write_bytecode = True
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))
import make_log_lines as m  # noqa: E402

failed = 0
with tempfile.TemporaryDirectory() as d:
    m.ROOT, m.SOURCES, m.OUT = pathlib.Path(d), [], pathlib.Path(d) / "lines.txt"
    for word, code in (("--help", 0), ("-h", 0), ("--hlep", 2)):
        m.OUT.write_text("as it was", encoding="utf-8")
        sys.argv = ["make_log_lines.py", word]
        said, ended = io.StringIO(), None
        with contextlib.redirect_stdout(said), contextlib.redirect_stderr(said):
            try:
                m.main()
            except SystemExit as e:
                ended = e.code or 0
        ok = m.OUT.read_text(encoding="utf-8") == "as it was" and ended == code and "--missing" in said.getvalue()
        print(("PASS " if ok else "FAIL ") + word + " writes nothing and says how it is used")
        failed += not ok
    sys.argv = ["make_log_lines.py"]
    with contextlib.redirect_stdout(io.StringIO()):
        m.main()
    ok = m.OUT.read_text(encoding="utf-8") != "as it was"
    print(("PASS " if ok else "FAIL ") + "asked for nothing else it writes the list")
    failed += not ok
sys.exit(1 if failed else 0)
