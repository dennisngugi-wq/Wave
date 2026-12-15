// Monthly timesheet: the month/year picker beside the previous and next buttons.
(function () {
  const btn = document.getElementById('tsPickBtn'), pop = document.getElementById('tsPick');
  if (!btn || !pop) return;
  const months = document.getElementById('tsMonths'), yearEl = document.getElementById('tsYear');
  const names = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  const cur = { y: +pop.dataset.year, m: +pop.dataset.month }, max = { y: +pop.dataset.maxYear, m: +pop.dataset.maxMonth };
  const MIN_YEAR = max.y - 10;
  let year = cur.y;
  const go = (q) => { window.location.href = '/employee/my-month?' + q; };
  const draw = () => {
    yearEl.textContent = year;
    pop.querySelector('[data-step="-1"]').disabled = year <= MIN_YEAR;
    pop.querySelector('[data-step="1"]').disabled = year >= max.y;
    months.innerHTML = '';
    names.forEach((n, i) => {
      const b = document.createElement('button');
      b.type = 'button'; b.textContent = n;
      const later = year > max.y || (year === max.y && i + 1 > max.m);
      b.disabled = later;
      if (year === cur.y && i + 1 === cur.m) { b.classList.add('is-on'); b.setAttribute('aria-current', 'true'); }
      if (year === max.y && i + 1 === max.m) b.classList.add('is-now');
      b.addEventListener('click', () => go('month=' + year + '-' + String(i + 1).padStart(2, '0')));
      months.appendChild(b);
    });
  };
  const open = (on) => {
    pop.hidden = !on; btn.setAttribute('aria-expanded', String(on));
    if (on) { year = cur.y; draw(); (months.querySelector('.is-on') || months.querySelector('button:not(:disabled)')).focus(); }
  };
  btn.addEventListener('click', () => open(pop.hidden));
  pop.querySelectorAll('.ts-yr').forEach((b) => b.addEventListener('click', () => { year += +b.dataset.step; draw(); }));
  document.getElementById('tsDate').addEventListener('change', (e) => { if (e.target.value) go('day=' + e.target.value); });
  document.addEventListener('click', (e) => { if (!pop.hidden && !e.target.closest('.ts-pick')) open(false); });
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && !pop.hidden) { open(false); btn.focus(); } });
})();
