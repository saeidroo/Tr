/**
 * Goal-Driven Autonomous AutoPilot Engine (V24.0)
 *
 * Designed specifically for target-profit autonomous execution:
 *   Example: Capital = $100, Target Profit = $10 (+10%)
 *   AutoPilot autonomously combines:
 *     1) Professor-Level TechnicalBrain (16 Engines + SMC OB/FVG/Wyckoff)
 *     2) Storm Genesis (64-Lesson Multi-Domain Brain)
 *     3) Early-Move Radar (10-Feature Ignition Engine — blocks exhausted FOMO)
 *     4) Live News & Sentiment Risk Guard
 *   Manages sizing, structural ATR SL, Break-Even shift, 50% TP1 partial lock,
 *   trailing stop, drawdown protection, and auto-stops cleanly once the USD profit goal is achieved.
 */

import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { fetchCandles, fetchLiveQuote, fetchNewsImpact } from './market-data.js';
import { evaluateTechnicalBrain } from './indicators.js';
import { evaluateGenesis64 } from './genesis-engine.js';
import { evaluateHistoricalBrain } from './historical-brain.js';
import { evaluateEarlyMoveCandidate } from './radar-learning.js';
import { getScoutState } from './scout-engine.js';
import {
  computeUnifiedConsensus,
  getBrainHandoffQueue,
  markHandoffConsumed,
  registerAutopilotHandoffListener,
} from './brain-hub.js';
import {
  dispatchOrderIntent,
  getConnectorsStatus,
} from './execution-connectors.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const DATA_DIR = path.join(__dirname, '..', 'data');
const STATE_FILE = path.join(DATA_DIR, 'autopilot_state.json');

const FEE_RATE = 0.0008; // 0.08% taker/slippage per side

function clamp(v, lo, hi) {
  return Math.max(lo, Math.min(hi, v));
}

function round2(v) {
  return Number(Number(v || 0).toFixed(2));
}

function defaultState() {
  return {
    version: 'autopilot-goal-v24',
    running: false,
    status: 'IDLE', // IDLE | RUNNING | TARGET_REACHED | DRAWDOWN_PAUSED | STOPPED
    status_fa: 'آماده شروع — هدف سود و سرمایه را تنظیم کن',
    config: {
      capital_usd: 100,
      target_profit_usd: 10,
      max_drawdown_pct: 6,
      risk_per_trade_pct: 1.8,
      max_open_positions: 3,
      leverage: 2,
      market_mode: 'both', // 'both' | 'long_only'
      timeframe: '1h',
      min_confluence_score: 64,
      scan_interval_sec: 30,
    },
    balance_usd: 100,
    equity_usd: 100,
    realized_pnl_usd: 0,
    unrealized_pnl_usd: 0,
    peak_equity_usd: 100,
    drawdown_pct: 0,
    goal_progress_pct: 0,
    stats: {
      total_trades: 0,
      wins: 0,
      losses: 0,
      win_rate_pct: null,
      profit_factor: null,
      gross_profit_usd: 0,
      gross_loss_usd: 0,
      scans_completed: 0,
    },
    open_positions: [],
    closed_trades: [],
    last_candidates: [],
    decision_log: [],
    equity_curve: [{ ts: Date.now(), equity: 100 }],
    started_at: null,
    last_scan_at: null,
    goal_reached_at: null,
  };
}

let state = defaultState();
let tickTimer = null;
let tickInProgress = false;

// Load persisted state on boot
try {
  if (fs.existsSync(STATE_FILE)) {
    const raw = JSON.parse(fs.readFileSync(STATE_FILE, 'utf8'));
    if (raw && raw.config) {
      state = {
        ...defaultState(),
        ...raw,
        config: { ...defaultState().config, ...raw.config },
        stats: { ...defaultState().stats, ...(raw.stats || {}) },
        running: false, // require explicit start after server reboot
        status: raw.status === 'RUNNING' ? 'STOPPED' : (raw.status || 'IDLE'),
      };
      if (state.status === 'STOPPED') {
        state.status_fa = 'متوقف (پس از راه‌اندازی مجدد سرور — برای ادامه «شروع اتوپایلوت» را بزنید)';
      }
    }
  }
} catch (_) {}

