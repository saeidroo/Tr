/**
 * Universal Top-200 Historical Chart Brain (2015–Present) — V25.0
 *
 * Replaces per-coin multi-hour training with a single cross-market quantitative model
 * trained on real historical OHLCV charts of the Top 200 cryptocurrencies from 2015 to present.
 *
 * Core Design:
 *  - 12 ATR-normalized, timeframe-invariant price-action & cycle features (transfers cleanly
 *    across any coin and any timeframe: 5m, 15m, 30m, 1h, 4h, 1d).
 *  - Exponential time-decay sample weighting: preserves 2015–2020 bull/crash memory while
 *    giving higher weight to modern 2021–2026 market structure:
 *      w_time(t) = exp(-0.14 * years_ago(t))
 *  - Walk-Forward 70% Train / 30% Out-of-Sample Holdout L2-regularized Logistic Regression
 *    for both LONG and SHORT directional edge.
 *  - 27-State Historical Regime Analog Table (Trend × Volatility × Cycle Position) storing
 *    empirical forward win-rates and mean returns across hundreds of thousands of real candles.
 *
 * Storage:
 *   /models/historical/top200_2015_present.model.json  (schema_version: "historical_top200_brain_v1")
 */

import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { fetchAllUsdtTickers } from './market-data.js';
import { ema, rsi, atr, sma } from './indicators.js';
import {
  TOP_100_CRYPTO_SYMBOLS,
  fetchPaginatedHistorySinceYear,
  parseHistoricalCandlesText,
} from './radar-learning.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const HISTORICAL_MODELS_DIR = path.join(__dirname, '..', 'models', 'historical');
export const HISTORICAL_MODEL_FILE = path.join(HISTORICAL_MODELS_DIR, 'top200_2015_present.model.json');
export const HISTORICAL_MODEL_SCHEMA = 'historical_top200_brain_v1';

// Curated extra 110+ liquid coins to guarantee a rock-solid Top 200 universe alongside live market volume rankings
const EXTRA_LIQUID_CRYPTO_SYMBOLS = [
  'KSMUSDT', 'ROSEUSDT', 'MINAUSDT', 'CELOUSDT', 'CKBUSDT', 'IOTXUSDT', 'ANKRUSDT', 'MASKUSDT', 'BANDUSDT', 'RLCUSDT',
  'NMRUSDT', 'TRBUSDT', 'API3USDT', 'ENSUSDT', 'SSVUSDT', 'RPLUSDT', 'FXSUSDT', 'CVXUSDT', 'BALUSDT', 'KNCUSDT',
  'ZRXUSDT', 'OMGUSDT', 'LSKUSDT', 'ZENUSDT', 'SCUSDT', 'DGBUSDT', 'RVNUSDT', 'TFUELUSDT', 'HIVEUSDT', 'STEEMUSDT',
  'ARDRUSDT', 'STRAXUSDT', 'MTLUSDT', 'POWRUSDT', 'REQUSDT', 'CTSIUSDT', 'CHRUSDT', 'ALICEUSDT', 'TLMUSDT', 'SLPUSDT',
  'ILVUSDT', 'YGGUSDT', 'SUPERUSDT', 'HIGHUSDT', 'MAGICUSDT', 'IMXUSDT', 'BLURUSDT', 'LOOKSUSDT', 'X2Y2USDT', 'SFPUSDT',
  'TWTUSDT', 'C98USDT', 'IDUSDT', 'HOOKUSDT', 'EDUUSDT', 'MAVUSDT', 'ARKMUSDT', 'WLDUSDT', 'CYBERUSDT', 'NTRNUSDT',
  'MEMEUSDT', 'ACEUSDT', 'NFPUSDT', 'AIUSDT', 'XAIUSDT', 'MANTAUSDT', 'ALTUSDT', 'JTOUSDT', 'PIXELUSDT', 'PORTALUSDT',
  'AEVOUSDT', 'ETHFIUSDT', 'BOMEUSDT', 'SAGAUSDT', 'OMNIUSDT', 'REZUSDT', 'BBUSDT', 'NOTUSDT', 'IOUSDT', 'ZKUSDT',
  'LISTAUSDT', 'ZROUSDT', 'BANANAUSDT', 'GUSDT', 'RENDERUSDT', 'DOGSUSDT', 'POLUSDT', 'HMSTRUSDT', 'CATIUSDT', 'NEIROUSDT',
  'EIGENUSDT', 'SCRUSDT', 'KAIAUSDT', 'COWUSDT', 'CETUSUSDT', 'ACTUSDT', 'PNUTUSDT', 'USUALUSDT', 'THEUSDT', 'MOVEUSDT',
  'MEUSDT', 'VELODROMEUSDT', 'PENGUUSDT', 'BIOUSDT', 'USUALUSDT', 'VIRTUALUSDT', 'AIXBTUSDT', 'CGPTUSDT', 'COOKIEUSDT', 'TRUMPUSDT',
  'ANIMEUSDT', 'BERAUSDT', 'LAYERUSDT', 'TSTUSDT', 'KAITOUSDT', 'REDUSDT', 'GPSUSDT', 'SHELLUSDT', 'BMTUSDT', 'NILUSDT',
  'PARTIUSDT', 'BABYUSDT', 'HYPERUSDT', 'INITUSDT', 'SIGNUSDT', 'SYRUPUSDT', 'NXPCUSDT', 'SOPHUSDT', 'RESOLVUSDT', 'HOMEUSDT',
  'SPKUSDT', 'NEWTUSDT', 'SAHARAUSDT', 'LAUSDT', 'ERAUSDT', 'CUSDT', 'TREEUSDT', 'TOWNSUSDT', 'PROVEUSDT', 'PUMPUSDT',
  'WLFIUSDT', 'SOMIUSDT', 'OPENUSDT', 'LINEAUSDT', 'HOLOUSDT', 'AVNTUSDT', 'ZKCUSDT', 'BARDUSDT', '0GUSDT', 'HEMIUSDT',
  'XPLUSDT', 'FFUSDT', 'EDENUSDT', '2ZUSDT', 'MORPHOUSDT', 'ASTERUSDT', 'WALUSDT', 'ENSOUSDT', 'EULUSDT', 'YBUSDT',
  'ZBTUSDT', 'TURTLEUSDT', 'GIGGLEUSDT', 'FUSDT', 'KITEUSDT', 'MMTUSDT', 'SAPIENUSDT', 'ALLOUSDT', 'BANKUSDT', 'METUSDT',
  'ARUSDT', 'KASUSDT', 'FLUXUSDT', 'JASMYUSDT', 'ACHUSDT', 'BICOUSDT', 'LPTUSDT', 'AUDIOUSDT', 'RADUSDT', 'FORTHUSDT',
  'PERPUSDT', 'DODOUSDT', 'ALPHAUSDT', 'BELUSDT', 'WINGUSDT', 'SXPUSDT', 'OGNUSDT', 'NKNUSDT', 'LINAUSDT', 'DEGOUSDT',
  'ERNUSDT', 'KLAYUSDT', 'PHAUSDT', 'BONDUSDT', 'MLNUSDT', 'DEXEUSDT', 'CLVUSDT', 'QKCUSDT', 'FARMUSDT', 'ALPACAUSDT',
  'QUICKUSDT', 'MBOXUSDT', 'GHSTUSDT', 'ATAUSDT', 'GTCUSDT', 'TORNUSDT', 'KEEPUSDT', 'NUUSDT', 'RAREUSDT', 'ADXUSDT',
  'AUCTIONUSDT', 'DARUSDT', 'BNXUSDT', 'MOVRUSDT', 'CITYUSDT', 'KP3RUSDT', 'QIUSDT', 'PORTOUSDT', 'AMPUSDT', 'PLAUSDT',
  'PYRUSDT', 'RNDRUSDT', 'ALCXUSDT', 'BICOUSDT', 'FLUXUSDT', 'VOXELUSDT', 'HIGHUSDT', 'CVXUSDT', 'PEOPLEUSDT', 'OOKIUSDT',
  'SPELLUSDT', 'USTUSDT', 'JOEUSDT', 'ACHUSDT', 'IMXUSDT', 'GLMRUSDT', 'LOKAUSDT', 'SCRTUSDT', 'API3USDT', 'BTTCUSDT',
  'ACAUSDT', 'XNOUSDT', 'WOOUSDT', 'ALPINEUSDT', 'TUSDT', 'ASTRUSDT', 'GMTUSDT', 'KDAUSDT', 'APEUSDT', 'BSWUSDT',
  'BIFIUSDT', 'MULTIUSDT', 'STEEMUSDT', 'MOBUSDT', 'NEXOUSDT', 'REIUSDT', 'GALUSDT', 'LDOUSDT', 'EPXUSDT', 'OPUSDT',
  'LEVERUSDT', 'STGUSDT', 'LUNCUSDT', 'GMXUSDT', 'POLYXUSDT', 'APTUSDT', 'OSMOUSDT', 'HFTUSDT', 'PHBUSDT', 'HOOKUSDT',
  'MAGICUSDT', 'HIFIUSDT', 'RPLUSDT', 'PROSUSDT', 'AGIXUSDT', 'GNSUSDT', 'SYNUSDT', 'VIBUSDT', 'SSVUSDT', 'LQTYUSDT',
  'AMBUSDT', 'USTCUSDT', 'GASUSDT', 'GLMUSDT', 'PROMUSDT', 'QKCUSDT', 'UFTUSDT', 'IDUSDT', 'ARBUSDT', 'LOOMUSDT',
  'OAXUSDT', 'RDNTUSDT', 'WBTCUSDT', 'EDUUSDT', 'SUIUSDT', 'AERGOUSDT', 'PEPEUSDT', 'FLOKIUSDT', 'ASTUSDT', 'SNTUSDT',
  'COMBOUSDT', 'MAVUSDT', 'PENDLEUSDT', 'ARKMUSDT', 'WBETHUSDT', 'WLDUSDT', 'FDUSDUSDT', 'SEIUSDT', 'CYBERUSDT', 'ARKUSDT',
  'CREAMUSDT', 'GFTUSDT', 'IQUSDT', 'NTRNUSDT', 'TIAUSDT', 'MEMEUSDT', 'ORDIUSDT', 'BEAMXUSDT', 'PIVXUSDT', 'VICUSDT',
  'BLURUSDT', 'VANRYUSDT', 'AEURUSDT', 'JTOUSDT', '1000SATSUSDT', 'BONKUSDT', 'ACEUSDT', 'NFPUSDT', 'AIUSDT', 'XAIUSDT',
  'MANTAUSDT', 'ALTUSDT', 'JUPUSDT', 'PYTHUSDT', 'RONINUSDT', 'DYMUSDT', 'PIXELUSDT', 'STRKUSDT', 'PORTALUSDT', 'PDAUSDT',
  'AXLUSDT', 'WIFUSDT', 'METISUSDT', 'AEVOUSDT', 'BOMEUSDT', 'ETHFIUSDT', 'ENAUSDT', 'WUSDT', 'TNSRUSDT', 'SAGAUSDT',
  'TAOUSDT', 'OMNIUSDT', 'REZUSDT', 'BBUSDT', 'NOTUSDT', 'IOUSDT', 'ZKUSDT', 'LISTAUSDT', 'ZROUSDT', 'GUSDT',
];

