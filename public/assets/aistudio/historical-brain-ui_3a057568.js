/* Universal Top-200 Historical Chart Brain (2015–Present) UI Controller — V25.0 */
(() => {
  'use strict';
  const $ = id => document.getElementById(id);
  const esc = s => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
  const fmtPct = (v, d = 1) => (v == null || !Number.isFinite(Number(v)) ? '—' : `${(Number(v) * 100).toFixed(d)}٪`);
  const fmtNum = (v, d = 2) => (v == null || !Number.isFinite(Number(v)) ? '—' : Number(v).toFixed(d));

  let pollTimer = null;

  function renderState(st) {
    if (!st || !$('historicalBrainPanel')) return;

    const badge = $('hbStateBadge');
    if (badge) {
      if (st.training_running) {
        badge.textContent = `در حال آموزش (${st.training_progress || 0}٪)`;
        badge.dataset.state = 'pending';
      } else if (st.trained) {
        badge.textContent = `آموزش‌دیده (${st.symbols_trained || 200} ارز · ${st.history_span?.earliest_year || 2015}–${st.history_span?.latest_year || 2026})`;
        badge.dataset.state = 'online';
      } else {
        badge.textContent = 'آماده آموزش';
        badge.dataset.state = 'pending';
      }
    }

    const span = st.history_span?.earliest_year
      ? `${st.history_span.earliest_year} تا ${st.history_span.latest_year}`
      : '۲۰۱۵ تا الان';

    if ($('hbSymbolsCount')) $('hbSymbolsCount').textContent = `${st.symbols_trained || 0} ارز`;
    if ($('hbCandlesCount')) $('hbCandlesCount').textContent = Number(st.total_candles_processed || 0).toLocaleString('en-US');
    if ($('hbSpanVal')) $('hbSpanVal').textContent = span;
    if ($('hbLongAcc')) $('hbLongAcc').textContent = fmtPct(st.metrics?.long?.oos_accuracy, 1);
    if ($('hbShortAcc')) $('hbShortAcc').textContent = fmtPct(st.metrics?.short?.oos_precision ?? st.metrics?.short?.oos_accuracy, 1);
    if ($('hbShortPf')) $('hbShortPf').textContent = st.metrics?.short?.oos_profit_factor != null ? fmtNum(st.metrics.short.oos_profit_factor, 2) : '—';
    if ($('hbRegimeCount')) $('hbRegimeCount').textContent = `${st.regime_count || Object.keys(st.regime_prototypes || {}).length} رژیم`;
    if ($('hbStatusLine')) $('hbStatusLine').textContent = st.training_stage || '—';

    const trainBtn = $('hbTrainTop200Btn');
    if (trainBtn) {
      trainBtn.disabled = Boolean(st.training_running);
      trainBtn.textContent = st.training_running
        ? `⏳ در حال آموزش ۲۰۰ ارز (${st.training_progress || 0}٪)…`
        : '📚 آموزش / به‌روزرسانی ۲۰۰ ارز برتر (۲۰۱۵ تا الان)';
    }

    // 12 ATR-normalized features table
    const fBody = $('hbFeaturesBody');
    if (fBody) {
      const metas = Array.isArray(st.features_meta) ? st.features_meta : [];
      const wL = st.weights?.long || {};
      const wS = st.weights?.short || {};
      const impL = st.feature_importance?.long || {};
      const impS = st.feature_importance?.short || {};
      fBody.innerHTML = metas.map(f => {
        const wl = wL[f.key];
        const ws = wS[f.key];
        const sl = impL[f.key]?.spread_pp;
        const ss = impS[f.key]?.spread_pp;
        return `<tr>
          <td class="mono">${esc(f.symbol)}</td>
          <td><strong>${esc(f.name_fa)}</strong><div class="note">${esc(f.desc_fa)}</div></td>
          <td class="mono ${wl >= 0 ? 'up' : 'down'}">${wl != null ? (wl >= 0 ? '+' : '') + fmtNum(wl, 3) : '—'}</td>
          <td class="mono">${sl != null ? `${sl >= 0 ? '+' : ''}${fmtNum(sl, 1)}٪` : '—'}</td>
          <td class="mono ${ws >= 0 ? 'up' : 'down'}">${ws != null ? (ws >= 0 ? '+' : '') + fmtNum(ws, 3) : '—'}</td>
          <td class="mono">${ss != null ? `${ss >= 0 ? '+' : ''}${fmtNum(ss, 1)}٪` : '—'}</td>
        </tr>`;
      }).join('');
    }

    // Top Empirical Regime Prototypes table (sorted by sample count)
    const rBody = $('hbRegimesBody');
    if (rBody) {
      const protos = Object.entries(st.regime_prototypes || {})
        .map(([k, v]) => ({ key: k, ...v }))
        .sort((a, b) => (b.samples || 0) - (a.samples || 0))
        .slice(0, 12);
      if (!protos.length) {
        rBody.innerHTML = '<tr><td colspan="5" class="note">پس از آموزش ۲۰۰ ارز، آمار واقعی هر رژیم تاریخی اینجا نمایش داده می‌شود.</td></tr>';
      } else {
        rBody.innerHTML = protos.map(p => {
          const retCls = (p.avg_fwd_ret_pct || 0) >= 0 ? 'up' : 'down';
          return `<tr>
            <td><strong>${esc(p.regime_label_fa || p.key)}</strong></td>
            <td class="mono">${Number(p.samples || 0).toLocaleString('en-US')}</td>
            <td class="mono up">${fmtPct(p.long_hit_rate, 1)}</td>
            <td class="mono down">${fmtPct(p.short_hit_rate, 1)}</td>
            <td class="mono ${retCls}">${p.avg_fwd_ret_pct >= 0 ? '+' : ''}${fmtNum(p.avg_fwd_ret_pct, 2)}٪</td>
          </tr>`;
        }).join('');
      }
    }

    const customEl = $('hbCustomDatasets');
    if (customEl) {
      const list = Array.isArray(st.custom_datasets) ? st.custom_datasets : [];
      customEl.textContent = list.length
        ? 'فایل‌های تاریخچه اضافه‌شده: ' + list.slice(0, 5).map(x => `${x.filename} (${x.symbol} · ${x.candles} کندل)`).join(' | ')
        : 'فایل مدل فعال: models/historical/top200_2015_present.model.json · می‌توانید تاریخچه CSV یا JSON جدید نیز به آن اضافه کنید.';
    }
  }

  async function fetchState() {
    if (window.ModulePower && !window.ModulePower.isEnabled('trainingTools')) return;
    try {
      const r = await fetch('/api/historical-brain/state');
      if (!r.ok) return;
      renderState(await r.json());
    } catch (_) {}
  }

  async function startTop200Train() {
    const btn = $('hbTrainTop200Btn');
    const line = $('hbStatusLine');
    if (btn) { btn.disabled = true; btn.textContent = '⏳ در حال دریافت تاریخچه ۲۰۰ ارز (۲۰۱۵ تا الان)…'; }
    if (line) line.textContent = 'در حال دریافت کندل‌های واقعی ۲۰۰ ارز برتر از ۲۰۱۵ تا امروز و آموزش Walk-Forward…';
    if (!pollTimer) pollTimer = setInterval(fetchState, 2000);
    try {
      const r = await fetch('/api/historical-brain/train', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sinceYear: 2015, maxSymbols: 200, interval: '1d' }),
      });
      const d = await r.json();
      if (!r.ok) throw new Error(d.error || 'خطا در آموزش');
      if (d.state) renderState(d.state);
    } catch (e) {
      if (line) line.textContent = `خطا: ${e.message || e}`;
    } finally {
      if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
      fetchState();
    }
  }

  async function uploadCustomHistory() {
    const fileInp = $('hbHistoryFile');
    const symInp = $('hbHistorySymbol');
    const btn = $('hbHistoryUploadBtn');
    const line = $('hbStatusLine');
    const file = fileInp?.files?.[0];
    if (!file) {
      if (line) line.textContent = 'ابتدا یک فایل CSV یا JSON از تاریخچه کندل‌ها انتخاب کن.';
      return;
    }
    if (btn) { btn.disabled = true; btn.textContent = '⏳ در حال پردازش…'; }
    try {
      const rawText = await file.text();
      const r = await fetch('/api/historical-brain/import-history', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          rawText,
          filename: file.name,
          symbol: (symInp?.value || 'CUSTOMUSDT').trim().toUpperCase(),
        }),
      });
      const d = await r.json();
      if (!r.ok) throw new Error(d.error || 'خطا در خواندن فایل تاریخچه');
      if (d.state) renderState(d.state);
      if (fileInp) fileInp.value = '';
    } catch (e) {
      if (line) line.textContent = `خطا در فایل تاریخچه: ${e.message || e}`;
    } finally {
      if (btn) { btn.disabled = false; btn.textContent = '📂 افزودن به حافظه تاریخی'; }
    }
  }

  function init() {
    if (!$('historicalBrainPanel')) return;
    $('hbTrainTop200Btn')?.addEventListener('click', startTop200Train);
    $('hbHistoryUploadBtn')?.addEventListener('click', uploadCustomHistory);
    fetchState();
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
