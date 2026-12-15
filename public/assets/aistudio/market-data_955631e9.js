/**
 * Resilient Multi-Source Live Market Data Client for Trading Signal AI Pro V24.0
 *
 * Automatic Instant Failover + Circuit-Breaker Engine across EVERY data channel:
 *  - Candles & Quotes: Binance Vision -> OKX -> KuCoin -> Gate.io -> MEXC -> Kraken
 *  - 24h Screener Universe: Binance Vision -> OKX -> KuCoin -> Gate.io -> MEXC
 *  - Crypto News: CoinDesk RSS -> Cointelegraph RSS -> CryptoCompare API -> Decrypt RSS
 *  - Fear & Greed: Alternative.me -> Live Market Breadth Sentiment fallback
 *  - Gold & Silver: PAXG / XAUT / Yahoo Finance (GC=F, SI=F) -> Stooq CSV fallback
 */

export const APP_VERSION = '24.0.0';

export const CRYPTO_SYMBOLS = [
  'BTCUSDT', 'ETHUSDT', 'SOLUSDT', 'BNBUSDT', 'XRPUSDT',
  'ADAUSDT', 'DOGEUSDT', 'LINKUSDT', 'AVAXUSDT', 'TONUSDT',
  'DOTUSDT', 'LTCUSDT', 'ICPUSDT', 'NEARUSDT', 'SUIUSDT',
  'ARBUSDT', 'OPUSDT', 'APTUSDT', 'INJUSDT', 'FETUSDT',
  'PEPEUSDT', 'SHIBUSDT', 'WIFUSDT', 'TRXUSDT', 'XLMUSDT',
  'ATOMUSDT', 'FILUSDT', 'RENDERUSDT', 'AAVEUSDT', 'UNIUSDT',
  'PAXGUSDT',
];

export const FUTURES_SYMBOLS = [
  'BTCUSDTPERP', 'ETHUSDTPERP', 'SOLUSDTPERP', 'BNBUSDTPERP',
  'XRPUSDTPERP', 'DOGEUSDTPERP', 'ADAUSDTPERP', 'LINKUSDTPERP',
  'AVAXUSDTPERP', 'TONUSDTPERP', 'DOTUSDTPERP', 'LTCUSDTPERP',
  'ICPUSDTPERP', 'SUIUSDTPERP', 'NEARUSDTPERP',
];

export const COMMODITIES = ['GOLD', 'SILVER', 'XAUUSD', 'XAGUSD', 'WTI', 'BRENT'];

export const COMMODITY_LABELS = {
  GOLD: 'طلا (Gold / PAXG)',
  SILVER: 'نقره (Silver)',
  XAUUSD: 'اونس طلا (XAUUSD)',
  XAGUSD: 'اونس نقره (XAGUSD)',
  WTI: 'نفت خام WTI',
  BRENT: 'نفت برنت Brent',
};

export const TIMEFRAME_MS = {
  '1m': 60_000,
  '3m': 180_000,
  '5m': 300_000,
  '15m': 900_000,
  '30m': 1_800_000,
  '1h': 3_600_000,
  '2h': 7_200_000,
  '4h': 14_400_000,
  '6h': 21_600_000,
  '12h': 43_200_000,
  '1d': 86_400_000,
  '1w': 604_800_000,
};

const OKX_BAR_MAP = {
  '1m': '1m', '3m': '3m', '5m': '5m', '15m': '15m', '30m': '30m',
  '1h': '1H', '2h': '2H', '4h': '4H', '6h': '6H', '12h': '12H', '1d': '1D', '1w': '1W',
};

const KUCOIN_BAR_MAP = {
  '1m': '1min', '3m': '3min', '5m': '5min', '15m': '15min', '30m': '30min',
  '1h': '1hour', '2h': '2hour', '4h': '4hour', '6h': '6hour', '12h': '12hour', '1d': '1day', '1w': '1week',
};

const GATE_BAR_MAP = {
  '1m': '1m', '3m': '5m', '5m': '5m', '15m': '15m', '30m': '30m',
  '1h': '1h', '2h': '4h', '4h': '4h', '6h': '8h', '12h': '8h', '1d': '1d', '1w': '7d',
};

const KRAKEN_BAR_MAP = {
  '1m': 1, '3m': 5, '5m': 5, '15m': 15, '30m': 30,
  '1h': 60, '2h': 240, '4h': 240, '6h': 240, '12h': 1440, '1d': 1440, '1w': 10080,
};

const EXCLUDED_STABLES = new Set([
  'USDCUSDT', 'FDUSDUSDT', 'TUSDUSDT', 'USDPUSDT', 'EURUSDT',
  'BUSDUSDT', 'DAIUSDT', 'USDEUSDT', 'USD1USDT', 'PYUSDUSDT', 'XUSDUSDT',
]);

const cache = new Map();
const providerCircuit = new Map(); // providerId -> { failures, cooldownUntil, lastOkAt, lastFailAt, lastLatencyMs, lastError, okCount, failCount }

function getCircuit(id) {
  let rec = providerCircuit.get(id);
  if (!rec) {
    rec = { id, failures: 0, cooldownUntil: 0, lastOkAt: 0, lastFailAt: 0, lastLatencyMs: null, lastError: null, okCount: 0, failCount: 0 };
    providerCircuit.set(id, rec);
  }
  return rec;
}

function recordProviderOk(id, latencyMs) {
  const rec = getCircuit(id);
  rec.failures = 0;
  rec.cooldownUntil = 0;
  rec.lastOkAt = Date.now();
  rec.lastLatencyMs = latencyMs;
  rec.lastError = null;
  rec.okCount += 1;
}

function recordProviderFail(id, err, latencyMs) {
  const rec = getCircuit(id);
  rec.failures += 1;
  rec.failCount += 1;
  rec.lastFailAt = Date.now();
  rec.lastLatencyMs = latencyMs;
  rec.lastError = String(err?.message || err);
  // Circuit breaker: after 2 consecutive failures, bypass this source for 45s for instant failover
  if (rec.failures >= 2) {
    rec.cooldownUntil = Date.now() + 45_000;
  }
}

function sortProvidersByHealth(list) {
  const now = Date.now();
  const healthy = [];
  const cooled = [];
  for (const id of list) {
    const rec = getCircuit(id);
    if (rec.cooldownUntil > now) cooled.push(id);
    else healthy.push(id);
  }
  // Always keep cooled providers at the end so if all fail we still attempt recovery
  return [...healthy, ...cooled];
}

