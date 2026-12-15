/**
 * Storm Radar Early-Move Pump/Dump Detection & Historical Self-Learning Engine (V3 — 10-Feature Ignition Edition).
 *
 * Explicit Transparent Learning Formula:
 *   z = w0 + w1*x_volAccel + w2*x_squeeze + w3*x_pressure + w4*x_freshness
 *          + w5*x_rsBtc + w6*x_vwapAnchor + w7*x_sweepReclaim
 *          + w8*x_baseCoil + w9*x_ignitionImpulse - |w10|*x_exhaustion
 *   P_early = 1 / (1 + exp(-z))
 *   RadarScore = 100 * P_early
 *
 * Walk-Forward Regularized Logistic Update (70% Train / 30% Out-of-Sample Holdout):
 *   w_i <- (1 - lambda) * w_i + eta * (1/N) * sum((y_k - sigmoid(z_k)) * x_{k,i})
 *
 * 4-Stage Early-Ignition Classifier:
 *  - PRE_IGNITION    (فشردگی قبل از انفجار — زیر نظر فوری)
 *  - IGNITION_START  (لحظه شروع حرکت 🦅 — بهترین نقطه ورود اولیه)
 *  - CONTINUATION    (ادامه حرکت سالم)
 *  - EXHAUSTED       (فرسوده / خطر فومو — ورود دیرهنگام)
 */

import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { fetchCandles, fetchLiveQuote } from './market-data.js';
import { ema, rsi, atr, sma } from './indicators.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const DATA_DIR = path.join(__dirname, '..', 'data');
const STATE_FILE = path.join(DATA_DIR, 'radar_learning_state.json');
export const RADAR_MODELS_DIR = path.join(__dirname, '..', 'models', 'radar');
const RADAR_MODEL_FILE = path.join(RADAR_MODELS_DIR, 'radar_weights_v4.model.json');
const RADAR_LEDGER_FILE = path.join(RADAR_MODELS_DIR, 'radar_episodes_ledger.json');
export const RADAR_MODEL_SCHEMA = 'radar_early_move_v4';

export const TOP_100_CRYPTO_SYMBOLS = [
  'BTCUSDT', 'ETHUSDT', 'BNBUSDT', 'SOLUSDT', 'XRPUSDT', 'ADAUSDT', 'DOGEUSDT', 'TRXUSDT', 'AVAXUSDT', 'TONUSDT',
  'LINKUSDT', 'DOTUSDT', 'LTCUSDT', 'BCHUSDT', 'XLMUSDT', 'ETCUSDT', 'UNIUSDT', 'ATOMUSDT', 'ICPUSDT', 'FILUSDT',
  'APTUSDT', 'ARBUSDT', 'OPUSDT', 'NEARUSDT', 'VETUSDT', 'HBARUSDT', 'INJUSDT', 'SUIUSDT', 'IMXUSDT', 'GRTUSDT',
  'AAVEUSDT', 'MKRUSDT', 'ALGOUSDT', 'QNTUSDT', 'EGLDUSDT', 'SANDUSDT', 'MANAUSDT', 'AXSUSDT', 'THETAUSDT', 'XTZUSDT',
  'EOSUSDT', 'FLOWUSDT', 'CHZUSDT', 'NEOUSDT', 'KAVAUSDT', 'SNXUSDT', 'CRVUSDT', 'COMPUSDT', 'ZECUSDT', 'DASHUSDT',
  'ENJUSDT', 'BATUSDT', 'ZILUSDT', 'IOTAUSDT', 'ONTUSDT', 'QTUMUSDT', 'ICXUSDT', 'WAVESUSDT', 'ANKRUSDT', 'ONEUSDT',
  'HOTUSDT', 'IOSTUSDT', 'RVNUSDT', 'SUSHIUSDT', '1INCHUSDT', 'YFIUSDT', 'UMAUSDT', 'LRCUSDT', 'STORJUSDT', 'SKLUSDT',
  'CELRUSDT', 'COTIUSDT', 'OCEANUSDT', 'FETUSDT', 'RENDERUSDT', 'RUNEUSDT', 'GALAUSDT', 'APEUSDT', 'GMTUSDT', 'LDOUSDT',
  'STXUSDT', 'CFXUSDT', 'PEPEUSDT', 'SHIBUSDT', 'FLOKIUSDT', 'BONKUSDT', 'WIFUSDT', 'SEIUSDT', 'TIAUSDT', 'JUPUSDT',
  'PYTHUSDT', 'WLDUSDT', 'ORDIUSDT', 'DYDXUSDT', 'GMXUSDT', 'PENDLEUSDT', 'ENAUSDT', 'ONDOUSDT', 'TAOUSDT', 'CAKEUSDT',
];

export const FEATURE_META = [
  { key: 'vol_accel', symbol: 'x₁', name_fa: 'شتاب حجم لحظه‌ای', desc_fa: 'نسبت حجم ۳ کندل اخیر به میانگین ۲۰ کندل (انفجار حجم اولیه)' },
  { key: 'squeeze_release', symbol: 'x₂', name_fa: 'رهاسازی فشردگی نوسان', desc_fa: 'فشردگی باند بولینگر (Squeeze) و آغاز شکست اولیه' },
  { key: 'orderflow_pressure', symbol: 'x₃', name_fa: 'فشار خرید/فروش کندلی', desc_fa: 'موقعیت بسته‌شدن کندل در دامنه و تداوم کندل‌های هم‌جهت' },
  { key: 'breakout_freshness', symbol: 'x₄', name_fa: 'تازگی شکست (اول حرکت)', desc_fa: 'عبور تازه (کندل ۱ تا ۲) از سقف/کف ۱۲ کندلی پیش از کشیده‌شدن قیمت' },
  { key: 'rs_vs_btc', symbol: 'x₅', name_fa: 'قدرت نسبی نسبت به BTC', desc_fa: 'جدایی زودهنگام ارز نسبت به بیت‌کوین در ۴ و ۱۲ کندل اخیر' },
  { key: 'vwap_anchor', symbol: 'x₆', name_fa: 'فاصله ایمن از VWAP/EMA20', desc_fa: 'نزدیکی قیمت به نقطه پرتاب VWAP و EMA20 (بدون جا ماندن)' },
  { key: 'sweep_reclaim', symbol: 'x₇', name_fa: 'جمع‌آوری نقدینگی و بازپس‌گیری', desc_fa: 'سایه شکار استاپ و بازگشت قدرتمند به جهت اصلی حرکت' },
  { key: 'base_coil_pressure', symbol: 'x₈', name_fa: 'فشردگی کف/سقف (Quiet Coil)', desc_fa: 'کف‌های بالاتر پشت مقاومت (یا سقف‌های پایین‌تر روی حمایت) پس از خشکی حجم' },
  { key: 'ignition_bar_impulse', symbol: 'x₉', name_fa: 'کندل استارت اولِ حرکت', desc_fa: 'بدنه قدرتمند (>۵۵٪) همزمان با جهش ناگهانی حجم نسبت به ۵ کندل آرام قبلی' },
  { key: 'exhaustion_penalty', symbol: 'x₁₀', name_fa: 'جریمه فرسودگی (حرکت دیرهنگام)', desc_fa: 'کسر شدید امتیاز برای ارزهایی که >۲٫۲ ATR از EMA20 دور شده‌اند یا اشباع‌اند' },
];

const DEFAULT_WEIGHTS = {
  pump: {
    bias: -0.55,
    vol_accel: 1.10,
    squeeze_release: 0.95,
    orderflow_pressure: 0.95,
    breakout_freshness: 1.30,
    rs_vs_btc: 0.85,
    vwap_anchor: 0.72,
    sweep_reclaim: 0.80,
    base_coil_pressure: 1.15,
    ignition_bar_impulse: 1.25,
    exhaustion_penalty: -1.65,
  },
  dump: {
    bias: -0.55,
    vol_accel: 1.10,
    squeeze_release: 0.95,
    orderflow_pressure: 0.95,
    breakout_freshness: 1.30,
    rs_vs_btc: 0.85,
    vwap_anchor: 0.72,
    sweep_reclaim: 0.80,
    base_coil_pressure: 1.15,
    ignition_bar_impulse: 1.25,
    exhaustion_penalty: -1.65,
  },
};

function sigmoid(z) {
  if (z > 20) return 1;
  if (z < -20) return 0;
  return 1 / (1 + Math.exp(-z));
}

function clamp(v, lo, hi) {
  return Math.max(lo, Math.min(hi, v));
}

