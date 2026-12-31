// Controls: where the hexagons lie, and the order he gives them. Run: node --test portal/ui-test
const test = require('node:test'), assert = require('node:assert');
const C = require('../ui/controls.js'), B = require('../ui/padbook.js');

test('the small home: two rows, Add and AutoX side by side on top, his own after them', () => {
  const p = C.small(8, 196);
  assert.equal(p.rows, 2);
  const [add, auto, first, second] = p.at;
  assert.equal(add[1], auto[1]);
  assert(auto[0] > add[0] && first[1] > add[1] && second[1] === first[1] && second[0] > first[0]);
  assert(p.at.every(q => q[1] - p.R >= 0 && q[1] + p.R <= 196), 'none is cut off');
  assert.equal(new Set(p.at.map(String)).size, 8);
});
test('no two hexagons touch, in either home and however many there are', () => {
  for (const n of [2, 3, 9, 40]) for (const p of [C.small(n, 90), C.small(n, 196), C.small(n, 420), C.whole(n, 411, false), C.whole(n, 360, false), C.whole(n, 807, true)])
    p.at.forEach((a, i) => p.at.forEach((b, k) => { if (k > i) assert(Math.hypot(a[0] - b[0], a[1] - b[1]) > p.R * Math.sqrt(3), n + ': ' + i + ' and ' + k); }));
});
test('the whole screen: nothing hangs over the sides', () => {
  for (const [w, land] of [[411, false], [360, false], [807, true]]) for (const q of C.whole(30, w, land).at) assert(q[0] > 40 && q[0] < w - 40);
});
test('a low drawer has one row, a much taller one three', () => {
  assert.equal(C.small(9, 100).rows, 1);
  assert.equal(C.small(9, 250).rows, 2);
  assert.equal(C.small(9, 310).rows, 3);
});

const pad = (id, ready) => ({ id, ready });
test('his order stays: a new pad comes last, one that is gone keeps its place for Undo', () => {
  let order = B.settle([pad('a'), pad('b'), pad('', 'krita')], []);
  assert.deepEqual(order, ['a', 'b', 'ready:krita']);
  order = B.settle([pad('a'), pad('c'), pad('', 'krita')], order);
  assert.deepEqual(order, ['a', 'b', 'ready:krita', 'c']);
  assert.deepEqual(B.arrange([pad('c'), pad('b'), pad('a')], order).map(B.keyOf), ['a', 'b', 'c']);
});
test('a ready pad that became his own stays where it was', () => {
  const order = B.settle([pad('k9'), pad('a')], ['ready:krita', 'a'], d => d.id === 'k9' ? 'krita' : '');
  assert.deepEqual(order, ['k9', 'a']);
});
test('moving one leaves those he does not see alone', () => {
  assert.deepEqual(B.moved(['a', 'gone', 'b', 'c'], ['a', 'b', 'c'], 'c', 0), ['c', 'gone', 'a', 'b']);
  assert.deepEqual(B.moved(['a', 'b', 'c'], ['a', 'b', 'c'], 'a', 2), ['b', 'c', 'a']);
});
test('a pad that runs gets a taller drawer than the home, and leaves the touchpad its room', () => {
  assert(C.wish(1, 755) > C.wish(0, 755) && C.wish(1, 755) <= 270);
  assert(C.wish(1, 560) < 200);
});
