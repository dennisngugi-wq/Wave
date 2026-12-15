/* One date picker everywhere: month and year dropdowns and the days 1 to end. The value stays yyyy-mm-dd. */
(function () {
  'use strict';
  var MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  var pop, input, year, month;
  function iso(d) { return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); }
  function dress(i) {
    if (i.dataset.wd) return;
    i.dataset.wd = '1'; i.dataset.max = i.max || iso(new Date()); i.dataset.min = i.min || '';
    i.type = 'text'; i.readOnly = true; i.placeholder = 'Select date'; i.autocomplete = 'off'; i.classList.add('wd-input');
  }
  function scan() { document.querySelectorAll('input[type=date]').forEach(dress); }
  function close() { if (pop) { pop.remove(); pop = null; } }
  function pick(value) {
    input.value = value;
    input.dispatchEvent(new Event('input', { bubbles: true })); input.dispatchEvent(new Event('change', { bubbles: true }));
    close(); input.focus({ preventScroll: true });
  }
  // A page can move the limits after the box was set up (planned leave opens future dates), so read them each time.
  function limit(i, name) { return i.getAttribute(name) || i.dataset[name]; }
  function draw() {
    var min = limit(input, 'min'), max = limit(input, 'max'), today = iso(new Date());
    var maxY = +max.slice(0, 4), minY = min ? +min.slice(0, 4) : maxY - 10;
    var first = (new Date(year, month, 1).getDay() + 6) % 7, days = new Date(year, month + 1, 0).getDate();
    var html = '<div class="wd-top"><button type="button" data-step="-1" aria-label="Previous month">&lsaquo;</button>' +
      '<select data-no-search aria-label="Month">' + MONTHS.map(function (m, i) { return '<option value="' + i + '"' + (i === month ? ' selected' : '') + '>' + m + '</option>'; }).join('') + '</select><select data-no-search aria-label="Year">';
    for (var y = Math.max(maxY, year); y >= Math.min(minY, year); y--) html += '<option' + (y === year ? ' selected' : '') + '>' + y + '</option>';
    html += '</select><button type="button" data-step="1" aria-label="Next month">&rsaquo;</button></div><div class="wd-grid">' +
      ['Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa', 'Su'].map(function (d) { return '<b>' + d + '</b>'; }).join('') + new Array(first + 1).join('<span></span>');
    for (var d = 1; d <= days; d++) {
      var v = iso(new Date(year, month, d)), off = v > max || (min && v < min);
      html += '<button type="button" data-day="' + v + '"' + (off ? ' disabled' : '') + ' class="' + (v === input.value ? 'on ' : '') + (v === today ? 'today' : '') + '">' + d + '</button>';
    }
    pop.innerHTML = html + '</div><div class="wd-foot"><button type="button" data-clear>Clear</button><button type="button" data-day="' + today + '"' + (today > max ? ' disabled' : '') + '>Today</button></div>';
    var s = pop.querySelectorAll('select');
    s[0].onchange = function () { month = +s[0].value; draw(); };
    s[1].onchange = function () { year = +s[1].value; draw(); };
  }
  function open(i) {
    close(); input = i;
    var now = iso(new Date());
    if (!i.value && now <= limit(i, 'max') && (!limit(i, 'min') || now >= limit(i, 'min'))) {
      i.value = now; // today to start with; pick any other day to change it
      i.dispatchEvent(new Event('input', { bubbles: true })); i.dispatchEvent(new Event('change', { bubbles: true }));
    }
    var base = i.value ? new Date(i.value + 'T00:00') : new Date();
    year = base.getFullYear(); month = base.getMonth();
    pop = document.createElement('div'); pop.className = 'wd-pop'; pop.setAttribute('role', 'dialog'); pop.setAttribute('aria-label', 'Choose date');
    document.body.appendChild(pop); draw();
    var r = i.getBoundingClientRect(), h = pop.offsetHeight;
    pop.style.left = Math.max(8, Math.min(r.left, innerWidth - pop.offsetWidth - 8)) + 'px';
    pop.style.top = (r.bottom + h + 8 > innerHeight && r.top > h ? r.top - h - 6 : Math.min(r.bottom + 6, innerHeight - h - 8)) + 'px';
  }
  document.addEventListener('click', function (e) {
    if (e.target.matches('input.wd-input') && !e.target.disabled) { open(e.target); return; }
    if (!pop) return;
    var b = e.target.closest('.wd-pop button');
    if (b) {
      e.preventDefault();
      if (b.dataset.step) { var d = new Date(year, month + +b.dataset.step, 1); year = d.getFullYear(); month = d.getMonth(); draw(); }
      else if (b.dataset.day) pick(b.dataset.day);
      else if (b.hasAttribute('data-clear')) pick('');
      return;
    }
    if (e.target.isConnected && !e.target.closest('.wd-pop')) close();
  });
  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape') close();
    if ((e.key === 'Enter' || e.key === 'ArrowDown') && e.target.matches && e.target.matches('input.wd-input')) { e.preventDefault(); open(e.target); }
  });
  addEventListener('resize', close);
  function start() { scan(); new MutationObserver(scan).observe(document.body, { childList: true, subtree: true }); }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