let state = {
  schema_version: RADAR_MODEL_SCHEMA,
  version: 'radar-early-learner-v4-10f-top100',
  trained: false,
  training_running: false,
  training_progress: 0,
  training_stage: 'آماده آموزش از تاریخچه (۱۰ ویژگی اولِ حرکت + یادگیری روزانه)',
  last_trained_at: null,
  last_daily_learn_at: null,
  history_span: { earliest_year: null, latest_year: null, mode: null },
  total_candles_processed: 0,
  total_symbols_trained: 0,
  custom_datasets_trained: [],
  weights: structuredClone(DEFAULT_WEIGHTS),
  feature_lift: { pump: {}, dump: {} },
  metrics: {
    pump: { train_samples: 0, oos_samples: 0, oos_precision: null, oos_hit_rate: null, oos_avg_net_return_pct: null, oos_profit_factor: null, brier_score: null, baseline_rate: null },
    dump: { train_samples: 0, oos_samples: 0, oos_precision: null, oos_hit_rate: null, oos_avg_net_return_pct: null, oos_profit_factor: null, brier_score: null, baseline_rate: null },
  },
  recent_episodes: [],
  training_history: [],
};

// Direction-keyed Radar Introductions Ledger (PUMP & DUMP are tracked completely separately!)
let ledger = {
  schema_version: 'radar_episodes_ledger_v4',
  updated_at: null,
  last_daily_learn_at: null,
  by_direction: {
    PUMP: [],
    DUMP: [],
  },
  stats_by_direction: {
    PUMP: { total: 0, open: 0, resolved: 0, wins: 0, losses: 0, win_rate_pct: null, avg_return_pct: null, daily_updates: 0 },
    DUMP: { total: 0, open: 0, resolved: 0, wins: 0, losses: 0, win_rate_pct: null, avg_return_pct: null, daily_updates: 0 },
  },
};

function ensureRadarDirs() {
  try { fs.mkdirSync(DATA_DIR, { recursive: true }); } catch (_) {}
  try { fs.mkdirSync(RADAR_MODELS_DIR, { recursive: true }); } catch (_) {}
}

// Load persisted radar model (prefer /models/radar/radar_weights_v4.model.json, fallback to legacy data/radar_learning_state.json)
try {
  const srcFile = fs.existsSync(RADAR_MODEL_FILE) ? RADAR_MODEL_FILE : (fs.existsSync(STATE_FILE) ? STATE_FILE : null);
  if (srcFile) {
    const raw = JSON.parse(fs.readFileSync(srcFile, 'utf8'));
    if (raw && raw.weights?.pump && raw.weights?.dump) {
      state = {
        ...state,
        ...raw,
        schema_version: RADAR_MODEL_SCHEMA,
        weights: {
          pump: { ...DEFAULT_WEIGHTS.pump, ...raw.weights.pump },
          dump: { ...DEFAULT_WEIGHTS.dump, ...raw.weights.dump },
        },
        training_running: false,
      };
    }
  }
} catch (_) {}

// Load persisted direction-keyed episodes ledger
try {
  if (fs.existsSync(RADAR_LEDGER_FILE)) {
    const rawL = JSON.parse(fs.readFileSync(RADAR_LEDGER_FILE, 'utf8'));
    if (rawL && rawL.by_direction) {
      ledger = {
        ...ledger,
        ...rawL,
        by_direction: {
          PUMP: Array.isArray(rawL.by_direction.PUMP) ? rawL.by_direction.PUMP : [],
          DUMP: Array.isArray(rawL.by_direction.DUMP) ? rawL.by_direction.DUMP : [],
        },
        stats_by_direction: {
          PUMP: { ...ledger.stats_by_direction.PUMP, ...(rawL.stats_by_direction?.PUMP || {}) },
          DUMP: { ...ledger.stats_by_direction.DUMP, ...(rawL.stats_by_direction?.DUMP || {}) },
        },
      };
    }
  }
} catch (_) {}

function persistState() {
  ensureRadarDirs();
  const payload = JSON.stringify({ ...state, schema_version: RADAR_MODEL_SCHEMA }, null, 2);
  try { fs.writeFileSync(STATE_FILE, payload, 'utf8'); } catch (_) {}
  try { fs.writeFileSync(RADAR_MODEL_FILE, payload, 'utf8'); } catch (_) {}
}

function recomputeDirectionStats() {
  for (const dir of ['PUMP', 'DUMP']) {
    const arr = ledger.by_direction[dir] || [];
    const resolved = arr.filter(e => e.status === 'resolved');
    const open = arr.filter(e => e.status !== 'resolved');
    const wins = resolved.filter(e => e.hit === true).length;
    const losses = resolved.filter(e => e.hit === false).length;
    const returns = arr.map(e => Number(e.final_return_pct ?? e.current_return_pct)).filter(Number.isFinite);
    const avgRet = returns.length ? Number((returns.reduce((a, b) => a + b, 0) / returns.length).toFixed(2)) : null;
    ledger.stats_by_direction[dir] = {
      total: arr.length,
      open: open.length,
      resolved: resolved.length,
      wins,
      losses,
      win_rate_pct: resolved.length > 0 ? Number(((wins / resolved.length) * 100).toFixed(1)) : null,
      avg_return_pct: avgRet,
      daily_updates: ledger.stats_by_direction[dir]?.daily_updates || 0,
    };
  }
}

function persistLedger() {
  ensureRadarDirs();
  recomputeDirectionStats();
  ledger.updated_at = new Date().toISOString();
  try {
    fs.writeFileSync(RADAR_LEDGER_FILE, JSON.stringify(ledger, null, 2), 'utf8');
  } catch (_) {}
}

// Sync initial model file into /models/radar/ immediately if legacy existed
if (fs.existsSync(STATE_FILE) && !fs.existsSync(RADAR_MODEL_FILE)) {
  persistState();
}

/**
 * Extract 10 normalized early-move features at bar index `idx` for 'pump' or 'dump'.
 */
