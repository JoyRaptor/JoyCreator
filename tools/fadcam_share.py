#!/usr/bin/env python3
"""How much of the app is still FadCam's, by block (FREE-1's counting, 2026-10-28).

A file of the first commit (a snapshot of FadCam) keeps as many FadCam lines as it had, less those deleted since, renames
followed, never more than it has now. Java and Kotlin of the app module. A line reworded a little counts as rewritten; this
is a measure of work left, not a legal finding.

    python tools/fadcam_share.py [commit] [--files BLOCK]
"""
import re
import subprocess
import sys

SNAPSHOT = '5abcbbe52'
ROOT = 'app/src/main/java/'
# First match wins; paths under com/fadcam/.
BLOCKS = [
    ('Old settings pages', r'.*Settings(Fragment|HomeFragment)|ui/(Prefs|InputAction|picker/)|shortcuts/|util/PreferencesBackup'),
    ('Watch', r'ui/Watch|.*Watch(Main|Remote|Camera)'),
    ('Players and classic screens', r'service/(?!FadRec)|service/.*(Batch|Records|File)'),
    ('Screen drawing', r'fadrec/ui/(annotation|overlay)|fadrec/ui/.*(Annot|Draw|Layer|Shape|Page|Blackboard|Snapshot)|fadrec/ui/.*Project'),
    ('Detection', r'forensics/|motion/|ui/.*(Forensic|Motion|Detection)'),
    ('Remote', r'streaming/|ui/.*(Remote|Stream|Cloud)|cloud/'),
    ('Recording engine', r'(services|service|opengl|dualcam|camera|media|fadrec|visualizer|watermark)/(?!.*ui/)|.*(Recording(Service|Control)|CameraX|Watermark(?!.*Fragment))'),
    ('Camera Home', r'ui/(HomeFragment|HomeSidebar|Fullscreen|FadCam|FadRecHome|.*Preview|.*CameraC|.*Home)|dualcam/ui/|fadrec/ui/FadRecHome|MainActivity'),
    ('Players and classic screens', r'ui/(.*(Record|Video|Trash|Player|Playback|Thumbnail|Gallery|Seek|Waveform|Audio)|faditor/.*Classic)|playback/|player/'),
    ('Studio', r'ui/faditor/'),
]


def git(*a):
    return subprocess.run(['git', *a], capture_output=True, text=True, encoding='utf-8', errors='replace', check=True).stdout


def main():
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    show = args.pop() if '--files' in sys.argv else None
    head = args[0] if args else 'HEAD'
    old = {}
    for line in git('grep', '-c', '', SNAPSHOT, '--', ROOT).splitlines():
        _, path, n = line.rsplit(':', 2)
        old[path] = int(n)
    now = {}
    for line in git('grep', '-c', '', head, '--', ROOT).splitlines():
        _, path, n = line.rsplit(':', 2)
        now[path] = int(n)
    java = lambda p: p.endswith(('.java', '.kt'))
    left = {}
    seen = set()
    parts = git('diff', '--numstat', '-M', '-z', SNAPSHOT, head, '--', ROOT).split('\0')
    i = 0
    while i < len(parts) - 1:
        _, gone, path = parts[i].split('\t')
        was = path
        if not path:                                    # renamed: the two names follow
            was, path = parts[i + 1], parts[i + 2]
            i += 2
        i += 1
        seen.add(was)
        if java(path) and was in old and path in now and gone != '-':
            left[path] = max(0, min(old[was] - int(gone), now[path]))
    for path, n in old.items():
        if path not in seen and java(path) and path in now:
            left[path] = n
    total = sum(n for p, n in now.items() if java(p))
    blocks = {}
    for path, n in left.items():
        if not n:
            continue
        short = path.replace(ROOT, '').replace('com/fadcam/', '')
        name = next((b for b, rule in BLOCKS if re.match(rule, short)), 'The rest')
        blocks.setdefault(name, []).append((n, now[path], short))
    whole = sum(left.values())
    print(f'{head}: {whole:,} FadCam lines of {total:,} ({100 * whole / total:.1f}%)')
    for name, files in sorted(blocks.items(), key=lambda b: -sum(f[0] for f in b[1])):
        print(f'{sum(f[0] for f in files):8,}  {len(files):4} files  {name}')
        if show and show.lower() in name.lower():
            for n, all_, short in sorted(files, reverse=True):
                print(f'            {n:6,} of {all_:6,}  {short}')


if __name__ == '__main__':
    main()
