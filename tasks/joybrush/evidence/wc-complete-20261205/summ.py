# Summarise bench logs: one row per (run file, case, brush).
import glob, json, os, re, sys
root = sys.argv[1]
for label in (sys.argv[2:] or ["main", "branch"]):
    for f in sorted(glob.glob(os.path.join(root, f"run_{label}", "*.log")), key=lambda p: (len(os.path.basename(p)), p)):
        name = os.path.basename(f)[:-4]
        warm = [l.split("JoyBrushWatercolour: ")[1].strip() for l in open(f, errors="replace") if "JoyBrushWatercolour: warm" in l]
        for line in open(f, errors="replace"):
            if "JoyBrushPerf: {" not in line: continue
            d = json.loads(line.split("JoyBrushPerf: ", 1)[1])
            if "case" not in d or "firstFrameMs" not in d:
                if d.get("case") == "wcReopenProbe": print(label, name, json.dumps(d))
                continue
            print(f"{label:6} {name:16} {d['brush'][:26]:26} {d['case']:9} first {d['firstFrameMs']:7.1f}  busy p50 {d['busyMs']['p50']:5.1f} p95 {d['busyMs']['p95']:6.1f} max {d['busyMs']['max']:6.1f}"
                  f"  >34ms {d['gapsOver34']:3}  idleAfterUp {d.get('observedIdleAfterUpMs')}  refusals {d.get('observation',{}).get('refusals')}")
        if warm: print(f"{label:6} {name:16} warm pieces: {'; '.join(warm[:6])}")
        for l in open(f, errors="replace"):
            if "AndroidRuntime" in l or "FATAL" in l: print(label, name, "CRASH", l.strip()[:200])
