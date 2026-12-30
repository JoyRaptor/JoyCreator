#!/usr/bin/env python3
"""The backup rules check: in a scratch copy, the sample files fail it, a store left in fails it, and a store the list does
not know fails it, in each place it can stand; what nobody keeps does not.
Run: python -B tools/test_check_backup_rules.py"""
import contextlib, io, os, shutil, sys, tempfile
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import check_backup_rules as c

bad = []
def check(name, ok):
    if not ok: bad.append(name)
    print(("ok   " if ok else "FAIL ") + name)

ROOT = os.path.dirname(HERE)
# Real files of the app that name stores each way: by a word, by a name, and by a name from another file.
REAL = ("app/src/main/java/com/fadcam/ui/faditor/ai/TalkLink.java", "app/src/main/java/com/fadcam/data/VideoIndexDatabase.java",
        "app/src/main/java/com/fadcam/streaming/RemoteTrustStore.java", "app/src/main/java/com/fadcam/Constants.java",
        "app/src/main/java/cc/joycreator/settings/SettingsFile.java")
# The two files as they were before this check: the samples Android Studio writes.
SAMPLE_NEW = """<?xml version="1.0" encoding="utf-8"?><!--
   Sample data extraction rules file; uncomment and customize as necessary.
-->
<data-extraction-rules>
    <cloud-backup>
        <!-- TODO: Use <include> and <exclude> to control what is backed up.
        <include .../>
        -->
    </cloud-backup>
    <!--
    <device-transfer>
        <include .../>
    </device-transfer>
    -->
</data-extraction-rules>
"""
SAMPLE_OLD = """<?xml version="1.0" encoding="utf-8"?><!--
   Sample backup rules file; uncomment and customize as necessary.
-->
<full-backup-content>
    <!--
   <include domain="sharedpref" path="."/>
   <exclude domain="sharedpref" path="device.xml"/>
-->
</full-backup-content>
"""

def run(write=None, change=None):
    """Exit code and words of the check on a scratch copy: the real list, rules and manifest, and a few real files."""
    with tempfile.TemporaryDirectory() as d:
        for f in (c.LIST, c.NEW, c.OLD, c.MANIFEST) + REAL:
            os.makedirs(os.path.dirname(os.path.join(d, f)), exist_ok=True)
            shutil.copy(os.path.join(ROOT, f), os.path.join(d, f))
        for path, words in (write or {}).items():
            os.makedirs(os.path.dirname(os.path.join(d, path)), exist_ok=True)
            with open(os.path.join(d, path), "w", encoding="utf-8") as f: f.write(words)
        for f, old, new, times in change or ():
            with open(os.path.join(d, f), encoding="utf-8") as h: s = h.read()
            assert old in s, old
            with open(os.path.join(d, f), "w", encoding="utf-8") as h: h.write(s.replace(old, new, times))
        out = io.StringIO()
        with contextlib.redirect_stdout(out): code = c.main(["--root", d])
        return code, out.getvalue()

def red(name, says, write=None, change=None):
    code, out = run(write, change)
    check(name, code == 1 and says in out)
def green(name, write=None, change=None):
    code, out = run(write, change)
    check(name, code == 0)

J, K = "app/src/main/java/a/A.java", "joybrush-android/src/main/kotlin/a/A.kt"
FLEET = '<exclude domain="sharedpref" path="joy_fleet.xml"/>'
def section(name):
    """The words of one section of the new rules, to change something in that section alone."""
    with open(os.path.join(ROOT, c.NEW), encoding="utf-8") as f: s = f.read()
    return s[s.index("<" + name):s.index("</" + name + ">")]

check("the scratch copy as it is passes", run()[0] == 0)