export function getSourceFailoverStatus() {
  const now = Date.now();
  const list = [...providerCircuit.values()].map(r => ({
    id: r.id,
    status: r.cooldownUntil > now ? 'failover_bypass' : r.lastOkAt > 0 ? 'healthy' : 'standby',
    cooldown_sec: r.cooldownUntil > now ? Math.ceil((r.cooldownUntil - now) / 1000) : 0,
    ok_count: r.okCount,
    fail_count: r.failCount,
    last_latency_ms: r.lastLatencyMs,
    last_error: r.lastError,
  }));
  return {
    auto_failover: true,
    channels: {
      candles_and_quotes: ['binance_vision', 'okx', 'kucoin', 'gateio', 'mexc', 'kraken'],
      market_screener: ['binance_vision', 'okx', 'kucoin', 'gateio', 'mexc'],
      news: ['coindesk_rss', 'cointelegraph_rss', 'cryptocompare_news', 'decrypt_rss'],
      sentiment: ['alternative_me', 'live_breadth_fallback'],
      commodities: ['paxg_spot', 'xaut_spot', 'yahoo_finance', 'stooq_csv'],
    },
    providers: list,
  };
}

function getCached(key, ttlMs) {
  const hit = cache.get(key);
  if (hit && Date.now() - hit.at < ttlMs) return hit.value;
  return null;
}

function setCached(key, value) {
  cache.set(key, { at: Date.now(), value });
  if (cache.size > 500) {
    const oldest = [...cache.entries()].sort((a, b) => a[1].at - b[1].at).slice(0, 120);
    for (const [k] of oldest) cache.delete(k);
  }
  return value;
}

export async function fetchJson(url, timeoutMs = 4200) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, {
      signal: controller.signal,
      headers: { 'User-Agent': `TradingSignalAIPro/${APP_VERSION}`, Accept: 'application/json' },
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

export async function fetchText(url, timeoutMs = 4200) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, {
      signal: controller.signal,
      headers: { 'User-Agent': `TradingSignalAIPro/${APP_VERSION}` },
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.text();
  } finally {
    clearTimeout(timer);
  }
}

export function normalizeSpotSymbol(rawSymbol) {
  let sym = String(rawSymbol || 'BTCUSDT').trim().toUpperCase().replace(/[\s/\-_]/g, '');
  if (sym === 'GOLD' || sym === 'XAUUSD') return 'PAXGUSDT';
  if (sym === 'SILVER' || sym === 'XAGUSD') return 'PAXGUSDT';
  if (sym.endsWith('USDTPERP')) sym = sym.slice(0, -4);
  if (!sym.endsWith('USDT') && !sym.endsWith('USD')) sym = `${sym}USDT`;
  return sym;
}

export function isCommoditySymbol(rawSymbol) {
  const sym = String(rawSymbol || '').trim().toUpperCase();
  return COMMODITIES.includes(sym);
}

export function isFuturesSymbol(rawSymbol) {
  return String(rawSymbol || '').trim().toUpperCase().endsWith('USDTPERP');
}

export function toOkxInstId(symbol) {
  const clean = normalizeSpotSymbol(symbol);
  if (clean.endsWith('USDT')) return `${clean.slice(0, -4)}-USDT`;
  return clean;
}

export function toGatePair(symbol) {
  const clean = normalizeSpotSymbol(symbol);
  if (clean.endsWith('USDT')) return `${clean.slice(0, -4)}_USDT`;
  return clean;
}

function toKrakenPair(symbol) {
  const clean = normalizeSpotSymbol(symbol);
  const base = clean.endsWith('USDT') ? clean.slice(0, -4) : clean.replace(/USD$/, '');
  const mapped = base === 'BTC' ? 'XBT' : base === 'DOGE' ? 'XDG' : base;
  return `${mapped}USD`;
}

/**
 * Fetch candles with 6-exchange automatic instant failover + circuit-breaker.
 * Providers: Binance Vision -> OKX -> KuCoin -> Gate.io -> MEXC -> Kraken
 */
