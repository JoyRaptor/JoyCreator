// The notice of who has the mouse. The program tells it which edge and what to say.
window.__cross = ({ side, text }) => {
  document.body.className = '';
  document.querySelector('p').textContent = text;
  void document.body.offsetWidth; // the light runs again
  document.body.className = side;
};
