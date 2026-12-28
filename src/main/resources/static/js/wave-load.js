/* Spinners: a full-page one while another page is on its way, and window.WaveBusy(el) for one section. */
(function () {
  'use strict';
  var cover, timer, giveUp;
  function show() {
    clearTimeout(timer);
    timer = setTimeout(function () {
      if (!cover) { cover = document.createElement('div'); cover.className = 'wl-cover'; cover.setAttribute('role', 'status'); cover.innerHTML = '<span class="wl-spin"></span><span>Loading…</span>'; }
      document.body.appendChild(cover);
      clearTimeout(giveUp); giveUp = setTimeout(function () {
        hide();
        if (window.WaveToast) WaveToast.error('The server did not answer. Check your internet connection, then try again.', 0);
      }, 20000);
    }, 120);
  }
  function hide() { clearTimeout(timer); clearTimeout(giveUp); if (cover) cover.remove(); }
  window.WaveBusy = function (el) {
    var s = document.createElement('div'); s.className = 'wl-section'; s.innerHTML = '<span class="wl-spin"></span>';
    el.classList.add('wl-host'); el.appendChild(s);
    return function () { s.remove(); el.classList.remove('wl-host'); };
  };
  // Dropdowns filled from the server spin by themselves, so the rest of the form stays usable.
  var LISTS = [[/\/fetch-projects/, '#assignedProject, #projectSelect'], [/\/fetch-tasks\//, '#assignedTask, #taskSelect'],
    [/\/fetch-subtasks\//, '#assignedSubtask, #subtaskSelect']];
  var send = window.fetch;
  window.fetch = function (url) {
    var list = LISTS.filter(function (l) { return l[0].test(String(url)); })[0];
    var boxes = list ? [].map.call(document.querySelectorAll(list[1]), function (s) { return s.parentElement; }) : [];
    boxes.forEach(function (b) { b.classList.add('wv-busy'); });
    var done = function () { boxes.forEach(function (b) { b.classList.remove('wv-busy'); }); };
    var request = send.apply(this, arguments);
    if (boxes.length) request.then(done, done);
    return request;
  };
  // File downloads stay on the page, so they never get the cover.
  if (window.navigation) {
    navigation.addEventListener('navigate', function (e) {
      if (e.hashChange || e.destination.sameDocument || e.downloadRequest !== null || /download|export|template/i.test(e.destination.url)) return;
      setTimeout(function () { if (!e.signal.aborted) show(); }, 0);
    });
    navigation.addEventListener('navigateerror', hide);
  }
  addEventListener('pageshow', hide);
  addEventListener('keydown', function (e) { if (e.key === 'Escape') hide(); });
})();