function persistState() {
  try {
    if (!fs.existsSync(DATA_DIR)) fs.mkdirSync(DATA_DIR, { recursive: true });
    fs.writeFileSync(STATE_FILE, JSON.stringify(state, null, 2), 'utf8');
  } catch (_) {}
}

function addLog(type, messageFa) {
  state.decision_log.unshift({
    ts: Date.now(),
    type, // 'info' | 'entry' | 'manage' | 'win' | 'loss' | 'goal' | 'warn'
    message_fa: messageFa,
  });
  if (state.decision_log.length > 60) state.decision_log.length = 60;
}

function recomputeEquity() {
  let unrealized = 0;
  let usedMargin = 0;
  for (const pos of state.open_positions) {
    const dir = pos.side === 'LONG' ? 1 : -1;
    const priceDiffPct = pos.entry_price > 0 ? ((pos.current_price - pos.entry_price) / pos.entry_price) * dir : 0;
    const grossPnl = pos.notional_usd * priceDiffPct;
    const estCloseFee = pos.notional_usd * FEE_RATE;
    pos.unrealized_pnl_usd = round2(grossPnl - estCloseFee);
    pos.unrealized_pnl_pct = round2(priceDiffPct * 100 * pos.leverage);
    unrealized += pos.unrealized_pnl_usd;
    usedMargin += pos.margin_usd;
  }

  state.unrealized_pnl_usd = round2(unrealized);
  state.used_margin_usd = round2(usedMargin);
  state.equity_usd = round2(state.balance_usd + state.unrealized_pnl_usd);
  if (state.equity_usd > state.peak_equity_usd) state.peak_equity_usd = state.equity_usd;
  state.drawdown_pct = state.peak_equity_usd > 0
    ? round2(Math.max(0, ((state.peak_equity_usd - state.equity_usd) / state.peak_equity_usd) * 100))
    : 0;

  const totalPnl = state.equity_usd - state.config.capital_usd;
  const target = Math.max(0.5, Number(state.config.target_profit_usd) || 10);
  state.total_pnl_usd = round2(totalPnl);
  state.goal_progress_pct = round2(clamp((totalPnl / target) * 100, -100, 150));

  const lastPt = state.equity_curve[state.equity_curve.length - 1];
  if (!lastPt || Math.abs(lastPt.equity - state.equity_usd) >= 0.05 || Date.now() - lastPt.ts > 60_000) {
    state.equity_curve.push({ ts: Date.now(), equity: state.equity_usd });
    if (state.equity_curve.length > 120) state.equity_curve.shift();
  }
}

function closePositionInternal(posId, exitPrice, reasonFa) {
  const idx = state.open_positions.findIndex(p => p.id === posId);
  if (idx < 0) return null;
  const pos = state.open_positions[idx];
  const px = Number(exitPrice) || pos.current_price || pos.entry_price;
  const dir = pos.side === 'LONG' ? 1 : -1;
  const movePct = pos.entry_price > 0 ? ((px - pos.entry_price) / pos.entry_price) * dir : 0;
  const grossPnl = pos.notional_usd * movePct;
  const feeUsd = pos.notional_usd * FEE_RATE;
  const netPnl = round2(grossPnl - feeUsd);

  state.balance_usd = round2(state.balance_usd + netPnl);
  state.realized_pnl_usd = round2(state.realized_pnl_usd + netPnl);
  state.open_positions.splice(idx, 1);

  state.stats.total_trades += 1;
  if (netPnl >= 0) {
    state.stats.wins += 1;
    state.stats.gross_profit_usd = round2(state.stats.gross_profit_usd + netPnl);
  } else {
    state.stats.losses += 1;
    state.stats.gross_loss_usd = round2(state.stats.gross_loss_usd + Math.abs(netPnl));
  }
  state.stats.win_rate_pct = state.stats.total_trades > 0
    ? round2((state.stats.wins / state.stats.total_trades) * 100)
    : null;
  state.stats.profit_factor = state.stats.gross_loss_usd > 0
    ? round2(state.stats.gross_profit_usd / state.stats.gross_loss_usd)
    : (state.stats.gross_profit_usd > 0 ? 9.9 : null);

  const closed = {
    ...pos,
    exit_price: px,
    closed_at: Date.now(),
    pnl_usd: round2(netPnl + (pos.partial_realized_usd || 0)),
    pnl_pct: round2(movePct * 100 * pos.leverage),
    close_reason_fa: reasonFa,
  };
  state.closed_trades.unshift(closed);
  if (state.closed_trades.length > 80) state.closed_trades.length = 80;

  addLog(netPnl >= 0 ? 'win' : 'loss',
    `بستن ${pos.symbol} (${pos.side}) با ${netPnl >= 0 ? '+' : ''}$${netPnl} · دلیل: ${reasonFa}`);
  void dispatchOrderIntent({
    action: 'CLOSE',
    position_id: pos.id,
    symbol: pos.symbol,
    side: pos.side,
    entry_price: px,
    sl_price: pos.sl_price,
    tp1_price: pos.tp1_price,
    tp2_price: pos.tp2_price,
    notional_usd: pos.notional_usd,
    leverage: pos.leverage,
    confluence: pos.confluence,
    rationale_fa: reasonFa,
  }).catch(() => {});
  recomputeEquity();
  persistState();
  return closed;
}

