// "How it opens": three small drawings that act out what each choice does, so nothing is a surprise.
// Each starts with what is on the screen at rest, then shows it appear and a file go in.
// Still, they show the open moment. They play while chosen, pointed at or focused.
const WAY_ART = (() => {
  const dev = (x, y, w, h, n, c = '') => `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="2.500" class="wd wd${n} ${c}"/>`;
  const file = c => `<g class="wf ${c}"><path d="M-4-5.500h5l3.500 3.500v7.500h-8.500z"/><path class="wp" d="M1.500 1.500v11l2.700-2.500 1.900 4.300 2.200-1-1.900-4.200 3.700-.3z"/></g>`;
  const scr = t => `<svg class="wa" viewBox="0 0 160 100" aria-hidden="true"><rect x="1" y="1" width="158" height="98" rx="9" class="ws"/><g>${t}</g><path d="M1.600 88h156.800v2a8.400 8.400 0 0 1-8.400 8.400H10A8.400 8.400 0 0 1 1.600 90z" class="wb"/></svg>`;
  const mine = '<rect x="12" y="13" width="70" height="52" rx="4" class="wg"/><path d="M12 22h70" class="wl"/>';
  return {
    shelf: scr(`<rect x="46" y="10" width="104" height="70" rx="6" class="ww"/><path d="M54 18h26" class="wt"/>${dev(55, 34, 25, 17, 0)}${dev(89, 29, 13, 22, 1, 'wgot')}${dev(111, 34, 25, 17, 2)}<path d="M55 56h25M89 56h13M111 56h25" class="wu"/><path d="M58 69h72" class="wl"/>${file('wf-s')}`),
    edge: scr(`${mine}<path d="M157.500 24v44" class="we"/><g class="wslide"><rect x="118" y="6" width="46" height="78" rx="7" class="ww"/>${dev(127, 13, 24, 16, 0)}${dev(133, 36, 13, 21, 1, 'wgot')}${dev(127, 64, 24, 14, 2)}</g>${file('wf-e')}`),
    halo: scr(`${mine}<g class="wbloom"><circle cx="82" cy="45" r="39" class="wh"/><circle cx="82" cy="45" r="27" class="wr"/>${dev(69, 10, 26, 17, 0)}${dev(105, 47, 13, 21, 1, 'wgot')}${dev(43, 50, 25, 16, 2)}</g>${file('wf-h')}`),
  };
})();
const WAY_SAY = {
  shelf: ['A window', 'Everything in sight. Best to start with.'],
  edge: ['A thin line on the side', 'Drag a file to it and your devices slide out.'],
  halo: ['Nothing on screen', 'Your devices open around your mouse when you call them.'],
};
