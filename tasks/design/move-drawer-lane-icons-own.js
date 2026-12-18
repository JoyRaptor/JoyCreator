// K4 "Your drawing" (owner sketch 12-18): lane dots at both ends, the ribbon bends from lane to lane.
// Bright dots = the lane it leaves (left) and the lane it lands in (right); the rest are dark.
const sv = b => `<svg viewBox="0 0 24 24" fill="currentColor" xmlns="http://www.w3.org/2000/svg">${b}</svg>`;
const flipY = b => `<g transform="translate(0 24) scale(1 -1)">${b}</g>`;
const dot = (x, y, on) => `<circle cx="${x}" cy="${y}" r="1.9"${on ? '' : ' opacity=".32"'}/>`;
const body = '<rect x="6.25" y="3" width="11.5" height="18" rx="1.5" opacity=".3"/>';
const ribbon = d => `<path d="${d}" fill="none" stroke="currentColor" stroke-width="3.2"/>`;
// new lane above: two lanes on the left become three on the right; the bottom lane's ribbon wedges into the new middle one
const ownNew = body +
  ribbon('M6.25 16H9c3 0 3-4 6-4h2.75') +
  dot(2.6, 8, false) + dot(2.6, 16, true) +
  dot(21.4, 5, false) + dot(21.4, 12, true) + dot(21.4, 19, false);
// hop up (my extension in the same language): three lanes each side; the ribbon arcs from the bottom lane over the middle lane's object to the top lane
const ownHop = '<mask id="hm"><rect width="24" height="24" fill="#fff"/><path d="M6.25 19H9.5c2.6 0 2.4-14 5-14h3.25" fill="none" stroke="#000" stroke-width="5.6"/></mask>' +
  body + '<rect x="6.25" y="10.25" width="11.5" height="3.5" rx="1" mask="url(#hm)"/>' +
  ribbon('M6.25 19H9.5c2.6 0 2.4-14 5-14h3.25') +
  dot(2.6, 5, false) + dot(2.6, 12, false) + dot(2.6, 19, true) +
  dot(21.4, 5, true) + dot(21.4, 12, false) + dot(21.4, 19, false);
const OWN = { name: 'Your drawing', idea: 'your sketch: lane dots at each end, the ribbon bends from the lane it leaves (bright dot) to where it lands (bright dot); new lane = two lanes become three; hop = it arcs over the object in its way',
  hopUp: sv(ownHop), hopDown: sv(flipY(ownHop).replace(/hm/g, 'hm2')), newAbove: sv(ownNew), newBelow: sv(flipY(ownNew)) };
if (typeof module !== 'undefined') module.exports = OWN;