/**
 * Evaluate a single symbol with all 4 brains (Professor Technical 16 + Genesis 64 + Radar 10F + News)
 * to decide if AutoPilot should open a trade.
 */
async function evaluateAutopilotCandidate(symbol, timeframe, btcBars, btcCloseMap, newsAlert) {
  const batch = await fetchCandles(symbol, timeframe, 180, 'auto');
  const bars = batch.closed_bars?.length >= 60 ? batch.closed_bars : batch.bars;
  if (!bars || bars.length < 60) return null;

  const tb = evaluateTechnicalBrain(bars, batch.source_label);
  const genesis = evaluateGenesis64({ symbol, timeframe, candleBatch: batch, btcBars, newsAlert, feedErrors: [] });
  const historical = evaluateHistoricalBrain(bars, btcCloseMap, symbol, timeframe);
  const early = evaluateEarlyMoveCandidate(bars, btcCloseMap);

  const unified = computeUnifiedConsensus({
    symbol,
    timeframe,
    price: batch.price,
    tb,
    genesis,
    historical,
    early,
    newsAlert,
    source: 'autopilot',
  });

  let side = unified.direction === 'LONG' || unified.direction === 'SHORT' ? unified.direction : null;
  if (state.config.market_mode === 'long_only' && side === 'SHORT') side = null;

  const confluence = unified.unified_score;
  const earlyScoreSide = early ? (side === 'SHORT' ? early.dump_score : early.pump_score) : 50;

  const price = batch.price;
  const plan = tb.trade_plan || {};
  const atrVal = Math.max(price * 0.006, (plan.entry && plan.sl) ? Math.abs(plan.entry - plan.sl) / 1.5 : price * 0.015);
  const sl = side === 'SHORT'
    ? Math.max(price * 1.009, Math.min(price * 1.045, plan.sl && plan.sl > price ? plan.sl : price + atrVal * 1.6))
    : Math.min(price * 0.991, Math.max(price * 0.955, plan.sl && plan.sl < price ? plan.sl : price - atrVal * 1.6));
  const riskDist = Math.abs(price - sl);
  const tp1 = side === 'SHORT' ? price - riskDist * 1.55 : price + riskDist * 1.55;
  const tp2 = side === 'SHORT' ? price - riskDist * 2.75 : price + riskDist * 2.75;
  const tp3 = side === 'SHORT' ? price - riskDist * 4.0 : price + riskDist * 4.0;

  // Entry requires unified consensus >= threshold AND zero conflict/exhaustion; dual-brain qualified gets top priority!
  const eligible = Boolean(
    side &&
    !unified.conflict &&
    !unified.news_blocked &&
    (unified.autopilot_qualified || confluence >= state.config.min_confluence_score) &&
    !early?.exhausted &&
    tb.setup_grade !== 'D'
  );

  const rationaleParts = [
    unified.tri_brain_agreed ? '🏆 توافق سه‌گانه کامل (تکنیکال + جنسیس + تاریخچه ۲۰۰ ارز)' : (unified.dual_brain_agreed ? '✅ تأیید هم‌زمان پروفسور + جنسیس' : null),
    `تکنیکال (۳۵٪): ${tb.score}/۱۰ (${tb.setup_grade})`,
    `جنسیس ۶۴ (۳۵٪): ${genesis.genesis_score}/۱۰ (${genesis.verdict_fa})`,
    `تاریخچه ۲۰۰ ارز (۳۰٪): ${historical.score}/۱۰ (${historical.direction})`,
    early ? `رادار: ${early.ignition_stage_fa} (${earlyScoreSide}٪)` : null,
  ].filter(Boolean);

  return {
    symbol,
    side,
    price,
    sl,
    tp1,
    tp2,
    tp3,
    atr: atrVal,
    confluence,
    eligible,
    dual_brain_agreed: unified.dual_brain_agreed,
    tri_brain_agreed: unified.tri_brain_agreed,
    autopilot_qualified: unified.autopilot_qualified,
    tech_score: tb.score,
    tech_grade: tb.setup_grade,
    tech_direction: tb.direction,
    genesis_score: genesis.genesis_score,
    genesis_verdict_fa: genesis.verdict_fa,
    genesis_opinion_fa: genesis.opinion_fa,
    historical_score: historical.score,
    historical_direction: historical.direction,
    early_stage_fa: early?.ignition_stage_fa || '—',
    exhausted: Boolean(early?.exhausted),
    rationale_fa: rationaleParts.join(' | '),
    source_label: batch.source_label,
  };
}