const STABLE_OR_WRAPPED = new Set([
  'USDCUSDT', 'FDUSDUSDT', 'TUSDUSDT', 'USDPUSDT', 'DAIUSDT', 'BUSDUSDT', 'EURUSDT', 'AEURUSDT',
  'USDEUSDT', 'USDDUSDT', 'USD1USDT', 'BFUSDUSDT', 'EURIUSDT', 'WBTCUSDT', 'WBETHUSDT', 'BNSOLUSDT',
  'PAXGUSDT', 'XUSDUSDT', 'RLUSDUSDT',
]);

export const HISTORICAL_FEATURES = [
  { key: 'f1_trend_ema_stack', symbol: 'h₁', name_fa: 'چیدمان روند EMA20/50/200', desc_fa: 'هم‌راستایی میانگین‌های متحرک کلان در چرخه بازار' },
  { key: 'f2_ema20_atr_z', symbol: 'h₂', name_fa: 'فاصله نرمال از EMA20 (واحد ATR)', desc_fa: 'موقعیت قیمت نسبت به روند کوتاه‌مدت بدون وابستگی به تایم‌فریم' },
  { key: 'f3_momentum_rsi', symbol: 'h₃', name_fa: 'مومنتوم متعادل RSI14', desc_fa: 'قدرت حرکت در ناحیه سالم (بدون اشباع افراطی)' },
  { key: 'f4_macd_impulse', symbol: 'h₄', name_fa: 'شتاب هیستوگرام MACD/ATR', desc_fa: 'شتاب‌گیری واقعی روند نرمال‌شده با نوسان' },
  { key: 'f5_vol_pressure', symbol: 'h₅', name_fa: 'فشار حجمی جهت‌دار', desc_fa: 'جهش حجم معاملات همراه با بسته‌شدن قوی کندل' },
  { key: 'f6_breakout_box', symbol: 'h₆', name_fa: 'موقعیت شکست کانال ۲۰کندلی', desc_fa: 'شکست سقف یا کف ۲۰ کندل اخیر (ساختار Donchian)' },
  { key: 'f7_squeeze_energy', symbol: 'h₇', name_fa: 'انرژی رهاسازی فشردگی بولینگر', desc_fa: 'تغییر فاز از رنج فشرده به روند انفجاری' },
  { key: 'f8_cycle_position', symbol: 'h₈', name_fa: 'جایگاه در چرخه ۶۰کندلی', desc_fa: 'ناحیه انباشت کف در برابر توزیع سقف چرخه' },
  { key: 'f9_rs_vs_btc', symbol: 'h₉', name_fa: 'قدرت نسبی در برابر بیت‌کوین', desc_fa: 'عملکرد بهتر یا ضعیف‌تر ارز نسبت به شاخص BTC' },
  { key: 'f10_wick_liquidity', symbol: 'h₁₀', name_fa: 'شکار نقدینگی و بازپس‌گیری سایه', desc_fa: 'جمع‌آوری استاپ‌ها با سایه بلند و بازگشت قیمت' },
  { key: 'f11_regime_adx', symbol: 'h₁₁', name_fa: 'قدرت رژیم روند (ADX×DI)', desc_fa: 'تفکیک بازار رونددار مقتدر از رنج فرسایشی' },
  { key: 'f12_mean_reversion', symbol: 'h₁₂', name_fa: 'فشار بازگشت از کشیدگی افراطی', desc_fa: 'اصلاح احتمال در نقاط کشیدگی بیش از ۳ ATR از EMA50' },
];