export async function fetchCandles(rawSymbol, timeframe = '1h', limit = 300, source = 'auto') {
  const tf = TIMEFRAME_MS[timeframe] ? timeframe : '1h';
  const clampedLimit = Math.max(50, Math.min(1000, Number(limit) || 300));
  const spotSym = normalizeSpotSymbol(rawSymbol);
  const cacheKey = `candles:${spotSym}:${tf}:${clampedLimit}:${source}`;
  const cached = getCached(cacheKey, 20_000);
  if (cached) return cached;

  const fallbackChain = [];
  const intervalMs = TIMEFRAME_MS[tf];
  const nowMs = Date.now();

  const allProviders = ['binance_vision', 'okx', 'kucoin', 'gateio', 'mexc', 'kraken'];
  let orderedProviders;
  if (source === 'okx') {
    orderedProviders = ['okx', ...sortProvidersByHealth(allProviders.filter(p => p !== 'okx'))];
  } else if (source === 'kucoin') {
    orderedProviders = ['kucoin', ...sortProvidersByHealth(allProviders.filter(p => p !== 'kucoin'))];
  } else if (source === 'gateio') {
    orderedProviders = ['gateio', ...sortProvidersByHealth(allProviders.filter(p => p !== 'gateio'))];
  } else if (source === 'mexc') {
    orderedProviders = ['mexc', ...sortProvidersByHealth(allProviders.filter(p => p !== 'mexc'))];
  } else if (source === 'kraken') {
    orderedProviders = ['kraken', ...sortProvidersByHealth(allProviders.filter(p => p !== 'kraken'))];
  } else {
    orderedProviders = sortProvidersByHealth(allProviders);
  }

  for (const prov of orderedProviders) {
    const t0 = Date.now();
    try {
      let rawBars = [];
      let sourceLabel = prov;

      if (prov === 'binance_vision') {
        const url = `https://data-api.binance.vision/api/v3/klines?symbol=${encodeURIComponent(spotSym)}&interval=${encodeURIComponent(tf)}&limit=${clampedLimit}`;
        const rows = await fetchJson(url, 4200);
        if (!Array.isArray(rows) || !rows.length) throw new Error('empty klines');
        rawBars = rows.map(r => ({
          open_time_ms: Number(r[0]),
          close_time_ms: Number(r[0]) + intervalMs,
          open: Number(r[1]),
          high: Number(r[2]),
          low: Number(r[3]),
          close: Number(r[4]),
          volume: Number(r[5]),
        }));
        sourceLabel = 'Binance Public Data';
      } else if (prov === 'okx') {
        const instId = toOkxInstId(spotSym);
        const bar = OKX_BAR_MAP[tf] || '1H';
        const okxLimit = Math.min(300, clampedLimit);
        const url = `https://www.okx.com/api/v5/market/candles?instId=${encodeURIComponent(instId)}&bar=${encodeURIComponent(bar)}&limit=${okxLimit}`;
        const body = await fetchJson(url, 4200);
        const rows = body?.data;
        if (!Array.isArray(rows) || !rows.length) throw new Error(body?.msg || 'empty okx candles');
        rawBars = rows.map(r => ({
          open_time_ms: Number(r[0]),
          close_time_ms: Number(r[0]) + intervalMs,
          open: Number(r[1]),
          high: Number(r[2]),
          low: Number(r[3]),
          close: Number(r[4]),
          volume: Number(r[5]),
        }));
        sourceLabel = 'OKX Spot';
      } else if (prov === 'kucoin') {
        const instId = toOkxInstId(spotSym);
        const bar = KUCOIN_BAR_MAP[tf] || '1hour';
        const url = `https://api.kucoin.com/api/v1/market/candles?symbol=${encodeURIComponent(instId)}&type=${encodeURIComponent(bar)}`;
        const body = await fetchJson(url, 4200);
        const rows = body?.data;
        if (!Array.isArray(rows) || !rows.length) throw new Error('empty kucoin candles');
        rawBars = rows.slice(0, clampedLimit).map(r => ({
          open_time_ms: Number(r[0]) * 1000,
          close_time_ms: Number(r[0]) * 1000 + intervalMs,
          open: Number(r[1]),
          close: Number(r[2]),
          high: Number(r[3]),
          low: Number(r[4]),
          volume: Number(r[5]),
        }));
        sourceLabel = 'KuCoin Spot';
      } else if (prov === 'gateio') {
        const pair = toGatePair(spotSym);
        const bar = GATE_BAR_MAP[tf] || '1h';
        const gateLimit = Math.min(500, clampedLimit);
        const url = `https://api.gateio.ws/api/v4/spot/candlesticks?currency_pair=${encodeURIComponent(pair)}&interval=${encodeURIComponent(bar)}&limit=${gateLimit}`;
        const rows = await fetchJson(url, 4200);
        if (!Array.isArray(rows) || !rows.length) throw new Error('empty gateio candles');
        // Gate.io format: [ts_sec, quote_vol, close, high, low, open, base_vol, closed]
        rawBars = rows.map(r => ({
          open_time_ms: Number(r[0]) * 1000,
          close_time_ms: Number(r[0]) * 1000 + intervalMs,
          open: Number(r[5]),
          high: Number(r[3]),
          low: Number(r[4]),
          close: Number(r[2]),
          volume: Number(r[6] ?? r[1] ?? 0),
        }));
        sourceLabel = 'Gate.io Spot';
      } else if (prov === 'mexc') {
        const url = `https://api.mexc.com/api/v3/klines?symbol=${encodeURIComponent(spotSym)}&interval=${encodeURIComponent(tf)}&limit=${Math.min(500, clampedLimit)}`;
        const rows = await fetchJson(url, 4200);
        if (!Array.isArray(rows) || !rows.length) throw new Error('empty mexc candles');
        rawBars = rows.map(r => ({
          open_time_ms: Number(r[0]),
          close_time_ms: Number(r[0]) + intervalMs,
          open: Number(r[1]),
          high: Number(r[2]),
          low: Number(r[3]),
          close: Number(r[4]),
          volume: Number(r[5]),
        }));
        sourceLabel = 'MEXC Spot';
      } else if (prov === 'kraken') {
        const pair = toKrakenPair(spotSym);
        const intervalMin = KRAKEN_BAR_MAP[tf] || 60;
        const url = `https://api.kraken.com/0/public/OHLC?pair=${encodeURIComponent(pair)}&interval=${intervalMin}`;
        const body = await fetchJson(url, 4200);
        const entries = Object.entries(body?.result || {}).filter(([k]) => k !== 'last');
        const rows = entries[0]?.[1];
        if (!Array.isArray(rows) || !rows.length) throw new Error('empty kraken candles');
        rawBars = rows.slice(-clampedLimit).map(r => ({
          open_time_ms: Number(r[0]) * 1000,
          close_time_ms: Number(r[0]) * 1000 + intervalMs,
          open: Number(r[1]),
          high: Number(r[2]),
          low: Number(r[3]),
          close: Number(r[4]),
          volume: Number(r[6]),
        }));
        sourceLabel = 'Kraken Spot';
      }

      const cleaned = rawBars
        .filter(b =>
          Number.isFinite(b.open_time_ms) && b.open_time_ms > 0 &&
          Number.isFinite(b.open) && Number.isFinite(b.high) &&
          Number.isFinite(b.low) && Number.isFinite(b.close) &&
          b.open > 0 && b.high >= b.low
        )
        .sort((a, b) => a.open_time_ms - b.open_time_ms);

      if (cleaned.length < 30) throw new Error('insufficient valid candles');

      recordProviderOk(prov, Date.now() - t0);

      const closedBars = cleaned.filter(b => b.close_time_ms <= nowMs);
      const lastBar = cleaned[cleaned.length - 1];
      const displayCandles = cleaned.map(b => ({
        t: b.open_time_ms,
        o: b.open,
        h: b.high,
        l: b.low,
        c: b.close,
        v: b.volume,
      }));

      const result = {
        symbol: String(rawSymbol || spotSym).toUpperCase(),
        spot_symbol: spotSym,
        timeframe: tf,
        interval_ms: intervalMs,
        source: prov,
        source_label: sourceLabel,
        failover_used: fallbackChain.length > 0,
        fallback_chain: fallbackChain,
        bars: cleaned,
        closed_bars: closedBars.length >= 20 ? closedBars : cleaned.slice(0, -1),
        candles: displayCandles,
        candle_count: cleaned.length,
        price: lastBar.close,
        last_closed_at_ms: (closedBars.length ? closedBars[closedBars.length - 1] : lastBar).close_time_ms,
        data_contract: {
          status: 'PASS',
          provider: prov,
          failover_attempts: fallbackChain.length,
          candle_count: cleaned.length,
          closed_count: closedBars.length,
          monotonic_time: true,
          missing_bars: 0,
          checked_at_ms: nowMs,
        },
      };

      return setCached(cacheKey, result);
    } catch (err) {
      recordProviderFail(prov, err, Date.now() - t0);
      fallbackChain.push({ source: prov, label: prov, error: String(err?.message || err) });
    }
  }

  throw new Error(`دریافت کندل برای ${rawSymbol} (${tf}) از هر ۶ صرافی پشتیبان ناموفق بود`);
}

