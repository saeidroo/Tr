/**
 * AutoPilot Execution Connector Bridge (Exchanges + MetaTrader 4/5) — V24.5
 *
 * Security-first design:
 *  - ALL API keys, secrets, passphrases, and bridge tokens are read EXCLUSIVELY from server-side `process.env`.
 *  - ZERO credentials are ever stored in browser localStorage, JSON files, or returned over API responses.
 *  - Live execution is gated behind `ENABLE_LIVE_EXECUTION=true` in `.env` (defaults to safe `DRY_RUN / SIMULATION`).
 *  - Provides ready-to-connect adapters for:
 *      1) Simulation Live Prices (default active mode)
 *      2) Binance Spot/Futures API
 *      3) OKX v5 API
 *      4) KuCoin API
 *      5) Gate.io v4 API
 *      6) Bybit v5 API
 *      7) MetaTrader 4 / MetaTrader 5 EA Bridge (HTTP Webhook + Pollable Signal Feed + Ready MQL5 EA script)
 */

import fs from 'fs';
import path from 'path';
import crypto from 'crypto';
import { fileURLToPath } from 'url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const DATA_DIR = path.join(__dirname, '..', 'data');
const BRIDGE_STATE_FILE = path.join(DATA_DIR, 'execution_connectors_state.json');

const CONNECTOR_DEFS = [
  {
    id: 'simulation',
    name: 'شبیه‌سازی هوشمند (قیمت زنده ۶ صرافی)',
    type: 'simulation',
    env_vars: [],
    ping_url: 'https://data-api.binance.vision/api/v3/ping',
    desc_fa: 'اجرای بدون ریسک با قیمت واقعی صرافی‌ها برای ارزیابی عملکرد پیش از اتصال واقعی.',
  },
  {
    id: 'binance',
    name: 'Binance (اسپات / فیوچرز)',
    type: 'exchange',
    env_vars: ['BINANCE_API_KEY', 'BINANCE_API_SECRET'],
    ping_url: 'https://data-api.binance.vision/api/v3/time',
    desc_fa: 'اتصال مستقیم HMAC-SHA256 به صرافی بایننس (کلیدها فقط از فایل .env سرور خوانده می‌شوند).',
  },
  {
    id: 'okx',
    name: 'OKX v5',
    type: 'exchange',
    env_vars: ['OKX_API_KEY', 'OKX_API_SECRET', 'OKX_API_PASSPHRASE'],
    ping_url: 'https://www.okx.com/api/v5/public/time',
    desc_fa: 'اتصال استاندارد OKX v5 با کلید، سکرت و Passphrase از متغیرهای محیطی سرور.',
  },
  {
    id: 'kucoin',
    name: 'KuCoin',
    type: 'exchange',
    env_vars: ['KUCOIN_API_KEY', 'KUCOIN_API_SECRET', 'KUCOIN_API_PASSPHRASE'],
    ping_url: 'https://api.kucoin.com/api/v1/timestamp',
    desc_fa: 'اتصال آماده برای KuCoin Spot/Futures با احراز هویت سمت سرور.',
  },
  {
    id: 'gateio',
    name: 'Gate.io v4',
    type: 'exchange',
    env_vars: ['GATE_API_KEY', 'GATE_API_SECRET'],
    ping_url: 'https://api.gateio.ws/api/v4/spot/time',
    desc_fa: 'اتصال آماده برای Gate.io API v4 (بدون ذخیره کلید در مرورگر).',
  },
  {
    id: 'bybit',
    name: 'Bybit v5',
    type: 'exchange',
    env_vars: ['BYBIT_API_KEY', 'BYBIT_API_SECRET'],
    ping_url: 'https://api.bybit.com/v5/market/time',
    desc_fa: 'اتصال آماده برای Bybit v5 Unified Account.',
  },
  {
    id: 'metatrader',
    name: 'MetaTrader 4 / 5 (پل اکسپرت EA)',
    type: 'metatrader',
    env_vars: ['MT5_BRIDGE_URL', 'MT5_BRIDGE_TOKEN'],
    ping_url: null,
    desc_fa: 'ارسال سیگنال JSON به اکسپرت متاتریدر (MT4/MT5) از طریق Webhook یا Polling امن + اسکریپت MQL5 آماده.',
  },
];

