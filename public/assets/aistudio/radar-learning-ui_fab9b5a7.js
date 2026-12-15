/**
 * Dedicated UI module for Storm Radar Early-Move Learning Engine.
 * Displays:
 *  - Explicit scoring & regularized Walk-Forward gradient-update formulas
 *  - 8 early-ignition feature weights (Pump & Dump) + OOS Lift (pp)
 *  - Out-of-Sample validation metrics (Precision, Avg Net Return, PF, Brier Score)
 *  - One-click live historical training + custom CSV/JSON downloaded history uploader
 */
(() => {
  'use strict';
  const $ = id => document.getElementById(id);
  const fa = (n, d = 1) => Number(n).toLocaleString('fa-IR', { maximumFractionDigits: d });
  const finite = v => v !== null && v !== undefined && v !== '' && Number.isFinite(Number(v));

  function setStatus(text, stateClass = '') {
    const badge = $('radarLearnStateBadge');
    if (badge) {
      badge.textContent = text;
      badge.dataset.state = stateClass;
    }
    const line = $('radarLearnStatusLine');
    if (line) line.textContent = text;
  }

  function renderState(st) {
    if (!st || typeof st !== 'object') return;
    const trained = Boolean(st.trained);
    const runs = (st.training_history || []).length + (st.custom_datasets_trained || []).length;
    const span = st.history_span?.earliest_year ? ` · تاریخچه ${st.history_span.earliest_year} تا ${st.history_span.latest_year} (${fa(st.total_symbols_trained || 0, 0)} ارز)` : '';
    setStatus(
      st.training_running
        ? (st.training_stage || 'در حال آموزش رادار…')
        : trained
          ? `کالیبره با OOS${span} · ${fa(st.total_candles_processed || 0, 0)} کندل واقعی`
          : 'آماده آموزش (وزن‌های پایه فعال)',
      trained ? 'trained' : 'ready'
    );

    const eq1 = $('radarFormulaScoreEq');
    const eq2 = $('radarFormulaUpdateEq');
    const lbl = $('radarFormulaLabelRule');
    if (eq1 && st.formula?.scoring_equation) eq1.textContent = st.formula.scoring_equation;
    if (eq2 && st.formula?.update_equation) eq2.textContent = st.formula.update_equation;
    if (lbl && st.formula?.labeling_rule_fa) lbl.textContent = st.formula.labeling_rule_fa;

    const pm = st.metrics?.pump || {};
    const dm = st.metrics?.dump || {};
    const set = (id, val) => { const el = $(id); if (el) el.textContent = val; };

    set('rlPumpPrec', finite(pm.oos_precision) ? `${fa(pm.oos_precision * 100, 1)}٪` : '—');
    set('rlPumpRet', finite(pm.oos_avg_net_return_pct) ? `${pm.oos_avg_net_return_pct > 0 ? '+' : ''}${fa(pm.oos_avg_net_return_pct, 2)}٪` : '—');
    set('rlPumpPf', finite(pm.oos_profit_factor) ? fa(pm.oos_profit_factor, 2) : '—');
    set('rlDumpPrec', finite(dm.oos_precision) ? `${fa(dm.oos_precision * 100, 1)}٪` : '—');
    set('rlDumpRet', finite(dm.oos_avg_net_return_pct) ? `${dm.oos_avg_net_return_pct > 0 ? '+' : ''}${fa(dm.oos_avg_net_return_pct, 2)}٪` : '—');
    set('rlCandlesTotal', fa(st.total_candles_processed || 0, 0));
    set('rlBrierScore', finite(pm.brier_score) ? fa(pm.brier_score, 3) : '—');

    // Direction-keyed PUMP vs DUMP live ledger summary
    const ds = st.direction_stats || {};
    const fmtDir = (d, label) => {
      if (!d) return `هنوز معرفی ${label} ثبت نشده است.`;
      const wr = d.win_rate_pct != null ? `${fa(d.win_rate_pct, 1)}٪ (${d.wins} برد / ${d.losses} باخت)` : 'در انتظار بلوغ';
      const avg = d.avg_return_pct != null ? `${d.avg_return_pct >= 0 ? '+' : ''}${fa(d.avg_return_pct, 2)}٪` : '—';
      return `کل معرفی‌ها: ${fa(d.total || 0, 0)} · باز: ${fa(d.open || 0, 0)} · نهایی: ${fa(d.resolved || 0, 0)} · نرخ موفقیت: ${wr} · میانگین بازده هم‌جهت: ${avg} · آپدیت روزانه: ${fa(d.daily_updates || 0, 0)}`;
    };
    set('rlDirPumpStats', fmtDir(ds.PUMP, 'پامپ'));
    set('rlDirDumpStats', fmtDir(ds.DUMP, 'دامپ'));

    const tbody = $('radarFeatureWeightsBody');
    if (tbody && Array.isArray(st.formula?.features)) {
      tbody.replaceChildren();
      st.formula.features.forEach((feat, idx) => {
        const pw = st.weights?.pump?.[feat.key];
        const dw = st.weights?.dump?.[feat.key];
        const pl = st.feature_lift?.pump?.[feat.key]?.lift_pp;
        const dl = st.feature_lift?.dump?.[feat.key]?.lift_pp;
        const tr = document.createElement('tr');
        const cells = [
          feat.symbol || `x${idx + 1}`,
          feat.name_fa || feat.label_fa || feat.key,
          finite(pw) ? Number(pw).toFixed(3) : '—',
          finite(pl) ? `${pl > 0 ? '+' : ''}${fa(pl, 1)} pp` : '—',
          finite(dw) ? Number(dw).toFixed(3) : '—',
          finite(dl) ? `${dl > 0 ? '+' : ''}${fa(dl, 1)} pp` : '—',
        ];
        cells.forEach((txt, cIdx) => {
          const td = document.createElement('td');
          td.textContent = txt;
          if (cIdx === 0) td.className = 'rf-var';
          if ((cIdx === 3 && finite(pl)) || (cIdx === 5 && finite(dl))) {
            const v = cIdx === 3 ? pl : dl;
            td.className = v > 0 ? 'up' : v < 0 ? 'down' : '';
          }
          if (feat.key === 'exhaustion_penalty' && (cIdx === 2 || cIdx === 4)) {
            td.className = 'down';
          }
          tr.appendChild(td);
        });
        tbody.appendChild(tr);
      });
    }

    const histEl = $('radarCustomHistoryList');
    if (histEl) {
      const uploads = st.custom_datasets_trained || [];
      const liveRuns = st.training_history || [];
      const items = [
        ...uploads.slice(0, 4).map(u => `📂 ${u.filename} (${u.symbol} · ${u.timeframe}) · ${fa(u.candles, 0)} کندل · دقت پامپ OOS: ${finite(u.pump_oos_precision) ? fa(u.pump_oos_precision * 100, 1) + '٪' : '—'}`),
        ...liveRuns.slice(0, 4).map(r => `📚 ${r.source || 'تاریخچه'} (${r.timeframe}) · ${fa(r.symbols, 0)} نماد / ${fa(r.candles, 0)} کندل · دقت پامپ: ${finite(r.pump_oos_precision) ? fa(r.pump_oos_precision * 100, 1) + '٪' : '—'} · دامپ: ${finite(r.dump_oos_precision) ? fa(r.dump_oos_precision * 100, 1) + '٪' : '—'}`),
      ];
      histEl.textContent = items.length ? items.join('  |  ') : 'هنوز دوره آموزشی اجرا نشده است. روی «آموزش ۱۰۰ ارز برتر (۲۰۱۵ تا الان)» بزن یا فایل تاریخچه CSV/JSON آپلود کن.';
    }
  }

  async function refreshRadarLearningState() {
    try {
      const res = await fetch('/api/radar-learning/state');
      if (!res.ok) return;
      const data = await res.json();
      renderState(data);
    } catch (_) {}
  }

  async function triggerLiveRadarTrain() {
    const btn = $('radarTrainLiveBtn');
    const tf = $('radarTrainTf')?.value || '1h';
    if (btn) btn.disabled = true;
    setStatus('در حال دریافت کندل‌های واقعی و آموزش Walk-Forward رادار…', 'running');
    try {
      const res = await fetch('/api/radar-learning/train', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ timeframe: tf, limit: 450 }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
      renderState(data.state);
      // Force Radar refresh so newly learned weights immediately rescore live market!
      const scoutRes = await fetch('/api/scout/refresh', { method: 'POST' });
      const scoutData = await scoutRes.json();
      if (scoutData?.state) {
        document.dispatchEvent(new CustomEvent('tekar:scout-state', { detail: scoutData.state }));
      }
    } catch (err) {
      setStatus(`خطا در آموزش رادار: ${err.message}`, 'error');
    } finally {
      if (btn) btn.disabled = false;
    }
  }

  async function handleCustomHistoryUpload() {
    const fileInput = $('radarHistoryFile');
    const btn = $('radarHistoryUploadBtn');
    const symbol = ($('radarHistorySymbol')?.value || 'CUSTOMUSDT').trim().toUpperCase();
    const timeframe = $('radarHistoryTf')?.value || '1h';
    const file = fileInput?.files?.[0];
    if (!file) {
      setStatus('ابتدا یک فایل تاریخچه CSV یا JSON انتخاب کن.', 'error');
      return;
    }
    if (btn) btn.disabled = true;
    setStatus(`در حال خواندن و آموزش رادار روی فایل ${file.name}…`, 'running');
    try {
      const rawText = await file.text();
      const res = await fetch('/api/radar-learning/import-history', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ rawText, filename: file.name, symbol, timeframe }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
      renderState(data.state);
      setStatus(`✓ آموزش با ${file.name} (${fa(data.candles_parsed, 0)} کندل) تکمیل و در رادار اعمال شد.`, 'trained');
      // Refresh Radar with new weights
      const scoutRes = await fetch('/api/scout/refresh', { method: 'POST' });
      const scoutData = await scoutRes.json();
      if (scoutData?.state) {
        document.dispatchEvent(new CustomEvent('tekar:scout-state', { detail: scoutData.state }));
      }
    } catch (err) {
      setStatus(`خطا در پردازش فایل تاریخچه: ${err.message}`, 'error');
    } finally {
      if (btn) btn.disabled = false;
    }
  }

  async function triggerTop100HistoricalTrain() {
    const btn = $('radarTrainTop100Btn');
    if (btn) btn.disabled = true;
    setStatus('در حال دریافت تاریخچه ۲۰۱۵ تا الان برای ۱۰۰ ارز برتر و آموزش Walk-Forward… (حدود ۳۰ ثانیه)', 'running');
    try {
      const res = await fetch('/api/radar-learning/train-top100', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sinceYear: 2015, maxSymbols: 100, interval: '1d' }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
      renderState(data.state);
      setStatus(`✓ آموزش تاریخچه ${data.earliest_year}–${data.latest_year} روی ${fa(data.symbols_trained, 0)} ارز (${fa(data.total_candles, 0)} کندل) تکمیل شد.`, 'trained');
    } catch (err) {
      setStatus(`خطا در آموزش تاریخی ۱۰۰ ارز: ${err.message}`, 'error');
    } finally {
      if (btn) btn.disabled = false;
    }
  }

  async function triggerDailySelfLearning() {
    const btn = $('radarDailyLearnBtn');
    if (btn) btn.disabled = true;
    setStatus('در حال بررسی قیمت زنده و یادگیری روزانه مجزا برای معرفی‌های پامپ و دامپ…', 'running');
    try {
      const res = await fetch('/api/radar-learning/daily-learn', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ minAgeHours: 0.25, sealAgeHours: 24 }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
      await refreshRadarLearningState();
      setStatus(`✓ یادگیری روزانه انجام شد: ${fa(data.checked_open_episodes || 0, 0)} اپیزود بررسی · ${fa(data.newly_resolved || 0, 0)} نهایی · آپدیت وزن پامپ: ${fa(data.pump_weight_updates || 0, 0)} / دامپ: ${fa(data.dump_weight_updates || 0, 0)}`, 'trained');
    } catch (err) {
      setStatus(`خطا در یادگیری روزانه: ${err.message}`, 'error');
    } finally {
      if (btn) btn.disabled = false;
    }
  }

  function init() {
    const top100Btn = $('radarTrainTop100Btn');
    if (top100Btn) top100Btn.addEventListener('click', triggerTop100HistoricalTrain);
    const dailyBtn = $('radarDailyLearnBtn');
    if (dailyBtn) dailyBtn.addEventListener('click', triggerDailySelfLearning);
    const trainBtn = $('radarTrainLiveBtn');
    if (trainBtn) trainBtn.addEventListener('click', triggerLiveRadarTrain);
    const uploadBtn = $('radarHistoryUploadBtn');
    if (uploadBtn) uploadBtn.addEventListener('click', handleCustomHistoryUpload);
    const exportBtn = $('radarExportWeightsBtn');
    if (exportBtn) {
      exportBtn.addEventListener('click', () => {
        const a = document.createElement('a');
        a.href = '/api/radar-learning/export';
        a.download = 'radar-early-move-weights.json';
        document.body.appendChild(a);
        a.click();
        a.remove();
      });
    }
    refreshRadarLearningState();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
