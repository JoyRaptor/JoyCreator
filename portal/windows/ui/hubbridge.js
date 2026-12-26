// The pads' room inside the PC's window speaks through that window: its commands go up, the program's events come down.
(function () {
  'use strict';
  var heard = {};
  window.__portalNative = 1;             // no tour of the theme page
  window.portal = {
    cmd: function (name, args) { return window.parent.hubCmd(name, args || {}); },
    on: function (name, fn) { (heard[name] = heard[name] || []).push(fn); }
  };
  window.hubEvent = function (name, data) {
    (heard[name] || []).slice().forEach(function (fn) { try { fn(data); } catch (e) { console.error(e); } });
  };
})();