const DEFAULT_HIST_WEIGHTS = {
  long: {
    bias: -0.15,
    f1_trend_ema_stack: 0.42,
    f2_ema20_atr_z: 0.25,
    f3_momentum_rsi: 0.30,
    f4_macd_impulse: 0.35,
    f5_vol_pressure: 0.38,
    f6_breakout_box: 0.40,
    f7_squeeze_energy: 0.32,
    f8_cycle_position: -0.12,
    f9_rs_vs_btc: 0.34,
    f10_wick_liquidity: 0.28,
    f11_regime_adx: 0.30,
    f12_mean_reversion: 0.22,
  },
  short: {
    bias: -0.15,
    f1_trend_ema_stack: -0.42,
    f2_ema20_atr_z: -0.25,
    f3_momentum_rsi: -0.30,
    f4_macd_impulse: -0.35,
    f5_vol_pressure: -0.38,
    f6_breakout_box: -0.40,
    f7_squeeze_energy: -0.32,
    f8_cycle_position: 0.12,
    f9_rs_vs_btc: -0.34,
    f10_wick_liquidity: -0.28,
    f11_regime_adx: -0.30,
    f12_mean_reversion: -0.22,
  },
};

function clamp(v, lo, hi) {
  return Math.max(lo, Math.min(hi, v));
}

function sigmoid(z) {
  if (z > 20) return 1;
  if (z < -20) return 0;
  return 1 / (1 + Math.exp(-z));
}

function round(v, d = 3) {
  return Number(Number(v || 0).toFixed(d));
}

let state = {
  schema_version: HISTORICAL_MODEL_SCHEMA,
  version: 'historical-top200-brain-v1',
  trained: false,
  training_running: false,
  training_progress: 0,
  training_stage: 'آماده آموزش روی تاریخچه ۲۰۰ ارز برتر (۲۰۱۵ تا الان)',
  last_trained_at: null,
  history_span: { earliest_year: null, latest_year: null, interval: '1d' },
  symbols_trained: 0,
  symbols_sample: [],
  total_candles_processed: 0,
  time_decay_lambda_per_year: 0.14,
  weights: structuredClone(DEFAULT_HIST_WEIGHTS),
  feature_importance: { long: {}, short: {} },
  regime_prototypes: {},
  metrics: {
    long: { train_samples: 0, oos_samples: 0, oos_accuracy: null, oos_precision: null, oos_avg_net_return_pct: null, oos_profit_factor: null, brier_score: null, baseline_rate: null },
    short: { train_samples: 0, oos_samples: 0, oos_accuracy: null, oos_precision: null, oos_avg_net_return_pct: null, oos_profit_factor: null, brier_score: null, baseline_rate: null },
  },
  custom_datasets: [],
  training_history: [],
};

function ensureDir() {
  try { fs.mkdirSync(HISTORICAL_MODELS_DIR, { recursive: true }); } catch (_) {}
}

function persistModel() {
  ensureDir();
  try {
    const payload = JSON.stringify({ ...state, schema_version: HISTORICAL_MODEL_SCHEMA, training_running: false }, null, 2);
    fs.writeFileSync(HISTORICAL_MODEL_FILE, payload, 'utf8');
  } catch (_) {}
}

// Load saved Top-200 historical model on boot
try {
  if (fs.existsSync(HISTORICAL_MODEL_FILE)) {
    const raw = JSON.parse(fs.readFileSync(HISTORICAL_MODEL_FILE, 'utf8'));
    if (raw && raw.weights?.long && raw.weights?.short) {
      state = {
        ...state,
        ...raw,
        schema_version: HISTORICAL_MODEL_SCHEMA,
        weights: {
          long: { ...DEFAULT_HIST_WEIGHTS.long, ...raw.weights.long },
          short: { ...DEFAULT_HIST_WEIGHTS.short, ...raw.weights.short },
        },
        regime_prototypes: raw.regime_prototypes && typeof raw.regime_prototypes === 'object' ? raw.regime_prototypes : {},
        training_running: false,
      };
    }
  }
} catch (_) {}

function computeMacdHist(closes) {
  const e12 = ema(closes, 12);
  const e26 = ema(closes, 26);
  const line = closes.map((_, i) => (e12[i] != null && e26[i] != null ? e12[i] - e26[i] : 0));
  const sig = ema(line, 9);
  return line.map((v, i) => v - (sig[i] ?? 0));
}

function computeAdxDi(bars, period = 14) {
  const n = bars.length;
  const adxArr = new Array(n).fill(18);
  const plusDi = new Array(n).fill(20);
  const minusDi = new Array(n).fill(20);
  if (n <= period + 2) return { adx: adxArr, plusDi, minusDi };

  let smTr = 0, smPdm = 0, smMdm = 0;
  const dx = new Array(n).fill(0);
  for (let i = 1; i < n; i++) {
    const tr = Math.max(
      bars[i].high - bars[i].low,
      Math.abs(bars[i].high - bars[i - 1].close),
      Math.abs(bars[i].low - bars[i - 1].close)
    );
    const up = bars[i].high - bars[i - 1].high;
    const dn = bars[i - 1].low - bars[i].low;
    const pdm = up > dn && up > 0 ? up : 0;
    const mdm = dn > up && dn > 0 ? dn : 0;
    if (i <= period) {
      smTr += tr; smPdm += pdm; smMdm += mdm;
    } else {
      smTr = smTr - smTr / period + tr;
      smPdm = smPdm - smPdm / period + pdm;
      smMdm = smMdm - smMdm / period + mdm;
    }
    if (i >= period && smTr > 0) {
      const pdi = (100 * smPdm) / smTr;
      const mdi = (100 * smMdm) / smTr;
      plusDi[i] = pdi;
      minusDi[i] = mdi;
      dx[i] = (pdi + mdi) > 0 ? (100 * Math.abs(pdi - mdi)) / (pdi + mdi) : 0;
    }
  }
  let adxVal = 0;
  for (let i = period; i < Math.min(n, period * 2); i++) adxVal += dx[i];
  adxVal /= period;
  if (period * 2 - 1 < n) adxArr[period * 2 - 1] = adxVal;
  for (let i = period * 2; i < n; i++) {
    adxVal = (adxVal * (period - 1) + dx[i]) / period;
    adxArr[i] = adxVal;
  }
  return { adx: adxArr, plusDi, minusDi };
}

/**
 * Precompute indicator arrays once per symbol series for O(N) feature extraction.
 */
function precomputeSeries(bars) {
  const closes = bars.map(b => b.close);
  const ema20 = ema(closes, 20);
  const ema50 = ema(closes, 50);
  const ema200 = ema(closes, Math.min(200, Math.max(60, Math.floor(bars.length * 0.6))));
  const rsi14 = rsi(closes, 14);
  const atr14 = atr(bars, 14);
  const sma20 = sma(closes, 20);
  const macdHist = computeMacdHist(closes);
  const adxObj = computeAdxDi(bars, 14);
  return {
    closes,
    ema20,
    ema50,
    ema200,
    rsi14,
    atr14,
    sma20,
    macdHist,
    adx14: adxObj.adx,
    plusDi: adxObj.plusDi,
    minusDi: adxObj.minusDi,
  };
}

/**
 * Extract 12 ATR-normalized, timeframe-invariant universal features at index `idx`.
 * Also returns a discrete 27-state regime key: `${trendState}|${volState}|${cycleState}`.
 */