# the rules files
red("the sample of the new rules fails", c.NEW + " is still the sample", {c.NEW: SAMPLE_NEW})
red("the sample has no device-transfer section", "has no <device-transfer> section", {c.NEW: SAMPLE_NEW})
red("the sample's cloud-backup takes everything", "cloud-backup has no rule at all", {c.NEW: SAMPLE_NEW})
red("the sample of the old rules fails", c.OLD + " is still the sample", {c.OLD: SAMPLE_OLD})
red("rules that cannot be read fail", c.NEW + " cannot be read", {c.NEW: "<data-extraction-rules><cloud-backup>"})
red("no cloud-backup section fails", "has no <cloud-backup> section",
    change=[(c.NEW, section("cloud-backup") + "</cloud-backup>", "", 1)])
red("no device-transfer section fails", "has no <device-transfer> section",
    change=[(c.NEW, section("device-transfer") + "</device-transfer>", "", 1)])

# a store that must never travel, let through in one set
for name in ("cloud-backup", "device-transfer"):
    red("the joined phones let into %s fails" % name, "joy_fleet must never travel: %s needs its own line" % name,
        change=[(c.NEW, section(name), section(name).replace(FLEET, ""), 1)])
red("the joined phones let into the old rules fails", "joy_fleet must never travel: the old rules needs its own line",
    change=[(c.OLD, FLEET, "", 1)])
red("a line that leaves the settings folder out is not a line of its own", "joy_fleet must never travel: device-transfer needs",
    change=[(c.NEW, section("device-transfer"), section("device-transfer").replace(FLEET, '<exclude domain="sharedpref" path="."/>'), 1)])

# the list and the rules say different things
red("a store that stays, taken by a rule, fails", "file whisper is 'stays' on the list, but device-transfer would take it",
    change=[(c.NEW, "</device-transfer>", '<include domain="file" path="whisper"/></device-transfer>', 1)])
red("a whole folder taken fails for what stays in it", "is 'stays' on the list, but device-transfer would take it",
    change=[(c.NEW, "</device-transfer>", '<include domain="file" path="."/></device-transfer>', 1)])
red("the Trash taken fails", "external Trash is 'stays' on the list, but device-transfer would take it",
    change=[(c.NEW, "</device-transfer>", '<include domain="external" path="."/></device-transfer>', 1)])
red("a database taken fails", "database digital_forensics.db is 'stays' on the list, but cloud-backup would take it",
    change=[(c.NEW, "</cloud-backup>", '<include domain="database" path="."/></cloud-backup>', 1)])
red("work that only moves, put in the cloud set, fails", "file faditor/projects is 'transfer' on the list, but cloud-backup would take it",
    change=[(c.NEW, "</cloud-backup>", '<include domain="file" path="faditor/projects"/></cloud-backup>', 1)])
red("a choice that travels, left out, fails", "prefs wiki_card is 'travels' on the list, but device-transfer leaves it out",
    change=[(c.NEW, "</device-transfer>", '<exclude domain="sharedpref" path="wiki_card.xml"/></device-transfer>', 1)])
red("a verdict changed on the list alone fails", "prefs joy_fleet is 'travels' on the list",
    change=[(c.LIST, "prefs | joy_fleet | never", "prefs | joy_fleet | travels", 1)])
red("a rule for something the list does not know fails", 'path="made_up.xml"> names what the list does not know',
    change=[(c.NEW, "</device-transfer>", '<exclude domain="sharedpref" path="made_up.xml"/></device-transfer>', 1)])
red("a list line that cannot be read fails", "cannot be read (kind | name | verdict | why)",
    change=[(c.LIST, "prefs | wiki_card | travels | a choice", "prefs | wiki_card | travels", 1)])
red("a verdict that is not one of the four fails", "a kind or a verdict that is not known",
    change=[(c.LIST, "prefs | wiki_card | travels", "prefs | wiki_card | maybe", 1)])

# a new store in the code
red("a new store of settings in Java fails", "NEW STORE prefs made_up_store",
    {J: 'class A { void f(android.content.Context c) { c.getSharedPreferences("made_up_store", 0); } }'})
red("one named by a name fails", "NEW STORE prefs made_up_store",
    {J: 'class A { private static final String PREFS = "made_up_store";\n void f(android.content.Context c) { c.getSharedPreferences(PREFS, 0); } }'})