/**
 * Run one full AutoPilot tick:
 *  1) Update live prices on open positions, execute SL / Break-Even / TP1 partial / Trailing / TP2
 *  2) Check Goal-Reached ($target profit achieved!) or Max-Drawdown shield
 *  3) Scan Radar + Leaders with Professor Technical + Genesis 64 + Early-Move and open best setups
 */
export async function runAutopilotTick(forceOpenScan = false) {
  if (tickInProgress) return getAutopilotState();
  tickInProgress = true;

  try {
    state.last_scan_at = Date.now();
    state.stats.scans_completed += 1;

    // 1) Mark-to-market & manage all open positions
    for (const pos of [...state.open_positions]) {
      try {
        const q = await fetchLiveQuote(pos.symbol, 'spot', 'auto');
        if (q?.price > 0) pos.current_price = q.price;
      } catch (_) {}

      const px = pos.current_price;
      const isLong = pos.side === 'LONG';

      // Track peak favorable price for trailing stop
      if (isLong && px > (pos.best_price || pos.entry_price)) pos.best_price = px;
      if (!isLong && px < (pos.best_price || pos.entry_price)) pos.best_price = px;

      // Check Stop-Loss / Trailing Stop hit
      if ((isLong && px <= pos.sl_price) || (!isLong && px >= pos.sl_price)) {
        closePositionInternal(pos.id, px, pos.breakeven_armed ? 'فعال‌شدن تریلینگ / ریسک‌فری' : 'لمس حد ضرر ساختاری (SL)');
        continue;
      }

      // Check full TP2 hit
      if ((isLong && px >= pos.tp2_price) || (!isLong && px <= pos.tp2_price)) {
        closePositionInternal(pos.id, px, 'رسیدن کامل به هدف سود نهایی (TP2)');
        continue;
      }

      // Check TP1 hit -> take 50% partial profit + arm trailing stop at break-even+
      if (!pos.tp1_hit && ((isLong && px >= pos.tp1_price) || (!isLong && px <= pos.tp1_price))) {
        const halfNotional = pos.notional_usd * 0.5;
        const movePct = Math.abs(px - pos.entry_price) / pos.entry_price;
        const partialNet = round2(halfNotional * movePct - halfNotional * FEE_RATE);
        state.balance_usd = round2(state.balance_usd + partialNet);
        state.realized_pnl_usd = round2(state.realized_pnl_usd + partialNet);
        pos.partial_realized_usd = round2((pos.partial_realized_usd || 0) + partialNet);
        pos.notional_usd = round2(pos.notional_usd * 0.5);
        pos.margin_usd = round2(pos.margin_usd * 0.5);
        pos.tp1_hit = true;
        pos.breakeven_armed = true;
        pos.sl_price = isLong ? pos.entry_price * 1.002 : pos.entry_price * 0.998;
        addLog('manage', `🎯 سیو سود ۵۰٪ در TP1 برای ${pos.symbol} (+$${partialNet}) و انتقال حد ضرر به نقطه ورود (ریسک‌فری)`);
      }

      // Dynamic Break-Even once price moves >= 60% of the way to TP1
      if (!pos.breakeven_armed) {
        const distToTp1 = Math.abs(pos.tp1_price - pos.entry_price);
        const progress = isLong ? (px - pos.entry_price) : (pos.entry_price - px);
        if (distToTp1 > 0 && progress >= distToTp1 * 0.62) {
          pos.breakeven_armed = true;
          pos.sl_price = isLong ? pos.entry_price * 1.0015 : pos.entry_price * 0.9985;
          addLog('manage', `🛡 معامله ${pos.symbol} ریسک‌فری شد (SL منتقل شد به نقطه ورود)`);
        }
      }

      // Trailing stop after TP1
      if (pos.tp1_hit && pos.atr > 0) {
        const trail = isLong ? pos.best_price - pos.atr * 1.15 : pos.best_price + pos.atr * 1.15;
        if (isLong && trail > pos.sl_price) pos.sl_price = trail;
        if (!isLong && trail < pos.sl_price) pos.sl_price = trail;
      }
    }

    recomputeEquity();

    // 2) Check Profit Goal Achievement! (e.g., $100 -> $110 = +$10 reached!)
    const netTotalPnl = state.equity_usd - state.config.capital_usd;
    if (state.running && netTotalPnl >= state.config.target_profit_usd) {
      for (const pos of [...state.open_positions]) {
        closePositionInternal(pos.id, pos.current_price, `🏆 تحقق هدف سود +$${state.config.target_profit_usd}`);
      }
      recomputeEquity();
      state.running = false;
      state.status = 'TARGET_REACHED';
      state.goal_reached_at = Date.now();
      state.status_fa = `🏆 هدف سود +$${state.config.target_profit_usd} روی سرمایه $${state.config.capital_usd} محقق شد! (موجودی نهایی: $${state.equity_usd})`;
      addLog('goal', state.status_fa);
      stopLoopTimer();
      persistState();
      return getAutopilotState();
    }

    // 3) Check Max Drawdown Capital Shield
    if (state.running && state.drawdown_pct >= state.config.max_drawdown_pct) {
      for (const pos of [...state.open_positions]) {
        closePositionInternal(pos.id, pos.current_price, `🛑 محافظ افت سرمایه (${state.config.max_drawdown_pct}٪)`);
      }
      recomputeEquity();
      state.running = false;
      state.status = 'DRAWDOWN_PAUSED';
      state.status_fa = `🛑 اتوپایلوت توسط محافظ افت سرمایه (${state.drawdown_pct}٪) متوقف شد تا اصل سرمایه حفظ شود.`;
      addLog('warn', state.status_fa);
      stopLoopTimer();
      persistState();
      return getAutopilotState();
    }

    // 4) Scan for new entries if running (or user clicked manual scan)
    if (state.running || forceOpenScan) {
      const scout = await getScoutState(false).catch(() => null);
      const scoutRows = [
        ...(scout?.pre_pump_building || []),
        ...(scout?.pre_pump || []),
        ...(scout?.pre_dump || []),
        ...(scout?.early || []),
      ];

      const symbolSet = new Set();
      // 1) PRIORITY: Coins explicitly confirmed by BOTH Professor TechnicalBrain + Storm Genesis 64!
      const brainQueue = getBrainHandoffQueue();
      for (const h of brainQueue) {
        if (h?.symbol) symbolSet.add(h.symbol);
        if (symbolSet.size >= 5) break;
      }
      // 2) Early-move Radar candidates
      for (const r of scoutRows) {
        if (r?.symbol && !r.exhausted) symbolSet.add(r.symbol);
        if (symbolSet.size >= 8) break;
      }
      // 3) Top liquid majors fallback
      for (const major of ['BTCUSDT', 'ETHUSDT', 'SOLUSDT', 'BNBUSDT', 'XRPUSDT', 'DOGEUSDT', 'SUIUSDT', 'LINKUSDT']) {
        if (symbolSet.size >= 11) break;
        symbolSet.add(major);
      }

      const [btcBatch, marketNews] = await Promise.all([
        fetchCandles('BTCUSDT', state.config.timeframe, 180, 'auto').catch(() => null),
        fetchNewsImpact('BTCUSDT').catch(() => null),
      ]);
      const btcBars = btcBatch?.closed_bars || btcBatch?.bars || [];
      const btcCloseMap = new Map(btcBars.map(b => [b.open_time_ms, b.close]));

      const evaluated = [];
      for (const sym of symbolSet) {
        try {
          const ev = await evaluateAutopilotCandidate(sym, state.config.timeframe, btcBars, btcCloseMap, marketNews);
          if (ev) evaluated.push(ev);
        } catch (_) {}
      }

      evaluated.sort((a, b) => b.confluence - a.confluence);
      state.last_candidates = evaluated.slice(0, 8);

      // Open trades only when AutoPilot is actively RUNNING and slots are available
      if (state.running) {
        const openSymbols = new Set(state.open_positions.map(p => p.symbol));
        const remainingGoalUsd = Math.max(1, state.config.target_profit_usd - netTotalPnl);

        for (const cand of evaluated) {
          if (state.open_positions.length >= state.config.max_open_positions) break;
          if (!cand.eligible || openSymbols.has(cand.symbol)) continue;

          // Goal-aware position sizing:
          const slDistPct = Math.abs(cand.price - cand.sl) / cand.price;
          if (slDistPct <= 0.002) continue;

          const baseRiskUsd = (state.equity_usd * state.config.risk_per_trade_pct) / 100;
          const pacedRiskUsd = Math.min(baseRiskUsd, Math.max(0.75, remainingGoalUsd * 0.42));
          const maxNotionalPerTrade = (state.equity_usd * state.config.leverage) / Math.max(1.4, state.config.max_open_positions * 0.85);
          const freeMargin = Math.max(0, state.balance_usd - (state.used_margin_usd || 0));
          const desiredNotional = Math.min(pacedRiskUsd / slDistPct, maxNotionalPerTrade, freeMargin * state.config.leverage * 0.85);
          const marginUsd = round2(desiredNotional / state.config.leverage);

          if (marginUsd < Math.max(4, state.config.capital_usd * 0.05)) continue;

          // Smart TP2 pacing: if remaining profit goal is small, cap TP2 so it locks target cleanly
          let tp2 = cand.tp2;
          const projTp2Usd = desiredNotional * (Math.abs(tp2 - cand.price) / cand.price);
          if (projTp2Usd > remainingGoalUsd * 1.15 && remainingGoalUsd > 0) {
            const neededMovePct = (remainingGoalUsd * 1.08) / desiredNotional;
            if (neededMovePct >= slDistPct * 1.15) {
              tp2 = cand.side === 'LONG' ? cand.price * (1 + neededMovePct) : cand.price * (1 - neededMovePct);
            }
          }

          // Deduct entry fee immediately from balance
          const entryFee = round2(desiredNotional * FEE_RATE);
          state.balance_usd = round2(state.balance_usd - entryFee);
          state.realized_pnl_usd = round2(state.realized_pnl_usd - entryFee);

          const pos = {
            id: `AP-${Date.now()}-${Math.floor(Math.random() * 900 + 100)}`,
            symbol: cand.symbol,
            side: cand.side,
            opened_at: Date.now(),
            entry_price: cand.price,
            current_price: cand.price,
            best_price: cand.price,
            sl_price: cand.sl,
            tp1_price: cand.tp1,
            tp2_price: tp2,
            tp3_price: cand.tp3,
            atr: cand.atr,
            leverage: state.config.leverage,
            margin_usd: marginUsd,
            notional_usd: round2(desiredNotional),
            unrealized_pnl_usd: -entryFee,
            unrealized_pnl_pct: 0,
            partial_realized_usd: 0,
            tp1_hit: false,
            breakeven_armed: false,
            confluence: cand.confluence,
            tech_score: cand.tech_score,
            tech_grade: cand.tech_grade,
            genesis_score: cand.genesis_score,
            genesis_verdict_fa: cand.genesis_verdict_fa,
            early_stage_fa: cand.early_stage_fa,
            rationale_fa: cand.rationale_fa,
            source_label: cand.source_label,
          };

          state.open_positions.push(pos);
          openSymbols.add(cand.symbol);
          markHandoffConsumed(cand.symbol, cand.side);
          void dispatchOrderIntent({
            action: 'OPEN',
            position_id: pos.id,
            symbol: pos.symbol,
            side: pos.side,
            entry_price: pos.entry_price,
            sl_price: pos.sl_price,
            tp1_price: pos.tp1_price,
            tp2_price: pos.tp2_price,
            notional_usd: pos.notional_usd,
            leverage: pos.leverage,
            confluence: pos.confluence,
            rationale_fa: pos.rationale_fa,
          }).catch(() => {});
          addLog('entry',
            `🤖 ورود خودکار ${cand.side} روی ${cand.symbol} @ ${cand.price} · مارجین $${marginUsd} (${state.config.leverage}x) · اجماع ${cand.confluence}٪ (${cand.rationale_fa})`);
        }
      }

      if (state.running) {
        state.status = 'RUNNING';
        state.status_fa = `فعال · هدف: +$${state.config.target_profit_usd} از $${state.config.capital_usd} (${state.goal_progress_pct}٪ تکمیل) · ${state.open_positions.length} پوزیشن باز`;
      }
    }

    recomputeEquity();
    persistState();
    return getAutopilotState();
  } finally {
    tickInProgress = false;
  }
}