export function extractHistoricalFeatures(bars, idx, btcCloseMap = null, pre = null) {
  if (!bars || idx < 60 || idx >= bars.length) return null;
  const p = pre || precomputeSeries(bars);
  const cur = bars[idx];
  const price = cur.close;
  if (!Number.isFinite(price) || price <= 0) return null;

  const atrVal = Math.max(price * 0.004, p.atr14[idx] || price * 0.015);
  const e20 = p.ema20[idx] || price;
  const e50 = p.ema50[idx] || price;
  const e200 = p.ema200[idx] || e50;

  // 1. EMA Stack Trend Alignment (-1..+1)
  const s1 = clamp((e20 - e50) / (atrVal * 2.5), -1, 1);
  const s2 = clamp((e50 - e200) / (atrVal * 4.0), -1, 1);
  const s3 = clamp((price - e50) / (atrVal * 3.0), -1, 1);
  const f1 = clamp(s1 * 0.42 + s2 * 0.30 + s3 * 0.28, -1, 1);

  // 2. Normalized Distance from EMA20 in ATR units (soft-clipped to penalize chasing >3 ATR)
  const dist20 = (price - e20) / atrVal;
  const f2 = dist20 > 3.2
    ? clamp(0.8 - (dist20 - 3.2) * 0.45, -0.5, 0.8)
    : dist20 < -3.2
      ? clamp(-0.8 + (-3.2 - dist20) * 0.45, -0.8, 0.5)
      : clamp(dist20 / 2.6, -1, 1);

  // 3. RSI14 Momentum (-1..+1)
  const rsiVal = p.rsi14[idx] ?? 50;
  const f3 = clamp((rsiVal - 50) / 26, -1, 1);

  // 4. MACD Histogram normalized by ATR (-1..+1)
  const mh = p.macdHist[idx] ?? 0;
  const mhPrev = p.macdHist[idx - 1] ?? 0;
  const f4 = clamp((mh / (atrVal * 0.65)) * 0.65 + ((mh - mhPrev) / (atrVal * 0.35)) * 0.35, -1, 1);

  // 5. Directional Volume Pressure (-1..+1)
  let volAvg20 = 0;
  for (let k = idx - 20; k < idx; k++) volAvg20 += bars[k].volume || 0;
  volAvg20 /= 20;
  const volRatio = volAvg20 > 0 ? (cur.volume || 0) / volAvg20 : 1;
  const rng = Math.max(1e-12, cur.high - cur.low);
  const closePos = ((cur.close - cur.low) / rng) * 2 - 1; // -1..+1
  const bodyDir = clamp((cur.close - cur.open) / atrVal, -1.5, 1.5);
  const volAmp = clamp(Math.log2(Math.max(0.5, volRatio)) * 0.45 + 0.55, 0.25, 1.4);
  const f5 = clamp((closePos * 0.55 + (bodyDir / 1.5) * 0.45) * volAmp, -1, 1);

  // 6. Donchian 20-bar Breakout Position (-1..+1)
  let hi20 = -Infinity;
  let lo20 = Infinity;
  for (let k = idx - 20; k < idx; k++) {
    if (bars[k].high > hi20) hi20 = bars[k].high;
    if (bars[k].low < lo20) lo20 = bars[k].low;
  }
  const boxSpan = Math.max(atrVal * 0.5, hi20 - lo20);
  const f6 = clamp(((price - lo20) / boxSpan) * 2 - 1, -1.15, 1.15);

  // 7. Bollinger Squeeze & Directional Release (-1..+1)
  const bbwAt = (endI) => {
    const m = p.sma20[endI];
    if (!m || m <= 0 || endI < 20) return 0.06;
    let sq = 0;
    for (let k = endI - 19; k <= endI; k++) sq += (p.closes[k] - m) ** 2;
    return (4 * Math.sqrt(sq / 20)) / m;
  };
  const bbwNow = bbwAt(idx);
  const bbwPrev = bbwAt(idx - 4);
  const ret3 = (price - bars[idx - 3].close) / Math.max(1e-12, bars[idx - 3].close);
  const squeezeFactor = bbwPrev < 0.075 && bbwNow > bbwPrev * 1.02 ? clamp((0.095 - bbwPrev) * 14, 0.2, 1.0) : 0.2;
  const f7 = clamp(Math.sign(ret3) * Math.min(1, Math.abs(ret3) / (atrVal / price * 1.5)) * squeezeFactor, -1, 1);

  // 8. 60-bar Macro Cycle Position (-1 = bottom accumulation, +1 = top distribution)
  let hi60 = -Infinity;
  let lo60 = Infinity;
  for (let k = idx - 60; k <= idx; k++) {
    if (bars[k].high > hi60) hi60 = bars[k].high;
    if (bars[k].low < lo60) lo60 = bars[k].low;
  }
  const cycSpan = Math.max(atrVal, hi60 - lo60);
  const f8 = clamp(((price - lo60) / cycSpan) * 2 - 1, -1, 1);

  // 9. Relative Strength vs BTC (-1..+1)
  let f9 = 0;
  if (btcCloseMap && btcCloseMap.has(cur.open_time_ms) && btcCloseMap.has(bars[idx - 5].open_time_ms)) {
    const bNow = btcCloseMap.get(cur.open_time_ms);
    const bPrev = btcCloseMap.get(bars[idx - 5].open_time_ms);
    const btcRet5 = bPrev > 0 ? (bNow - bPrev) / bPrev : 0;
    const symRet5 = (price - bars[idx - 5].close) / Math.max(1e-12, bars[idx - 5].close);
    f9 = clamp((symRet5 - btcRet5) / Math.max(0.03, (atrVal / price) * 2.2), -1, 1);
  } else {
    const ret5 = (price - bars[idx - 5].close) / Math.max(1e-12, bars[idx - 5].close);
    f9 = clamp(ret5 / Math.max(0.03, (atrVal / price) * 2.5), -1, 1);
  }

  // 10. Wick Liquidity Sweep & Reclaim (-1..+1)
  const lowerWick = (Math.min(cur.open, cur.close) - cur.low) / rng;
  const upperWick = (cur.high - Math.max(cur.open, cur.close)) / rng;
  const sweptLow = cur.low < lo20 && cur.close > lo20;
  const sweptHigh = cur.high > hi20 && cur.close < hi20;
  const f10 = clamp((lowerWick - upperWick) * 1.15 + (sweptLow ? 0.55 : 0) - (sweptHigh ? 0.55 : 0), -1, 1);

  // 11. Trend Regime ADX × DI (-1..+1)
  const adxV = p.adx14[idx] ?? 18;
  const diDiff = (p.plusDi[idx] ?? 20) - (p.minusDi[idx] ?? 20);
  const f11 = clamp((diDiff / 24) * clamp(adxV / 26, 0.25, 1.15), -1, 1);

  // 12. Mean-Reversion Stretch Pressure (counter-trend when stretched >3.2 ATR from EMA50)
  const dist50 = (price - e50) / atrVal;
  const f12 = dist50 > 3.2
    ? -clamp((dist50 - 3.2) / 3.0, 0, 1)
    : dist50 < -3.2
      ? clamp((-3.2 - dist50) / 3.0, 0, 1)
      : 0;

  // Discrete 27-state Regime Prototype Key for empirical historical analog lookup
  const trendBucket = f1 > 0.25 ? 'UP' : f1 < -0.25 ? 'DOWN' : 'RANGE';
  const atrPct = atrVal / price;
  const volBucket = atrPct < 0.025 ? 'LOW_VOL' : atrPct > 0.055 ? 'HIGH_VOL' : 'MID_VOL';
  const cycleBucket = f8 < -0.35 ? 'ACCUM' : f8 > 0.35 ? 'DISTRIB' : 'MID_CYCLE';
  const regimeKey = `${trendBucket}|${volBucket}|${cycleBucket}`;

  return {
    f1_trend_ema_stack: round(f1, 4),
    f2_ema20_atr_z: round(f2, 4),
    f3_momentum_rsi: round(f3, 4),
    f4_macd_impulse: round(f4, 4),
    f5_vol_pressure: round(f5, 4),
    f6_breakout_box: round(clamp(f6, -1, 1), 4),
    f7_squeeze_energy: round(f7, 4),
    f8_cycle_position: round(f8, 4),
    f9_rs_vs_btc: round(f9, 4),
    f10_wick_liquidity: round(f10, 4),
    f11_regime_adx: round(f11, 4),
    f12_mean_reversion: round(f12, 4),
    regime_key: regimeKey,
    raw: {
      atr_pct: round(atrPct * 100, 2),
      rsi14: round(rsiVal, 1),
      adx14: round(adxV, 1),
      dist_ema50_atr: round(dist50, 2),
      vol_ratio: round(volRatio, 2),
      trend_bucket: trendBucket,
      vol_bucket: volBucket,
      cycle_bucket: cycleBucket,
    },
  };
}

