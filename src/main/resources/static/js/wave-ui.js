/* WAVE page helpers: searchable dropdowns, table filter + sorting, scrollable tables on small screens. */
(function () {
  var ACTION_HEAD = /^(edit|archive|delete|view|action|actions|tasks|toggle|reset|assign|unassign|upload|download|select|remove|restore|enable|disable|status toggle)/i;

  function enhanceSelects(main) {
    if (!window.TomSelect) return;
    main.querySelectorAll('select:not([data-no-search]):not(.tomselected):not(.wt-bar select)').forEach(function (sel) {
      if (sel.closest('.wave-topbar') || sel.closest('.ts-wrapper')) return;
      var multi = sel.multiple;
      // An untouched "-- Select --" list stays empty instead of silently taking the first choice.
      var ph = sel.options[0];
      if (!multi && ph && ph.value === '' && ph.disabled && !sel.querySelector('option[selected]:not([value=""])')) sel.selectedIndex = 0;
      function values() { return multi ? [].map.call(sel.selectedOptions, function (o) { return o.value; }) : sel.value; }
      function build() {
        var first = sel.options[0];
        // "Choose a project" only names the empty box; "All projects" and the like are real choices and stay listed.
        var prompt = !!first && first.value === '' && /^\s*(-+\s*)?(choose|select|pick)\b/i.test(first.text);
        var ts = new TomSelect(sel, {
          allowEmptyOption: !prompt, create: sel.hasAttribute('data-create'), score: skipBlank, maxOptions: null, dropdownParent: 'body',
          plugins: multi ? ['remove_button'] : ['dropdown_input'], sortField: null,
          placeholder: sel.getAttribute('data-placeholder') || (first && first.value === '' ? first.text : 'Select\u2026'),
          render: { no_results: function () { return '<div class="no-results">No matches</div>'; } }
        });
        if (sel.disabled) ts.disable();
        // Search box inside the open list, with a count underneath.
        if (!multi) ts.control_input.placeholder = sel.hasAttribute('data-create') ? 'Search, or type a new name\u2026' : 'Type to search\u2026';
        var foot = el('div', 'wt-dd-foot'); ts.dropdown.appendChild(foot);
        function count() {
          var all = Object.keys(ts.options).length, shown = ts.currentResults && ts.currentResults.query ? ts.currentResults.items.length : all;
          foot.textContent = shown + ' of ' + all + ' \u00b7 \u2191\u2193 to move, Enter to choose';
        }
        ts.on('dropdown_open', count); ts.on('type', function () { setTimeout(count, 0); });
        // Near the bottom of the window the list opens upwards, so none of it is cut off.
        var placeDown = ts.positionDropdown.bind(ts), up = false;
        ts.positionDropdown = function () {
          placeDown();
          var box = ts.control.getBoundingClientRect(), tall = ts.dropdown.offsetHeight;
          if (up) ts.dropdown.style.top = (box.top + window.scrollY - tall - 4) + 'px';
        };
        ts.on('dropdown_open', function () {
          var box = ts.control.getBoundingClientRect(), tall = ts.dropdown.offsetHeight, below = window.innerHeight - box.bottom;
          up = tall + 8 > below && box.top > below;
          if (!up) return;
          // the list keeps its height while typing, so the search box does not jump about
          ts.dropdown_content.style.minHeight = ts.dropdown_content.offsetHeight + 'px';
          ts.positionDropdown();
        });
        ts.on('dropdown_close', function () { up = false; ts.dropdown_content.style.minHeight = ''; });
        return ts;
      }
      var ts = build();
      // Pages fill and change these lists with scripts: rebuild the visible box when that happens.
      // (Observer is switched off while we rebuild so our own changes do not retrigger it.)
      var mo = new MutationObserver(function () {
        mo.disconnect();
        try {
          var val = values(), dis = sel.disabled;
          ts.revertSettings.innerHTML = sel.innerHTML;   // keep the page's current options when unwrapping
          ts.destroy();
          sel.disabled = dis;
          if (multi) [].forEach.call(sel.options, function (o) { o.selected = val.indexOf(o.value) > -1; }); else sel.value = val;
          ts = build();
        } finally { mo.takeRecords(); arm(); }
      });
      function arm() { mo.observe(sel, { childList: true, attributes: true, attributeFilter: ['disabled'] }); }
      arm();
      sel.addEventListener('change', function () {
        var cur = values();
        if (JSON.stringify(cur) !== JSON.stringify(ts.getValue())) ts.setValue(cur, true);
      });
    });
  }

  // "All ..." / "-- Select --" entries are choices, not search results.
  function skipBlank(search) {
    var score = this.getScoreFunction(search);
    return function (item) { return search && item.value === '' ? 0 : score(item); };
  }

  function textOf(td) { return td ? (td.textContent || '').replace(/\s+/g, ' ').trim() : ''; }
  var ROLE = (document.getElementById('waveRole') || {}).dataset ? document.getElementById('waveRole').dataset.role : '';
  var IS_STAFF = ROLE && ROLE !== 'employee';           // admins, supervisors, managers get the richer filters
  var DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
  var NUM_RE = /^[-+]?[\d,]*\.?\d+\s?%?$/;
  var TIME_RE = /^\d{1,2}:\d{2}(:\d{2})?$/;
  var GOOD = /^(excellent|meets target|active|open|completed?|done|success|approved|enabled|above target|met)$/i;
  var WARN = /^(pending|in progress|processing|warning|on hold|near target)$/i;
  var BAD = /^(below target|inactive|closed|archived|failed?|disabled|rejected|missed)$/i;
  var STATUS_HEAD = /status|remark|state|result|performance/i;

  function cmp(a, b) {
    var na = parseFloat(a.replace(/,/g, '')), nb = parseFloat(b.replace(/,/g, ''));
    if (!isNaN(na) && !isNaN(nb) && NUM_RE.test(a) && NUM_RE.test(b)) return na - nb;
    return a.localeCompare(b, undefined, { numeric: true, sensitivity: 'base' });
  }
  function el(tag, cls, html) { var e = document.createElement(tag); if (cls) e.className = cls; if (html != null) e.innerHTML = html; return e; }
  function esc(v) { return String(v).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }

  var ACTION_NAMES = /^(edit|archive|delete|view|action|toggle|enable|disable|reset|assign|unassign|restore|remove|tasks?|subtasks?|projects?$|supervisors?$|employees?$|upload|download|status toggle)/i;
  var KEY_COL = /(\bid\b|code|name|client|project|office|status|role|supervisor|task|username|email|service)/i;
  var PAGE_SIZE = 25;

  function valuesOf(td) {
    if (!td) return [];
    var parts = td.querySelectorAll('[data-v]');
    if (parts.length) return [].map.call(parts, function (p) { return p.textContent.trim(); });
    var v = textOf(td); return v ? [v] : [];
  }

  // A paged list is gathered into one table first, so search, dropdowns and sorting cover every record.
  async function gatherPages(main) {
    var pager = main.querySelector('.pagination'), table = main.querySelector('table');
    if (!pager || !table || !table.tBodies[0] || table.hasAttribute('data-wv-tools-off') || main.querySelectorAll('table').length !== 1) return;
    var last = 0;
    pager.querySelectorAll('a[href]').forEach(function (a) { var p = +new URL(a.href, location.href).searchParams.get('page'); if (p > last) last = p; });
    // Only when someone is searching the whole list: fetching every page on each visit made lists slow to open.
    if (!new URL(location.href).searchParams.get('q') || last < 1 || last > 999 || +new URL(location.href).searchParams.get('page') > 0) return;
    var body = table.tBodies[0], extra = [], per = body.rows.length || 10;
    function rowsOf(html) {
      var t = new DOMParser().parseFromString(html, 'text/html').querySelector('main table');
      return t && t.tBodies[0] ? [].slice.call(t.tBodies[0].rows) : null;
    }
    try {
      // One request for everything after the first page (the list pages accept a large page size)...
      var all = new URL(location.href); all.searchParams.set('page', '0'); all.searchParams.set('size', String(per * (last + 1)));
      var res = await fetch(all, { credentials: 'same-origin' });
      var got = res.ok ? rowsOf(await res.text()) : null;
      if (got && got.length > per) {
        extra = got.slice(per).map(function (r) { return document.importNode(r, true); });
      } else {
        // ...or, where a list ignores the size, the other pages side by side rather than one after another.
        var pages = []; for (var p = 1; p <= last; p++) pages.push(p);
        var results = new Array(pages.length), next = 0;
        await Promise.all([0, 1, 2, 3, 4, 5].map(async function () {
          while (next < pages.length) {
            var i = next++, u = new URL(location.href); u.searchParams.set('page', pages[i]);
            var r = await fetch(u, { credentials: 'same-origin' });
            if (!r.ok) throw new Error('page ' + pages[i]);
            results[i] = rowsOf(await r.text()) || [];
          }
        }));
        results.forEach(function (rs) { rs.forEach(function (r) { extra.push(document.importNode(r, true)); }); });
      }
    } catch (e) { return; }
    extra.forEach(function (r) { r.dataset.wvImported = '1'; body.appendChild(r); });
    (pager.closest('nav') || pager).hidden = true;
    table.dataset.wvAll = '1';
    // Rows from later pages borrow the page's own delete button, so they open the same confirmation.
    body.addEventListener('click', function (e) {
      var btn = e.target.closest('.btn-delete'); if (!btn || !btn.closest('tr').dataset.wvImported) return;
      var own = [].find.call(body.querySelectorAll('.btn-delete'), function (b) { return !b.closest('tr').dataset.wvImported; });
      if (!own) return;
      var names = [].map.call(btn.attributes, function (a) { return a.name; }).filter(function (n) { return n.indexOf('data-') === 0; });
      var before = names.map(function (n) { return own.getAttribute(n); });
      names.forEach(function (n) { own.setAttribute(n, btn.getAttribute(n)); });
      own.click();
      names.forEach(function (n, i) { own.setAttribute(n, before[i]); });
    });
  }

  // Every page of a paged list, as a detached copy laid out like the one on screen, for exports.
  async function everyPage(main) {
    async function load(page) {
      var url = new URL(location.href); url.searchParams.set('page', page); url.searchParams.set('size', '2000');
      var res = await fetch(url, { credentials: 'same-origin' });
      if (!res.ok) throw new Error(res.status);
      return new DOMParser().parseFromString(await res.text(), 'text/html').querySelector('.wave-main') ||
        Promise.reject(new Error('no list'));
    }
    var first = await load(0), table = first.querySelector('table'), last = 0;
    first.querySelectorAll('.pagination a[href]').forEach(function (a) { var p = +new URL(a.getAttribute('href'), location.href).searchParams.get('page'); if (p > last) last = p; });
    for (var p = 1; p <= last; p++) {
      var more = (await load(p)).querySelector('table');
      [].slice.call(more.tBodies[0].rows).forEach(function (r) { table.tBodies[0].appendChild(document.importNode(r, true)); });
    }
    var box = document.createElement('div'); box.className = 'wave-main'; box.appendChild(table);
    peopleColumns(box);
    groupActions(box);
    return table;
  }

  // A row action becomes a coloured icon square; its words stay as the tooltip and screen-reader name.
  var ICONS = [[/^add\b/i, 'fa-plus', 'wt-ok'], [/restore|unarchive/i, 'fa-box-open', 'wt-ok'], [/archive/i, 'fa-box-archive', 'wt-warn'], [/enable/i, 'fa-circle-check', 'wt-ok'],
    [/disable/i, 'fa-ban', 'wt-warn'], [/reset/i, 'fa-key', 'wt-more'], [/delete|remove/i, 'fa-trash', 'wt-del'], [/edit/i, 'fa-pen', 'wt-edit'],
    [/view|task|log|employee|supervisor|project/i, 'fa-eye', 'wt-view']];
  function iconButton(n) {
    if (!n.matches('a,button')) return n;
    var words = n.textContent.trim() || n.title || '', hint = words + ' ' + (n.title || '') + ' ' + n.className;
    var hit = ICONS.filter(function (r) { return r[0].test(words || hint); })[0] || ICONS.filter(function (r) { return r[0].test(hint); })[0];
    if (!hit) return n;
    var label = words || n.title;
    n.title = label; n.setAttribute('aria-label', label);
    n.innerHTML = '<i class="fas ' + hit[1] + '"></i>';
    n.classList.add('wt-ico', hit[2]);
    return n;
  }

  // Edit / archive / delete / view columns become one tidy Actions column.
  function groupActions(main) {
    main.querySelectorAll('table').forEach(function (t) {
      var head = t.tHead && t.tHead.rows.length === 1 && t.tHead.rows[0], body = t.tBodies[0];
      if (!head || !body || !body.rows.length || t.querySelector('[colspan],[rowspan]')) return;
      var ths = [].slice.call(head.cells), rows = [].slice.call(body.rows);
      var idx = ths.map(function (th, i) { return i; }).filter(function (i) {
        return !ths[i].hasAttribute('data-keep') && ACTION_NAMES.test(ths[i].textContent.trim()) && !t.querySelector('.row-links') && rows.every(function (r) {
          var td = r.cells[i]; return td && !td.querySelector('input,select,[data-v]') && (!textOf(td) || td.querySelector('a,button,[onclick]'));
        }) && rows.some(function (r) { return r.cells[i].querySelector('a,button,[onclick]'); });
      });
      if (!idx.length) return;
      var th = document.createElement('th'); th.textContent = 'Actions'; head.appendChild(th);
      rows.forEach(function (r) {
        var td = document.createElement('td'), box = document.createElement('div'); box.className = 'row-actions'; td.appendChild(box);
        idx.forEach(function (i) {
          var label = ths[i].textContent.trim();
          [].slice.call(r.cells[i].children).forEach(function (n) {
            if (!n.title) n.title = label;
            if (n.tagName === 'I') {
              var b = document.createElement('button'); b.type = 'button'; b.className = 'btn btn-sm btn-outline-secondary'; b.title = label;
              b.setAttribute('onclick', n.getAttribute('onclick') || '');
              n.removeAttribute('onclick'); n.classList.remove('edit-icon');
              b.appendChild(n); b.appendChild(document.createTextNode(' Edit')); n = b;
            }
            box.appendChild(iconButton(n));
          });
        });
        r.appendChild(td);
      });
      idx.slice().reverse().forEach(function (i) { ths[i].remove(); rows.forEach(function (r) { r.cells[i].remove(); }); });
    });
  }

  // Pages that build their own Actions column get the same icons, in the same first position.
  function actionsFirst(main) {
    main.querySelectorAll('table').forEach(function (t) {
      var head = t.tHead && t.tHead.rows.length === 1 && t.tHead.rows[0], body = t.tBodies[0];
      if (!head || !body) return;
      var i = [].findIndex.call(head.cells, function (c) { return /^actions?$/i.test(c.textContent.trim()); });
      if (i < 0) return;
      [].forEach.call(body.rows, function (r) {
        if (r.cells.length !== head.cells.length) return;
        r.cells[i].querySelectorAll('.row-actions > a, .row-actions > button').forEach(function (b) { if (!b.classList.contains('wt-ico')) iconButton(b); });
      });
    });
  }

  // Links and buttons to pages that were switched off for this user are not shown.
  function hideDenied() {
    var role = document.getElementById('waveRole'), list = role && role.dataset.denied;
    if (!list) return;
    var rules = list.split(' ').map(function (r) { return new RegExp('^(?:' + r + ')'); });
    document.querySelectorAll('.wave-shell a[href], .wave-shell [onclick]').forEach(function (n) {
      var url = n.getAttribute('href') || (/'(\/[^']*)/.exec(n.getAttribute('onclick') || '') || [])[1];
      if (url && rules.some(function (r) { return r.test(url.split('?')[0]); })) n.style.setProperty('display', 'none', 'important');
    });
  }

  function reportPicker(main) {
    var tree = main.querySelector('.rpt-tree'); if (!tree || !window.TomSelect) return;
    var projects = [].slice.call(tree.querySelectorAll('.rpt-proj')); if (projects.length < 2) return;
    var sel = document.createElement('select'); sel.setAttribute('data-no-search', ''); sel.setAttribute('aria-label', 'Show one project');
    sel.add(new Option('All projects', ''));
    projects.forEach(function (p, i) { var h = p.querySelector('.rpt-proj-title'), name = h && h.cloneNode(true); if (name) name.querySelectorAll('.badge').forEach(function (b) { b.remove(); }); sel.add(new Option(name ? name.textContent.trim().replace(/\s+/g, ' ') : 'Project ' + (i + 1), String(i))); });
    var wrap = document.createElement('div'); wrap.className = 'rpt-pick'; wrap.appendChild(sel); tree.parentNode.insertBefore(wrap, tree.parentNode.querySelector('.rpt-allbar') || tree);
    new TomSelect(sel, { score: skipBlank, allowEmptyOption: true, maxOptions: null, onChange: function (v) { projects.forEach(function (p, i) { p.hidden = v !== '' && String(i) !== v; }); sel.dispatchEvent(new Event('change', { bubbles: true })); } });
  }

  // People lists read Staff ID, Name, Email; the sign-in username is the Staff ID.
  function peopleColumns(main) {
    main.querySelectorAll('label').forEach(function (l) { if (/^\s*user ?name\s*$/i.test(l.textContent)) l.textContent = 'Staff ID'; });
    main.querySelectorAll('input[placeholder="Enter username"]').forEach(function (i) { i.placeholder = 'Enter Staff ID'; });
    main.querySelectorAll('table').forEach(function (t) {
      var head = t.tHead && t.tHead.rows.length === 1 && t.tHead.rows[0], body = t.tBodies[0];
      if (!head || !body || t.querySelector('[colspan],[rowspan]')) return;
      function find(re) { return [].find.call(head.cells, function (c) { return re.test(c.textContent.trim()); }); }
      var id = find(/^(user ?name|staff id)$/i); if (!id || t.closest('.wave-main').querySelector('.wt-role')) return;
      var name = find(/^((full|employee) ?)?name$/i), email = find(/^e-?mail$/i);
      id.textContent = 'Staff ID';
      var order = [id, name, email].filter(Boolean);
      [].forEach.call(head.cells, function (c) { if (order.indexOf(c) < 0) order.push(c); });
      var from = order.map(function (c) { return c.cellIndex; });
      [head].concat([].slice.call(body.rows)).forEach(function (r) {
        var cells = [].slice.call(r.cells);
        from.forEach(function (i) { if (cells[i]) r.appendChild(cells[i]); });
      });
    });
  }

  // Initials beside names and a tag for IDs, so rows are quick to scan.
  function dressCells(main) {
    main.querySelectorAll('table').forEach(function (t) {
      var head = t.tHead && t.tHead.rows[0], body = t.tBodies[0]; if (!head || !body) return;
      [].forEach.call(head.cells, function (th, i) {
        var label = th.textContent.trim(), person = /^(full ?)?name$|^employee( name)?$/i.test(label), client = /^client name$/i.test(label), id = /\bid\b/i.test(label);
        if (!person && !client && !id) return;
        [].forEach.call(body.rows, function (r) {
          var td = r.cells[i]; if (!td || r.cells.length !== head.cells.length || td.children.length) return;
          var v = textOf(td); if (!v) return;
          td.textContent = '';
          if (id) { td.appendChild(el('span', 'id-tag', esc(v))); return; }
          var words = v.split(/\s+/), box = el('span', 'who');
          var mark = el('span', 'who-mark'); mark.dataset.i = (words[0][0] + (words.length > 1 ? words[words.length - 1][0] : '')).toUpperCase(); mark.setAttribute('aria-hidden', 'true');
          box.appendChild(mark); box.appendChild(el('span', '', esc(v))); td.appendChild(box);
        });
      });
    });
  }

  // One consistent layout for add and edit forms.
  function proForms(main) {
    main.querySelectorAll('.form-wrapper').forEach(function (w) {
      var form = w.querySelector('form'), title = w.querySelector('h2,h3,h4');
      if (!form || !title || w.querySelector('.entry-grid')) return;
      w.classList.add('pro-form');
      var name = title.textContent.trim().replace(/\s+/g, ' '), editing = /^(edit|update)/i.test(name);
      var head = el('div', 'pf-head', '<span class="pf-ico"><i class="fas ' + (editing ? 'fa-pen' : 'fa-plus') + '"></i></span><div><h4>' + esc(name) + '</h4><p>' +
        (editing ? 'Change the details below, then save.' : 'Fill in the details below. Dropdowns can be searched by typing.') + '</p></div>');
      title.replaceWith(head);
      // Fields are grouped into labelled sections by what they ask for.
      var named = [];
      [].forEach.call(form.children, function (c) { if (c.dataset.section && !named.some(function (g) { return g[0] === c.dataset.section; })) named.push([c.dataset.section, c.dataset.section, c.dataset.hint || '']); });
      var groups = named.concat([
        ['details', 'Details', 'What this record is.'],
        ['people', 'Assignment', 'Who is responsible. You can pick more than one.'],
        ['targets', 'Targets', 'How work on this is measured.'],
        ['files', 'File upload', 'Choose the file to import.']
      ]), boxes = {};
      [].slice.call(form.children).forEach(function (c) {
        if (c.matches('input[type=hidden],button,script,.d-grid') || (c.matches('.d-flex') && c.querySelector('button[type=submit]'))) return;
        var key = c.dataset.section ? c.dataset.section : c.querySelector('input[type=file]') ? 'files' : c.querySelector('select[multiple]') ? 'people'
          : c.querySelector('input[type=number],input[type=radio],input[type=checkbox]:not([multiple])') ? 'targets' : 'details';
        if (c.matches('.row,hr') || c.querySelector('select[multiple],textarea,input[type=radio],input[type=checkbox],input[type=file]')) c.classList.add('pf-wide');
        (boxes[key] = boxes[key] || []).push(c);
      });
      groups.forEach(function (g) {
        if (!boxes[g[0]]) return;
        var sec = el('section', 'pf-sec pf-wide', '<header><h5>' + g[1] + '</h5><p>' + g[2] + '</p></header><div class="pf-fields"></div>');
        boxes[g[0]].forEach(function (c) { sec.lastChild.appendChild(c); });
        form.appendChild(sec);
      });
      var submit = [].filter.call(form.children, function (c) { return c.matches('button[type=submit],button:not([type])'); })[0];
      if (submit) {
        var bar = el('div', 'pf-actions pf-wide'), cancel = el('button', 'pf-cancel', 'Cancel'); cancel.type = 'button';
        cancel.onclick = function () { if (history.length > 1) history.back(); else location.href = '/dashboard'; };
        form.appendChild(bar); bar.appendChild(cancel); bar.appendChild(submit);
      }
    });
  }

  function enhanceTables(main) {
    main.querySelectorAll('table').forEach(function (t) {
      if (t.dataset.wvDone) return; t.dataset.wvDone = '1';
      if (!t.closest('.table-responsive')) {
        var w = el('div', 'table-responsive'); t.parentNode.insertBefore(w, t); w.appendChild(t);
      }
      var heads = t.querySelectorAll('thead tr');
      var body = t.tBodies[0];
      if (heads.length !== 1 || !body || t.querySelector('[colspan],[rowspan]')) return;
      var rows = [].slice.call(body.rows);
      var ths = [].slice.call(heads[0].children);

      // ---- Work out what each column holds ----
      var cols = ths.map(function (th, i) {
        var head = th.textContent.trim();
        var vals = rows.map(function (r) { return textOf(r.cells[i]); });
        var filled = vals.filter(Boolean);
        var distinct = Array.from(new Set([].concat.apply([], rows.map(function (r) { return valuesOf(r.cells[i]); }))));
        var action = ACTION_HEAD.test(head) || (rows.length > 0 && !filled.length);
        var hasEls = rows.some(function (r) { return r.cells[i] && r.cells[i].querySelector('a,button,input,select,form,i'); });
        return {
          i: i, head: head, vals: vals, distinct: distinct, action: action, hasEls: hasEls,
          isDate: !action && filled.length > 0 && filled.every(function (v) { return DATE_RE.test(v); }),
          isNum: !action && filled.length > 0 && !/\b(id|username|code)\b/i.test(head) && filled.every(function (v) { return NUM_RE.test(v) || TIME_RE.test(v); }),
          isStatus: !action && !hasEls && STATUS_HEAD.test(head) && distinct.length <= 8
        };
      });

      // ---- Look: right-align numbers, turn statuses into pills ----
      cols.forEach(function (c) {
        if (c.isNum && !c.isDate) {
          ths[c.i].classList.add('is-num');
          rows.forEach(function (r) { if (r.cells[c.i]) r.cells[c.i].classList.add('is-num'); });
        }
        if (c.isStatus || (!c.action && !c.hasEls && c.distinct.length && c.distinct.length <= 6 && c.distinct.every(function (v) { return GOOD.test(v) || WARN.test(v) || BAD.test(v); }))) {
          c.isStatus = true;
          rows.forEach(function (r) {
            var td = r.cells[c.i]; if (!td || td.children.length) return;
            var v = textOf(td); if (!v) return;
            var tone = GOOD.test(v) ? 'good' : BAD.test(v) ? 'bad' : WARN.test(v) ? 'warn' : 'info';
            td.innerHTML = '<span class="wv-pill ' + tone + '">' + esc(v) + '</span>';
          });
        }
      });

      // ---- Sort by clicking a header ----
      cols.forEach(function (c) {
        if (c.action || rows.length < 2) return;
        var th = ths[c.i];
        th.classList.add('wv-sortable'); th.title = 'Click to sort';
        th.addEventListener('click', function () {
          var asc = !th.classList.contains('asc');
          ths.forEach(function (o) { o.classList.remove('asc', 'desc'); });
          th.classList.add(asc ? 'asc' : 'desc');
          var all = [].slice.call(body.rows).filter(function (r) { return !r.classList.contains('wv-empty-row'); });
          all.sort(function (a, b) { return (asc ? 1 : -1) * cmp(textOf(a.cells[c.i]), textOf(b.cells[c.i])); })
            .forEach(function (r) { body.appendChild(r); });
          t.dispatchEvent(new Event('wv:sorted'));
        });
      });

      if (t.hasAttribute('data-wv-tools-off')) return;   // server-side filtered tables bring their own toolbar

      // ---- Toolbar: search, column filters (staff only), date range, export ----
      var tools = el('div', 'wv-tools');
      var search = el('div', 'wv-filter', '<i class="fas fa-magnifying-glass"></i><input type="search" class="form-control" placeholder="'+(main.querySelector('.pagination:not([hidden])') && !t.dataset.wvAll ? 'Filter rows on this page' : 'Search all records')+'…" aria-label="Search table">');
      tools.appendChild(search);
      var advanced = el('div', 'lf-panel wv-tools-adv'); advanced.hidden = true;
      var state = { q: '', sel: {}, from: {}, to: {} };

      cols.forEach(function (c) { var o = ths[c.i].dataset.options; if (o) { c.distinct = o.split('|'); c.action = false; } });
      var selCols = IS_STAFF && window.TomSelect ? cols.filter(function (c) {
        if (c.action || c.isDate || !c.distinct.length) return false;
        return KEY_COL.test(c.head) || (!c.isNum && c.distinct.length <= 15 && c.distinct.every(function (v) { return v.length <= 40; }));
      }).slice(0, 5) : [];
      var dateCols = cols.filter(function (c) { return c.isDate && c.distinct.length > 1; });

      var pickers = [];
      var picks = el('div', 'wv-picks');
      selCols.forEach(function (c) {
        var box = el('div', 'wv-sel');
        box.innerHTML = '<label>' + esc(c.head) + '</label><select data-no-search aria-label="' + esc(c.head) + '"><option value="">All</option>' +
          c.distinct.slice().sort(function (a, b) { return a.localeCompare(b, undefined, { numeric: true }); }).map(function (v) { return '<option value="' + esc(v) + '">' + esc(v) + '</option>'; }).join('') + '</select>';
        picks.appendChild(box);
        pickers.push(new TomSelect(box.querySelector('select'), { score: skipBlank, allowEmptyOption: true, maxOptions: null, dropdownParent: 'body',
          onChange: function (v) { state.sel[c.i] = v; apply(); } }));
      });
      dateCols.forEach(function (c, n) {
        var box = el('div', 'wv-date');
        box.innerHTML = '<label>' + esc(c.head) + ' from</label><input type="date" class="form-control">';
        var box2 = el('div', 'wv-date');
        box2.innerHTML = '<label>to</label><input type="date" class="form-control">';
        box.querySelector('input').addEventListener('change', function (e) { state.from[c.i] = e.target.value; apply(); });
        box2.querySelector('input').addEventListener('change', function (e) { state.to[c.i] = e.target.value; apply(); });
        advanced.append(box, box2);
      });

      // Filters stay hidden until asked for; the badge shows how many are switched on.
      if (picks.children.length) advanced.prepend(picks);
      var more = el('button', 'wv-btn lf-toggle', '<i class="fas fa-sliders"></i> Filters <span class="lf-badge" hidden>0</span>'); more.type = 'button';
      var badge = more.querySelector('.lf-badge');
      if (advanced.children.length) tools.appendChild(more);
      more.addEventListener('click', function () { advanced.hidden = !advanced.hidden; more.classList.toggle('is-open', !advanced.hidden); });
      var clear = el('button', 'wv-btn', '<i class="fas fa-xmark"></i> Clear'); clear.type = 'button'; clear.hidden = true;
      tools.appendChild(clear);
      tools.appendChild(el('span', 'wv-spacer'));
      var count = el('div', 'wv-count'); tools.appendChild(count);
      var exp = null;
      if (IS_STAFF) {
        exp = el('div', 'd-flex gap-2', '<button type="button" class="wv-btn" data-f="xlsx"><i class="fas fa-file-excel"></i> Excel</button><button type="button" class="wv-btn" data-f="pdf"><i class="fas fa-file-pdf"></i> PDF</button>');
        tools.appendChild(exp);
      }
      if (advanced.children.length) tools.appendChild(advanced);
      var chips = el('div', 'wv-chips'); chips.hidden = true; tools.appendChild(chips);
      var holder = t.closest('.table-responsive'), wrap = holder.closest('.table-wrapper'), card = null;
      if (wrap && holder.parentNode === wrap && wrap.querySelectorAll('table').length === 1) {
        wrap.classList.add('wt-split'); tools.classList.add('wt-card');
        card = el('div', 'wt-card');
        var title = [].filter.call(wrap.children, function (c) { return c.matches('.list-head, .d-flex, h4'); })[0];
        wrap.insertBefore(tools, holder); wrap.insertBefore(card, holder);
        if (title) card.appendChild(title);
        card.appendChild(holder);
      } else holder.insertAdjacentElement('beforebegin', tools);

      var empty = el('tr', 'wv-empty-row'); empty.style.display = 'none';
      empty.innerHTML = '<td colspan="' + ths.length + '" style="text-align:center !important">' + (rows.length ? 'No rows match your filters.' : 'No records yet.') + '</td>'; body.appendChild(empty);
      if (!rows.length) empty.style.display = '';
      var paged = !t.dataset.wvAll && !!main.querySelector('.pagination');
      var page = 0, size = PAGE_SIZE, all = !!t.dataset.wvAll || !paged;
      var bottom = el('div', 'wt-bar'), holderEl = t.closest('.table-responsive');
      if (all) { holderEl.insertAdjacentElement('afterend', bottom); }
      var names = [].map.call(t.tHead.rows[0].cells, function (c) { return c.childNodes[0] ? c.childNodes[0].textContent.trim() : ''; });
      [].forEach.call(body.rows, function (r) { if (r.cells.length === names.length) [].forEach.call(r.cells, function (td, i) { td.setAttribute('data-label', names[i]); }); });
      t.classList.add('wt-stack');
      function paginate() {
        if (!all) return;
        var match = [].filter.call(body.rows, function (r) { return r !== empty && r.style.display !== 'none'; });
        var pages = Math.max(1, Math.ceil(match.length / size)); page = Math.min(page, pages - 1);
        [].forEach.call(body.rows, function (r) { r.hidden = false; });
        match.forEach(function (r, i) { r.hidden = i < page * size || i >= (page + 1) * size; });
        [bottom].forEach(function (bar) {
          bar.innerHTML = '';
          bar.appendChild(el('span', '', match.length ? 'Showing <b>' + (page * size + 1) + '\u2013' + Math.min((page + 1) * size, match.length) + '</b> of <b>' + match.length + '</b>' : 'No records'));
          bar.appendChild(el('span', 'wt-sp'));
          {
            var per = el('select', '', [10, 25, 50, 100].map(function (n) { return '<option value="' + n + '"' + (n === size ? ' selected' : '') + '>' + n + ' per page</option>'; }).join(''));
            per.setAttribute('data-no-search', ''); per.setAttribute('aria-label', 'Rows per page');
            per.onchange = function () { size = +per.value; page = 0; paginate(); };
            bar.appendChild(per);
          }
          function go(label, to, off, on) { var b = el('button', on ? 'on' : '', label); b.type = 'button'; b.disabled = off; b.onclick = function () { page = to; paginate(); }; bar.appendChild(b); }
          go('First', 0, page === 0); go('Previous', page - 1, page === 0);
          var from = Math.max(0, Math.min(page - 4, pages - 10));
          for (var i = from; i < Math.min(pages, from + 10); i++) go(i + 1, i, false, i === page);
          go('Next', page + 1, page === pages - 1); go('Last', pages - 1, page === pages - 1);
        });
      }

      // Whether a row passes the search and filters; "at" says where a column sits in that row's table.
      function matches(r, at) {
        var q = state.q.toLowerCase();
        var hit = !q || r.textContent.toLowerCase().indexOf(q) > -1;
        if (hit) selCols.forEach(function (c) { var v = state.sel[c.i]; if (v && valuesOf(r.cells[at(c.i)]).indexOf(v) < 0) hit = false; });
        if (hit) dateCols.forEach(function (c) { var v = textOf(r.cells[at(c.i)]), f = state.from[c.i], to = state.to[c.i]; if ((f && v < f) || (to && v > to)) hit = false; });
        return hit;
      }

      function apply() {
        var shown = 0;
        rows.forEach(function (r) {
          var hit = matches(r, function (i) { return i; });
          r.style.display = hit ? '' : 'none'; if (hit) shown++;
        });
        empty.style.display = shown ? 'none' : '';
        var active = [];
        if (state.q) active.push(['Search: ' + state.q, function () { state.q = ''; search.querySelector('input').value = ''; }]);
        selCols.forEach(function (c) { if (state.sel[c.i]) active.push([c.head + ': ' + state.sel[c.i], function () { state.sel[c.i] = ''; pickers[selCols.indexOf(c)].setValue('', true); }]); });
        chips.innerHTML = '';
        active.forEach(function (a) {
          var chip = el('span', 'wv-chip', esc(a[0])); var x = el('button', '', '✕'); x.type = 'button'; x.setAttribute('aria-label', 'Remove filter');
          x.addEventListener('click', function () { a[1](); apply(); }); chip.appendChild(x); chips.appendChild(chip);
        });
        var anyDate = Object.keys(state.from).concat(Object.keys(state.to)).some(function (k) { return state.from[k] || state.to[k]; });
        chips.hidden = !active.length; clear.hidden = !(active.length || anyDate);
        var nOn = selCols.filter(function (c) { return state.sel[c.i]; }).length + dateCols.filter(function (c) { return state.from[c.i] || state.to[c.i]; }).length;
        badge.textContent = nOn; badge.hidden = !nOn;
        page = 0; paginate();
        count.textContent = (shown === rows.length ? rows.length + ' rows' : 'Showing ' + shown + ' of ' + rows.length) + (paged ? ' on this page' : '');
      }
      search.querySelector('input').addEventListener('input', function (e) { state.q = e.target.value.trim(); apply(); });
      clear.addEventListener('click', function () {
        state = { q: '', sel: {}, from: {}, to: {} };
        tools.querySelectorAll('input').forEach(function (i) { i.value = ''; });
        pickers.forEach(function (p) { p.setValue('', true); });
        apply();
      });
      if (exp) exp.addEventListener('click', async function (e) {
        var item = e.target.closest('[data-f]'); if (!item || !window.WaveExport) return;
        var keep = cols.filter(function (c) { return !c.action; });
        var table = t, index = keep.map(function (c) { return c.i; });
        if (paged) {
          item.disabled = true;
          try {
            table = await everyPage(main);
            var names = [].map.call(table.tHead.rows[0].cells, function (c) { return c.textContent.trim(); });
            var at = function (i) { return names.indexOf(cols[i].head); };
            index = keep.map(function (c) { return at(c.i); });
            [].forEach.call(table.tBodies[0].rows, function (r) { r.style.display = matches(r, at) ? '' : 'none'; });
          } catch (err) {
            console.error(err);
            if (window.WaveToast) WaveToast.error('The export could not be created. Please try again.');
            return;
          } finally { item.disabled = false; }
        }
        window.WaveExport(table, index, keep.map(function (c) { return c.head; }), item.dataset.f);
      });
      t.addEventListener('wv:sorted', function () { paginate(); });
      var q = new URL(location.href).searchParams.get('q');
      if (q) { search.querySelector('input').value = q; state.q = q; }
      apply();
    });
  }

  // A long table fills the space left on screen: only its rows scroll, the header row never moves.
  function fitTables() {
    var main = document.querySelector('.wave-main');
    if (!main || window.innerWidth <= 640) return;
    var frames = [].filter.call(main.querySelectorAll('.table-responsive'), function (f) { return f.offsetParent; });
    if (frames.length !== 1) return;
    var f = frames[0];
    f.style.setProperty('max-height', 'none', 'important');
    // A table with more of the page below it (e.g. a preview) shows its whole page of rows instead of a scroll box.
    if (f.closest('[data-wv-natural]')) return;
    main.scrollTop = 0;
    var bottom = Math.max.apply(null, [].map.call(main.children, function (c) { return c.getBoundingClientRect().bottom; }));
    var around = bottom - main.getBoundingClientRect().top - f.offsetHeight + parseFloat(getComputedStyle(main).paddingBottom);
    // Never squeeze the table into a small box: with an open filter panel the page scrolls instead.
    f.style.setProperty('max-height', Math.max(440, Math.floor(main.clientHeight - around)) + 'px', 'important');
  }
  window.addEventListener('resize', fitTables);

  // The subtask form behaves the same on its own page and in the pop-up.
  function subtaskForm(root) {
    var managed = root.querySelector('#isTargetsManaged'), task = root.querySelector('#taskSelect'), project = root.querySelector('#projectPick');
    if (!managed) return;
    var form = managed.form;
    function targets() {
      var on = managed.checked;
      root.querySelector('#manualTargetFields').style.display = on ? 'none' : '';
      root.querySelector('#manualUpperBoundFields').style.display = on ? 'none' : '';
      root.querySelector('#targetLevelGroup').style.display = on ? '' : 'none';
      root.querySelector('#targetProductivity').disabled = on;
      root.querySelector('#upperBound').disabled = on;
      root.querySelectorAll('input[name="targetLevel"]').forEach(function (r) { r.disabled = !on; });
    }
    managed.addEventListener('change', targets); targets();
    form.addEventListener('submit', function (e) {
      if (managed.checked && !form.querySelector('input[name="targetLevel"]:checked')) {
        e.preventDefault(); e.stopImmediatePropagation();
        if (window.WaveToast) WaveToast.error('Please select a target level.');
      }
    }, true);
    // Top-down choice: the task list only offers the chosen project's tasks.
    if (!task || !project) return; // opened from a task: nothing to choose
    var all = [].filter.call(task.options, function (o) { return o.value; }).map(function (o) {
      return { value: o.value, text: o.textContent.trim(), selected: o.hasAttribute('selected'), projects: (o.dataset.projects || '').split('||').filter(Boolean).map(function (p) { return p.split('::'); }) };
    });
    var names = {};
    all.forEach(function (t) { t.projects.forEach(function (p) { names[p[0]] = p[1]; }); });
    Object.keys(names).sort(function (a, b) { return names[a].localeCompare(names[b]); }).forEach(function (id) { project.add(new Option(names[id], id)); });
    var current = all.filter(function (t) { return t.selected; })[0];
    if (current && current.projects.length) project.value = current.projects[0][0];
    function fill(keep) {
      task.length = 0;
      task.add(new Option(project.value ? '-- Select Task --' : 'Choose a project first', ''));
      all.forEach(function (t) {
        if (t.projects.some(function (p) { return p[0] === project.value; })) task.add(new Option(t.text, t.value));
      });
      task.value = keep || '';
      task.disabled = !project.value;
    }
    fill(current && current.value);
    project.addEventListener('change', function () { fill(); });
  }

  // "Set up a task": subtasks are filled in on the same form, one block each.
  function taskRows(main) {
    var box = main.querySelector('#subtaskRows');
    if (!box) return;
    var list = box.querySelector('.st-list'), tpl = box.querySelector('template'), next = 0;
    function add(i) {
      var holder = document.createElement('div');
      holder.innerHTML = tpl.innerHTML.replace(/__i__/g, i);
      var row = holder.firstElementChild;
      list.appendChild(row);
      next = Math.max(next, i + 1);
      enhanceSelects(row);
      return row;
    }
    box.querySelector('.st-add').addEventListener('click', function () { add(next); });
    list.addEventListener('click', function (e) { var b = e.target.closest('.st-remove'); if (b) b.closest('.st-row').remove(); });
    // After a refused save, bring the rows back with what was typed.
    var state = document.querySelector('[data-values]'), values = {};
    try { values = JSON.parse((state && state.dataset.values) || '{}'); } catch (e) { values = {}; }
    var used = Object.keys(values).map(function (n) { var m = n.match(/^subtasks\[(\d+)\]/); return m ? +m[1] : -1; })
      .filter(function (i, at, all) { return i >= 0 && all.indexOf(i) === at; }).sort(function (a, b) { return a - b; });
    used.forEach(function (i) {
      var row = add(i);
      row.querySelectorAll('[name]').forEach(function (f) {
        var v = values[f.name];
        if (!v) return;
        if (f.tagName !== 'SELECT') { f.value = v[0]; return; }
        if (f.tomselect) {
          v.forEach(function (x) { if (x && !f.tomselect.options[x]) f.tomselect.addOption({ value: x, text: x }); });
          f.tomselect.setValue(f.multiple ? v : v[0], true);
        }
      });
    });
    if (!used.length) add(0);
  }

  // Small add / edit forms open over the list instead of leaving the page.
  var MODAL_URL = /^\/admin\/((add|edit)-(task|subtask)-name|edit-task)(\/\d+)?(\?.*)?$/;
  function openForm(url) {
    var idle = window.WaveBusy(document.body.querySelector('.wave-main'));
    fetch(url, { credentials: 'same-origin' }).then(function (res) { return res.text(); }).then(function (html) {
      idle();
      var page = new DOMParser().parseFromString(html, 'text/html'), box = page.querySelector('.wave-main .form-wrapper');
      if (!box || !box.querySelector('form[action*="task"]')) { location.href = url; return; }
      var back = el('div', 'wt-modal'), win = el('div', 'wt-modal-win wave-main'), wrap = document.importNode(box, true);
      wrap.querySelectorAll('a.btn').forEach(function (a) { a.remove(); });
      function close() { back.remove(); document.removeEventListener('keydown', esc_); }
      function esc_(e) { if (e.key === 'Escape') close(); }
      win.setAttribute('role', 'dialog'); win.setAttribute('aria-modal', 'true');
      var head = el('div', 'wm-head'), title = el('h5'), x = el('button', 'wm-x', '&times;');
      title.textContent = (page.title.split('|').pop() || '').trim(); x.type = 'button'; x.setAttribute('aria-label', 'Close'); x.onclick = close;
      head.appendChild(title); head.appendChild(x); win.appendChild(head); win.appendChild(wrap); back.appendChild(win); document.body.appendChild(back);
      subtaskForm(win); proForms(win); enhanceSelects(win);
      var cancel = wrap.querySelector('.pf-cancel'); if (cancel) cancel.onclick = close;
      back.addEventListener('mousedown', function (e) { if (e.target === back) close(); });
      document.addEventListener('keydown', esc_);
      var first = wrap.querySelector('input:not([type=hidden]),select'); if (first) first.focus();
    }).catch(function () { idle(); location.href = url; });
  }
  document.addEventListener('click', function (e) {
    var n = e.target.closest('a[href], [onclick]'); if (!n) return;
    var m = (n.getAttribute('href') || n.getAttribute('onclick') || '').match(/\/admin\/[A-Za-z0-9\/?=&-]+/);
    // Sidebar links open their page.
    if (!m || !MODAL_URL.test(m[0]) || n.closest('.wave-sidebar')) return;
    e.preventDefault(); e.stopPropagation(); openForm(m[0]);
  }, true);

  // On a paged list, typing a search opens it with ?q=, which loads the whole list once and searches it.
  function searchWholeList(main) {
    var box = main.querySelector('.wv-tools .wv-filter input'), table = main.querySelector('table');
    if (!box || !table) return;
    if (table.dataset.wvAll) { if (box.value) box.focus(); return; }
    if (!main.querySelector('.pagination')) return;
    var url = new URL(location.href), timer;
    box.placeholder = 'Search all records\u2026';
    box.addEventListener('input', function () {
      clearTimeout(timer);
      timer = setTimeout(function () {
        var v = box.value.trim(); if (v.length < 2) return;
        url.searchParams.set('q', v); url.searchParams.delete('page');
        location.assign(url);
      }, 700);
    });
  }

  // The page numbers sit at the foot of the table's own card, not loose below it.
  function pagerInCard(main) {
    var pager = main.querySelector('.pagination'), table = main.querySelector('table');
    if (!pager || !table || table.dataset.wvAll) return;
    var nav = pager.closest('nav') || pager, card = table.closest('.wt-card') || table.closest('.table-wrapper');
    if (!card) return;
    nav.classList.add('wt-foot'); card.appendChild(nav);
  }

  async function init() {
    var main = document.querySelector('.wave-main');
    if (!main) return;
    reportPicker(main);
    if (!window.matchMedia('(prefers-reduced-motion: reduce)').matches) main.querySelectorAll('.emp-kpi-val').forEach(function (v) {
      var end = v.textContent.trim(); if (!/^\d+$/.test(end)) return;
      var start = performance.now();
      (function step(now) { var k = Math.min(1, (now - start) / 700); v.textContent = Math.round(end * (1 - Math.pow(1 - k, 3))); if (k < 1) requestAnimationFrame(step); })(start);
      setTimeout(function () { v.textContent = end; }, 800);
    });
    // Paged lists and long ones (Users & Roles sends every row at once) get the spinner while they are put together.
    var long = main.querySelectorAll('tbody tr').length > 25;
    var idleTable = window.WaveBusy && (long || main.querySelector('.pagination')) && window.WaveBusy(main);
    try {
      if (long) await new Promise(function (done) { setTimeout(done, 300); });   // let the spinner be drawn first
      await gatherPages(main);
    } finally { if (idleTable) setTimeout(idleTable, 0); }
    // The list's own search box is replaced by the live one above the table.
    var table = main.querySelector('table');
    if (table && !table.hasAttribute('data-wv-tools-off') && table.tBodies[0] && table.tBodies[0].rows.length) {
      main.querySelectorAll('form.input-group[method="get"]').forEach(function (f) { f.hidden = true; f.classList.add('d-none'); });
    }
    peopleColumns(main);
    hideDenied();
    groupActions(main);
    actionsFirst(main);
    enhanceTables(main);
    dressCells(main);
    searchWholeList(main);
    pagerInCard(main);
    subtaskForm(main);
    proForms(main);
    main.querySelectorAll('.edit-icon, i.fa-edit[onclick], i.fa-pen-to-square[onclick]').forEach(function (i) {
      i.setAttribute('role', 'button'); i.setAttribute('tabindex', '0'); if (!i.title) i.title = 'Edit';
      i.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); i.click(); } });
    });
    // Run after the page's own scripts have set things up
    setTimeout(function () { enhanceSelects(main);
    taskRows(main); }, 0);
    // Server-filtered tables skip the toolbar above, but still need to stack into cards on phones.
    main.querySelectorAll('table[data-wv-tools-off]').forEach(function (t) {
      if (!t.tHead || !t.tBodies[0]) return;
      var heads = [].map.call(t.tHead.rows[0].cells, function (c) { return c.textContent.replace(/[\u2195\u2191\u2193]/g, '').trim(); });
      [].forEach.call(t.tBodies[0].rows, function (r) { if (r.cells.length === heads.length) [].forEach.call(r.cells, function (td, i) { td.setAttribute('data-label', heads[i]); }); });
      t.classList.add('wt-stack');
    });
    fitTables();
    if (window.ResizeObserver) { var ro = new ResizeObserver(function () { fitTables(); }); main.querySelectorAll('.wv-tools, .lf').forEach(function (t) { ro.observe(t); }); }
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else window.addEventListener('load', init);
})();
