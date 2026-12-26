// Joybot, when a link drops and when it comes back: the PC's own scene (windows/ui/app.js), for the phone. The picture darkens and he
// wrestles with the plug; back again he bounces. A blink under 1.5 seconds never shows him. The words are the same on both (tested).
(function (root) {
'use strict';
const DOWN=`oops|We’re experiencing technical difficulties.
err|Oh, bother.
err|Fiddlesticks.
join|I’m giving her all I’ve got, Captain!
join|Come on, baby. Hold it together now.
join|Please stand by. Closer. I need a hand.
huh|It was like that when I got here.
join|Righty tighty, lefty... oh no.
oops|Nobody panic. I am panicking.
huh|Who unplugged the sky?
join|This bit goes here. No. Here.
join|Why are there two left ends?
oops|Turn me off and on again? Please don’t.
err|Crumbs.
err|Well, that’s not ideal.
join|Hold still, you wiggly little thing.
join|I had it. I had it!
huh|Somebody tripped over the internet.
err|Good gravy.
err|I’ve seen worse. Not today, but I have.
join|That is a lot of sparks.
join|One more twist should... nope.
huh|Where did everybody go?
join|Hang on. My other hand is busy too.`.split('\n').map(l=>l.split('|')),
UP=`We’re back!
Huzzah!
It lives!
Ta-da!
Told you I had it.
And we’re live!
Boom. Connected.
Good as new. Mostly.
Nobody touch anything.
Did you miss me?
She’s holding, Captain!
Look, Ma, no sparks!
That’s my baby.
Victory dance!
We have liftoff!
Hello again, world!
Fixed it with love. And tape.
Who’s a good little wire?
Back in business!
Snug as a bug.
High five! Anyone?
Hip hip, hooray!
Easy peasy. Ignore the smoke.
The band is back together!`.split('\n').map(l=>['yay',l]);
const ACT = { join: [1, 1, 2, 2, 2, 1, 2, 2, 2, 4, 4, 2, 3, 3, 1, 1], err: [3, 3, 4, 4, 4, 5, 5, 4, 6, 6], oops: [4, 5, 6, 7, 8, 9, 8, 7], huh: [2, 3, 4, 5, 6, 7], yay: [2, 3, 4, 5, 6, 7, 8, 9], spin: [1, 2, 3, 4, 5, 6, 7, 8, 9] };
const WAIT = 1500, LINE = 3600, JOY = 3400;
// Every line once before any comes again, and the plainest one last.
function bag(L, first) {
  let left = [];
  return () => { if (!left.length) { left = [...L].sort(() => Math.random() - .5); if (first) left = [...left.filter(l => l !== first), first]; first = null; } return left.pop(); };
}
// What is left of the wait: the engine says how long the device has been silent already.
const rest = quiet => Math.max(0, WAIT - (quiet > 0 ? quiet : 0));
const api = { DOWN, UP, WAIT, bag, rest };
root.PortalGag = api;
if (typeof module === 'object' && module.exports) module.exports = api;
if (typeof document === 'undefined') return;

const down = bag(DOWN, DOWN[0]), up = bag(UP), calm = matchMedia('(prefers-reduced-motion:reduce)');
const X = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
let el = null, now = null, timer = 0;

function show(mode, d, more) {
  clearInterval(timer);
  now = { mode, d, t: performance.now(), said: performance.now(), line: mode === 'up' ? up() : down(), ...more };
  if (!el) { el = document.createElement('div'); el.id = 'gag'; document.body.appendChild(el); el.addEventListener('click', e => { e.stopPropagation(); const f = now && now.mode === 'down' && now.leave; close(); if (f) f(); }); }
  const ic = n => '<svg viewBox="0 0 24 24">' + (IC[n] || IC.laptop) + '</svg>', color = (PortalColour.stops(d.color) || [])[0] || '#fff';
  el.innerHTML = `<div class="gr"><i>${ic('phone')}</i><svg class="gw" viewBox="0 0 100 60" preserveAspectRatio="none"><path d="M0 30C40 30 50 48 100 33"/></svg><div class="gb"><span></span></div><svg class="gw far" viewBox="0 0 100 60" preserveAspectRatio="none"><path d="M100 30C60 30 50 48 0 33"/></svg><i class="far">${ic(d.kind === 'phone' ? 'phone' : 'laptop')}</i></div><p role="status"></p><small>${mode === 'up' ? '' : X(d.name) + ' dropped off. Trying again.'}</small>`;
  el.style.setProperty('--c', color);
  el.className = 'on ' + mode;
  frame();
  timer = setInterval(frame, 125);
}
function frame() {
  const n = performance.now(), g = now;
  if (!g) return;
  if (g.mode === 'up' && n - g.t > JOY) { close(); return; }
  if (g.mode === 'down' && n - g.said > LINE) { g.line = down(); g.said = n; }
  const act = g.mode === 'up' ? Math.floor((n - g.t) / 900) % 3 === 1 && !calm.matches ? 'spin' : 'yay' : g.line[0], F = ACT[act], i = calm.matches ? F[F.length >> 1] : F[Math.floor((n - g.t) / 125) % F.length];
  const s = el.querySelector('.gb span'), q = el.querySelector('p');
  el.querySelector('.gb').className = 'gb ' + act;
  s.style.backgroundPosition = `${i % 8 / 7 * 100}% ${(i >> 3) * 100}%`;
  if (q.textContent !== g.line[1]) q.textContent = g.line[1];
}
function close() { clearInterval(timer); now = null; if (el) { el.className = ''; el.innerHTML = ''; } }
// lost(d, leave): he stays until the link is back; a tap sends him away, and `leave` goes on without that computer.
Object.assign(api, { lost: (d, leave) => show('down', d, { leave }), back: d => show('up', d, {}), close, mode: () => now ? now.mode : '' });
// Loaded before they are needed: once the link is gone may be too late for a page that came from elsewhere.
for (const k in ACT) new Image().src = 'art/joybot-' + k + '.webp';
})(typeof window === 'undefined' ? globalThis : window);
