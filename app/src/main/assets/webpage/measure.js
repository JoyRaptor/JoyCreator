// Run by WebPageRender in a page whose own scripts are off. prepare: bars that follow the scroll stand still, pictures
// that wait for a scroll come now. ready: are they in? measure: every heading and paragraph with a box for each word
// (WebPageText reads it).
(function (what) {
  var root = document.documentElement, all, i;
  if (what === 'prepare') {
    var s = document.createElement('style');
    s.textContent = '*,*::before,*::after{animation-duration:1ms!important;animation-delay:0s!important;' +
      'animation-iteration-count:1!important;transition:none!important;scroll-behavior:auto!important}' +
      'html,body{overflow:visible!important;height:auto!important;max-height:none!important}';
    (document.head || root).appendChild(s);
    all = document.querySelectorAll('body *');
    for (i = 0; i < all.length && i < 60000; i++) {
      var e = all[i], p = getComputedStyle(e).position;
      if (p === 'sticky') e.style.setProperty('position', 'static', 'important');
      if (p === 'fixed') {
        var r = e.getBoundingClientRect();
        if (r.height > innerHeight * 0.6 || r.top > innerHeight / 3) e.style.setProperty('display', 'none', 'important');
        else e.style.setProperty('position', 'absolute', 'important');
      }
    }
    all = document.images;
    for (i = 0; i < all.length; i++) {
      var im = all[i], src = im.getAttribute('data-src') || im.getAttribute('data-original'), set = im.getAttribute('data-srcset');
      im.loading = 'eager';
      if (set && !im.getAttribute('srcset')) im.setAttribute('srcset', set);
      if (src && (!im.getAttribute('src') || /^data:/.test(im.getAttribute('src')))) im.setAttribute('src', src);
    }
    return 'ok';
  }
  if (what === 'ready') {
    var waiting = !!document.fonts && document.fonts.status !== 'loaded';
    all = document.images;
    for (i = 0; i < all.length; i++) if (!all[i].complete) waiting = true;
    return document.readyState === 'complete' && !waiting ? 'yes' : 'no';
  }
  var blocks = [], byElement = new Map(), words = 0, n, b;
  var walk = document.createTreeWalker(document.body || root, NodeFilter.SHOW_TEXT);
  var range = document.createRange(), x0 = scrollX, y0 = scrollY;
  function r1(v) { return Math.round(v * 10) / 10; }
  function blockOf(node) {
    var e = node.parentElement;
    while (e && e.parentElement && /^(inline$|contents|ruby)/.test(getComputedStyle(e).display)) e = e.parentElement;
    return e || root;
  }
  while ((n = walk.nextNode()) && words < 40000) {
    if (!/\S/.test(n.data)) { b = byElement.get(blockOf(n)); if (b) b.space = true; continue; }
    var own = n.parentElement, style = own && getComputedStyle(own);
    if (!own || /^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE|TEXTAREA|OPTION|TITLE)$/i.test(own.tagName)) continue;
    if (style.visibility !== 'visible' || style.opacity === '0' || !own.getClientRects().length) continue;
    var home = blockOf(n);
    b = byElement.get(home);
    if (!b) {
      var h = home.closest('h1,h2,h3,h4,h5,h6');
      b = { l: h ? +h.tagName[1] : 0, p: [], space: false };
      byElement.set(home, b);
      blocks.push(b);
    }
    // a word, or one letter of a script written without spaces
    var find = /[\u2e80-\u9fff\uf900-\ufaff\uff00-\uffef]|[^\s\u2e80-\u9fff\uf900-\ufaff\uff00-\uffef]+/g, m, last = 0;
    while ((m = find.exec(n.data)) && words < 40000) {
      range.setStart(n, m.index);
      range.setEnd(n, m.index + m[0].length);
      var rects = range.getClientRects(), t = (m.index > last || b.space ? ' ' : '') + m[0];
      last = m.index + m[0].length;
      b.space = false;
      for (i = 0; i < rects.length && i < 20; i++) {
        b.p.push(i ? '' : t, r1(rects[i].left + x0), r1(rects[i].top + y0), r1(rects[i].width), r1(rects[i].height));
      }
      words++;
    }
    if (last < n.data.length) b.space = true;
  }
  return JSON.stringify({
    title: document.title || '', w: innerWidth, h: Math.max(root.scrollHeight, document.body ? document.body.scrollHeight : 0),
    pw: !!document.querySelector('input[type=password]'),
    blocks: blocks.map(function (b) { return { l: b.l, p: b.p }; })
  });
})
