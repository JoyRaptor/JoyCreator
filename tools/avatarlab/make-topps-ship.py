"""TOPPS-1 (12-18): ship the owner's repaired pilot Topps in the app and the pilot.

Reads the repaired Topps the pilot session saved on 11-21 (art/Avatar studio testing assets/Topps-repaired-20261121.character.json,
the owner's own file, not in the repository) and the currently shipped Topps, then writes:

  app/src/main/assets/avatar/topps.character.json   the repaired rig with the shipped pictures, text for text (same art: the
  tools/avatarlab/characters/topps.character.json   repaired file's pictures differ only by being encoded again, at most 1 level)
  app/src/main/assets/avatar/topps.previous.json    the old Topps's parts that differ (root, settings, poses), so the app can tell
                                                    an unchanged copy of the old Topps in the person's folder (ToppsUpgrade)

Run once from the repository top:  python tools/avatarlab/make-topps-ship.py <repaired.character.json>
It refuses to run twice (the shipped file must still be the old Topps) and checks that old = new + previous parts.
"""
import base64
import io
import json
import sys

from PIL import Image, ImageChops

APP = 'app/src/main/assets/avatar/topps.character.json'
PILOT = 'tools/avatarlab/characters/topps.character.json'
PREV = 'app/src/main/assets/avatar/topps.previous.json'
PARTS = ('root', 'settings', 'poses')


def load(p):
    with open(p, encoding='utf-8') as f:
        return json.load(f)


def write(p, o):
    with open(p, 'w', encoding='utf-8', newline='') as f:
        f.write(json.dumps(o, separators=(',', ':')))


def picture(s):
    return Image.open(io.BytesIO(base64.b64decode(s.split(',', 1)[1]))).convert('RGBA')


def main(repaired_path):
    old, rep = load(APP), load(repaired_path)
    if old['poses'][0].get('fours', {}).get('angle') != 101:
        sys.exit('the shipped Topps is not the old 11-19 Topps any more: nothing written')
    if set(old['pictures']) != set(rep['pictures']):
        sys.exit('the repaired file has other pictures: nothing written')
    for k in old['pictures']:                       # same art, picture for picture
        a, b = picture(old['pictures'][k]), picture(rep['pictures'][k])
        if a.size != b.size or max(c[1] for c in ImageChops.difference(a, b).getextrema()) > 1:
            sys.exit('picture ' + k + ' differs in the repaired file: nothing written')
    new = {k: v for k, v in rep.items() if k != 'edited'}
    new['pictures'] = old['pictures']
    for k in old:
        if k not in PARTS and k != 'pictures' and json.dumps(old[k]) != json.dumps(new.get(k)):
            sys.exit('the repaired file changes ' + k + ', which the previous parts do not hold: nothing written')
    prev = {'about': 'TOPPS-1: the Topps the app shipped before 12-18 is the shipped Topps with these parts (ToppsUpgrade)'}
    for k in PARTS:
        prev[k] = old[k]
    back = dict(new)
    back.update({k: prev[k] for k in PARTS})
    for k in old:
        if json.dumps(old[k], sort_keys=True) != json.dumps(back.get(k), sort_keys=True):
            sys.exit('old != new + previous parts at ' + k + ': nothing written')
    write(APP, new)
    write(PILOT, new)
    write(PREV, prev)
    print('written', APP, PILOT, PREV)


if __name__ == '__main__':
    main(sys.argv[1])