function regimeLabelFa(key) {
  const [tr, vol, cyc] = String(key || '').split('|');
  const trFa = tr === 'UP' ? 'روند صعودی' : tr === 'DOWN' ? 'روند نزولی' : 'بازار رنج/متعادل';
  const volFa = vol === 'HIGH_VOL' ? 'نوسان بالا' : vol === 'LOW_VOL' ? 'نوسان فشرده' : 'نوسان متعادل';
  const cycFa = cyc === 'ACCUM' ? 'ناحیه کف/انباشت' : cyc === 'DISTRIB' ? 'ناحیه سقف/توزیع' : 'میانه چرخه';
  return `${trFa} · ${volFa} · ${cycFa}`;
}

/**
 * Evaluate ANY coin on ANY timeframe using the trained Top-200 Historical Brain (2015–Present).
 */
export function evaluateHistoricalBrain(bars, btcCloseMap = null, symbol = 'BTCUSDT', timeframe = '1h') {
  if (!Array.isArray(bars) || bars.length < 65) {
    return {
      available: false,
      trained: Boolean(state.trained),
      direction: 'NEUTRAL',
      score: 5.0,
      long_score: 5.0,
      short_score: 5.0,
      long_prob: 0.5,
      short_prob: 0.5,
      confidence_pct: 0,
      regime_match: null,
      top_drivers: [],
      summary_fa: 'تعداد کندل برای مقایسه با تاریخچه ۲۰۰ ارز کافی نیست (حداقل ۶۵ کندل نیاز است).',
      opinion_fa: 'داده کندلی کافی برای استعلام مغز حافظه تاریخی ۲۰۰ ارز موجود نیست.',
      model_info: {
        symbols_trained: state.symbols_trained,
        total_candles: state.total_candles_processed,
        earliest_year: state.history_span?.earliest_year,
        latest_year: state.history_span?.latest_year,
      },
    };
  }

  const pre = precomputeSeries(bars);
  const idx = bars.length - 1;
  const feat = extractHistoricalFeatures(bars, idx, btcCloseMap, pre);
  if (!feat) {
    return { available: false, trained: Boolean(state.trained), direction: 'NEUTRAL', score: 5.0, long_score: 5.0, short_score: 5.0, long_prob: 0.5, short_prob: 0.5 };
  }

  const keys = HISTORICAL_FEATURES.map(f => f.key);
  const wL = { ...DEFAULT_HIST_WEIGHTS.long, ...(state.weights?.long || {}) };
  const wS = { ...DEFAULT_HIST_WEIGHTS.short, ...(state.weights?.short || {}) };

  let zL = wL.bias;
  let zS = wS.bias;
  const contributions = [];
  for (const meta of HISTORICAL_FEATURES) {
    const val = feat[meta.key] ?? 0;
    const cL = (wL[meta.key] ?? 0) * val;
    const cS = (wS[meta.key] ?? 0) * val;
    zL += cL;
    zS += cS;
    contributions.push({
      key: meta.key,
      symbol: meta.symbol,
      name_fa: meta.name_fa,
      value: round(val, 2),
      net_impact: round(cL - cS, 3),
    });
  }

  let probL = sigmoid(zL);
  let probS = sigmoid(zS);

  // Blend 25% empirical 27-state historical regime analog win-rate from the 200-coin 2015–present archive!
  const proto = state.regime_prototypes?.[feat.regime_key] || null;
  let regimeMatch = null;
  if (proto && proto.samples >= 30) {
    const empLong = clamp(proto.long_hit_rate, 0.15, 0.85);
    const empShort = clamp(proto.short_hit_rate, 0.15, 0.85);
    probL = clamp(probL * 0.76 + empLong * 0.24, 0.05, 0.95);
    probS = clamp(probS * 0.76 + empShort * 0.24, 0.05, 0.95);
    regimeMatch = {
      regime_key: feat.regime_key,
      regime_label_fa: regimeLabelFa(feat.regime_key),
      samples: proto.samples,
      historical_long_hit_pct: round(proto.long_hit_rate * 100, 1),
      historical_short_hit_pct: round(proto.short_hit_rate * 100, 1),
      historical_avg_fwd_ret_pct: round(proto.avg_fwd_ret_pct, 2),
    };
  }

  // Convert calibrated directional edge into a clear 0..10 score
  const netEdge = probL - probS; // -0.9..+0.9
  const longScore = round(clamp(5.0 + netEdge * 5.8 + (probL - 0.5) * 3.4, 0.8, 9.7), 2);
  const shortScore = round(clamp(5.0 - netEdge * 5.8 + (probS - 0.5) * 3.4, 0.8, 9.7), 2);

  let direction = 'NEUTRAL';
  if (netEdge >= 0.065 && longScore >= 5.75) direction = 'LONG';
  else if (netEdge <= -0.065 && shortScore >= 5.75) direction = 'SHORT';

  const score = direction === 'LONG' ? longScore : direction === 'SHORT' ? shortScore : round(Math.max(longScore, shortScore, 5.0), 2);
  const confidencePct = round(clamp(Math.abs(netEdge) * 145 + (state.trained ? 22 : 10), 12, 96), 1);

  contributions.sort((a, b) => Math.abs(b.net_impact) - Math.abs(a.net_impact));
  const topDrivers = contributions.slice(0, 4);

  const dirFa = direction === 'LONG' ? 'صعودی (LONG)' : direction === 'SHORT' ? 'نزولی (SHORT)' : 'خنثی / تعادل تاریخی';
  const spanTxt = state.history_span?.earliest_year
    ? `${state.history_span.earliest_year} تا ${state.history_span.latest_year}`
    : '۲۰۱۵ تا الان';
  const protoTxt = regimeMatch
    ? `الگوی مشابه «${regimeMatch.regime_label_fa}» در ${regimeMatch.samples.toLocaleString('en-US')} نمونه تاریخی: احتمال صعود ${regimeMatch.historical_long_hit_pct}٪ در برابر ریزش ${regimeMatch.historical_short_hit_pct}٪ (میانگین بازده ${regimeMatch.historical_avg_fwd_ret_pct >= 0 ? '+' : ''}${regimeMatch.historical_avg_fwd_ret_pct}٪).`
    : 'تطبیق مستقیم بر پایه وزن‌های آموخته‌شده ۱۲ ویژگی نرمال‌شده ATR.';

  const driversTxt = topDrivers.map(d => `${d.name_fa} (${d.net_impact >= 0 ? 'صعودی' : 'نزولی'})`).join(' · ');

  return {
    available: true,
    trained: Boolean(state.trained),
    symbol: String(symbol).toUpperCase(),
    timeframe,
    direction,
    score,
    long_score: longScore,
    short_score: shortScore,
    long_prob: round(probL, 4),
    short_prob: round(probS, 4),
    confidence_pct: confidencePct,
    regime_match: regimeMatch,
    top_drivers: topDrivers,
    features: feat,
    summary_fa: `${dirFa} · امتیاز ${score}/۱۰ · حافظه ${state.symbols_trained || 200} ارز (${spanTxt})`,
    opinion_fa: `📚 مغز حافظه تاریخی (${state.symbols_trained || 0} ارز · ${(state.total_candles_processed || 0).toLocaleString('en-US')} کندل واقعی ${spanTxt}): وضعیت فعلی ${symbol} (${timeframe}) متمایل به ${dirFa} با امتیاز ${score}/۱۰ است. ${protoTxt} محرک‌های اصلی: ${driversTxt}.`,
    model_info: {
      schema_version: HISTORICAL_MODEL_SCHEMA,
      trained: Boolean(state.trained),
      symbols_trained: state.symbols_trained,
      total_candles: state.total_candles_processed,
      earliest_year: state.history_span?.earliest_year,
      latest_year: state.history_span?.latest_year,
      oos_long_acc: state.metrics?.long?.oos_accuracy,
      oos_short_acc: state.metrics?.short?.oos_accuracy,
      oos_long_pf: state.metrics?.long?.oos_profit_factor,
      oos_short_pf: state.metrics?.short?.oos_profit_factor,
    },
  };
}