export function extractEarlyMoveFeatures(bars, idx, btcCloseMap = null, side = 'pump', precomp = null) {
  if (!bars || idx < 25 || idx >= bars.length) return null;

  const closes = precomp?.closes || bars.map(b => b.close);
  const ema20Arr = precomp?.ema20 || ema(closes, 20);
  const rsi14Arr = precomp?.rsi14 || rsi(closes, 14);
  const atr14Arr = precomp?.atr14 || atr(bars, 14);
  const sma20Arr = precomp?.sma20 || sma(closes, 20);

  const cur = bars[idx];
  const prev1 = bars[idx - 1];
  const prev2 = bars[idx - 2];
  const price = cur.close;
  if (!Number.isFinite(price) || price <= 0) return null;

  const dir = side === 'dump' ? -1 : 1;
  const atrVal = atr14Arr[idx] || price * 0.015;
  const ema20Val = ema20Arr[idx] || price;

  // 1. x1: Volume Acceleration (recent 3 bars vs prior 20 bars)
  const volRecent3 = (bars[idx].volume + bars[idx - 1].volume + bars[idx - 2].volume) / 3;
  let volBase20 = 0;
  for (let k = idx - 22; k < idx - 2; k++) volBase20 += bars[k].volume;
  volBase20 /= 20;
  const volRatio = volBase20 > 0 ? volRecent3 / volBase20 : 1;
  const xVolAccel = clamp((volRatio - 0.88) / 2.5, 0, 1);

  // 2. x2: Volatility Squeeze & Release
  const calcBbw = (endIdx) => {
    const m = sma20Arr[endIdx];
    if (!m || m <= 0 || endIdx < 20) return 0.04;
    let sumSq = 0;
    for (let k = endIdx - 19; k <= endIdx; k++) sumSq += (closes[k] - m) ** 2;
    return (4 * Math.sqrt(sumSq / 20)) / m;
  };
  const bbwCur = calcBbw(idx);
  const bbwPrev = calcBbw(idx - 4);
  const compressed = bbwPrev < 0.058 ? clamp((0.068 - bbwPrev) / 0.048, 0, 1) : 0;
  const expanding = bbwCur > bbwPrev * 1.03 ? clamp((bbwCur / Math.max(1e-6, bbwPrev) - 1) * 3.8, 0, 1) : 0;
  const ret3 = (price - bars[idx - 3].close) / Math.max(1e-12, bars[idx - 3].close);
  const dirAligned = dir * ret3 > 0.005 ? 1 : 0.25;
  const xSqueeze = clamp((compressed * 0.55 + expanding * 0.45) * dirAligned, 0, 1);

  // 3. x3: Directional Candle Pressure
  const closePos = (b) => {
    const rng = b.high - b.low;
    return rng > 0 ? (b.close - b.low) / rng : 0.5;
  };
  const p0 = dir === 1 ? closePos(cur) : 1 - closePos(cur);
  const p1 = dir === 1 ? closePos(prev1) : 1 - closePos(prev1);
  const p2 = dir === 1 ? closePos(prev2) : 1 - closePos(prev2);
  const consec = ((dir * (cur.close - cur.open) > 0 ? 1 : 0) + (dir * (prev1.close - prev1.open) > 0 ? 1 : 0)) / 2;
  const xPressure = clamp(p0 * 0.45 + p1 * 0.25 + p2 * 0.15 + consec * 0.15, 0, 1);

  // 4. x4: First-Bar Breakout Freshness (checks exact break of 12-bar box on bar 0 or bar 1, NOT bar 5+)
  let hi12 = -Infinity;
  let lo12 = Infinity;
  for (let k = idx - 13; k < idx - 1; k++) {
    if (bars[k].high > hi12) hi12 = bars[k].high;
    if (bars[k].low < lo12) lo12 = bars[k].low;
  }
  const ret12 = (price - bars[idx - 12].close) / Math.max(1e-12, bars[idx - 12].close);
  const dirRet12 = dir * ret12;
  const justBroke = dir === 1
    ? (price > hi12 * 0.997 && prev2.close <= hi12 * 1.003)
    : (price < lo12 * 1.003 && prev2.close >= lo12 * 0.997);
  let freshness = 0;
  if (justBroke && dirRet12 > 0.006 && dirRet12 <= 0.075) {
    freshness = 0.85 + clamp(1 - Math.abs(dirRet12 - 0.03) / 0.045, 0, 0.15);
  } else if (dirRet12 > 0.008 && dirRet12 <= 0.08) {
    freshness = 0.35 + clamp(1 - Math.abs(dirRet12 - 0.032) / 0.05, 0, 0.40);
  } else if (dirRet12 > 0.08) {
    freshness = Math.max(0, 0.30 - (dirRet12 - 0.08) * 3.2);
  }
  const xFreshness = clamp(freshness, 0, 1);

  // 5. x5: Relative Strength vs BTC (decoupling)
  let rsVal = 0;
  if (btcCloseMap && btcCloseMap.has(cur.open_time_ms) && btcCloseMap.has(bars[idx - 4].open_time_ms)) {
    const btcNow = btcCloseMap.get(cur.open_time_ms);
    const btcPrev = btcCloseMap.get(bars[idx - 4].open_time_ms);
    const btcRet4 = btcPrev > 0 ? (btcNow - btcPrev) / btcPrev : 0;
    const symRet4 = (price - bars[idx - 4].close) / Math.max(1e-12, bars[idx - 4].close);
    rsVal = dir * (symRet4 - btcRet4);
  } else {
    rsVal = dir * ret3;
  }
  const xRsBtc = clamp((rsVal + 0.008) / 0.052, 0, 1);

  // 6. x6: VWAP & EMA20 Launch Proximity
  let pv = 0;
  let vv = 0;
  for (let k = Math.max(0, idx - 23); k <= idx; k++) {
    const tp = (bars[k].high + bars[k].low + bars[k].close) / 3;
    pv += tp * bars[k].volume;
    vv += bars[k].volume;
  }
  const vwap24 = vv > 0 ? pv / vv : price;
  const distVwap = dir * ((price - vwap24) / Math.max(1e-12, vwap24));
  const distEma20 = dir * ((price - ema20Val) / Math.max(1e-12, ema20Val));
  const vwapGood = distVwap >= -0.005 && distVwap <= 0.05 ? clamp(1 - Math.abs(distVwap - 0.015) / 0.036, 0, 1) : 0;
  const emaGood = distEma20 >= -0.005 && distEma20 <= 0.05 ? clamp(1 - Math.abs(distEma20 - 0.015) / 0.036, 0, 1) : 0;
  const xVwapAnchor = clamp(vwapGood * 0.55 + emaGood * 0.45, 0, 1);

  // 7. x7: Liquidity Sweep & Failed Breakout Reclaim
  const rng = Math.max(1e-12, cur.high - cur.low);
  const lowerWick = (Math.min(cur.open, cur.close) - cur.low) / rng;
  const upperWick = (cur.high - Math.max(cur.open, cur.close)) / rng;
  const sweptLow = cur.low < lo12 && cur.close > lo12 && lowerWick > 0.30;
  const sweptHigh = cur.high > hi12 && cur.close < hi12 && upperWick > 0.30;
  const xSweepReclaim = dir === 1
    ? (sweptLow ? 1.0 : clamp(lowerWick * (cur.close > cur.open ? 1.25 : 0.4), 0, 0.72))
    : (sweptHigh ? 1.0 : clamp(upperWick * (cur.close < cur.open ? 1.25 : 0.4), 0, 0.72));

  // 8. x8: Quiet Base & Tight Coil Pressure (rising lows pressing resistance / falling highs pressing support)
  const quietVol5 = (bars[idx - 1].volume + bars[idx - 2].volume + bars[idx - 3].volume + bars[idx - 4].volume + bars[idx - 5].volume) / 5;
  const dryBase = volBase20 > 0 ? clamp((1.15 - quietVol5 / volBase20) / 0.65, 0, 1) : 0.3;
  const halfLo1 = Math.min(...bars.slice(idx - 12, idx - 6).map(b => b.low));
  const halfLo2 = Math.min(...bars.slice(idx - 6, idx).map(b => b.low));
  const halfHi1 = Math.max(...bars.slice(idx - 12, idx - 6).map(b => b.high));
  const halfHi2 = Math.max(...bars.slice(idx - 6, idx).map(b => b.high));
  const coilBias = dir === 1
    ? (halfLo2 > halfLo1 * 1.001 && price >= hi12 * 0.985 ? 1.0 : halfLo2 > halfLo1 ? 0.55 : 0.15)
    : (halfHi2 < halfHi1 * 0.999 && price <= lo12 * 1.015 ? 1.0 : halfHi2 < halfHi1 ? 0.55 : 0.15);
  const xBaseCoil = clamp(coilBias * 0.65 + dryBase * 0.35, 0, 1);

  // 9. x9: First-Bar Ignition Candle Impulse (strong directional body + sudden volume spike over quiet 5 bars)
  const bodyFrac = Math.abs(cur.close - cur.open) / rng;
  const dirBody = dir * (cur.close - cur.open) > 0 ? bodyFrac : 0;
  const wakeRatio = quietVol5 > 0 ? cur.volume / quietVol5 : 1;
  const wakeScore = clamp((wakeRatio - 1.15) / 2.2, 0, 1);
  const emaDistAtr = dir * ((price - ema20Val) / Math.max(1e-12, atrVal));
  const notChasing = emaDistAtr >= -0.3 && emaDistAtr <= 2.1 ? 1.0 : emaDistAtr <= 3.0 ? 0.45 : 0.0;
  const xIgnitionImpulse = clamp((dirBody * 0.45 + wakeScore * 0.55) * notChasing, 0, 1);

  // 10. x10: Late-Move Exhaustion Penalty (anti-FOMO hard filter!)
  const rsiVal = rsi14Arr[idx] ?? 50;
  const ret24 = idx >= 24 ? dir * ((price - bars[idx - 24].close) / Math.max(1e-12, bars[idx - 24].close)) : dirRet12;
  const rsiExhaust = dir === 1 ? clamp((rsiVal - 71) / 17, 0, 1) : clamp((29 - rsiVal) / 17, 0, 1);
  const moveExhaust = clamp((ret24 - 0.10) / 0.13, 0, 1);
  const atrExhaust = clamp((emaDistAtr - 2.1) / 2.0, 0, 1);
  const wickExhaust = dir === 1 ? clamp((upperWick - 0.45) / 0.38, 0, 1) : clamp((lowerWick - 0.45) / 0.38, 0, 1);
  const xExhaustion = clamp(rsiExhaust * 0.32 + moveExhaust * 0.33 + atrExhaust * 0.23 + wickExhaust * 0.12, 0, 1);

  return {
    vol_accel: Number(xVolAccel.toFixed(4)),
    squeeze_release: Number(xSqueeze.toFixed(4)),
    orderflow_pressure: Number(xPressure.toFixed(4)),
    breakout_freshness: Number(xFreshness.toFixed(4)),
    rs_vs_btc: Number(xRsBtc.toFixed(4)),
    vwap_anchor: Number(xVwapAnchor.toFixed(4)),
    sweep_reclaim: Number(xSweepReclaim.toFixed(4)),
    base_coil_pressure: Number(xBaseCoil.toFixed(4)),
    ignition_bar_impulse: Number(xIgnitionImpulse.toFixed(4)),
    exhaustion_penalty: Number(xExhaustion.toFixed(4)),
    raw: {
      vol_ratio: Number(volRatio.toFixed(2)),
      wake_vol_ratio: Number(wakeRatio.toFixed(2)),
      bbw_pct: Number((bbwCur * 100).toFixed(2)),
      rsi14: Number(rsiVal.toFixed(1)),
      ema20_dist_atr: Number(emaDistAtr.toFixed(2)),
      ret_3bars_pct: Number((ret3 * 100).toFixed(2)),
      ret_12bars_pct: Number((ret12 * 100).toFixed(2)),
      ret_24bars_pct: Number((ret24 * dir * 100).toFixed(2)),
      atr14: atrVal,
      just_broke: justBroke,
      swept_reclaim: dir === 1 ? sweptLow : sweptHigh,
    },
  };
}