function stopLoopTimer() {
  if (tickTimer) {
    clearInterval(tickTimer);
    tickTimer = null;
  }
}

function startLoopTimer() {
  stopLoopTimer();
  const intervalMs = Math.max(15_000, Math.min(120_000, (Number(state.config.scan_interval_sec) || 30) * 1000));
  tickTimer = setInterval(() => {
    if (state.running) {
      runAutopilotTick(false).catch(() => {});
    }
  }, intervalMs);
}

export function updateAutopilotConfig(patch = {}) {
  const nextCapital = Number(patch.capital_usd);
  const nextTarget = Number(patch.target_profit_usd);
  const nextDd = Number(patch.max_drawdown_pct);
  const nextRisk = Number(patch.risk_per_trade_pct);
  const nextMaxPos = Number(patch.max_open_positions);
  const nextLev = Number(patch.leverage);
  const nextConf = Number(patch.min_confluence_score);

  const capitalChanged = Number.isFinite(nextCapital) && nextCapital >= 10 && nextCapital !== state.config.capital_usd;
  if (Number.isFinite(nextCapital) && nextCapital >= 10) state.config.capital_usd = round2(nextCapital);
  if (Number.isFinite(nextTarget) && nextTarget >= 0.5) state.config.target_profit_usd = round2(nextTarget);
  if (Number.isFinite(nextDd) && nextDd >= 1 && nextDd <= 50) state.config.max_drawdown_pct = round2(nextDd);
  if (Number.isFinite(nextRisk) && nextRisk >= 0.3 && nextRisk <= 10) state.config.risk_per_trade_pct = round2(nextRisk);
  if (Number.isFinite(nextMaxPos) && nextMaxPos >= 1 && nextMaxPos <= 6) state.config.max_open_positions = Math.round(nextMaxPos);
  if (Number.isFinite(nextLev) && nextLev >= 1 && nextLev <= 10) state.config.leverage = Math.round(nextLev);
  if (Number.isFinite(nextConf) && nextConf >= 50 && nextConf <= 92) state.config.min_confluence_score = Math.round(nextConf);
  if (patch.market_mode === 'both' || patch.market_mode === 'long_only') state.config.market_mode = patch.market_mode;
  if (['15m', '1h', '4h'].includes(patch.timeframe)) state.config.timeframe = patch.timeframe;

  // If no trades yet and capital changed, sync starting balance cleanly
  if (capitalChanged && state.open_positions.length === 0 && state.closed_trades.length === 0) {
    state.balance_usd = state.config.capital_usd;
    state.equity_usd = state.config.capital_usd;
    state.peak_equity_usd = state.config.capital_usd;
    state.equity_curve = [{ ts: Date.now(), equity: state.config.capital_usd }];
  }

  recomputeEquity();
  persistState();
  return getAutopilotState();
}

