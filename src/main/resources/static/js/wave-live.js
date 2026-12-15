/*
 * WAVE live: one connection per open page that brings new messages, typing, delivered and seen as they happen.
 * Updates the bell and the Messages count on every page, shows a short pop-up for a new message, and passes every
 * event on as a "wave:live" event (the Messages page listens to it). Staff only: employees have no Messages.
 */
(function () {
  if (window.WaveLive || !window.EventSource) return;
  var es = null, retry = 0, onMessages = location.pathname === '/inbox';

  function role() { var r = document.getElementById('waveRole'); return r ? r.dataset.role : null; }
  function esc(t) { var d = document.createElement('div'); d.textContent = t == null ? '' : t; return d.innerHTML; }

  function setMessagesBadge(n) {
    document.querySelectorAll('.sb-toggle[href="/inbox"]').forEach(function (a) {
      var b = a.querySelector('.sb-badge');
      if (!b && n > 0) { b = document.createElement('span'); b.className = 'sb-badge blue'; a.appendChild(b); }
      if (b) { b.textContent = n > 99 ? '99+' : n; b.style.display = n > 0 ? '' : 'none'; }
    });
  }

  /** Fresh bell items and unread count from the server, drawn by the topbar's own code. */
  function refreshBell() {
    return fetch('/bell', { headers: { 'Accept': 'application/json' } }).then(function (r) { return r.ok ? r.json() : null; }).then(function (d) {
      if (!d) return;
      var holder = document.getElementById('tbServerItems');
      if (holder) { holder.textContent = d.items || '[]'; document.dispatchEvent(new Event('wave:notify')); }
      setMessagesBadge(d.unread || 0);
      var bell = document.getElementById('tbBell');
      if (bell) { bell.classList.remove('tb-ring'); void bell.offsetWidth; }
    }).catch(function () {});
  }

  function popup(d) {
    var wrap = document.getElementById('wlPop');
    if (!wrap) {
      wrap = document.createElement('div'); wrap.id = 'wlPop';
      wrap.style.cssText = 'position:fixed;right:20px;bottom:20px;z-index:2000;display:flex;flex-direction:column;gap:10px;max-width:360px;width:calc(100vw - 40px)';
      document.body.appendChild(wrap);
    }
    var a = document.createElement('a');
    a.href = '/inbox#c' + (d.fromId || 0);
    a.style.cssText = 'display:flex;gap:12px;align-items:flex-start;background:#fff;border:1px solid #e4e7ec;border-radius:14px;padding:12px 14px;'
      + 'box-shadow:0 12px 32px rgba(16,24,40,.18);text-decoration:none;color:#101828;transform:translateY(12px);opacity:0;transition:all .25s ease';
    var p = (d.from || 'WAVE').trim().split(/\s+/), ini = d.fromId ? (p[0][0] + (p.length > 1 ? p[p.length - 1][0] : '')).toUpperCase() : '';
    a.innerHTML = '<span style="width:40px;height:40px;border-radius:50%;flex:0 0 auto;display:grid;place-items:center;color:#fff;font-weight:700;font-size:.8rem;background:'
      + (d.fromId ? '#304675' : '#0e9384') + '">' + (d.fromId ? esc(ini) : '<i class="fas fa-bell"></i>') + '</span>'
      + '<span style="min-width:0;flex:1"><b style="display:block;font-size:.9rem">' + esc(d.from || 'WAVE')
      + '</b><span style="display:block;font-size:.84rem;color:#475467;overflow:hidden;text-overflow:ellipsis;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical">'
      + esc(d.kind === 'MESSAGE' ? d.body : d.title) + '</span></span>'
      + '<span style="font-size:.7rem;color:#98a2b3;flex:0 0 auto">now</span>';
    wrap.appendChild(a);
    requestAnimationFrame(function () { a.style.transform = 'none'; a.style.opacity = '1'; });
    setTimeout(function () { a.style.opacity = '0'; setTimeout(function () { a.remove(); }, 300); }, 6000);
  }

  function emit(type, data) { document.dispatchEvent(new CustomEvent('wave:live', { detail: { type: type, data: data } })); }

  // What a live event does in this tab.
  function handle(type, d) {
    if (type === 'notice') {
      emit('notice', d);
      // On Messages, with that conversation open, the page shows it itself. Only the tab you are looking at pops up.
      var openHere = onMessages && location.hash === '#c' + (d.fromId || 0) && !document.hidden;
      if (!openHere && !document.hidden) popup(d);
      refreshBell();
    } else emit(type, d);
  }

  // One connection for the whole browser: browsers allow only 6 connections per site, and every open tab keeping its own
  // live line would leave nothing for loading pages. One tab holds the line and tells the others.
  var chan = null, uid = '';
  function relay(type, d) { handle(type, d); if (chan) chan.postMessage({ type: type, data: d }); }

  function connect() {
    if (es) es.close();
    es = new EventSource('/live');
    es.addEventListener('hello', function () { retry = 0; });
    ['notice', 'typing', 'status', 'presence'].forEach(function (t) {
      es.addEventListener(t, function (e) { relay(t, JSON.parse(e.data)); });
    });
    es.onerror = function () {
      // The browser retries by itself; if the server said no (signed out), stop.
      if (es.readyState === EventSource.CLOSED) { es = null; retry++; if (retry < 20) setTimeout(connect, Math.min(30000, 2000 * retry)); }
    };
  }

  function start() {
    var el = document.getElementById('waveRole');
    if (!el || !el.dataset.role) return;
    uid = el.dataset.user || '';
    if (window.BroadcastChannel && navigator.locks) {
      chan = new BroadcastChannel('wave-live-' + uid);
      chan.onmessage = function (m) { if (m.data && m.data.type) handle(m.data.type, m.data.data); };
      // Whoever gets the lock keeps the connection; if that tab closes, the next one takes over.
      navigator.locks.request('wave-live-' + uid, function () {
        connect();
        return new Promise(function () { });
      });
      window.addEventListener('pagehide', function () { if (es) es.close(); });
    } else connect();
    // Coming back to the tab: bring the counts up to date at once.
    document.addEventListener('visibilitychange', function () { if (!document.hidden) { refreshBell(); emit('focus', {}); } });
  }

  window.WaveLive = { refreshBell: refreshBell, setMessagesBadge: setMessagesBadge };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