/**
 * Score a live candidate using the 10-feature learned Radar weights for both Early Pump and Early Dump.
 */
export function evaluateEarlyMoveCandidate(bars, btcCloseMap = null) {
  if (!Array.isArray(bars) || bars.length < 30) return null;
  const idx = bars.length - 1;
  const closes = bars.map(b => b.close);
  const precomp = {
    closes,
    ema20: ema(closes, 20),
    rsi14: rsi(closes, 14),
    atr14: atr(bars, 14),
    sma20: sma(closes, 20),
  };

  const keys = FEATURE_META.map(f => f.key);
  const scoreSide = (side) => {
    const f = extractEarlyMoveFeatures(bars, idx, btcCloseMap, side, precomp);
    if (!f) return null;
    const w = { ...DEFAULT_WEIGHTS[side], ...(state.weights[side] || {}) };
    let z = w.bias;
    for (const k of keys) z += (w[k] ?? 0) * (f[k] ?? 0);
    const prob = sigmoid(z);
    const exhausted = f.exhaustion_penalty >= 0.42;
    const ignitionStart = !exhausted && prob >= 0.60 && (f.ignition_bar_impulse >= 0.42 || f.breakout_freshness >= 0.55) && f.vol_accel >= 0.22;
    const preIgnition = !exhausted && !ignitionStart && prob >= 0.50 && (f.squeeze_release >= 0.40 || f.base_coil_pressure >= 0.58);

    let stage = 'CONTINUATION';
    let stageFa = 'ادامه حرکت';
    if (exhausted) { stage = 'EXHAUSTED'; stageFa = '⚠️ فرسوده (ریسک ورود دیر)'; }
    else if (ignitionStart) { stage = 'IGNITION_START'; stageFa = side === 'pump' ? '🦅 استارت پامپ (اولِ حرکت)' : '🦅 استارت دامپ (اولِ ریزش)'; }
    else if (preIgnition) { stage = 'PRE_IGNITION'; stageFa = side === 'pump' ? '🔥 فشردگی قبلِ پامپ' : '🔥 فشردگی قبلِ دامپ'; }

    return {
      side,
      z: Number(z.toFixed(3)),
      probability: Number(prob.toFixed(4)),
      score: Number((prob * 100).toFixed(1)),
      exhausted,
      early_ignition: ignitionStart || preIgnition,
      ignition_stage: stage,
      ignition_stage_fa: stageFa,
      features: f,
    };
  };

  const pump = scoreSide('pump');
  const dump = scoreSide('dump');
  if (!pump || !dump) return null;

  const dominant = pump.score >= dump.score ? pump : dump;
  const f = dominant.features;
  const reasonsFa = [];
  if (f.ignition_bar_impulse >= 0.45) reasonsFa.push(`کندل استارت با حجم ${f.raw?.wake_vol_ratio ?? '—'}x کندل‌های آرام قبلی`);
  if (f.base_coil_pressure >= 0.58) reasonsFa.push(dominant.side === 'pump' ? 'فشردگی کف‌های بالاتر پشت مقاومت (Coil)' : 'فشردگی سقف‌های پایین‌تر روی حمایت');
  if (f.breakout_freshness >= 0.50) reasonsFa.push(dominant.side === 'pump' ? 'شکست تازه سقف ۱۲کندلی (اول حرکت)' : 'شکست تازه حمایت ۱۲کندلی (اول ریزش)');
  if (f.vol_accel >= 0.35) reasonsFa.push(`جهش حجم ${f.raw?.vol_ratio ?? '—'}x میانگین`);
  if (f.squeeze_release >= 0.45) reasonsFa.push('آزادسازی فشردگی نوسان (Squeeze)');
  if (f.rs_vs_btc >= 0.55) reasonsFa.push(dominant.side === 'pump' ? 'جدایی صعودی از بیت‌کوین' : 'ضعف شدیدتر از بیت‌کوین');
  if (f.sweep_reclaim >= 0.65) reasonsFa.push('شکار نقدینگی و بازپس‌گیری سریع (Sweep)');
  if (dominant.exhausted) reasonsFa.push(`هشدار فرسودگی: فاصله از EMA20 برابر ${f.raw?.ema20_dist_atr ?? '—'} ATR`);

  return {
    dominant_side: dominant.side,
    direction: dominant.side === 'pump' ? 'up' : 'down',
    score: dominant.score,
    probability: dominant.probability,
    pump_score: pump.score,
    dump_score: dump.score,
    pump_prob: pump.probability,
    dump_prob: dump.probability,
    early_ignition: dominant.early_ignition,
    exhausted: dominant.exhausted,
    ignition_stage: dominant.ignition_stage,
    ignition_stage_fa: dominant.ignition_stage_fa,
    reasons_fa: reasonsFa,
    pump,
    dump,
    features: dominant.features,
  };
}

function buildLabeledDataset(barSets, btcCloseMap = null, horizonBars = 6, targetPct = 0.032, maxAdversePct = 0.022) {
  const datasets = { pump: [], dump: [] };

  for (const { symbol, bars } of barSets) {
    if (!Array.isArray(bars) || bars.length < 60) continue;
    const closes = bars.map(b => b.close);
    const precomp = {
      closes,
      ema20: ema(closes, 20),
      rsi14: rsi(closes, 14),
      atr14: atr(bars, 14),
      sma20: sma(closes, 20),
    };

    for (let i = 26; i < bars.length - horizonBars - 1; i += 2) {
      const entry = bars[i].close;
      if (!entry || entry <= 0) continue;

      let maxHigh = entry;
      let minLow = entry;
      let pumpHitTargetFirst = false;
      let dumpHitTargetFirst = false;
      let pumpFailed = false;
      let dumpFailed = false;

      for (let j = i + 1; j <= i + horizonBars; j++) {
        const hiRet = (bars[j].high - entry) / entry;
        const loRet = (bars[j].low - entry) / entry;
        if (bars[j].high > maxHigh) maxHigh = bars[j].high;
        if (bars[j].low < minLow) minLow = bars[j].low;

        if (!pumpHitTargetFirst && !pumpFailed) {
          if (loRet <= -maxAdversePct) pumpFailed = true;
          else if (hiRet >= targetPct) pumpHitTargetFirst = true;
        }
        if (!dumpHitTargetFirst && !dumpFailed) {
          if (hiRet >= maxAdversePct) dumpFailed = true;
          else if (loRet <= -targetPct) dumpHitTargetFirst = true;
        }
      }

      const endRet = (bars[i + horizonBars].close - entry) / entry;
      const mfeUp = (maxHigh - entry) / entry;
      const maeUp = (minLow - entry) / entry;
      const mfeDown = (entry - minLow) / entry;
      const maeDown = (entry - maxHigh) / entry;

      const fPump = extractEarlyMoveFeatures(bars, i, btcCloseMap, 'pump', precomp);
      const fDump = extractEarlyMoveFeatures(bars, i, btcCloseMap, 'dump', precomp);

      const pumpRealizedRet = pumpHitTargetFirst ? targetPct : (pumpFailed ? -maxAdversePct : endRet);
      const dumpRealizedRet = dumpHitTargetFirst ? targetPct : (dumpFailed ? -maxAdversePct : -endRet);

      if (fPump) {
        datasets.pump.push({
          symbol, ts: bars[i].open_time_ms, x: fPump, y: pumpHitTargetFirst ? 1 : 0,
          net_ret_pct: Number((pumpRealizedRet * 100 - 0.14).toFixed(3)),
          mfe_pct: Number((mfeUp * 100).toFixed(2)), mae_pct: Number((maeUp * 100).toFixed(2)),
        });
      }
      if (fDump) {
        datasets.dump.push({
          symbol, ts: bars[i].open_time_ms, x: fDump, y: dumpHitTargetFirst ? 1 : 0,
          net_ret_pct: Number((dumpRealizedRet * 100 - 0.14).toFixed(3)),
          mfe_pct: Number((mfeDown * 100).toFixed(2)), mae_pct: Number((maeDown * 100).toFixed(2)),
        });
      }
    }
  }
  return datasets;
}

