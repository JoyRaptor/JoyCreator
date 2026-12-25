#!/usr/bin/env python3
"""The untidy documents library_doc_hard.sh opens."""
import os
import sys

from PIL import Image

out = sys.argv[1]
os.makedirs(out, exist_ok=True)
line = "The quick brown fox jumps over the lazy dog, and then it sits down for a while.\n"


def put(name, text, enc="utf-8"):
    with open(os.path.join(out, name), "wb") as f:
        f.write(text.encode(enc))


para = " ".join([line.strip()] * 6)
put("zzbook.md", "".join("## Chapter %d\n\n%s\n\n%s\n\n- one *thing*\n- two\n\n" % (i, para, para) for i in range(1, 281)))
put("zzscript.txt", line * 24000)
put("zzold.txt", "Caf\u00e9 \u201cna\u00efve\u201d \u2014 \u20ac5\r\nsecond line\r\n", "windows-1252")
put("zzmessy.md", """# Not a tidy page

```one line of code``` and the page goes on.

<!-- a note to self --> Words after a note stay.

- one
\t- a tab in
\t\t- two tabs in

See [Mercury](https://en.wikipedia.org/wiki/Mercury_(planet)) and **never closed.

| Name | Qty | Note |
|---|---|
| Apple<br>pie | 3 | red |
| Kiwi | 12 | green | one too many |

| Mon | Tue | Wed | Thu | Fri | Sat | Sun | Week | Total | Notes |
|---|---|---|---|---|---|---|---|---|---|
| paint | paint | rest | ink | ink | film | rest | first | seven | went well |

![[zzhere.png|200]]

![the harbour at night](Pictures/not there.png)

A line with ![](gone.png) inside it, and an address: https://en.wikipedia.org/wiki/Mercury_(planet).

> ### Quoted
> - a list
>
> | in | a quote |
> |---|---|
> | 1 | 2 |
>
> > [!tip] And a callout
> > in there too

>>>>>>>>>>>>>>>> quoted far too deep, and still easy to read on a phone

The last words of the page.
""")
im = Image.new("RGB", (800, 500), (60, 90, 140))
im.paste((240, 200, 120), (200, 120, 600, 380))
im.save(os.path.join(out, "zzhere.png"))
album = "# Sixty photos\n\n"
for i in range(60):
    p = Image.linear_gradient("L").resize((1600, 1200))
    Image.merge("RGB", (p, p.point(lambda v, i=i: (v + i * 4) % 256), Image.new("L", p.size, i * 4))).save(os.path.join(out, "zzp%d.jpg" % i), quality=60)
    album += "Photo %d\n\n![[zzp%d.jpg]]\n\n" % (i, i)
put("zzalbum.md", album)