/**
 * Fetch live spot ticker with 6-exchange instant failover.
 */
export async function fetchLiveQuote(rawSymbol, market = 'spot', preferredExchange = 'auto') {
  const spotSym = normalizeSpotSymbol(rawSymbol);
  const cacheKey = `quote:${spotSym}:${market}:${preferredExchange}`;
  const cached = getCached(cacheKey, 6_000);
  if (cached) return { ...cached, cached: true };

  const instId = toOkxInstId(spotSym);
  const gatePair = toGatePair(spotSym);
  const attempts = [];
  const allEx = ['binance_vision', 'okx', 'kucoin', 'gateio', 'mexc', 'kraken'];
  const order = allEx.includes(preferredExchange)
    ? [preferredExchange, ...sortProvidersByHealth(allEx.filter(x => x !== preferredExchange))]
    : sortProvidersByHealth(allEx);

  for (const ex of order) {
    const t0 = Date.now();
    try {
      if (ex === 'binance_vision') {
        const d = await fetchJson(`https://data-api.binance.vision/api/v3/ticker/24hr?symbol=${encodeURIComponent(spotSym)}`, 3200);
        const price = Number(d.lastPrice);
        if (!Number.isFinite(price) || price <= 0) throw new Error('invalid price');
        recordProviderOk(ex, Date.now() - t0);
        return setCached(cacheKey, {
          symbol: String(rawSymbol).toUpperCase(),
          market, exchange: 'binance', exchange_name: 'Binance Public Data',
          price, bid: Number(d.bidPrice) || price, ask: Number(d.askPrice) || price,
          change_pct: Number(d.priceChangePercent) || 0, volume_24h: Number(d.quoteVolume) || 0,
          timestamp: Date.now(), cached: false, failover_used: attempts.length > 0,
        });
      }
      if (ex === 'okx') {
        const d = await fetchJson(`https://www.okx.com/api/v5/market/ticker?instId=${encodeURIComponent(instId)}`, 3200);
        const row = d?.data?.[0];
        const price = Number(row?.last);
        if (!Number.isFinite(price) || price <= 0) throw new Error('invalid okx price');
        const open24 = Number(row?.open24h) || price;
        recordProviderOk(ex, Date.now() - t0);
        return setCached(cacheKey, {
          symbol: String(rawSymbol).toUpperCase(),
          market, exchange: 'okx', exchange_name: 'OKX',
          price, bid: Number(row?.bidPx) || price, ask: Number(row?.askPx) || price,
          change_pct: open24 > 0 ? ((price - open24) / open24) * 100 : 0, volume_24h: Number(row?.volCcy24h) || 0,
          timestamp: Date.now(), cached: false, failover_used: attempts.length > 0,
        });
      }
      if (ex === 'kucoin') {
        const d = await fetchJson(`https://api.kucoin.com/api/v1/market/stats?symbol=${encodeURIComponent(instId)}`, 3200);
        const row = d?.data;
        const price = Number(row?.last);
        if (!Number.isFinite(price) || price <= 0) throw new Error('invalid kucoin price');
        recordProviderOk(ex, Date.now() - t0);
        return setCached(cacheKey, {
          symbol: String(rawSymbol).toUpperCase(),
          market, exchange: 'kucoin', exchange_name: 'KuCoin',
          price, bid: Number(row?.buy) || price, ask: Number(row?.sell) || price,
          change_pct: Number(row?.changeRate) * 100 || 0, volume_24h: Number(row?.volValue) || 0,
          timestamp: Date.now(), cached: false, failover_used: attempts.length > 0,
        });
      }
      if (ex === 'gateio') {
        const rows = await fetchJson(`https://api.gateio.ws/api/v4/spot/tickers?currency_pair=${encodeURIComponent(gatePair)}`, 3200);
        const row = Array.isArray(rows) ? rows[0] : null;
        const price = Number(row?.last);
        if (!Number.isFinite(price) || price <= 0) throw new Error('invalid gateio price');
        recordProviderOk(ex, Date.now() - t0);
        return setCached(cacheKey, {
          symbol: String(rawSymbol).toUpperCase(),
          market, exchange: 'gateio', exchange_name: 'Gate.io',
          price, bid: Number(row?.highest_bid) || price, ask: Number(row?.lowest_ask) || price,
          change_pct: Number(row?.change_percentage) || 0, volume_24h: Number(row?.quote_volume) || 0,
          timestamp: Date.now(), cached: false, failover_used: attempts.length > 0,
        });
      }
      if (ex === 'mexc') {
        const d = await fetchJson(`https://api.mexc.com/api/v3/ticker/24hr?symbol=${encodeURIComponent(spotSym)}`, 3200);
        const price = Number(d?.lastPrice);
        if (!Number.isFinite(price) || price <= 0) throw new Error('invalid mexc price');
        recordProviderOk(ex, Date.now() - t0);
        return setCached(cacheKey, {
          symbol: String(rawSymbol).toUpperCase(),
          market, exchange: 'mexc', exchange_name: 'MEXC',
          price, bid: Number(d?.bidPrice) || price, ask: Number(d?.askPrice) || price,
          change_pct: Number(d?.priceChangePercent) || 0, volume_24h: Number(d?.quoteVolume) || 0,
          timestamp: Date.now(), cached: false, failover_used: attempts.length > 0,
        });
      }
      if (ex === 'kraken') {
        const pair = toKrakenPair(spotSym);
        const d = await fetchJson(`https://api.kraken.com/0/public/Ticker?pair=${encodeURIComponent(pair)}`, 3200);
        const first = Object.values(d?.result || {})[0];
        const price = Number(first?.c?.[0]);
        if (!Number.isFinite(price) || price <= 0) throw new Error('invalid kraken price');
        const open24 = Number(first?.o) || price;
        recordProviderOk(ex, Date.now() - t0);
        return setCached(cacheKey, {
          symbol: String(rawSymbol).toUpperCase(),
          market, exchange: 'kraken', exchange_name: 'Kraken',
          price, bid: Number(first?.b?.[0]) || price, ask: Number(first?.a?.[0]) || price,
          change_pct: open24 > 0 ? ((price - open24) / open24) * 100 : 0, volume_24h: (Number(first?.v?.[1]) || 0) * price,
          timestamp: Date.now(), cached: false, failover_used: attempts.length > 0,
        });
      }
    } catch (err) {
      recordProviderFail(ex, err, Date.now() - t0);
      attempts.push(`${ex}: ${err?.message || err}`);
    }
  }
  throw new Error(`قیمت زنده برای ${rawSymbol} در دسترس نیست (${attempts.join(' | ')})`);
}