function fitRegularizedLogistic(samples, priorWeights) {
  const keys = FEATURE_META.map(f => f.key);
  const safePrior = { ...DEFAULT_WEIGHTS.pump, ...priorWeights };

  if (samples.length < 30) {
    return {
      weights: safePrior,
      lift: {},
      metrics: {
        train_samples: samples.length, oos_samples: 0, oos_precision: null, oos_hit_rate: null,
        oos_avg_net_return_pct: null, oos_profit_factor: null, brier_score: null,
        baseline_rate: samples.length ? Number((samples.filter(s => s.y === 1).length / samples.length).toFixed(3)) : null,
      },
      top_oos_hits: [],
    };
  }

  const sorted = [...samples].sort((a, b) => a.ts - b.ts);
  const split = Math.floor(sorted.length * 0.7);
  const train = sorted.slice(0, split);
  const test = sorted.slice(split);

  const w = { ...safePrior };
  const posTrain = Math.max(1, train.filter(s => s.y === 1).length);
  const negTrain = Math.max(1, train.length - posTrain);
  const posWeight = clamp(Math.sqrt(negTrain / posTrain), 1.0, 1.75);

  const eta = 0.22;
  const lambda = 0.035;
  const epochs = 45;

  for (let ep = 0; ep < epochs; ep++) {
    const grad = { bias: 0 };
    for (const k of keys) grad[k] = 0;

    for (const s of train) {
      let z = w.bias;
      for (const k of keys) z += w[k] * s.x[k];
      const p = sigmoid(z);
      const sampleW = s.y === 1 ? posWeight : 1.0;
      const err = (s.y - p) * sampleW;
      grad.bias += err;
      for (const k of keys) grad[k] += err * s.x[k];
    }

    const n = train.length;
    w.bias = clamp(w.bias + (eta * grad.bias) / n - lambda * (w.bias - safePrior.bias), -3.2, 2.0);
    for (const k of keys) {
      const next = w[k] + (eta * grad[k]) / n - lambda * (w[k] - safePrior[k]);
      if (k === 'exhaustion_penalty') w[k] = clamp(next, -3.8, -0.25);
      else w[k] = clamp(next, 0.05, 3.5);
    }
  }

  const cleanW = { bias: Number(w.bias.toFixed(3)) };
  for (const k of keys) cleanW[k] = Number(w[k].toFixed(3));

  // Calibrate optimal trigger probability threshold on TRAIN split only (never peeking at OOS test!)
  let triggerTh = 0.62;
  let bestTrainScore = -Infinity;
  for (const th of [0.58, 0.62, 0.66, 0.70, 0.74]) {
    let tCnt = 0;
    let tNet = 0;
    let tWin = 0;
    for (const s of train) {
      let z = cleanW.bias;
      for (const k of keys) z += cleanW[k] * s.x[k];
      const p = sigmoid(z);
      if (p >= th) {
        tCnt++;
        tNet += s.net_ret_pct;
        if (s.y === 1) tWin++;
      }
    }
    if (tCnt >= 25) {
      const avg = tNet / tCnt;
      const prec = tWin / tCnt;
      const obj = avg * 1.5 + (prec - 0.35) * 4;
      if (obj > bestTrainScore) {
        bestTrainScore = obj;
        triggerTh = th;
      }
    }
  }

  let brierSum = 0;
  let picked = 0;
  let pickedWins = 0;
  let grossWin = 0;
  let grossLoss = 0;
  let netSum = 0;
  const oosHits = [];

  for (const s of test) {
    let z = cleanW.bias;
    for (const k of keys) z += cleanW[k] * s.x[k];
    const p = sigmoid(z);
    brierSum += (p - s.y) ** 2;
    if (p >= triggerTh) {
      picked++;
      if (s.y === 1) pickedWins++;
      netSum += s.net_ret_pct;
      if (s.net_ret_pct > 0) grossWin += s.net_ret_pct;
      else grossLoss += Math.abs(s.net_ret_pct);
      if (oosHits.length < 12) {
        oosHits.push({
          symbol: s.symbol, ts: s.ts, prob: Number(p.toFixed(3)), hit: s.y === 1,
          net_ret_pct: s.net_ret_pct, mfe_pct: s.mfe_pct, mae_pct: s.mae_pct,
        });
      }
    }
  }

  const baseRate = test.filter(s => s.y === 1).length / Math.max(1, test.length);
  const lift = {};
  for (const k of keys) {
    const high = test.filter(s => s.x[k] >= 0.5);
    const highRate = high.length >= 5 ? high.filter(s => s.y === 1).length / high.length : baseRate;
    lift[k] = {
      weight: cleanW[k],
      high_samples: high.length,
      lift_pp: Number(((highRate - baseRate) * 100).toFixed(1)),
    };
  }

  return {
    weights: cleanW,
    lift,
    metrics: {
      train_samples: train.length,
      oos_samples: test.length,
      oos_triggered: picked,
      oos_precision: picked > 0 ? Number((pickedWins / picked).toFixed(4)) : null,
      oos_hit_rate: picked > 0 ? Number((pickedWins / picked).toFixed(4)) : null,
      oos_avg_net_return_pct: picked > 0 ? Number((netSum / picked).toFixed(3)) : null,
      oos_profit_factor: grossLoss > 0 ? Number((grossWin / grossLoss).toFixed(2)) : (grossWin > 0 ? 5.0 : null),
      brier_score: Number((brierSum / Math.max(1, test.length)).toFixed(4)),
      baseline_rate: Number(baseRate.toFixed(4)),
    },
    top_oos_hits: oosHits,
  };
}

export async function trainRadarOnLiveHistory({
  symbols = ['BTCUSDT', 'ETHUSDT', 'SOLUSDT', 'BNBUSDT', 'XRPUSDT', 'DOGEUSDT', 'ICPUSDT', 'LINKUSDT', 'AVAXUSDT', 'NEARUSDT', 'SUIUSDT', 'PEPEUSDT', 'WIFUSDT', 'RENDERUSDT'],
  timeframe = '1h',
  limit = 400,
} = {}) {
  if (state.training_running) {
    return { ok: true, already_running: true, state: getRadarLearningState() };
  }
  state.training_running = true;
  state.training_progress = 5;
  state.training_stage = 'در حال دریافت تاریخچه کندلی بازار برای آموزش ۱۰ ویژگی رادار…';

  try {
    let btcCloseMap = null;
    try {
      const btcBatch = await fetchCandles('BTCUSDT', timeframe, limit, 'auto');
      btcCloseMap = new Map(btcBatch.bars.map(b => [b.open_time_ms, b.close]));
    } catch (_) {}

    const barSets = [];
    let totalCandles = 0;
    for (let idx = 0; idx < symbols.length; idx++) {
      const sym = symbols[idx];
      state.training_progress = Math.round(10 + ((idx + 1) / symbols.length) * 55);
      state.training_stage = `دریافت تاریخچه ${sym} (${idx + 1}/${symbols.length})…`;
      try {
        const batch = await fetchCandles(sym, timeframe, limit, 'auto');
        if (batch.bars.length >= 60) {
          barSets.push({ symbol: sym, bars: batch.bars });
          totalCandles += batch.bars.length;
        }
      } catch (_) {}
    }

    state.training_progress = 72;
    state.training_stage = 'استخراج اپیزودهای اول حرکت پامپ/دامپ و آموزش Walk-Forward…';

    const datasets = buildLabeledDataset(barSets, btcCloseMap);
    const pumpFit = fitRegularizedLogistic(datasets.pump, state.weights.pump);
    const dumpFit = fitRegularizedLogistic(datasets.dump, state.weights.dump);

    state.weights = { pump: pumpFit.weights, dump: dumpFit.weights };
    state.feature_lift = { pump: pumpFit.lift, dump: dumpFit.lift };
    state.metrics = { pump: pumpFit.metrics, dump: dumpFit.metrics };
    state.trained = true;
    state.last_trained_at = Date.now();
    state.total_candles_processed += totalCandles;
    state.total_symbols_trained = barSets.length;
    state.recent_episodes = [
      ...pumpFit.top_oos_hits.slice(0, 6).map(x => ({ ...x, side: 'pump' })),
      ...dumpFit.top_oos_hits.slice(0, 6).map(x => ({ ...x, side: 'dump' })),
    ];
    state.training_history.unshift({
      ts: Date.now(), source: 'live_market_history', timeframe,
      symbols: barSets.length, candles: totalCandles,
      pump_oos_precision: pumpFit.metrics.oos_precision,
      dump_oos_precision: dumpFit.metrics.oos_precision,
      pump_avg_ret: pumpFit.metrics.oos_avg_net_return_pct,
      dump_avg_ret: dumpFit.metrics.oos_avg_net_return_pct,
    });
    if (state.training_history.length > 20) state.training_history.length = 20;

    state.training_progress = 100;
    state.training_stage = `آموزش ۱۰ ویژگی رادار کامل شد · ${barSets.length} نماد و ${totalCandles.toLocaleString('en-US')} کندل واقعی`;
    persistState();
    return { ok: true, state: getRadarLearningState() };
  } catch (err) {
    state.training_stage = `خطا در آموزش رادار: ${err?.message || err}`;
    throw err;
  } finally {
    state.training_running = false;
  }
}