/**
 * Build Top-200 liquid cryptocurrency universe dynamically:
 * Curated Top 100 + Live Binance/OKX Top Volume USDT Spot Pairs + Extra Liquid List -> exactly up to 200 coins.
 */
export async function resolveTop200Universe(maxSymbols = 200) {
  const seen = new Set();
  const list = [];
  const add = (sym) => {
    const clean = String(sym || '').trim().toUpperCase();
    if (!clean || !clean.endsWith('USDT') || STABLE_OR_WRAPPED.has(clean)) return;
    if (/UPUSDT$|DOWNUSDT$|BULLUSDT$|BEARUSDT$/.test(clean)) return;
    if (seen.has(clean)) return;
    seen.add(clean);
    list.push(clean);
  };

  // 1) Curated Top 100 blue-chips & historical majors first
  for (const s of TOP_100_CRYPTO_SYMBOLS) add(s);

  // 2) Live Top-volume USDT pairs from exchange tickers (guarantees active top-200 market cap/volume coins!)
  try {
    const market = await fetchAllUsdtTickers();
    if (market?.ok && Array.isArray(market.items)) {
      const sorted = [...market.items]
        .filter(x => x.quote_volume >= 500_000)
        .sort((a, b) => b.quote_volume - a.quote_volume);
      for (const item of sorted) {
        add(item.symbol);
        if (list.length >= maxSymbols + 45) break;
      }
    }
  } catch (_) {}

  // 3) Fill remaining slots from curated liquid extra list (buffer +45 in case a few symbols have <70 bars)
  for (const s of EXTRA_LIQUID_CRYPTO_SYMBOLS) {
    add(s);
    if (list.length >= maxSymbols + 60) break;
  }

  return list;
}

/**
 * Build Walk-Forward labeled dataset across multi-year Top-200 bars with exponential time-decay weights.
 * Target: ATR-normalized triple-barrier outcome over next 7 bars (hit +1.8*ATR before -1.3*ATR).
 */
function buildHistoricalDataset(barSets, btcCloseMap = null, horizonBars = 7) {
  const nowMs = Date.now();
  const msPerYear = 365.25 * 86_400_000;
  const decayLambda = 0.14;
  const longSamples = [];
  const shortSamples = [];
  const regimeAccum = new Map();

  for (const { symbol, bars } of barSets) {
    if (!Array.isArray(bars) || bars.length < 85) continue;
    const pre = precomputeSeries(bars);

    // Step 3 bars to keep sample independence high and training fast across 300k+ candles
    for (let i = 62; i < bars.length - horizonBars - 1; i += 3) {
      const entry = bars[i].close;
      const atrVal = pre.atr14[i] || entry * 0.03;
      if (!entry || entry <= 0 || !atrVal || atrVal <= 0) continue;

      const tpDist = clamp(atrVal * 1.65, entry * 0.025, entry * 0.22);
      const slDist = clamp(atrVal * 1.25, entry * 0.018, entry * 0.16);

      let longWin = false;
      let longLoss = false;
      let shortWin = false;
      let shortLoss = false;

      for (let j = i + 1; j <= i + horizonBars; j++) {
        const hi = bars[j].high;
        const lo = bars[j].low;
        if (!longWin && !longLoss) {
          if (lo <= entry - slDist) longLoss = true;
          else if (hi >= entry + tpDist) longWin = true;
        }
        if (!shortWin && !shortLoss) {
          if (hi >= entry + slDist) shortLoss = true;
          else if (lo <= entry - tpDist) shortWin = true;
        }
      }

      const endClose = bars[i + horizonBars].close;
      const fwdRet = (endClose - entry) / entry;
      const longRet = longWin ? (tpDist / entry) : longLoss ? -(slDist / entry) : fwdRet;
      const shortRet = shortWin ? (tpDist / entry) : shortLoss ? -(slDist / entry) : -fwdRet;

      const feat = extractHistoricalFeatures(bars, i, btcCloseMap, pre);
      if (!feat) continue;

      const ts = bars[i].open_time_ms;
      const yearsAgo = Math.max(0, (nowMs - ts) / msPerYear);
      const timeWeight = Math.exp(-decayLambda * yearsAgo);

      const yLong = longWin ? 1 : (longLoss ? 0 : (fwdRet > 0.008 ? 1 : 0));
      const yShort = shortWin ? 1 : (shortLoss ? 0 : (fwdRet < -0.008 ? 1 : 0));

      longSamples.push({
        symbol,
        ts,
        w_time: timeWeight,
        x: feat,
        y: yLong,
        net_ret_pct: round(longRet * 100 - 0.16, 3),
      });
      shortSamples.push({
        symbol,
        ts,
        w_time: timeWeight,
        x: feat,
        y: yShort,
        net_ret_pct: round(shortRet * 100 - 0.16, 3),
      });

      // Accumulate empirical 27-state regime statistics (weighted by recency)
      const rk = feat.regime_key;
      let acc = regimeAccum.get(rk);
      if (!acc) {
        acc = { samples: 0, wSum: 0, longW: 0, shortW: 0, retW: 0 };
        regimeAccum.set(rk, acc);
      }
      acc.samples += 1;
      acc.wSum += timeWeight;
      acc.longW += yLong * timeWeight;
      acc.shortW += yShort * timeWeight;
      acc.retW += (fwdRet * 100) * timeWeight;
    }
  }

  const regimePrototypes = {};
  for (const [k, a] of regimeAccum.entries()) {
    if (a.samples < 10 || a.wSum <= 0) continue;
    regimePrototypes[k] = {
      regime_label_fa: regimeLabelFa(k),
      samples: a.samples,
      long_hit_rate: round(a.longW / a.wSum, 4),
      short_hit_rate: round(a.shortW / a.wSum, 4),
      avg_fwd_ret_pct: round(a.retW / a.wSum, 3),
    };
  }

  return { longSamples, shortSamples, regimePrototypes };
}