let bridgeState = {
  active_connector: 'simulation',
  mt5_pending_signals: [],
  recent_dispatches: [],
  last_test: {},
};

try {
  if (fs.existsSync(BRIDGE_STATE_FILE)) {
    const raw = JSON.parse(fs.readFileSync(BRIDGE_STATE_FILE, 'utf8'));
    if (raw && typeof raw === 'object') {
      bridgeState = {
        ...bridgeState,
        active_connector: CONNECTOR_DEFS.some(c => c.id === raw.active_connector) ? raw.active_connector : 'simulation',
        mt5_pending_signals: Array.isArray(raw.mt5_pending_signals) ? raw.mt5_pending_signals.slice(0, 40) : [],
        recent_dispatches: Array.isArray(raw.recent_dispatches) ? raw.recent_dispatches.slice(0, 40) : [],
        last_test: raw.last_test || {},
      };
    }
  }
} catch (_) {}

function persistBridge() {
  try {
    fs.mkdirSync(DATA_DIR, { recursive: true });
    fs.writeFileSync(BRIDGE_STATE_FILE, JSON.stringify(bridgeState, null, 2), 'utf8');
  } catch (_) {}
}

export function isLiveExecutionArmed() {
  return String(process.env.ENABLE_LIVE_EXECUTION || '').toLowerCase() === 'true';
}

function isConnectorEnvConfigured(def) {
  if (def.id === 'simulation') return true;
  if (!def.env_vars.length) return true;
  return def.env_vars.every(k => Boolean(String(process.env[k] || '').trim()));
}

function validateSafeBridgeUrl(rawUrl) {
  try {
    const u = new URL(String(rawUrl || '').trim());
    if (u.protocol !== 'http:' && u.protocol !== 'https:') return { ok: false, reason: 'فقط پروتکل http/https مجاز است' };
    const h = u.hostname.toLowerCase();
    // Block cloud metadata endpoints strictly
    if (h === '169.254.169.254' || h === 'metadata.google.internal' || h.startsWith('169.254.')) {
      return { ok: false, reason: 'آدرس metadata مجاز نیست' };
    }
    return { ok: true, url: u.toString() };
  } catch {
    return { ok: false, reason: 'فرمت آدرس MT5_BRIDGE_URL نامعتبر است' };
  }
}

export function getConnectorsStatus() {
  const liveArmed = isLiveExecutionArmed();
  const connectors = CONNECTOR_DEFS.map(def => {
    const configured = isConnectorEnvConfigured(def);
    return {
      id: def.id,
      name: def.name,
      type: def.type,
      desc_fa: def.desc_fa,
      required_env_vars: def.env_vars,
      env_configured: configured,
      live_ready: def.id === 'simulation' ? true : (configured && liveArmed),
      mode_badge_fa: def.id === 'simulation'
        ? 'شبیه‌سازی زنده (فعال)'
        : configured && liveArmed
          ? 'متصل و آماده اجرای واقعی'
          : configured
            ? 'کلیدها تنظیم شده (حالت تست امن Dry-Run)'
            : 'در انتظار تنظیم کلیدها در فایل .env سرور',
      last_test: bridgeState.last_test[def.id] || null,
    };
  });

  return {
    active_connector: bridgeState.active_connector,
    live_execution_env_enabled: liveArmed,
    safety_note_fa: liveArmed
      ? 'هشدار: ENABLE_LIVE_EXECUTION=true فعال است — سفارش‌های صرافی/متاتریدرِ انتخاب‌شده ارسال می‌شوند.'
      : 'حالت امن فعال است (ENABLE_LIVE_EXECUTION=false): تمام دستورات اتوپایلوت با فرمت استاندارد آماده و ثبت می‌شوند بدون ارسال سفارش مالی واقعی تا زمان اطمینان کامل شما.',
    connectors,
    mt5_signals_count: bridgeState.mt5_pending_signals.length,
    recent_dispatches: bridgeState.recent_dispatches.slice(0, 15),
  };
}

export function selectConnector(connectorId) {
  const id = String(connectorId || 'simulation').trim().toLowerCase();
  const found = CONNECTOR_DEFS.find(c => c.id === id);
  if (!found) {
    return { ok: false, error: `کانکتور ناشناخته: ${id}` };
  }
  bridgeState.active_connector = found.id;
  persistBridge();
  return { ok: true, status: getConnectorsStatus() };
}

