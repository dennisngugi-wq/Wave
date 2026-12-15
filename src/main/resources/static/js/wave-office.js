// People lists: the pencil in the Office cell opens a small dialog to set the person's office.
(function () {
  var OFFICES = [['NBO', 'Nairobi (NBO)'], ['PNH', 'Phnom Penh (PNH)'], ['VTE', 'Vientiane (VTE)'], ['OTHER', 'Other']];
  var modal, bs, current;

  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }

  function build() {
    modal = document.createElement('div');
    modal.className = 'modal fade wv-office-modal'; modal.tabIndex = -1;
    modal.setAttribute('aria-labelledby', 'wvOfficeTitle');
    modal.innerHTML =
      '<div class="modal-dialog modal-dialog-centered"><form class="modal-content">' +
      '<div class="modal-header"><h5 class="modal-title" id="wvOfficeTitle">Set office</h5>' +
      '<button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div>' +
      '<div class="modal-body">' +
      '<p class="wvo-who"></p>' +
      '<label class="form-label" for="wvOfficeSel">Office</label>' +
      '<select id="wvOfficeSel" class="form-select" data-no-search></select>' +
      '<p class="wvo-note"></p>' +
      '</div>' +
      '<div class="modal-footer"><button type="button" class="btn btn-outline-secondary" data-bs-dismiss="modal">Cancel</button>' +
      '<button type="submit" class="btn btn-primary wvo-save">Save</button></div>' +
      '</form></div>';
    document.body.appendChild(modal);
    bs = new bootstrap.Modal(modal);
    modal.querySelector('select').addEventListener('change', note);
    modal.querySelector('form').addEventListener('submit', save);
  }

  function note() {
    var v = modal.querySelector('select').value, k = current.dataset.kind, n = modal.querySelector('.wvo-note');
    var text = '';
    if (k === 'admin') text = v ? 'This admin will only see and manage ' + v + '.' : 'This admin will see and manage every office.';
    else if (k === 'supervisor') text = v ? 'Saved on the account. Their oversight still follows the subtasks they supervise.' : 'Their office will come from the projects of the subtasks they supervise.';
    else text = v ? '' : 'Their office will come from the projects they work on.';
    n.textContent = text; n.hidden = !text;
  }

  function open(btn) {
    if (!window.bootstrap) return;
    if (!modal) build();
    current = btn;
    var own = btn.dataset.own || '', admin = btn.dataset.kind === 'admin';
    modal.querySelector('.wvo-who').innerHTML = 'Office for <b>' + esc(btn.dataset.name) + '</b>';
    modal.querySelector('select').innerHTML =
      '<option value="">' + (admin ? 'All offices' : 'From their projects (automatic)') + '</option>' +
      OFFICES.map(function (o) { return '<option value="' + o[0] + '"' + (o[0] === own ? ' selected' : '') + '>' + o[1] + '</option>'; }).join('');
    note();
    bs.show();
    setTimeout(function () { modal.querySelector('select').focus(); }, 200);
  }

  function paint(btn, offices, own) {
    var td = btn.closest('td'), admin = btn.dataset.kind === 'admin';
    btn.dataset.own = own;
    [].slice.call(td.childNodes).forEach(function (n) { if (n !== btn) td.removeChild(n); });
    var html = offices.length
      ? offices.map(function (o) { return '<span data-v>' + esc(o) + '</span>'; }).join(', ')
      : '<span data-v class="text-muted">' + (admin ? 'All offices' : 'Not set') + '</span>';
    btn.insertAdjacentHTML('beforebegin', html);
  }

  async function save(e) {
    e.preventDefault();
    var role = document.getElementById('waveRole'), go = modal.querySelector('.wvo-save');
    var body = new URLSearchParams({ office: modal.querySelector('select').value });
    go.disabled = true;
    try {
      var r = await fetch('/admin/users/' + current.dataset.id + '/office', {
        method: 'POST', body: body, credentials: 'same-origin',
        headers: { [role.dataset.csrfHeader || 'X-CSRF-TOKEN']: role.dataset.csrf || '' }
      });
      var data = await r.json().catch(function () { return {}; });
      if (!r.ok) return; // toast.js already shows the server's message
      paint(current, data.offices || [], data.own || '');
      bs.hide();
      if (window.WaveToast) WaveToast.success('Office saved for ' + current.dataset.name + '.');
    } finally { go.disabled = false; }
  }

  document.addEventListener('click', function (e) {
    var btn = e.target.closest('.wv-office-edit');
    if (btn) { e.preventDefault(); open(btn); }
  });
})();
