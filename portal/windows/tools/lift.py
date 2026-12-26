"""Lifts the designer's two pages into ui/, with the few changes the real program needs.

    python tools/lift.py "<the designer's pc/app folder>"

The designer's folder is only read. Every change is named below, and a change that no longer fits stops the run.
"""
import pathlib, subprocess, sys

root = pathlib.Path(__file__).resolve().parent.parent
src = pathlib.Path(sys.argv[1])


def must(s, old, new):
    if old not in s:
        sys.exit("no longer fits: " + old[:80])
    return s.replace(old, new, 1)


def read(p):
    return (src / p).read_text(encoding="utf-8")


def write(p, s):
    (root / "ui" / p).write_text(s, encoding="utf-8", newline="\n")


def page(folder, name, script, extra=""):
    s = read(folder + "/index.html")
    s = must(s, "script-src 'unsafe-inline'", "script-src 'self'")
    s = must(s, "img-src data:; font-src data:", "img-src 'self' data:; font-src 'self'" + extra)
    write(name, must(s, "<script>/*SCRIPT*/</script>", script))


# ---------- the Shelf window
s = read("ui/app.js")
s = must(s, """data-act="${f.dir ? 'browse:' + f.path : 'fetch:' + i}\"""", """data-act="${f.dir ? 'browse:' + X(f.path) : 'fetch:' + i}\"""")
s = must(s, "<h3>This PC</h3>${sw('Start with Windows'", "<h3>How it opens</h3>${opens()}<h3>This PC</h3>${sw('Start with Windows'")
s = must(s, "const P = {", """const opens = () => { const t = S.desk?.strip; if (!t) return ''; return `<div class="row">${btn('Shelf', 'edge:0', { p: !t.on })}${btn('Edge', 'edge:1', { p: !!t.on })}</div><p class="tip">Shelf is this window. Edge also puts a thin line at the side of the screen, which opens when you drag a file to it.</p>${t.on ? `<div class="row">${btn('Left side', 'side:left', { p: t.side === 'left' })}${btn('Right side', 'side:right', { p: t.side === 'right' })}${S.desk.screens.length > 1 ? S.desk.screens.map((m, n) => btn('Screen ' + (n + 1), 'screen:' + m.name, { p: t.screen ? t.screen === m.name : m.main })).join('') : ''}</div>` : ''}`; };
const strip = change => run('strip_config', change).then(d => { if (d) { S.desk = d; draw(); } });
const P = {""")
# The engine has no way yet to end one viewer's watch; taking the right away does end it.
s = must(s, """${S.watched.hidden ? ', and it is hidden from the room' : ''}.</p>""", """${S.watched.hidden ? ', and it is hidden from the room' : ''}. ${btn('Stop, and no longer my device', 'stopwatch:' + S.watched.from, { c: 'hot' })}</p>""")
s = must(s, "  hush() {", "  edge: v => strip({ on: v === '1' }), side: v => strip({ side: v }), screen: v => strip({ screen: v }),\n  stopwatch(id) { run('set_mine', { id, mine: false }).then(refresh); },\n  hush() {")
s = must(s, "devices: devicesCame, clips: loadClips,", "devices: devicesCame, clips: loadClips,\n  desk(d) { S.desk = d; draw(); },\n  show({ panel }) { if (panel === 'add') act.add(); draw(); },")
s = must(s, "  run('startup').then(", "  run('desk').then(d => { if (d) { S.desk = d; draw(); } });\n  run('startup').then(")
s = must(s, "addEventListener('resize', draw);", """addEventListener('resize', draw);
// A received file can be pulled out into any folder or program.
let pull = null;
const received = row => [...S.jobs.values()].find(j => row && row.dataset.key === 'j' + j.job && j.dir === 'in' && j.state === 'done');
document.addEventListener('mousedown', e => { const j = e.button === 0 && !e.target.closest('button') && received(e.target.closest('.job')); pull = j ? { j, x: e.clientX, y: e.clientY } : null; });
document.addEventListener('mousemove', e => { if (!pull || !(e.buttons & 1) || Math.hypot(e.clientX - pull.x, e.clientY - pull.y) < 6) return; const { j } = pull; pull = null; run('drag_out', { name: j.name }); });""")
# Idle costs next to nothing: frames only while something on screen moves.
s = must(s, "if (n - beat > 1500) { beat = n; if ([...S.jobs.values()].some(live)) draw(); } } requestAnimationFrame(tick); })();",
         "if (n - beat > 1500) { beat = n; if ([...S.jobs.values()].some(live)) draw(); } } !document.hidden && (S.gag || [...S.jobs.values()].some(j => live(j) || j.end && n - j.end < 900)) ? requestAnimationFrame(tick) : setTimeout(tick, 200); })();")
# Windows paths are shown the Windows way.
s = must(s, "X(S.folder)}", "X(S.folder.replaceAll('/', '\\\\'))}")
s = must(s, "<b>${X(f.path)}</b>", "<b>${X(f.path.replaceAll('/', '\\\\'))}</b>")
write("app.js", s)
write("style.css", read("ui/style.css"))
page("ui", "index.html", '<script src="/app.js"></script>')

# ---------- the far screen's window
s = read("ui-far/app.js")
# Hiding its screen and locking it start off, and are remembered once chosen.
s = must(s, "C = { hide: true, lock: true, ...C };", """C = { ...C, hide: false, lock: false };
try { C = { ...C, ...JSON.parse(localStorage.getItem('joyportal-far') || '{}') }; } catch { /* first run */ }""")
s = must(s, "wish(k) { C[k] = !C[k]; keep(); ", "wish(k) { C[k] = !C[k]; try { localStorage.setItem('joyportal-far', JSON.stringify({ hide: C.hide, lock: C.lock })); } catch { /* not kept */ } ")
write("far.js", s)
write("far.css", read("ui-far/style.css"))
page("ui-far", "far.html", '<script src="/far.js"></script>\n<script src="/far-video.js"></script>', "; connect-src 'self'")

subprocess.run([sys.executable, str(root / "tools" / "unpack.py"), str(root / "ui" / "style.css"), str(root / "ui" / "far.css")], check=True)
