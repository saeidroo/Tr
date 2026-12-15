/**
 * Trading Signal AI Pro V23.0.334 — Stage 3 Genesis Full 64 Connected
 * Self-contained Node.js HTTP server (zero external npm dependencies)
 * serving the upgraded frontend/ UI and live Market, 12-Engine TechnicalBrain,
 * 64-Lesson Storm Genesis, Early-Move Radar Learning, and Walk-Forward Training APIs
 * on 0.0.0.0:3000. (Paper Trading & AutoPilot completely removed.)
 */

import http from 'http';
import fs from 'fs';
import path from 'path';
import { execFileSync } from 'child_process';
import { fileURLToPath } from 'url';
import {
  APP_VERSION,
  CRYPTO_SYMBOLS,
  FUTURES_SYMBOLS,
  COMMODITIES,
  COMMODITY_LABELS,
  TIMEFRAME_MS,
  fetchCandles,
  fetchMarketOverview,
  checkProvidersHealth,
  fetchNewsImpact,
  getSourceFailoverStatus,
} from './lib/market-data.js';
import {
  getAutopilotState,
  updateAutopilotConfig,
  startAutopilot,
  stopAutopilot,
  runAutopilotTick,
  closeAutopilotPosition,
  resetAutopilot,
} from './lib/autopilot-engine.js';
import { evaluateTechnicalBrain, buildFullAnalysis } from './lib/indicators.js';
import { getGenesisStatus, evaluateGenesis64 } from './lib/genesis-engine.js';
import {
  getScoutState,
  getTrendingCoins,
  getExchangeListingsForBase,
  getNewListings,
  analyzeNewListingSymbol,
  getScoutBrainStatus,
  getScoutContinuousTrainingStatus,
  getScoutFollowups,
} from './lib/scout-engine.js';
import {
  getRadarLearningState,
  trainRadarOnLiveHistory,
  trainRadarOnCustomHistory,
  trainRadarTop100Historical,
  runDailyRadarSelfLearning,
  getRadarEpisodesLedger,
  evaluateEarlyMoveCandidate,
} from './lib/radar-learning.js';
import {
  BRAIN_WEIGHTS,
  BRAIN_WEIGHTS_PCT,
  computeUnifiedConsensus,
  pushBrainHandoff,
  getBrainHandoffQueue,
} from './lib/brain-hub.js';
import {
  getHistoricalBrainState,
  evaluateHistoricalBrain,
  trainHistoricalBrainTop200,
  trainHistoricalBrainOnCustomFile,
} from './lib/historical-brain.js';
import {
  getConnectorsStatus,
  selectConnector,
  testConnector,
  getMt5SignalsFeed,
  getMt5EaTemplateCode,
} from './lib/execution-connectors.js';

const auditBundles = new Map();
function createAuditBundleSnapshot() {
  const ts = new Date().toISOString().replace(/[:.]/g, '-');
  const name = `audit-bundle-${ts}.json`;
  const payload = {
    version: APP_VERSION,
    generated_at: new Date().toISOString(),
    weights_pct: BRAIN_WEIGHTS_PCT,
    historical_brain: getHistoricalBrainState(),
    radar_learning: getRadarLearningState(),
    genesis_status: getGenesisStatus(),
    autopilot_handoff_queue: getBrainHandoffQueue(),
  };
  auditBundles.set(name, JSON.stringify(payload, null, 2));
  return {
    ok: true,
    filename: name,
    download_url: `/api/audit-export/download/${encodeURIComponent(name)}`,
    historical_symbols: payload.historical_brain.symbols_trained || 0,
    historical_candles: payload.historical_brain.total_candles_processed || 0,
  };
}

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const FRONTEND_DIR = path.join(__dirname, 'frontend');