red("one named in another file fails", "NEW STORE prefs made_up_store",
    {J: 'class A { void f(android.content.Context c) { c.getSharedPreferences(Other.PREFS, 0); } }',
     "app/src/main/java/a/Other.java": 'class Other { static final String PREFS = "made_up_store"; }'})
red("one in Kotlin fails", "NEW STORE prefs made_up_store",
    {K: 'private const val STORE = "made_up_store"\nfun f(c: android.content.Context) = c.getSharedPreferences(STORE, 0)'})
red("a name made while the app runs fails", "NEW STORE a store of settings named while the app runs",
    {J: 'class A { void f(android.content.Context c, String who) { c.getSharedPreferences("made_" + who, 0); } }'})
red("a new database fails", "NEW STORE database made_up.db",
    {J: 'class A { Object f(android.content.Context c) { return androidx.room.Room.databaseBuilder(c, A.class, "made_up.db").build(); } }'})
red("a new folder among the app's files fails", "NEW STORE file made_up_folder",
    {J: 'class A { java.io.File f(android.content.Context c) { return new java.io.File(c.getFilesDir(), "made_up_folder"); } }'})
red("a new folder on shared storage fails", "NEW STORE external made_up_folder",
    {K: 'fun f(c: android.content.Context) = java.io.File(c.getExternalFilesDir(null), "made_up_folder")'})
red("the real store of the computer link, taken off the list, fails", "NEW STORE prefs JoyTalkLink",
    change=[(c.LIST, "prefs | JoyTalkLink | never | the link to the person's computer\n", "", 1),
            (c.NEW, '<exclude domain="sharedpref" path="JoyTalkLink.xml"/>', "", -1), (c.OLD, '<exclude domain="sharedpref" path="JoyTalkLink.xml"/>', "", -1)])
red("the real main settings, named in another file, taken off the list, fail", "NEW STORE prefs app_prefs",
    change=[(c.LIST, "prefs | app_prefs | never", "prefs | app_prefs_old | never", 1),
            (c.NEW, 'path="app_prefs.xml"', 'path="app_prefs_old.xml"', -1), (c.OLD, 'path="app_prefs.xml"', 'path="app_prefs_old.xml"', -1)])
red("the file that opens stores by its own list, taken off the list, fails", "named while the app runs (store)",
    change=[(c.LIST, "made-in-code | app/src/main/java/cc/joycreator/settings/SettingsFile.java", "made-in-code | app/src/main/java/a/Gone.java", 1)])

# the manifest
red("allowBackup switched on without the list fails", 'android:allowBackup is not "false" as the list says',
    change=[(c.MANIFEST, 'android:allowBackup="false"', 'android:allowBackup="true"', 1)])
red("a manifest that no longer names the rules fails", "android:dataExtractionRules no longer names",
    change=[(c.MANIFEST, ' android:dataExtractionRules="@xml/data_extraction_rules"', "", 1)])
red("a list that does not say what allowBackup is fails", "does not say what android:allowBackup is",
    change=[(c.LIST, "manifest | allowBackup | false", "# manifest | allowBackup | false", 1)])

# what nobody keeps
green("a store named only in a comment passes",
      {J: 'class A { // c.getSharedPreferences("made_up_store", 0);\n /* new File(c.getFilesDir(), "made_up_folder") */ }'})
green("a store in code for tests passes",
      {"app/src/test/java/a/A.java": 'class A { void f(android.content.Context c) { c.getSharedPreferences("made_up_store", 0); } }',
       "app/src/main/java/a/ATest.java": 'class ATest { void f(android.content.Context c) { c.getSharedPreferences("made_up_store", 0); } }'})
green("a file inside a folder the list knows passes",
      {J: 'class A { java.io.File f(android.content.Context c) { return new java.io.File(c.getFilesDir(), "faditor/projects/x/y.json"); } }'})
green("a known store opened in a new place passes",
      {J: 'class A { void f(android.content.Context c) { c.getSharedPreferences("wiki_card", 0); } }'})

print("\n%d failed" % len(bad) if bad else "\nall passed")
sys.exit(1 if bad else 0)
