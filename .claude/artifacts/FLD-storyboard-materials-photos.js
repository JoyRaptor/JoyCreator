/* Stand-in "photos" for the Story Board materials page: scenes of one day, all painted here by code (no picture from
   anywhere). They are only content to judge the cards by; nothing of this goes into the app. */
var PHOTO = (function () {
  var W = 600, H = 420;
  function rnd(seed) { var a = seed >>> 0; return function () { a = (a + 0x6D2B79F5) | 0; var t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; }; }
  function lin(c, x0, y0, x1, y1, st) { var g = c.createLinearGradient(x0, y0, x1, y1); st.forEach(function (s) { g.addColorStop(s[0], s[1]); }); return g; }
  function rad(c, x, y, r, st) { var g = c.createRadialGradient(x, y, 0, x, y, r); st.forEach(function (s) { g.addColorStop(s[0], s[1]); }); return g; }
  function rect(c, f, x, y, w, h) { c.fillStyle = f; c.fillRect(x, y, w, h); }
  function P(c, d, f) { c.fillStyle = f; c.fill(new Path2D(d)); }
  function S(c, d, s, w) { c.strokeStyle = s; c.lineWidth = w; c.lineCap = 'round'; c.lineJoin = 'round'; c.stroke(new Path2D(d)); }
  function blur(c, px, fn) { c.save(); c.filter = 'blur(' + px + 'px)'; fn(); c.restore(); }
  /* leaves: many small dabs, lit from the upper left */
  function tree(c, r, x, y, rx, ry, n, dark, mid, light) {
    for (var i = 0; i < n; i++) {
      var a = r() * 6.283, d = Math.sqrt(r()), px = x + Math.cos(a) * d * rx, py = y + Math.sin(a) * d * ry;
      var lit = (-(px - x) / rx - (py - y) / ry) * .5 + (r() - .5) * .9;
      c.fillStyle = lit > .35 ? light : lit > -.2 ? mid : dark; c.globalAlpha = .55 + r() * .4;
      c.beginPath(); c.ellipse(px, py, 3 + r() * 6, 2 + r() * 4, r() * 3, 0, 7); c.fill();
    }
    c.globalAlpha = 1;
  }
  function person(c, x, y, h, col, lean, step) {       /* a small standing or running figure */
    c.save(); c.translate(x, y); c.scale(h / 100, h / 100); c.strokeStyle = c.fillStyle = col; c.lineCap = 'round'; c.lineJoin = 'round';
    c.beginPath(); c.arc(lean * 1.2, -91, 8.5, 0, 7); c.fill();
    c.lineWidth = 19; c.beginPath(); c.moveTo(lean * .9, -70); c.lineTo(lean * .2, -48); c.stroke();
    c.lineWidth = 9; c.beginPath(); c.moveTo(0, -45); c.lineTo(step * .5, -24); c.lineTo(step * .35, 0); c.moveTo(0, -45); c.lineTo(-step * .35, -24); c.lineTo(-step, -8); c.stroke();
    c.lineWidth = 6.5; c.beginPath(); c.moveTo(lean, -74); c.lineTo(lean + step * .55, -58); c.lineTo(lean + step * .9, -68); c.moveTo(lean, -74); c.lineTo(lean - step * .6, -60); c.lineTo(lean - step * .5, -46); c.stroke();
    c.restore();
  }
  function finish(c, r, warm, vig) {                   /* what a lens does: a little falloff, a little grain */
    c.globalCompositeOperation = 'multiply'; rect(c, rad(c, W / 2, H / 2, W * .66, [[0, '#fff'], [.6, '#fff'], [1, vig]]), 0, 0, W, H);
    c.globalCompositeOperation = 'soft-light'; rect(c, warm, 0, 0, W, H); c.globalCompositeOperation = 'source-over';
    var d = c.getImageData(0, 0, W, H), p = d.data; for (var i = 0; i < p.length; i += 4) { var n = (r() - .5) * 15; p[i] += n; p[i + 1] += n; p[i + 2] += n; } c.putImageData(d, 0, 0);
  }
  var SCENES = {
    door: function (c, r) {                            /* somebody at the back door, at night */
      rect(c, lin(c, 0, 0, W, H, [[0, '#1b2433'], [1, '#0a0e16']]), 0, 0, W, H);
      for (var y = 0; y < H; y += 17) { rect(c, 'rgba(0,0,0,.3)', 0, y, W, 2); rect(c, 'rgba(140,170,210,.05)', 0, y + 2, W, 2); }
      rect(c, '#0c1119', 212, 40, 196, 350); rect(c, lin(c, 0, 50, 0, 380, [[0, '#ffdf9a'], [.55, '#eda54c'], [1, '#8a4a18']]), 224, 52, 172, 330);
      rect(c, 'rgba(255,240,205,.55)', 240, 70, 60, 120); rect(c, '#3a2412', 306, 52, 8, 330); rect(c, '#3a2412', 224, 200, 172, 7);
      blur(c, 26, function () { P(c, 'M214 392L406 392L520 420L90 420Z', 'rgba(255,180,90,.65)'); c.fillStyle = 'rgba(255,190,100,.25)'; c.beginPath(); c.arc(310, 190, 190, 0, 7); c.fill(); });
      blur(c, 1.4, function () {
        P(c, 'M250 392C246 330 240 262 256 226C264 206 284 200 292 194C280 180 280 148 306 144C334 142 340 176 326 194C338 200 358 208 364 230C376 268 370 330 366 392Z', '#0d0f15');
        S(c, 'M258 228C250 270 250 310 262 332', '#0d0f15', 24); S(c, 'M364 228L388 262L396 236', '#10131b', 20); });
      S(c, 'M283 152C276 170 280 190 290 196M256 232C248 262 247 292 251 318', 'rgba(255,205,130,.75)', 3);
      rect(c, '#20293a', 480, 96, 26, 44); blur(c, 14, function () { c.fillStyle = 'rgba(255,214,150,.9)'; c.beginPath(); c.arc(493, 124, 20, 0, 7); c.fill(); }); rect(c, '#fff2d0', 484, 108, 18, 28);
      rect(c, '#141a24', 60, 300, 70, 92); tree(c, r, 95, 270, 58, 52, 420, '#0d1a15', '#1a3026', '#3c5a43');
      finish(c, r, 'rgba(90,110,160,.35)', '#46506a');
    },
    park: function (c, r) {                            /* the park, late morning */
      rect(c, lin(c, 0, 0, 0, 240, [[0, '#5d9fd6'], [.7, '#bfe0f0'], [1, '#f4efd8']]), 0, 0, W, 260);
      blur(c, 9, function () { [[120, 60, 80, 17], [170, 48, 50, 18], [410, 86, 95, 15], [470, 72, 48, 17], [300, 126, 70, 9]].forEach(function (k) { c.fillStyle = 'rgba(255,255,255,.88)'; c.beginPath(); c.ellipse(k[0], k[1], k[2], k[3], 0, 0, 7); c.fill(); }); });
      blur(c, 2, function () { P(c, 'M0 196C90 160 170 178 260 188C360 160 470 158 600 192L600 260L0 260Z', '#8fb0a6'); P(c, 'M0 220C120 196 240 214 340 210C440 200 520 206 600 214L600 270L0 270Z', '#6f9a70'); });
      rect(c, lin(c, 0, 220, 0, H, [[0, '#a6c964'], [.35, '#79ab46'], [1, '#3c7229']]), 0, 224, W, H);
      P(c, 'M322 228C330 268 270 300 210 340C170 368 150 400 140 420L360 420C350 380 380 340 372 300C364 262 340 244 336 228Z', '#dcc79c');
      P(c, 'M336 228C350 262 392 290 388 320C384 360 372 392 384 420L360 420C350 380 380 340 372 300C364 262 340 244 336 228Z', 'rgba(110,90,50,.35)');
      for (var i = 0; i < 1500; i++) { var gy = 236 + Math.pow(r(), .7) * 190, gx = r() * W; if (Math.abs(gx - 280) < 90 + (gy - 230) * .3) continue; c.strokeStyle = r() > .5 ? 'rgba(214,232,130,.4)' : 'rgba(30,70,20,.35)'; c.lineWidth = 1.3; c.beginPath(); c.moveTo(gx, gy); c.lineTo(gx + r() * 5 - 2, gy - 3 - (gy - 230) * .05); c.stroke(); }
      P(c, 'M470 330C474 280 470 230 462 190L488 190C486 240 492 290 500 332Z', '#5b4128'); blur(c, 6, function () { c.fillStyle = 'rgba(20,50,16,.5)'; c.beginPath(); c.ellipse(520, 338, 120, 17, 0, 0, 7); c.fill(); });
      tree(c, r, 476, 116, 118, 102, 2500, '#2c5a25', '#4f8a35', '#a7cc57');
      tree(c, r, 62, 186, 76, 56, 1000, '#335f38', '#5b8c4b', '#a4c573');
      S(c, 'M196 268L262 268M200 256L258 256M204 268L204 284M254 268L254 284', '#6b3f22', 5);
      person(c, 318, 306, 66, '#c8433a', 1, 9); person(c, 346, 304, 44, '#2f5f9c', 2, 11); S(c, 'M324 270L340 281', '#d8a27c', 4);
      S(c, 'M352 282C372 220 384 170 392 128', 'rgba(255,255,255,.7)', 1.5); c.fillStyle = '#e8384f'; c.beginPath(); c.ellipse(394, 106, 17, 21, .1, 0, 7); c.fill(); c.fillStyle = 'rgba(255,255,255,.6)'; c.beginPath(); c.ellipse(388, 98, 4, 7, .4, 0, 7); c.fill();
      finish(c, r, 'rgba(255,220,150,.35)', '#9aa57c');
    },
    dog: function (c, r) {                             /* the dog, close up */
      rect(c, lin(c, 0, 0, W, H, [[0, '#b5cf7a'], [.5, '#6e9f4a'], [1, '#2f5b2c']]), 0, 0, W, H);
      blur(c, 20, function () { for (var i = 0; i < 26; i++) { c.fillStyle = ['rgba(240,245,170,.5)', 'rgba(40,90,40,.5)', 'rgba(255,255,220,.45)'][i % 3]; c.beginPath(); c.arc(r() * W, r() * H * .8, 14 + r() * 34, 0, 7); c.fill(); } });
      P(c, 'M150 420C160 340 210 300 300 300C390 300 450 340 462 420Z', '#b9793a'); P(c, 'M236 420C240 356 262 330 302 330C344 330 366 360 368 420Z', '#f1dcb8');
      P(c, 'M196 96C140 84 106 130 104 196C102 250 128 286 156 276C184 262 186 200 214 150Z', '#7c4519'); P(c, 'M404 96C460 84 494 130 496 196C498 250 472 286 444 276C416 262 414 200 386 150Z', '#6b3a14');
      P(c, 'M300 50C222 50 184 104 186 176C188 236 214 300 252 330C280 350 320 350 348 330C386 300 412 236 414 176C416 104 378 50 300 50Z', lin(c, 190, 60, 410, 330, [[0, '#e0a357'], [.6, '#c07f38'], [1, '#8f5520']]));
      P(c, 'M300 60C286 100 284 150 262 196C232 214 226 260 240 296C256 332 344 332 360 296C374 260 368 214 338 196C316 150 314 100 300 60Z', lin(c, 240, 100, 360, 320, [[0, '#fff3da'], [1, '#e6cba0']]));
      c.lineCap = 'round'; for (var i = 0; i < 2300; i++) { var a = r() * 6.283, d = Math.sqrt(r()), x = 300 + Math.cos(a) * d * 112, y = 186 + Math.sin(a) * d * 134, mid = Math.abs(x - 300) < 12 + Math.max(0, y - 170) * .55, dx = (x - 300) * .06; c.strokeStyle = mid ? (r() > .5 ? 'rgba(255,250,235,.45)' : 'rgba(170,130,80,.25)') : (r() > .5 ? 'rgba(244,196,120,.4)' : 'rgba(96,52,16,.32)'); c.lineWidth = 1.5; c.beginPath(); c.moveTo(x, y); c.quadraticCurveTo(x + dx, y + 6, x + dx * 1.8, y + 9 + r() * 7); c.stroke(); }
      [[240, 172], [360, 172]].forEach(function (e) { blur(c, 4, function () { c.fillStyle = 'rgba(70,34,8,.75)'; c.beginPath(); c.ellipse(e[0], e[1], 25, 22, 0, 0, 7); c.fill(); }); c.fillStyle = '#1a0d06'; c.beginPath(); c.arc(e[0], e[1], 17, 0, 7); c.fill(); c.fillStyle = '#5c2f10'; c.beginPath(); c.arc(e[0], e[1] + 3, 12, 0, 7); c.fill(); c.fillStyle = '#0a0503'; c.beginPath(); c.arc(e[0], e[1] + 1, 8, 0, 7); c.fill(); c.fillStyle = '#fff'; c.beginPath(); c.arc(e[0] - 6, e[1] - 6, 4.6, 0, 7); c.fill(); });
      S(c, 'M222 140C230 128 246 128 254 136M378 140C370 128 354 128 346 136', 'rgba(90,48,14,.75)', 7);
      P(c, 'M268 296C272 344 284 366 302 366C320 366 330 344 334 296Z', '#e0697a'); S(c, 'M301 306L302 350', 'rgba(150,40,60,.6)', 3);
      S(c, 'M300 262L300 288C296 308 262 308 250 290M300 288C304 308 338 308 350 290', '#4a2410', 5);
      P(c, 'M262 226C268 210 332 210 338 226C342 246 318 266 300 266C282 266 258 246 262 226Z', '#1c1212'); blur(c, 2, function () { c.fillStyle = 'rgba(255,255,255,.55)'; c.beginPath(); c.ellipse(286, 224, 14, 5, -.15, 0, 7); c.fill(); });
      S(c, 'M212 334C260 360 340 360 390 334', '#c02a35', 16); c.fillStyle = '#e8c04a'; c.beginPath(); c.arc(302, 370, 14, 0, 7); c.fill();
      finish(c, r, 'rgba(255,225,150,.35)', '#7c8f5c');
    },
    race: function (c, r) {                            /* the race, low sun */
      rect(c, lin(c, 0, 0, 0, 230, [[0, '#4d5b8c'], [.45, '#d98a6a'], [.8, '#ffc873'], [1, '#ffe9b0']]), 0, 0, W, 240);
      blur(c, 26, function () { c.fillStyle = '#fff3cc'; c.beginPath(); c.arc(420, 196, 54, 0, 7); c.fill(); }); c.fillStyle = '#fffbe8'; c.beginPath(); c.arc(420, 196, 25, 0, 7); c.fill();
      blur(c, 1.5, function () { P(c, 'M0 214L40 198L80 208L130 180L170 206L230 196L270 210L340 200L420 214L500 196L560 208L600 192L600 250L0 250Z', '#6a4a56'); });
      rect(c, lin(c, 0, 226, 0, H, [[0, '#e08f52'], [.4, '#b2563a'], [1, '#5c2a26']]), 0, 226, W, H);
      for (var i = -6; i < 12; i++) S(c, 'M' + (380 + i * 9) + ' 228L' + (300 + i * 110) + ' 420', 'rgba(255,240,215,.75)', 2.6);
      blur(c, 5, function () { [[150, 368, 130], [262, 352, 105], [372, 374, 150], [84, 326, 70]].forEach(function (s) { P(c, 'M' + s[0] + ' ' + s[1] + 'L' + (s[0] - s[2]) + ' ' + (s[1] + 42) + 'L' + (s[0] - s[2] + 32) + ' ' + (s[1] + 48) + 'L' + (s[0] + 14) + ' ' + (s[1] + 3) + 'Z', 'rgba(40,14,20,.5)'); }); });
      person(c, 84, 326, 108, '#4c2c3c', 9, 25); person(c, 262, 354, 158, '#3a2030', 11, 28); person(c, 150, 370, 178, '#2b1826', 11, -30); person(c, 384, 376, 206, '#24121d', 12, 31);
      S(c, 'M409 176C420 200 424 240 408 262M172 212C184 230 186 262 172 282', 'rgba(255,206,130,.85)', 3.5);
      S(c, 'M404 214C470 206 540 224 600 212', '#fff', 9); S(c, 'M404 220C470 212 540 230 600 218', 'rgba(200,60,60,.75)', 2);
      finish(c, r, 'rgba(255,170,80,.4)', '#8a5a50');
    },
    draw: function (c, r) {                            /* a title card drawn in the app */
      rect(c, '#f3ead6', 0, 0, W, H); c.globalAlpha = .9;
      function brush(x0, y0, x1, y1, w, col) { for (var i = 0; i < 26; i++) { var o = (i / 25 - .5) * w; c.strokeStyle = col; c.globalAlpha = .18 + r() * .5; c.lineWidth = w / 15; c.beginPath(); c.moveTo(x0 + r() * 14, y0 + o); c.bezierCurveTo(x0 + (x1 - x0) * .3, y0 + o - 12, x0 + (x1 - x0) * .6, y1 + o + 12, x1 - r() * 26, y1 + o); c.stroke(); } c.globalAlpha = 1; }
      brush(40, 300, 566, 286, 74, '#2f8f9d'); brush(60, 352, 540, 346, 46, '#1f5f78');
      c.globalAlpha = .92; for (var i = 0; i < 70; i++) { var a = i / 70 * 6.283; S(c, 'M' + (300 + Math.cos(a) * 92) + ' ' + (190 + Math.sin(a) * 92) + 'L' + (300 + Math.cos(a) * (106 + r() * 34)) + ' ' + (190 + Math.sin(a) * (106 + r() * 34)), '#f0a02c', 4.5); }
      for (i = 0; i < 60; i++) { c.strokeStyle = i % 3 ? '#f6bc3f' : '#f39a2a'; c.globalAlpha = .6; c.lineWidth = 8; c.beginPath(); c.arc(300 + r() * 6 - 3, 190 + r() * 6 - 3, 6 + i * 1.32, r() * 6, r() * 6 + 5); c.stroke(); }
      c.globalAlpha = 1; S(c, 'M150 150C168 110 196 120 196 150M196 150C200 118 230 112 246 140', '#23303a', 6); S(c, 'M420 104C430 82 448 88 450 104M450 104C454 84 474 82 482 100', '#23303a', 5);
      P(c, 'M250 300L372 296L346 336L276 338Z', '#b8433a'); S(c, 'M310 298L308 176', '#3a2a20', 6); P(c, 'M316 180C356 206 376 246 378 282L316 286Z', '#fbf6ea'); S(c, 'M316 180C356 206 376 246 378 282L316 286Z', '#23303a', 4); P(c, 'M302 196C274 222 260 252 256 284L302 286Z', '#f7d8c8'); S(c, 'M302 196C274 222 260 252 256 284L302 286Z', '#23303a', 4);
      finish(c, r, 'rgba(255,240,210,.2)', '#e6dcc8');
    },
    car: function (c, r) {                             /* the drive, early */
      rect(c, lin(c, 0, 0, 0, 200, [[0, '#a9bccb'], [1, '#e9dcc9']]), 0, 0, W, H);
      tree(c, r, 90, 120, 130, 90, 1500, '#3d5247', '#5d7564', '#9cab8c');
      P(c, 'M260 110L420 40L600 104L600 260L260 260Z', '#d9cdbb'); P(c, 'M238 122L420 34L600 92L600 122L420 62L250 138Z', '#6a4b45'); rect(c, '#8296a5', 300, 146, 64, 58); rect(c, '#f3e2b4', 304, 150, 26, 50); rect(c, '#f3e2b4', 334, 150, 26, 50); rect(c, '#5f7280', 440, 140, 130, 122); for (var i = 0; i < 6; i++) rect(c, 'rgba(255,255,255,.14)', 440, 144 + i * 20, 130, 3);
      rect(c, lin(c, 0, 250, 0, H, [[0, '#8d8c8a'], [1, '#56565a']]), 0, 254, W, H); P(c, 'M0 254L200 254L60 420L0 420Z', '#6d8a52');
      for (i = 0; i < 900; i++) { c.fillStyle = r() > .5 ? 'rgba(255,255,255,.12)' : 'rgba(0,0,0,.14)'; c.fillRect(r() * W, 258 + r() * 162, 3, 1.6); }
      blur(c, 9, function () { c.fillStyle = 'rgba(10,12,20,.75)'; c.beginPath(); c.ellipse(330, 354, 205, 20, 0, 0, 7); c.fill(); });
      P(c, 'M130 336C126 298 140 278 192 268C222 224 252 210 320 208C390 208 420 226 456 266C506 272 528 290 528 334C528 346 520 350 508 350L148 350C136 350 131 346 130 336Z', lin(c, 0, 210, 0, 350, [[0, '#e8644f'], [.42, '#c93b30'], [1, '#6d1718']]));
      P(c, 'M212 266C238 234 260 224 306 223L306 266Z', '#2c3a47'); P(c, 'M318 223C376 222 398 236 432 266L318 266Z', '#35454f'); P(c, 'M232 262C250 240 268 230 290 228L262 264Z', 'rgba(255,255,255,.4)');
      S(c, 'M150 290C260 280 400 280 514 292', 'rgba(255,220,200,.55)', 3); S(c, 'M312 224L312 344', 'rgba(60,10,10,.55)', 2);
      [[208, 346], [446, 346]].forEach(function (w) { c.fillStyle = '#15161a'; c.beginPath(); c.arc(w[0], w[1], 35, 0, 7); c.fill(); c.fillStyle = '#a9afb5'; c.beginPath(); c.arc(w[0], w[1], 20, 0, 7); c.fill(); for (i = 0; i < 5; i++) { var a = i * 1.257; S(c, 'M' + w[0] + ' ' + w[1] + 'L' + (w[0] + Math.cos(a) * 18) + ' ' + (w[1] + Math.sin(a) * 18), '#53585f', 5); } });
      blur(c, 7, function () { c.fillStyle = '#fff6cf'; c.beginPath(); c.ellipse(518, 300, 18, 11, 0, 0, 7); c.fill(); }); c.fillStyle = '#fffdf0'; c.beginPath(); c.ellipse(516, 300, 10, 7, 0, 0, 7); c.fill();
      finish(c, r, 'rgba(255,215,170,.3)', '#84888f');
    },
    cake: function (c, r) {                            /* the candles, lights out */
      rect(c, rad(c, 300, 190, 380, [[0, '#6e3a22'], [.5, '#2e1614'], [1, '#0d0709']]), 0, 0, W, H);
      blur(c, 7, function () { [[86, 170, 58], [520, 160, 62]].forEach(function (f, i) { c.fillStyle = i ? '#a9643c' : '#b9774a'; c.beginPath(); c.ellipse(f[0], f[1], f[2] * .72, f[2], 0, 0, 7); c.fill(); c.fillStyle = '#24120e'; c.beginPath(); c.ellipse(f[0] + (i ? 14 : -14), f[1] - 34, f[2] * .8, f[2] * .72, 0, 0, 7); c.fill(); c.fillStyle = i ? '#4c3a6a' : '#6a2f3a'; c.fillRect(f[0] - 90, f[1] + 52, 180, 170); }); });
      rect(c, lin(c, 0, 330, 0, H, [[0, '#6a3a1f'], [1, '#2a140c']]), 0, 336, W, H);
      c.fillStyle = '#d8c3a8'; c.beginPath(); c.ellipse(300, 348, 190, 27, 0, 0, 7); c.fill();
      P(c, 'M150 236L150 338C190 366 410 366 450 338L450 236Z', lin(c, 150, 0, 450, 0, [[0, '#b86d77'], [.45, '#f6c3c4'], [1, '#8a4654']])); S(c, 'M150 290C200 314 400 314 450 290', '#fff0e4', 9);
      c.fillStyle = '#fde8dc'; c.beginPath(); c.ellipse(300, 236, 150, 31, 0, 0, 7); c.fill(); for (var i = 0; i < 13; i++) P(c, 'M' + (150 + i * 23.4) + ' 238C' + (150 + i * 23.4) + ' ' + (264 + (i % 3) * 13) + ' ' + (170 + i * 23.4) + ' ' + (264 + (i % 3) * 13) + ' ' + (173 + i * 23.4) + ' 238Z', '#fde8dc');
      [[204, 234], [244, 246], [290, 226], [330, 248], [372, 230], [402, 240]].forEach(function (k, i) { rect(c, ['#58b7c9', '#f2c14e', '#e8657a'][i % 3], k[0] - 4, k[1] - 64, 8, 64); blur(c, 14, function () { c.fillStyle = 'rgba(255,190,80,.75)'; c.beginPath(); c.arc(k[0], k[1] - 80, 24, 0, 7); c.fill(); }); P(c, 'M' + k[0] + ' ' + (k[1] - 104) + 'c11 16 9 34 0 38c-9 -4 -11 -22 0 -38Z', '#ffd873'); P(c, 'M' + k[0] + ' ' + (k[1] - 90) + 'c6 10 5 20 0 22c-5 -2 -6 -12 0 -22Z', '#fffbe6'); });
      finish(c, r, 'rgba(255,150,60,.35)', '#5a4238');
    }
  };
  var made = {};
  function get(name) { if (!made[name]) { var v = document.createElement('canvas'); v.width = W; v.height = H; SCENES[name](v.getContext('2d', { willReadFrequently: true }), rnd(name.length * 977 + name.charCodeAt(0))); made[name] = v; } return made[name]; }
  get.names = Object.keys(SCENES); return get;
})();
