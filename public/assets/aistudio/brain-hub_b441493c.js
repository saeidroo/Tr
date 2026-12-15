/**
 * Unified 3-Brain Consensus Hub & AutoPilot Handoff Queue (V25.0)
 *
 * Connects all three core analytical brains with the calibrated 35% / 35% / 30% formula:
 *   - Professor TechnicalBrain (16 Engines + SMC/Wyckoff):       35%
 *   - Storm Genesis (64 Multi-Domain Lessons):                   35%
 *   - Universal Top-200 Historical Brain (2015–Present Charts):  30%
 *
 * Plus Early-Move Radar acts as an ignition bonus / anti-FOMO exhaustion veto layer.
 * Whenever BOTH Professor TechnicalBrain AND Storm Genesis 64 independently confirm
 * the same direction (without contradiction from Historical Brain / FOMO / News),
 * the signal is marked `autopilot_qualified = true` and automatically queued for AutoPilot.
 */

import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const DATA_DIR = path.join(__dirname, '..', 'data');
const QUEUE_FILE = path.join(DATA_DIR, 'brain_autopilot_queue.json');

export const BRAIN_WEIGHTS = Object.freeze({
  technical: 0.35,   // 35%
  genesis: 0.35,     // 35%
  historical: 0.30,  // 30%
});

export const BRAIN_WEIGHTS_PCT = Object.freeze({
  technical: 35,
  genesis: 35,
  historical: 30,
});

const QUEUE_TTL_MS = 2 * 60 * 60 * 1000; // 2 hours fresh window
const MAX_QUEUE_SIZE = 25;

let handoffQueue = [];
const listeners = new Set();

function clamp(v, lo, hi) {
  return Math.max(lo, Math.min(hi, v));
}

function round1(v) {
  return Number(Number(v || 0).toFixed(1));
}

function loadQueue() {
  try {
    if (!fs.existsSync(QUEUE_FILE)) return;
    const raw = JSON.parse(fs.readFileSync(QUEUE_FILE, 'utf8'));
    if (Array.isArray(raw)) {
      const cutoff = Date.now() - QUEUE_TTL_MS;
      handoffQueue = raw.filter(x => x && x.symbol && x.direction && (x.ts || 0) >= cutoff).slice(0, MAX_QUEUE_SIZE);
    }
  } catch (_) {}
}

function saveQueue() {
  try {
    fs.mkdirSync(DATA_DIR, { recursive: true });
    fs.writeFileSync(QUEUE_FILE, JSON.stringify(handoffQueue, null, 2), 'utf8');
  } catch (_) {}
}

loadQueue();

/**
 * Compute single canonical consensus score (0..100%) across:
 *   Professor Technical (35%) + Storm Genesis 64 (35%) + Top-200 Historical Brain 2015–Now (30%)
 *   + Early-Move Radar ignition bonus / exhaustion veto.
 */
