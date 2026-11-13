'use strict';
/* Statemint web page: upload a PDF, show the extracted statement. No build step, no dependencies. */
(() => {
  const $ = s => document.querySelector(s);
  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const MAX_MB = 10;
  const views = { upload: $('#upload-view'), busy: $('#busy-view'), result: $('#result-view') };
  const show = name => Object.entries(views).forEach(([k, el]) => el.classList.toggle('hidden', k !== name));
  let file = null, result = null;

  /* ---------------------------------------------------------------- formatting */
  const fmtMoney = (v, cur) => {
    if (v == null) return '—';
    const code = /^[A-Z]{3}$/.test(cur || '') ? cur : null;
    try {
      return new Intl.NumberFormat(code === 'INR' || !code ? 'en-IN' : 'en-US', code ? { style: 'currency', currency: code, minimumFractionDigits: 2, maximumFractionDigits: 2 } : { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(Number(v));
    } catch { return Number(v).toFixed(2); }
  };
  const fmtDate = iso => (iso ? new Date(`${iso}T00:00:00`).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '—');
  const size = b => (b < 1024 * 1024 ? `${Math.max(1, Math.round(b / 1024))} KB` : `${(b / 1024 / 1024).toFixed(1)} MB`);
  function toast(msg) {
    const t = Object.assign(document.createElement('div'), { className: 'toast', textContent: msg, role: 'status' });
    document.body.append(t); setTimeout(() => t.remove(), 2500);
  }

  /* ---------------------------------------------------------------- meta */
  fetch('api/v1/meta').then(r => r.json()).then(m => {
    const e = $('#engine');
    if (m.ai.enabled) { e.textContent = `AI: ${m.ai.model}`; e.classList.add('ai'); $('#ai-note').textContent = 'The statement text is sent to the configured AI service for reading.'; }
    else { e.textContent = 'Built-in reader'; $('#ai-note').textContent = 'Everything runs on this server; no AI service is used.'; }
  }).catch(() => { $('#engine').textContent = 'offline?'; });

  /* ---------------------------------------------------------------- picking a file */
  const drop = $('#drop'), input = $('#file');
  function setError(msg) { const el = $('#upload-error'); el.textContent = msg || ''; el.classList.toggle('hidden', !msg); }
  function choose(f) {
    setError('');
    $('#pw-field').classList.add('hidden'); $('#password').value = '';
    if (!f) return;
    if (!/\.pdf$/i.test(f.name)) { file = null; $('#go').disabled = true; resetDrop(); return setError(`“${f.name}” isn’t a PDF. Choose a .pdf file.`); }
    if (f.size > MAX_MB * 1024 * 1024) { file = null; $('#go').disabled = true; resetDrop(); return setError(`That file is ${size(f.size)}; the limit is ${MAX_MB} MB.`); }
    if (f.size === 0) { file = null; $('#go').disabled = true; resetDrop(); return setError('That file is empty.'); }
    file = f;
    drop.classList.add('has-file');
    $('#drop-main').innerHTML = `<b>${esc(f.name)}</b>`;
    $('#drop-sub').textContent = `${size(f.size)} · click to choose a different file`;
    $('#go').disabled = false;
    $('#go').focus();
  }
  function resetDrop() {
    drop.classList.remove('has-file');
    $('#drop-main').innerHTML = '<b>Choose a PDF</b> or drop it here';
    $('#drop-sub').textContent = `PDF only, up to ${MAX_MB} MB`;
  }
  input.addEventListener('change', () => choose(input.files[0]));
  ['dragenter', 'dragover'].forEach(ev => drop.addEventListener(ev, e => { e.preventDefault(); drop.classList.add('over'); }));
  ['dragleave', 'drop'].forEach(ev => drop.addEventListener(ev, e => { e.preventDefault(); drop.classList.remove('over'); }));
  drop.addEventListener('drop', e => { if (e.dataTransfer.files.length) choose(e.dataTransfer.files[0]); });

  /* ---------------------------------------------------------------- upload */
  async function send() {
    if (!file) return;
    const fd = new FormData();
    fd.append('file', file, file.name);
    const pw = $('#password').value;
    if (pw) fd.append('password', pw);
    $('#busy-name').textContent = `Reading ${file.name}…`;
    show('busy');
    let res, body;
    try {
      res = await fetch('api/v1/statements/parse', { method: 'POST', body: fd });
      body = await res.json().catch(() => null);
    } catch {
      show('upload'); return setError('Couldn’t reach the server. Check your connection and try again.');
    }
    if (!res.ok) {
      show('upload');
      const code = body?.error;
      if (code === 'password_required' || code === 'wrong_password') {
        $('#pw-field').classList.remove('hidden');
        $('#pw-hint').textContent = body.message;
        $('#password').select(); $('#password').focus();
        return setError('');
      }
      return setError(body?.message || `The server answered ${res.status}.`);
    }
    result = body;
    render(body);
    show('result');
    window.scrollTo({ top: 0 });
  }
  $('#upload').addEventListener('submit', e => { e.preventDefault(); send(); });
  $('#try-sample').addEventListener('click', async () => {
    try {
      const r = await fetch('api/v1/statements/sample.pdf');
      const blob = await r.blob();
      choose(new File([blob], 'sample-statement.pdf', { type: 'application/pdf' }));
      send();
    } catch { setError('Couldn’t load the sample.'); }
  });

  /* ---------------------------------------------------------------- result */
  const REC = {
    balanced: ['Numbers add up', 'Opening balance + money in − money out equals the closing balance, and every running balance checks out.'],
    mismatch: ['Doesn’t add up', ''],
    not_enough_data: ['Can’t check', 'The opening balance, closing balance or transactions are missing, so the totals can’t be verified.'],
  };
  function render(r) {
    const f = r.fields, cur = f.currency, rec = r.reconciliation;
    const net = f.openingBalance != null && f.closingBalance != null ? f.closingBalance - f.openingBalance : null;
    const ins = r.transactions.filter(t => t.credit != null).length, outs = r.transactions.length - ins;
    const fact = (label, v) => `<div><dt>${label}</dt><dd class="${v ? '' : 'none'}">${v ? esc(v) : 'not found'}</dd></div>`;
    const recText = rec.status === 'mismatch'
      ? `Expected a closing balance of ${fmtMoney(rec.expectedClosing, cur)} from the transactions, but the statement says ${fmtMoney(f.closingBalance, cur)} (off by ${fmtMoney(rec.difference, cur)}).${rec.rowsOff ? ` ${rec.rowsOff} running balance${rec.rowsOff === 1 ? '' : 's'} didn’t follow on.` : ''}`
      : REC[rec.status][1];
    views.result.innerHTML = `
      <div class="res-head">
        <div><h1>${esc(f.name || 'Statement')}</h1>
          <div class="meta">${esc(r.fileName)} · ${r.pages} page${r.pages === 1 ? '' : 's'}${r.encrypted ? ' · was password-protected' : ''} · read in ${r.processingMs} ms · <span class="badge ${r.extractedBy}">${r.extractedBy === 'ai' ? `AI (${esc(r.model)})` : 'built-in reader'}</span></div></div>
        <div class="res-actions"><button class="btn sm" data-act="json">Download JSON</button><button class="btn sm" data-act="csv">Download CSV</button><button class="btn sm" data-act="copy">Copy JSON</button><button class="btn sm primary" data-act="again">Read another</button></div>
      </div>
      <div class="grid">
        <section class="panel"><dl class="facts">
          ${fact('Account holder', f.name)}${fact('Bank', f.bankName)}${fact('Account number', f.accountNumber)}
          ${fact('Email', f.email)}${fact('Statement period', f.periodFrom || f.periodTo ? `${fmtDate(f.periodFrom)} – ${fmtDate(f.periodTo)}` : null)}${fact('Currency', f.currency)}
        </dl></section>
        <section class="money">
          <div class="panel stat"><div class="label">Opening balance</div><div class="value">${fmtMoney(f.openingBalance, cur)}</div></div>
          <div class="panel stat"><div class="label">Closing balance</div><div class="value">${fmtMoney(f.closingBalance, cur)}</div>${net != null ? `<div class="sub ${net < 0 ? 'out' : 'in'}">${net < 0 ? '−' : '+'}${fmtMoney(Math.abs(net), cur)} over the period</div>` : ''}</div>
          <div class="panel stat"><div class="label">Money in</div><div class="value in">${fmtMoney(rec.totalCredits, cur)}</div><div class="sub">${ins} credit${ins === 1 ? '' : 's'}</div></div>
          <div class="panel stat"><div class="label">Money out</div><div class="value out">${fmtMoney(rec.totalDebits, cur)}</div><div class="sub">${outs} debit${outs === 1 ? '' : 's'}</div></div>
        </section>
        <section class="panel check"><span class="badge ${rec.status}">${REC[rec.status][0]}</span><div class="small">${esc(recText)}</div></section>
        ${r.warnings.length ? `<section class="panel"><h2>Worth checking</h2><ul class="warns">${r.warnings.map(w => `<li>${esc(w)}</li>`).join('')}</ul></section>` : ''}
        <section class="panel"><h2>Transactions <span class="muted small">(${r.transactions.length})</span></h2>
          ${r.transactions.length ? `<div class="toolbar"><div class="seg" role="group" aria-label="Show"><button class="on" data-dir="all">All</button><button data-dir="in">Money in</button><button data-dir="out">Money out</button></div>
            <input type="search" placeholder="Search descriptions" aria-label="Search transactions" id="tq"></div><div class="table-wrap" id="txns"></div>` : '<p class="muted">No transaction rows were recognised.</p>'}
        </section>
      </div>
      <details><summary>Text found in the PDF</summary><pre>${esc(r.textPreview)}</pre></details>
      ${r.llmOutput ? `<details><summary>AI output</summary><pre>${esc(r.llmOutput)}</pre></details>` : ''}`;

    const st = { dir: 'all', q: '' };
    const drawTable = () => {
      const q = st.q.trim().toLowerCase();
      const rows = r.transactions.filter(t => (st.dir === 'all' || (st.dir === 'in') === (t.credit != null)) && (!q || t.description.toLowerCase().includes(q)));
      const sum = k => rows.reduce((a, t) => a + (t[k] || 0), 0);
      $('#txns').innerHTML = rows.length ? `<table><thead><tr><th>Date</th><th>Description</th><th class="num">Money out</th><th class="num">Money in</th><th class="num hide-sm">Balance</th></tr></thead><tbody>
        ${rows.map(t => `<tr><td style="white-space:nowrap">${fmtDate(t.date)}</td><td class="desc">${esc(t.description)}</td><td class="num out">${t.debit != null ? fmtMoney(t.debit, cur) : ''}</td><td class="num in">${t.credit != null ? fmtMoney(t.credit, cur) : ''}</td><td class="num hide-sm">${t.balance != null ? fmtMoney(t.balance, cur) : ''}</td></tr>`).join('')}
        </tbody><tfoot><tr><td colspan="2">${rows.length} row${rows.length === 1 ? '' : 's'}</td><td class="num">${fmtMoney(sum('debit'), cur)}</td><td class="num">${fmtMoney(sum('credit'), cur)}</td><td class="hide-sm"></td></tr></tfoot></table>`
        : '<p class="muted">No transactions match.</p>';
    };
    if (r.transactions.length) {
      drawTable();
      views.result.querySelectorAll('[data-dir]').forEach(b => b.onclick = () => {
        st.dir = b.dataset.dir;
        views.result.querySelectorAll('[data-dir]').forEach(x => x.classList.toggle('on', x === b));
        drawTable();
      });
      $('#tq').oninput = e => { st.q = e.target.value; drawTable(); };
    }
    views.result.querySelector('[data-act=again]').onclick = () => { file = null; input.value = ''; resetDrop(); $('#go').disabled = true; setError(''); $('#pw-field').classList.add('hidden'); show('upload'); };
    views.result.querySelector('[data-act=json]').onclick = () => download(`${base(r.fileName)}.json`, JSON.stringify(exportable(r), null, 2), 'application/json');
    views.result.querySelector('[data-act=csv]').onclick = () => download(`${base(r.fileName)}-transactions.csv`, csv(r), 'text/csv');
    views.result.querySelector('[data-act=copy]').onclick = async () => {
      try { await navigator.clipboard.writeText(JSON.stringify(exportable(r), null, 2)); toast('JSON copied'); } catch { toast('Couldn’t copy; use Download JSON'); }
    };
  }
  const base = n => n.replace(/\.pdf$/i, '');
  const exportable = r => { const { textPreview, ...rest } = r; return rest; };
  function csv(r) {
    const cell = v => {
      let s = v == null ? '' : String(v);
      if (/^[=+\-@\t\r]/.test(s)) s = `'${s}`;
      return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
    };
    const lines = [['Date', 'Description', 'Debit', 'Credit', 'Balance'].join(',')];
    for (const t of r.transactions) lines.push([t.date, cell(t.description), t.debit ?? '', t.credit ?? '', t.balance ?? ''].join(','));
    return '﻿' + lines.join('\r\n') + '\r\n';
  }
  function download(name, text, type) {
    const url = URL.createObjectURL(new Blob([text], { type }));
    const a = Object.assign(document.createElement('a'), { href: url, download: name });
    document.body.append(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
})();
