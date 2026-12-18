// K5: hop = "Through it"; new lane = Through it's bold arrow drawn the owner's way
// (two lanes on the left become three on the right; the arrow bends from its lane into the new one between).
const sv = b => `<svg viewBox="0 0 24 24" fill="currentColor" xmlns="http://www.w3.org/2000/svg">${b}</svg>`;
const flipY = b => `<g transform="translate(0 24) scale(1 -1)">${b}</g>`;
const hop = '<path d="M12 1.5l6.5 7h-4v13h-5v-13h-4z"/>' +
  '<rect x="1.5" y="12" width="6" height="4" rx="2"/><rect x="16.5" y="12" width="6" height="4" rx="2"/>';
const add =
  '<rect x="1.5" y="3.5" width="5.5" height="4" rx="2"/>' +                        // left: the lane above it
  '<path d="M3.5 18.5H6.5C10.5 18.5 10 12 14 12H15.5" fill="none" stroke="currentColor" stroke-width="4.6" stroke-linecap="round"/>' + // its lane, bending up
  '<path d="M22.5 12l-7 -5.6v11.2z"/>' +                                          // into the new lane between
  '<rect x="17" y="1" width="5.5" height="3.6" rx="1.8"/>' +                      // right: the lane above
  '<rect x="17" y="19.4" width="5.5" height="3.6" rx="1.8"/>';                    // right: the lane it left
const HYB = { name: 'Through it + your drawing', idea: 'hop: the bold arrow through the split blocker; new lane: the same bold arrow bends from its lane into a new lane opening between two, your drawing in Through it\'s style',
  hopUp: sv(hop), hopDown: sv(flipY(hop)), newAbove: sv(add), newBelow: sv(flipY(add)) };
if (typeof module !== 'undefined') module.exports = HYB;