export function computeUnifiedConsensus({
  symbol = 'BTCUSDT',
  timeframe = '1h',
  price = null,
  tb = null,
  genesis = null,
  historical = null,
  early = null,
  newsAlert = null,
  source = 'analysis',
} = {}) {
  const tbDir = tb?.direction || 'NEUTRAL';
  const genDir = genesis?.direction || 'NEUTRAL';
  const histDir = historical?.direction || 'NEUTRAL';
  const earlyDir = early ? (early.direction === 'up' ? 'LONG' : early.direction === 'down' ? 'SHORT' : 'NEUTRAL') : 'NEUTRAL';

  // Directional weighted voting across the 3 core brains
  const dirVotes = { LONG: 0, SHORT: 0 };
  if (tbDir === 'LONG' || tbDir === 'SHORT') dirVotes[tbDir] += BRAIN_WEIGHTS.technical;
  if (genDir === 'LONG' || genDir === 'SHORT') dirVotes[genDir] += BRAIN_WEIGHTS.genesis;
  if (histDir === 'LONG' || histDir === 'SHORT') dirVotes[histDir] += BRAIN_WEIGHTS.historical;

  let direction = 'NEUTRAL';
  if (tbDir === 'LONG' && genDir === 'LONG') direction = 'LONG';
  else if (tbDir === 'SHORT' && genDir === 'SHORT') direction = 'SHORT';
  else if (dirVotes.LONG >= 0.60 && dirVotes.SHORT === 0) direction = 'LONG';
  else if (dirVotes.SHORT >= 0.60 && dirVotes.LONG === 0) direction = 'SHORT';
  else if (dirVotes.LONG > dirVotes.SHORT && dirVotes.LONG >= 0.35 && dirVotes.SHORT === 0 && ((tb?.score || 0) >= 6.2 || (genesis?.genesis_score || 0) >= 6.2 || (historical?.score || 0) >= 6.4)) {
    direction = 'LONG';
  } else if (dirVotes.SHORT > dirVotes.LONG && dirVotes.SHORT >= 0.35 && dirVotes.LONG === 0 && ((tb?.score || 0) >= 6.2 || (genesis?.genesis_score || 0) >= 6.2 || (historical?.score || 0) >= 6.4)) {
    direction = 'SHORT';
  } else if (early?.early_ignition && !early?.exhausted && earlyDir !== 'NEUTRAL') {
    if (earlyDir === 'LONG' && tbDir !== 'SHORT' && genDir !== 'SHORT') direction = 'LONG';
    if (earlyDir === 'SHORT' && tbDir !== 'LONG' && genDir !== 'LONG') direction = 'SHORT';
  }

  // Normalized 0..100 component scores for the chosen direction
  const techRaw10 = direction === 'SHORT'
    ? (tb?.short_score ?? tb?.score ?? 5)
    : direction === 'LONG'
      ? (tb?.long_score ?? tb?.score ?? 5)
      : (tb?.score ?? 5);

  const genRaw10 = direction === 'SHORT'
    ? (genesis?.short_score ?? genesis?.genesis_score ?? 5)
    : direction === 'LONG'
      ? (genesis?.long_score ?? genesis?.genesis_score ?? 5)
      : (genesis?.genesis_score ?? 5);

  const histRaw10 = direction === 'SHORT'
    ? (historical?.short_score ?? historical?.score ?? 5)
    : direction === 'LONG'
      ? (historical?.long_score ?? historical?.score ?? 5)
      : (historical?.score ?? 5);

  const techPct = clamp(Number(techRaw10) * 10, 0, 100);
  const genesisPct = clamp(Number(genRaw10) * 10, 0, 100);
  const historicalPct = clamp(Number(histRaw10) * 10, 0, 100);
  const radarPct = early
    ? clamp(Number(direction === 'SHORT' ? early.dump_score : direction === 'LONG' ? early.pump_score : Math.max(early.pump_score || 50, early.dump_score || 50)), 0, 100)
    : 50;

  const techContrib = round1(techPct * BRAIN_WEIGHTS.technical);
  const genesisContrib = round1(genesisPct * BRAIN_WEIGHTS.genesis);
  const historicalContrib = round1(historicalPct * BRAIN_WEIGHTS.historical);

  let unified =
    techPct * BRAIN_WEIGHTS.technical +
    genesisPct * BRAIN_WEIGHTS.genesis +
    historicalPct * BRAIN_WEIGHTS.historical;

  const dualBrainAgreed = direction !== 'NEUTRAL' && tbDir === direction && genDir === direction;
  const triBrainAgreed = dualBrainAgreed && histDir === direction;
  const conflict = (tbDir === 'LONG' && genDir === 'SHORT') || (tbDir === 'SHORT' && genDir === 'LONG');
  const histConflict = direction !== 'NEUTRAL' && histDir !== 'NEUTRAL' && histDir !== direction && (historical?.score || 0) >= 6.4;
  const earlyAligned = Boolean(early?.early_ignition && !early?.exhausted && earlyDir === direction);
  const exhausted = Boolean(early?.exhausted);
  const newsBlocked = Boolean(newsAlert?.block_trading && direction === 'LONG');

  const modifiers = [];
  if (triBrainAgreed) {
    unified += 7.0;
    modifiers.push('توافق سه‌گانه کامل (تکنیکال + جنسیس ۶۴ + تاریخچه ۲۰۰ ارز) (+7%)');
  } else if (dualBrainAgreed) {
    unified += 4.5;
    modifiers.push('توافق دوگانه پروفسور تکنیکال و جنسیس ۶۴ (+4.5%)');
  }
  if (conflict) {
    unified -= 14.0;
    modifiers.push('تضاد جهت بین تکنیکال و جنسیس (−14%)');
  }
  if (histConflict) {
    unified -= 7.5;
    modifiers.push('هشدار خلاف‌جهت مغز حافظه تاریخی ۲۰۰ ارز (−7.5%)');
  }
  if (earlyAligned) {
    unified += 4.0;
    modifiers.push('استارت اول حرکت رادار هم‌جهت (+4%)');
  }
  if (tb?.setup_grade === 'A+' || tb?.setup_grade === 'A') {
    unified += 2.5;
    modifiers.push(`گرید ستاپ ${tb.setup_grade} (+2.5%)`);
  }
  if (exhausted) {
    unified -= 16.0;
    modifiers.push('هشدار فرسودگی/فومو (−16%)');
  }
  if (newsBlocked) {
    unified -= 16.0;
    modifiers.push('ریسک خبر منفی شدید (−16%)');
  }

  const unifiedScore = round1(clamp(unified, 5, 99));

  const autopilotQualified = Boolean(
    dualBrainAgreed &&
    !conflict &&
    !histConflict &&
    !exhausted &&
    !newsBlocked &&
    (tb?.score || 0) >= 6.3 &&
    (genesis?.genesis_score || 0) >= 5.9 &&
    unifiedScore >= 68 &&
    tb?.setup_grade !== 'D'
  );

  const verdictFa = autopilotQualified
    ? (triBrainAgreed
      ? (direction === 'LONG'
        ? 'تأیید سه‌گانه ممتاز (تکنیکال + جنسیس + تاریخچه ۲۰۰ ارز — صعودی · معرفی به اتوپایلوت)'
        : 'تأیید سه‌گانه ممتاز (تکنیکال + جنسیس + تاریخچه ۲۰۰ ارز — نزولی · معرفی به اتوپایلوت)')
      : (direction === 'LONG'
        ? 'تأیید دوگانه پروفسور + جنسیس (صعودی ممتاز — معرفی به اتوپایلوت)'
        : 'تأیید دوگانه پروفسور + جنسیس (نزولی ممتاز — معرفی به اتوپایلوت)'))
    : conflict
      ? 'اختلاف جهت بین مغز تکنیکال و جنسیس — احتیاط / عدم ورود'
      : exhausted
        ? 'حرکت فرسوده (ریسک فومو) — ورود توصیه نمی‌شود'
        : direction === 'LONG'
          ? 'تمایل صعودی (در انتظار هم‌گرایی قوی‌تر سه مغز)'
          : direction === 'SHORT'
            ? 'تمایل نزولی (در انتظار هم‌گرایی قوی‌تر سه مغز)'
            : 'خنثی — منتظر شکست و هم‌گرایی سه مغز';

  return {
    symbol: String(symbol).toUpperCase(),
    timeframe,
    price: Number(price) || null,
    direction,
    unified_score: unifiedScore,
    weights_pct: { ...BRAIN_WEIGHTS_PCT },
    components: {
      technical_pct: round1(techPct),
      genesis_pct: round1(genesisPct),
      historical_pct: round1(historicalPct),
      radar_pct: round1(radarPct),
      technical_contrib: techContrib,
      genesis_contrib: genesisContrib,
      historical_contrib: historicalContrib,
      technical_score_10: tb?.score ?? null,
      technical_grade: tb?.setup_grade ?? '—',
      technical_direction: tbDir,
      genesis_score_10: genesis?.genesis_score ?? null,
      genesis_direction: genDir,
      genesis_verdict_fa: genesis?.verdict_fa ?? '—',
      historical_score_10: historical?.score ?? null,
      historical_direction: histDir,
      historical_summary_fa: historical?.summary_fa ?? '—',
      historical_regime_fa: historical?.regime_match?.regime_label_fa ?? null,
      radar_stage: early?.ignition_stage ?? null,
      radar_stage_fa: early?.ignition_stage_fa ?? '—',
      exhausted,
    },
    dual_brain_agreed: dualBrainAgreed,
    tri_brain_agreed: triBrainAgreed,
    conflict,
    historical_conflict: histConflict,
    news_blocked: newsBlocked,
    autopilot_qualified: autopilotQualified,
    modifiers_fa: modifiers,
    verdict_fa: verdictFa,
    source,
    ts: Date.now(),
  };
}