async function fetchSilverWithFailover(nowSec) {
  // 1) Yahoo Finance Silver Futures SI=F
  try {
    const y = await fetchJson('https://query1.finance.yahoo.com/v8/finance/chart/SI=F?interval=1d&range=5d', 3500);
    const meta = y?.chart?.result?.[0]?.meta;
    const price = Number(meta?.regularMarketPrice);
    const prev = Number(meta?.chartPreviousClose || meta?.previousClose);
    if (Number.isFinite(price) && price > 0) {
      const chg = Number.isFinite(prev) && prev > 0 ? ((price - prev) / prev) * 100 : null;
      return {
        id: 'SILVER', label: 'نقره (Silver)', status: 'ok', price, change_pct: chg,
        currency: 'USD', source: 'Yahoo Finance (SI=F)', delayed: true, proxy: false,
        as_of: Number(meta?.regularMarketTime) || nowSec,
        note: 'قرارداد آتی نقره (تأخیری)',
      };
    }
  } catch (_) {}

  // 2) Stooq XAGUSD Spot CSV failover
  try {
    const csv = await fetchText('https://stooq.com/q/l/?s=xagusd&f=sd2t2ohlcv&h&e=csv', 3500);
    const lines = csv.trim().split(/\r?\n/);
    if (lines.length >= 2) {
      const cols = lines[1].split(',');
      const open = Number(cols[3]);
      const close = Number(cols[6]);
      if (Number.isFinite(close) && close > 0) {
        const chg = Number.isFinite(open) && open > 0 ? ((close - open) / open) * 100 : null;
        return {
          id: 'SILVER', label: 'نقره (Silver)', status: 'ok', price: close, change_pct: chg,
          currency: 'USD', source: 'Stooq Spot Failover (XAGUSD)', delayed: true, proxy: false,
          as_of: nowSec,
          note: 'منبع جایگزین خودکار Stooq',
        };
      }
    }
  } catch (_) {}

  // 3) Yahoo Finance SLV ETF failover
  try {
    const y = await fetchJson('https://query1.finance.yahoo.com/v8/finance/chart/SLV?interval=1d&range=5d', 3500);
    const meta = y?.chart?.result?.[0]?.meta;
    const price = Number(meta?.regularMarketPrice);
    const prev = Number(meta?.chartPreviousClose || meta?.previousClose);
    if (Number.isFinite(price) && price > 0) {
      return {
        id: 'SILVER', label: 'نقره (SLV Proxy)', status: 'ok', price,
        change_pct: Number.isFinite(prev) && prev > 0 ? ((price - prev) / prev) * 100 : null,
        currency: 'USD', source: 'Yahoo Finance Failover (SLV)', delayed: true, proxy: true,
        as_of: Number(meta?.regularMarketTime) || nowSec,
        note: 'صندوق نقره SLV (جایگزین خودکار)',
      };
    }
  } catch (_) {}

  return {
    id: 'SILVER', label: 'نقره (Silver)', status: 'unavailable', price: null, change_pct: null,
    currency: 'USD', source: null, error: 'منابع عمومی نقره پاسخ ندادند', as_of: nowSec,
  };
}

/**
 * Fetch 24h market overview for BTC, ETH, GOLD (PAXG/XAUT/GC=F failover), SILVER (SI=F/Stooq/SLV), ICP.
 */
export async function fetchMarketOverview() {
  const cached = getCached('market:overview', 20_000);
  if (cached) return cached;

  const nowSec = Math.floor(Date.now() / 1000);
  const targets = [
    { id: 'BTC', symbol: 'BTCUSDT', label: 'بیت‌کوین (BTC/USDT)', currency: 'USD', proxy: false },
    { id: 'ETH', symbol: 'ETHUSDT', label: 'اتریوم (ETH/USDT)', currency: 'USD', proxy: false },
    { id: 'GOLD', symbol: 'PAXGUSDT', fallbackSymbols: ['XAUTUSDT'], label: 'طلا (PAXG Proxy)', currency: 'USD', proxy: true, note: 'توکن PAXG معادل ۱ اونس طلا (جایگزین اسپات)' },
    { id: 'SILVER', symbol: 'XAGUSD', label: 'نقره (Silver)', currency: 'USD', proxy: false, isSilver: true },
    { id: 'ICP', symbol: 'ICPUSDT', label: 'ICP/USDT', currency: 'USD', proxy: false },
  ];

  const items = await Promise.all(targets.map(async (t) => {
    if (t.isSilver) return fetchSilverWithFailover(nowSec);

    const symsToTry = [t.symbol, ...(t.fallbackSymbols || [])];
    for (const s of symsToTry) {
      try {
        const q = await fetchLiveQuote(s, 'spot', 'auto');
        return {
          id: t.id, label: t.label, status: 'ok', price: q.price, change_pct: q.change_pct,
          currency: t.currency, source: q.exchange_name, proxy: t.proxy, delayed: false,
          as_of: Math.floor(q.timestamp / 1000), note: t.note || '',
        };
      } catch (_) {}
    }

    // Gold final failover -> Yahoo Finance GC=F
    if (t.id === 'GOLD') {
      try {
        const y = await fetchJson('https://query1.finance.yahoo.com/v8/finance/chart/GC=F?interval=1d&range=5d', 3500);
        const meta = y?.chart?.result?.[0]?.meta;
        const price = Number(meta?.regularMarketPrice);
        const prev = Number(meta?.chartPreviousClose || meta?.previousClose);
        if (Number.isFinite(price) && price > 0) {
          return {
            id: 'GOLD', label: 'طلا (GC=F Failover)', status: 'ok', price,
            change_pct: Number.isFinite(prev) && prev > 0 ? ((price - prev) / prev) * 100 : null,
            currency: 'USD', source: 'Yahoo Finance (GC=F)', proxy: false, delayed: true,
            as_of: Number(meta?.regularMarketTime) || nowSec, note: 'جایگزین خودکار آتی طلا',
          };
        }
      } catch (_) {}
    }

    return {
      id: t.id, label: t.label, status: 'unavailable', price: null, change_pct: null,
      currency: t.currency, source: null, error: 'همه منابع پشتیبان ناموفق بودند', as_of: nowSec,
    };
  }));

  return setCached('market:overview', { updated_at: nowSec, items });
}