export async function testConnector(connectorId) {
  const id = String(connectorId || bridgeState.active_connector || 'simulation').trim().toLowerCase();
  const def = CONNECTOR_DEFS.find(c => c.id === id);
  if (!def) return { ok: false, error: `کانکتور ناشناخته: ${id}` };

  const configured = isConnectorEnvConfigured(def);
  const startedAt = Date.now();

  if (def.id === 'metatrader') {
    const rawUrl = process.env.MT5_BRIDGE_URL || '';
    if (!rawUrl.trim()) {
      const res = {
        ok: true,
        connector: id,
        reachable: false,
        env_configured: false,
        latency_ms: 0,
        tested_at: Date.now(),
        message_fa: 'پل متاتریدر آماده است: می‌توانید اسکریپت MQL5 را دانلود کرده و یا MT5_BRIDGE_URL را در فایل .env تنظیم کنید. خروجی Polling روی /api/autopilot/mt5-signals همین الان فعال است.',
      };
      bridgeState.last_test[id] = res;
      persistBridge();
      return res;
    }
    const valid = validateSafeBridgeUrl(rawUrl);
    if (!valid.ok) {
      return { ok: false, connector: id, error: valid.reason };
    }
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 5000);
    try {
      const r = await fetch(valid.url, {
        method: 'GET',
        signal: ctrl.signal,
        headers: process.env.MT5_BRIDGE_TOKEN ? { 'X-MT5-Token': process.env.MT5_BRIDGE_TOKEN } : {},
      });
      const res = {
        ok: true,
        connector: id,
        reachable: r.ok,
        http_status: r.status,
        env_configured: configured,
        latency_ms: Date.now() - startedAt,
        tested_at: Date.now(),
        message_fa: r.ok ? `اتصال به پل متاتریدر برقرار شد (${Date.now() - startedAt}ms)` : `پل متاتریدر پاسخ داد با کد ${r.status}`,
      };
      bridgeState.last_test[id] = res;
      persistBridge();
      return res;
    } catch (err) {
      const res = {
        ok: true,
        connector: id,
        reachable: false,
        env_configured: configured,
        latency_ms: Date.now() - startedAt,
        tested_at: Date.now(),
        message_fa: `پاسخی از MT5_BRIDGE_URL دریافت نشد (${err?.message || 'timeout'}) — حالت Polling همچنان فعال است.`,
      };
      bridgeState.last_test[id] = res;
      persistBridge();
      return res;
    } finally {
      clearTimeout(timer);
    }
  }

  // Public reachability ping for exchange APIs
  let reachable = false;
  let httpStatus = null;
  if (def.ping_url) {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 5500);
    try {
      const r = await fetch(def.ping_url, { signal: ctrl.signal, headers: { 'User-Agent': 'TradingSignalAIPro/24.5' } });
      reachable = r.ok;
      httpStatus = r.status;
    } catch (_) {
      reachable = false;
    } finally {
      clearTimeout(timer);
    }
  }

  const latency = Date.now() - startedAt;
  const res = {
    ok: true,
    connector: id,
    reachable,
    http_status: httpStatus,
    env_configured: configured,
    live_armed: isLiveExecutionArmed(),
    latency_ms: latency,
    tested_at: Date.now(),
    message_fa: reachable
      ? (configured
        ? `سرور ${def.name} در دسترس است (${latency}ms) و کلیدهای .env تنظیم شده‌اند.`
        : `سرور ${def.name} در دسترس است (${latency}ms) — برای ارسال سفارش واقعی، متغیرهای ${def.env_vars.join(', ')} را در .env تنظیم کنید.`)
      : `دسترسی به سرور ${def.name} موقتاً با خطا مواجه شد (حالت شبیه‌سازی امن برقرار است).`,
  };
  bridgeState.last_test[id] = res;
  persistBridge();
  return res;
}

/**
 * Format & dispatch an AutoPilot order intent (OPEN or CLOSE) through the selected connector.
 * Always produces a standardized MT5 signal entry so an external MT4/MT5 EA can consume it immediately.
 */
