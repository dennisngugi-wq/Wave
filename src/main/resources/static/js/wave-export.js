/* Table export: Excel or PDF, drawn on the server, including every page of a paged list. */
(function () {
  'use strict';
  function text(el) { return (el ? el.textContent : '').trim().replace(/\s+/g, ' '); }
  function rowsOf(table, keep) {
    return [].filter.call(table.tBodies[0].rows, function (r) { return !r.classList.contains('wv-empty-row') && r.style.display !== 'none'; })
      .map(function (r) { return keep.map(function (i) { return text(r.cells[i]); }); });
  }
  window.WaveExport = async function (table, keep, headers, format) {
    var info = document.getElementById('waveRole');
    var title = document.title.replace(/^WAVE\s*\|\s*/, '') || 'Table';
    try {
      // Paged lists are already gathered into this table, with columns in the order shown on screen.
      var rows = rowsOf(table, keep);
      var res = await fetch('/export/table?format=' + format, {
        method: 'POST', credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', [info.dataset.csrfHeader]: info.dataset.csrf },
        body: JSON.stringify({ title: title, headers: headers, rows: rows })
      });
      if (!res.ok) throw new Error(res.status);
      var a = document.createElement('a'); a.href = URL.createObjectURL(await res.blob());
      a.download = title.replace(/[^\w]+/g, '-').toLowerCase() + '.' + format;
      a.click(); setTimeout(function () { URL.revokeObjectURL(a.href); }, 1000);
      if (window.WaveToast) WaveToast.success(rows.length + ' rows exported.');
    } catch (err) {
      console.error(err);
      if (window.WaveToast) WaveToast.error('The export could not be created. Please try again.');
    }
  };
})();