export function parseHistoricalCandlesText(rawText) {
  const text = String(rawText || '').trim();
  if (!text) throw new Error('فایل تاریخچه خالی است.');

  const bars = [];
  if (text.startsWith('[') || text.startsWith('{')) {
    const parsed = JSON.parse(text);
    const arr = Array.isArray(parsed) ? parsed : (parsed.candles || parsed.bars || parsed.data || []);
    for (const row of arr) {
      if (Array.isArray(row) && row.length >= 6) {
        const ts = Number(row[0]);
        const tMs = ts > 1e12 ? ts : ts * 1000;
        bars.push({ open_time_ms: tMs, open: Number(row[1]), high: Number(row[2]), low: Number(row[3]), close: Number(row[4]), volume: Number(row[5]) });
      } else if (row && typeof row === 'object') {
        const rawT = row.open_time_ms ?? row.timestamp ?? row.time ?? row.t ?? row.date;
        const ts = typeof rawT === 'string' && isNaN(Number(rawT)) ? Date.parse(rawT) : Number(rawT);
        const tMs = ts > 1e12 ? ts : ts * 1000;
        bars.push({
          open_time_ms: tMs, open: Number(row.open ?? row.o), high: Number(row.high ?? row.h),
          low: Number(row.low ?? row.l), close: Number(row.close ?? row.c), volume: Number(row.volume ?? row.v ?? 0),
        });
      }
    }
  } else {
    const lines = text.split(/\r?\n/).map(l => l.trim()).filter(Boolean);
    let idxMap = { t: 0, o: 1, h: 2, l: 3, c: 4, v: 5 };
    let startLine = 0;
    const firstCols = lines[0].split(',').map(s => s.trim().toLowerCase());
    if (firstCols.some(c => ['open', 'close', 'high', 'low', 'timestamp', 'time', 'date', 'open_time'].includes(c))) {
      startLine = 1;
      const find = (names, fallback) => {
        const i = firstCols.findIndex(c => names.includes(c));
        return i >= 0 ? i : fallback;
      };
      idxMap = {
        t: find(['open_time_ms', 'open_time', 'timestamp', 'time', 'date', 't'], 0),
        o: find(['open', 'o'], 1), h: find(['high', 'h'], 2),
        l: find(['low', 'l'], 3), c: find(['close', 'c'], 4), v: find(['volume', 'vol', 'v'], 5),
      };
    }

    for (let i = startLine; i < lines.length; i++) {
      const cols = lines[i].split(',').map(s => s.trim());
      if (cols.length < 5) continue;
      const rawT = cols[idxMap.t];
      const ts = isNaN(Number(rawT)) ? Date.parse(rawT) : Number(rawT);
      const tMs = ts > 1e12 ? ts : ts * 1000;
      const open = Number(cols[idxMap.o]);
      const high = Number(cols[idxMap.h]);
      const low = Number(cols[idxMap.l]);
      const close = Number(cols[idxMap.c]);
      const volume = Number(cols[idxMap.v] ?? 0);
      if (Number.isFinite(tMs) && tMs > 0 && Number.isFinite(open) && Number.isFinite(close) && open > 0 && high >= low) {
        bars.push({ open_time_ms: tMs, open, high, low, close, volume: Number.isFinite(volume) ? volume : 0 });
      }
    }
  }

  const cleaned = bars
    .filter(b => Number.isFinite(b.open_time_ms) && b.open > 0 && b.high >= b.low && Number.isFinite(b.close))
    .sort((a, b) => a.open_time_ms - b.open_time_ms);

  if (cleaned.length < 60) {
    throw new Error(`تعداد کندل معتبر (${cleaned.length}) کمتر از حداقل لازم (۶۰ کندل) است.`);
  }
  return cleaned;
}

export function trainRadarOnCustomHistory({ bars: preParsedBars = null, rawText = '', filename = 'uploaded_history.csv', symbol = 'CUSTOMUSDT', timeframe = '1h' }) {
  const bars = Array.isArray(preParsedBars) && preParsedBars.length >= 60
    ? preParsedBars
    : parseHistoricalCandlesText(rawText);
  const datasets = buildLabeledDataset([{ symbol: String(symbol).toUpperCase(), bars }], null);
  const pumpFit = fitRegularizedLogistic(datasets.pump, state.weights.pump);
  const dumpFit = fitRegularizedLogistic(datasets.dump, state.weights.dump);

  state.weights = { pump: pumpFit.weights, dump: dumpFit.weights };
  state.feature_lift = { pump: pumpFit.lift, dump: dumpFit.lift };
  state.metrics = { pump: pumpFit.metrics, dump: dumpFit.metrics };
  state.trained = true;
  state.last_trained_at = Date.now();
  state.total_candles_processed += bars.length;
  state.total_symbols_trained = Math.max(state.total_symbols_trained, 1);
  state.custom_datasets_trained.unshift({
    filename, symbol: String(symbol).toUpperCase(), timeframe, candles: bars.length,
    trained_at: Date.now(),
    pump_oos_precision: pumpFit.metrics.oos_precision,
    dump_oos_precision: dumpFit.metrics.oos_precision,
  });
  if (state.custom_datasets_trained.length > 15) state.custom_datasets_trained.length = 15;
  state.training_stage = `آموزش با تاریخچه دانلودشده (${filename} · ${bars.length.toLocaleString('en-US')} کندل) با موفقیت انجام شد`;
  persistState();
  return { ok: true, candles_parsed: bars.length, state: getRadarLearningState() };
}

/**
 * Fetch multi-year historical OHLCV candles from Binance Vision back to `sinceYear` (default 2015)
 * using backwards `endTime` pagination (up to 5 pages × 1000 daily bars ≈ 13+ years).
 */
export async function fetchPaginatedHistorySinceYear(symbol, interval = '1d', sinceYear = 2015, maxPages = 5) {
  const sym = String(symbol || 'BTCUSDT').toUpperCase();
  const minTs = Date.UTC(sinceYear, 0, 1);
  const allBars = [];
  let endTime = Date.now();

  for (let page = 0; page < maxPages; page++) {
    const url = `https://data-api.binance.vision/api/v3/klines?symbol=${encodeURIComponent(sym)}&interval=${encodeURIComponent(interval)}&limit=1000&endTime=${endTime}`;
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 9000);
    let rows = null;
    try {
      const resp = await fetch(url, {
        signal: ctrl.signal,
        headers: { 'User-Agent': 'TradingSignalAIPro/24.5' },
      });
      if (!resp.ok) break;
      rows = await resp.json();
    } catch (_) {
      break;
    } finally {
      clearTimeout(timer);
    }

    if (!Array.isArray(rows) || rows.length === 0) break;
    const chunk = [];
    for (const k of rows) {
      const t = Number(k[0]);
      const o = Number(k[1]);
      const h = Number(k[2]);
      const l = Number(k[3]);
      const c = Number(k[4]);
      const v = Number(k[5]);
      if (Number.isFinite(t) && o > 0 && h >= l && Number.isFinite(c)) {
        chunk.push({ open_time_ms: t, open: o, high: h, low: l, close: c, volume: Number.isFinite(v) ? v : 0 });
      }
    }
    if (!chunk.length) break;
    allBars.push(...chunk);

    const earliestInPage = chunk[0].open_time_ms;
    if (rows.length < 950 || earliestInPage <= minTs) break;
    endTime = earliestInPage - 1;
  }

  if (allBars.length < 60) {
    // Fallback to standard failover market-data fetcher
    try {
      const fb = await fetchCandles(sym, interval, 1000, 'auto');
      if (fb?.bars?.length) allBars.push(...fb.bars);
    } catch (_) {}
  }

  // Pre-2017 backfill via Bitfinex public v2 candles for legacy coins (2015-01-01 to earliest Binance bar)
  const LEGACY_2015 = new Set(['BTCUSDT', 'ETHUSDT', 'LTCUSDT', 'XRPUSDT', 'DOGEUSDT', 'DASHUSDT', 'XLMUSDT', 'ETCUSDT', 'ZECUSDT', 'BCHUSDT']);
  if (interval === '1d' && sinceYear <= 2016 && LEGACY_2015.has(sym)) {
    const earliestSoFar = allBars.length ? Math.min(...allBars.map(b => b.open_time_ms)) : Date.now();
    if (earliestSoFar > Date.UTC(2016, 6, 1)) {
      const base = sym.replace(/USDT$/, '');
      const bfxUrl = `https://api-pub.bitfinex.com/v2/candles/trade:1D:t${encodeURIComponent(base)}USD/hist?start=${minTs}&end=${earliestSoFar - 86400000}&limit=1000&sort=1`;
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort(), 7000);
      try {
        const resp = await fetch(bfxUrl, { signal: ctrl.signal });
        if (resp.ok) {
          const arr = await resp.json();
          if (Array.isArray(arr)) {
            for (const d of arr) {
              // Bitfinex v2 format: [MTS, OPEN, CLOSE, HIGH, LOW, VOLUME]
              if (!Array.isArray(d) || d.length < 6) continue;
              const t = Number(d[0]);
              const o = Number(d[1]);
              const c = Number(d[2]);
              const h = Number(d[3]);
              const l = Number(d[4]);
              const v = Number(d[5]);
              if (t >= minTs && t < earliestSoFar && o > 0 && c > 0 && h >= l) {
                allBars.push({ open_time_ms: t, open: o, high: h, low: l, close: c, volume: Number.isFinite(v) ? v : 0 });
              }
            }
          }
        }
      } catch (_) {
      } finally {
        clearTimeout(timer);
      }
    }
  }

  // Deduplicate by timestamp & sort ascending, filter >= minTs
  const uniq = new Map();
  for (const b of allBars) {
    if (b.open_time_ms >= minTs) uniq.set(b.open_time_ms, b);
  }
  return [...uniq.values()].sort((a, b) => a.open_time_ms - b.open_time_ms);
}

