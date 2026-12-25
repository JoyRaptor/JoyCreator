#!/usr/bin/env python3
"""Makes app/src/main/assets/log/words.txt: the words the app itself writes in its log lines.

The debug log is a file people send to strangers, so cc.joycreator.log.Scrub keeps only these words of a line; any other
word may be a person's own and shows as "...". Run it now and then: a word that is not in the list yet is only not shown.

    python -B tools/make_log_words.py
"""
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parent.parent
SOURCES = [ROOT / "app/src/main/java", ROOT / "studiokit/src/main/java"]
OUT = ROOT / "app/src/main/assets/log/words.txt"

# what Android and Java say of a fault, so its reason can be read
FAULTS = """a an the is not no was were be been has have had with without for of to from on in at by and or null
closed already open opened failed failure denied permission permissions device space left file directory such exist exists found missing
read write timeout timed out disconnected connection refused reset broken pipe camera session surface abandoned invalid illegal state
argument released released stopped started running service foreground background allowed start stop bad value index length size bounds
memory allocate allocation byte bytes free until OOM codec decoder encoder configure dequeue queue buffer format unsupported supported
error unknown unable cannot must can could while during method call called attempt invoke virtual reference object interface thread main
wrong only original created view hierarchy touch its views network host resolve reach unreachable operation permitted input output
stream end unexpected corrupt corrupted too many large small busy use used max maximum limit reached cancelled interrupted lock locked
database disk full EACCES ENOENT ENOSPC EPERM EIO EROFS EPIPE EBUSY I O"""

CALL = re.compile(r"\bF?Log\.(?:d|i|w|e|v|wtf)\(")
STRING = re.compile(r'"((?:\\.|[^"\\\n])*)"')
WORD = re.compile(r"[^\W\d][\w$']*")
ENUM = re.compile(r"\benum\s+\w+[^{]*\{([^;}]*)")


def call_text(text, at):
    depth, quote, i = 1, None, at
    while i < len(text) and depth:
        c = text[i]
        if quote:
            if c == "\\":
                i += 1
            elif c == quote:
                quote = None
        elif c in "\"'":
            quote = c
        elif c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        i += 1
    return text[at:i]


def main():
    words = set(FAULTS.split())
    for root in SOURCES:
        for path in sorted(root.rglob("*.java")):
            text = path.read_text(encoding="utf-8")
            words.add(path.stem)
            for m in CALL.finditer(text):
                for s in STRING.findall(call_text(text, m.end())):
                    s = re.sub(r"%[-+#0 ,(]*\d*(?:\.\d+)?[a-zA-Z]", " ", s)
                    words.update(WORD.findall(re.sub(r"\\.", " ", s)))
            for body in ENUM.findall(text):
                words.update(re.findall(r"(?:^|[,{])\s*([A-Z][A-Z0-9_]*)\b", body))
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(sorted(words)) + "\n", encoding="utf-8", newline="\n")
    print(f"{len(words)} words in {OUT.relative_to(ROOT).as_posix()}")


if __name__ == "__main__":
    main()