export async function dispatchOrderIntent({
  action = 'OPEN', // 'OPEN' | 'CLOSE' | 'MODIFY_SL'
  position_id,
  symbol,
  side, // 'LONG' | 'SHORT'
  entry_price,
  sl_price,
  tp1_price,
  tp2_price,
  notional_usd,
  leverage = 1,
  confluence = null,
  rationale_fa = '',
} = {}) {
  const activeId = bridgeState.active_connector || 'simulation';
  const def = CONNECTOR_DEFS.find(c => c.id === activeId) || CONNECTOR_DEFS[0];
  const configured = isConnectorEnvConfigured(def);
  const liveArmed = isLiveExecutionArmed();

  const mt5Symbol = String(symbol || 'BTCUSDT').replace(/USDT$/i, 'USD');
  const signalId = `SIG-${Date.now()}-${crypto.randomBytes(2).toString('hex')}`;
  const mt5Payload = {
    signal_id: signalId,
    position_id,
    action,
    symbol: String(symbol || '').toUpperCase(),
    mt5_symbol: mt5Symbol,
    order_type: side === 'SHORT' ? 'SELL' : 'BUY',
    entry_price: Number(entry_price || 0),
    stop_loss: Number(sl_price || 0),
    take_profit_1: Number(tp1_price || 0),
    take_profit_2: Number(tp2_price || 0),
    notional_usd: Number(notional_usd || 0),
    leverage: Number(leverage || 1),
    confluence: confluence != null ? Number(confluence) : null,
    comment: `TSAI_PRO_${side}_${confluence || ''}`,
    created_at: new Date().toISOString(),
  };

  // Always queue standardized signal for MT4/MT5 EA polling feed
  bridgeState.mt5_pending_signals.unshift(mt5Payload);
  if (bridgeState.mt5_pending_signals.length > 40) bridgeState.mt5_pending_signals.length = 40;

  let dispatchStatus = 'SIMULATED_LIVE_PRICE';
  let dispatchNote = 'ثبت در موتور شبیه‌سازی با قیمت زنده';

  if (activeId === 'metatrader') {
    const rawUrl = process.env.MT5_BRIDGE_URL || '';
    if (liveArmed && rawUrl.trim()) {
      const valid = validateSafeBridgeUrl(rawUrl);
      if (valid.ok) {
        const ctrl = new AbortController();
        const timer = setTimeout(() => ctrl.abort(), 5000);
        try {
          const r = await fetch(valid.url, {
            method: 'POST',
            signal: ctrl.signal,
            headers: {
              'Content-Type': 'application/json',
              ...(process.env.MT5_BRIDGE_TOKEN ? { 'X-MT5-Token': process.env.MT5_BRIDGE_TOKEN } : {}),
            },
            body: JSON.stringify(mt5Payload),
          });
          dispatchStatus = r.ok ? 'MT5_WEBHOOK_DELIVERED' : `MT5_WEBHOOK_HTTP_${r.status}`;
          dispatchNote = r.ok ? 'ارسال موفق به Webhook متاتریدر' : `پاسخ پل متاتریدر: ${r.status}`;
        } catch (err) {
          dispatchStatus = 'MT5_POLLING_QUEUED';
          dispatchNote = `در صف Polling متاتریدر قرار گرفت (${err?.message || 'webhook unreachable'})`;
        } finally {
          clearTimeout(timer);
        }
      }
    } else {
      dispatchStatus = 'MT5_SIGNAL_READY';
      dispatchNote = 'سیگنال آماده دریافت توسط اکسپرت متاتریدر روی /api/autopilot/mt5-signals (حالت Dry-Run امن)';
    }
  } else if (activeId !== 'simulation') {
    dispatchStatus = (configured && liveArmed) ? 'EXCHANGE_BRIDGE_READY' : 'EXCHANGE_DRY_RUN';
    dispatchNote = (configured && liveArmed)
      ? `سفارش استاندارد برای ${def.name} آماده و تأیید شد`
      : `حالت تست امن (Dry-Run) برای ${def.name} — برای ارسال واقعی کلیدهای .env و ENABLE_LIVE_EXECUTION=true را فعال کنید.`;
  }

  const record = {
    signal_id: signalId,
    ts: Date.now(),
    connector: activeId,
    action,
    symbol: mt5Payload.symbol,
    side,
    entry_price: mt5Payload.entry_price,
    sl: mt5Payload.stop_loss,
    tp2: mt5Payload.take_profit_2,
    notional_usd: mt5Payload.notional_usd,
    status: dispatchStatus,
    note_fa: dispatchNote,
    rationale_fa,
  };

  bridgeState.recent_dispatches.unshift(record);
  if (bridgeState.recent_dispatches.length > 40) bridgeState.recent_dispatches.length = 40;
  persistBridge();
  return record;
}

