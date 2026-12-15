/* One confirmation window for every change: archive, restore, delete, enable/disable, password reset and edits. */
(function () {
  'use strict';
  var RULES = [
    [/\/delete-all-subtask-logs\//, 'Delete all logs?', 'Every productivity log of this subtask will be permanently removed.', 'Delete logs', true],
    [/\/delete-/, 'Delete this record?', 'This permanently removes it and cannot be undone.', 'Delete', true],
    [/\/unarchive-/, 'Restore this record?', 'It will return to the active list.', 'Restore'],
    [/\/archive-/, 'Archive this record?', 'It leaves the active list. You can restore it later from the Archived view.', 'Archive'],
    [/\/toggle-/, 'Change account access?', 'This enables or disables the account.', 'Yes, change it'],
    [/\/reset-(admin|supervisor|employee|project-manager|solutions-manager)\//, 'Reset password?', 'The current password will stop working.', 'Reset password']
  ];
  var modal, go;
  function build() {
    modal = document.createElement('div');
    modal.className = 'wc-back'; modal.hidden = true;
    modal.innerHTML = '<div class="wc-box" role="alertdialog" aria-modal="true" aria-labelledby="wcTitle" aria-describedby="wcText">' +
      '<div class="wc-ico"><i class="fas fa-circle-question"></i></div><h5 id="wcTitle"></h5><p class="wc-what"></p><p id="wcText"></p>' +
      '<div class="wc-btns"><button type="button" class="wc-no">Cancel</button><button type="button" class="wc-yes"></button></div></div>';
    document.body.appendChild(modal);
    modal.querySelector('.wc-no').onclick = close;
    modal.querySelector('.wc-yes').onclick = function () { var f = go; close(); if (f) f(); };
    modal.addEventListener('click', function (e) { if (e.target === modal) close(); });
    modal.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') close();
      if (e.key === 'Tab') { e.preventDefault(); var n = modal.querySelector('.wc-no'), y = modal.querySelector('.wc-yes'); (document.activeElement === n ? y : n).focus(); }
    });
  }
  var last;
  function close() { modal.hidden = true; go = null; if (last) last.focus(); }
  function ask(title, text, yes, danger, what, onYes) {
    if (!modal) build();
    last = document.activeElement; go = onYes;
    modal.querySelector('h5').textContent = title;
    modal.querySelector('#wcText').textContent = text;
    var w = modal.querySelector('.wc-what'); w.textContent = what || ''; w.hidden = !what;
    modal.querySelector('.wc-yes').textContent = yes;
    modal.classList.toggle('danger', !!danger);
    modal.querySelector('.wc-ico i').className = 'fas ' + (danger ? 'fa-triangle-exclamation' : 'fa-circle-question');
    modal.hidden = false;
    modal.querySelector('.wc-no').focus();
  }
  window.WaveAsk = ask;
  // The name shown in the same table row, so people can see what they are about to change.
  function rowName(el) {
    if (el.dataset.wcWhat) return el.dataset.wcWhat;   // the button names what it changes
    var tr = el.closest('tr'); if (!tr) return '';
    // innerText keeps the break between a name and the small line under it ("Full Scene" / "MSL Workflow").
    var cells = [].slice.call(tr.cells, 0, 2).map(function (c) { return (c.innerText || c.textContent).trim().replace(/\s+/g, ' '); }).filter(Boolean);
    return cells.join(' · ');
  }
  document.addEventListener('click', function (e) {
    var own = e.target.closest('[data-wc-post]');
    if (own) {
      e.preventDefault(); e.stopImmediatePropagation();
      ask(own.dataset.wcTitle, own.dataset.wcText, own.dataset.wcYes, false, rowName(own), function () {
        var role = document.getElementById('waveRole'), f = document.createElement('form'), i = document.createElement('input');
        f.method = 'post'; f.action = own.dataset.wcUrl; i.type = 'hidden'; i.name = '_csrf'; i.value = role.dataset.csrf;
        f.appendChild(i); f.dataset.wcOk = '1'; document.body.appendChild(f); f.submit();
      });
      return;
    }
    var el = e.target.closest('a[href], [onclick]');
    if (!el || el.closest('.wc-back')) return;
    var url = el.getAttribute('href'), oc = el.getAttribute('onclick') || '';
    if (!url || url === '#') { var m = oc.match(/location(?:\.href)?\s*=\s*['"]([^'"]+)['"]/); url = m && m[1]; }
    if (!url) return;
    for (var i = 0; i < RULES.length; i++) {
      if (!RULES[i][0].test(url)) continue;
      e.preventDefault(); e.stopImmediatePropagation();
      var r = RULES[i];
      ask(el.dataset.wcTitle || r[1], el.dataset.wcText || r[2], el.dataset.wcYes || r[3], r[4], rowName(el), function () { window.location.href = url; });
      return;
    }
  }, true);
  // Saving changes to an existing record (the form carries its id) also asks first.
  document.addEventListener('submit', function (e) {
    var f = e.target;
    if (f.dataset.wcOk || (f.method || '').toLowerCase() !== 'post' || !f.closest('.wave-main')) return;
    var id = f.querySelector('input[type="hidden"][name="id"]');
    if (!id || !id.value || id.value === '0') return;
    if (!f.noValidate && !f.checkValidity()) return;
    e.preventDefault(); e.stopImmediatePropagation();
    var btn = e.submitter;
    ask('Save changes?', 'The record will be updated with what you entered.', 'Save changes', false, '', function () {
      f.dataset.wcOk = '1'; f.requestSubmit(btn || undefined); setTimeout(function () { delete f.dataset.wcOk; }, 0);
    });
  }, true);
})();
