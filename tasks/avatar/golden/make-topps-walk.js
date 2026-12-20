/* Makes topps-walk.json and topps-walk-jump-fours.json: the web pilot's own walker and solver moving Topps, frame by frame, for
 * the phone's Walker to match (tools/jvm-harness/WalkerTest.java).
 * Run in the pilot page (tools/avatarlab, served by serve.mjs), in the console or over CDP, once per page load:
 *   (<this file's text>)('walk')                          -> topps-walk.json
 *   (<this file's text>)('jump')                          -> topps-walk-jump-fours.json
 *   (<this file's text>)('jump', 'local/<file>.json')     the same drags on another character (a check; not a golden file)
 * 12-19: written again for the repaired Topps (TOPPS-1). Run on the Topps from before the repair it gives back the 11-27 traces.
 */
(async function (kind, url) {
  window.requestAnimationFrame = function () { return 0; };                  // the page's own loop stops (it would step the inputs too)
  await new Promise(function (r) { setTimeout(r, 150); });
  var o = await fetch(url || 'characters/topps.character.json', { cache: 'no-store' }).then(function (r) { if (!r.ok) throw new Error('no character'); return r.json(); });
  delete o.take; AL.img.map = {};
  var app = AL.app, ch = await AL.fromJson(o); ch.demo = 'topps'; ch.pilot = AL.PILOT;
  app.setMode('build'); app.setCharacter(ch, { quiet: true });
  var inp = app.inp, w = inp.walker, set = app.ch.settings, dt = 1 / 30, frames = [], jump = kind === 'jump', n = jump ? 260 : 150;
  set.idle = false; set.blinkAuto = false; set.breathe = false; set.eyesLead = false;
  AL.stages.go(app, 'perform'); inp.take = null; inp.pose.flip = false; w.reset();
  function r4(v) { return +v.toFixed(4); }
  function hand(h) { return h ? [r4(h.x), r4(h.y), h.w ? 1 : 0] : null; }
  for (var i = 0; i < n; i++) {
    if (!jump) {
      if (i === 0) w.grab([0, 0]);
      if (i === 100) w.release();
      if (w.held) w.drag([Math.min(420, i * 9), 0]);
    } else {
      if (i === 0 || i === 150) w.grab([0, 0]);
      if (i === 60 || i === 230) w.release();
      if (w.held) w.drag([0, i < 30 ? -i * 9 : i < 60 ? -270 : i < 150 ? 0 : 170]);
    }
    inp.step(dt);
    var S = inp.S, st = w.stance();
    app.out = app.solver.eval(S, { live: true, dt: dt });
    var f = { rx: r4(S.root.x), ry: r4(S.root.y), rs: r4(S.rootScale), FL: hand(S.hand.FL), FR: hand(S.hand.FR), L: hand(S.hand.L), R: hand(S.hand.R),
      fl: r4(S.foot.FL || 0), fr: r4(S.foot.FR || 0), walk: r4(S.walk || 0), sway: r4(S.sway || 0), bounce: r4(S.bounce || 0), tx: r4(S.turnX || 0), flip: inp.pose.flip ? 1 : 0 };
    if (jump) { f.fours = st && inp.trig[st.trig] ? 1 : 0; f.lv = r4((st && inp.poseLvl[st.id]) || 0); }
    f.armSide = S.armSide; frames.push(f);
  }
  return { format: 'joycreator.walk-trace/1', character: 'Topps', dt: dt,
    script: jump ? 'jump and fall, then all fours: grab; pull up 0..270 over 30 frames, hold to 60, release (falls) to 150; grab at 150 and hold the hips at +170 until 230; release; 260 frames'
      : 'idle, blinks, breathing, eyes-lead off; body grabbed at [0,0]; frame i drags to x = min(420, 9 i) for i < 100, then 420; released at i = 100; 150 frames; S read after inp.step then solver eval live',
    frames: frames };
})
