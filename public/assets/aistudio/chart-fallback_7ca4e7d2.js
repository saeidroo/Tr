/*
 * Institutional Multi-Pane Interactive Candlestick Chart Engine (V24.0)
 * Zero external CDN dependencies — HiDPI Canvas with:
 *  - Smooth mouse-wheel zoom, click-drag pan, double-click reset
 *  - Crisp emerald/crimson candlesticks, volume histogram, live Y-axis price pill
 *  - Toggleable overlays: EMA 9/20/50/200, Bollinger Band cloud, Rolling VWAP
 *  - Professor Smart Money Zones: Order Blocks (OB), Fair Value Gaps (FVG), POC/VAH/VAL
 *  - Shaded Entry/TP/SL Risk-Reward bands + manual trendlines + signal markers
 *  - Dedicated Sub-Pane: RSI(14) with 30/70 zones OR MACD(12,26,9) histogram + signal
 */
(function (global) {
  'use strict';

  const COLORS = {
    bgTop: '#070f1c',
    bgBot: '#0c1729',
    up: '#10b981',
    upWick: '#34d399',
    down: '#f43f5e',
    downWick: '#fb7185',
    grid: 'rgba(148, 163, 184, 0.09)',
    gridStrong: 'rgba(148, 163, 184, 0.22)',
    text: '#94a3b8',
    textBright: '#e2e8f0',
    volUp: 'rgba(16, 185, 129, 0.30)',
    volDown: 'rgba(244, 63, 94, 0.30)',
    ema9: '#38bdf8',
    ema20: '#f59e0b',
    ema50: '#818cf8',
    ema200: '#c084fc',
    bbLine: 'rgba(56, 189, 248, 0.45)',
    bbFill: 'rgba(56, 189, 248, 0.06)',
    vwap: 'rgba(248, 250, 252, 0.72)',
    crosshair: 'rgba(56, 189, 248, 0.65)',
  };

  function calcEma(vals, period) {
    const out = new Array(vals.length).fill(null);
    if (!vals.length) return out;
    const k = 2 / (period + 1);
    let prev = vals[0];
    out[0] = prev;
    for (let i = 1; i < vals.length; i++) {
      prev = vals[i] * k + prev * (1 - k);
      out[i] = prev;
    }
    return out;
  }

  function calcRsi(vals, period = 14) {
    const out = new Array(vals.length).fill(null);
    if (vals.length <= period) return out;
    let g = 0, l = 0;
    for (let i = 1; i <= period; i++) {
      const d = vals[i] - vals[i - 1];
      if (d >= 0) g += d; else l -= d;
    }
    let ag = g / period, al = l / period;
    out[period] = al === 0 ? 100 : 100 - 100 / (1 + ag / al);
    for (let i = period + 1; i < vals.length; i++) {
      const d = vals[i] - vals[i - 1];
      ag = (ag * (period - 1) + (d > 0 ? d : 0)) / period;
      al = (al * (period - 1) + (d < 0 ? -d : 0)) / period;
      out[i] = al === 0 ? 100 : 100 - 100 / (1 + ag / al);
    }
    return out;
  }

  function calcBollinger(vals, period = 20, mult = 2) {
    const upper = new Array(vals.length).fill(null);
    const lower = new Array(vals.length).fill(null);
    for (let i = period - 1; i < vals.length; i++) {
      let sum = 0;
      for (let k = i - period + 1; k <= i; k++) sum += vals[k];
      const mean = sum / period;
      let vSum = 0;
      for (let k = i - period + 1; k <= i; k++) vSum += (vals[k] - mean) ** 2;
      const sd = Math.sqrt(vSum / period);
      upper[i] = mean + mult * sd;
      lower[i] = mean - mult * sd;
    }
    return { upper, lower };
  }

  function calcRollingVwap(candles, period = 24) {
    const out = new Array(candles.length).fill(null);
    for (let i = 0; i < candles.length; i++) {
      const start = Math.max(0, i - period + 1);
      let pv = 0, vv = 0;
      for (let k = start; k <= i; k++) {
        const tp = (Number(candles[k].high) + Number(candles[k].low) + Number(candles[k].close)) / 3;
        const v = Number(candles[k].volume) || 0;
        pv += tp * v;
        vv += v;
      }
      out[i] = vv > 0 ? pv / vv : Number(candles[i].close);
    }
    return out;
  }

  function calcMacd(vals) {
    const e12 = calcEma(vals, 12);
    const e26 = calcEma(vals, 26);
    const line = vals.map((_, i) => (e12[i] ?? 0) - (e26[i] ?? 0));
    const sig = calcEma(line, 9);
    const hist = line.map((v, i) => v - (sig[i] ?? 0));
    return { line, sig, hist };
  }

  function drawRoundedRect(ctx, x, y, w, h, r) {
    const rr = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + rr, y);
    ctx.arcTo(x + w, y, x + w, y + h, rr);
    ctx.arcTo(x + w, y + h, x, y + h, rr);
    ctx.arcTo(x, y + h, x, y, rr);
    ctx.arcTo(x, y, x + w, y, rr);
    ctx.closePath();
  }

  function createChart(container, initialOptions) {
    if (!container) throw new Error('محل نمودار پیدا نشد');
    const canvas = document.createElement('canvas');
    canvas.setAttribute('role', 'img');
    canvas.setAttribute('aria-label', 'نمودار کندلی حرفه‌ای چندلایه');
    canvas.style.cssText = 'display:block;width:100%;height:100%;min-height:460px;cursor:crosshair;touch-action:pan-y;';
    container.innerHTML = '';
    container.appendChild(canvas);

    let width = 0, height = 0, removed = false;
    let options = Object.assign({}, initialOptions || {});
    const series = [];
    const clickHandlers = [];
    const moveHandlers = [];

    // Viewport window for smooth zoom & pan
    let viewStart = 0;
    let viewEnd = 0; // exclusive index into full candles
    let isDragging = false;
    let dragStartX = 0;
    let dragStartView = 0;
    let dragMoved = false;

    // Interactive Indicator & Overlay Configuration
    const overlayCfg = {
      showEma: true,
      showBB: true,
      showVwap: true,
      showSmc: true,
      subPane: 'rsi', // 'rsi' | 'macd' | 'none'
    };
    let smcOverlay = null;
    let cachedInd = null;
    let cachedLen = -1;
    let cachedLastTime = -1;

    let priceRange = { min: 0, max: 1, top: 20, bottom: 300 };
    let plotRange = { left: 12, right: 74, top: 20, bottom: 320, subTop: 334, subBottom: 430 };
    let pointer = null;

    const ctx = canvas.getContext('2d');
    if (!ctx) throw new Error('مرورگر امکان رسم Canvas را ندارد');

    function candleSeries() { return series.find(s => s.type === 'candles'); }
    function volumeSeries() { return series.find(s => s.type === 'histogram'); }
    function ordered(data) {
      return (Array.isArray(data) ? data.slice() : []).sort((a, b) => Number(a.time) - Number(b.time));
    }

    function ensureIndicators(allCandles) {
      if (!allCandles.length) { cachedInd = null; return null; }
      const lastT = Number(allCandles[allCandles.length - 1].time);
      if (cachedInd && cachedLen === allCandles.length && cachedLastTime === lastT) return cachedInd;
      const closes = allCandles.map(c => Number(c.close));
      cachedInd = {
        ema9: calcEma(closes, 9),
        ema20: calcEma(closes, 20),
        ema50: calcEma(closes, 50),
        ema200: calcEma(closes, 200),
        bb: calcBollinger(closes, 20, 2),
        vwap: calcRollingVwap(allCandles, 24),
        rsi14: calcRsi(closes, 14),
        macd: calcMacd(closes),
      };
      cachedLen = allCandles.length;
      cachedLastTime = lastT;
      return cachedInd;
    }

    function clampViewport(total) {
      if (total <= 0) { viewStart = 0; viewEnd = 0; return; }
      if (viewEnd <= viewStart || viewEnd > total) {
        viewStart = 0;
        viewEnd = total;
      }
      const span = Math.max(18, Math.min(total, viewEnd - viewStart));
      viewStart = Math.max(0, Math.min(total - span, Math.round(viewStart)));
      viewEnd = Math.min(total, viewStart + span);
    }

    function resize() {
      if (removed) return;
      const rect = container.getBoundingClientRect();
      width = Math.max(320, Math.floor(rect.width || container.clientWidth || 840));
      height = Math.max(460, Math.floor(rect.height || container.clientHeight || 500));
      const dpr = Math.max(1, Math.min(2, Number(global.devicePixelRatio) || 1));
      canvas.width = Math.floor(width * dpr);
      canvas.height = Math.floor(height * dpr);
      canvas.style.width = width + 'px';
      canvas.style.height = height + 'px';
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      render();
    }

    function priceToY(price) {
      const span = Math.max(1e-12, priceRange.max - priceRange.min);
      return plotRange.top + ((priceRange.max - Number(price)) / span) * (plotRange.bottom - plotRange.top);
    }
    function yToPrice(y) {
      const span = Math.max(1e-12, plotRange.bottom - plotRange.top);
      return priceRange.max - ((Number(y) - plotRange.top) / span) * (priceRange.max - priceRange.min);
    }
    function visIndexFromX(x) {
      const visCount = Math.max(1, viewEnd - viewStart);
      const span = Math.max(1, plotRange.right - plotRange.left);
      const rel = Math.max(0, Math.min(visCount - 1, Math.round(((Number(x) - plotRange.left) / span) * (visCount - 1))));
      return viewStart + rel;
    }
    function visToX(visIdx, visCount) {
      if (visCount <= 1) return (plotRange.left + plotRange.right) / 2;
      return plotRange.left + (visIdx / (visCount - 1)) * (plotRange.right - plotRange.left);
    }
    function formatPrice(v) {
      const n = Number(v);
      if (!Number.isFinite(n)) return '—';
      const a = Math.abs(n);
      const digits = a >= 1000 ? 2 : a >= 100 ? 2 : a >= 10 ? 3 : a >= 1 ? 4 : a >= 0.01 ? 6 : 8;
      return n.toLocaleString('en-US', { maximumFractionDigits: digits });
    }
    function formatTime(t, detailed = false) {
      const d = new Date(Number(t) * 1000);
      if (Number.isNaN(d.getTime())) return '';
      return detailed
        ? d.toLocaleString('fa-IR', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
        : d.toLocaleDateString('fa-IR', { month: '2-digit', day: '2-digit' });
    }

    function render() {
      if (removed || !ctx) return;
      const w = width || Math.max(320, container.clientWidth || 840);
      const h = height || Math.max(460, container.clientHeight || 500);
      if (!canvas.width || !canvas.height) return;

      // Layered obsidian-slate gradient backdrop
      const grad = ctx.createLinearGradient(0, 0, 0, h);
      grad.addColorStop(0, COLORS.bgTop);
      grad.addColorStop(1, COLORS.bgBot);
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, w, h);

      const allCandles = candleSeries()?.data || [];
      const allVolumes = volumeSeries()?.data || [];
      if (!allCandles.length) {
        ctx.fillStyle = COLORS.text;
        ctx.font = '13px Tahoma, sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText('پس از دریافت داده زنده بازار، نمودار چندلایه نمایش داده می‌شود', w / 2, h / 2);
        return;
      }

      clampViewport(allCandles.length);
      const ind = ensureIndicators(allCandles);
      const visCandles = allCandles.slice(viewStart, viewEnd);
      const visVolumes = allVolumes.slice(viewStart, viewEnd);
      const visCount = visCandles.length;

      const hasSub = overlayCfg.subPane === 'rsi' || overlayCfg.subPane === 'macd';
      const rightAxisW = 84;
      const left = 12;
      const right = Math.max(left + 180, w - rightAxisW);
      const top = 22;
      const timeAxisH = 26;
      const subH = hasSub ? Math.round(Math.max(82, h * 0.21)) : 0;
      const subGap = hasSub ? 12 : 0;
      const bottom = h - timeAxisH - subH - subGap;
      const subTop = bottom + subGap;
      const subBottom = h - timeAxisH;
      plotRange = { left, right, top, bottom, subTop, subBottom };

      // Compute visible Y range
      const vals = [];
      visCandles.forEach(c => vals.push(Number(c.low), Number(c.high)));
      if (overlayCfg.showBB && ind) {
        for (let i = viewStart; i < viewEnd; i++) {
          if (Number.isFinite(ind.bb.upper[i])) vals.push(ind.bb.upper[i]);
          if (Number.isFinite(ind.bb.lower[i])) vals.push(ind.bb.lower[i]);
        }
      }
      // Include manual trendlines & price lines close to current candles
      const cMin = Math.min(...visCandles.map(c => Number(c.low)));
      const cMax = Math.max(...visCandles.map(c => Number(c.high)));
      const cSpan = Math.max(1e-9, cMax - cMin);
      series.forEach(s => (s.priceLines || []).forEach(p => {
        const pv = Number(p.price);
        if (Number.isFinite(pv) && pv >= cMin - cSpan * 0.6 && pv <= cMax + cSpan * 0.6) vals.push(pv);
      }));

      const valid = vals.filter(Number.isFinite);
      let min = Math.min(...valid);
      let max = Math.max(...valid);
      if (!Number.isFinite(min) || !Number.isFinite(max)) { min = 0; max = 1; }
      const pad = Math.max((max - min) * 0.08, Math.abs(max) * 0.0005, 1e-10);
      min -= pad;
      max += pad;
      if (max <= min) max = min + 1;
      priceRange = { min, max, top, bottom };

      // 1) Gridlines & Price Axis
      ctx.font = '11px "JetBrains Mono", Consolas, monospace';
      ctx.lineWidth = 1;
      ctx.textBaseline = 'middle';
      for (let k = 0; k <= 5; k++) {
        const y = top + ((bottom - top) * k) / 5;
        ctx.strokeStyle = COLORS.grid;
        ctx.beginPath(); ctx.moveTo(left, y); ctx.lineTo(right, y); ctx.stroke();
        const price = max - ((max - min) * k) / 5;
        ctx.fillStyle = COLORS.text;
        ctx.textAlign = 'left';
        ctx.fillText(formatPrice(price), right + 7, y);
      }

      // Vertical time gridlines
      for (let k = 0; k <= 6; k++) {
        const x = left + ((right - left) * k) / 6;
        ctx.strokeStyle = COLORS.grid;
        ctx.beginPath(); ctx.moveTo(x, top); ctx.lineTo(x, subBottom); ctx.stroke();
        const idx = Math.min(visCount - 1, Math.round(((visCount - 1) * k) / 6));
        ctx.fillStyle = COLORS.text;
        ctx.textAlign = 'center';
        ctx.fillText(formatTime(visCandles[idx].time), x, h - 12);
      }

      // Right axis divider
      ctx.strokeStyle = COLORS.gridStrong;
      ctx.beginPath(); ctx.moveTo(right, top); ctx.lineTo(right, subBottom); ctx.stroke();

      // Clip main price region for clean overlays
      ctx.save();
      ctx.beginPath();
      ctx.rect(left, top, right - left, bottom - top);
      ctx.clip();

      // 2) Professor Smart Money Zones (Order Blocks + FVGs + Volume Profile POC/VAH/VAL)
      if (overlayCfg.showSmc && smcOverlay) {
        (smcOverlay.order_blocks || []).forEach(ob => {
          const yHi = priceToY(ob.high);
          const yLo = priceToY(ob.low);
          const boxH = Math.max(4, Math.abs(yLo - yHi));
          const isBull = ob.type === 'bullish';
          ctx.fillStyle = isBull ? 'rgba(16, 185, 129, 0.12)' : 'rgba(244, 63, 94, 0.12)';
          ctx.strokeStyle = isBull ? 'rgba(16, 185, 129, 0.45)' : 'rgba(244, 63, 94, 0.45)';
          ctx.lineWidth = 1;
          ctx.fillRect(left, Math.min(yHi, yLo), right - left, boxH);
          ctx.strokeRect(left, Math.min(yHi, yLo), right - left, boxH);
          ctx.fillStyle = isBull ? '#34d399' : '#fb7185';
          ctx.font = '10px Tahoma, sans-serif';
          ctx.textAlign = 'left';
          ctx.fillText(isBull ? 'OB تقاضا' : 'OB عرضه', left + 6, Math.min(yHi, yLo) + 10);
        });

        (smcOverlay.fvgs || []).forEach(fvg => {
          const yHi = priceToY(fvg.high);
          const yLo = priceToY(fvg.low);
          const boxH = Math.max(3, Math.abs(yLo - yHi));
          const isBull = fvg.type === 'bullish';
          ctx.fillStyle = isBull ? 'rgba(56, 189, 248, 0.09)' : 'rgba(251, 146, 60, 0.09)';
          ctx.fillRect(left + (right - left) * 0.35, Math.min(yHi, yLo), (right - left) * 0.65, boxH);
        });

        const sr = smcOverlay.sr_levels;
        if (sr && Number.isFinite(sr.poc)) {
          const yPoc = priceToY(sr.poc);
          ctx.save();
          ctx.strokeStyle = 'rgba(250, 204, 21, 0.65)';
          ctx.setLineDash([4, 4]);
          ctx.lineWidth = 1.1;
          ctx.beginPath(); ctx.moveTo(left, yPoc); ctx.lineTo(right, yPoc); ctx.stroke();
          ctx.fillStyle = '#facc15';
          ctx.font = '10px "JetBrains Mono", monospace';
          ctx.textAlign = 'left';
          ctx.fillText(`POC ${formatPrice(sr.poc)}`, left + 6, yPoc - 7);
          ctx.restore();
        }
      }

      // 3) Shaded Risk-Reward Zone if Entry + TP + SL price lines exist
      const allPriceLines = series.flatMap(s => s.priceLines || []);
      const entryLine = allPriceLines.find(l => l.title === 'ورود');
      const tpLine = allPriceLines.find(l => l.title === 'TP' || l.title === 'TP2');
      const slLine = allPriceLines.find(l => l.title === 'SL');
      if (entryLine && tpLine) {
        const yE = priceToY(entryLine.price), yT = priceToY(tpLine.price);
        ctx.fillStyle = 'rgba(16, 185, 129, 0.075)';
        ctx.fillRect(left + (right - left) * 0.62, Math.min(yE, yT), (right - left) * 0.38, Math.abs(yT - yE));
      }
      if (entryLine && slLine) {
        const yE = priceToY(entryLine.price), yS = priceToY(slLine.price);
        ctx.fillStyle = 'rgba(244, 63, 94, 0.085)';
        ctx.fillRect(left + (right - left) * 0.62, Math.min(yE, yS), (right - left) * 0.38, Math.abs(yS - yE));
      }

      // 4) Bollinger Band Cloud
      if (overlayCfg.showBB && ind) {
        ctx.beginPath();
        let started = false;
        const lowerPts = [];
        for (let i = 0; i < visCount; i++) {
          const gi = viewStart + i;
          const u = ind.bb.upper[gi], lo = ind.bb.lower[gi];
          if (!Number.isFinite(u) || !Number.isFinite(lo)) continue;
          const x = visToX(i, visCount);
          if (!started) { ctx.moveTo(x, priceToY(u)); started = true; } else ctx.lineTo(x, priceToY(u));
          lowerPts.push([x, priceToY(lo)]);
        }
        if (started && lowerPts.length) {
          for (let j = lowerPts.length - 1; j >= 0; j--) ctx.lineTo(lowerPts[j][0], lowerPts[j][1]);
          ctx.closePath();
          ctx.fillStyle = COLORS.bbFill;
          ctx.fill();
        }
        // Dashed BB borders
        const drawArrLine = (arr, color, lw, dash = []) => {
          ctx.save();
          ctx.strokeStyle = color;
          ctx.lineWidth = lw;
          if (dash.length) ctx.setLineDash(dash);
          ctx.beginPath();
          let st = false;
          for (let i = 0; i < visCount; i++) {
            const v = arr[viewStart + i];
            if (!Number.isFinite(v)) continue;
            const x = visToX(i, visCount), y = priceToY(v);
            if (!st) { ctx.moveTo(x, y); st = true; } else ctx.lineTo(x, y);
          }
          if (st) ctx.stroke();
          ctx.restore();
        };
        drawArrLine(ind.bb.upper, COLORS.bbLine, 1, [3, 3]);
        drawArrLine(ind.bb.lower, COLORS.bbLine, 1, [3, 3]);
      }

      // 5) Volume Histogram inside bottom 18% of main pane
      const step = (right - left) / Math.max(1, visCount - 1);
      const bodyW = Math.max(2, Math.min(13, step * 0.66));
      const maxVol = Math.max(1, ...visVolumes.map(v => Number(v.value) || 0));
      const volH = Math.max(28, (bottom - top) * 0.17);
      const volBottom = bottom - 2;
      visVolumes.forEach((v, i) => {
        const x = visToX(i, visCount);
        const val = Math.max(0, Number(v.value) || 0);
        const bh = (val / maxVol) * volH;
        const c = visCandles[i];
        ctx.fillStyle = (c && Number(c.close) >= Number(c.open)) ? COLORS.volUp : COLORS.volDown;
        ctx.fillRect(x - Math.max(1, bodyW * 0.44), volBottom - bh, Math.max(1.2, bodyW * 0.88), bh);
      });

      // 6) Candlesticks
      visCandles.forEach((c, i) => {
        const x = visToX(i, visCount);
        const o = Number(c.open), cl = Number(c.close), hi = Number(c.high), lo = Number(c.low);
        const up = cl >= o;
        const yo = priceToY(o), yc = priceToY(cl);
        const yh = priceToY(hi), yl = priceToY(lo);

        // Wick
        ctx.strokeStyle = up ? COLORS.upWick : COLORS.downWick;
        ctx.lineWidth = bodyW > 5 ? 1.3 : 1;
        ctx.beginPath();
        ctx.moveTo(x, yh);
        ctx.lineTo(x, yl);
        ctx.stroke();

        // Body
        const bh = Math.max(1.5, Math.abs(yc - yo));
        ctx.fillStyle = up ? COLORS.up : COLORS.down;
        ctx.fillRect(x - bodyW / 2, Math.min(yo, yc), bodyW, bh);
      });

      // 7) EMA Ribbon (9, 20, 50, 200) & Rolling VWAP
      const drawOverlayArr = (arr, color, lw = 1.5, dash = []) => {
        if (!arr) return;
        ctx.save();
        ctx.strokeStyle = color;
        ctx.lineWidth = lw;
        if (dash.length) ctx.setLineDash(dash);
        ctx.beginPath();
        let st = false;
        for (let i = 0; i < visCount; i++) {
          const v = arr[viewStart + i];
          if (!Number.isFinite(v)) continue;
          const x = visToX(i, visCount), y = priceToY(v);
          if (!st) { ctx.moveTo(x, y); st = true; } else ctx.lineTo(x, y);
        }
        if (st) ctx.stroke();
        ctx.restore();
      };
      if (overlayCfg.showEma && ind) {
        drawOverlayArr(ind.ema9, COLORS.ema9, 1.3);
        drawOverlayArr(ind.ema20, COLORS.ema20, 1.8);
        drawOverlayArr(ind.ema50, COLORS.ema50, 1.8);
        drawOverlayArr(ind.ema200, COLORS.ema200, 1.6, [5, 3]);
      }
      if (overlayCfg.showVwap && ind) {
        drawOverlayArr(ind.vwap, COLORS.vwap, 1.3, [2, 3]);
      }

      // Manual Trendlines (skip built-in tvEma20/tvEma50 series because we draw full 4-EMA ribbon cleanly)
      series.filter(s => s.type === 'line' && s.data.length === 2).forEach(s => {
        const pts = s.data.filter(p => Number.isFinite(Number(p.value)));
        if (pts.length < 2) return;
        const firstT = Number(visCandles[0].time);
        const lastT = Number(visCandles[visCount - 1].time);
        const timeSpan = Math.max(1, lastT - firstT);
        ctx.save();
        ctx.strokeStyle = s.options.color || '#38bdf8';
        ctx.lineWidth = Number(s.options.lineWidth || 2);
        ctx.beginPath();
        pts.forEach((p, idx) => {
          const frac = (Number(p.time) - firstT) / timeSpan;
          const x = left + frac * (right - left);
          const y = priceToY(p.value);
          if (idx === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
        });
        ctx.stroke();
        ctx.restore();
      });

      // 8) Signal Markers
      const markerList = candleSeries()?.markers || [];
      markerList.forEach(m => {
        const visIdx = visCandles.findIndex(c => Number(c.time) === Number(m.time));
        if (visIdx < 0) return;
        const c = visCandles[visIdx];
        const x = visToX(visIdx, visCount);
        const isBelow = m.position === 'belowBar';
        const y = isBelow ? Math.min(bottom - 14, priceToY(c.low) + 18) : Math.max(top + 14, priceToY(c.high) - 18);
        ctx.fillStyle = m.color || COLORS.textBright;
        ctx.beginPath();
        ctx.moveTo(x, y + (isBelow ? -6 : 6));
        ctx.lineTo(x - 5.5, y + (isBelow ? 4 : -4));
        ctx.lineTo(x + 5.5, y + (isBelow ? 4 : -4));
        ctx.closePath();
        ctx.fill();
        if (m.text) {
          ctx.font = 'bold 10px Tahoma, sans-serif';
          ctx.textAlign = 'center';
          ctx.fillText(String(m.text), x, y + (isBelow ? 15 : -13));
        }
      });

      // 9) Price Lines (Entry / TP1 / TP2 / SL)
      allPriceLines.forEach(line => {
        const y = priceToY(line.price);
        if (y < top || y > bottom) return;
        ctx.save();
        ctx.strokeStyle = line.color || '#e2e8f0';
        ctx.lineWidth = Number(line.lineWidth || 1.2);
        if (line.lineStyle === 2) ctx.setLineDash([5, 4]);
        ctx.beginPath(); ctx.moveTo(left, y); ctx.lineTo(right, y); ctx.stroke();
        ctx.setLineDash([]);
        if (line.title) {
          const label = `${line.title} ${formatPrice(line.price)}`;
          ctx.font = 'bold 10px "JetBrains Mono", Tahoma, sans-serif';
          const tw = ctx.measureText(label).width + 10;
          ctx.fillStyle = 'rgba(7, 15, 28, 0.86)';
          drawRoundedRect(ctx, left + 4, y - 16, tw, 15, 4);
          ctx.fill();
          ctx.fillStyle = line.color || '#e2e8f0';
          ctx.textAlign = 'left';
          ctx.fillText(label, left + 9, y - 8);
        }
        ctx.restore();
      });

      // Live current price dashed line
      const lastBar = allCandles[allCandles.length - 1];
      const liveUp = Number(lastBar.close) >= Number(lastBar.open);
      const liveColor = liveUp ? COLORS.up : COLORS.down;
      const yLive = priceToY(lastBar.close);
      if (yLive >= top && yLive <= bottom) {
        ctx.save();
        ctx.strokeStyle = liveColor;
        ctx.globalAlpha = 0.55;
        ctx.setLineDash([2, 3]);
        ctx.beginPath(); ctx.moveTo(left, yLive); ctx.lineTo(right, yLive); ctx.stroke();
        ctx.restore();
      }

      ctx.restore(); // end main pane clip

      // Live Price Pill on Right Y-Axis
      if (yLive >= top && yLive <= bottom) {
        ctx.fillStyle = liveColor;
        drawRoundedRect(ctx, right + 2, yLive - 10, rightAxisW - 5, 20, 4);
        ctx.fill();
        ctx.fillStyle = '#041019';
        ctx.font = 'bold 11px "JetBrains Mono", monospace';
        ctx.textAlign = 'left';
        ctx.fillText(formatPrice(lastBar.close), right + 6, yLive + 0.5);
      }

      // 10) Dedicated Oscillator Sub-Pane (RSI 14 or MACD 12/26/9)
      if (hasSub && ind) {
        ctx.strokeStyle = COLORS.gridStrong;
        ctx.lineWidth = 1;
        ctx.beginPath(); ctx.moveTo(left, subTop - 2); ctx.lineTo(w - 4, subTop - 2); ctx.stroke();

        if (overlayCfg.subPane === 'rsi') {
          const rsiY = v => subTop + 8 + ((100 - v) / 100) * (subBottom - subTop - 16);
          // 30-70 shaded channel
          ctx.fillStyle = 'rgba(56, 189, 248, 0.06)';
          ctx.fillRect(left, rsiY(70), right - left, rsiY(30) - rsiY(70));
          // 70 / 50 / 30 lines
          [[70, 'rgba(244,63,94,0.45)'], [50, COLORS.grid], [30, 'rgba(16,185,129,0.45)']].forEach(([lvl, col]) => {
            const y = rsiY(lvl);
            ctx.save();
            ctx.strokeStyle = col;
            ctx.setLineDash([3, 3]);
            ctx.beginPath(); ctx.moveTo(left, y); ctx.lineTo(right, y); ctx.stroke();
            ctx.restore();
            ctx.fillStyle = COLORS.text;
            ctx.font = '10px "JetBrains Mono", monospace';
            ctx.textAlign = 'left';
            ctx.fillText(String(lvl), right + 7, y);
          });
          // RSI line
          ctx.beginPath();
          ctx.strokeStyle = '#38bdf8';
          ctx.lineWidth = 1.7;
          let st = false;
          for (let i = 0; i < visCount; i++) {
            const v = ind.rsi14[viewStart + i];
            if (!Number.isFinite(v)) continue;
            const x = visToX(i, visCount), y = rsiY(v);
            if (!st) { ctx.moveTo(x, y); st = true; } else ctx.lineTo(x, y);
          }
          if (st) ctx.stroke();

          const curRsi = ind.rsi14[viewEnd - 1];
          ctx.fillStyle = '#38bdf8';
          ctx.font = 'bold 10px "JetBrains Mono", Tahoma, sans-serif';
          ctx.textAlign = 'left';
          ctx.fillText(`RSI(14) ${Number.isFinite(curRsi) ? curRsi.toFixed(1) : '—'}`, left + 6, subTop + 10);
        } else if (overlayCfg.subPane === 'macd') {
          let maxAbs = 1e-9;
          for (let i = viewStart; i < viewEnd; i++) {
            maxAbs = Math.max(maxAbs, Math.abs(ind.macd.line[i] || 0), Math.abs(ind.macd.sig[i] || 0), Math.abs(ind.macd.hist[i] || 0));
          }
          const midY = (subTop + subBottom) / 2;
          const halfH = (subBottom - subTop) * 0.42;
          const macdY = v => midY - (v / maxAbs) * halfH;

          ctx.strokeStyle = COLORS.gridStrong;
          ctx.beginPath(); ctx.moveTo(left, midY); ctx.lineTo(right, midY); ctx.stroke();

          for (let i = 0; i < visCount; i++) {
            const hVal = ind.macd.hist[viewStart + i] || 0;
            const prevH = ind.macd.hist[Math.max(0, viewStart + i - 1)] || 0;
            const x = visToX(i, visCount);
            const y = macdY(hVal);
            ctx.fillStyle = hVal >= 0
              ? (hVal >= prevH ? 'rgba(16,185,129,0.75)' : 'rgba(16,185,129,0.35)')
              : (hVal <= prevH ? 'rgba(244,63,94,0.75)' : 'rgba(244,63,94,0.35)');
            ctx.fillRect(x - Math.max(1, bodyW * 0.4), Math.min(y, midY), Math.max(1.5, bodyW * 0.8), Math.abs(y - midY));
          }

          const drawSubLine = (arr, color) => {
            ctx.beginPath(); ctx.strokeStyle = color; ctx.lineWidth = 1.4;
            let st = false;
            for (let i = 0; i < visCount; i++) {
              const v = arr[viewStart + i];
              if (!Number.isFinite(v)) continue;
              const x = visToX(i, visCount), y = macdY(v);
              if (!st) { ctx.moveTo(x, y); st = true; } else ctx.lineTo(x, y);
            }
            if (st) ctx.stroke();
          };
          drawSubLine(ind.macd.line, '#38bdf8');
          drawSubLine(ind.macd.sig, '#f59e0b');
          ctx.fillStyle = '#e2e8f0';
          ctx.font = 'bold 10px "JetBrains Mono", Tahoma, sans-serif';
          ctx.textAlign = 'left';
          ctx.fillText('MACD (12, 26, 9)', left + 6, subTop + 10);
        }
      }

      // 11) Interactive Crosshair + Floating Price & Date Pills
      if (pointer && pointer.x >= left && pointer.x <= right && pointer.y >= top && pointer.y <= subBottom) {
        ctx.save();
        ctx.strokeStyle = COLORS.crosshair;
        ctx.lineWidth = 1;
        ctx.setLineDash([3, 4]);
        ctx.beginPath();
        ctx.moveTo(pointer.x, top); ctx.lineTo(pointer.x, subBottom);
        if (pointer.y <= bottom) {
          ctx.moveTo(left, pointer.y); ctx.lineTo(right, pointer.y);
        }
        ctx.stroke();
        ctx.restore();

        // Floating Y price pill
        if (pointer.y <= bottom) {
          const pCur = yToPrice(pointer.y);
          ctx.fillStyle = '#1e293b';
          ctx.strokeStyle = '#38bdf8';
          ctx.lineWidth = 1;
          drawRoundedRect(ctx, right + 2, pointer.y - 10, rightAxisW - 5, 20, 4);
          ctx.fill(); ctx.stroke();
          ctx.fillStyle = '#f8fafc';
          ctx.font = '11px "JetBrains Mono", monospace';
          ctx.textAlign = 'left';
          ctx.fillText(formatPrice(pCur), right + 6, pointer.y + 0.5);
        }

        // Floating X date/time pill
        const hoverIdx = visIndexFromX(pointer.x);
        const hBar = allCandles[hoverIdx];
        if (hBar) {
          const tText = formatTime(hBar.time, true);
          ctx.font = '10px Tahoma, sans-serif';
          const tw = ctx.measureText(tText).width + 14;
          const bx = Math.max(left, Math.min(right - tw, pointer.x - tw / 2));
          ctx.fillStyle = '#1e293b';
          drawRoundedRect(ctx, bx, subBottom + 4, tw, 18, 4);
          ctx.fill();
          ctx.fillStyle = '#e2e8f0';
          ctx.textAlign = 'center';
          ctx.fillText(tText, bx + tw / 2, subBottom + 13.5);
        }
      }

      // Zoom status indicator (top-right subtle monospace)
      ctx.fillStyle = '#64748b';
      ctx.font = '10px "JetBrains Mono", Tahoma, sans-serif';
      ctx.textAlign = 'right';
      ctx.fillText(`${visCount}/${allCandles.length} کندل · اسکرول=زوم · درگ=جابه‌جایی · دابل‌کلیک=ریست`, right - 6, 11);
    }

    function addSeries(type, opts) {
      const item = {
        type,
        options: Object.assign({}, opts || {}),
        data: [],
        markers: [],
        priceLines: [],
        applyOptions(next) { Object.assign(this.options, next || {}); render(); },
        setData(next) {
          this.data = ordered(next);
          if (this.type === 'candles') {
            cachedInd = null;
            viewStart = 0;
            viewEnd = this.data.length;
          }
          render();
        },
        setMarkers(next) { this.markers = Array.isArray(next) ? next.slice() : []; render(); },
        createPriceLine(lineOptions) {
          const line = Object.assign({}, lineOptions || {});
          this.priceLines.push(line);
          render();
          return line;
        },
        removePriceLine(line) {
          this.priceLines = this.priceLines.filter(x => x !== line);
          render();
        },
        coordinateToPrice(y) { return yToPrice(y); },
        priceToCoordinate(price) { return priceToY(price); },
      };
      series.push(item);
      render();
      return item;
    }

    const timeScale = {
      fitContent() {
        const all = candleSeries()?.data || [];
        viewStart = 0;
        viewEnd = all.length;
        render();
      },
      coordinateToTime(x) {
        const idx = visIndexFromX(x);
        const all = candleSeries()?.data || [];
        return idx >= 0 && all[idx] ? all[idx].time : null;
      },
      timeToCoordinate(time) {
        const all = candleSeries()?.data || [];
        const idx = all.findIndex(c => Number(c.time) === Number(time));
        if (idx < viewStart || idx >= viewEnd) return null;
        return visToX(idx - viewStart, Math.max(1, viewEnd - viewStart));
      },
    };

    const chart = {
      addCandlestickSeries(opts) { return addSeries('candles', opts); },
      addHistogramSeries(opts) { return addSeries('histogram', opts); },
      addLineSeries(opts) { return addSeries('line', opts); },
      removeSeries(s) { const i = series.indexOf(s); if (i >= 0) series.splice(i, 1); render(); },
      setSmartOverlays(nextSmc) { smcOverlay = nextSmc || null; render(); },
      setChartOptions(patch) { Object.assign(overlayCfg, patch || {}); render(); },
      getChartOptions() { return Object.assign({}, overlayCfg); },
      applyOptions(next) {
        Object.assign(options, next || {});
        if (next && (next.width || next.height)) {
          width = Math.max(320, Number(next.width || width));
          height = Math.max(460, Number(next.height || height));
          const dpr = Math.max(1, Math.min(2, Number(global.devicePixelRatio) || 1));
          canvas.width = Math.floor(width * dpr);
          canvas.height = Math.floor(height * dpr);
          canvas.style.width = width + 'px';
          canvas.style.height = height + 'px';
          ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
        }
        render();
      },
      timeScale() { return timeScale; },
      subscribeClick(fn) { if (typeof fn === 'function') clickHandlers.push(fn); },
      subscribeCrosshairMove(fn) { if (typeof fn === 'function') moveHandlers.push(fn); },
      remove() { removed = true; container.innerHTML = ''; },
    };

    function pointerParam(ev) {
      const rect = canvas.getBoundingClientRect();
      const point = { x: ev.clientX - rect.left, y: ev.clientY - rect.top };
      const idx = visIndexFromX(point.x);
      const candles = candleSeries();
      const row = idx >= 0 && candles ? candles.data[idx] : null;
      const seriesData = new Map();
      if (candles && row) seriesData.set(candles, row);
      return { point, time: row ? row.time : null, seriesData };
    }

    // Smooth Wheel Zoom around pointer
    canvas.addEventListener('wheel', ev => {
      const all = candleSeries()?.data || [];
      if (all.length < 24) return;
      ev.preventDefault();
      const rect = canvas.getBoundingClientRect();
      const x = ev.clientX - rect.left;
      const frac = Math.max(0, Math.min(1, (x - plotRange.left) / Math.max(1, plotRange.right - plotRange.left)));
      const curSpan = viewEnd - viewStart;
      const factor = ev.deltaY > 0 ? 1.18 : 0.84;
      const nextSpan = Math.max(20, Math.min(all.length, Math.round(curSpan * factor)));
      const anchor = viewStart + curSpan * frac;
      viewStart = Math.max(0, Math.min(all.length - nextSpan, Math.round(anchor - nextSpan * frac)));
      viewEnd = Math.min(all.length, viewStart + nextSpan);
      render();
    }, { passive: false });

    // Drag to Pan
    canvas.addEventListener('mousedown', ev => {
      if (ev.button !== 0) return;
      const stage = container.closest('.chart-stage');
      if (stage && stage.classList.contains('drawing')) return;
      isDragging = true;
      dragMoved = false;
      dragStartX = ev.clientX;
      dragStartView = viewStart;
      canvas.style.cursor = 'grabbing';
    });

    global.addEventListener('mouseup', () => {
      if (isDragging) {
        isDragging = false;
        canvas.style.cursor = 'crosshair';
      }
    });

    canvas.addEventListener('mousemove', ev => {
      const all = candleSeries()?.data || [];
      if (isDragging && all.length) {
        const dx = ev.clientX - dragStartX;
        if (Math.abs(dx) > 4) dragMoved = true;
        const visCount = Math.max(1, viewEnd - viewStart);
        const pxPerBar = (plotRange.right - plotRange.left) / visCount;
        const barShift = Math.round(-dx / Math.max(2, pxPerBar));
        const nextStart = Math.max(0, Math.min(all.length - visCount, dragStartView + barShift));
        if (nextStart !== viewStart) {
          viewStart = nextStart;
          viewEnd = nextStart + visCount;
        }
      }
      const param = pointerParam(ev);
      pointer = param.point;
      render();
      moveHandlers.forEach(fn => { try { fn(param); } catch (_) {} });
    });

    canvas.addEventListener('mouseleave', () => {
      pointer = null;
      render();
      moveHandlers.forEach(fn => { try { fn({ point: null, time: null, seriesData: new Map() }); } catch (_) {} });
    });

    canvas.addEventListener('dblclick', () => {
      timeScale.fitContent();
    });

    canvas.addEventListener('click', ev => {
      if (dragMoved) { dragMoved = false; return; }
      const param = pointerParam(ev);
      clickHandlers.forEach(fn => { try { fn(param); } catch (_) {} });
    });

    if (typeof ResizeObserver !== 'undefined') {
      new ResizeObserver(resize).observe(container);
    } else {
      global.addEventListener('resize', resize);
    }
    resize();
    return chart;
  }

  global.LightweightCharts = {
    createChart,
    CrosshairMode: { Normal: 0 },
    isLocalFallback: true,
    version: '24.0-multipane',
  };
})(window);