export async function startAutopilot(configPatch = {}) {
  updateAutopilotConfig(configPatch);
  if (state.status === 'TARGET_REACHED' || state.status === 'DRAWDOWN_PAUSED') {
    // Allow starting a fresh cycle cleanly if previous goal was reached
    state.balance_usd = state.config.capital_usd;
    state.equity_usd = state.config.capital_usd;
    state.peak_equity_usd = state.config.capital_usd;
    state.realized_pnl_usd = 0;
    state.unrealized_pnl_usd = 0;
    state.goal_reached_at = null;
    state.equity_curve = [{ ts: Date.now(), equity: state.config.capital_usd }];
  }
  state.running = true;
  state.status = 'RUNNING';
  state.started_at = state.started_at || Date.now();
  state.status_fa = `🤖 اتوپایلوت فعال شد · هدف: کسب +$${state.config.target_profit_usd} سود روی سرمایه $${state.config.capital_usd}`;
  addLog('info', state.status_fa);
  startLoopTimer();
  persistState();
  // Fire immediate first scan asynchronously or await fast scan
  await runAutopilotTick(false).catch(() => {});
  return getAutopilotState();
}

export function stopAutopilot() {
  state.running = false;
  stopLoopTimer();
  state.status = 'STOPPED';
  state.status_fa = 'اتوپایلوت توسط کاربر متوقف شد (پوزیشن‌های باز حفظ شده‌اند).';
  addLog('info', state.status_fa);
  persistState();
  return getAutopilotState();
}