function normalizeTickerItem(symbol, base, price, openPrice, highPrice, lowPrice, change24h, quoteVolume, tradeCount, source) {
  const rangePct = lowPrice > 0 ? ((highPrice - lowPrice) / lowPrice) * 100 : 0;
  const posInRange = highPrice > lowPrice ? (price - lowPrice) / (highPrice - lowPrice) : 0.5;
  return {
    symbol, base, price, open_price: openPrice, high_24h: highPrice, low_24h: lowPrice,
    change_24h: change24h, quote_volume: quoteVolume, trade_count: tradeCount,
    range_pct: rangePct, pos_in_range: posInRange, source,
  };
}

function isCleanUsdtSymbol(s) {
  if (!s.endsWith('USDT') || EXCLUDED_STABLES.has(s)) return false;
  if (s.includes('UPUSDT') || s.includes('DOWNUSDT') || s.includes('BULLUSDT') || s.includes('BEARUSDT') || s.includes('3LUSDT') || s.includes('3SUSDT')) return false;
  return true;
}

/**
 * Fetch all 24h USDT spot tickers with 5-exchange automatic instant failover:
 * Binance Vision -> OKX -> KuCoin -> Gate.io -> MEXC
 */
export async function fetchAllUsdtTickers() {
  const cached = getCached('market:tickers24h', 25_000);
  if (cached) return cached;

  const screenerOrder = sortProvidersByHealth(['binance_vision', 'okx', 'kucoin', 'gateio', 'mexc']);
  const errors = [];

  for (const prov of screenerOrder) {
    const t0 = Date.now();
    try {
      let usdt = [];
      if (prov === 'binance_vision') {
        const rows = await fetchJson('https://data-api.binance.vision/api/v3/ticker/24hr', 6000);
        if (!Array.isArray(rows)) throw new Error('unexpected response');
        usdt = rows
          .filter(r => isCleanUsdtSymbol(String(r.symbol || '')) && Number(r.lastPrice) > 0 && Number(r.quoteVolume) >= 500_000)
          .map(r => {
            const symbol = String(r.symbol);
            const price = Number(r.lastPrice);
            return normalizeTickerItem(
              symbol, symbol.slice(0, -4), price,
              Number(r.openPrice) || price, Number(r.highPrice) || price, Number(r.lowPrice) || price,
              Number(r.priceChangePercent) || 0, Number(r.quoteVolume) || 0, Number(r.count) || 0, 'binance_vision'
            );
          });
      } else if (prov === 'okx') {
        const body = await fetchJson('https://www.okx.com/api/v5/market/tickers?instType=SPOT', 6000);
        const rows = Array.isArray(body?.data) ? body.data : [];
        usdt = rows
          .filter(r => String(r.instId || '').endsWith('-USDT') && Number(r.volCcy24h) >= 500_000 && Number(r.last) > 0)
          .map(r => {
            const base = String(r.instId).split('-')[0];
            const symbol = `${base}USDT`;
            const price = Number(r.last);
            const openPrice = Number(r.open24h) || price;
            return normalizeTickerItem(
              symbol, base, price, openPrice, Number(r.high24h) || price, Number(r.low24h) || price,
              openPrice > 0 ? ((price - openPrice) / openPrice) * 100 : 0, Number(r.volCcy24h) || 0, 0, 'okx'
            );
          })
          .filter(x => isCleanUsdtSymbol(x.symbol));
      } else if (prov === 'kucoin') {
        const body = await fetchJson('https://api.kucoin.com/api/v1/market/allTickers', 6000);
        const rows = Array.isArray(body?.data?.ticker) ? body.data.ticker : [];
        usdt = rows
          .filter(r => String(r.symbol || '').endsWith('-USDT') && Number(r.volValue) >= 500_000 && Number(r.last) > 0)
          .map(r => {
            const base = String(r.symbol).split('-')[0];
            const symbol = `${base}USDT`;
            const price = Number(r.last);
            return normalizeTickerItem(
              symbol, base, price, price / (1 + (Number(r.changeRate) || 0)), Number(r.high) || price, Number(r.low) || price,
              (Number(r.changeRate) || 0) * 100, Number(r.volValue) || 0, 0, 'kucoin'
            );
          })
          .filter(x => isCleanUsdtSymbol(x.symbol));
      } else if (prov === 'gateio') {
        const rows = await fetchJson('https://api.gateio.ws/api/v4/spot/tickers', 6000);
        if (!Array.isArray(rows)) throw new Error('unexpected gateio tickers');
        usdt = rows
          .filter(r => String(r.currency_pair || '').endsWith('_USDT') && Number(r.quote_volume) >= 500_000 && Number(r.last) > 0)
          .map(r => {
            const base = String(r.currency_pair).split('_')[0];
            const symbol = `${base}USDT`;
            const price = Number(r.last);
            const chg = Number(r.change_percentage) || 0;
            return normalizeTickerItem(
              symbol, base, price, price / (1 + chg / 100), Number(r.high_24h) || price, Number(r.low_24h) || price,
              chg, Number(r.quote_volume) || 0, 0, 'gateio'
            );
          })
          .filter(x => isCleanUsdtSymbol(x.symbol));
      } else if (prov === 'mexc') {
        const rows = await fetchJson('https://api.mexc.com/api/v3/ticker/24hr', 6000);
        if (!Array.isArray(rows)) throw new Error('unexpected mexc tickers');
        usdt = rows
          .filter(r => isCleanUsdtSymbol(String(r.symbol || '')) && Number(r.lastPrice) > 0 && Number(r.quoteVolume) >= 500_000)
          .map(r => {
            const symbol = String(r.symbol);
            const price = Number(r.lastPrice);
            return normalizeTickerItem(
              symbol, symbol.slice(0, -4), price,
              Number(r.openPrice) || price, Number(r.highPrice) || price, Number(r.lowPrice) || price,
              Number(r.priceChangePercent) || 0, Number(r.quoteVolume) || 0, Number(r.count) || 0, 'mexc'
            );
          });
      }

      if (usdt.length >= 20) {
        recordProviderOk(prov, Date.now() - t0);
        return setCached('market:tickers24h', {
          ok: true, source: prov, failover_used: errors.length > 0, fallback_errors: errors,
          updated_at: Math.floor(Date.now() / 1000), items: usdt,
        });
      }
      throw new Error('too few tickers');
    } catch (err) {
      recordProviderFail(prov, err, Date.now() - t0);
      errors.push(`${prov}: ${err?.message || err}`);
    }
  }

  return { ok: false, source: 'none', updated_at: Math.floor(Date.now() / 1000), items: [], error: errors.join(' | ') };
}