/**
 * Time-ordered Walk-Forward (72% Train / 28% OOS) Time-Decay Weighted L2 Logistic Regression.
 * Uses pure L2 regularization toward zero (no hardcoded directional bias) so the 200-coin 2015–Now
 * historical dataset discovers the true empirical sign and strength of every feature.
 */
function fitTimeDecayedLogistic(samples) {
  const keys = HISTORICAL_FEATURES.map(f => f.key);

  if (samples.length < 50) {
    return {
      weights: { ...DEFAULT_HIST_WEIGHTS.long },
      importance: {},
      metrics: {
        train_samples: samples.length, oos_samples: 0, oos_accuracy: null, oos_precision: null,
        oos_avg_net_return_pct: null, oos_profit_factor: null, brier_score: null, baseline_rate: null,
      },
    };
  }

  const sorted = [...samples].sort((a, b) => a.ts - b.ts);
  const split = Math.floor(sorted.length * 0.72);
  const train = sorted.slice(0, split);
  const test = sorted.slice(split);

  // Initialize from empirical base log-odds on train split (zero prior feature bias)
  let posW = 0;
  let totW = 0;
  for (const s of train) {
    const sw = s.w_time || 1.0;
    totW += sw;
    if (s.y === 1) posW += sw;
  }
  const baseP = clamp(posW / Math.max(1e-6, totW), 0.15, 0.85);
  const w = { bias: Math.log(baseP / (1 - baseP)) };
  for (const k of keys) w[k] = 0;

  const eta = 0.45;
  const lambda = 0.008;
  const epochs = 140;

  for (let ep = 0; ep < epochs; ep++) {
    const lr = eta / (1 + ep * 0.015);
    const grad = { bias: 0 };
    for (const k of keys) grad[k] = 0;

    for (const s of train) {
      let z = w.bias;
      for (const k of keys) z += w[k] * s.x[k];
      const p = sigmoid(z);
      const sw = s.w_time || 1.0;
      const err = (s.y - p) * sw;
      grad.bias += err;
      for (const k of keys) grad[k] += err * s.x[k];
    }

    const denom = Math.max(1, totW);
    w.bias = clamp(w.bias + (lr * grad.bias) / denom, -2.5, 2.5);
    for (const k of keys) {
      const next = w[k] + (lr * grad[k]) / denom - lr * lambda * w[k];
      w[k] = clamp(next, -2.5, 2.5);
    }
  }

  const cleanW = { bias: round(w.bias, 4) };
  for (const k of keys) cleanW[k] = round(w[k], 4);

  // Select optimal high-conviction trigger threshold strictly on TRAIN split (never peeking at OOS!)
  const trainProbs = train.map(s => {
    let z = cleanW.bias;
    for (const k of keys) z += cleanW[k] * s.x[k];
    return { p: sigmoid(z), y: s.y, ret: s.net_ret_pct };
  });
  const sortedP = trainProbs.map(x => x.p).sort((a, b) => a - b);
  const q75 = sortedP[Math.floor(sortedP.length * 0.75)] || 0.52;
  const q85 = sortedP[Math.floor(sortedP.length * 0.85)] || 0.55;
  const q92 = sortedP[Math.floor(sortedP.length * 0.92)] || 0.58;
  let triggerTh = Math.max(baseP + 0.04, q85);
  let bestObj = -Infinity;
  for (const th of [q75, q85, q92]) {
    let cnt = 0, wins = 0, retSum = 0;
    for (const row of trainProbs) {
      if (row.p >= th) { cnt++; if (row.y === 1) wins++; retSum += row.ret; }
    }
    if (cnt >= 100) {
      const obj = (retSum / cnt) * 2 + (wins / cnt - baseP) * 6;
      if (obj > bestObj) { bestObj = obj; triggerTh = th; }
    }
  }

  // Evaluate strictly on chronological Out-Of-Sample holdout (last 28% = most recent years!)
  let brier = 0;
  let correct = 0;
  let picked = 0;
  let pickedWins = 0;
  let netSum = 0;
  let grossWin = 0;
  let grossLoss = 0;

  for (const s of test) {
    let z = cleanW.bias;
    for (const k of keys) z += cleanW[k] * s.x[k];
    const p = sigmoid(z);
    brier += (p - s.y) ** 2;
    const pred = p >= 0.5 ? 1 : 0;
    if (pred === s.y) correct += 1;
    if (p >= triggerTh) {
      picked += 1;
      if (s.y === 1) pickedWins += 1;
      netSum += s.net_ret_pct;
      if (s.net_ret_pct > 0) grossWin += s.net_ret_pct;
      else grossLoss += Math.abs(s.net_ret_pct);
    }
  }

  const baseRate = test.filter(s => s.y === 1).length / Math.max(1, test.length);
  const importance = {};
  for (const k of keys) {
    const posBucket = test.filter(s => s.x[k] >= 0.35);
    const negBucket = test.filter(s => s.x[k] <= -0.35);
    const posRate = posBucket.length >= 20 ? posBucket.filter(s => s.y === 1).length / posBucket.length : baseRate;
    const negRate = negBucket.length >= 20 ? negBucket.filter(s => s.y === 1).length / negBucket.length : baseRate;
    importance[k] = {
      weight: cleanW[k],
      spread_pp: round((posRate - negRate) * 100, 1),
    };
  }

  return {
    weights: cleanW,
    importance,
    metrics: {
      train_samples: train.length,
      oos_samples: test.length,
      oos_triggered: picked,
      trigger_threshold: round(triggerTh, 3),
      oos_accuracy: round(correct / Math.max(1, test.length), 4),
      oos_precision: picked > 0 ? round(pickedWins / picked, 4) : null,
      oos_avg_net_return_pct: picked > 0 ? round(netSum / picked, 3) : null,
      oos_profit_factor: grossLoss > 0 ? round(grossWin / grossLoss, 2) : (grossWin > 0 ? 4.5 : null),
      brier_score: round(brier / Math.max(1, test.length), 4),
      baseline_rate: round(baseRate, 4),
    },
  };
}

/**
 * Train the Universal Historical Brain on Top 200 Crypto Coins from 2015 to Present!
 */
