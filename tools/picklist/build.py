"""Build the owner's After-Ship Pick List page from tasks/POSTSHIP_IDEAS.json.

Each idea may carry "wave" (1-4, the owner's priority) and "status"
("moved" = planned, "underway" = a worker started it, "done" = proven).
Run:  python -B tools/picklist/build.py [out.html]
then publish the output to the pick-list artifact (the orchestrator does this).
"""
import json, pathlib, sys

root = pathlib.Path(__file__).resolve().parents[2]
ideas = json.loads((root / "tasks" / "POSTSHIP_IDEAS.json").read_text(encoding="utf-8"))
template = (root / "tools" / "picklist" / "template.html").read_text(encoding="utf-8")
data = json.dumps(ideas, ensure_ascii=False).replace("</", "<" + chr(92) + "/")
out = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else root / ".claude" / "artifacts" / "postship_picks.html"
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(template.replace("__DATA__", data), encoding="utf-8")
print(f"{out}: {len(ideas)} ideas, {sum(1 for x in ideas if x.get('wave'))} in a wave")