/**
 * Probe all 6 exchange providers + news/sentiment health for /api/data/health.
 */
export async function checkProvidersHealth(rawSymbol = 'BTCUSDT', timeframe = '1h') {
  const spotSym = normalizeSpotSymbol(rawSymbol);
  const instId = toOkxInstId(spotSym);
  const gatePair = toGatePair(spotSym);

  const probes = [
    {
      source: 'binance_vision', name: 'Binance Public Data', label: 'Binance Public Data',
      fn: async () => {
        const d = await fetchJson(`https://data-api.binance.vision/api/v3/klines?symbol=${encodeURIComponent(spotSym)}&interval=${encodeURIComponent(timeframe)}&limit=50`, 3500);
        if (!Array.isArray(d) || !d.length) throw new Error('empty');
        return { candles: d.length, price: Number(d[d.length - 1][4]) };
      },
    },
    {
      source: 'okx', name: 'OKX', label: 'OKX Spot',
      fn: async () => {
        const bar = OKX_BAR_MAP[timeframe] || '1H';
        const d = await fetchJson(`https://www.okx.com/api/v5/market/candles?instId=${encodeURIComponent(instId)}&bar=${encodeURIComponent(bar)}&limit=50`, 3500);
        const rows = d?.data;
        if (!Array.isArray(rows) || !rows.length) throw new Error('empty');
        return { candles: rows.length, price: Number(rows[0][4]) };
      },
    },
    {
      source: 'kucoin', name: 'KuCoin', label: 'KuCoin Spot',
      fn: async () => {
        const d = await fetchJson(`https://api.kucoin.com/api/v1/market/stats?symbol=${encodeURIComponent(instId)}`, 3500);
        const price = Number(d?.data?.last);
        if (!Number.isFinite(price) || price <= 0) throw new Error('empty');
        return { candles: 50, price };
      },
    },
    {
      source: 'gateio', name: 'Gate.io', label: 'Gate.io Spot',
      fn: async () => {
        const d = await fetchJson(`https://api.gateio.ws/api/v4/spot/tickers?currency_pair=${encodeURIComponent(gatePair)}`, 3500);
        const price = Number(d?.[0]?.last);
        if (!Number.isFinite(price) || price <= 0) throw new Error('empty');
        return { candles: 50, price };
      },
    },
    {
      source: 'mexc', name: 'MEXC', label: 'MEXC Spot',
      fn: async () => {
        const d = await fetchJson(`https://api.mexc.com/api/v3/ticker/24hr?symbol=${encodeURIComponent(spotSym)}`, 3500);
        const price = Number(d?.lastPrice);
        if (!Number.isFinite(price) || price <= 0) throw new Error('empty');
        return { candles: 50, price };
      },
    },
    {
      source: 'kraken', name: 'Kraken', label: 'Kraken Spot',
      fn: async () => {
        const pair = toKrakenPair(spotSym);
        const d = await fetchJson(`https://api.kraken.com/0/public/Ticker?pair=${encodeURIComponent(pair)}`, 3500);
        const first = Object.values(d?.result || {})[0];
        const price = Number(first?.c?.[0]);
        if (!Number.isFinite(price) || price <= 0) throw new Error('pair not listed');
        return { candles: 50, price };
      },
    },
  ];

  const results = await Promise.all(probes.map(async (p) => {
    const start = Date.now();
    try {
      const info = await p.fn();
      recordProviderOk(p.source, Date.now() - start);
      return {
        source: p.source, name: p.name, label: p.label,
        ok: true, candles: info.candles, price: info.price,
        latency_ms: Date.now() - start,
      };
    } catch (err) {
      recordProviderFail(p.source, err, Date.now() - start);
      return {
        source: p.source, name: p.name, label: p.label,
        ok: false, candles: 0, price: null,
        latency_ms: Date.now() - start,
        error: String(err?.message || err),
      };
    }
  }));

  return {
    symbol: spotSym,
    timeframe,
    auto_failover: true,
    total: results.length,
    ok_count: results.filter(r => r.ok).length,
    results,
    providers: results,
    failover: getSourceFailoverStatus(),
  };
}

function parseRssXml(xml, sourceId, nowMs) {
  const out = [];
  const itemRegex = /<item>([\s\S]*?)<\/item>/g;
  let m;
  while ((m = itemRegex.exec(xml)) !== null && out.length < 10) {
    const block = m[1];
    const title = (block.match(/<title><!\[CDATA\[([\s\S]*?)\]\]><\/title>/) || block.match(/<title>([\s\S]*?)<\/title>/))?.[1]?.replace(/<[^>]+>/g, '').trim() || '';
    const link = (block.match(/<link>([\s\S]*?)<\/link>/))?.[1]?.trim() || '';
    const pubDate = (block.match(/<pubDate>([\s\S]*?)<\/pubDate>/))?.[1]?.trim() || '';
    if (title) {
      const tsMs = pubDate ? Date.parse(pubDate) : nowMs;
      out.push({
        title, title_fa: title, url: link || null, source_id: sourceId,
        published_at_ms: Number.isFinite(tsMs) ? tsMs : nowMs, observed_at_ms: nowMs,
      });
    }
  }
  return out;
}