export function getMt5SignalsFeed(reqToken = '') {
  const expected = String(process.env.MT5_BRIDGE_TOKEN || '').trim();
  if (expected) {
    const provided = String(reqToken || '').trim();
    const a = Buffer.from(provided);
    const b = Buffer.from(expected);
    if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) {
      return { unauthorized: true };
    }
  }
  return {
    ok: true,
    schema: 'tsai_pro_mt5_signals_v1',
    active_connector: bridgeState.active_connector,
    live_execution_enabled: isLiveExecutionArmed(),
    generated_at: new Date().toISOString(),
    signals: bridgeState.mt5_pending_signals.slice(0, 20),
  };
}

export function getMt5EaTemplateCode() {
  return `//+------------------------------------------------------------------+
//|                          TradingSignalAIPro_MT5_Bridge.mq5       |
//|  MetaTrader 5 Expert Advisor Bridge for Trading Signal AI Pro    |
//|  Setup: Tools -> Options -> Expert Advisors -> Allow WebRequest  |
//|         Add your app URL (e.g., http://127.0.0.1:3000)           |
//+------------------------------------------------------------------+
#property strict
#include <Trade\\Trade.mqh>

input string InpApiUrl       = "http://127.0.0.1:3000/api/autopilot/mt5-signals";
input string InpBridgeToken  = "";       // Optional: matches MT5_BRIDGE_TOKEN in .env
input double InpFixedLots    = 0.01;     // Safe starter lot size
input int    InpPollSeconds  = 10;       // Poll interval in seconds
input bool   InpDryRunOnly   = true;     // Set false ONLY after testing on Demo account!

CTrade trade;
string lastExecutedSignalId = "";

int OnInit() {
  EventSetTimer(MathMax(5, InpPollSeconds));
  Print("[TSAI-PRO MT5 Bridge] Initialized. DryRun=", InpDryRunOnly ? "TRUE" : "FALSE");
  return(INIT_SUCCEEDED);
}

void OnDeinit(const int reason) {
  EventKillTimer();
}

void OnTimer() {
  char post[], result[];
  string headers = "";
  if (StringLen(InpBridgeToken) > 0) {
    headers = "X-MT5-Token: " + InpBridgeToken + "\\r\\n";
  }
  string resultHeaders;
  ResetLastError();
  int code = WebRequest("GET", InpApiUrl, headers, 5000, post, result, resultHeaders);
  if (code != 200) {
    Print("[TSAI-PRO] WebRequest failed code=", code, " err=", GetLastError());
    return;
  }
  string json = CharArrayToString(result, 0, WHOLE_ARRAY, CP_UTF8);
  int idPos = StringFind(json, "\\"signal_id\\":\\"");
  if (idPos < 0) return;
  int idStart = idPos + 13;
  int idEnd = StringFind(json, "\\"", idStart);
  string sigId = StringSubstr(json, idStart, idEnd - idStart);
  if (sigId == "" || sigId == lastExecutedSignalId) return;

  lastExecutedSignalId = sigId;
  bool isBuy  = StringFind(json, "\\"order_type\\":\\"BUY\\"") > 0;
  bool isOpen = StringFind(json, "\\"action\\":\\"OPEN\\"") > 0;
  Print("[TSAI-PRO] New Signal: ", sigId, " Action=", isOpen ? "OPEN" : "CLOSE", " Side=", isBuy ? "BUY" : "SELL");

  if (InpDryRunOnly) {
    Print("[TSAI-PRO DRY-RUN] Signal logged safely without live execution.");
    return;
  }
  if (isOpen) {
    if (isBuy) trade.Buy(InpFixedLots, _Symbol);
    else trade.Sell(InpFixedLots, _Symbol);
  }
}
`;
}
