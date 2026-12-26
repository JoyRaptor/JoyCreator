// The notice of who has the mouse. The program tells it which edge and what to say; `mode` (there, home, visit) and `color`, the other
// computer's own, are used when they come. Without `mode` the words themselves tell.
window.__cross = ({ side, text, mode, color }) => {
  const b = document.body, m = mode || (/ is back /.test(text) ? 'home' : / has your mouse/.test(text) ? 'visit' : 'there');
  b.className = '';
  document.querySelector('p').textContent = text;
  if (color) b.style.setProperty('--c', color); else b.style.removeProperty('--c');
  void b.offsetWidth; // the light runs again
  // The two stand as they do on the desk: a computer off the left side is drawn on the left.
  b.className = side + ' ' + m + (side === 'left' ? ' turned' : '');
};
