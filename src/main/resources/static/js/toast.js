/* WAVE toast notifications + global client-side error reporting. */
(function () {
  'use strict';
  var box, styled;
  // color: icon, bar and edge; ink: the title; bg/bg2: the two stripes of the card.
  var TYPES = {
    error:   { color: '#ff3b30', ink: '#c21807', bg: '#ffffff', bg2: '#ffeeec', title: 'Something went wrong' },
    success: { color: '#12b76a', ink: '#067647', bg: '#ffffff', bg2: '#e8fbf1', title: 'Done' },
    warning: { color: '#ff9500', ink: '#b54708', bg: '#ffffff', bg2: '#fff4e0', title: 'Attention' },
    info:    { color: '#2f6bff', ink: '#1c47b8', bg: '#ffffff', bg2: '#ebf2ff', title: 'Note' }
  };
  var TRIANGLE = '<svg viewBox="0 0 24 24" width="22" height="22"><path fill="currentColor" d="M12 2.6 23 21.4H1z"/><path stroke="#fff" stroke-width="2.4" stroke-linecap="round" d="M12 9.6v5M12 18v.1"/></svg>';
  var TICK = '<svg viewBox="0 0 24 24" width="22" height="22"><circle cx="12" cy="12" r="11" fill="currentColor"/><path fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" d="m7 12.5 3.3 3.3L17 9"/></svg>';
  var CIRCLE = '<svg viewBox="0 0 24 24" width="22" height="22"><circle cx="12" cy="12" r="11" fill="currentColor"/><path stroke="#fff" stroke-width="2.6" stroke-linecap="round" d="M12 11v6M12 7.2v.1"/></svg>';
  function injectCss() {
    if (styled) return; styled = true;
    var st = document.createElement('style');
    st.textContent =
      '#wave-toasts{position:fixed;right:16px;bottom:16px;z-index:100000;display:flex;flex-direction:column-reverse;gap:10px;width:min(380px,calc(100vw - 32px));pointer-events:none}' +
      '.wt{pointer-events:auto;position:relative;overflow:hidden;display:flex;gap:12px;align-items:flex-start;color:#1d2939;border:1px solid #e4e9f2;border-left:5px solid var(--c);border-radius:10px;padding:16px 40px 18px 14px;background:repeating-linear-gradient(45deg,var(--bg) 0 28px,var(--bg2) 28px 56px);box-shadow:0 12px 32px rgba(48,70,117,.22),0 2px 6px rgba(48,70,117,.10);font:14px/1.5 Inter,"Segoe UI",Tahoma,sans-serif;animation:wt-in .25s ease-out}' +
      '.wt.out{animation:wt-out .2s ease-in forwards}' +
      '.wt-i{flex:none;width:22px;height:22px;color:var(--c)}.wt-i svg{display:block}' +
      '.wt-t{color:var(--ink);font-weight:700;line-height:1.35;margin-bottom:2px}.wt-m{overflow-wrap:anywhere;font-size:13.5px;white-space:pre-line}' +
      '.wt-x{position:absolute;top:10px;right:12px;border:0;background:none;font-size:22px;line-height:1;color:#2b3340;opacity:.6;cursor:pointer;padding:0 2px}.wt-x:hover{opacity:1}' +
      '.wt-track{position:absolute;left:0;right:0;bottom:0;height:6px;background:rgba(0,0,0,.08)}.wt-b{height:100%;background:var(--c);transform-origin:left;animation:wt-bar linear forwards}' +
      '@keyframes wt-in{from{opacity:0;transform:translateY(16px)}to{opacity:1;transform:none}}' +
      '@keyframes wt-out{to{opacity:0;transform:translateX(24px)}}' +
      '@keyframes wt-bar{from{transform:scaleX(1)}to{transform:scaleX(0)}}' +
      '@media (prefers-reduced-motion:reduce){.wt,.wt.out{animation:none}.wt-track{display:none}}';
    document.head.appendChild(st);
  }
  function container() {
    if (box) return box;
    injectCss();
    box = document.createElement('div');
    box.id = 'wave-toasts';
    box.setAttribute('aria-live', 'polite');
    document.body.appendChild(box);
    return box;
  }
  // Every message shown is also kept (latest 20) so the bell in the top bar can list it.
  function remember(message, type) {
    try {
      var list = JSON.parse(localStorage.getItem('waveNotifs') || '[]');
      list.unshift({ m: message, t: type || 'info', at: Date.now() });
      localStorage.setItem('waveNotifs', JSON.stringify(list.slice(0, 20)));
      document.dispatchEvent(new Event('wave:notify'));
    } catch (e) {}
  }
  function show(message, type, ms) {
    var d = TYPES[type] || TYPES.info, dur = ms === 0 ? 0 : (ms || (type === 'error' ? 8000 : 5000));
    var t = document.createElement('div');
    t.className = 'wt'; t.style.setProperty('--c', d.color); t.style.setProperty('--ink', d.ink); t.style.setProperty('--bg', d.bg); t.style.setProperty('--bg2', d.bg2);
    t.setAttribute('role', type === 'error' ? 'alert' : 'status');
    t.innerHTML = '<div class="wt-i"></div><div><div class="wt-t"></div><div class="wt-m"></div></div>' +
      '<button type="button" class="wt-x" aria-label="Close">\u00d7</button>';
    t.querySelector('.wt-i').innerHTML = type === 'success' ? TICK : type === 'error' || type === 'warning' ? TRIANGLE : CIRCLE;
    t.querySelector('.wt-t').textContent = d.title;
    t.querySelector('.wt-m').textContent = message;
    function close() { t.classList.add('out'); setTimeout(function () { t.remove(); }, 200); }
    t.querySelector('.wt-x').onclick = close;
    if (dur) {
      var bar = document.createElement('div'); bar.className = 'wt-b'; bar.style.animationDuration = dur + 'ms';
      var track = document.createElement('div'); track.className = 'wt-track'; track.appendChild(bar); t.appendChild(track);
      var timer = setTimeout(close, dur);
      t.onmouseenter = function () { clearTimeout(timer); bar.style.animationPlayState = 'paused'; };
      t.onmouseleave = function () { bar.style.animationPlayState = 'running'; timer = setTimeout(close, 2000); };
    }
    container().appendChild(t);
  }
  // The server uses this to know what "today" is for you, whatever its own time zone.
  var d = new Date();
  document.cookie = 'waveDay=' + d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2) + ';path=/;SameSite=Lax';
  window.WaveToast = {
    show: show,
    error: function (m, ms) { show(m, 'error', ms); },
    success: function (m, ms) { show(m, 'success', ms); },
    warning: function (m, ms) { show(m, 'warning', ms); },
    info: function (m, ms) { show(m, 'info', ms); }
  };

  // Toast any failed fetch() call (server error, network failure, expired session).
  if (window.fetch) {
    var orig = window.fetch.bind(window);
    window.fetch = function () {
      return orig.apply(null, arguments).then(function (r) {
        if (r.ok && !r.redirected) resetSession();
        if (r.redirected && /\/(\?.*)?$/.test(new URL(r.url).pathname)) {
          show('Your session has expired. Please log in again.', 'error');
        } else if (!r.ok) {
          r.clone().json().then(function (j) { show(j.message || j.error || ('Request failed (' + r.status + ').'), 'error'); },
            function () { show('Request failed (' + r.status + '). Please try again.', 'error'); });
        }
        return r;
      }, function (e) {
        show('Network error: could not reach the server.', 'error');
        throw e;
      });
    };
  }
  // ---- Session countdown (bottom-left). Keep SESSION_SECONDS equal to server.servlet.session.timeout. ----
  // The server extends the session on every request, so we remember when the last request happened.
  // It is stored in localStorage so every tab of this browser shows the same, real time left.
  var SESSION_SECONDS = 30 * 60, WARN_AT = 120, KEY = 'waveLastRequest', warned = false, badge;
  function fmt(n) { return Math.floor(n / 60) + ':' + ('0' + (n % 60)).slice(-2); }
  function touch(ms) { try { localStorage.setItem(KEY, String(ms || Date.now())); } catch (e) {} warned = false; }
  function secondsLeft() {
    var last = Number(localStorage.getItem(KEY)) || Date.now();
    return Math.max(0, SESSION_SECONDS - Math.floor((Date.now() - last) / 1000));
  }
  function resetSession() { touch(); }
  // This page itself was a server request: count from the moment the browser sent it (not from when scripts finished loading).
  if (document.querySelector && !/^\/(\?.*)?$/.test(location.pathname)) {
    touch(Math.round(performance.timeOrigin || Date.now()));
  } else {
    try { localStorage.removeItem(KEY); } catch (e) {}   // login page: no session yet
  }
  function startSessionTimer() {
    if (!document.querySelector('form[action*="logout"]')) return; // only on logged-in pages
    badge = document.createElement('div');
    badge.style.cssText = 'position:fixed;top:12px;left:50%;transform:translateX(-50%);z-index:100000;background:#304675;color:#fff;padding:10px 18px;border-radius:24px;font:600 16px "Segoe UI",sans-serif;box-shadow:0 2px 6px rgba(0,0,0,.25);cursor:pointer';
    badge.title = 'Time left in your session. Click to stay signed in.';
    badge.onclick = function () { fetch('/fetch-projects').then(resetSession); };
    document.body.appendChild(badge);
    var left = secondsLeft(), expiredShown = false;
    setInterval(function () {
      left = secondsLeft();
      badge.textContent = 'Session: ' + fmt(left);
      badge.style.display = left <= WARN_AT ? '' : 'none';   // only shown in the last 2 minutes
      badge.style.background = '#c0392b';
      if (left <= WARN_AT && left > 0 && !warned) { warned = true; show('Your session expires in 2 minutes. Click the timer (top of the screen) to stay signed in.', 'warning', 15000); }
      if (left === 0 && !expiredShown) { expiredShown = true; show('Your session has expired. Please log in again.', 'error', 0); }
      if (left > 0) expiredShown = false;
    }, 1000);
    badge.textContent = 'Session: ' + fmt(left);
    badge.style.display = left <= WARN_AT ? '' : 'none';
  }
  document.addEventListener('DOMContentLoaded', startSessionTimer);

  // Tell the server what this timer is doing, so supervisors can see who is working on what.
  function reportTimer() {
    var role = document.getElementById('waveRole');
    if (!role || role.dataset.role !== 'employee') return;
    lastState = localStorage.getItem('waveTrackingState') || '';
    var state = null, chosen = {};
    try { state = JSON.parse(localStorage.getItem('waveTrackingState')); chosen = JSON.parse(localStorage.getItem('waveEntrySelections')) || {}; } catch (e) {}
    var running = state && state.startMs;
    if (!running && !localStorage.getItem('waveReported')) return;
    var data = new URLSearchParams();
    if (running) {
      data.set('startedAt', Math.round(state.startMs));
      if (chosen.assignedProject) data.set('projectId', chosen.assignedProject);
      if (chosen.assignedSubtask) data.set('subtaskId', chosen.assignedSubtask);
      if (chosen.assignedTask) data.set('taskId', chosen.assignedTask);
      var done = (state.breaks || []).filter(function (b) { return b.fromMs; }).map(function (b) { return Math.round(b.fromMs) + '-' + Math.round(b.toMs) + (b.lunch ? '-L' : ''); }).join(',');
      if (done) data.set('breaks', done);
      if (state.paused && state.pauseStartMs) { data.set('breakSince', Math.round(state.pauseStartMs)); if (state.lunch) data.set('lunch', 'true'); }
    }
    var x = new XMLHttpRequest();
    x.open('POST', '/employee/live');
    x.setRequestHeader(role.dataset.csrfHeader, role.dataset.csrf);
    x.onload = function () {
      // A report that did not reach WAVE (signed out, server restarted) leaves supervisors seeing no timer: say so, once in a while.
      var ok = x.status >= 200 && x.status < 300 && (!x.responseURL || /\/employee\/live$/.test(new URL(x.responseURL).pathname));
      if (!ok) { reportFailed(running); return; }
      lastFail = 0; misses = 0;
      if (running) localStorage.setItem('waveReported', '1'); else localStorage.removeItem('waveReported');
    };
    x.onerror = function () { reportFailed(running); };
    x.send(data);
  }
  var lastFail = 0, lastState = null, misses = 0;
  function reportFailed(running) {
    // one missed report (a restart, a network blip) is put right by the next one: warn only when it keeps failing
    if (!running || ++misses < 3 || Date.now() - lastFail < 10 * 60 * 1000) return;
    lastFail = Date.now();
    show('Your timer is running, but WAVE could not record it, so your supervisor cannot see it. Refresh the page or sign in again: your time is kept.', 'warning', 15000);
  }
  window.WaveReportTimer = reportTimer;
  document.addEventListener('DOMContentLoaded', reportTimer);
  setInterval(reportTimer, 60 * 1000);
  // Start, break, lunch and End day are reported within seconds rather than at the next minute.
  setInterval(function () {
    if (lastState === null) return;
    var now = localStorage.getItem('waveTrackingState') || '';
    if (now !== lastState) reportTimer();
  }, 3000);
  document.addEventListener('visibilitychange', function () { if (!document.hidden) reportTimer(); });
  window.addEventListener('online', reportTimer);
  // Start, break, resume, end and a change of project are reported straight away.
  document.addEventListener('click', function (e) { if (e.target.closest('#trackBtn, #pauseBtn, #lunchBtn')) setTimeout(reportTimer, 50); });
  document.addEventListener('change', function (e) { if (e.target.id && e.target.id.indexOf('assigned') === 0) setTimeout(reportTimer, 50); });

  // ---- Forgotten timer: ask once, then wait in the bell until it is saved or discarded ----
  var ENTRY = '/employee/fill-productivity', MIN_KEY = 'waveForgotMin', pop = null;
  function forgotten() {
    var role = document.getElementById('waveRole'), state = null;
    if (!role || role.dataset.role !== 'employee') return null;
    try { state = JSON.parse(localStorage.getItem('waveTrackingState')); } catch (e) {}
    return state && state.startMs && Date.now() - state.startMs > 16 * 60 * 60 * 1000 ? state : null;
  }
  function bell() { document.dispatchEvent(new Event('wave:notify')); }
  function closePop() { if (pop) { pop.remove(); pop = null; } }
  function updateEndTime() {
    closePop();
    if (location.pathname !== ENTRY) { sessionStorage.setItem(MIN_KEY, forgotten().startMs); location.href = ENTRY + '#end'; return; }
    var input = document.getElementById('leftAt');
    if (input) { input.scrollIntoView({ block: 'center' }); input.focus(); }
  }
  function discard() {
    closePop();
    function drop() {
      if (window.WaveDiscardTimer) window.WaveDiscardTimer();   // the entry page also resets its clock
      else ['waveTrackingState', 'waveTrackingStart', 'waveStoppedEntry', 'waveStopBreaks', 'waveTyping', 'waveEntrySelections']
        .forEach(function (k) { localStorage.removeItem(k); });
      sessionStorage.removeItem(MIN_KEY);
      if (window.WaveReportTimer) window.WaveReportTimer();
      bell();
    }
    if (window.WaveAsk) window.WaveAsk('Discard this timer?', 'Nothing will be saved for that day.', 'Discard', true, '', drop); else drop();
  }
  function openPop() {
    var state = forgotten();
    if (!state || pop) return;
    pop = document.createElement('dialog');
    pop.id = 'waveForgot';
    pop.setAttribute('aria-labelledby', 'waveForgotTitle');
    pop.style.cssText = 'border:0;border-radius:14px;padding:1.25rem;max-width:420px;width:calc(100% - 2rem);box-shadow:0 18px 50px rgba(16,24,40,.3)';
    pop.innerHTML = '<div class="d-flex justify-content-between align-items-start gap-2"><h5 id="waveForgotTitle" class="mb-2">Did you forget to turn off the timer?</h5>' +
      '<button type="button" class="btn btn-sm btn-light" data-do="min" aria-label="Minimise" title="Minimise">&minus;</button></div>' +
      '<p class="mb-3"></p><div class="d-flex flex-wrap gap-2 justify-content-end">' +
      '<button type="button" class="btn btn-outline-danger" data-do="discard">Discard</button>' +
      '<button type="button" class="btn btn-primary" data-do="yes">Yes, update end time</button></div>';
    pop.querySelector('p').textContent = 'We noticed you left the timer running for more than ' + Math.floor((Date.now() - state.startMs) / 36e5) +
      ' hours (started ' + new Date(state.startMs).toLocaleString() + '). Please update your end of day time.';
    function minimise() { sessionStorage.setItem(MIN_KEY, state.startMs); closePop(); bell(); }
    pop.addEventListener('cancel', function (e) { e.preventDefault(); minimise(); });   // Escape
    pop.querySelector('[data-do=min]').onclick = minimise;
    pop.querySelector('[data-do=discard]').onclick = discard;
    pop.querySelector('[data-do=yes]').onclick = updateEndTime;
    document.body.appendChild(pop);
    pop.showModal();
    bell();
  }
  // Opens by itself unless it was minimised.
  function remindForgotten() {
    var state = forgotten();
    if (state && sessionStorage.getItem(MIN_KEY) !== String(state.startMs)) openPop();
  }
  window.WaveForgotten = { open: openPop, remind: remindForgotten, discard: discard };
  document.addEventListener('DOMContentLoaded', function () {
    remindForgotten(); bell();
    if (location.hash === '#end' && forgotten()) updateEndTime();
  });
  setInterval(remindForgotten, 60 * 1000);   // for a page left open overnight

  // ---- Leave: working days still to go, counting today by the hours left between 08:00 and 17:00 ----
  function leaveDaysLeft(from, to, now) {
    var left = 0, first = new Date(from + 'T00:00'), today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    for (var d = new Date(Math.max(first, today)); d <= new Date(to + 'T00:00'); d.setDate(d.getDate() + 1)) {
      if (d.getDay() % 6 === 0 && +d !== +first) continue;   // weekends are not leave days, unless it starts on one
      left += +d === +today ? Math.min(1, Math.max(0, (17 - now.getHours() - now.getMinutes() / 60) / 9)) : 1;
    }
    return Math.round(left * 10) / 10;
  }
  document.addEventListener('DOMContentLoaded', function () {
    document.querySelectorAll('[data-leave-from]').forEach(function (el) {
      var n = leaveDaysLeft(el.dataset.leaveFrom, el.dataset.leaveTo, new Date());
      el.textContent = n + (n === 1 ? ' day left' : ' days left');
    });
  });

  // The timer runs in the browser only, so keep the session alive while one is running or waiting to be saved.
  setInterval(function () {
    if (localStorage.getItem('waveTrackingState') || localStorage.getItem('waveStoppedEntry')) {
      fetch('/fetch-projects').catch(function () {});
    }
  }, 5 * 60 * 1000);


  // ---- Failed form submit: show errors inside the form and refill the entries ----
  document.addEventListener('DOMContentLoaded', function () {
    var st = document.getElementById('wave-form-state');
    if (!st) return;
    var errors = [], values = {};
    try { errors = JSON.parse(st.dataset.errors || '[]'); values = JSON.parse(st.dataset.values || '{}'); } catch (e) { return; }
    var forms = [].slice.call(document.querySelectorAll('form')).filter(function (f) {
      return !/logout/.test(f.getAttribute('action') || '');
    });
    var form = forms.filter(function (f) {
      return Object.keys(values).some(function (n) { return f.querySelector('[name="' + n + '"]'); });
    })[0] || forms[0];
    if (!form) { errors.forEach(function (e) { show(e.message, 'error'); }); return; }

    function field(name) { return form.querySelector('[name="' + name + '"]'); }
    function wait(el, val, tries) {
      return new Promise(function (res) {
        var t = setInterval(function () {
          var ok = [].some.call(el.options, function (o) { return o.value === val; });
          if (ok || --tries <= 0) { clearInterval(t); res(ok); }
        }, 100);
      });
    }
    async function refill() {
      var els = [].slice.call(form.elements).filter(function (el) { return el.name && values[el.name] && el.type !== 'file' && el.type !== 'password' && el.type !== 'hidden'; });
      for (var i = 0; i < els.length; i++) {
        var el = els[i], v = values[el.name];
        if (el.type === 'checkbox' || el.type === 'radio') { el.checked = v.indexOf(el.value) > -1; }
        else if (el.tagName === 'SELECT') {
          if (el.multiple) {
            [].forEach.call(el.options, function (o) { o.selected = v.indexOf(o.value) > -1; });
            // A searchable box (TomSelect) shows its own copy of the choices: put them back there too.
            if (el.tomselect) el.tomselect.setValue(v.filter(function (x) { return el.tomselect.options[x]; }), true);
          }
          else {
            // A name typed into a "pick or type" box is not among the page's choices: add it back.
            if (v[0] && el.hasAttribute('data-create') && ![].some.call(el.options, function (o) { return o.value === v[0]; })) el.add(new Option(v[0], v[0]));
            if (!(v[0] && await wait(el, v[0], 50))) continue;
            el.value = v[0];
            if (el.tomselect) el.tomselect.setValue(v[0], true);
            el.dispatchEvent(new Event('change', { bubbles: true }));
          }
        } else { el.value = v[0]; el.dispatchEvent(new Event('input', { bubbles: true })); }
      }
    }

    // Banner at the top of the form + inline message under each named field.
    var box = document.createElement('div');
    box.className = 'alert alert-danger'; box.setAttribute('role', 'alert');
    box.innerHTML = '<strong></strong>'; box.firstChild.textContent = st.dataset.title || 'Please fix the following:';
    var ul = document.createElement('ul'); ul.style.margin = '6px 0 0';
    errors.forEach(function (e) {
      var li = document.createElement('li'); li.textContent = e.message; ul.appendChild(li);
      var el = e.field && field(e.field);
      if (el) {
        el.classList.add('is-invalid');
        var d = document.createElement('div'); d.className = 'invalid-feedback d-block'; d.textContent = e.message;
        (el.closest('.form-check') || el).insertAdjacentElement('afterend', d);
      }
    });
    box.appendChild(ul);
    // Errors are reported in the toast (full text) and under the field they belong to; no banner.
    // Also raise a toast so the problem cannot be missed.
    show(errors.length === 1 ? errors[0].message : errors.map(function (e) { return '\u2022 ' + e.message; }).join('\n'), 'error', 10000);
    var firstBad = form.querySelector('.is-invalid');
    if (firstBad) { firstBad.scrollIntoView({ behavior: 'smooth', block: 'center' }); try { firstBad.focus({ preventScroll: true }); } catch (e) {} }
    refill();
  });

  // one-time notice from the server (for example "you are already signed in as ...")
  window.addEventListener('load', function () {
    var n = document.getElementById('wave-notice');
    if (n && n.dataset.msg) show(n.dataset.msg, n.dataset.type || 'warning', n.dataset.type ? 5000 : 12000);
  });
  window.addEventListener('unhandledrejection', function (e) { console.error('Unhandled rejection', e.reason); });
  window.addEventListener('error', function (e) { console.error('Script error', e.message, e.filename, e.lineno); });

  // Server-rendered messages: <div data-wave-toast="error" data-message="..."></div>
  document.addEventListener('DOMContentLoaded', function () {
    document.querySelectorAll('[data-wave-toast]').forEach(function (el) {
      if (el.getAttribute('data-message')) show(el.getAttribute('data-message'), el.getAttribute('data-wave-toast'));
    });
  });
})();
