/* A spreadsheet on screen: look, correct cells, leave rows out. Used to review data before it is saved. */
(function () {
  'use strict';
  if (window.WaveGrid) return;
  var PAGE = 50;
  function el(tag, cls, text) { var e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; }
  var styled;
  function css() {
    if (styled) return; styled = true;
    var s = el('style');
    s.textContent = '.wg-bar{display:flex;flex-wrap:wrap;gap:.4rem;align-items:center;margin-bottom:.6rem}.wg-tab{border:1px solid #d0d5dd;background:#fff;color:#344054;border-radius:8px;padding:.3rem .75rem;font-size:.85rem;font-weight:600;cursor:pointer}.wg-tab.on{background:#304675;border-color:#304675;color:#fff}' +
      '.wg-find{margin-left:auto;max-width:260px}.wg-scroll{overflow:auto;max-height:60vh;border:1px solid #e4e7ec;border-radius:10px;background:#fff}.wg-t{border-collapse:collapse;font-size:.82rem;min-width:100%}' +
      '.wg-t td,.wg-t th{border:1px solid #eef1f5;padding:.3rem .5rem;white-space:nowrap;max-width:340px;overflow:hidden;text-overflow:ellipsis;text-align:left}.wg-t th{position:sticky;top:0;background:#eef1f8;color:#667085;font-size:.72rem}' +
      '.wg-t td[contenteditable]:focus{outline:2px solid #2f6bff;white-space:normal}.wg-t td.changed{background:#fff4e0}.wg-t tr.out td:not(:first-child){text-decoration:line-through;color:#98a2b3;background:#ffeeec}.wg-n{color:#98a2b3}' +
      '.wg-foot{display:flex;gap:.6rem;align-items:center;justify-content:flex-end;font-size:.82rem;margin-top:.5rem}.wg-page h4{color:#101828;margin-bottom:.2rem}.wg-go{background:#304675;color:#fff;font-weight:600}.wg-go:hover{background:#263a62;color:#fff}';
    document.head.appendChild(s);
  }
  window.WaveGrid = function (box, tabs, onChange) {
    css();
    var cells = {}, out = {}, current = 0, page = 0, query = '';
    function count() { return Object.keys(cells).length + Object.keys(out).length; }
    function changed() { if (onChange) onChange(count()); }
    var bar = el('div', 'wg-bar'), find = el('input', 'form-control form-control-sm wg-find'), scroll = el('div', 'wg-scroll'), foot = el('div', 'wg-foot');
    find.type = 'search'; find.placeholder = 'Search this tab';
    find.oninput = function () { query = find.value.trim().toLowerCase(); page = 0; draw(); };
    find.onkeydown = function (e) { if (e.key === 'Enter') e.preventDefault(); };
    tabs.forEach(function (t, i) {
      var b = el('button', 'wg-tab', t.name + ' (' + t.rows.length + ')'); b.type = 'button';
      b.onclick = function () { current = i; page = 0; draw(); };
      bar.appendChild(b);
    });
    bar.appendChild(find);
    box.append(bar, scroll, foot);
    function value(t, r, c, was) { var k = t + ':' + r + ':' + c; return k in cells ? cells[k][3] : was; }
    function draw() {
      var tab = tabs[current];
      [].forEach.call(bar.querySelectorAll('.wg-tab'), function (b, i) { b.classList.toggle('on', i === current); });
      var rows = tab.rows.filter(function (row) { return !query || row[1].join(' ').toLowerCase().indexOf(query) > -1; });
      var pages = Math.max(1, Math.ceil(rows.length / PAGE)); page = Math.min(page, pages - 1);
      var table = el('table', 'wg-t'), head = el('tr');
      head.appendChild(el('th', '', 'Leave out'));
      head.appendChild(el('th', '', 'Row'));
      for (var c = 0; c < tab.width; c++) head.appendChild(el('th', '', String.fromCharCode(65 + c % 26) + (c >= 26 ? '2' : '')));
      table.appendChild(head);
      rows.slice(page * PAGE, (page + 1) * PAGE).forEach(function (row) {
        var r = row[0], tr = el('tr'), k = tab.t + ':' + r;
        var tick = el('input'); tick.type = 'checkbox'; tick.checked = k in out; tick.setAttribute('aria-label', 'Leave out row ' + (r + 1));
        tick.onchange = function () { if (tick.checked) out[k] = [tab.t, r]; else delete out[k]; tr.classList.toggle('out', tick.checked); changed(); };
        var first = el('td'); first.appendChild(tick); tr.appendChild(first);
        tr.appendChild(el('td', 'wg-n', r + 1));
        if (k in out) tr.className = 'out';
        for (var c = 0; c < tab.width; c++) (function (c) {
          var was = row[1][c] || '', key = k + ':' + c, td = el('td', key in cells ? 'changed' : '', value(tab.t, r, c, was));
          td.contentEditable = 'true'; td.title = was;
          td.oninput = function () {
            var now = td.textContent;
            if (now === was) delete cells[key]; else cells[key] = [tab.t, r, c, now];
            td.classList.toggle('changed', now !== was); changed();
          };
          td.onkeydown = function (e) { if (e.key === 'Enter') { e.preventDefault(); td.blur(); } };
          tr.appendChild(td);
        })(c);
        table.appendChild(tr);
      });
      scroll.replaceChildren(table);
      foot.replaceChildren(el('span', '', rows.length + ' rows, page ' + (page + 1) + ' of ' + pages + (tab.cut ? ' (only the first 20,000 rows are shown)' : '')));
      [['Previous', -1, page === 0], ['Next', 1, page >= pages - 1]].forEach(function (p) {
        var b = el('button', 'wg-tab', p[0]); b.type = 'button'; b.disabled = p[2];
        b.onclick = function () { page += p[1]; draw(); };
        foot.appendChild(b);
      });
    }
    if (tabs.length) draw();
    return {
      count: count,
      changes: function () { return JSON.stringify({ cells: Object.keys(cells).map(function (k) { return cells[k]; }), remove: Object.keys(out).map(function (k) { return out[k]; }) }); }
    };
  };

  // Batch uploads: as soon as a file is chosen it is shown, to be corrected, kept or thrown away.
  document.addEventListener('change', function (e) {
    var input = e.target;
    if (!input.matches || !input.matches('input[type=file][data-preview]') || !input.files.length) return;
    var file = input.files[0], token = input.form && input.form.querySelector('input[name=_csrf]');
    function send(url, extra) {
      var data = new FormData(); data.append('file', file);
      if (token) data.append('_csrf', token.value);
      for (var k in extra) data.append(k, extra[k]);
      return fetch(url, { method: 'POST', body: data, credentials: 'same-origin' });
    }
    send('/upload-preview').then(function (res) { return res.ok ? res.json() : null; }).then(function (data) {
      if (!data) { input.value = ''; return; }
      css();
      // The preview takes over the page: check the data, then upload it or throw it away.
      var main = input.closest('main') || document.body, hidden = [].filter.call(main.children, function (c) { return !c.hidden; });
      var view = el('div', 'wg-page'), box = el('div'), foot = el('div', 'wg-foot');
      var discard = el('button', 'btn btn-outline-danger', 'Discard'), keep = el('button', 'btn wg-go', 'Upload this data');
      discard.type = keep.type = 'button';
      foot.append(discard, keep);
      view.append(el('h4', '', 'Preview: ' + file.name), el('p', 'text-muted small', 'Nothing has been uploaded yet. Click a cell to correct it, tick a row to leave it out.'), box, foot);
      hidden.forEach(function (c) { c.hidden = true; });
      main.appendChild(view); window.scrollTo(0, 0);
      var grid = WaveGrid(box, data.tabs, function (n) { keep.textContent = n ? 'Upload with ' + n + ' change' + (n === 1 ? '' : 's') : 'Upload this data'; });
      function close() { view.remove(); hidden.forEach(function (c) { c.hidden = false; }); }
      discard.onclick = function () { input.value = ''; close(); };
      function upload() { var form = input.form; close(); if (form) form.requestSubmit(); }
      keep.onclick = function () {
        if (!grid.count()) { upload(); return; }
        keep.disabled = true;
        send('/upload-preview/apply', { changes: grid.changes() }).then(function (res) { return res.ok ? res.blob() : null; }).then(function (blob) {
          if (!blob) { keep.disabled = false; return; }
          var moved = new DataTransfer(); moved.items.add(new File([blob], file.name, { type: file.type }));
          input.files = moved.files; upload();
        });
      };
    }).catch(function () { input.value = ''; });
  }, true);
})();
