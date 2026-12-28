/* Batch uploads: stay on the page and count 0-100% while the server works through the file. */
window.WaveUpload = function (form) {
  'use strict';
  if (!form) return;
  var box = document.createElement('div');
  box.className = 'wt-up'; box.hidden = true;
  box.innerHTML = '<div class="wt-up-top"><span class="wt-up-text" aria-live="polite"></span><b class="wt-up-num">0%</b></div>' +
    '<div class="wt-up-track" role="progressbar" aria-valuemin="0" aria-valuemax="100"><i></i></div>';
  form.appendChild(box);
  var shown = 0, target = 0, busy = false;
  function draw(text) {
    box.querySelector('.wt-up-num').textContent = shown + '%';
    box.querySelector('i').style.width = shown + '%';
    box.querySelector('[role=progressbar]').setAttribute('aria-valuenow', shown);
    if (text) box.querySelector('.wt-up-text').textContent = text;
  }
  form.addEventListener('submit', async function (e) {
    var file = form.querySelector('input[type=file]');
    e.preventDefault();
    if (busy) return;
    if (!file.files.length) { box.hidden = false; shown = 0; draw('Choose a file first.'); return; }
    busy = true; shown = 0; target = 4; box.hidden = false; box.classList.remove('err');
    var buttons = form.querySelectorAll('button'); buttons.forEach(function (b) { b.disabled = true; });
    draw('Uploading ' + file.files[0].name + '…');
    var data = new FormData(form), headers = { 'X-CSRF-TOKEN': data.get('_csrf') };
    var count = setInterval(function () { if (shown < target) { shown = Math.min(target, shown + 4); draw(); } }, 80);
    var poll;
    function done() { clearInterval(count); clearInterval(poll); busy = false; buttons.forEach(function (b) { b.disabled = false; }); }
    async function read() { return (await (await fetch('/upload-progress', { cache: 'no-store' })).json()).percent; }
    try {
      await fetch('/upload-progress/reset', { method: 'POST', headers: headers });
      poll = setInterval(function () {
        read().then(function (p) { if (p > target) { target = p; draw('Processing rows…'); } }).catch(function () {});
      }, 400);
      // redirect: 'manual' leaves the result message waiting for the page we open next
      var res = await fetch(form.action, { method: 'POST', body: data, redirect: 'manual' });
      if (res.type !== 'opaqueredirect' && !res.ok) throw new Error(res.status);
      var ok = (await read()) === 100;
      done();
      if (!ok) { location.reload(); return; }   // the page shows why it was rejected
      var finish = setInterval(function () {
        shown = Math.min(100, shown + 4); draw('Finishing…');
        if (shown === 100) {
          clearInterval(finish); draw('Upload complete');
          setTimeout(function () { location.href = form.dataset.done || location.pathname; }, 700);
        }
      }, 40);
    } catch (err) {
      done(); box.classList.add('err'); draw('The upload did not finish. Check your connection and try again.');
    }
  });
};
window.WaveUpload(document.querySelector('.wave-main form[enctype="multipart/form-data"][action*="batch"]'));
