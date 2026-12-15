/* Storm Scout Command Center — Pump/Dump Observatories with Genesis 64 & Early-Ignition highlights. */
(() => {
  'use strict';
  const $ = id => document.getElementById(id);
  const fa = (value, digits = 0) => Number(value).toLocaleString('fa-IR', { maximumFractionDigits: digits });
  const precisePrice = value => Number(value).toLocaleString('en-US', {
    useGrouping: true, maximumSignificantDigits: 8, maximumFractionDigits: 12,
  });
  const finite = value => value !== null && value !== undefined && value !== '' && Number.isFinite(Number(value));
  let firstSnapshot = true;
  let previousKeys = new Set();

  function directionOf(item) {
    if (item._tier === 'pre_pump' || item._tier === 'pre_pump_building') return 'up';
    if (item._tier === 'pre_dump' || item._tier === 'active_dump') return 'down';
    const raw = String(item.direction || '').trim().toLowerCase();
    if (['up', 'bullish', 'long', 'pump', 'positive', 'buy'].includes(raw)) return 'up';
    if (['down', 'bearish', 'short', 'dump', 'negative', 'sell'].includes(raw)) return 'down';
    return 'unknown';
  }
  function scoreOf(item) {
    const key = item._tier === 'pre_pump' ? 'pre_pump_score'
      : item._tier === 'pre_dump' ? 'pre_dump_score'
      : item._tier === 'active_dump' ? 'active_dump_score' : 'score';
    return finite(item[key]) ? Number(item[key]) : (finite(item.score) ? Number(item.score) : null);
  }
  function symbolOf(item) {
    return String(item.base || item.symbol || '—').toUpperCase();
  }
  function keyOf(item) {
    return `${symbolOf(item)}|${directionOf(item)}|${item._tier || 'general'}`;
  }
  function labelOf(item) {
    if (item.exhausted) return '⚠️ حرکت فرسوده';
    if (item.early_ignition) return directionOf(item) === 'down' ? '🦅 اول ریزش' : '🦅 اول پامپ';
    return ({
      pre_pump_building: 'تجمع صعودی',
      pre_pump: 'پیش از پامپ',
      pre_dump: 'پیش از دامپ',
      active_dump: 'دامپ فعال',
      early: 'شروع حرکت',
      alert: 'طوفان فعال',
      watch: 'در حال شکل‌گیری',
    })[item._tier] || 'فرصت دیده‌شده';
  }
  function priceText(value) {
    if (!finite(value) || Number(value) <= 0) return 'قیمت ناموجود';
    return `${precisePrice(Number(value))} USDT`;
  }
  function focusScoreOf(item) {
    return finite(item.profit_focus_score) ? Number(item.profit_focus_score) : null;
  }
  function tierScoreValue(item) {
    const value = focusScoreOf(item) ?? scoreOf(item);
    return value === null ? 0 : Math.max(0, Math.min(100, value));
  }
  function hashText(value) {
    let hash = 2166136261;
    for (let i = 0; i < value.length; i++) hash = Math.imul(hash ^ value.charCodeAt(i), 16777619);
    return hash >>> 0;
  }
  function targetPosition(item) {
    const seed = hashText(keyOf(item));
    const angle = (seed % 360) * Math.PI / 180;
    const radius = 20 + ((seed >>> 9) % 22);
    return { x: 50 + Math.cos(angle) * radius, y: 50 + Math.sin(angle) * radius };
  }
  function pulseOnce(node) {
    node.classList.add('is-arrival');
    window.setTimeout(() => node.classList.remove('is-arrival'), 820);
  }
  function engineHoverText(item, kind) {
    const result = kind === 'genesis'
      ? (item.genesis_validation || item.genesis_result || {})
      : (item.technical_brain || item.technical_brain_result || {});
    const raw = result.score ?? result.genesis_score ?? result.technical_score;
    const score = finite(raw) ? `${fa(Number(raw), 2)}/10` : '—';
    const label = result.verdict_fa || result.direction || 'نامشخص';
    return `${kind === 'genesis' ? 'GENESIS 64' : 'مغز تکنیکال ۱۲گانه'}: ${score} · ${label}`;
  }
  function makeRadarPoint(item, isNew) {
    const direction = directionOf(item);
    const pos = targetPosition(item);
    const score = tierScoreValue(item);
    const point = document.createElement('span');
    point.className = `storm-radar-point ${direction}`;
    point.style.left = `${pos.x.toFixed(2)}%`;
    point.style.top = `${pos.y.toFixed(2)}%`;
    point.style.setProperty('--point-size', `${6 + score * 0.08}px`);
    point.style.setProperty('--point-alpha', String(0.52 + score * 0.0045));
    const move = finite(item.change_24h) ? `${Number(item.change_24h) > 0 ? '+' : ''}${fa(Number(item.change_24h), 2)}٪` : '—';
    point.title = `${symbolOf(item)} · ${labelOf(item)}\nقیمت: ${priceText(item.price)}\nتغییر ۲۴س: ${move}\nامتیاز رادار: ${scoreOf(item) === null ? '—' : fa(scoreOf(item), 1)}\n${engineHoverText(item, 'genesis')}\n${engineHoverText(item, 'technical')}`;
    point.setAttribute('aria-label', point.title);
    if (isNew) pulseOnce(point);
    return point;
  }
  function makeMetric(label, value, extraClass = '') {
    const box = document.createElement('div');
    box.className = `storm-ob-metric ${extraClass}`.trim();
    const small = document.createElement('small');
    small.textContent = label;
    const strong = document.createElement('strong');
    strong.textContent = value;
    box.append(small, strong);
    return box;
  }
  function tradingViewSpotUrl(item) {
    const raw = String(item.symbol || (item.base ? `${item.base}USDT` : 'BTCUSDT')).toUpperCase().replace(/PERP$/i, '').replace(/[^A-Z0-9]/g, '');
    const pair = raw.endsWith('USDT') ? raw : `${raw}USDT`;
    return `https://www.tradingview.com/chart/?symbol=BINANCE:${encodeURIComponent(pair)}`;
  }
  function makeOpportunityCard(item, state, isNew) {
    const direction = directionOf(item);
    const card = document.createElement('article');
    card.className = `storm-ob-item ${direction}`;

    const top = document.createElement('div');
    top.className = 'storm-ob-item-top';
    const identity = document.createElement('div');
    identity.className = 'storm-ob-identity';
    const symbolLink = document.createElement('a');
    symbolLink.className = 'tv-spot-link';
    symbolLink.href = tradingViewSpotUrl(item);
    symbolLink.target = '_blank';
    symbolLink.rel = 'noopener noreferrer';
    symbolLink.title = `باز کردن چارت اسپات ${symbolOf(item)} در TradingView ↗`;
    const symbol = document.createElement('strong');
    symbol.textContent = symbolOf(item);
    const tvTag = document.createElement('span');
    tvTag.className = 'tv-ext-icon';
    tvTag.textContent = 'TV ↗';
    symbolLink.append(symbol, tvTag);
    const phase = document.createElement('span');
    phase.className = 'storm-ob-phase';
    phase.textContent = item.ignition_stage_fa || labelOf(item);
    identity.append(symbolLink, phase);

    const score = document.createElement('div');
    score.className = 'storm-ob-score';
    const scoreValue = scoreOf(item);
    const scoreLabel = document.createElement('small');
    scoreLabel.textContent = 'RADAR';
    const scoreNumber = document.createElement('strong');
    scoreNumber.textContent = scoreValue === null ? '—' : `${fa(scoreValue, 1)}`;
    score.append(scoreLabel, scoreNumber);
    top.append(identity, score);

    const gen = item.genesis_result || {};
    const tb = item.technical_brain || {};

    const metrics = document.createElement('div');
    metrics.className = 'storm-ob-metrics';
    metrics.append(
      makeMetric('قیمت فعلی', priceText(item.price), 'storm-ob-price-current'),
      makeMetric('تغییر ۲۴س / ۱س', `${finite(item.change_24h) ? `${item.change_24h > 0 ? '+' : ''}${fa(item.change_24h, 2)}٪` : '—'} / ${finite(item.change_1h) ? `${item.change_1h > 0 ? '+' : ''}${fa(item.change_1h, 1)}٪` : '—'}`),
      makeMetric('GENESIS ۶۴ درس', finite(gen.genesis_score) ? `${fa(gen.genesis_score, 2)}/۱۰ · ${gen.verdict_fa || gen.direction}` : 'در حال ارزیابی'),
      makeMetric('پروفسور تکنیکال ۱۶', finite(tb.score) ? `${fa(tb.score, 2)}/۱۰ · گرید ${tb.setup_grade || '—'} · ${tb.direction}` : '—'),
      makeMetric('کیفیت فرصت', focusScoreOf(item) === null ? '—' : `${fa(focusScoreOf(item), 1)} / ۱۰۰`, 'storm-ob-profit-focus'),
      makeMetric('وضعیت حرکت', item.ignition_stage_fa || (item.exhausted ? 'فرسوده (ورود دیر)' : item.early_ignition ? 'اول حرکت 🦅' : 'در حال شکل‌گیری'))
    );

    const genesisNote = document.createElement('div');
    genesisNote.className = 'storm-ob-history-note';
    genesisNote.textContent = gen.opinion_fa
      ? `🧠 نظر جنسیس: ${gen.opinion_fa}`
      : 'در انتظار ارزیابی ۶۴ درس جنسیس…';

    const actions = document.createElement('div');
    actions.className = 'storm-ob-actions';
    const reason = document.createElement('span');
    reason.textContent = Array.isArray(item.reasons) && item.reasons.length ? item.reasons.slice(0, 2).join(' · ') : 'جزئیات بیشتر در تحلیل';
    const analyze = document.createElement('button');
    analyze.type = 'button';
    analyze.className = 'storm-ob-analyze';
    analyze.textContent = 'تحلیل کامل';
    analyze.addEventListener('click', () => {
      const symbolArg = item.symbol || (item.base ? `${item.base}USDT` : '');
      if (window.TradingUIShell?.revealSection) window.TradingUIShell.revealSection('marketWorkspace');
      if (symbolArg && typeof window.analyzeTrend === 'function') window.analyzeTrend(symbolArg);
    });
    actions.append(reason, analyze);

    card.append(top, metrics, genesisNote, actions);
    if (isNew) pulseOnce(card);
    return card;
  }

  function renderList(target, items, state, freshKeys, emptyText) {
    if (!target) return;
    target.replaceChildren();
    if (!items.length) {
      const empty = document.createElement('div');
      empty.className = 'storm-empty';
      empty.textContent = emptyText;
      target.append(empty);
      return;
    }
    items.slice(0, 6).forEach(item => target.append(makeOpportunityCard(item, state, freshKeys.has(keyOf(item)))));
  }

  function mirrorStatus(targetId, sourceId, fallback) {
    const target = $(targetId), source = $(sourceId);
    if (!target) return;
    const update = () => {
      const value = source && source.textContent.trim() ? source.textContent.trim() : fallback;
      target.textContent = value;
      const text = value.toLowerCase();
      target.dataset.state = /خاموش|خطا|آفلاین|ناموفق|offline|error/.test(text) ? 'offline'
        : /در انتظار|بارگذاری|آماده‌سازی|شروع نشده|نامشخص/.test(text) ? 'pending' : 'reported';
    };
    update();
    if (source && 'MutationObserver' in window) {
      const observer = new MutationObserver(update);
      observer.observe(source, { childList: true, subtree: true, characterData: true });
    }
  }

  function updateStatus(state) {
    const status = $('stormCcScoutStatus'), live = $('stormCcLive');
    if (!status || !live) return;
    let label = 'وضعیت نامشخص', mode = 'unknown';
    if (state && state.online === false) { label = 'OFFLINE'; mode = 'offline'; }
    else if (state && state.stale === true) { label = 'STALE · داده قدیمی'; mode = 'stale'; }
    else if (state && state.online === true) { label = 'ONLINE · LIVE'; mode = 'online'; }
    status.textContent = label; status.dataset.state = mode;
    live.textContent = label; live.dataset.state = mode;
    const updated = $('stormCcUpdated');
    if (updated) {
      const ts = state && Number(state.generated_at);
      updated.textContent = ts > 0 ? `آخرین اسکن: ${new Date(ts * 1000).toLocaleTimeString('fa-IR')}` : 'زمان آخرین داده: —';
    }
  }

  function render(payload) {
    if (!payload) return;
    const rows = Array.isArray(payload.rows) ? payload.rows : [];
    const state = payload.state || {};
    const nextKeys = new Set(rows.map(keyOf));
    const freshKeys = new Set();
    if (!firstSnapshot) nextKeys.forEach(key => { if (!previousKeys.has(key)) freshKeys.add(key); });
    firstSnapshot = false; previousKeys = nextKeys;

    const pump = rows.filter(item => directionOf(item) === 'up');
    const dump = rows.filter(item => directionOf(item) === 'down');
    const neutral = rows.filter(item => directionOf(item) === 'unknown');
    const points = $('stormRadarPoints');
    if (points) {
      points.replaceChildren();
      rows.slice(0, 24).forEach(item => points.append(makeRadarPoint(item, freshKeys.has(keyOf(item)))));
    }
    const count = $('stormRadarCount'); if (count) count.textContent = fa(rows.length);
    const pumpCount = $('stormPumpCount'); if (pumpCount) pumpCount.textContent = fa(pump.length);
    const dumpCount = $('stormDumpCount'); if (dumpCount) dumpCount.textContent = fa(dump.length);
    renderList($('stormPumpList'), pump, state, freshKeys, 'فعلاً نشانه پامپ زودهنگامی از Scout دریافت نشده است.');
    renderList($('stormDumpList'), dump, state, freshKeys, 'فعلاً نشانه دامپ زودهنگامی از Scout دریافت نشده است.');
    updateStatus(state);

    const foot = $('stormRadarFoot');
    if (foot) {
      if (state.online === false) foot.textContent = 'منبع Scout آفلاین است؛ لطفاً دوباره بررسی کنید.';
      else foot.textContent = `${fa(pump.length)} نشانه صعودی · ${fa(dump.length)} نشانه نزولی · ${fa(neutral.length)} خنثی · هر ارز با فرمول یادگیرنده رادار، ۱۲ موتور تکنیکال و ۶۴ درس جنسیس ارزیابی شده است.`;
    }
  }

  document.addEventListener('tekar:opportunity-radar-rows', event => render(event.detail));
  mirrorStatus('stormCcHistoricalStatus', 'scoutBrainState', 'آماده');
  mirrorStatus('stormCcGenesisStatus', 'genesisAnalysisStatus', '۶۴ درس فعال');
  mirrorStatus('stormCcRadarLearnStatus', 'radarLearnStateBadge', 'آماده آموزش');
})();
