/* Goal-Driven Autonomous AutoPilot UI Controller (V24.0) */
(() => {
  'use strict';
  const $ = id => document.getElementById(id);
  const esc = s => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
  const num = (v, d = 2) => (v == null || !Number.isFinite(Number(v)) ? '—' : Number(v).toLocaleString('en-US', { maximumFractionDigits: d }));
  const fmtPrice = v => {
    const n = Number(v);
    if (!Number.isFinite(n)) return '—';
    const d = Math.abs(n) >= 100 ? 2 : Math.abs(n) >= 1 ? 4 : Math.abs(n) >= 0.01 ? 6 : 8;
    return n.toLocaleString('en-US', { maximumFractionDigits: d });
  };
  const tvUrl = sym => {
    const clean = String(sym || 'BTCUSDT').toUpperCase().replace(/PERP$/i, '').replace(/[^A-Z0-9]/g, '');
    return `https://www.tradingview.com/chart/?symbol=BINANCE:${encodeURIComponent(clean.endsWith('USDT') ? clean : `${clean}USDT`)}`;
  };

  let pollTimer = null;
  let inputsSyncedOnce = false;

  function readFormConfig() {
    return {
      capital_usd: Number($('apCapital')?.value || 100),
      target_profit_usd: Number($('apTargetProfit')?.value || 10),
      max_drawdown_pct: Number($('apMaxDrawdown')?.value || 6),
      risk_per_trade_pct: Number($('apRiskPerTrade')?.value || 1.8),
      max_open_positions: Number($('apMaxPositions')?.value || 3),
      leverage: Number($('apLeverage')?.value || 2),
      market_mode: $('apMarketMode')?.value || 'both',
      timeframe: $('apTimeframe')?.value || '1h',
      min_confluence_score: Number($('apMinConfluence')?.value || 64),
    };
  }

  function renderState(st) {
    if (!st) return;
    const cfg = st.config || {};

    if (!inputsSyncedOnce) {
      inputsSyncedOnce = true;
      if ($('apCapital')) $('apCapital').value = cfg.capital_usd ?? 100;
      if ($('apTargetProfit')) $('apTargetProfit').value = cfg.target_profit_usd ?? 10;
      if ($('apMaxDrawdown')) $('apMaxDrawdown').value = cfg.max_drawdown_pct ?? 6;
      if ($('apRiskPerTrade')) $('apRiskPerTrade').value = cfg.risk_per_trade_pct ?? 1.8;
      if ($('apMaxPositions')) $('apMaxPositions').value = cfg.max_open_positions ?? 3;
      if ($('apLeverage')) $('apLeverage').value = cfg.leverage ?? 2;
      if ($('apMarketMode')) $('apMarketMode').value = cfg.market_mode || 'both';
      if ($('apTimeframe')) $('apTimeframe').value = cfg.timeframe || '1h';
      if ($('apMinConfluence')) $('apMinConfluence').value = cfg.min_confluence_score ?? 64;
    }

    const badge = $('apStatusBadge');
    if (badge) {
      badge.textContent = st.status === 'RUNNING' ? '🤖 فعال و در حال رصد'
        : st.status === 'TARGET_REACHED' ? '🏆 هدف سود محقق شد'
        : st.status === 'DRAWDOWN_PAUSED' ? '🛑 محافظ افت فعال شد'
        : st.status === 'STOPPED' ? '⏸ متوقف'
        : 'آماده شروع';
      badge.dataset.state = st.status === 'RUNNING' ? 'online' : st.status === 'TARGET_REACHED' ? 'online' : 'pending';
    }
    if ($('apStatusLine')) $('apStatusLine').textContent = st.status_fa || '—';

    const startBtn = $('apStartBtn');
    const stopBtn = $('apStopBtn');
    if (startBtn) startBtn.disabled = Boolean(st.running);
    if (stopBtn) stopBtn.disabled = !st.running;

    // KPIs
    const totalPnl = Number(st.total_pnl_usd ?? (st.equity_usd - cfg.capital_usd));
    if ($('apEquityVal')) $('apEquityVal').textContent = `$${num(st.equity_usd, 2)}`;
    if ($('apGoalTargetVal')) $('apGoalTargetVal').textContent = `$${num(st.target_equity_usd, 2)} (+$${num(cfg.target_profit_usd, 2)} / ${num(st.target_profit_pct, 1)}٪)`;
    if ($('apTotalPnlVal')) {
      $('apTotalPnlVal').textContent = `${totalPnl >= 0 ? '+' : ''}$${num(totalPnl, 2)}`;
      $('apTotalPnlVal').className = totalPnl >= 0 ? 'up' : 'down';
    }
    if ($('apRemainingVal')) $('apRemainingVal').textContent = `$${num(st.remaining_profit_usd, 2)}`;
    if ($('apDrawdownVal')) $('apDrawdownVal').textContent = `${num(st.drawdown_pct, 2)}٪ / ${num(cfg.max_drawdown_pct, 1)}٪`;
    if ($('apWinRateVal')) {
      const s = st.stats || {};
      $('apWinRateVal').textContent = s.win_rate_pct != null ? `${num(s.win_rate_pct, 1)}٪ (${s.wins}W/${s.losses}L)` : '—';
    }

    // Progress bar
    const prog = Math.max(0, Math.min(100, Number(st.goal_progress_pct || 0)));
    if ($('apGoalBar')) $('apGoalBar').style.width = `${prog}%`;
    if ($('apGoalPctText')) $('apGoalPctText').textContent = `${num(st.goal_progress_pct, 1)}٪ از هدف سود +$${num(cfg.target_profit_usd, 2)}`;

    // Open Positions table
    const openBody = $('apOpenPositionsBody');
    if (openBody) {
      const open = Array.isArray(st.open_positions) ? st.open_positions : [];
      if (!open.length) {
        openBody.innerHTML = '<tr><td colspan="9" class="note">در حال حاضر پوزیشن بازی وجود ندارد. با فعال‌کردن اتوپایلوت، پس از اجماع پروفسور تکنیکال + جنسیس + رادار وارد معامله می‌شود.</td></tr>';
      } else {
        openBody.innerHTML = open.map(p => {
          const pnlCls = (p.unrealized_pnl_usd || 0) >= 0 ? 'up' : 'down';
          const sideCls = p.side === 'LONG' ? 'up' : 'down';
          return `<tr>
            <td><a class="tv-spot-link" href="${tvUrl(p.symbol)}" target="_blank" rel="noopener noreferrer"><strong>${esc(p.symbol)}</strong><span class="tv-ext-icon">TV ↗</span></a></td>
            <td class="${sideCls}"><b>${esc(p.side)} ${p.leverage}x</b>${p.breakeven_armed ? '<small style="display:block;color:#38bdf8">🛡 ریسک‌فری</small>' : ''}</td>
            <td class="mono">${fmtPrice(p.entry_price)}</td>
            <td class="mono">${fmtPrice(p.current_price)}</td>
            <td class="mono">$${num(p.margin_usd, 2)} <small>($${num(p.notional_usd, 1)})</small></td>
            <td class="mono"><span class="up">TP1: ${fmtPrice(p.tp1_price)}</span><br><span class="up">TP2: ${fmtPrice(p.tp2_price)}</span><br><span class="down">SL: ${fmtPrice(p.sl_price)}</span></td>
            <td class="${pnlCls} mono"><b>${p.unrealized_pnl_usd >= 0 ? '+' : ''}$${num(p.unrealized_pnl_usd, 2)}</b><small style="display:block">${p.unrealized_pnl_pct >= 0 ? '+' : ''}${num(p.unrealized_pnl_pct, 2)}٪</small></td>
            <td><small>${esc(p.rationale_fa)}</small></td>
            <td><button type="button" class="learn ap-close-btn" data-pos-id="${esc(p.id)}">بستن</button></td>
          </tr>`;
        }).join('');
        openBody.querySelectorAll('.ap-close-btn').forEach(btn => {
          btn.addEventListener('click', () => closePosition(btn.dataset.posId));
        });
      }
    }

    // Evaluated Candidates Table (transparency: why AutoPilot picked or skipped each coin!)
    const candBody = $('apCandidatesBody');
    if (candBody) {
      const cands = Array.isArray(st.last_candidates) ? st.last_candidates : [];
      if (!cands.length) {
        candBody.innerHTML = '<tr><td colspan="7" class="note">پس از اولین اسکن اتوپایلوت، لیست ارزهای بررسی‌شده توسط پروفسور تکنیکال + جنسیس + رادار اینجا نمایش داده می‌شود.</td></tr>';
      } else {
        candBody.innerHTML = cands.map(c => {
          const sideCls = c.side === 'LONG' ? 'up' : c.side === 'SHORT' ? 'down' : '';
          return `<tr>
            <td><a class="tv-spot-link" href="${tvUrl(c.symbol)}" target="_blank" rel="noopener noreferrer"><strong>${esc(c.symbol)}</strong><span class="tv-ext-icon">TV ↗</span></a></td>
            <td class="${sideCls}"><b>${esc(c.side || 'خنثی')}</b></td>
            <td class="mono"><b>${num(c.confluence, 1)}٪</b></td>
            <td class="mono">${num(c.tech_score, 2)}/10 (${esc(c.tech_grade || '—')})</td>
            <td class="mono">${num(c.genesis_score, 2)}/10 · تاریخچه: ${num(c.historical_score, 1)}/10</td>
            <td>${esc(c.early_stage_fa || '—')}</td>
            <td>${c.eligible ? '<span class="up">✅ واجد شرایط ورود</span>' : c.exhausted ? '<span class="down">⛔ فرسوده (فومو)</span>' : '<span class="note">⏳ زیر آستانه اجماع</span>'}</td>
          </tr>`;
        }).join('');
      }
    }

    // Closed Trades History
    const histBody = $('apClosedTradesBody');
    if (histBody) {
      const closed = Array.isArray(st.closed_trades) ? st.closed_trades : [];
      if (!closed.length) {
        histBody.innerHTML = '<tr><td colspan="6" class="note">هنوز معامله بسته‌شده‌ای در این جلسه ثبت نشده است.</td></tr>';
      } else {
        histBody.innerHTML = closed.slice(0, 15).map(t => {
          const pnlCls = (t.pnl_usd || 0) >= 0 ? 'up' : 'down';
          return `<tr>
            <td><strong>${esc(t.symbol)}</strong> (${esc(t.side)})</td>
            <td class="mono">${fmtPrice(t.entry_price)} → ${fmtPrice(t.exit_price)}</td>
            <td class="${pnlCls} mono"><b>${t.pnl_usd >= 0 ? '+' : ''}$${num(t.pnl_usd, 2)}</b></td>
            <td class="${pnlCls} mono">${t.pnl_pct >= 0 ? '+' : ''}${num(t.pnl_pct, 2)}٪</td>
            <td><small>${esc(t.close_reason_fa)}</small></td>
            <td class="mono"><small>${new Date(t.closed_at).toLocaleTimeString('fa-IR')}</small></td>
          </tr>`;
        }).join('');
      }
    }

    // Dual-Brain Confirmed Handoff Queue
    const qBody = $('apBrainQueueBody');
    if (qBody) {
      const queue = Array.isArray(st.brain_handoff_queue) ? st.brain_handoff_queue : [];
      if (!queue.length) {
        qBody.innerHTML = '<tr><td colspan="8" class="note">در انتظار تأیید هم‌زمان پروفسور تکنیکال (۳۵٪) + جنسیس ۶۴ (۳۵٪) + حافظه تاریخی ۲۰۰ ارز (۳۰٪) با اجماع ≥۶۸٪…</td></tr>';
      } else {
        qBody.innerHTML = queue.map(q => {
          const dirCls = q.direction === 'LONG' ? 'up' : 'down';
          return `<tr>
            <td><a class="tv-spot-link" href="${tvUrl(q.symbol)}" target="_blank" rel="noopener noreferrer"><strong>${esc(q.symbol)}</strong><span class="tv-ext-icon">TV ↗</span></a></td>
            <td class="${dirCls}"><b>${esc(q.direction)}</b></td>
            <td class="mono"><b>${num(q.unified_score, 1)}٪</b></td>
            <td class="mono">${num(q.technical_score, 2)}/10 (${esc(q.technical_grade || '—')})</td>
            <td class="mono">${num(q.genesis_score, 2)}/10</td>
            <td class="mono">${num(q.historical_score, 1)}/10</td>
            <td>${esc(q.radar_stage_fa || '—')}</td>
            <td>${q.consumed_by_autopilot ? '<span class="up">✅ تحویل به اتوپایلوت</span>' : '<span class="up">🚀 در صف اولویت ورود</span>'}</td>
          </tr>`;
        }).join('');
      }
    }

    // Exchange & MetaTrader Connectors Status
    const conn = st.connectors_status;
    if (conn) {
      const sel = $('apConnectorSelect');
      if (sel && document.activeElement !== sel && conn.active_connector) {
        sel.value = conn.active_connector;
      }
      const activeObj = (conn.connectors || []).find(c => c.id === conn.active_connector);
      if ($('apConnectorStatusLine') && activeObj) {
        const lastT = activeObj.last_test ? ` · آخرین تست: ${activeObj.last_test.message_fa}` : '';
        $('apConnectorStatusLine').textContent = `کانکتور فعال: ${activeObj.name} — وضعیت: ${activeObj.mode_badge_fa}${lastT}`;
      }
      if ($('apConnectorSafetyNote') && conn.safety_note_fa) {
        $('apConnectorSafetyNote').textContent = conn.safety_note_fa;
      }
    }

    // Decision Log
    const logBox = $('apDecisionLog');
    if (logBox) {
      const logs = Array.isArray(st.decision_log) ? st.decision_log : [];
      if (!logs.length) {
        logBox.innerHTML = '<div class="note">گزارش تصمیم‌های لحظه‌ای اتوپایلوت اینجا ثبت می‌شود.</div>';
      } else {
        logBox.innerHTML = logs.slice(0, 14).map(l =>
          `<div class="ap-log-item ap-log-${esc(l.type || 'info')}"><span class="mono">${new Date(l.ts).toLocaleTimeString('fa-IR')}</span><span>${esc(l.message_fa)}</span></div>`
        ).join('');
      }
    }
  }

  async function fetchState() {
    if (window.ModulePower && !window.ModulePower.isEnabled('autopilot')) return;
    try {
      const r = await fetch('/api/autopilot/state');
      if (!r.ok) return;
      renderState(await r.json());
    } catch (_) {}
  }

  async function selectConnector() {
    const sel = $('apConnectorSelect');
    if (!sel) return;
    try {
      const r = await fetch('/api/autopilot/connectors/select', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ connector: sel.value }),
      });
      if (r.ok) await fetchState();
    } catch (_) {}
  }

  async function testSelectedConnector() {
    const sel = $('apConnectorSelect');
    const btn = $('apConnectorTestBtn');
    const line = $('apConnectorStatusLine');
    const id = sel?.value || 'simulation';
    if (btn) { btn.disabled = true; btn.textContent = '⏳ در حال تست…'; }
    try {
      const r = await fetch('/api/autopilot/connectors/test', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ connector: id }),
      });
      const data = await r.json();
      if (line) line.textContent = data.message_fa || data.error || 'تست انجام شد.';
    } catch (e) {
      if (line) line.textContent = `خطا در تست اتصال: ${e.message || e}`;
    } finally {
      if (btn) { btn.disabled = false; btn.textContent = '🔍 تست اتصال کانکتور'; }
    }
  }

  async function startAp() {
    const btn = $('apStartBtn');
    if (btn) { btn.disabled = true; btn.textContent = '⏳ در حال اسکن مغزها و فعال‌سازی…'; }
    try {
      const r = await fetch('/api/autopilot/start', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(readFormConfig()),
      });
      const data = await r.json();
      renderState(data);
    } catch (e) {
      if ($('apStatusLine')) $('apStatusLine').textContent = `خطا در شروع اتوپایلوت: ${e.message || e}`;
    } finally {
      if (btn) btn.textContent = '🚀 شروع اتوپایلوت هوشمند';
    }
  }

  async function stopAp() {
    try {
      const r = await fetch('/api/autopilot/stop', { method: 'POST' });
      renderState(await r.json());
    } catch (_) {}
  }

  async function scanNow() {
    const btn = $('apScanNowBtn');
    if (btn) { btn.disabled = true; btn.textContent = '⏳ در حال اسکن…'; }
    try {
      // Save config first, then run tick
      await fetch('/api/autopilot/config', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(readFormConfig()),
      });
      const r = await fetch('/api/autopilot/tick', { method: 'POST' });
      renderState(await r.json());
    } catch (_) {
    } finally {
      if (btn) { btn.disabled = false; btn.textContent = '🔍 اسکن و بررسی فوری بازار'; }
    }
  }

  async function resetAp() {
    try {
      const r = await fetch('/api/autopilot/reset', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(readFormConfig()),
      });
      renderState(await r.json());
    } catch (_) {}
  }

  async function closePosition(posId) {
    try {
      const r = await fetch('/api/autopilot/close-position', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id: posId }),
      });
      const data = await r.json();
      renderState(data.state || data);
    } catch (_) {}
  }

  function wirePresets() {
    document.querySelectorAll('[data-ap-preset]').forEach(btn => {
      btn.addEventListener('click', () => {
        const cap = Number(btn.dataset.cap || 100);
        const target = Number(btn.dataset.target || 10);
        const lev = Number(btn.dataset.lev || 2);
        if ($('apCapital')) $('apCapital').value = cap;
        if ($('apTargetProfit')) $('apTargetProfit').value = target;
        if ($('apLeverage')) $('apLeverage').value = lev;
      });
    });
  }

  function init() {
    if (!$('autopilotPanel')) return;
    $('apStartBtn')?.addEventListener('click', startAp);
    $('apStopBtn')?.addEventListener('click', stopAp);
    $('apScanNowBtn')?.addEventListener('click', scanNow);
    $('apResetBtn')?.addEventListener('click', resetAp);
    $('apConnectorSelect')?.addEventListener('change', selectConnector);
    $('apConnectorTestBtn')?.addEventListener('click', testSelectedConnector);
    wirePresets();
    fetchState();
    if (!pollTimer) pollTimer = setInterval(fetchState, 8000);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