export async function closeAutopilotPosition(posId) {
  const pos = state.open_positions.find(p => p.id === posId);
  if (!pos) return { ok: false, error: 'پوزیشن پیدا نشد', state: getAutopilotState() };
  let px = pos.current_price;
  try {
    const q = await fetchLiveQuote(pos.symbol, 'spot', 'auto');
    if (q?.price > 0) px = q.price;
  } catch (_) {}
  const closed = closePositionInternal(posId, px, 'بستن دستی توسط کاربر');
  return { ok: true, closed, state: getAutopilotState() };
}

export function resetAutopilot(configPatch = {}) {
  stopLoopTimer();
  const prevCfg = { ...state.config, ...configPatch };
  state = defaultState();
  updateAutopilotConfig(prevCfg);
  state.balance_usd = state.config.capital_usd;
  state.equity_usd = state.config.capital_usd;
  state.peak_equity_usd = state.config.capital_usd;
  state.equity_curve = [{ ts: Date.now(), equity: state.config.capital_usd }];
  addLog('info', `ریست کامل جلسه اتوپایلوت با سرمایه $${state.config.capital_usd} و هدف سود +$${state.config.target_profit_usd}`);
  persistState();
  return getAutopilotState();
}

// Auto-react whenever BOTH TechnicalBrain & Genesis 64 confirm a high-score coin!
registerAutopilotHandoffListener((item) => {
  addLog('info', `🧠 معرفی مستقیم مغزها به اتوپایلوت: ${item.symbol} (${item.direction}) · اجماع ${item.unified_score}٪ (تکنیکال ${item.technical_score}/۱۰ + جنسیس ${item.genesis_score}/۱۰)`);
  persistState();
  if (state.running && !tickInProgress && state.open_positions.length < state.config.max_open_positions) {
    setTimeout(() => {
      if (state.running && !tickInProgress) runAutopilotTick(false).catch(() => {});
    }, 1500);
  }
});

export function getAutopilotState() {
  recomputeEquity();
  const targetPct = state.config.capital_usd > 0
    ? round2((state.config.target_profit_usd / state.config.capital_usd) * 100)
    : 10;
  const conn = getConnectorsStatus();
  return {
    ...state,
    target_equity_usd: round2(state.config.capital_usd + state.config.target_profit_usd),
    target_profit_pct: targetPct,
    remaining_profit_usd: round2(Math.max(0, state.config.target_profit_usd - (state.equity_usd - state.config.capital_usd))),
    real_orders_enabled: conn.live_execution_env_enabled,
    active_connector: conn.active_connector,
    connectors_status: conn,
    brain_handoff_queue: getBrainHandoffQueue().slice(0, 12),
    execution_mode_fa: conn.active_connector === 'simulation'
      ? 'موتور اجرای خودکار هوشمند (شبیه‌سازی با قیمت زنده ۶ صرافی · آماده اتصال به صرافی و متاتریدر)'
      : `کانکتور انتخاب‌شده: ${conn.active_connector.toUpperCase()} (${conn.live_execution_env_enabled ? 'اجرای زنده فعال' : 'حالت تست امن Dry-Run'})`,
  };
}
