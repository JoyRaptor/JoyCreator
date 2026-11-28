"""Add the 40 full-size papers to catalogue.json and put the chooser in the owner's order (2026-11-28):
newest and most practical first. Usage: python order_library.py <catalogue with the eval_ rows> <assets/paper folder>

The order is the order of the Background row and the Surface row in the paper sheet (they follow the catalogue).
Ids stay as they are: documents store them.
"""
import json, os, sys

src, folder = sys.argv[1:3]
NAMES = {
    'eval_expanded_handled': 'White paper, gently handled', 'eval_expanded_light': 'White paper, lightly crumpled',
    'eval_expanded_firm': 'White paper, firmly crumpled',
    'eval_owner_8': 'Rice paper, white', 'eval_owner_7': 'Rice paper, tan', 'eval_earlier_rice_cool_01': 'Rice paper, cool 1',
    'eval_earlier_rice_cool_02': 'Rice paper, cool 2',
    'eval_owner_4': 'Construction paper, blue', 'eval_earlier_construction_tan_01': 'Construction paper, tan 1',
    'eval_earlier_construction_tan_02': 'Construction paper, tan 2', 'eval_owner_1': 'Cardboard',
    'eval_owner_9': 'Thai paper 1', 'eval_owner_10': 'Thai paper 2',
    'eval_linen_1': 'Linen canvas 1', 'eval_linen_2': 'Linen canvas 2', 'eval_linen_3': 'Linen canvas 3',
    'eval_duck_1': 'Cotton duck canvas 1', 'eval_duck_2': 'Cotton duck canvas 2', 'eval_duck_3': 'Cotton duck canvas 3',
    'eval_jute_2': 'Jute canvas 1', 'eval_jute_3': 'Jute canvas 2',
    'eval_fabric_1': 'Fabric 1', 'eval_fabric_2': 'Fabric 2', 'eval_fabric_3': 'Fabric 3',
    'eval_silk_1': 'Silk 1', 'eval_silk_2': 'Silk 2', 'eval_silk_3': 'Silk 3',
    'eval_parchment_1': 'Parchment 1', 'eval_parchment_2': 'Parchment 2', 'eval_parchment_3': 'Parchment 3',
    'eval_papyrus_1': 'Papyrus 1', 'eval_papyrus_2': 'Papyrus 2', 'eval_papyrus_3': 'Papyrus 3',
    'eval_earlier_papyrus_01': 'Papyrus 4', 'eval_earlier_papyrus_02': 'Papyrus 5', 'eval_earlier_papyrus_03': 'Papyrus 6',
    'eval_cement_1': 'Cement', 'eval_owner_2': 'Chalkboard, black', 'eval_earlier_chalkboard_green_02': 'Chalkboard, green 1',
    'eval_earlier_chalkboard_green_03': 'Chalkboard, green 2',
}
NEW = list(NAMES)
EVERYDAY = NEW[:13]                      # white papers, rice, construction, cardboard, Thai
ART = ['drawing_paper', 'bristol_paper', 'watercolour_cold', 'watercolour_hot', 'watercolour_rough']  # today's working papers
REST_NEW = NEW[13:]                      # canvases, cloth, skins, stone, boards

e = json.load(open(src, encoding='utf8'))
p = os.path.join(folder, 'catalogue.json')
raw = open(p, 'rb').read()
crlf = b'\r\n' in raw
c = json.loads(raw.decode('utf8'))
es = {s['id']: s for s in e['surfaces']}; el = {l['id']: l for l in e['looks']}
looks = {l['id']: l for l in c['looks']}; surfs = {s['id']: s for s in c['surfaces']}
for i in NEW:
    assert len(NAMES[i]) <= 40
    looks[i] = dict(el[i], name=NAMES[i]); surfs[i] = dict(es[i], name=NAMES[i])
    for f in (looks[i]['file'], surfs[i]['file'], surfs[i]['fluid']):
        assert os.path.exists(os.path.join(folder, f)), f
old = [l['id'] for l in c['looks'] if l['id'] not in NAMES]
order = EVERYDAY + ART + REST_NEW + [i for i in old if i not in ART]
assert len(order) == len(set(order)) == len(looks)
c['looks'] = [looks[i] for i in order]
sorder = []
for i in order:
    s = looks[i].get('defaultSurface')
    if s and s not in sorder:
        sorder.append(s)
sorder += [s for s in surfs if s not in sorder]
c['surfaces'] = [surfs[s] for s in sorder]
text = json.dumps(c, indent=2, ensure_ascii=False) + '\n'
open(p, 'wb').write((text.replace('\n', '\r\n') if crlf else text).encode('utf8'))
print(len(c['looks']), 'looks,', len(c['surfaces']), 'surfaces')
print('first looks:', [l['name'] for l in c['looks'][:8]])