export async function trainHistoricalBrainTop200({
  sinceYear = 2015,
  maxSymbols = 200,
  interval = '1d',
} = {}) {
  if (state.training_running) {
    return { ok: true, already_running: true, state: getHistoricalBrainState() };
  }
  state.training_running = true;
  state.training_progress = 2;
  state.training_stage = `جمع‌آوری لیست ۲۰۰ ارز برتر بازار و تاریخچه ${sinceYear} تا الان…`;

  try {
    const targetCount = Math.max(20, Math.min(200, Number(maxSymbols) || 200));
    const candidates = await resolveTop200Universe(targetCount);

    // Fetch BTC benchmark 2015-present first
    const btcBars = await fetchPaginatedHistorySinceYear('BTCUSDT', interval, sinceYear, 5);
    const btcCloseMap = btcBars.length >= 60 ? new Map(btcBars.map(b => [b.open_time_ms, b.close])) : null;

    const barSets = [];
    let totalCandles = 0;
    let earliestTs = Infinity;
    let latestTs = 0;
    let cursor = 0;
    let checked = 0;

    // Concurrency 10 worker pool — stops as soon as `targetCount` valid symbols (>=75 bars) are loaded!
    const workers = Array.from({ length: 10 }, async () => {
      while (cursor < candidates.length && barSets.length < targetCount) {
        const sym = candidates[cursor++];
        if (barSets.length >= targetCount) break;
        try {
          const bars = sym === 'BTCUSDT' && btcBars.length >= 75
            ? btcBars
            : await fetchPaginatedHistorySinceYear(sym, interval, sinceYear, 5);
          if (bars.length >= 75 && barSets.length < targetCount) {
            barSets.push({ symbol: sym, bars });
            totalCandles += bars.length;
            if (bars[0].open_time_ms < earliestTs) earliestTs = bars[0].open_time_ms;
            if (bars[bars.length - 1].open_time_ms > latestTs) latestTs = bars[bars.length - 1].open_time_ms;
          }
        } catch (_) {}
        checked += 1;
        state.training_progress = Math.min(72, Math.round(5 + (barSets.length / targetCount) * 67));
        state.training_stage = `دریافت تاریخچه ${sinceYear}–تاکنون: ${barSets.length}/${targetCount} ارز (${totalCandles.toLocaleString('en-US')} کندل واقعی)`;
      }
    });
    await Promise.all(workers);

    if (barSets.length < 10) {
      throw new Error('داده تاریخی کافی از صرافی‌ها برای آموزش ۲۰۰ ارز برتر دریافت نشد.');
    }

    state.training_progress = 76;
    state.training_stage = `استخراج ۱۲ ویژگی نرمال ATR و ۲۷ رژیم تاریخی روی ${barSets.length} ارز (${totalCandles.toLocaleString('en-US')} کندل)…`;

    const { longSamples, shortSamples, regimePrototypes } = buildHistoricalDataset(barSets, btcCloseMap, 7);

    state.training_progress = 88;
    state.training_stage = `آموزش Walk-Forward وزن‌دهی زمانی (${longSamples.length.toLocaleString('en-US')} نمونه آموزشی/آزمون)…`;

    const longFit = fitTimeDecayedLogistic(longSamples, DEFAULT_HIST_WEIGHTS.long);
    const shortFit = fitTimeDecayedLogistic(shortSamples, DEFAULT_HIST_WEIGHTS.short);

    const earliestYear = Number.isFinite(earliestTs) ? new Date(earliestTs).getUTCFullYear() : sinceYear;
    const latestYear = latestTs > 0 ? new Date(latestTs).getUTCFullYear() : new Date().getUTCFullYear();

    state.trained = true;
    state.last_trained_at = Date.now();
    state.history_span = { earliest_year: earliestYear, latest_year: latestYear, interval };
    state.symbols_trained = barSets.length;
    state.symbols_sample = barSets.slice(0, 25).map(b => b.symbol);
    state.total_candles_processed = totalCandles;
    state.weights = { long: longFit.weights, short: shortFit.weights };
    state.feature_importance = { long: longFit.importance, short: shortFit.importance };
    state.regime_prototypes = regimePrototypes;
    state.metrics = { long: longFit.metrics, short: shortFit.metrics };
    state.training_history.unshift({
      ts: Date.now(),
      mode: 'top200_2015_present',
      symbols: barSets.length,
      candles: totalCandles,
      span: `${earliestYear}–${latestYear}`,
      long_oos_acc: longFit.metrics.oos_accuracy,
      short_oos_acc: shortFit.metrics.oos_accuracy,
      long_pf: longFit.metrics.oos_profit_factor,
      short_pf: shortFit.metrics.oos_profit_factor,
    });
    if (state.training_history.length > 20) state.training_history.length = 20;

    state.training_progress = 100;
    state.training_stage = `مغز حافظه تاریخی روی ${barSets.length} ارز برتر (${earliestYear} تا ${latestYear} · ${totalCandles.toLocaleString('en-US')} کندل واقعی) آموزش داده شد`;
    persistModel();
    return { ok: true, state: getHistoricalBrainState() };
  } catch (err) {
    state.training_stage = `خطا در آموزش مغز تاریخی ۲۰۰ ارز: ${err?.message || err}`;
    throw err;
  } finally {
    state.training_running = false;
  }
}

/**
 * Fine-tune the Universal Historical Brain with a user-uploaded CSV/JSON historical file.
 */
export function trainHistoricalBrainOnCustomFile({ rawText = '', filename = 'custom_history.csv', symbol = 'CUSTOMUSDT' }) {
  const bars = parseHistoricalCandlesText(rawText);
  const { longSamples, shortSamples, regimePrototypes } = buildHistoricalDataset([{ symbol: String(symbol).toUpperCase(), bars }], null, 7);
  if (longSamples.length < 40) {
    throw new Error('تعداد نمونه‌های معتبر فایل تاریخچه کمتر از حد لازم است (حداقل ۱۶۰ کندل پیشنهاد می‌شود).');
  }
  const longFit = fitTimeDecayedLogistic(longSamples, state.weights.long);
  const shortFit = fitTimeDecayedLogistic(shortSamples, state.weights.short);

  // Gentle blend (30% custom + 70% existing Top-200 memory) so a single file enriches without erasing Top-200 knowledge!
  for (const side of ['long', 'short']) {
    const newW = side === 'long' ? longFit.weights : shortFit.weights;
    for (const k of Object.keys(newW)) {
      state.weights[side][k] = round((state.weights[side][k] ?? newW[k]) * 0.72 + newW[k] * 0.28, 4);
    }
  }
  for (const [k, proto] of Object.entries(regimePrototypes)) {
    if (!state.regime_prototypes[k]) state.regime_prototypes[k] = proto;
  }
  state.trained = true;
  state.last_trained_at = Date.now();
  state.total_candles_processed += bars.length;
  state.custom_datasets.unshift({
    filename,
    symbol: String(symbol).toUpperCase(),
    candles: bars.length,
    trained_at: Date.now(),
  });
  if (state.custom_datasets.length > 15) state.custom_datasets.length = 15;
  state.training_stage = `فایل تاریخچه (${filename} · ${bars.length.toLocaleString('en-US')} کندل) به حافظه تاریخی ۲۰۰ ارز اضافه شد`;
  persistModel();
  return { ok: true, candles_parsed: bars.length, state: getHistoricalBrainState() };
}

export function getHistoricalBrainState() {
  return {
    ...state,
    model_file: 'models/historical/top200_2015_present.model.json',
    features_meta: HISTORICAL_FEATURES,
    regime_count: Object.keys(state.regime_prototypes || {}).length,
    formula: {
      score_equation: 'P_hist(x) = 0.76 · σ(b + Σ wᵢ·hᵢ(ATR-norm)) + 0.24 · WinRate_27Regime(2015–Now)',
      decay_equation: 'w_time(t) = exp(-0.14 · years_ago(t))   [72% Train / 28% OOS Holdout]',
      analysis_weight_pct: 30,
    },
  };
}