/**
 * Push a confirmed opportunity directly to AutoPilot's priority queue.
 * Keyed by `symbol|direction` so PUMP/LONG and DUMP/SHORT episodes never overwrite each other.
 */
export function pushBrainHandoff(consensus) {
  if (!consensus || !consensus.autopilot_qualified || !consensus.symbol) return null;
  if (consensus.direction !== 'LONG' && consensus.direction !== 'SHORT') return null;

  const now = Date.now();
  const cutoff = now - QUEUE_TTL_MS;
  handoffQueue = handoffQueue.filter(x => (x.ts || 0) >= cutoff);

  const key = `${consensus.symbol}|${consensus.direction}`;
  const existingIdx = handoffQueue.findIndex(x => `${x.symbol}|${x.direction}` === key);

  const item = {
    id: `${key}|${now}`,
    key,
    symbol: consensus.symbol,
    timeframe: consensus.timeframe || '1h',
    direction: consensus.direction,
    price: consensus.price,
    unified_score: consensus.unified_score,
    technical_score: consensus.components?.technical_score_10 ?? null,
    technical_grade: consensus.components?.technical_grade ?? '—',
    genesis_score: consensus.components?.genesis_score_10 ?? null,
    historical_score: consensus.components?.historical_score_10 ?? null,
    tri_brain_agreed: Boolean(consensus.tri_brain_agreed),
    radar_stage_fa: consensus.components?.radar_stage_fa ?? '—',
    verdict_fa: consensus.verdict_fa,
    source: consensus.source || 'brain_hub',
    ts: now,
    consumed_by_autopilot: false,
  };

  if (existingIdx >= 0) {
    handoffQueue[existingIdx] = {
      ...handoffQueue[existingIdx],
      ...item,
      consumed_by_autopilot: handoffQueue[existingIdx].consumed_by_autopilot && (now - handoffQueue[existingIdx].ts < 15 * 60_000),
    };
  } else {
    handoffQueue.unshift(item);
  }

  handoffQueue.sort((a, b) => (b.unified_score - a.unified_score) || (b.ts - a.ts));
  if (handoffQueue.length > MAX_QUEUE_SIZE) handoffQueue.length = MAX_QUEUE_SIZE;
  saveQueue();

  for (const fn of listeners) {
    try { fn(item); } catch (_) {}
  }
  return item;
}

export function getBrainHandoffQueue() {
  const cutoff = Date.now() - QUEUE_TTL_MS;
  handoffQueue = handoffQueue.filter(x => (x.ts || 0) >= cutoff);
  return handoffQueue;
}

export function markHandoffConsumed(symbol, direction) {
  const key = `${String(symbol).toUpperCase()}|${String(direction).toUpperCase()}`;
  const found = handoffQueue.find(x => x.key === key);
  if (found) {
    found.consumed_by_autopilot = true;
    found.consumed_at = Date.now();
    saveQueue();
  }
}

export function registerAutopilotHandoffListener(fn) {
  if (typeof fn === 'function') listeners.add(fn);
}
