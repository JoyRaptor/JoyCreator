// First-pass lane icons (Opus), 24x24, currentColor. Fable polish after 12-22.
const sv = b => `<svg viewBox="0 0 24 24" fill="currentColor" xmlns="http://www.w3.org/2000/svg">${b}</svg>`;
const flipY = b => `<g transform="translate(0 24) scale(1 -1)">${b}</g>`;
// A "Around it": the origin ribbon, the blocker, the free spot; an arrow climbs round the blocker's end
const aUp =
  '<rect x="2" y="2.5" width="9" height="4.5" rx="2.25"/>' +                 // free spot it lands in
  '<rect x="2" y="10" width="12.5" height="4.5" rx="2.25"/>' +               // blocker
  '<rect x="2.9" y="18.4" width="7.2" height="2.7" rx="1.35" fill="none" stroke="currentColor" stroke-width="1.8"/>' +  // where it was
  '<path d="M12.5 19.75h4.25a3 3 0 0 0 3-3V7.75a3 3 0 0 0-3-3H16.4" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>' +
  '<path d="M12.6 4.75l4.3-3.4v6.8z"/>';
// A new lane: the two lanes part, the ribbon slides into the gap with a plus
const aNew =
  '<rect x="2" y="2" width="20" height="3" rx="1.5"/>' +                     // the lane above it
  '<rect x="2" y="9" width="11" height="4.5" rx="2.25"/>' +                  // the ribbon, in the new lane
  '<path d="M18.5 7.75v7M15 11.25h7" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>' +
  '<path d="M7.5 14.6v1.6" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>' +
  '<rect x="2.9" y="18.4" width="9.2" height="2.7" rx="1.35" fill="none" stroke="currentColor" stroke-width="1.8"/>' + // where it was
  '<rect x="14.5" y="18.25" width="7.5" height="3" rx="1.5"/>';               // the rest of its old lane
// B "Through it": a bold arrow passes through a split blocker bar / a plus opens a gap between two bars
const bUp =
  '<path d="M12 1.5l6.5 7h-4v13h-5v-13h-4z"/>' +
  '<rect x="1.5" y="12" width="6" height="4" rx="2"/><rect x="16.5" y="12" width="6" height="4" rx="2"/>';
const bNew =
  '<path d="M2 6.5Q2 3 5.5 3h13q3.5 0 3.5 3.5" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/>' + // lane above, parting
  '<path d="M12 7.5v8M8 11.5h8" stroke="currentColor" stroke-width="3" stroke-linecap="round"/>' +
  '<rect x="3" y="18" width="18" height="4.5" rx="2.25"/>';                   // the ribbon's own lane, it rises from here
const LANE_ICONS = {
  A: { name: 'Around it', idea: 'hop: an arrow climbs round the blocker to the free spot; new lane: the lanes part and the ribbon slides in with a plus',
       hopUp: sv(aUp), hopDown: sv(flipY(aUp)), newAbove: sv(aNew), newBelow: sv(flipY(aNew)) },
  B: { name: 'Through it', idea: 'hop: a bold arrow passes through the split blocker; new lane: the lane above bends away and a plus opens the gap the ribbon rises into',
       hopUp: sv(bUp), hopDown: sv(flipY(bUp)), newAbove: sv(bNew), newBelow: sv(flipY(bNew)) },
};
if (typeof module !== 'undefined') module.exports = LANE_ICONS;
