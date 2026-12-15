// "Saved by mistake?": reopens the last timed entry and puts the timer back as if it had never been saved.
    (function () {
      const btn = document.getElementById('continueEntryBtn');
      // On the entry page a timer kept in this browser wins: nothing to reopen then.
      const bar = btn && btn.closest('.emp-continue');
      if (bar && bar.dataset.hideIfTracking !== undefined && (localStorage.getItem('waveTrackingState') || localStorage.getItem('waveStoppedEntry'))) { bar.remove(); return; }
      if (!btn) return;
      const role = document.getElementById('waveRole') || { dataset: {} };
      const at = (date, hm) => { const [h, m] = hm.split(':').map(Number); const d = new Date(date + 'T00:00:00'); d.setHours(h, m, 0, 0); return d.getTime(); };
      const go = async () => {
        btn.disabled = true;
        try {
          const r = await fetch('/employee/continue-entry/' + btn.dataset.id, { method: 'POST', headers: { [role.dataset.csrfHeader || 'X-CSRF-TOKEN']: role.dataset.csrf || '' } });
          const e = await r.json().catch(() => ({}));
          if (!r.ok) throw new Error(e.message || 'The entry could not be reopened. Try again.');
          const startMs = at(e.date, e.start);
          let endMs = at(e.date, e.end); if (endMs <= startMs) endMs += 864e5;
          const breaks = (e.breaks || '').split(',').map((x) => x.trim()).filter(Boolean).map((x) => {
            const [f, t] = x.split('-').map((v) => v.slice(0, 5));
            let fromMs = at(e.date, f), toMs = at(e.date, t);
            if (fromMs < startMs) fromMs += 864e5; if (toMs < fromMs) toMs += 864e5;
            return { fromMs, toMs, ms: toMs - fromMs };
          });
          // breaks taken with the pause button were saved only as a total
          const listed = breaks.reduce((s, b) => s + b.ms, 0), rest = (endMs - startMs) - e.minutes * 6e4 - listed;
          if (rest >= 6e4) breaks.push({ ms: rest, label: 'Break' });
          const now = Date.now();
          if (now > endMs) breaks.push({ fromMs: endMs, toMs: now, ms: now - endMs });
          ['waveStoppedEntry', 'waveStopBreaks', 'waveManualDraft'].forEach((k) => localStorage.removeItem(k));
          localStorage.setItem('waveTrackingState', JSON.stringify({ startMs, paused: false, lunch: false, pauseStartMs: null,
            totalPausedMs: 0, lastSeenMs: now, nextNudgeMs: null, breaks }));
          localStorage.setItem('waveTrackingStart', JSON.stringify({ startMs }));
          localStorage.setItem('waveEntrySelections', JSON.stringify({ assignedProject: String(e.projectId || ''),
            assignedTask: String(e.taskId || ''), assignedSubtask: String(e.subtaskId || ''), units: String(e.units || '') }));
          window.location.href = '/employee/fill-productivity';
        } catch (err) {
          btn.disabled = false;   // the page-wide fetch handler has already shown the message
        }
      };
      btn.addEventListener('click', () => {
        if (window.WaveAsk) window.WaveAsk('Resume this entry?', 'The saved entry is taken out of your logs and the timer runs again. Press End day and save when you finish.', 'Resume', false, '', go);
        else go();
      });
    })();
