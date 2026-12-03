#!/usr/bin/env python3
"""Job 20: the English ratchet must also see words typed into XML layouts. Run: python -B tools/test_check_hardcoded_english_xml.py"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_hardcoded_english as c

bad = []
def check(name, ok):
    print(("ok   " if ok else "FAIL ") + name)
    if not ok: bad.append(name)

check("a typed label counts", c.count_xml('<Button android:text="Cancel Recording"/>') == 1)
check("a typed contentDescription counts", c.count_xml('<ImageView android:contentDescription="Record voiceover"/>') == 1)
check("a hint counts", c.count_xml('<EditText android:hint="Ask anything..."/>') == 1)
check("@string is fine", c.count_xml('<Button android:text="@string/cancel"/>') == 0)
check("icon ligature is fine", c.count_xml('<TextView android:text="chevron_right"/>') == 0)
check("short or numeric text is fine", c.count_xml('<TextView android:text="1.0x" /><TextView android:text="0 MB"/>') == 0)
check("tools:text is fine", c.count_xml('<TextView tools:text="Project Name"/>') == 0)
check("URL and path are fine", c.count_xml('<TextView android:text="http://192.168.1.100:8080/"/><TextView android:text="/live.m3u8"/>') == 0)
check("L18-ok line is skipped", c.count_xml('<TextView android:text="Example words"  <!-- L18-ok -->') == 0)
check("one line counts once", c.count_xml('<X android:text="Hello there" android:hint="Type here"/>') == 1)
sys.exit(1 if bad else 0)