/**
 * Train Storm Radar on Top 100 Coins Historical Pump/Dump Moves from 2015 to Present.
 * Uses real multi-year daily (1d) OHLCV + Walk-Forward 70/30 OOS Regularized Logistic Regression.
 */
export async function trainRadarTop100Historical({
  sinceYear = 2015,
  maxSymbols = 100,
  interval = '1d',
  symbols = null,
} = {}) {
  if (state.training_running) {
    return { ok: true, already_running: true, state: getRadarLearningState() };
  }
  state.training_running = true;
  state.training_progress = 3;
  state.training_stage = `دریافت تاریخچه چندساله (${sinceYear} تا الان) برای ۱۰۰ ارز برتر…`;

  try {
    const targetSyms = (Array.isArray(symbols) && symbols.length ? symbols : TOP_100_CRYPTO_SYMBOLS)
      .map(s => String(s).trim().toUpperCase())
      .filter(Boolean)
      .slice(0, Math.max(10, Math.min(100, Number(maxSymbols) || 100)));

    // Fetch BTC benchmark history first (2015-present)
    let btcCloseMap = null;
    const btcBars = await fetchPaginatedHistorySinceYear('BTCUSDT', interval, sinceYear, 5);
    if (btcBars.length >= 60) {
      btcCloseMap = new Map(btcBars.map(b => [b.open_time_ms, b.close]));
    }

    const barSets = [];
    let totalCandles = 0;
    let earliestTs = Infinity;
    let latestTs = 0;
    let completed = 0;

    // Concurrent worker pool (concurrency 8) for fast Top-100 multi-year download
    let cursor = 0;
    const workers = Array.from({ length: 8 }, async () => {
      while (cursor < targetSyms.length) {
        const sym = targetSyms[cursor++];
        try {
          const bars = sym === 'BTCUSDT' && btcBars.length >= 60
            ? btcBars
            : await fetchPaginatedHistorySinceYear(sym, interval, sinceYear, 5);
          if (bars.length >= 65) {
            barSets.push({ symbol: sym, bars });
            totalCandles += bars.length;
            if (bars[0].open_time_ms < earliestTs) earliestTs = bars[0].open_time_ms;
            if (bars[bars.length - 1].open_time_ms > latestTs) latestTs = bars[bars.length - 1].open_time_ms;
          }
        } catch (_) {}
        completed += 1;
        state.training_progress = Math.round(5 + (completed / targetSyms.length) * 65);
        state.training_stage = `تاریخچه ${sinceYear}–تاکنون: ${completed}/${targetSyms.length} ارز (${barSets.length} معتبر · ${totalCandles.toLocaleString('en-US')} کندل)`;
      }
    });
    await Promise.all(workers);

    if (barSets.length < 5) {
      throw new Error('داده تاریخی کافی از صرافی‌ها برای آموزش ۱۰۰ ارز دریافت نشد.');
    }

    state.training_progress = 76;
    state.training_stage = `استخراج اپیزودهای پامپ و دامپ تاریخی (${barSets.length} ارز · ${totalCandles.toLocaleString('en-US')} کندل)…`;

    // On 1d multi-year candles: horizon=5 days, target=+6.5% pump / -6.5% dump before 3.5% adverse stop
    const isDaily = interval === '1d';
    const datasets = buildLabeledDataset(
      barSets,
      btcCloseMap,
      isDaily ? 5 : 6,
      isDaily ? 0.065 : 0.032,
      isDaily ? 0.035 : 0.022
    );

    state.training_progress = 88;
    state.training_stage = 'آموزش مجزای مدل پامپ و دامپ (Walk-Forward OOS 70/30)…';

    const pumpFit = fitRegularizedLogistic(datasets.pump, state.weights.pump);
    const dumpFit = fitRegularizedLogistic(datasets.dump, state.weights.dump);

    const earliestYear = Number.isFinite(earliestTs) ? new Date(earliestTs).getUTCFullYear() : sinceYear;
    const latestYear = latestTs > 0 ? new Date(latestTs).getUTCFullYear() : new Date().getUTCFullYear();

    state.weights = { pump: pumpFit.weights, dump: dumpFit.weights };
    state.feature_lift = { pump: pumpFit.lift, dump: dumpFit.lift };
    state.metrics = { pump: pumpFit.metrics, dump: dumpFit.metrics };
    state.trained = true;
    state.last_trained_at = Date.now();
    state.history_span = { earliest_year: earliestYear, latest_year: latestYear, interval, mode: 'top100_multi_year' };
    state.total_candles_processed = Math.max(state.total_candles_processed, totalCandles);
    state.total_symbols_trained = barSets.length;
    state.recent_episodes = [
      ...pumpFit.top_oos_hits.slice(0, 6).map(x => ({ ...x, side: 'pump', direction: 'PUMP' })),
      ...dumpFit.top_oos_hits.slice(0, 6).map(x => ({ ...x, side: 'dump', direction: 'DUMP' })),
    ];
    state.training_history.unshift({
      ts: Date.now(),
      source: `top100_historical_${earliestYear}_${latestYear}`,
      timeframe: interval,
      symbols: barSets.length,
      candles: totalCandles,
      pump_oos_precision: pumpFit.metrics.oos_precision,
      dump_oos_precision: dumpFit.metrics.oos_precision,
      pump_avg_ret: pumpFit.metrics.oos_avg_net_return_pct,
      dump_avg_ret: dumpFit.metrics.oos_avg_net_return_pct,
      pump_pf: pumpFit.metrics.oos_profit_factor,
      dump_pf: dumpFit.metrics.oos_profit_factor,
    });
    if (state.training_history.length > 25) state.training_history.length = 25;

    state.training_progress = 100;
    state.training_stage = `آموزش تاریخچه ${earliestYear}–${latestYear} تکمیل شد · ${barSets.length} ارز برتر · ${totalCandles.toLocaleString('en-US')} کندل واقعی`;
    persistState();
    return {
      ok: true,
      symbols_trained: barSets.length,
      total_candles: totalCandles,
      earliest_year: earliestYear,
      latest_year: latestYear,
      metrics: state.metrics,
      state: getRadarLearningState(),
    };
  } catch (err) {
    state.training_stage = `خطا در آموزش تاریخی ۱۰۰ ارز: ${err?.message || err}`;
    throw err;
  } finally {
    state.training_running = false;
  }
}

/**
 * Record a Radar recommendation strictly partitioned by DIRECTION ('PUMP' vs 'DUMP'), NEVER by symbol alone!
 * If a coin is introduced as DUMP on Day 1 and PUMP on Day 2, both live independently in
 * ledger.by_direction.DUMP and ledger.by_direction.PUMP and are evaluated strictly against their own direction.
 */
export function recordRadarIntroduction({
  symbol,
  direction, // 'PUMP' | 'DUMP' (or 'up' | 'down')
  price,
  score,
  ignition_stage = 'IGNITION_START',
  features = null,
  ts = Date.now(),
} = {}) {
  const sym = String(symbol || '').trim().toUpperCase();
  const px = Number(price);
  if (!sym || !Number.isFinite(px) || px <= 0) return null;

  const dirKey = (String(direction || '').toUpperCase() === 'DUMP' || String(direction || '').toLowerCase() === 'down')
    ? 'DUMP'
    : 'PUMP';

  const bucket = ledger.by_direction[dirKey];
  // Cooldown deduplication applies STRICTLY within the SAME (symbol + direction) bucket for 6 hours.
  // Opposite direction for the same symbol is NEVER blocked or overwritten!
  const sixHoursMs = 6 * 3600_000;
  const recentSameDir = bucket.find(e => e.symbol === sym && Math.abs(ts - (e.introduced_at || 0)) < sixHoursMs);
  if (recentSameDir) return recentSameDir;

  const dayStr = new Date(ts).toISOString().slice(0, 10);
  const compactFeatures = {};
  if (features && typeof features === 'object') {
    for (const f of FEATURE_META) {
      if (Number.isFinite(Number(features[f.key]))) {
        compactFeatures[f.key] = Number(features[f.key]);
      }
    }
  }

  const episode = {
    id: `${sym}|${dirKey}|${dayStr}_${ts}`,
    episode_key: `${sym}|${dirKey}|${dayStr}`,
    symbol: sym,
    direction: dirKey, // STRICT partition key: 'PUMP' or 'DUMP'
    introduced_at: ts,
    introduced_day: dayStr,
    entry_price: px,
    current_price: px,
    peak_favorable_pct: 0,
    max_adverse_pct: 0,
    current_return_pct: 0,
    final_return_pct: null,
    radar_score: Number(score || 0),
    ignition_stage,
    features: compactFeatures,
    status: 'open', // 'open' | 'resolved'
    hit: null,
    learned_applied: false,
    resolved_at: null,
    outcome_note_fa: 'در حال پایش جهت معرفی‌شده',
  };

  bucket.unshift(episode);
  if (bucket.length > 200) bucket.length = 200;
  persistLedger();
  return episode;
}

