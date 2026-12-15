/* V23.0.335 — Opportunity Center with Early-Move Ignition, 12-Engine TechnicalBrain, and Full 64-Lesson Genesis verdicts on EVERY row. */
(() => {
  'use strict';
  const $ = id => document.getElementById(id);
  const fa = (n, digits = 1) => Number(n).toLocaleString('fa-IR', { maximumFractionDigits: digits });
  const safe = v => (v === null || v === undefined || v === '' ? '—' : String(v));
  const finite = v => v !== null && v !== undefined && v !== '' && Number.isFinite(Number(v));
  const attr = v => String(v ?? '').replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

  function precisePrice(value) {
    if (!finite(value) || Number(value) <= 0) return 'قیمت ناموجود';
    return Number(value).toLocaleString('en-US', { maximumSignificantDigits: 8, maximumFractionDigits: 12 });
  }

  function engineResult(item, kind) {
    return kind === 'genesis'
      ? (item.genesis_validation || item.genesis_result || {})
      : (item.technical_brain || item.technical_brain_result || {});
  }

  const genesisCache = new Map();
  let lastState = null;
  let genesisHydrationRunning = false;

  async function hydrateMissingGenesis(rows) {
    if (genesisHydrationRunning) return;
    const missing = rows.filter(item => {
      const g = engineResult(item, 'genesis');
      return !finite(g.genesis_score ?? g.score);
    });
    if (!missing.length) return;
    genesisHydrationRunning = true;
    try {
      for (const item of missing.slice(0, 8)) {
        const symbol = String(item.symbol || item.base || '').toUpperCase();
        if (!symbol) continue;
        const cached = genesisCache.get(symbol);
        if (cached && Date.now() - cached.at < 60000) {
          item.genesis_result = cached.data;
          continue;
        }
        try {
          const q = new URLSearchParams({ symbol: symbol.endsWith('USDT') ? symbol : `${symbol}USDT`, timeframe: '1h', source: 'auto' });
          const response = await fetch(`/api/genesis/evaluate?${q.toString()}`);
          const data = await response.json();
          if (!response.ok) throw new Error(data.error || `HTTP ${response.status}`);
          genesisCache.set(symbol, { at: Date.now(), data });
          item.genesis_result = data;
        } catch (error) {
          const data = { status: 'unavailable', genesis_score: null, verdict: 'UNKNOWN', opinion_fa: String(error.message || error) };
          genesisCache.set(symbol, { at: Date.now(), data });
          item.genesis_result = data;
        }
        if (lastState) render(lastState);
      }
    } finally {
      genesisHydrationRunning = false;
    }
  }

  function engineMarkup(item, kind) {
    const result = engineResult(item, kind);
    const raw = result.score ?? result.genesis_score ?? result.technical_score;
    const hasScore = finite(raw);
    const score = hasScore ? Number(raw) : null;
    const direction = String(result.direction || result.bias || '').toLowerCase();
    const verdict = String(result.verdict || '').toUpperCase();
    const isLong = ['long', 'up', 'bullish', 'rise'].includes(direction) || verdict === 'LONG' || verdict === 'STRONG_LONG';
    const isShort = ['short', 'down', 'bearish', 'fall'].includes(direction) || verdict === 'SHORT' || verdict === 'STRONG_SHORT';
    const isStrong = verdict === 'STRONG_LONG' || verdict === 'STRONG_SHORT';

    const mark = kind === 'genesis'
      ? (result.verdict_fa || (isLong ? (isStrong ? '✓ لانگ قوی' : '✓ لانگ') : isShort ? (isStrong ? '✓ شورت قوی' : '✓ شورت') : 'خنثی'))
      : (isLong ? '✓ لانگ' : isShort ? '✓ شورت' : 'خنثی');

    const cls = isLong ? 'engine-long' : isShort ? 'engine-short' : 'engine-pending';
    const scale = score !== null && score <= 10 ? '/۱۰' : '/۱۰۰';
    const scoreText = score === null ? 'امتیاز —' : `${fa(score, 2)}${scale}`;

    if (kind === 'genesis') {
      const evalCnt = result.evaluated_lessons ?? ((result.lesson_coverage?.available || 0) + (result.lesson_coverage?.partial || 0));
      const conf = finite(result.confidence_pct) ? ` · اطمینان ${fa(result.confidence_pct, 0)}٪` : '';
      const opinion = result.opinion_fa || result.reason || '';
      const shortOpinion = opinion.length > 74 ? `${opinion.slice(0, 74)}…` : opinion;
      const meta = `${mark}${evalCnt ? ` (${fa(evalCnt, 0)}/۶۴ درس)` : ''}${conf}`;
      return `<div class="op-engine ${cls}" title="${attr(opinion || meta)}"><b>${scoreText}</b><span>${attr(meta)}</span>${shortOpinion ? `<small class="op-genesis-opinion">${attr(shortOpinion)}</small>` : ''}</div>`;
    }

    const engines = Array.isArray(result.valid_engines) ? ` · ${fa(result.valid_engines.length, 0)} موتور` : '';
    const grade = result.setup_grade && result.setup_grade !== '—' ? ` · گرید ${result.setup_grade}` : '';
    const source = result.source_provider || result.source_label || '';
    const label = `${mark}${grade}${engines}`;
    const title = [source ? `منبع: ${source}` : '', result.summary_fa || result.reason || ''].filter(Boolean).join(' · ');
    return `<div class="op-engine ${cls}"${title ? ` title="${attr(title)}"` : ''}><b>${scoreText}</b><span>${attr(label)}</span></div>`;
  }

  function tradingViewSpotUrl(item) {
    const raw = String(item.symbol || (item.base ? `${item.base}USDT` : 'BTCUSDT')).toUpperCase().replace(/PERP$/i, '').replace(/[^A-Z0-9]/g, '');
    const pair = raw.endsWith('USDT') ? raw : `${raw}USDT`;
    return `https://www.tradingview.com/chart/?symbol=BINANCE:${encodeURIComponent(pair)}`;
  }

  function phaseLabel(item) {
    if (item.ignition_stage_fa) return item.ignition_stage_fa;
    if (item.exhausted) return '⚠️ فرسوده (ورود دیر)';
    if (item.early_ignition) {
      return item.direction === 'down' ? '🦅 اولِ ریزش (دامپ)' : '🦅 اولِ حرکت (پامپ)';
    }
    if (item._tier === 'pre_pump_building') return 'تجمع اولیه صعود';
    if (item._tier === 'pre_pump') return 'پیش از پامپ';
    if (item._tier === 'pre_dump') return 'پیش از دامپ';
    if (item._tier === 'active_dump') return 'دامپ فعال';
    const p = String(item.phase || '').toLowerCase();
    return ({ early: 'شروع حرکت', running: 'حرکت فعال', forming: 'در حال شکل‌گیری', extended: 'کشیده‌شده' })[p] || safe(item.phase);
  }

  function profitStatusLabel(status) {
    return ({
      TOP_CANDIDATE: 'گزینه برتر',
      STRONG_WATCH: 'پیگیری قوی',
      WATCH: 'در حال رصد',
      INSUFFICIENT_EVIDENCE: 'شواهد ناکافی',
      BLOCKED: 'نیازمند بررسی',
    })[status] || 'در حال رصد';
  }

  function render(state) {
    lastState = state;
    const target = $('radarRows');
    if (!target || !state) return;

    const groups = [
      ...(state.pre_pump_building || []).map(x => ({ ...x, _tier: 'pre_pump_building' })),
      ...(state.pre_pump || []).map(x => ({ ...x, _tier: 'pre_pump' })),
      ...(state.pre_dump || []).map(x => ({ ...x, _tier: 'pre_dump' })),
      ...(state.active_dump || []).map(x => ({ ...x, _tier: 'active_dump' })),
      ...(state.early || []).map(x => ({ ...x, _tier: 'early' })),
      ...(state.alerts || []).map(x => ({ ...x, _tier: 'alert' })),
      ...(state.watch || []).map(x => ({ ...x, _tier: 'watch' })),
    ];

    const seen = new Set();
    const rows = groups.filter(x => {
      const symbol = String(x.symbol || x.base || '').toUpperCase();
      if (!symbol || seen.has(symbol)) return false;
      seen.add(symbol);
      return true;
    });

    for (const item of rows) {
      if (!item.genesis_result) {
        const cached = genesisCache.get(String(item.symbol || item.base || '').toUpperCase());
        if (cached) item.genesis_result = cached.data;
      }
    }

    rows.sort((a, b) => {
      const aStart = a.ignition_stage === 'IGNITION_START' ? 2 : (a.early_ignition && !a.exhausted ? 1 : 0);
      const bStart = b.ignition_stage === 'IGNITION_START' ? 2 : (b.early_ignition && !b.exhausted ? 1 : 0);
      if (aStart !== bStart) return bStart - aStart;
      return Number(b.profit_focus_score || b.score || 0) - Number(a.profit_focus_score || a.score || 0);
    });

    document.dispatchEvent(new CustomEvent('tekar:opportunity-radar-rows', { detail: { state, rows } }));

    const earlyCount = rows.filter(r => r.early_ignition && !r.exhausted).length;
    const focus = state.profit_focus || {};
    if ($('radarCount')) $('radarCount').textContent = fa(rows.length, 0);
    if ($('radarNewCount')) $('radarNewCount').textContent = fa(earlyCount, 0);
    if ($('radarTopScore')) $('radarTopScore').textContent = focus.top_overall && finite(focus.top_overall.score) ? fa(focus.top_overall.score, 1) : '—';
    if ($('radarStatus')) {
      $('radarStatus').textContent = state.online === false
        ? 'داده دیده‌بان در دسترس نیست'
        : `${fa(rows.length, 0)} ارز رصدشده · ${fa(earlyCount, 0)} اولِ حرکت 🦅 · کلیک روی اسم ارز = تریدینگ‌ویو اسپات`;
    }

    const brainSummary = state.technical_brain_summary || {};
    const lrSum = state.radar_learning_summary || {};
    if ($('radarDisclaimer')) {
      $('radarDisclaimer').textContent =
        `پروفسور تکنیکال ۱۶موتوره: ${fa(brainSummary.valid_scores || 0, 0)}/${fa(brainSummary.candidates_seen || 0, 0)} معتبر · ` +
        `Storm Genesis 64: ${fa(brainSummary.genesis_evaluated || 0, 0)} ارز ارزیابی‌شده · ` +
        `یادگیری ۱۰ ویژگی رادار: ${lrSum.trained ? `کالیبره روی ${fa(lrSum.total_candles_processed || 0, 0)} کندل` : 'وزن‌های پایه فعال'} · کلیک روی نام ارز، چارت اسپات TradingView را باز می‌کند.`;
    }

    if (!rows.length) {
      target.innerHTML = '<tr><td colspan="9" class="note">هنوز فرصت قابل نمایشی از دیده‌بان دریافت نشده است.</td></tr>';
      return;
    }

    const frag = document.createDocumentFragment();
    rows.slice(0, 20).forEach((item, index) => {
      const tr = document.createElement('tr');
      if (item.early_ignition && !item.exhausted) tr.classList.add('radar-row-early');
      if (item.exhausted) tr.classList.add('radar-row-exhausted');

      const move = finite(item.change_24h) ? Number(item.change_24h) : null;
      const move1h = finite(item.change_1h) ? Number(item.change_1h) : null;
      const price = precisePrice(item.price);

      const priceCell = document.createElement('div');
      priceCell.className = 'op-asset-cell';
      const tvLink = document.createElement('a');
      tvLink.className = 'tv-spot-link';
      tvLink.href = tradingViewSpotUrl(item);
      tvLink.target = '_blank';
      tvLink.rel = 'noopener noreferrer';
      tvLink.title = `باز کردن نمودار اسپات ${safe(item.symbol || item.base)} در TradingView ↗`;
      tvLink.innerHTML = `<strong>${attr(safe(item.base || item.symbol))}</strong><span class="tv-ext-icon" aria-hidden="true">TV ↗</span>`;
      const priceLine = document.createElement('small');
      priceLine.textContent = `${price}${price === 'قیمت ناموجود' ? '' : ' USDT'}`;
      priceCell.append(tvLink, priceLine);

      const cells = [
        String(index + 1),
        null,
        move === null ? '—' : `${move > 0 ? '+' : ''}${fa(move, 2)}٪${move1h !== null ? ` (۱س: ${move1h > 0 ? '+' : ''}${fa(move1h, 1)}٪)` : ''}`,
        phaseLabel(item),
        finite(item.score) ? `${fa(item.score, 1)}٪` : '—',
        null,
        null,
        `${finite(item.profit_focus?.score) ? `${fa(item.profit_focus.score, 1)}/۱۰۰` : '—'} · ${profitStatusLabel(item.profit_focus?.status)}`,
      ];

      cells.forEach((value, i) => {
        const td = document.createElement('td');
        if (i === 1) {
          td.append(priceCell);
        } else if (i === 5) {
          td.innerHTML = engineMarkup(item, 'genesis');
        } else if (i === 6) {
          td.innerHTML = engineMarkup(item, 'technical');
        } else if (i === 7) {
          const main = document.createElement('div');
          main.textContent = value;
          const detail = document.createElement('small');
          const reasonText = Array.isArray(item.reasons) && item.reasons.length ? item.reasons.slice(0, 2).join(' · ') : '';
          detail.textContent = reasonText || 'بر پایه فرمول ۱۰ ویژگی رادار + پروفسور تکنیکال + جنسیس';
          td.append(main, detail);
        } else {
          td.textContent = value;
        }
        if (i === 0) td.className = 'op-rank';
        if (i === 2) td.className = 'radar-move ' + (move === null ? '' : move < 0 ? 'down' : 'up');
        if (i === 4) td.className = 'op-storm-score';
        if (i === 7) td.className = 'op-quality';
        tr.appendChild(td);
      });

      const actionCell = document.createElement('td');
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'learn radar-action';
      button.textContent = 'تحلیل کامل';
      button.addEventListener('click', () => {
        const sym = item.symbol || `${item.base}USDT`;
        if (window.TradingUIShell?.revealSection) window.TradingUIShell.revealSection('marketWorkspace');
        if (typeof window.analyzeTrend === 'function') window.analyzeTrend(sym);
      });
      actionCell.append(button);
      tr.appendChild(actionCell);
      frag.appendChild(tr);
    });

    target.replaceChildren(frag);
    hydrateMissingGenesis(rows);
  }

  document.addEventListener('tekar:scout-state', e => render(e.detail));
})();