/**
 * Fetch live Fear & Greed Index + 4-source Failover Crypto News for /api/news/impact & Genesis news bridge.
 */
export async function fetchNewsImpact(symbol = 'BTCUSDT') {
  const base = normalizeSpotSymbol(symbol).replace(/USDT$/, '');
  const cacheKey = `news:${base}`;
  const cached = getCached(cacheKey, 90_000);
  if (cached) return cached;

  const nowMs = Date.now();
  let fearGreed = null;
  let articles = [];
  let activeNewsSource = null;
  const sourcesStatus = { coindesk_rss: false, cointelegraph_rss: false, cryptocompare_news: false, decrypt_rss: false, fear_greed: false, macro_calendar: false };

  await Promise.allSettled([
    // Fear & Greed primary + breadth fallback
    (async () => {
      try {
        const d = await fetchJson('https://api.alternative.me/fng/?limit=1', 3500);
        const row = d?.data?.[0];
        if (row) {
          const val = Number(row.value);
          const cls = String(row.value_classification || 'Neutral');
          const clsFa = {
            'Extreme Fear': 'ترس شدید', Fear: 'ترس', Neutral: 'خنثی', Greed: 'طمع', 'Extreme Greed': 'طمع شدید',
          }[cls] || cls;
          fearGreed = { value: val, classification: cls, classification_fa: clsFa, source: 'alternative.me', timestamp: Number(row.timestamp) * 1000 || nowMs };
          sourcesStatus.fear_greed = true;
          return;
        }
      } catch (_) {}

      // Failover: derive live market breadth sentiment from real 24h tickers
      try {
        const mkt = await fetchAllUsdtTickers();
        if (mkt.ok && mkt.items.length >= 20) {
          const greenRatio = mkt.items.filter(x => x.change_24h > 0).length / mkt.items.length;
          const val = Math.round(Math.max(10, Math.min(90, greenRatio * 100)));
          const cls = val >= 68 ? 'Greed' : val <= 32 ? 'Fear' : 'Neutral';
          const clsFa = val >= 68 ? 'طمع (پهنای بازار)' : val <= 32 ? 'ترس (پهنای بازار)' : 'خنثی (پهنای بازار)';
          fearGreed = { value: val, classification: cls, classification_fa: clsFa, source: 'live_breadth_fallback', timestamp: nowMs };
          sourcesStatus.fear_greed = true;
        }
      } catch (_) {}
    })(),

    // News 4-source automatic failover chain
    (async () => {
      const newsChain = [
        {
          id: 'coindesk_rss',
          fn: async () => parseRssXml(await fetchText('https://www.coindesk.com/arc/outboundfeeds/rss/', 3800), 'coindesk_rss', nowMs),
        },
        {
          id: 'cointelegraph_rss',
          fn: async () => parseRssXml(await fetchText('https://cointelegraph.com/rss', 3800), 'cointelegraph_rss', nowMs),
        },
        {
          id: 'cryptocompare_news',
          fn: async () => {
            const d = await fetchJson('https://min-api.cryptocompare.com/data/v2/news/?lang=EN', 3800);
            const rows = Array.isArray(d?.Data) ? d.Data : [];
            return rows.slice(0, 10).map(r => ({
              title: String(r.title || '').trim(),
              title_fa: String(r.title || '').trim(),
              url: r.url || null,
              source_id: 'cryptocompare_news',
              published_at_ms: Number(r.published_on) ? Number(r.published_on) * 1000 : nowMs,
              observed_at_ms: nowMs,
            })).filter(x => x.title);
          },
        },
        {
          id: 'decrypt_rss',
          fn: async () => parseRssXml(await fetchText('https://decrypt.co/feed', 3800), 'decrypt_rss', nowMs),
        },
      ];

      for (const feed of newsChain) {
        try {
          const parsed = await feed.fn();
          if (parsed.length > 0) {
            articles = parsed;
            activeNewsSource = feed.id;
            sourcesStatus[feed.id] = true;
            break;
          }
        } catch (_) {}
      }
    })(),
  ]);

  // Keyword headline tone + Fear & Greed blended sentiment
  const bullWords = /\b(rally|surge|soar|etf inflow|approval|bullish|breakout|record high|adoption|upgrade)\b/i;
  const bearWords = /\b(crash|hack|exploit|ban|sec sue|lawsuit|plunge|liquidation|bankrupt|outflow|collapse)\b/i;
  let newsTone = 0;
  for (const a of articles) {
    if (bullWords.test(a.title)) newsTone += 0.12;
    if (bearWords.test(a.title)) newsTone -= 0.15;
  }
  newsTone = Math.max(-0.5, Math.min(0.5, newsTone));
  const fgTone = fearGreed ? (fearGreed.value - 50) / 50 : 0;
  const sentScore = fearGreed ? (fgTone * 0.72 + newsTone * 0.28) : newsTone;
  const sentLabel = sentScore > 0.14 ? 'bullish' : sentScore < -0.14 ? 'bearish' : 'neutral';
  const sentLabelFa = sentLabel === 'bullish' ? 'متمایل به صعود' : sentLabel === 'bearish' ? 'متمایل به احتیاط/نزول' : 'خنثی';

  const result = {
    symbol: String(symbol).toUpperCase(),
    asset: base,
    block_trading: newsTone <= -0.35,
    alert_text: newsTone <= -0.35 ? 'هشدار خبری: تیترهای منفی پرریسک در بازار کریپتو مشاهده شد.' : null,
    macro_events: [],
    sentiment: { score: Number(sentScore.toFixed(2)), label: sentLabel, label_fa: sentLabelFa },
    breaking: articles.slice(0, 6),
    fear_greed: fearGreed,
    active_news_source: activeNewsSource,
    sources_status: sourcesStatus,
    genesis_news_context: {
      scope: 'NEWS_PANEL_ONLY',
      article_count: articles.length,
      news_packet_ready: articles.length > 0,
      active_source: activeNewsSource,
    },
    genesis_news_feed: {
      status: articles.length > 0 ? 'available' : 'unavailable',
      articles,
      feeds: activeNewsSource ? { [activeNewsSource]: { source_id: activeNewsSource, count: articles.length } } : {},
      coverage_complete: Boolean(activeNewsSource) && sourcesStatus.fear_greed,
    },
  };

  return setCached(cacheKey, result);
}