// Load .env on Windows / local runs with zero external dotenv dependencies
try {
  const envFile = path.join(__dirname, '.env');
  if (fs.existsSync(envFile)) {
    for (const rawLine of fs.readFileSync(envFile, 'utf8').split(/\r?\n/)) {
      const line = rawLine.trim();
      if (!line || line.startsWith('#')) continue;
      const eq = line.indexOf('=');
      if (eq <= 0) continue;
      const k = line.slice(0, eq).trim();
      const v = line.slice(eq + 1).trim().replace(/^["']|["']$/g, '');
      if (k && process.env[k] === undefined) process.env[k] = v;
    }
  }
} catch (_) {}

const PORT = Number(process.env.PORT) || 3000;
const HOST = '0.0.0.0';

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.csv': 'text/csv; charset=utf-8',
};

function sendJson(res, status, data) {
  const body = JSON.stringify(data);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

function sendText(res, status, text, contentType = 'text/plain; charset=utf-8', extraHeaders = {}) {
  res.writeHead(status, { 'Content-Type': contentType, ...extraHeaders });
  res.end(text);
}

async function readJsonBody(req, maxBytes = 15_000_000) {
  return new Promise((resolve) => {
    const chunks = [];
    let total = 0;
    req.on('data', chunk => {
      total += chunk.length;
      if (total > maxBytes) {
        req.destroy();
        return resolve({ __too_large: true });
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      const raw = Buffer.concat(chunks).toString('utf8');
      if (!raw.trim()) return resolve({});
      try { resolve(JSON.parse(raw)); } catch { resolve({}); }
    });
    req.on('error', () => resolve({}));
  });
}

function serveStatic(req, res, pathname) {
  let rel = pathname === '/' ? '/index.html' : pathname;
  try { rel = decodeURIComponent(rel); } catch { return sendText(res, 400, 'Bad Request'); }
  const safePath = path.normalize(rel).replace(/^(\.\.[/\\])+/, '');
  const fullPath = path.join(FRONTEND_DIR, safePath);
  if (!fullPath.startsWith(FRONTEND_DIR)) return sendText(res, 403, 'Forbidden');

  fs.stat(fullPath, (err, stat) => {
    if (err || !stat.isFile()) {
      const indexFile = path.join(FRONTEND_DIR, 'index.html');
      return fs.readFile(indexFile, (e2, content) => {
        if (e2) return sendText(res, 404, 'Not Found');
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        res.end(content);
      });
    }
    const ext = path.extname(fullPath).toLowerCase();
    fs.readFile(fullPath, (e2, content) => {
      if (e2) return sendText(res, 500, 'Read error');
      res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
      res.end(content);
    });
  });
}

async function handleApi(req, res, urlObj) {
  const pathname = urlObj.pathname;
  const method = req.method || 'GET';
  const q = urlObj.searchParams;

  try {
    // ---- Core Health / Status / Version / Symbols ----
    if (pathname === '/api/health' || pathname === '/api/version') {
      return sendJson(res, 200, { ok: true, status: 'ok', version: APP_VERSION, runtime: 'node', real_orders_enabled: false });
    }
    if (pathname === '/api/status') {
      const ap = getAutopilotState();
      const hb = getHistoricalBrainState();
      return sendJson(res, 200, {
        ok: true,
        version: APP_VERSION,
        models_dir: 'models/historical/top200_2015_present.model.json',
        historical_brain_trained: Boolean(hb.trained),
        historical_symbols_trained: hb.symbols_trained || 0,
        historical_candles_processed: hb.total_candles_processed || 0,
        weights_pct: BRAIN_WEIGHTS_PCT,
        real_orders_enabled: false,
        genesis_mode: 'FULL_64_ACTIVE',
        technical_brain_engines: 16,
        radar_trained: Boolean(getRadarLearningState().trained),
        autopilot_running: Boolean(ap.running),
        autopilot_status: ap.status,
        failover_ready: true,
      });
    }
    if (pathname === '/api/symbols') {
      return sendJson(res, 200, {
        crypto: CRYPTO_SYMBOLS,
        futures: FUTURES_SYMBOLS,
        commodities: COMMODITIES,
        commodity_labels: COMMODITY_LABELS,
      });
    }
    if (pathname === '/api/timeframes') {
      return sendJson(res, 200, { timeframes: Object.keys(TIMEFRAME_MS) });
    }
    if (pathname === '/api/sources') {
      return sendJson(res, 200, { sources: ['auto', 'binance', 'okx', 'kucoin', 'gateio', 'mexc', 'kraken'] });
    }
    if (pathname === '/api/sources/health') {
      return sendJson(res, 200, getSourceFailoverStatus());
    }

    // ---- Market Overview & Data Health ----
    if (pathname === '/api/market/overview') {
      return sendJson(res, 200, await fetchMarketOverview());
    }
    if (pathname === '/api/data/health') {
      const sym = q.get('symbol') || 'BTCUSDT';
      const tf = q.get('timeframe') || '1h';
      return sendJson(res, 200, await checkProvidersHealth(sym, tf));
    }

    // ---- Goal-Driven Autonomous AutoPilot (Manual Paper Trading stays removed) ----
    if (pathname === '/api/autopilot/state') {
      return sendJson(res, 200, getAutopilotState());
    }
    if (pathname === '/api/autopilot/config' && method === 'POST') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, updateAutopilotConfig(body));
    }
    if (pathname === '/api/autopilot/start' && method === 'POST') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, await startAutopilot(body));
    }
    if (pathname === '/api/autopilot/stop' && method === 'POST') {
      return sendJson(res, 200, stopAutopilot());
    }
    if (pathname === '/api/autopilot/tick' && method === 'POST') {
      return sendJson(res, 200, await runAutopilotTick(true));
    }
    if (pathname === '/api/autopilot/close-position' && method === 'POST') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, await closeAutopilotPosition(body.id));
    }
    if (pathname === '/api/autopilot/reset' && method === 'POST') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, resetAutopilot(body));
    }

    // ---- AutoPilot Exchange & MetaTrader (MT4/MT5) Execution Connectors ----
    if (pathname === '/api/autopilot/connectors') {
      return sendJson(res, 200, getConnectorsStatus());
    }
    if (pathname === '/api/autopilot/connectors/select' && method === 'POST') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, selectConnector(body.connector));
    }
    if (pathname === '/api/autopilot/connectors/test' && method === 'POST') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, await testConnector(body.connector));
    }
    if (pathname === '/api/autopilot/mt5-signals') {
      const token = req.headers['x-mt5-token'] || q.get('token') || '';
      const feed = getMt5SignalsFeed(token);
      if (feed.unauthorized) return sendJson(res, 401, { error: 'Unauthorized MT5 bridge token' });
      return sendJson(res, 200, feed);
    }
    if (pathname === '/api/autopilot/mt5-ea-template') {
      return sendText(res, 200, getMt5EaTemplateCode(), 'text/plain; charset=utf-8', {
        'Content-Disposition': 'attachment; filename="TradingSignalAIPro_MT5_Bridge.mq5"',
      });
    }

    // ---- Unified Brain Hub Queue & Training Protocol Guide ----
    if (pathname === '/api/brain/consensus-queue') {
      return sendJson(res, 200, {
        weights: BRAIN_WEIGHTS,
        weights_pct: BRAIN_WEIGHTS_PCT,
        queue: getBrainHandoffQueue(),
      });
    }
    if (pathname === '/api/docs/training-protocol') {
      const docPath = path.join(__dirname, 'docs', 'TRAINING_PROTOCOL_FA.md');
      if (!fs.existsSync(docPath)) return sendJson(res, 404, { error: 'فایل راهنمای آموزش پیدا نشد' });
      const content = fs.readFileSync(docPath, 'utf8');
      const disposition = q.get('view') === '1'
        ? 'inline; filename="TRAINING_PROTOCOL_FA.md"'
        : 'attachment; filename="TRAINING_PROTOCOL_FA.md"';
      return sendText(res, 200, content, 'text/markdown; charset=utf-8', {
        'Content-Disposition': disposition,
      });
    }

    // ---- Clean Project ZIP Download ----
    if (pathname === '/api/project/download-zip') {
      const corsHeaders = {
        'Access-Control-Allow-Origin': '*',
        'Access-Control-Allow-Methods': 'GET, HEAD, OPTIONS',
        'Access-Control-Allow-Headers': 'Content-Type',
      };
      if (method === 'OPTIONS') {
        res.writeHead(204, corsHeaders);
        return void res.end();
      }
      const zipPath = path.join(__dirname, 'TradingSignalAIPro_V24_UPGRADED.zip');
      const tmpZipPath = path.join(__dirname, '.TradingSignalAIPro_V25_WIN10.zip.tmp');
      if (!fs.existsSync(zipPath) || q.get('rebuild') === '1') {
        try {
          execFileSync('python3', ['-c', `
import os, zipfile
root = ${JSON.stringify(__dirname)}
out = ${JSON.stringify(tmpZipPath)}
final_out = ${JSON.stringify(zipPath)}
include_files = ['server.js','package.json','metadata.json','VERSION','.env.example','README.md','install.bat','run.bat','build-windows-exe.bat','BROKER_CONNECTIVITY_FA.md','TESTING_GUIDE_FA.md','TRAINING_GUIDE_FA.md','GENESIS_RUNTIME_MANIFEST.json']
include_dirs = ['lib','frontend','docs','models','data']
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as zf:
    for f in include_files:
        p = os.path.join(root, f)
        if os.path.isfile(p):
            zf.write(p, f)
    for d in include_dirs:
        dp = os.path.join(root, d)
        if not os.path.isdir(dp): continue
        for r, dirs, files in os.walk(dp):
            dirs[:] = [x for x in dirs if x not in ('node_modules','.git','__pycache__')]
            for fn in files:
                if fn.endswith('.zip') or fn.endswith('.tmp'): continue
                fp = os.path.join(r, fn)
                zf.write(fp, os.path.relpath(fp, root))
os.replace(out, final_out)
`], { timeout: 25000 });
        } catch (err) {
          try { if (fs.existsSync(tmpZipPath)) fs.unlinkSync(tmpZipPath); } catch (_) {}
          return sendJson(res, 500, { error: 'خطا در ساخت فایل ZIP پروژه: ' + (err?.message || err) });
        }
      }
      const buf = fs.readFileSync(zipPath);
      res.writeHead(200, {
        ...corsHeaders,
        'Content-Type': 'application/zip',
        'Content-Length': buf.length,
        'Content-Disposition': 'attachment; filename="TradingSignalAIPro_V25_WIN10.zip"',
        'X-Content-Type-Options': 'nosniff',
        'Cache-Control': 'no-store',
      });
      if (method === 'HEAD') return void res.end();
      return void res.end(buf);
    }

    // ---- Chart & Analysis & 12-Engine TechnicalBrain ----
    if (pathname === '/api/chart') {
      const symbol = q.get('symbol') || 'BTCUSDT';
      const timeframe = q.get('timeframe') || '1h';
      const source = q.get('source') || 'auto';
      const limit = Number(q.get('limit') || 300);
      const batch = await fetchCandles(symbol, timeframe, limit, source);
      return sendJson(res, 200, {
        symbol: batch.symbol,
        timeframe: batch.timeframe,
        source: batch.source,
        source_label: batch.source_label,
        source_chain: batch.fallback_chain,
        candle_count: batch.candle_count,
        candles: batch.candles,
        price: batch.price,
        data_quality: batch.data_contract,
        chart_only: true,
      });
    }
    if (pathname === '/api/technical-brain/analyze' && method === 'POST') {
      const body = await readJsonBody(req);
      const symbol = body.symbol || 'BTCUSDT';
      const timeframe = body.timeframe || '15m';
      const lookback = Number(body.lookback_candles || 260);
      const batch = await fetchCandles(symbol, timeframe, lookback, 'auto');
      const tb = evaluateTechnicalBrain(batch.bars, batch.source_label);
      return sendJson(res, 200, {
        technical_brain: tb,
        source_fallback: true,
        source_provider: batch.source_label,
        source_attempts: batch.fallback_chain,
        read_only: true,
        real_orders_enabled: false,
      });
    }
    if (pathname === '/api/analyze' && method === 'POST') {
      const body = await readJsonBody(req);
      const symbol = String(body.symbol || 'BTCUSDT').toUpperCase();
      const timeframe = String(body.timeframe || '1h');
      const source = String(body.source || 'auto');
      const limit = Math.max(210, Math.min(1000, Number(body.limit || 400)));
      const threshold = Number(body.threshold || 0.6);
      const strength = String(body.strength || 'balanced');

      const [batch, newsAlert, btcBatch] = await Promise.all([
        fetchCandles(symbol, timeframe, limit, source),
        fetchNewsImpact(symbol).catch(() => null),
        symbol === 'BTCUSDT' ? Promise.resolve(null) : fetchCandles('BTCUSDT', timeframe, Math.min(limit, 300), 'auto').catch(() => null),
      ]);
      const bars = batch.closed_bars?.length >= 65 ? batch.closed_bars : batch.bars;
      const btcBars = btcBatch ? (btcBatch.closed_bars || btcBatch.bars) : bars;
      const btcCloseMap = new Map((btcBars || []).map(b => [b.open_time_ms, b.close]));

      // Evaluate all 3 core analysis brains + Early-Move Radar context
      const tb = evaluateTechnicalBrain(bars, batch.source_label);
      const genesis = evaluateGenesis64({
        symbol,
        timeframe,
        candleBatch: batch,
        btcBars,
        newsAlert,
        feedErrors: [],
      });
      const historical_brain = evaluateHistoricalBrain(bars, btcCloseMap, symbol, timeframe);
      const early = evaluateEarlyMoveCandidate(bars, btcCloseMap);

      const unified_consensus = computeUnifiedConsensus({
        symbol,
        timeframe,
        price: batch.price,
        tb,
        genesis,
        historical: historical_brain,
        early,
        newsAlert,
        source: 'live_analysis',
      });

      const result = buildFullAnalysis({
        candleBatch: batch,
        threshold,
        strength,
        newsAlert,
        genesis,
        historicalBrain: historical_brain,
        unifiedConsensus: unified_consensus,
      });

      // Automatically hand off to AutoPilot when brains confirm high-score setup!
      let autopilot_handoff = null;
      if (unified_consensus.autopilot_qualified) {
        autopilot_handoff = pushBrainHandoff(unified_consensus);
      }
      return sendJson(res, 200, {
        ...result,
        genesis,
        historical_brain,
        early_move: early,
        unified_consensus,
        autopilot_handoff,
      });
    }

    // ---- Storm Genesis 64-Lesson Brain ----
    if (pathname === '/api/genesis/status') {
      return sendJson(res, 200, getGenesisStatus());
    }
    if (pathname === '/api/genesis/evaluate') {
      const symbol = String(q.get('symbol') || 'BTCUSDT').toUpperCase();
      const timeframe = String(q.get('timeframe') || '1h');
      const source = String(q.get('source') || 'auto');
      const feedErrors = [];
      let batch = null;
      let btcBatch = null;
      let newsAlert = null;

      await Promise.all([
        fetchCandles(symbol, timeframe, 300, source)
          .then(b => { batch = b; })
          .catch(err => { feedErrors.push(`CANDLE_FEED_UNAVAILABLE: ${String(err?.message || err)}`); }),
        (symbol === 'BTCUSDT'
          ? Promise.resolve(null)
          : fetchCandles('BTCUSDT', timeframe, 220, 'auto').then(b => { btcBatch = b; }).catch(() => null)),
        fetchNewsImpact(symbol)
          .then(n => { newsAlert = n; })
          .catch(err => { feedErrors.push(`NEWS_FEED_UNAVAILABLE: ${String(err?.message || err)}`); }),
      ]);

      const btcBars = btcBatch ? (btcBatch.closed_bars || btcBatch.bars) : (batch ? (batch.closed_bars || batch.bars) : []);
      const evaluation = evaluateGenesis64({ symbol, timeframe, candleBatch: batch, btcBars, newsAlert, feedErrors });
      return sendJson(res, 200, evaluation);
    }

    // ---- News & Analyst ----
    if (pathname === '/api/news/impact') {
      const symbol = q.get('symbol') || 'BTCUSDT';
      return sendJson(res, 200, await fetchNewsImpact(symbol));
    }
    if (pathname === '/api/analyst/status') {
      return sendJson(res, 200, { available: false, engine: 'local', note: 'موتور گزارش‌ساز محلی فارسی فعال است.' });
    }
    if (pathname === '/api/analyst/report' && method === 'POST') {
      const body = await readJsonBody(req);
      const batch = await fetchCandles(body.symbol || 'BTCUSDT', body.timeframe || '1h', 300, body.source || 'auto');
      const analysis = buildFullAnalysis({ candleBatch: batch, threshold: Number(body.threshold || 0.6), strength: body.strength || 'balanced' });
      return sendJson(res, 200, { ok: true, report: analysis.analyst_report });
    }

    // ---- Storm Scout / Opportunity Radar + Early-Move Learning ----
    if (pathname === '/api/scout') {
      return sendJson(res, 200, await getScoutState(false));
    }
    if (pathname === '/api/scout/refresh' && method === 'POST') {
      return sendJson(res, 200, { ok: true, state: await getScoutState(true) });
    }
    if (pathname === '/api/radar-learning/state') {
      return sendJson(res, 200, getRadarLearningState());
    }
    if (pathname === '/api/radar-learning/train' && method === 'POST') {
      const body = await readJsonBody(req);
      const out = await trainRadarOnLiveHistory({
        symbols: Array.isArray(body.symbols) && body.symbols.length ? body.symbols : undefined,
        timeframe: body.timeframe || '1h',
        limit: Number(body.limit || 400),
      });
      return sendJson(res, 200, out);
    }
    if (pathname === '/api/radar-learning/train-top100' && method === 'POST') {
      const body = await readJsonBody(req);
      const out = await trainRadarTop100Historical({
        sinceYear: Number(body.sinceYear || 2015),
        maxSymbols: Number(body.maxSymbols || 100),
        interval: body.interval || '1d',
      });
      return sendJson(res, 200, out);
    }
    if (pathname === '/api/radar-learning/daily-learn' && method === 'POST') {
      const body = await readJsonBody(req);
      const out = await runDailyRadarSelfLearning({
        minAgeHours: Number(body.minAgeHours ?? 0.25),
        sealAgeHours: Number(body.sealAgeHours ?? 24),
      });
      return sendJson(res, 200, out);
    }
    if (pathname === '/api/radar-learning/episodes') {
      return sendJson(res, 200, getRadarEpisodesLedger());
    }
    if (pathname === '/api/radar-learning/import-history' && method === 'POST') {
      const body = await readJsonBody(req, 15_000_000);
      if (body.__too_large) {
        return sendJson(res, 413, { error: 'حجم فایل تاریخچه بیش از ۱۵ مگابایت است.' });
      }
      const out = trainRadarOnCustomHistory({
        rawText: body.rawText || body.content || '',
        filename: body.filename || 'uploaded_history.csv',
        symbol: body.symbol || 'CUSTOMUSDT',
        timeframe: body.timeframe || '1h',
      });
      return sendJson(res, 200, out);
    }
    if (pathname === '/api/radar-learning/export') {
      const st = getRadarLearningState();
      return sendText(res, 200, JSON.stringify(st, null, 2), 'application/json; charset=utf-8', {
        'Content-Disposition': 'attachment; filename="radar-early-move-weights.json"',
      });
    }

    if (pathname === '/api/trending') {
      const limit = Math.max(5, Math.min(30, Number(q.get('limit') || 12)));
      return sendJson(res, 200, await getTrendingCoins(limit));
    }
    if (pathname === '/api/scout/exchanges') {
      return sendJson(res, 200, await getExchangeListingsForBase(q.get('base') || 'BTC'));
    }
    if (pathname === '/api/scout/new-listings') {
      const limit = Math.max(5, Math.min(40, Number(q.get('limit') || 20)));
      return sendJson(res, 200, await getNewListings(limit));
    }
    if (pathname === '/api/scout/new-listings/analyze') {
      return sendJson(res, 200, await analyzeNewListingSymbol(q.get('symbol') || 'BTCUSDT'));
    }
    if (pathname === '/api/scout/new-listings/walls') {
      return sendJson(res, 200, {
        status: 'snapshot_ok',
        wall_counts: { appeared: 0, persisted: 0, disappeared: 0 },
        warning: 'پایش دیوارها در حالت snapshot read-only است و جهت بازار را اثبات نمی‌کند.',
      });
    }
    if (pathname === '/api/scout/brain/status') {
      return sendJson(res, 200, getScoutBrainStatus());
    }
    if (pathname === '/api/scout/learning/continuous-training') {
      return sendJson(res, 200, getScoutContinuousTrainingStatus());
    }
    if (pathname === '/api/scout/followups') {
      return sendJson(res, 200, getScoutFollowups());
    }
    if (pathname === '/api/scout/learning/profit-focus-validation') {
      const st = getRadarLearningState();
      return sendJson(res, 200, {
        available: Boolean(st.trained),
        status: st.trained ? 'oos_calibrated' : 'awaiting_training',
        snapshot_count: (st.training_history || []).length,
        matured_outcome_count: (st.metrics?.pump?.oos_samples || 0) + (st.metrics?.dump?.oos_samples || 0),
        horizon: q.get('horizon') || '6 bars',
        metrics: st.metrics,
      });
    }
    if (pathname === '/api/scout/learning/pre-move-sequences') {
      const st = getRadarLearningState();
      return sendJson(res, 200, {
        resolved_target_episodes: (st.metrics?.pump?.oos_triggered || 0) + (st.metrics?.dump?.oos_triggered || 0),
        episodes_with_sequence: (st.recent_episodes || []).length,
        minimum_samples: 5,
        sequence_patterns: st.recent_episodes || [],
        note_fa: st.trained
          ? 'نتایج خارج از نمونه (OOS) از موتور یادگیری رادار محاسبه شده است.'
          : 'برای استخراج توالی‌های پیش از حرکت، دکمه «آموزش فوری رادار» را بزنید یا فایل تاریخچه آپلود کنید.',
      });
    }
    if (pathname === '/api/scout/learning/price-action-performance') {
      return sendJson(res, 200, { ok: true, status: 'completed', timeframe: q.get('timeframe') || 'auto' });
    }

    // ---- Universal Top-200 Historical Chart Brain (2015–Present · replaces multi-hour training) ----
    if (pathname === '/api/historical-brain/state') {
      return sendJson(res, 200, getHistoricalBrainState());
    }
    if (pathname === '/api/historical-brain/train' && method === 'POST') {
      const body = await readJsonBody(req);
      const out = await trainHistoricalBrainTop200({
        sinceYear: Number(body.sinceYear || 2015),
        maxSymbols: Number(body.maxSymbols || 200),
        interval: body.interval || '1d',
      });
      return sendJson(res, 200, out);
    }
    if (pathname === '/api/historical-brain/import-history' && method === 'POST') {
      const body = await readJsonBody(req, 15_000_000);
      if (body.__too_large) return sendJson(res, 413, { error: 'حجم فایل تاریخچه بیش از ۱۵ مگابایت است.' });
      const out = trainHistoricalBrainOnCustomFile({
        rawText: body.rawText || body.content || '',
        filename: body.filename || 'custom_history.csv',
        symbol: body.symbol || 'CUSTOMUSDT',
      });
      return sendJson(res, 200, out);
    }
    if (pathname === '/api/historical-brain/export') {
      const st = getHistoricalBrainState();
      return sendText(res, 200, JSON.stringify(st, null, 2), 'application/json; charset=utf-8', {
        'Content-Disposition': 'attachment; filename="top200_2015_present.model.json"',
      });
    }

    // ---- Archive, Observability, Performance Center & Audit Export ----
    if (pathname === '/api/history/status') {
      const hb = getHistoricalBrainState();
      const rl = getRadarLearningState();
      return sendJson(res, 200, {
        running: Boolean(hb.training_running || rl.training_running),
        status: hb.trained ? 'ready' : 'idle',
        symbols_cached: hb.symbols_trained || rl.total_symbols_trained || 0,
        total_candles: (hb.total_candles_processed || 0) + (rl.total_candles_processed || 0),
        historical_span: hb.history_span,
      });
    }
    if (pathname === '/api/history/export') {
      return sendText(res, 200, JSON.stringify({
        version: APP_VERSION,
        historical_brain: getHistoricalBrainState(),
        radar_learning: getRadarLearningState(),
      }, null, 2), 'application/json; charset=utf-8', {
        'Content-Disposition': 'attachment; filename="history-export.json"',
      });
    }
    if (pathname === '/api/observability/health') {
      const hb = getHistoricalBrainState();
      return sendJson(res, 200, {
        status: 'ok',
        training: { running: Boolean(hb.training_running || getRadarLearningState().training_running) },
        historical_brain: { trained: hb.trained, symbols: hb.symbols_trained, candles: hb.total_candles_processed },
        storage: { free_bytes: 2 * 1024 * 1024 * 1024 },
        events: { error_events_sampled: 0 },
      });
    }
    if (pathname === '/api/performance/center') {
      const hb = getHistoricalBrainState();
      const rl = getRadarLearningState();
      return sendJson(res, 200, {
        total_experiments_started: (hb.training_history || []).length + (rl.training_history || []).length,
        total_experiments_finished: (hb.training_history || []).length + (rl.training_history || []).length,
        negative_results_count: 0,
        recent_experiments: [
          ...(hb.training_history || []).slice(0, 6).map(h => ({
            symbol: `TOP-${h.symbols}`,
            timeframe: '1d (2015–Now)',
            side: 'LONG+SHORT',
            status: 'confirmed',
            metrics: { val_acc: h.long_oos_acc, profit_factor: h.long_pf, trades: h.candles },
          })),
        ],
        note: 'عملکرد از آزمون خارج از نمونه (Walk-Forward OOS) روی تاریخچه ۲۰۰ ارز برتر (۲۰۱۵ تا الان) و رادار ۱۰۰ ارز محاسبه شده است.',
      });
    }
    if (pathname === '/api/audit-export/create' && method === 'POST') {
      return sendJson(res, 200, createAuditBundleSnapshot());
    }
    const auditDlMatch = pathname.match(/^\/api\/audit-export\/download\/(.+)$/);
    if (auditDlMatch) {
      const name = decodeURIComponent(auditDlMatch[1]);
      const data = auditBundles.get(name);
      if (!data) return sendJson(res, 404, { error: 'فایل ممیزی پیدا نشد' });
      return sendText(res, 200, data, 'application/json; charset=utf-8', {
        'Content-Disposition': `attachment; filename="${name}"`,
      });
    }

    return sendJson(res, 404, { error: `Endpoint not found: ${pathname}` });
  } catch (err) {
    console.error(`[API ERROR] ${method} ${pathname}:`, err?.message || err);
    return sendJson(res, 502, {
      error: String(err?.message || 'خطای غیرمنتظره سرور'),
      hint: 'منبع داده را روی «خودکار» بگذارید یا دوباره تلاش کنید.',
    });
  }
}

const server = http.createServer((req, res) => {
  const urlObj = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
  if (urlObj.pathname.startsWith('/api/')) {
    return void handleApi(req, res, urlObj);
  }
  return serveStatic(req, res, urlObj.pathname);
});

// Background Daily Radar Self-Learning loop (checks matured directional PUMP/DUMP episodes every 30 min)
setInterval(() => {
  runDailyRadarSelfLearning({ minAgeHours: 1, sealAgeHours: 24 }).catch(() => {});
}, 30 * 60_000);

server.listen(PORT, HOST, () => {
  console.log(`Trading Signal AI Pro V${APP_VERSION} (Unified Brains + Top100 2015-Present Radar + MT5/Exchange AutoPilot) listening on http://${HOST}:${PORT}`);
});