/**
 * Daily Self-Learning from Radar's own directional recommendations (PUMP & DUMP evaluated separately).
 * - Fetches live prices for open episodes.
 * - Computes return STRICTLY in each episode's own direction (PUMP = upside, DUMP = downside).
 * - Seals episodes that hit target (+3.0%), stop (-2.5%), or matured >= sealAgeHours (24h).
 * - Applies an online L2-regularized logistic weight update to weights.pump OR weights.dump independently.
 */
export async function runDailyRadarSelfLearning({ minAgeHours = 0.5, sealAgeHours = 24 } = {}) {
  const now = Date.now();
  const keys = FEATURE_META.map(f => f.key);
  const etaOnline = 0.08;
  const lambdaOnline = 0.012;

  let checked = 0;
  let newlyResolved = 0;
  let pumpWeightUpdates = 0;
  let dumpWeightUpdates = 0;

  // Deduplicate quote lookups per symbol (safe read-only live price map)
  const openSymbols = new Set();
  for (const dir of ['PUMP', 'DUMP']) {
    for (const ep of ledger.by_direction[dir]) {
      if (ep.status !== 'resolved') openSymbols.add(ep.symbol);
    }
  }

  const livePrices = new Map();
  const symArr = [...openSymbols].slice(0, 40);
  await Promise.all(symArr.map(async (sym) => {
    try {
      const q = await fetchLiveQuote(sym, 'spot', 'auto');
      if (q?.price > 0) livePrices.set(sym, q.price);
    } catch (_) {}
  }));

  for (const dir of ['PUMP', 'DUMP']) {
    const sideKey = dir === 'PUMP' ? 'pump' : 'dump';
    const w = state.weights[sideKey];
    const prior = DEFAULT_WEIGHTS[sideKey];

    for (const ep of ledger.by_direction[dir]) {
      if (ep.status === 'resolved') continue;
      const px = livePrices.get(ep.symbol);
      if (!px || !ep.entry_price) continue;
      checked++;

      const dirRetPct = dir === 'PUMP'
        ? ((px - ep.entry_price) / ep.entry_price) * 100
        : ((ep.entry_price - px) / ep.entry_price) * 100;

      ep.current_price = px;
      ep.current_return_pct = Number(dirRetPct.toFixed(2));
      if (dirRetPct > (ep.peak_favorable_pct || 0)) ep.peak_favorable_pct = Number(dirRetPct.toFixed(2));
      if (dirRetPct < (ep.max_adverse_pct || 0)) ep.max_adverse_pct = Number(dirRetPct.toFixed(2));

      const ageHours = (now - (ep.introduced_at || now)) / 3600_000;
      const hitTarget = ep.peak_favorable_pct >= 3.0;
      const hitInvalidation = dirRetPct <= -2.6;
      const matured = ageHours >= sealAgeHours;

      if (ageHours >= minAgeHours && (hitTarget || hitInvalidation || matured)) {
        const isWin = hitTarget || (matured && dirRetPct >= 1.5);
        ep.status = 'resolved';
        ep.hit = isWin;
        ep.final_return_pct = Number(dirRetPct.toFixed(2));
        ep.resolved_at = now;
        ep.outcome_note_fa = hitTarget
          ? `موفق در جهت ${dir === 'PUMP' ? 'پامپ' : 'دامپ'} (اوج +${ep.peak_favorable_pct}٪)`
          : hitInvalidation
            ? `ناموفق در جهت ${dir === 'PUMP' ? 'پامپ' : 'دامپ'} (${ep.final_return_pct}٪)`
            : isWin
              ? `بسته ۲۴ساعته مثبت در جهت ${dir === 'PUMP' ? 'پامپ' : 'دامپ'} (+${ep.final_return_pct}٪)`
              : `بسته ۲۴ساعته خنثی/منفی (${ep.final_return_pct}٪)`;

        newlyResolved++;

        // Online directional logistic gradient update using episode's own saved features
        if (!ep.learned_applied && ep.features && Object.keys(ep.features).length >= 5) {
          let z = w.bias;
          for (const k of keys) z += (w[k] ?? 0) * (ep.features[k] ?? 0);
          const p = sigmoid(z);
          const y = isWin ? 1 : 0;
          const err = y - p;
          w.bias = Number(clamp(w.bias + etaOnline * err - lambdaOnline * (w.bias - prior.bias), -3.2, 2.0).toFixed(3));
          for (const k of keys) {
            const xk = ep.features[k] ?? 0;
            const next = w[k] + etaOnline * err * xk - lambdaOnline * (w[k] - prior[k]);
            w[k] = Number((k === 'exhaustion_penalty' ? clamp(next, -3.8, -0.25) : clamp(next, 0.05, 3.5)).toFixed(3));
          }
          ep.learned_applied = true;
          if (dir === 'PUMP') {
            pumpWeightUpdates++;
            ledger.stats_by_direction.PUMP.daily_updates = (ledger.stats_by_direction.PUMP.daily_updates || 0) + 1;
          } else {
            dumpWeightUpdates++;
            ledger.stats_by_direction.DUMP.daily_updates = (ledger.stats_by_direction.DUMP.daily_updates || 0) + 1;
          }
        }
      }
    }
  }

  ledger.last_daily_learn_at = now;
  state.last_daily_learn_at = now;
  persistLedger();
  if (pumpWeightUpdates > 0 || dumpWeightUpdates > 0) {
    persistState();
  }

  return {
    ok: true,
    checked_open_episodes: checked,
    newly_resolved: newlyResolved,
    pump_weight_updates: pumpWeightUpdates,
    dump_weight_updates: dumpWeightUpdates,
    stats_by_direction: ledger.stats_by_direction,
    last_daily_learn_at: now,
  };
}

export function getRadarEpisodesLedger() {
  recomputeDirectionStats();
  return {
    schema_version: ledger.schema_version,
    updated_at: ledger.updated_at,
    last_daily_learn_at: ledger.last_daily_learn_at,
    partition_rule_fa: 'تمام معرفی‌ها، موفقیت‌ها و یادگیری روزانه صرفاً بر اساس جهت (پامپ مجزا از دامپ) تفکیک می‌شوند تا معرفیِ دو جهت متفاوت در دو روز برای یک ارز هرگز اشتباه محاسبه نشود.',
    stats_by_direction: ledger.stats_by_direction,
    by_direction: {
      PUMP: (ledger.by_direction.PUMP || []).slice(0, 40),
      DUMP: (ledger.by_direction.DUMP || []).slice(0, 40),
    },
  };
}

export function getRadarLearningState() {
  recomputeDirectionStats();
  return {
    ...state,
    model_file: 'models/radar/radar_weights_v4.model.json',
    ledger_file: 'models/radar/radar_episodes_ledger.json',
    direction_stats: ledger.stats_by_direction,
    recent_directional_episodes: {
      PUMP: (ledger.by_direction.PUMP || []).slice(0, 12),
      DUMP: (ledger.by_direction.DUMP || []).slice(0, 12),
    },
    formula: {
      scoring_equation: 'P_early(x) = σ(w₀ + w₁·x₁ + w₂·x₂ + w₃·x₃ + w₄·x₄ + w₅·x₅ + w₆·x₆ + w₇·x₇ + w₈·x₈ + w₉·x₉ − |w₁₀|·x₁₀) , Score = 100·P_early',
      update_equation: 'wᵢ(t+1) = (1 − λ)·wᵢ(t) + η · (1/N) · Σ (yₖ − σ(zₖ)) · xₖ,ᵢ   [تاریخچه ۲۰۱۵ تا الان + یادگیری روزانه مجزا برای پامپ و دامپ]',
      labeling_rule_fa: 'برچسب موفقیت (y=1): هر معرفی فقط بر اساس جهت خودش (PUMP یا DUMP) ارزیابی می‌شود و هرگز با معرفی جهت مخالف در روز بعدی ترکیب نمی‌شود.',
      features: FEATURE_META,
    },
  };
}
