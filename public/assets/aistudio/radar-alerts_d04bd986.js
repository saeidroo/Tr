/**
 * Early-Move Radar Sound Alert + Browser Notification + In-App Toast Banner — V24.5
 * Triggers cleanly whenever Storm Radar discovers a fresh IGNITION_START or strong PRE_IGNITION
 * early-move opportunity (keyed strictly by symbol + direction so opposite directions alert separately).
 */
(() => {
  'use strict';

  const alertedEpisodes = new Map(); // key = "SYMBOL|PUMP" or "SYMBOL|DUMP" -> timestamp
  const COOLDOWN_MS = 30 * 60_000;   // don't spam same symbol+direction within 30 min
  let audioCtx = null;
  let initialScanHydrated = false;

  function isEnabled() {
    return window.ModulePower ? window.ModulePower.isEnabled('radarAlerts') : true;
  }

  function getAudioContext() {
    const Ctx = window.AudioContext || window.webkitAudioContext;
    if (!Ctx) return null;
    if (!audioCtx) audioCtx = new Ctx();
    if (audioCtx.state === 'suspended') {
      audioCtx.resume().catch(() => {});
    }
    return audioCtx;
  }

  function playChime(direction = 'PUMP') {
    try {
      const ctx = getAudioContext();
      if (!ctx) return false;
      const now = ctx.currentTime;
      const notes = direction === 'DUMP'
        ? [622.25, 493.88, 369.99] // descending crisp alert for Early Dump
        : [523.25, 659.25, 783.99]; // ascending crisp chime for Early Pump

      notes.forEach((freq, idx) => {
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = direction === 'DUMP' ? 'triangle' : 'sine';
        osc.frequency.setValueAtTime(freq, now + idx * 0.11);
        gain.gain.setValueAtTime(0.0001, now + idx * 0.11);
        gain.gain.exponentialRampToValueAtTime(0.16, now + idx * 0.11 + 0.025);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + idx * 0.11 + 0.24);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start(now + idx * 0.11);
        osc.stop(now + idx * 0.11 + 0.26);
      });
      return true;
    } catch {
      return false;
    }
  }

  function ensureToastStack() {
    let stack = document.getElementById('radarAlertToastStack');
    if (!stack) {
      stack = document.createElement('div');
      stack.id = 'radarAlertToastStack';
      stack.className = 'radar-toast-stack';
      stack.setAttribute('aria-live', 'polite');
      document.body.appendChild(stack);
    }
    return stack;
  }

  function showToast({ symbol, direction, score, stageFa, price, autopilotQualified }) {
    const stack = ensureToastStack();
    const isDump = direction === 'DUMP';
    const cleanSym = String(symbol || 'BTCUSDT').toUpperCase().replace(/[^A-Z0-9]/g, '');
    const tvHref = `https://www.tradingview.com/chart/?symbol=BINANCE:${encodeURIComponent(cleanSym)}`;

    const card = document.createElement('div');
    card.className = `radar-toast ${isDump ? 'is-dump' : 'is-pump'}`;
    card.innerHTML = `
      <div class="radar-toast-head">
        <strong>${isDump ? '🔴 هشدار اولِ دامپ' : '🟢 هشدار اولِ پامپ'} · ${cleanSym}</strong>
        <button type="button" class="radar-toast-close" aria-label="بستن">✕</button>
      </div>
      <div class="radar-toast-body">
        <span>${stageFa || 'استارت حرکت'} · امتیاز <b>${Math.round(Number(score || 0))}٪</b>${price ? ` · قیمت ${price}` : ''}</span>
        ${autopilotQualified ? '<span class="radar-toast-ap">🤖 تأیید دوگانه پروفسور + جنسیس (ارسال به اتوپایلوت)</span>' : ''}
      </div>
      <div class="radar-toast-actions">
        <a href="${tvHref}" target="_blank" rel="noopener noreferrer" class="radar-toast-link">TradingView ↗</a>
        <button type="button" class="radar-toast-analyze">تحلیل فوری</button>
      </div>
    `;

    card.querySelector('.radar-toast-close')?.addEventListener('click', () => card.remove());
    card.querySelector('.radar-toast-analyze')?.addEventListener('click', () => {
      const sel = document.getElementById('symbol');
      if (sel) {
        if (![...sel.options].some(o => o.value === cleanSym)) {
          const opt = document.createElement('option');
          opt.value = cleanSym;
          opt.textContent = cleanSym;
          sel.appendChild(opt);
        }
        sel.value = cleanSym;
      }
      document.getElementById('analyze')?.click();
      document.getElementById('marketWorkspace')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
      card.remove();
    });

    stack.prepend(card);
    while (stack.children.length > 4) stack.lastElementChild?.remove();
    setTimeout(() => { if (card.parentNode) card.remove(); }, 18000);
  }

  function sendBrowserNotification({ symbol, direction, score, stageFa }) {
    if (typeof Notification === 'undefined' || Notification.permission !== 'granted') return;
    try {
      const title = direction === 'DUMP'
        ? `🔴 اولِ حرکت دامپ: ${symbol} (${Math.round(score)}٪)`
        : `🟢 اولِ حرکت پامپ: ${symbol} (${Math.round(score)}٪)`;
      new Notification(title, {
        body: `${stageFa || 'شروع حرکت جدید در رادار طوفان'} — برای بررسی کلیک کنید.`,
        tag: `${symbol}_${direction}`,
      });
    } catch (_) {}
  }

  function handleScoutUpdate(st) {
    if (!st || !isEnabled()) return;
    if (window.ModulePower && !window.ModulePower.isEnabled('stormRadar')) return;

    const buckets = [
      ...(st.pre_pump || []),
      ...(st.pre_pump_building || []),
      ...(st.pre_dump || []),
      ...(st.early || []),
    ];

    const now = Date.now();
    const freshHits = [];
    for (const row of buckets) {
      if (!row || !row.symbol || row.exhausted) continue;
      const isPrime = row.ignition_stage === 'IGNITION_START' ||
        (row.ignition_stage === 'PRE_IGNITION' && Number(row.score || 0) >= 60);
      if (!isPrime) continue;
      const dir = row.direction === 'down' || row.direction_bucket === 'DUMP' ? 'DUMP' : 'PUMP';
      const key = `${row.symbol}|${dir}`;
      const lastTs = alertedEpisodes.get(key) || 0;
      if (now - lastTs < COOLDOWN_MS) continue;
      alertedEpisodes.set(key, now);
      freshHits.push({
        symbol: row.symbol,
        direction: dir,
        score: row.profit_focus_score ?? row.score ?? 0,
        stageFa: row.ignition_stage_fa || '🦅 اولِ حرکت',
        price: row.price,
        autopilotQualified: Boolean(row.autopilot_qualified),
      });
    }

    if (!freshHits.length) return;
    // On first page load, show at most top 1 alert toast quietly so user sees it immediately without noise spam;
    // on subsequent live scans, play full chime + browser notification for up to 2 freshest hits!
    const topHits = freshHits.slice(0, initialScanHydrated ? 2 : 1);
    for (const h of topHits) {
      showToast(h);
      if (initialScanHydrated) {
        playChime(h.direction);
        sendBrowserNotification(h);
      }
    }
    initialScanHydrated = true;
  }

  async function requestNotificationPermission() {
    if (typeof Notification === 'undefined') {
      showToast({ symbol: 'ALERT', direction: 'PUMP', score: 100, stageFa: 'صدای هشدار وب فعال است (مرورگر Notification ندارد)' });
      playChime('PUMP');
      return 'unsupported';
    }
    let perm = Notification.permission;
    if (perm === 'default') {
      try { perm = await Notification.requestPermission(); } catch (_) {}
    }
    playChime('PUMP');
    showToast({
      symbol: 'RADAR',
      direction: 'PUMP',
      score: 100,
      stageFa: perm === 'granted' ? '✅ صدای هشدار و نوتیفیکیشن مرورگر فعال شد' : '🔊 صدای هشدار داخلی فعال شد',
    });
    updateNotifButtonState();
    return perm;
  }

  function updateNotifButtonState() {
    const btn = document.getElementById('radarAlertPermBtn');
    if (!btn) return;
    const granted = typeof Notification !== 'undefined' && Notification.permission === 'granted';
    btn.textContent = granted ? '🔔 اعلان و صدا فعال (تست)' : '🔔 فعال‌سازی صدا و نوتیفیکیشن اول‌حرکت';
  }

  function init() {
    document.addEventListener('tekar:scout-state', (ev) => handleScoutUpdate(ev.detail));
    const btn = document.getElementById('radarAlertPermBtn');
    if (btn) btn.addEventListener('click', requestNotificationPermission);
    updateNotifButtonState();
  }

  window.RadarAlerts = {
    playChime,
    testSound: () => {
      playChime('PUMP');
      showToast({ symbol: 'BTCUSDT', direction: 'PUMP', score: 84, stageFa: '🦅 تست صدای هشدار اولِ حرکت (پامپ)' });
    },
    requestPermission: requestNotificationPermission,
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
