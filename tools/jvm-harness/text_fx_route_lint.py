"""STU-C6 (Note 9, 12-07): a text with its own effects (Exposure -3 on white words) exported dark, but the editor
showed it plain white: paused, playing, on open and while the slider moved.

Cause: the 11-28 fix gave TextOverlayLayer.textFxPipFor a picture with the text's effects, but nothing on the phone
ever asked for it. FxLivePreviewController switched the GL composite on for effects on clips and sprites only, and its
plan asked host.imagePipFor only for items in glImageIds (wantsGlExport, which is image-only by design), so the text
never got a layer and its plain view never handed over.

Rules checked:
  - TextOverlayItem.wantsGlPreviewTextFx is "not an image, not hidden, has active effects";
  - sync() switches the composite on for a text whose effects need it;
  - the plan's picture branch lets such a text through to host.imagePipFor (which ends in textFxPipFor);
  - wantsGlExport still keeps texts out (hasExportFx is image-only), so the export does not draw the text twice;
  - the text drawer's Effects tab re-runs the composite on a change (requestGlPreviewResync), or a paused picture keeps
    the old value (Note 9, 12-07: Exposure moved to +3 while paused, the words stayed at -3's 32 until play).
"""
import re
import sys

ITEM = "app/src/main/java/com/fadcam/ui/faditor/model/TextOverlayItem.java"
CTRL = "app/src/main/java/com/fadcam/ui/faditor/compositor/FxLivePreviewController.java"
EDITOR = "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java"


def body_of(src: str, signature: str) -> str:
    i = src.find(signature)
    if i < 0:
        return ""
    j = src.find("{", i)
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[j:k + 1]
    return ""


def main() -> int:
    item = open(ITEM, encoding="utf-8").read()
    ctrl = open(CTRL, encoding="utf-8").read()
    bad = []

    pv = re.sub(r"\s+", "", body_of(item, "public boolean wantsGlPreviewTextFx()"))
    if not pv:
        bad.append("TextOverlayItem has no wantsGlPreviewTextFx()")
    elif not ("!isImage()" in pv and "!isHidden()" in pv and "hasActiveFx()" in pv):
        bad.append("wantsGlPreviewTextFx is not 'not image, not hidden, active effects': " + pv)

    ex = re.sub(r"\s+", "", body_of(item, "public boolean hasExportFx()"))
    if "isImage()&&hasActiveFx()" not in ex:
        bad.append("hasExportFx is no longer image-only: the export would draw a text twice")

    sync = body_of(ctrl, "void sync(")
    if not re.search(r"getTextOverlays\(\)[\s\S]{0,200}wantsGlPreviewTextFx\(\)[\s\S]{0,60}objectFx\s*=\s*true", sync):
        bad.append("sync() never switches the composite on for a text's own effects")

    gate = re.search(r"if\s*\(o != null && \(([^\n]*)\)\)\s*\{\s*\n\s*FxPreviewTextureView\.Pip p = host\.imagePipFor", ctrl)
    if not gate:
        bad.append("could not find the plan branch that calls host.imagePipFor")
    elif "wantsGlPreviewTextFx()" not in gate.group(1):
        bad.append("the plan never asks host.imagePipFor for a text with effects: " + gate.group(1))

    editor = open(EDITOR, encoding="utf-8").read()
    tab = body_of(editor, "private View buildTextFxTab(")
    changed = body_of(tab, "public void onFxChanged()")
    if not changed:
        bad.append("could not find the text drawer's onFxChanged")
    elif "requestGlPreviewResync()" not in changed:
        bad.append("the text drawer's onFxChanged never re-runs the GL composite: a paused picture goes stale")

    for b in bad:
        print("FAIL:", b)
    print("text fx route: %d checks, %d failed" % (5, len(bad)))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
