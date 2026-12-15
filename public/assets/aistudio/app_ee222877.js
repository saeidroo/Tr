/* Trading Signal AI Pro - Frontend logic */
const $ = id => document.getElementById(id);
const API = '';  // same origin

// V19.1: escape every untrusted string (LLM output, server errors, symbol names)
// before it is placed into innerHTML.
function esc(v){
  return String(v == null ? '' : v).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
}

// HTML escaping does not make a URL scheme safe. External links are restricted
// to HTTP(S) before they enter an href attribute.
function safeExternalHref(value){
  try {
    const raw = String(value || '').trim();
    if(!/^https?:\/\//i.test(raw)) return '#';
    const url = new URL(raw);
    return (url.protocol === 'https:' || url.protocol === 'http:') ? url.href : '#';
  } catch(_){ return '#'; }
}

// Read API responses defensively. A stale server or missing route may return
// an HTML page (often beginning with <!doctype) instead of JSON.
async function readApiJson(response){
  const raw = await response.text();
  let data;
  try { data = raw ? JSON.parse(raw) : {}; }
  catch(_){
    const contentType = response.headers.get('content-type') || 'unknown';
    throw new Error(`پاسخ API معتبر نیست (HTTP ${response.status}، ${contentType}). احتمالاً نسخه دیگری از سرور روی این آدرس اجراست یا مسیر API پیدا نشده است. صفحه را با run.bat همین پوشه اجرا کن.`);
  }
  if(!response.ok) throw new Error([data.error, data.hint].filter(Boolean).join(' — ') || `خطای سرور: HTTP ${response.status}`);
  return data;
}

let symbolsData = {crypto: [], futures: [], futures_labels: {}, commodities: [], commodity_labels: {}};
const FUT_SUFFIX = 'PERP';   // V21: BTCUSDTPERP = USDT-margined perpetual futures
const FUT_SOURCES = ['auto','binance','bybit','okx','gateio','bitget','history'];
function isFuturesSym(s){ s = String(s||'').toUpperCase(); return s.length > 8 && s.endsWith('USDT'+FUT_SUFFIX); }
function futBase(s){ return isFuturesSym(s) ? String(s).toUpperCase().slice(0, -FUT_SUFFIX.length) : s; }
function symLabel(s){ return isFuturesSym(s) ? (symbolsData.futures_labels||{})[s] || (futBase(s)+' · فیوچرز دائمی') : s; }
let lastCandles = [];
let lastEmas = {};
let lastHistory = [];
let lastProb = 0.5;
let lastThreshold = 0.6;
let lastSignal = null;
let lastTechnicalBrain = null;
let lastAtr = 0;
let chartLayout = null;
let chartHoverIndex = -1;
const chartOverlayState = { showEmas: true, showBB: true, showVwap: true, showSmc: true, subPane: 'rsi' };

/** Smart auto-scroll: only force-scroll if user is already near the bottom. */
function isNearBottom(el, threshold=90){
  if(!el) return true;
  return (el.scrollHeight - el.scrollTop - el.clientHeight) <= threshold;
}
function setLogText(el, text, forceBottom=false){
  if(!el) return;
  const stick = forceBottom || isNearBottom(el);
  el.textContent = text;
  if(stick) el.scrollTop = el.scrollHeight;
  updateScrollBtn(el);
}
function appendLogLine(el, line){
  if(!el) return;
  const stick = isNearBottom(el);
  el.textContent += (el.textContent ? '\n' : '') + line;
  if(stick) el.scrollTop = el.scrollHeight;
  updateScrollBtn(el);
}
function updateScrollBtn(el){
  if(!el) return;
  const wrap = el.closest('.log-wrap');
  if(!wrap) return;
  const btn = wrap.querySelector('.scroll-bottom-btn');
  if(!btn) return;
  btn.classList.toggle('visible', !isNearBottom(el, 60));
}
function setupSmartLogs(){
  document.querySelectorAll('.smart-log').forEach(el=>{
    el.addEventListener('scroll', ()=> updateScrollBtn(el));
  });
  document.querySelectorAll('.scroll-bottom-btn').forEach(btn=>{
    btn.addEventListener('click', ()=>{
      const target = $(btn.dataset.target);
      if(target){ target.scrollTop = target.scrollHeight; updateScrollBtn(target); }
    });
  });
}

function log(msg){
  const el = $('log');
  const t = new Date().toLocaleTimeString('fa-IR');
  appendLogLine(el, `[${t}] ${msg}`);
}

// V20: full decimals — digit count adapts to the price magnitude so micro-price
// coins (e.g. 0.0000012) are no longer truncated.
function fmt(n){
  if(n == null || isNaN(n)) return '—';
  n = Number(n);
  const a = Math.abs(n);
  const max = a >= 100 ? 2 : a >= 1 ? 4 : a >= 0.01 ? 6 : 10;
  return n.toLocaleString('en-US', {minimumFractionDigits: 0, maximumFractionDigits: max});
}

function fmtCompact(n){
  n = Number(n) || 0;
  const a = Math.abs(n);
  return a >= 1e9 ? (n/1e9).toFixed(2)+'B'
       : a >= 1e6 ? (n/1e6).toFixed(1)+'M'
       : a >= 1e3 ? (n/1e3).toFixed(1)+'K'
       : n.toLocaleString('en-US', {maximumFractionDigits: 2});
}

function setStatus(text, cls=''){
  const el = $('status');
  el.textContent = text;
  el.className = 'status ' + cls;
}

function onSourceChange(){
  // Source switch handler kept lightweight after removal of per-coin multi-hour learning
}

// ============ Init ============
async function init(){
  const mpOn = (k) => !window.ModulePower || window.ModulePower.isEnabled(k);
  if (mpOn('newsFeed')) pollNews();
  if(newsPollTimer)clearInterval(newsPollTimer);
  newsPollTimer=setInterval(() => { if (mpOn('newsFeed')) pollNews(); }, 60000);
  log('بارگذاری...');
  try {
    // Load symbols
    const r = await fetch(API + '/api/symbols');
    symbolsData = await r.json();
    populateSymbols();

    await loadStatus();

    // Wire events
    $('symbol').onchange = onSymbolChange;
    $('analyze').onclick = runAnalyze;
    $('refresh').onclick = runAnalyze;
    $('threshold').onchange = () => { if(lastCandles.length) runAnalyze(); };
    $('source').onchange = onSourceChange;
    $('chartRange').onchange = drawChart;
    $('chartTf').onchange = () => { $('tf').value = $('chartTf').value; runAnalyze(); };
    $('tf').onchange = () => { $('chartTf').value = $('tf').value; };
    $('chartRefresh').onclick = () => { $('tf').value = $('chartTf').value; runAnalyze(); };
    setupChartInteractions();
    // V20: trendline tool buttons
    const tdBtn = $('trendDraw'); if(tdBtn) tdBtn.onclick = toggleTrendDraw;
    const tuBtn = $('trendUndo'); if(tuBtn) tuBtn.onclick = undoLastTrendLine;
    const tcBtn = $('trendClear'); if(tcBtn) tcBtn.onclick = clearTrendLines;
    // V24: multi-pane chart overlay toggles
    const applyChartOpts = () => {
      if (tvChart && typeof tvChart.setChartOptions === 'function') tvChart.setChartOptions(chartOverlayState);
    };
    const bindToggle = (id, key) => {
      const btn = $(id);
      if (!btn) return;
      btn.addEventListener('click', () => {
        chartOverlayState[key] = !chartOverlayState[key];
        btn.classList.toggle('active', chartOverlayState[key]);
        applyChartOpts();
      });
    };
    bindToggle('chartToggleEma', 'showEmas');
    bindToggle('chartToggleBB', 'showBB');
    bindToggle('chartToggleVwap', 'showVwap');
    bindToggle('chartToggleSmc', 'showSmc');
    const subSel = $('chartSubPane');
    if (subSel) {
      subSel.addEventListener('change', () => {
        chartOverlayState.subPane = subSel.value || 'rsi';
        applyChartOpts();
      });
    }
    window.addEventListener('resize', () => { if(lastCandles.length) drawChart(); });
    syncTradingViewLink();
    if ($('sourceHealth')) $('sourceHealth').onclick = checkDataSources;
    // V19: narrative report panel
    const deepBtn = $('analystDeep');
    if (deepBtn) deepBtn.onclick = requestDeepReport;
    loadAnalystStatus();
    initTrending();
    initStorm();
    // Auto-Optimal toolbar reset button
    const autoResetBtn = $('toolbarAutoReset');
    if (autoResetBtn) {
      autoResetBtn.onclick = () => {
        if ($('limit')) $('limit').value = '1500';
        if ($('source')) $('source').value = 'auto';
        if ($('threshold')) $('threshold').value = '0.60';
        if ($('strength')) $('strength').value = 'balanced';
        if ($('autoOptNote')) $('autoOptNote').textContent = 'حالت خودکار بهینه: ۱۵۰۰ کندل · آستانه کالیبره ۶۰٪ · متعادل · failover خودکار ۶ صرافی';
        runAnalyze();
      };
    }
    if ($('historyStart')) $('historyStart').onclick = startHistoryBackfill;
    if ($('historyExport')) $('historyExport').onclick = downloadHistoryArchive;
    if ($('historyStop')) $('historyStop').onclick = stopHistoryBackfill;
    setupSmartLogs();
    const newsBtn = $('newsRefreshBtn');
    if(newsBtn) newsBtn.onclick = ()=> pollNews();
    pollHistoryStatus();
    setInterval(() => { if (mpOn('trainingTools')) pollHistoryStatus(); }, 8000);

    onSymbolChange();
    log('منابع داده زنده: Binance Public Data، OKX، KuCoin، Gate.io و Kraken متصل هستند.');
    log('در حال اجرای تحلیل سه‌گانه: پروفسور تکنیکال (۳۵٪) + ۶۴ درس Storm Genesis (۳۵٪) + حافظه تاریخی ۲۰۰ ارز برتر ۲۰۱۵–الان (۳۰٪)…');
    setTimeout(() => { runAnalyze(); }, 250);
  } catch(e){
    log('خطای راه‌اندازی: ' + e.message);
    setStatus('● خطا', 'err');
  }
}

function populateSymbols(){
  const sel = $('symbol');
  sel.innerHTML = '';
  const og1 = document.createElement('optgroup');
  og1.label = 'ارز دیجیتال';
  symbolsData.crypto.forEach(s => {
    const o = document.createElement('option');
    o.value = s; o.textContent = s;
    og1.appendChild(o);
  });
  sel.appendChild(og1);
  // V21: famous perpetual futures get their own group in the chart/analysis selector
  const ogF = document.createElement('optgroup');
  ogF.label = 'فیوچرز دائمی (مشهورها)';
  (symbolsData.futures || []).forEach(s => {
    const o = document.createElement('option');
    o.value = s; o.textContent = symLabel(s);
    ogF.appendChild(o);
  });
  if((symbolsData.futures || []).length) sel.appendChild(ogF);
  const og2 = document.createElement('optgroup');
  og2.label = 'کالا (جهانی)';
  symbolsData.commodities.forEach(s => {
    const o = document.createElement('option');
    o.value = s; o.textContent = symbolsData.commodity_labels[s] || s;
    og2.appendChild(o);
  });
  sel.appendChild(og2);
}

async function checkDataSources(){
  const symbol = $('symbol').value;
  const timeframe = $('tf').value;
  const btn = $('sourceHealth');
  btn.disabled = true;
  btn.textContent = 'در حال آزمایش...';
  log(`آزمایش منابع برای ${symbol} ${timeframe} ...`);
  try {
    const response = await fetch(`${API}/api/data/health?symbol=${encodeURIComponent(symbol)}&timeframe=${encodeURIComponent(timeframe)}`);
    const data = await response.json();
    if(!response.ok) throw new Error(data.error || 'خطای بررسی منابع');
    (data.results || []).forEach(item => {
      const status = item.skipped ? 'تنظیم نشده' : item.ok ? `OK (${item.candles} کندل، ${item.latency_ms}ms)` : `ناموفق: ${item.error || 'داده کافی نیست'}`;
      log(`${item.label || item.source}: ${status}`);
    });
    const good = (data.results || []).filter(x => x.ok).length;
    setStatus(`● ${good} منبع سالم`, good ? 'ok' : 'err');
  } catch(error){
    log('خطای آزمایش منابع: ' + error.message);
    setStatus('● خطا در بررسی منابع', 'err');
  } finally {
    btn.disabled = false;
    btn.textContent = 'آزمایش منابع';
  }
}

function onSymbolChange(){
  pollNews();
  syncTradingViewLink();
  const sym = $('symbol').value;
  const isC = symbolsData.commodities.includes(sym);
  $('source').disabled = false;
  // V21: futures only work with futures-capable feeds; pick auto if the current one cannot serve them
  if(isFuturesSym(sym) && !FUT_SOURCES.includes($('source').value)){ $('source').value = 'auto'; }
  if(isC && $('source').value !== 'yahoo' && $('source').value !== 'history') $('source').value = 'yahoo';
  else if(!isC && $('source').value === 'yahoo') $('source').value = 'auto';
}

function syncTradingViewLink(){
  const el = $('tv');
  if(!el) return;
  const sym = $('symbol')?.value || 'BTCUSDT';
  let tv = isFuturesSym(sym) ? 'BINANCE:' + futBase(sym) : 'BINANCE:' + sym;
  if(sym === 'XAUUSD' || sym === 'GOLD') tv = 'OANDA:XAUUSD';
  else if(sym === 'XAGUSD' || sym === 'SILVER') tv = 'OANDA:XAGUSD';
  else if(sym === 'WTI') tv = 'NYMEX:CL1!';
  else if(sym === 'BRENT') tv = 'NYMEX:BZ1!';
  el.href = 'https://www.tradingview.com/chart/?symbol=' + encodeURIComponent(tv);
}

// ============ Status / Models dir ============
async function loadStatus(){
  try {
    const r = await fetch(API + '/api/status');
    const d = await r.json();
    const dirEl = $('modelsDir');
    if(dirEl) dirEl.textContent = d.models_dir || '~/.trading_ai_models/';
    return d;
  } catch(e){
    return null;
  }
}

// Legacy per-coin model registry removed in V25.0 (replaced by Universal Top-200 Historical Brain).


// ============ Historical archive ============
async function pollHistoryStatus(){
  try{
    const r=await fetch(API+'/api/history/status'); const d=await readApiJson(r);
    const stateLabels={idle:'آماده',running:'در حال دریافت',completed:'دریافت کامل شد',
      completed_with_errors:'پایان با خطاهای برخی منابع',failed:'دریافت ناموفق',cancelled:'دریافت متوقف شد'};
    $('historyStatus').textContent=d.running?'در حال دریافت…':(stateLabels[d.status]||d.message||'آماده');
    const active = d.symbol ? `${d.symbol} ${d.timeframe||''} · ` : '';
    const error = d.last_error ? ` · آخرین خطا: ${d.last_error}` : '';
    const totalItems=Math.max(0,Number(d.total_items||0));
    const completedItems=Math.max(0,Number(d.completed_items||0));
    const successfulItems=Math.max(0,Number(d.successful_items||0));
    const failedItems=Math.max(0,Number(d.failed_items||0));
    const sourceCounts=Object.entries(d.source_counts||{}).filter(([,count])=>Number(count)>0)
      .map(([source,count])=>`${source}: ${Number(count).toLocaleString('en-US')}`).join('، ');
    const progress=totalItems?` | پیشرفت نماد/تایم‌فریم: ${completedItems.toLocaleString('en-US')}/${totalItems.toLocaleString('en-US')}`:'';
    const outcomes=totalItems?` | موفق: ${successfulItems.toLocaleString('en-US')} | ناموفق: ${failedItems.toLocaleString('en-US')}`:'';
    const sources=` | منابع استفاده‌شده: ${sourceCounts||'هنوز ثبت نشده'}`;
    const brainSync=d.brain_rescan_requested?' | بازآموزی مغز تاریخی پس از دریافت در صف قرار گرفت':(d.brain_rescan_error?` | خطای زمان‌بندی بازآموزی مغز: ${d.brain_rescan_error}`:'');
    $('historyInfo').textContent=`${active}کل آرشیو: ${(d.total_candles||0).toLocaleString('en-US')} کندل | این اجرا: ${(d.downloaded||0).toLocaleString('en-US')} | صفحات: ${(d.total_requests||0)}${progress}${outcomes}${sources}${brainSync} | ${d.db_path||''}${error}`;
    $('historyStart').disabled=!!d.running; $('historyStop').disabled=!d.running;
    const details=[d.last_error,...(Array.isArray(d.recent_errors)?d.recent_errors:[])].filter(Boolean).join('\n');
    $('historyStatus').title=details;
  }catch(e){ $('historyInfo').textContent='وضعیت آرشیو در دسترس نیست: '+e.message; }
}
function stormArchiveSymbols(){
  const st=stormLastData||{};
  const items=[...(st.early||[]),...(st.alerts||[]),...(st.watch||[])];
  return [...new Set(items.map(x=>String(x.base||'').toUpperCase().trim())
    .filter(x=>/^[A-Z0-9]{2,15}$/.test(x)).map(x=>x.endsWith('USDT')?x:x+'USDT'))];
}
async function startHistoryBackfill(){
  const scope=$('historyScope')?.value||'selected';
  const core=['BTCUSDT','ETHUSDT','SOLUSDT','BNBUSDT','XRPUSDT','DOGEUSDT','ADAUSDT','LINKUSDT','AVAXUSDT','TONUSDT',
              'ICPUSDT','TRXUSDT','DOTUSDT','LTCUSDT','NEARUSDT','APTUSDT','ARBUSDT','OPUSDT','INJUSDT','ETCUSDT'];
  let symbols=[];
  if(scope==='storm') symbols=stormArchiveSymbols();
  else if(scope==='core') symbols=core;
  else if(scope==='all_usdt') symbols=['ALL_USDT'];
  else {
    let symbol=String($('symbol').value||'').toUpperCase();
    if(isFuturesSym(symbol)){ $('historyInfo').textContent='نماد اسپات انتخاب کن.'; return; }
    symbols=[symbol];
  }
  if(!symbols.length){ $('historyInfo').textContent='فهرست ارزهای طوفان خالی است.'; return; }
  const timeframes=[...document.querySelectorAll('.history-tf:checked')].map(x=>x.value);
  if(!timeframes.length){ $('historyInfo').textContent='حداقل یک تایم‌فریم انتخاب کن.'; return; }
  const startDate=$('historyStartDate')?.value||'2021-01-01';
  const start=new Date(`${startDate}T00:00:00Z`).toISOString();
  const summary=scope==='all_usdt'?'تمام بازارهای نقدی USDT بایننس':`${symbols.length} نماد`;
  $('historyStart').disabled=true;
  try{
    const r=await fetch(API+'/api/history/backfill',{method:'POST',headers:{'Content-Type':'application/json'},
      body:JSON.stringify({symbols,timeframes,start})});
    const d=await readApiJson(r);
    log(`آرشیو شروع شد: ${summary} · ${timeframes.join('/')}؛ پیشرفت را در پنل آرشیو ببین.`);
  }catch(e){log('خطای آرشیو: '+e.message);}finally{pollHistoryStatus();}
}
async function downloadHistoryArchive(){
  const button=$('historyExport'), info=$('historyExportInfo');
  button.disabled=true; info.textContent='در حال تهیهٔ نسخهٔ پشتیبان از کل آرشیو محلی…';
  try{
    const response=await fetch(API+'/api/history/export');
    if(!response.ok){let d={};try{d=await response.json();}catch(_){}throw new Error(d.error||`خطای دریافت فایل (HTTP ${response.status})`);}
    const blob=await response.blob();
    if(!blob.size) throw new Error('فایل آرشیو خالی دریافت شد.');
    const url=URL.createObjectURL(blob), a=document.createElement('a');
    a.href=url; a.download='TradingSignalAIPro_History_Archive.zip';
    document.body.appendChild(a); a.click(); a.remove(); setTimeout(()=>URL.revokeObjectURL(url),30000);
    const count=response.headers.get('X-Archive-Candles')||'—';
    const markets=response.headers.get('X-Archive-Markets')||'—';
    info.textContent=`فایل ZIP آماده شد · ${blob.size.toLocaleString('en-US')} بایت · ${Number(count).toLocaleString('en-US')} کندل · ${markets} ترکیب نماد/تایم‌فریم. اگر فایل کوچک است، یعنی همین مقدار داده در آرشیو ذخیره شده؛ ابتدا گسترهٔ دریافت را افزایش بده.`;
  }catch(e){info.textContent='دانلود آرشیو انجام نشد: '+e.message;}
  finally{button.disabled=false;}
}
async function stopHistoryBackfill(){
  try{await fetch(API+'/api/history/stop',{method:'POST'});log('درخواست توقف آرشیو ارسال شد.');}
  catch(e){log('توقف آرشیو ناموفق بود: '+e.message);}pollHistoryStatus();
}

// Legacy single-coin, multi-hour, and FinRL training controllers removed in V25.0.
// Universal Top-200 Historical Chart Brain (2015–Present) is managed by historical-brain-ui.js.

// ============ Independent chart data + analysis ============
// A model/data-quality error must not hide valid market candles. Chart-only
// retrieval runs only when the signal pipeline fails, and is explicitly
// labelled as a visual/research view (not a trade-ready signal).
async function loadChartOnly(symbol, timeframe, source, limit){
  const host = $('tvChart');
  const params = new URLSearchParams({
    symbol: String(symbol || 'BTCUSDT'),
    timeframe: String(timeframe || '1h'),
    source: String(source || 'auto'),
    limit: String(limit || 1500),
  });
  try{
    const response = await fetch(`${API}/api/chart?${params.toString()}`);
    const d = await readApiJson(response);
    if(!Array.isArray(d.candles) || !d.candles.length){
      throw new Error('داده کندلی برای رسم نمودار دریافت نشد.');
    }
    lastCandles = d.candles;
    lastEmas = {};
    lastHistory = [];
    lastSignal = null;
    lastProb = 0.5;
    lastAtr = 0;

    const shown = Math.min(lastCandles.length, Number($('chartRange')?.value || 100));
    if($('chartSubtitle')){
      $('chartSubtitle').textContent = `${d.symbol} · ${d.timeframe} · نمایش ${shown} کندل از ${d.candle_count} · نمودار مستقل از مدل`;
    }
    if($('chartFootnote')){
      const status = String(d.data_quality?.status || 'UNKNOWN').toUpperCase();
      const cached = d.source === 'cache';
      $('chartFootnote').textContent = (cached || status !== 'PASS')
        ? `⚠ نمودار برای مشاهده بازار است؛ کیفیت داده ${status} و منبع ${d.source_label || d.source}. این داده به‌تنهایی مجوز صدور سیگنال نیست.`
        : `نمودار مستقل دریافت شد · ${d.source_label || d.source} · بدون وابستگی به مدل آموزش‌دیده`;
    }
    drawChart();
    updateChartSigOverlay();
    log(`📊 نمودار مستقل بارگذاری شد: ${d.symbol} ${d.timeframe} · ${d.candle_count} کندل · منبع ${d.source_label || d.source}`);
    if(d.source_chain?.length){
      log('زنجیره منابع نمودار: ' + d.source_chain.map(x=>`${x.label}: ناموفق`).join(' ← '));
    }
    if(d.hint) log(d.hint);
    return true;
  }catch(error){
    lastCandles = [];
    lastHistory = [];
    lastSignal = null;
    if(host){
      destroyTvChart();
      host.innerHTML = `<div class="note" style="padding:20px">نمودار دریافت نشد: ${esc(error.message)}<br>دکمه «منابع» را برای بررسی اتصال صرافی‌ها بزن.</div>`;
    }
    log('✖ دریافت مستقل نمودار ناموفق بود: ' + error.message);
    return false;
  }
}

// ============ Analyze ============

// Genesis is an independent, read-only 64-lesson sidecar. It never feeds Radar rank or orders.
const genesisAnalysisCache = new Map();
let lastGenesisData = null;
let activeGenesisFilter = 'all';

function renderGenesisLessonCards(data, filter = 'all'){
  const list = $('genesisLessonList');
  if(!list || !data) return;
  const items = Array.isArray(data.lesson_explanations) ? data.lesson_explanations : [];
  const filtered = items.filter(item => {
    if(filter === 'all') return true;
    if(filter.startsWith('stance:')) return String(item.stance || 'UNAVAILABLE').toUpperCase() === filter.slice(7);
    if(filter.startsWith('domain:')) return String(item.domain || '') === filter.slice(7);
    return true;
  });

  list.replaceChildren();
  if(!filtered.length){
    const empty = document.createElement('div');
    empty.className = 'note';
    empty.textContent = 'در این فیلتر درسی یافت نشد.';
    list.appendChild(empty);
    return;
  }

  const frag = document.createDocumentFragment();
  filtered.forEach(item => {
    const stance = String(item.stance || 'UNAVAILABLE').toUpperCase();
    const cls = stance === 'LONG' ? 'is-long' : stance === 'SHORT' ? 'is-short' : stance === 'NEUTRAL' ? 'is-neutral' : 'is-unavail';
    const stanceFa = ({LONG:'صعودی', SHORT:'نزولی', NEUTRAL:'خنثی', UNAVAILABLE:'نیازمند فید'})[stance] || stance;
    const scoreTxt = item.score != null && Number.isFinite(Number(item.score))
      ? `${Number(item.score).toFixed(1)} / 10` : '—';

    const card = document.createElement('article');
    card.className = `genesis-lesson-card ${cls}`;

    const head = document.createElement('div');
    head.className = 'glc-head';
    const num = document.createElement('span');
    num.className = 'glc-num';
    num.textContent = `#${item.lesson_id}`;
    const title = document.createElement('strong');
    title.className = 'glc-title';
    title.textContent = item.title_fa || `درس ${item.lesson_id}`;
    const scoreBadge = document.createElement('span');
    scoreBadge.className = `glc-score ${cls}`;
    scoreBadge.textContent = scoreTxt;
    head.append(num, title, scoreBadge);

    const meta = document.createElement('div');
    meta.className = 'glc-meta';
    meta.innerHTML = `<span>${esc(item.domain_fa || item.domain || '')}</span><span class="glc-stance ${cls}">${esc(stanceFa)}</span>`;

    const desc = document.createElement('p');
    desc.className = 'glc-desc';
    desc.textContent = item.explanation_fa || item.reason || 'توضیحی ثبت نشده است.';

    const metric = document.createElement('div');
    metric.className = 'glc-metric';
    metric.textContent = item.metric_summary || (item.status === 'not_evaluated' ? 'فید تخصصی در دسترس نیست' : '');

    card.append(head, meta, desc);
    if(metric.textContent) card.appendChild(metric);
    frag.appendChild(card);
  });
  list.appendChild(frag);
}

function wireGenesisFiltersOnce(){
  const bar = $('genesisFilterBar');
  if(!bar || bar.dataset.wired === '1') return;
  bar.dataset.wired = '1';
  bar.querySelectorAll('.gf-btn').forEach(btn => {
    btn.addEventListener('click', () => {
      activeGenesisFilter = btn.dataset.gfilter || 'all';
      bar.querySelectorAll('.gf-btn').forEach(b => b.classList.toggle('active', b === btn));
      if(lastGenesisData) renderGenesisLessonCards(lastGenesisData, activeGenesisFilter);
    });
  });
}

function renderGenesisAnalysis(data){
  const put=(id,value)=>{const el=$(id);if(el)el.textContent=value;};
  if(!data || typeof data!=='object')return;
  lastGenesisData = data;
  wireGenesisFiltersOnce();

  const coverage=data.lesson_coverage||{};
  const evalCnt = data.evaluated_lessons ?? (Number(coverage.available||0)+Number(coverage.partial||0));
  const scoreVal = data.genesis_score != null && Number.isFinite(Number(data.genesis_score)) ? Number(data.genesis_score) : null;
  const scoreLabel = scoreVal == null ? '—' : `${scoreVal.toFixed(2)} / 10`;
  const verdictFa = data.verdict_fa || data.verdict || 'خنثی';

  put('genesisAnalysisStatus', `${verdictFa}${data.confidence_pct != null ? ` · اطمینان ${data.confidence_pct}٪` : ''}`);
  put('genesisAnalysisScore', scoreLabel);
  put('genesisAnalysisVerdict', `${verdictFa} (${data.direction || 'NEUTRAL'})`);
  put('genesisAnalysisCoverage', `${evalCnt} / 64 · 🟢${data.bullish_lessons||0} 🔴${data.bearish_lessons||0}`);
  put('genesisAnalysisSource', data.input_sources?.candles?.source_id || 'داده زنده');
  const closed=data.input_sources?.candles?.last_closed_at_ms;
  put('genesisAnalysisClosed', closed ? new Date(Number(closed)).toLocaleString('fa-IR') : 'ناموجود');

  const opinion = data.opinion_fa || data.score_notice_fa || 'ارزیابی انجام شد.';
  put('genesisAnalysisSummary', opinion);
  put('genesisBoardSymbol', `${data.symbol || ''} · ${data.timeframe || ''}`);
  put('genesisBoardScoreNum', scoreLabel);
  put('genesisBoardVerdictBadge', `${verdictFa}${data.confidence_pct != null ? ` (${data.confidence_pct}٪)` : ''}`);
  put('genesisBoardOpinion', opinion);

  const bigPill = $('genesisBoardBigScore');
  if(bigPill){
    bigPill.className = 'genesis-board-score-pill ' + (data.direction === 'LONG' ? 'is-long' : data.direction === 'SHORT' ? 'is-short' : 'is-neutral');
  }

  const domBox = $('genesisDomainChips');
  if(domBox && data.domains){
    domBox.replaceChildren();
    const domList = Array.isArray(data.domains)
      ? data.domains
      : Object.entries(data.domains).map(([id, d]) => ({ id, ...d }));
    domList.forEach(dom => {
      const dKey = dom.id;
      const chip = document.createElement('button');
      chip.type = 'button';
      const s = dom.score;
      const cls = s == null ? 'is-unavail' : dom.stance === 'LONG' ? 'is-long' : dom.stance === 'SHORT' ? 'is-short' : 'is-neutral';
      chip.className = `genesis-domain-chip ${cls}`;
      chip.innerHTML = `<small>${esc(dom.label_fa || dKey)}</small><strong>${s == null ? '—' : Number(s).toFixed(1)}</strong><span>${dom.active_lessons ?? dom.evaluated ?? 0}/8</span>`;
      chip.addEventListener('click', () => {
        activeGenesisFilter = `domain:${dKey}`;
        const bar = $('genesisFilterBar');
        if(bar) bar.querySelectorAll('.gf-btn').forEach(b => b.classList.toggle('active', b.dataset.gfilter === activeGenesisFilter));
        renderGenesisLessonCards(lastGenesisData, activeGenesisFilter);
      });
      domBox.appendChild(chip);
    });
  }

  renderGenesisLessonCards(data, activeGenesisFilter);
}

async function refreshGenesisAnalysis(symbol,timeframe,source){
  const panel=$('genesisAnalysisPanel');if(!panel)return;
  const key=`${symbol}|${timeframe}|${source}`;const now=Date.now();
  const cached=genesisAnalysisCache.get(key);if(cached&&now-cached.at<30000){renderGenesisAnalysis(cached.data);return;}
  $('genesisAnalysisStatus').textContent='در حال اجرای ۶۴ درس…';
  try{
    const q=new URLSearchParams({symbol,timeframe,source});
    const response=await fetch(`${API}/api/genesis/evaluate?${q.toString()}`);
    const data=await readApiJson(response);
    if(!response.ok)throw new Error(data.error||`HTTP ${response.status}`);
    genesisAnalysisCache.set(key,{at:Date.now(),data});
    renderGenesisAnalysis(data);
  }catch(error){
    $('genesisAnalysisStatus').textContent='ارزیابی ناموفق';
    $('genesisAnalysisSummary').textContent=`Genesis اجرا نشد: ${error.message}`;
  }
}

async function runAnalyze(){
  const symbol = $('symbol').value;
  const timeframe = $('tf').value;
  if ($('chartTf')) $('chartTf').value = timeframe;
  const limit = $('limit').value;
  const source = $('source').value;
  const threshold = parseFloat($('threshold').value);
  const strength = $('strength') ? $('strength').value : 'balanced';
  lastThreshold = threshold;

  $('analyze').disabled = true;
  $('analyze').textContent = 'در حال تحلیل...';
  setStatus('● در حال تحلیل', 'busy');

  try {
    log(`تحلیل: ${symbol} ${timeframe} (threshold=${threshold}, قدرت=${strength})`);
    const r = await fetch(API + '/api/analyze', {
      method:'POST',
      headers:{'Content-Type':'application/json'},
      body: JSON.stringify({symbol, timeframe, limit:+limit, source, threshold, strength})
    });
    const raw = await r.text();
    let d;
    try { d = raw ? JSON.parse(raw) : {}; }
    catch(_){ throw new Error(`پاسخ تحلیل JSON معتبر نیست (HTTP ${r.status}). سرور را با run.bat همین نسخه اجرا کن.`); }

    // The Analysis page also has a direct TechnicalBrain source chain. If the
    // trading-data path did not supply a usable brain result (or the trading
    // model is missing), fetch closed Spot candles independently for the panel.
    const currentTechnical = d.technical_brain;
    if(!currentTechnical || currentTechnical.status !== 'valid' || currentTechnical.score === null || currentTechnical.score === undefined){
      try{
        const brainResponse = await fetch(API + '/api/technical-brain/analyze', {
          method:'POST', headers:{'Content-Type':'application/json'},
          body:JSON.stringify({symbol, timeframe, lookback_candles:320})
        });
        const brainPayload = await brainResponse.json();
        if(brainPayload && brainPayload.technical_brain){
          d.technical_brain = brainPayload.technical_brain;
          d.technical_brain_source_fallback = true;
        }
      }catch(brainFallbackError){
        log('⚠ منبع مستقل مغز تکنیکال در دسترس نبود: ' + brainFallbackError.message);
      }
    }

    if(!r.ok){
      renderTechnicalBrain(d.technical_brain);
      const err = d.error || `خطای تحلیل (HTTP ${r.status})`;
      if(d.hint) log(d.hint);
      $('signalCard').className = 'sigcard hold';
      $('sigBadge').className = 'sigbadge hold';
      $('sigBadge').textContent = '⏸ HOLD';
      $('sigReason').textContent = err;
      log('✖ ' + err);
      if(r.status === 404){
        log('راهنما: ابتدا همین نماد و همین تایم‌فریم را در «یادگیری تکی» آموزش بده؛ نمودار مستقل همچنان قابل نمایش است.');
        setStatus('● مدل آموزش‌دیده وجود ندارد', 'err');
      } else if(r.status === 409){
        log('راهنما: مدل ذخیره‌شده با نسخه ویژگی‌های فعلی سازگار نیست؛ همین نماد/تایم‌فریم را دوباره آموزش بده.');
        setStatus('● آموزش مجدد لازم است', 'err');
      } else {
        setStatus('● خطا در دریافت/تحلیل داده', 'err');
      }
      await loadChartOnly(symbol, timeframe, source, limit);
      refreshGenesisAnalysis(symbol,timeframe,source);
      return;
    }
    renderAnalysis(d);
    if(d.genesis){
      genesisAnalysisCache.set(`${symbol}|${timeframe}|${source}`, {at:Date.now(), data:d.genesis});
      renderGenesisAnalysis(d.genesis);
    } else {
      refreshGenesisAnalysis(symbol,timeframe,source);
    }
    setStatus('● تحلیل کامل', 'ok');
    log(`منبع قیمت: ${d.source_label || d.source} | ${d.candle_count} کندل`);
    if(d.technical_brain?.source_provider) log(`🧠 منبع مستقل مغز تکنیکال: ${d.technical_brain.source_provider}`);
    if(d.source_chain && d.source_chain.length){
      const chain = d.source_chain.map(x => `${x.label} ✖`).join(' ← ');
      log(`🔄 زنجیره fallback: ${chain} ← ✓ ${d.source_label || d.source}`);
    }
    if(d.model_pool && d.model_pool.n){
      const mp = d.model_pool;
      log(`🧠 اجماع همه آموزش‌ها: ${mp.n} مدل رای دادند (${mp.same_symbol_votes} هم‌نماد، ${mp.same_tf_votes} هم‌تایم‌فریم) | P=${mp.consensus_prob} | هم‌جهتی ${(mp.agreement*100).toFixed(0)}٪` + (d.blend_weight ? ` | وزن ترکیب در احتمال: ${(d.blend_weight*100).toFixed(0)}٪` : ''));
      (mp.votes||[]).slice(0,8).forEach(v => log(`   • ${v.symbol} ${v.timeframe}: ${v.dir} P=${v.prob} (وزن ${v.weight})`));
    }
    if(d.advisory) log('⚠ تحلیل مشورتی: مدل اختصاصی این نماد/تایم‌فریم آموزش ندیده؛ نتیجه از اجماع بقیه مدل‌های آموزش‌دیده است.');
    log(`سیگنال: ${d.signal.kind} | قدرت: ${(d.signal.power*100).toFixed(0)}%`);
    if(d.rl_review && d.rl_review.direction) log(`نظر عامل DRL ${d.rl_review.algorithm}: ${d.rl_review.direction} | پوزیشن هدف ${(d.rl_review.target_position*100).toFixed(0)}%`);
  } catch(e){
    log('خطا: ' + e.message);
    setStatus('● خطا', 'err');
    // Keep the chart useful even when the model pipeline or its response fails.
    await loadChartOnly(symbol, timeframe, source, limit);
  } finally {
    $('analyze').disabled = false;
    $('analyze').textContent = 'تحلیل';
  }
}

function renderTechnicalBrain(result){
  const panel=$('technicalBrainPanel');
  if(!panel) return;
  const set=(id,value)=>{const el=$(id);if(el)el.textContent=value;};
  if(!result || typeof result!=='object'){
    set('technicalBrainStatus','خروجی موجود نیست');
    set('technicalBrainGrade','—');
    set('technicalBrainDirection','—');
    set('technicalBrainScore','—');
    set('technicalBrainCoverage','—');
    set('technicalBrainAdjustment','—');
    set('technicalBrainSource','—');
    set('technicalBrainThesis','مغز پروفسور تکنیکال برای این تحلیل خروجی قابل استفاده‌ای دریافت نکرد.');
    set('technicalBrainEvidence','—');
    set('technicalBrainWarnings','');
    return;
  }
  const valid=result.status==='valid' && Number.isFinite(Number(result.score));
  const direction=String(result.direction||'UNAVAILABLE').toUpperCase();
  const directionFa=({LONG:'لانگ صعودی',SHORT:'شورت نزولی',NEUTRAL:'خنثی',UNAVAILABLE:'نامشخص'})[direction]||'نامشخص';
  const grade = String(result.setup_grade || '—');
  const gradeEl = $('technicalBrainGrade');
  if (gradeEl) {
    gradeEl.textContent = grade;
    gradeEl.className = 'prof-grade-badge ' + (grade.startsWith('A') ? 'grade-a' : grade.startsWith('B') ? 'grade-b' : 'grade-c');
  }
  set('technicalBrainStatus',valid ? `درجه ${grade}` : (result.status==='error'?'خطای موتور':'شواهد ناکافی'));
  set('technicalBrainDirection', `${directionFa}${grade !== '—' ? ` (${grade})` : ''}`);
  set('technicalBrainScore',valid?`${Number(result.score).toLocaleString('fa-IR',{maximumFractionDigits:2})} / ۱۰`:'—');
  set('technicalBrainCoverage',Number.isFinite(Number(result.coverage))
    ? `${Math.round(Number(result.coverage)*100).toLocaleString('fa-IR')}٪ · ${(result.valid_engines||[]).length}/${result.engine_count||16} موتور`
    :'—');
  set('technicalBrainAdjustment', Number.isFinite(Number(result.agreement_pct))
    ? `${Math.round(Number(result.agreement_pct)).toLocaleString('fa-IR')}٪ هم‌جهت`
    : (result.confirmed ? 'تأییدشده ✓' : 'متعادل'));
  const wyckoff = result.wyckoff_phase_fa || '';
  const srcLabel = result.source_provider || result.source_label || '';
  set('technicalBrainSource', [wyckoff, srcLabel].filter(Boolean).join(' · ') || '—');
  const thesisEl = $('technicalBrainThesis');
  if (thesisEl) {
    const tp = result.trade_plan || null;
    const planLine = tp && tp.tp1 && tp.sl
      ? ` | نقشه معامله: ورود ${fmt(tp.entry)} · SL ${fmt(tp.sl)} · TP1 ${fmt(tp.tp1)} · TP2 ${fmt(tp.tp2)} · TP3 ${fmt(tp.tp3)} (R:R ${tp.rr_tp2 || '—'})`
      : '';
    thesisEl.textContent = (result.professor_thesis_fa || 'تز تحلیلی آماده است.') + planLine;
  }
  const evidence=$('technicalBrainEvidence');
  if(evidence){
    evidence.replaceChildren();
    const rows=Array.isArray(result.evidence)?result.evidence:[];
    const engines=Array.isArray(result.valid_engines)?result.valid_engines:[];
    const addChip=(label,cls='')=>{
      const el=document.createElement('span');
      el.className=`technical-brain-chip ${cls}`.trim();
      el.textContent=label;
      evidence.appendChild(el);
    };
    if(rows.length){
      rows.slice(0,16).forEach(item=>{
        const side=String(item.direction||'').toUpperCase();
        addChip(`${item.code||item.engine||'شاهد'}: ${item.description||'شاهد تکنیکال'}`,
          side==='LONG'?'long':side==='SHORT'?'short':'');
      });
    }else if(engines.length){
      engines.forEach(name=>addChip(name));
    }else{
      addChip(result.reason||result.abstain_reason||'شواهد معتبر کافی نیست');
    }
  }
  const warnings=[];
  (Array.isArray(result.warnings)?result.warnings:[]).forEach(x=>warnings.push(String(x)));
  (Array.isArray(result.source_warnings)?result.source_warnings:[]).slice(0,3).forEach(x=>warnings.push(String(x)));
  (Array.isArray(result.source_errors)?result.source_errors:[]).slice(0,3).forEach(x=>warnings.push(String(x)));
  (Array.isArray(result.source_attempts)?result.source_attempts:[]).filter(x=>x.status!=='PASS').slice(0,4).forEach(x=>warnings.push(`${x.provider}: ${(x.errors||[]).join(', ') || x.status}`));
  Object.entries(result.abstentions||{}).forEach(([k,v])=>warnings.push(`${k}: ${v}`));
  Object.entries(result.errors||{}).forEach(([k,v])=>warnings.push(`${k}: ${v}`));
  if(result.reason) warnings.push(String(result.reason));
  set('technicalBrainWarnings',warnings.slice(0,8).join(' · '));
}

function renderUnifiedConsensus(uc){
  const panel = $('unifiedConsensusPanel');
  if(!panel || !uc) return;
  const setTxt = (id, val) => { const el = $(id); if(el) el.textContent = val; };
  const dirFa = uc.direction === 'LONG' ? 'صعودی' : uc.direction === 'SHORT' ? 'نزولی' : 'خنثی';
  setTxt('ucScoreNum', `${Number(uc.unified_score || 0).toFixed(1)}٪ (${dirFa})`);
  setTxt('ucVerdict', uc.verdict_fa || '—');

  const apBadge = $('ucApBadge');
  if(apBadge){
    if(uc.autopilot_qualified){
      apBadge.textContent = uc.tri_brain_agreed ? '✅ تأیید سه‌گانه · آماده اتوپایلوت' : '✅ تأیید دوگانه · آماده اتوپایلوت';
      apBadge.className = 'uc-ap-tag is-qualified';
    } else if(uc.conflict || uc.historical_conflict){
      apBadge.textContent = '⚠️ تضاد بین مغزها';
      apBadge.className = 'uc-ap-tag is-warn';
    } else {
      apBadge.textContent = 'در انتظار هم‌گرایی';
      apBadge.className = 'uc-ap-tag';
    }
  }

  const c = uc.components || {};
  const setBar = (barId, valId, pct, score10, contrib) => {
    const bar = $(barId);
    if(bar) bar.style.width = `${Math.max(4, Math.min(100, Number(pct || 0)))}%`;
    const s10 = score10 != null ? `${Number(score10).toFixed(1)}/10` : '—';
    const ct = contrib != null ? ` · سهم ${Number(contrib).toFixed(1)}٪` : '';
    setTxt(valId, `${s10}${ct}`);
  };
  setBar('ucTechBar', 'ucTechVal', c.technical_pct, c.technical_score_10, c.technical_contrib);
  setBar('ucGenBar', 'ucGenVal', c.genesis_pct, c.genesis_score_10, c.genesis_contrib);
  setBar('ucHistBar', 'ucHistVal', c.historical_pct, c.historical_score_10, c.historical_contrib);

  const mods = Array.isArray(uc.modifiers_fa) ? uc.modifiers_fa : [];
  setTxt('ucModifiers', mods.length ? `تعدیل‌کننده‌ها: ${mods.join(' · ')}` : 'وزن استاندارد: تکنیکال ۳۵٪ + جنسیس ۶۴ ۳۵٪ + حافظه تاریخی ۲۰۰ ارز ۳۰٪');
}

function renderHistoricalBrain(hb){
  const panel = $('historicalAnalysisPanel');
  if(!panel) return;
  const setTxt = (id, val) => { const el = $(id); if(el) el.textContent = val; };
  if(!hb || hb.available === false){
    setTxt('histBrainStatus', 'داده ناکافی');
    setTxt('histBrainScore', '—');
    setTxt('histBrainDir', '—');
    setTxt('histBrainRegime', '—');
    setTxt('histBrainHitRate', '—');
    setTxt('histBrainConf', '—');
    setTxt('histBrainOpinion', hb?.opinion_fa || hb?.summary_fa || 'داده کافی برای مقایسه تاریخی موجود نیست.');
    return;
  }
  const dirFa = hb.direction === 'LONG' ? '🟢 صعودی (LONG)' : hb.direction === 'SHORT' ? '🔴 نزولی (SHORT)' : '⚪ خنثی';
  const info = hb.model_info || {};
  setTxt('histBrainStatus', info.trained ? `فعال (${info.symbols_trained || 200} ارز · ${info.earliest_year || 2015}–${info.latest_year || 2026})` : 'پایه');
  setTxt('histBrainScore', `${Number(hb.score || 5).toFixed(2)} / 10`);
  setTxt('histBrainDir', dirFa);
  if(hb.regime_match){
    setTxt('histBrainRegime', `${hb.regime_match.regime_label_fa} (${Number(hb.regime_match.samples || 0).toLocaleString('en-US')} نمونه)`);
    setTxt('histBrainHitRate', `صعود ${hb.regime_match.historical_long_hit_pct}٪ · نزول ${hb.regime_match.historical_short_hit_pct}٪`);
  } else {
    setTxt('histBrainRegime', 'مدل ۱۲ ویژگی نرمال‌شده ATR');
    setTxt('histBrainHitRate', `صعود ${(Number(hb.long_prob || 0.5)*100).toFixed(1)}٪ · نزول ${(Number(hb.short_prob || 0.5)*100).toFixed(1)}٪`);
  }
  setTxt('histBrainConf', hb.confidence_pct != null ? `${Number(hb.confidence_pct).toFixed(0)}٪` : '—');
  setTxt('histBrainOpinion', hb.opinion_fa || hb.summary_fa || '—');
}

function renderAnalysis(d){
  lastTechnicalBrain = d.technical_brain || null;
  renderUnifiedConsensus(d.unified_consensus || null);
  renderTechnicalBrain(d.technical_brain);
  if(d.genesis) renderGenesisAnalysis(d.genesis);
  renderHistoricalBrain(d.historical_brain || null);
  lastCandles = d.candles || [];
  lastEmas = d.emas || {};
  lastHistory = d.backtest || [];
  lastProb = d.signal.prob;
  lastSignal = d.signal;
  lastAtr = Number(d.atr || d.signal.atr || 0);
  const sig = d.signal;
  const setText = (id, v) => { const el = $(id); if(el) el.textContent = v; };

  // Price metrics
  const chg = d.change_pct;
  setText('price', fmt(d.price));
  const chgEl = $('change');
  if(chgEl){
    chgEl.textContent = (chg>=0?'+':'') + chg.toFixed(2) + '%';
    chgEl.className = chg >= 0 ? 'up' : 'down';
  }
  setText('rsi', (d.rsi||0).toFixed(1));
  setText('atr', fmt(d.atr));

  // Model metrics (Top-200 Historical Brain OOS stats)
  const m = d.model_meta || {};
  setText('accuracy', m.val_acc ? (m.val_acc*100).toFixed(1)+'%' : '—');
  setText('wfAcc', m.walk_forward_acc ? (m.walk_forward_acc*100).toFixed(1)+'%' : '—');
  setText('trainN', m.train_samples ? m.train_samples.toLocaleString('en-US') : '—');
  setText('testN', m.test_samples ? m.test_samples.toLocaleString('en-US') : '—');
  setText('trainAcc', m.train_acc ? (m.train_acc*100).toFixed(1)+'%' : '—');
  setText('testAcc', m.val_acc ? (m.val_acc*100).toFixed(1)+'%' : '—');
  setText('balanced', m.balanced_acc ? (m.balanced_acc*100).toFixed(1)+'%' : '—');
  setText('hiAcc', m.high_conf_acc ? (m.high_conf_acc*100).toFixed(1)+'%' : '—');
  setText('hiCov', m.high_conf_cov ? (m.high_conf_cov*100).toFixed(1)+'%' : '—');
  setText('vhAcc', m.very_high_conf_acc ? (m.very_high_conf_acc*100).toFixed(1)+'%' : '—');
  setText('vhCov', m.very_high_conf_cov ? (m.very_high_conf_cov*100).toFixed(1)+'%' : '—');
  setText('uhAcc', m.ultra_high_conf_acc ? (m.ultra_high_conf_acc*100).toFixed(1)+'%' : '—');
  setText('uhCov', m.ultra_high_conf_cov ? (m.ultra_high_conf_cov*100).toFixed(1)+'%' : '—');
  setText('mxAcc', m.max_conf_acc ? (m.max_conf_acc*100).toFixed(1)+'%' : '—');
  setText('mxCov', m.max_conf_cov ? (m.max_conf_cov*100).toFixed(1)+'%' : '—');
  setText('nFeat', m.feature_count || '12');
  setText('nTrials', m.iterations || '—');
  setText('trainTime', m.training_time_sec ? m.training_time_sec.toFixed(1)+'s' : 'آنی');
  setText('trainRound', m.training_round ? `نسخه ${m.training_round}` : 'جهانی ۲۰۰ ارز');
  setText('warmStart', '✓ ۲۰۰ ارز (۲۰۱۵–الان)');
  setText('wfAcc2', m.walk_forward_acc ? (m.walk_forward_acc*100).toFixed(1)+'%' : '—');
  setText('metaModel', 'Tri-Brain 35/35/30');
  setText('calibrated', m.calibrated ? 'L2 + رژیم تاریخی' : 'غیرفعال');
  setText('nSeeds', m.n_seeds ? `${m.n_seeds}` : '200 ارز');
  const agreeEl = $('agreeAcc');
  if (agreeEl) {
    agreeEl.textContent = m.agree_acc ? (m.agree_acc*100).toFixed(1)+'%' : '—';
    const agreeCovEl = $('agreeCov');
    if (agreeCovEl) agreeCovEl.textContent = m.agree_cov ? (m.agree_cov*100).toFixed(1)+'%' : '—';
  }

  // Storage badge + hero banner
  const simTest = m.sim_test || {};
  const simEv = Number(simTest.expectancy_lcb95_pct);
  const simMean = Number(simTest.net_expectancy_pct);
  const simWinEl = $('simWin');
  if (simWinEl) {
    if (Number(simTest.n_trades) > 0 && Number.isFinite(simMean)) {
      simWinEl.textContent = `${simMean >= 0 ? '+' : ''}${simMean.toFixed(3)}%`;
      simWinEl.className = simMean > 0 && Number.isFinite(simEv) && simEv > 0 ? 'up'
        : simMean > 0 ? 'neutral' : 'down';
      setText('simN', `${simTest.n_trades} معامله · کران پایین ۹۵٪ ${Number.isFinite(simEv) ? `${simEv >= 0 ? '+' : ''}${simEv.toFixed(3)}%` : 'نامشخص'} · نرخ برد ${Number.isFinite(Number(simTest.win_rate)) ? (Number(simTest.win_rate)*100).toFixed(1)+'%' : '—'}`);
    } else {
      simWinEl.textContent = '—';
      setText('simN', 'بر پایه حافظه تاریخی ۲۰۰ ارز (۲۰۱۵ تا الان)');
    }
  }
  setText('bestThr', m.best_threshold ? m.best_threshold.toFixed(2) : '0.60');
  const oof = m.sim_oof || {};
  const oofEl = $('oofWin');
  const oofMean = Number(oof.net_expectancy_pct);
  const oofLcb = Number(oof.expectancy_lcb95_pct);
  if (oofEl) {
    if (Number(oof.n_trades) > 0 && Number.isFinite(oofMean)) {
      oofEl.textContent = `${oofMean >= 0 ? '+' : ''}${oofMean.toFixed(3)}%`;
      oofEl.className = oofMean > 0 && Number.isFinite(oofLcb) && oofLcb > 0 ? 'up'
        : oofMean > 0 ? 'neutral' : 'down';
      setText('oofN', `${oof.n_trades} معامله · کران پایین ۹۵٪ ${Number.isFinite(oofLcb) ? `${oofLcb >= 0 ? '+' : ''}${oofLcb.toFixed(3)}%` : 'نامشخص'}`);
    } else {
      oofEl.textContent = '—';
      setText('oofN', 'ارزیابی Walk-Forward 72/28');
    }
  }
  const bs = d.backtest_stats || {};
  const btWinEl = $('btWin');
  if (btWinEl) {
    if (bs.win_rate != null) {
      btWinEl.textContent = (bs.win_rate*100).toFixed(0) + '%';
      btWinEl.className = bs.win_rate >= 0.58 ? 'up' : bs.win_rate >= 0.5 ? 'neutral' : 'down';
      let detail = `${bs.wins || 0} برد / ${bs.losses || 0} باخت`;
      if (bs.ambiguous) detail += ` / ${bs.ambiguous} مبهم`;
      detail += bs.out_of_sample_only ? ' · فقط خارج از نمونه' : '';
      setText('btDetail', detail);
    } else {
      btWinEl.textContent = '—';
      setText('btDetail', bs.out_of_sample_only ? 'سیگنال خارج از نمونه‌ی کافی نبود' : 'سیگنال کافی نبود');
    }
  }
  const stEl = $('storage');
  if (stEl) {
    const hbInfo = d.historical_brain?.model_info || {};
    stEl.innerHTML = `<span class="badge ok">📚 مدل جهانی ${Number(hbInfo.symbols_trained || 200)} ارز برتر (${hbInfo.earliest_year || 2015}–${hbInfo.latest_year || 2026}) فعال · ۳۵٪ تکنیکال + ۳۵٪ جنسیس + ۳۰٪ تاریخچه</span>`;
  }

  // Signal card and central decision brain
  renderSignal(sig);
  renderBrain(d.brain || null);
  renderMultiTimeframeStructure((d.market_context || {}).multi_timeframe_structure || null);

  // Indicators
  renderIndicators(d.indicators || {});

  // V19: scenario row + narrative report
  renderScenario(sig.scenario || null);
  renderAnalystReport(d.analyst_report || null);

  // History table
  renderHistory(d.backtest || []);

  // Draw chart
  const chartSubtitle = $('chartSubtitle');
  if (chartSubtitle) chartSubtitle.textContent = `${d.symbol} · ${d.timeframe} · ${Math.min(lastCandles.length, Number($('chartRange')?.value || 100))} کندل از ${d.candle_count} کندل دریافتی`;
  drawChart();
}

function renderMultiTimeframeStructure(structure){
  const el = $('multiTimeframeStructureSummary');
  if (!el) return;
  if (!structure || typeof structure !== 'object'){
    el.textContent = 'ساختار چندتایم‌فریمی: داده‌ای دریافت نشد.';
    return;
  }
  const names = {'1d':'روزانه','4h':'۴ساعته','1h':'۱ساعته','30m':'۳۰دقیقه','15m':'۱۵دقیقه','5m':'۵دقیقه'};
  const directions = {'BULLISH':'صعودی','BEARISH':'نزولی','NEUTRAL':'خنثی','UNKNOWN':'نامشخص'};
  const frames = structure.timeframes || {};
  const details = Object.entries(frames).filter(([,v])=>v && v.available)
    .map(([tf,v])=>`${names[tf]||tf}: ${directions[v.trend]||'نامشخص'}${v.state==='BOS'?' · شکست ساختار':v.state==='CHOCH'?' · تغییر ساختار':''}`);
  const coverage = `${Number(structure.available_core_timeframes||0)}/${Number(structure.required_core_timeframes||5)} تایم‌فریم اصلی`;
  const agreement = structure.agreement_pct == null ? 'توافق جهت‌دار: —' : `توافق جهت‌دار: ${Number(structure.agreement_pct).toLocaleString('fa-IR')}٪`;
  const note = structure.summary_fa || 'وضعیت ساختار نامشخص';
  el.textContent = `ساختار چندتایم‌فریمی: ${note} · پوشش ${coverage} · ${agreement}${details.length ? ' · ' + details.join(' | ') : ''} · صرفاً پژوهشی؛ بدون اثر بر سیگنال و ریسک.`;
}

function renderBrain(brain){
  const panel = $('brainPanel');
  if (!panel) return;
  const decision = $('brainDecision');
  const summary = $('brainSummary');
  const rows = $('brainComponents');
  const vetoes = $('brainVetoes');
  const calibration = $('brainCalibration');
  if (!brain) {
    decision.textContent = 'اطلاعات موجود نیست';
    summary.textContent = 'پاسخ مغز مرکزی از سرور دریافت نشد.';
    rows.innerHTML = '';
    vetoes.textContent = '';
    return;
  }
  const labels = {
    technical:'🎓 پروفسور تکنیکال ۱۶ (۳۵٪)',
    genesis:'🧬 جنسیس ۶۴ درس (۳۵٪)',
    historical_top200:'📚 حافظه تاریخی ۲۰۰ ارز · ۲۰۱۵ تا الان (۳۰٪)',
    ml:'مدل یادگیری ماشین', regime:'رژیم بازار',
    multi_timeframe:'تأیید چندتایم‌فریم', patterns:'الگوهای کندلی',
    derivatives:'مشتقات و جریان سفارش', horizon:'چشم‌انداز آماری',
    sentiment:'ترس و طمع', divergence:'واگرایی RSI/MACD',
    ichimoku:'ایچیموکو', volume:'جریان پول و حجم',
  };
  const comps = brain.components || {};
  const totalSources = Object.keys(comps).length || 14;
  const dec = brain.final_signal || 'HOLD';
  const bias = brain.decision || 'HOLD';
  decision.textContent = dec === 'BUY' ? 'سیگنال نهایی: BUY' : dec === 'SELL' ? 'سیگنال نهایی: SELL' : 'سیگنال نهایی: HOLD';
  decision.className = 'brain-badge ' + dec.toLowerCase();
  const pct = (Number(brain.score || 0) * 100).toFixed(1);
  const biasFa = bias === 'BUY' ? 'صعودی' : bias === 'SELL' ? 'نزولی' : 'خنثی';
  const shaping = brain.confluence && Number(brain.confluence.shaping_factor) !== 1
    ? ` · ضریب شکل‌دهی اجماع ${Number(brain.confluence.shaping_factor).toFixed(2)}×` : '';
  const formInfo = brain.recent_form && brain.recent_form.available
    ? ` · ضریب فرم اخیر ${Number(brain.recent_form.factor).toFixed(2)}×` : '';
  summary.textContent = `تمایل اجماع: ${biasFa} (${pct}٪) · پوشش منابع ${(Number(brain.coverage || 0)*100).toFixed(0)}٪ · ${brain.available_sources || 0} منبع فعال از ${totalSources} · ${brain.directional_sources || 0} منبع جهت‌دار${shaping}${formInfo}`;
  rows.innerHTML = Object.entries(comps).map(([key, item]) => {
    const available = !!item.available;
    const score = Number(item.score || 0);
    const width = Math.min(100, Math.abs(score)*100);
    const side = score > 0.08 ? 'bull' : score < -0.08 ? 'bear' : 'neutral';
    const direction = !available ? 'داده ناموجود' : side === 'bull' ? 'صعودی' : side === 'bear' ? 'نزولی' : 'خنثی';
    const rel = item.reliability_multiplier != null ? `ضریب وزن ${Number(item.reliability_multiplier).toFixed(2)}` : '';
    const stats = brain.reliability?.components?.[key];
    const samples = stats ? ` · ${stats.mature_samples} نمونه مستقل · دقت جهت ${Number(stats.directional_hit_rate*100).toFixed(0)}٪${stats.adaptive ? ' · تطبیقی' : ''}` : '';
    return `<div class="brain-row ${available ? side : 'missing'}">
      <div class="brain-row-top"><span>${labels[key] || key}</span><strong>${direction}</strong></div>
      <div class="brain-track"><i class="${side}" style="width:${width}%"></i></div>
      <small>امتیاز ${available ? (score*100).toFixed(0)+'٪' : '—'} · وزن مؤثر ${(Number(item.effective_weight || 0)*100).toFixed(1)}٪ ${rel}${samples}</small>
    </div>`;
  }).join('');
  const reasons = Array.isArray(brain.vetoes) ? brain.vetoes : [];
  vetoes.innerHTML = reasons.length
    ? `<strong>دلایل جلوگیری از ورود:</strong><ul>${reasons.map(x => `<li>${esc(x)}</li>`).join('')}</ul>`
    : (brain.final_signal === 'BUY' || brain.final_signal === 'SELL'
        ? '<span class="good">اجماع چندمنبعی از سیگنال پایه پشتیبانی کرده است.</span>'
        : '<span class="note">سیگنال پایه شرایط ورود را نداشته؛ مغز مرکزی آن را به معامله تبدیل نمی‌کند.</span>');
  const mode = brain.reliability?.mode === 'adaptive_oos' ? 'کالیبراسیون خارج‌ازنمونه فعال است' : 'وزن‌های اولیه محافظه‌کارانه؛ هنوز نمونه بالغ کافی برای تطبیق همه منابع جمع نشده است';
  const form = brain.recent_form;
  const formTxt = form && form.available
    ? ` · فرم اخیر مغز: دقت جهت ${Math.round(Number(form.hit_rate || 0) * 100)}٪ در ${form.matured} مورد بالغ${Number(form.factor) < 1 ? ` · احتیاط ${Number(form.factor).toFixed(2)}×` : ''}`
    : '';
  calibration.textContent = `${mode} · افق ارزیابی منابع: ${brain.feedback?.horizon_bars || 12} کندل${formTxt}`;
}

// ---------- V19: scenario row + narrative report ----------
const SETUP_FA = {
  trend_continuation: 'ادامه روند', momentum_breakout: 'شکست مومنتوم',
  mean_reversion: 'بازگشت به میانگین', reversal_watch: 'مراقب بازگشت',
  range: 'بازار رنج', high_vol_caution: 'احتیاط در نوسان بالا'
};

function renderScenario(sc){
  const el = $('sigScenario');
  if (!el) return;
  if (!sc || sc.entry == null){
    el.innerHTML = '';
    el.style.display = 'none';
    return;
  }
  el.style.display = 'block';
  const evNet = Number(sc.ev_net_pct || 0);
  const evCls = evNet > 0 ? 'up' : evNet < 0 ? 'down' : 'neutral';
  const setupFa = SETUP_FA[sc.setup] || sc.setup || '—';
  const prov = sc.provisional ? ' · سناریوی مرجع' : '';
  el.innerHTML = `
    <div class="scenario-row">
      <span class="chip">ستاپ: <strong>${setupFa}</strong>${prov}</span>
      <span class="chip">پاداش/ریسک: <strong>${Number(sc.reward_risk).toFixed(2)}</strong></span>
      <span class="chip">EV خالص: <strong class="${evCls}">${evNet>=0?'+':''}${evNet.toFixed(2)}٪</strong></span>
      <span class="chip">ابطال: <strong>${fmt(sc.invalidation)}</strong></span>
    </div>
    <div class="note">ارزش موردانتظار از احتمال کالیبره‌شده‌ی مدل و هندسه‌ی TP/SL آموزش محاسبه می‌شود؛ هزینه رفت‌وبرگشت ${(Number(sc.cost_pct)||0).toFixed(2)}٪ کسر شده است.</div>`;
}

// ---------------- V19.3: storm scout banner (V20: early hunt + compact rows) ----------------
let stormDismissedAt = 0;
let stormLastSeenTs = 0;
let stormLastData = null;

function fmtUsd(n){
  n = Number(n) || 0;
  return n >= 1e9 ? (n/1e9).toFixed(2)+'B' : n >= 1e6 ? (n/1e6).toFixed(1)+'M' : n >= 1e3 ? (n/1e3).toFixed(0)+'K' : String(Math.round(n));
}

const STORM_PHASE_FA = {early:'اول حرکت', running:'در حرکت', late:'دیر', exhausted:'دیرشده'};

function stormRow(it, kind){
  const up = it.direction !== 'down';
  const phase = STORM_PHASE_FA[it.phase] || it.phase || '—';
  const phCls = it.phase === 'early' ? 'early' : it.phase === 'exhausted' || it.phase === 'late' ? 'late' : 'run';
  const c1 = (it.change_1h != null) ? `${Number(it.change_1h) >= 0 ? '+' : ''}${Number(it.change_1h).toFixed(1)}٪/۱س` : '';
  const unv = it.verified === false ? '<span class="storm-unverified" title="کندل‌ها تأیید نشد">؟</span>' : '';
  const reasons = (it.reasons || []).slice(0, 4).join(' · ');
  const evidenceQuality = it.evidence_quality || null;
  const evidenceChannels = evidenceQuality?.channels || {};
  const evidenceChannelLabels = {market_quotes:'قیمت بین منابع',closed_candles:'کندل بسته‌شده',multi_timeframe:'تایم‌فریم‌ها',volume_flow:'جریان حجم',microstructure:'ریزساختار',funding:'Funding',open_interest:'Open Interest',liquidations:'لیکوییدیشن',on_chain:'آن‌چین',token_risk:'ریسک توکن'};
  const evidenceStatusLabels = {corroborated:'چندمنبعی',single_source:'تک‌منبع',conflict:'تعارض',missing:'ناموجود',fresh:'تازه',stale:'کهنه',timestamp_missing:'بدون زمان معتبر',future_timestamp:'زمان آینده/ساعت نامعتبر',verified_timestamp_missing:'زمان کندل نامشخص',unverified_or_missing:'تأییدنشده/ناموجود',aligned:'هم‌جهت',strong_countertrend_watch:'خلاف‌روند؛ فقط واچ',incomplete:'ناقص',not_checked_or_missing:'بررسی‌نشده',exchange_taker:'تیکر واقعی صرافی',candle_proxy:'پروکسی کندلی',insufficient:'شواهد ناکافی',not_checked_by_scan_budget:'در این اسکن بررسی نشده',not_collected_by_primary_scout:'در اسکن اصلی جمع‌آوری نمی‌شود',observed:'مشاهده شده',observed_ungraded:'دریافت شده؛ ارزیابی‌نشده',request_error:'خطای دریافت',not_applicable:'کاربرد ندارد'};
  const evidenceTooltip = evidenceQuality ? Object.entries(evidenceChannels).map(([key, channel]) => `${evidenceChannelLabels[key] || key}: ${evidenceStatusLabels[channel.status] || channel.status || 'نامشخص'}`).join(' | ') : '';
  const evidenceCoverage = evidenceQuality?.core_coverage;
  const evidenceChip = evidenceCoverage ? `<small class="storm-evidence-chip" title="${esc(evidenceTooltip)}">پوشش ${Number(evidenceCoverage.observed||0)}/${Number(evidenceCoverage.total||0)} · تازه ${Number(evidenceCoverage.fresh||0)}</small>` : '';
  const shownScore = kind === 'pre-pump-building' ? Math.round(Number(it.features?.pre_pump_lead_score) || 0)
    : kind === 'pre-pump' ? Math.round(Number(it.pre_pump_score) || 0)
    : kind === 'pre-dump' ? Math.round(Number(it.pre_dump_score) || 0)
    : kind === 'active-dump' ? Math.round(Number(it.active_dump_score) || 0)
    : Math.round(Number(it.score) || 0);
  // Only show directional confirmation when the corresponding engine explicitly supplies it.
  // Historical analog percentages are not a live technical vote and must not become green/red ticks.
  const genesis = it.genesis_validation || it.genesis_result || {};
  const technical = it.technical_brain || it.technical_brain_result || {};
  const engineBadge = (label, result) => {
    const direction = String(result.direction || result.bias || '').toLowerCase();
    const scoreValue = Number(result.score ?? result.genesis_score ?? result.technical_score);
    const hasScore = Number.isFinite(scoreValue);
    const confirmed = result.confirmed === true || result.approved === true || result.verdict === 'APPROVE';
    const isLong = ['long','up','bullish','rise'].includes(direction);
    const isShort = ['short','down','bearish','fall'].includes(direction);
    const cls = confirmed && isLong ? 'long' : confirmed && isShort ? 'short' : 'pending';
    const mark = cls === 'long' ? '✓' : cls === 'short' ? '✓' : '—';
    const title = cls === 'long' ? `${label}: تأیید لانگ` : cls === 'short' ? `${label}: تأیید شورت` : `${label}: هنوز تأیید معتبر ثبت نشده`;
    return `<span class="storm-engine-chip ${cls}" title="${title}"><b>${label}</b><i aria-hidden="true">${mark}</i><small>${hasScore ? `${Math.round(scoreValue * (scoreValue <= 10 ? 10 : 1))}/100` : '—'}</small></span>`;
  };
  const engineBadges = `<span class="storm-engine-status">${engineBadge('GENESIS',genesis)}${engineBadge('تکنیکال',technical)}</span>`;
  return `<div class="storm-row storm-${kind} ${it.fresh ? 'storm-fresh' : ''}">
    <span class="storm-sym" data-exchange-base="${esc(it.base)}" tabindex="0" aria-label="${esc(it.base)}؛ برای مشاهده صرافی‌های پشتیبان مکث کن">${it.learning?.star ? '⭐ ' : ''}${up ? '🟢' : '🔴'} ${esc(it.base)}${unv}<span class="storm-exchange-tooltip" hidden></span></span>
    <span class="storm-num ${up ? 'up' : 'down'}">${up ? '+' : ''}${Number(it.change_24h).toFixed(1)}٪${c1 ? ` <small>${esc(c1)}</small>` : ''}</span>
    <span class="storm-score"><i class="ph ${phCls}">${kind === 'pre-pump-building' ? 'تجمع اولیه' : kind === 'pre-pump' ? 'پیش‌پامپ' : kind === 'pre-dump' ? 'پیش‌دامپ' : kind === 'active-dump' ? 'دامپ فعال' : esc(phase)}</i> ${shownScore} ${evidenceChip}</span>
    <span class="storm-reasons" title="${esc(reasons)}">${esc(reasons)}</span>
    ${engineBadges}
    <span class="trend-actions">
      <button type="button" class="trend-btn" data-act="analyze" data-sym="${esc(it.symbol)}">تحلیل سه‌گانه</button>
    </span>
  </div>`;
}

const stormExchangeClientCache = new Map();
let stormExchangePortalEl = null;
let stormExchangeHideTimer = null;

function getStormExchangePortal(){
  if(!stormExchangePortalEl){
    stormExchangePortalEl = document.createElement('div');
    stormExchangePortalEl.id = 'stormExchangePortal';
    stormExchangePortalEl.className = 'storm-exchange-portal';
    stormExchangePortalEl.hidden = true;
    stormExchangePortalEl.addEventListener('mouseenter', () => {
      if (stormExchangeHideTimer) { clearTimeout(stormExchangeHideTimer); stormExchangeHideTimer = null; }
    });
    stormExchangePortalEl.addEventListener('mouseleave', () => {
      stormExchangeHideTimer = setTimeout(() => { if (stormExchangePortalEl) stormExchangePortalEl.hidden = true; }, 160);
    });
    document.body.appendChild(stormExchangePortalEl);
  }
  return stormExchangePortalEl;
}

function stormExchangeGroupHtml(title, items){
  return `<div class="storm-tip-group"><strong>${title}</strong>${items.map(x=>{
    const status=x.status==='listed'?'listed':x.status==='unknown'?'unknown':'missing';
    const icon=x.status==='listed'?'✓':x.status==='unknown'?'؟':'—';
    const detail=x.status==='listed'?(x.markets||[]).map(m=>`${esc(m.symbol)} (${esc(m.quote_label)})`).join('، ')
      :x.status==='unknown'?'بررسی ناموفق / منبع در دسترس نیست':'در فهرست بازارهای فعال پیدا نشد';
    return `<div class="storm-tip-item"><span class="${status}">${icon} ${esc(x.name)}</span><span class="storm-tip-detail">${detail}</span><a href="${esc(safeExternalHref(x.site))}" target="_blank" rel="noopener noreferrer">سایت</a></div>`;
  }).join('')}</div>`;
}
async function showStormExchangeHint(node){
  if (stormExchangeHideTimer) { clearTimeout(stormExchangeHideTimer); stormExchangeHideTimer = null; }
  const tip = getStormExchangePortal();
  tip.hidden = false;
  const rect = node.getBoundingClientRect();
  const estWidth = Math.min(370, window.innerWidth - 24);
  const top = Math.min(window.innerHeight - 260, Math.max(12, rect.bottom + 8));
  const left = Math.max(12, Math.min(window.innerWidth - estWidth - 12, rect.right - estWidth));
  tip.style.top = `${top}px`;
  tip.style.left = `${left}px`;
  tip.style.width = `${estWidth}px`;
  const base = node.dataset.exchangeBase;
  tip.innerHTML = `<div class="storm-tip-title">بازارهای ${esc(base)} · در حال بررسی…</div>`;
  try{
    let item = stormExchangeClientCache.get(base);
    if(!item || item.expires < Date.now()){
      const data = await readApiJson(await fetch(`${API}/api/scout/exchanges?base=${encodeURIComponent(base)}`));
      item = { data, expires: Date.now() + 300000 };
      stormExchangeClientCache.set(base, item);
    }
    const data = item.data, groups = data.groups || {};
    tip.innerHTML = `<div class="storm-tip-title">صرافی‌های دارای بازار ${esc(base)}</div>` +
      stormExchangeGroupHtml('صرافی‌های ایرانی', groups.iranian || []) +
      stormExchangeGroupHtml('صرافی‌های بین‌المللی', groups.international || []) +
      `<div class="storm-tip-foot">بررسی: ${new Date((data.checked_at || 0) * 1000).toLocaleTimeString('fa-IR')} · صرفاً فهرست بازارهای فعال (بدون تضمین واریز/برداشت).</div>`;
  }catch(e){
    tip.innerHTML = `<div class="storm-tip-title">بررسی ${esc(base)} انجام نشد</div><div class="storm-tip-foot">${esc(e.message)}</div>`;
  }
}
function hideStormExchangeHint(){
  if (stormExchangeHideTimer) clearTimeout(stormExchangeHideTimer);
  stormExchangeHideTimer = setTimeout(() => {
    if (stormExchangePortalEl) stormExchangePortalEl.hidden = true;
  }, 180);
}
function bindStormExchangeHints(){
  document.querySelectorAll('.storm-sym[data-exchange-base]').forEach(node=>{
    if(node.dataset.exchangeBound==='1')return;
    node.dataset.exchangeBound='1';
    const show = () => showStormExchangeHint(node);
    const hide = () => hideStormExchangeHint();
    node.addEventListener('mouseenter', show);
    node.addEventListener('focus', show);
    node.addEventListener('mouseleave', hide);
    node.addEventListener('blur', hide);
  });
}

function renderStorm(st){
  const banner = $('stormBanner');
  if(!banner || !st) return;
  stormLastData = st;
  document.dispatchEvent(new CustomEvent("tekar:scout-state", {detail: st}));
  const onlyEarly = $('stormOnlyEarly') ? $('stormOnlyEarly').checked : false;
  const prePumpBuilding = st.pre_pump_building || [], prePump = st.pre_pump || [], preDump = st.pre_dump || [], activeDump = st.active_dump || [], early = st.early || [], alerts = st.alerts || [], watch = st.watch || [];
  const newest = Math.max(st.generated_at || 0, stormLastSeenTs);
  stormLastSeenTs = newest;
  const nothing = !st.online && !prePumpBuilding.length && !prePump.length && !preDump.length && !activeDump.length && !early.length && !alerts.length && !watch.length;
  if(nothing || (!prePumpBuilding.length && !prePump.length && !preDump.length && !activeDump.length && !early.length && !alerts.length && !watch.length && (st.generated_at || 0) <= stormDismissedAt)){
    if(nothing && st.error) log('دیده‌بان طوفان: ' + st.error);
    banner.hidden = true;
    return;
  }
  const metaBits = [];
  if(st.stale) metaBits.push('⚠ داده قدیمی');
  metaBits.push(`منابع ${st.sources_ok ?? '—'}/${st.sources_total ?? '—'}`);
  const evidenceSummary = st.evidence_quality_summary || {};
  if(Number.isFinite(Number(evidenceSummary.advanced_channel_pairs_total)) && Number(evidenceSummary.advanced_channel_pairs_total) > 0){
    metaBits.push(`شواهد پیشرفته ${Number(evidenceSummary.advanced_channel_pairs_observed||0)}/${Number(evidenceSummary.advanced_channel_pairs_total)}`);
  }
  if(st.generated_at) metaBits.push(new Date(st.generated_at * 1000).toLocaleTimeString('fa-IR'));
  $('stormMeta').textContent = metaBits.join(' · ');
  $('stormDisclaimer').textContent = st.disclaimer || 'نشانه‌های اولیه‌ی احتمال حرکت شدید هستند، نه پیش‌بینی قطعی؛ همیشه حد ضرر بگذار.';
  const parts = [];
  if(prePumpBuilding.length) parts.push('<div class="storm-sec storm-sec-prepump">🧪 تجمع اولیه پیش از شکست (حجم افزایشی + قیمت فشرده؛ هنوز سیگنال تأییدشده نیست)</div>' + prePumpBuilding.map(it => stormRow(it, 'pre-pump-building')).join(''));
  if(prePump.length) parts.push('<div class="storm-sec storm-sec-prepump">🧲 پیش از پامپ (شتاب حجم + فشار خرید)</div>' + prePump.map(it => stormRow(it, 'pre-pump')).join(''));
  if(preDump.length) parts.push('<div class="storm-sec storm-sec-predump">🔻 پیش از دامپ (شتاب حجم + فشار فروش)</div>' + preDump.map(it => stormRow(it, 'pre-dump')).join(''));
  if(activeDump.length) parts.push('<div class="storm-sec storm-sec-predump">🚨 دامپ فعال (ریزش + تأیید فشار فروش)</div>' + activeDump.map(it => stormRow(it, 'active-dump')).join(''));
  if(early.length && !onlyEarly) parts.push('<div class="storm-sec storm-sec-early">🦅 شکار اول حرکت (تازه شروع شده)</div>' + early.map(it => stormRow(it, 'early')).join(''));
  else if(early.length && onlyEarly) parts.push(early.map(it => stormRow(it, 'early')).join(''));
  if(!onlyEarly){
    if(alerts.length) parts.push('<div class="storm-sec">⚡ طوفان فعال</div>' + alerts.map(it => stormRow(it, 'alert')).join(''));
    if(watch.length) parts.push('<div class="storm-sec">👀 در حال شکل‌گیری</div>' + watch.map(it => stormRow(it, 'watch')).join(''));
  }
  $('stormList').innerHTML = parts.length ? parts.join('')
    : (onlyEarly ? '<div class="note">فعلاً پیش‌نشانگر پامپ/دامپ یا حرکت تازه‌ای پیدا نشد.</div>'
                 : '<div class="note">فعلاً نشانه‌ی قابل‌اتکایی از طوفان دیده نشد.</div>');
  bindStormExchangeHints();
  banner.hidden = false;
  banner.querySelectorAll('.trend-btn').forEach(b => b.onclick = () => analyzeTrend(b.dataset.sym));
}

async function pollStorm(){
  try{
    const r = await fetch(`${API}/api/scout`);
    renderStorm(await readApiJson(r));
  }catch(e){ /* best effort: a failed poll just tries again next cycle */ }
}

let scoutFollowupSeen = new Set();
let scoutFollowupInitialized = false;
let stormSequenceLastFetchAt = 0;
let stormSequenceFetchInFlight = false;
const STORM_SEQUENCE_REFRESH_MS = 15 * 60 * 1000;
const STORM_SEQUENCE_LABELS = {
  failed_upside_attempt:'شکست تلاش صعودی', failed_downside_attempt:'شکست تلاش نزولی',
  range_release_up:'رهاسازی فشردگی صعودی', range_release_down:'رهاسازی فشردگی نزولی',
  buy_flow_expansion_taker:'گسترش جریان خرید تیکر', buy_flow_expansion_candle_proxy:'گسترش پروکسی خرید کندلی',
  sell_flow_expansion_taker:'گسترش جریان فروش تیکر', sell_flow_expansion_candle_proxy:'گسترش پروکسی فروش کندلی',
  price_volume_accumulation_build:'انباشت قیمت/حجم', persistent_buy_flow_proxy:'تداوم پروکسی جریان خرید',
  persistent_sell_flow_proxy:'تداوم پروکسی جریان فروش', volatility_compression:'فشردگی نوسان',
  buy_pressure_build_taker:'ساخت فشار خرید تیکر', buy_pressure_build_candle_proxy:'ساخت پروکسی فشار خرید',
  sell_pressure_build_taker:'ساخت فشار فروش تیکر', sell_pressure_build_candle_proxy:'ساخت پروکسی فشار فروش',
  volume_expansion_buy_taker:'افزایش حجم خرید تیکر', volume_expansion_buy_candle_proxy:'افزایش حجم با پروکسی خرید',
  volume_expansion_sell_taker:'افزایش حجم فروش تیکر', volume_expansion_sell_candle_proxy:'افزایش حجم با پروکسی فروش'
};
let stormProfitValidationLastFetchAt = 0;
let stormProfitValidationInFlight = false;
const STORM_PROFIT_VALIDATION_REFRESH_MS = 15 * 60 * 1000;
async function pollStormProfitFocusValidation(force=false){
  const box=$('scoutProfitFocusValidation'); if(!box || stormProfitValidationInFlight)return;
  const now=Date.now();
  if(!force && now-stormProfitValidationLastFetchAt<STORM_PROFIT_VALIDATION_REFRESH_MS)return;
  stormProfitValidationLastFetchAt=now; stormProfitValidationInFlight=true;
  try{
    const data=await readApiJson(await fetch(`${API}/api/scout/learning/profit-focus-validation?horizon=4h&train_fraction=0.70&min_samples=30`));
    if(!data.available){
      const snapshots=Number(data.snapshot_count||0), matured=Number(data.matured_outcome_count||0);
      const status=data.status||'insufficient_history';
      const detail=status==='awaiting_rank_snapshots'
        ? 'ثبت رتبه‌های لحظه‌ای از نسخه جدید آغاز می‌شود؛ تاریخچه قدیمی رتبه دقیق را نگه نداشته است.'
        : status==='awaiting_matured_outcomes'
          ? 'رتبه‌ها ثبت شده‌اند؛ برای ارزیابی باید قیمت‌های بعدی در افق انتخابی بالغ و ثبت شوند.'
          : status==='insufficient_training_samples'
            ? 'نمونه‌های مستقل دوره آموزش هنوز کافی نیستند.'
            : status==='insufficient_holdout_samples'
              ? 'دوره آزمون خارج از نمونه هنوز نمونه مستقل کافی ندارد.'
              : 'تاریخچه زمانی معتبر برای ارزیابی رتبه‌بندی کافی نیست.';
      const windowNote=data.query_truncated?' ارزیابی فقط روی پنجره اخیرِ محدودشده انجام می‌شود.':'';
      box.textContent=`اعتبارسنجی رتبه سودمحور · ${snapshots} رتبه ثبت‌شده · ${matured} نتیجه بالغ · ${detail}${windowNote} هیچ رتبه یا آستانه‌ای خودکار تغییر نمی‌کند.`;
      return;
    }
    const h=data.holdout||{}, t=h.top3||{}, b=h.eligible_universe||{}, one=h.top1||{};
    const pct=x=>x==null?'—':`${(Number(x)*100).toFixed(1)}٪`;
    const ret=x=>x==null?'—':`${Number(x).toFixed(3)}٪`;
    const d=(h.top3_vs_universe||{});
    const windowNote=data.query_truncated?' پنجره ارزیابی به ۲۰۰هزار Snapshot اخیر محدود شده است.':'';
    box.textContent=`اعتبارسنجی رتبه سودمحور · آزمون خارج از نمونه ${data.horizon} · رتبه‌های برتر: ${t.samples||0} نمونه، میانگین خالص ${ret(t.avg_net_return_pct)}، بازده مثبت ${pct(t.positive_net_rate)}؛ کل گزینه‌های واجد شواهد: ${b.samples||0} نمونه، میانگین ${ret(b.avg_net_return_pct)}، مثبت ${pct(b.positive_net_rate)}؛ اختلاف میانگین رتبه‌های ۱ تا ۳ با کل مجموعه ${ret(d.avg_net_return_excess_pct_points)}؛ رتبه ۱ تنها ${one.samples||0} نمونه. این بازده قیمت هم‌جهت پس از هزینه مرجع است، نه PnL واقعی حساب؛ نتیجه صرفاً توصیفی و بدون تنظیم خودکار است.${windowNote}`;
  }catch(e){
    box.textContent=`اعتبارسنجی رتبه سودمحور فعلاً در دسترس نیست: ${String(e.message||e).slice(0,160)}.`;
    stormProfitValidationLastFetchAt=Date.now()-STORM_PROFIT_VALIDATION_REFRESH_MS+60*1000;
  }finally{stormProfitValidationInFlight=false;}
}

async function pollStormPreMoveSequence(force=false){
  const box=$('scoutPreMoveSequenceBrain'); if(!box || stormSequenceFetchInFlight)return;
  const now=Date.now();
  if(!force && now-stormSequenceLastFetchAt<STORM_SEQUENCE_REFRESH_MS)return;
  stormSequenceLastFetchAt=now; stormSequenceFetchInFlight=true;
  try{
    const data=await readApiJson(await fetch(`${API}/api/scout/learning/pre-move-sequences?horizon=24h&lookback_hours=24&sequence_length=3&min_samples=5&episode_cooldown_hours=24&max_gap_minutes=120&limit=8`));
    const patterns=data.sequence_patterns||[];
    if(!patterns.length){
      box.textContent=`مغز توالی پیش از حرکت · افق ۲۴ساعته: ${Number(data.resolved_target_episodes||0)} اپیزود بالغ، ${Number(data.episodes_with_sequence||0)} اپیزود با توالی کامل؛ هنوز هیچ توالی به حداقل ${Number(data.minimum_samples||5)} نمونه نرسیده است. ${data.note_fa||''}`;
      return;
    }
    const directionName=d=>d==='down'?'دامپ':'پامپ';
    const regimeName=r=>({UP:'صعودی',DOWN:'نزولی',NEUTRAL:'خنثی',UNKNOWN:'نامشخص'})[r]||'نامشخص';
    const summaries=patterns.slice(0,4).map(p=>{
      const seq=(p.sequence||[]).map(t=>STORM_SEQUENCE_LABELS[t]||t).join(' ← ');
      const rate=p.success_rate==null?'—':`${(Number(p.success_rate)*100).toFixed(0)}٪`;
      const control=p.matched_control_success_rate==null?'کنترل هم‌گروه موجود نیست':`${(Number(p.matched_control_success_rate)*100).toFixed(0)}٪ از ${Number(p.matched_control_samples||0)}`;
      const lift=p.success_rate_lift_vs_matched_control_pp==null?'—':`${Number(p.success_rate_lift_vs_matched_control_pp)>0?'+':''}${Number(p.success_rate_lift_vs_matched_control_pp).toFixed(1)} واحد درصد`;
      const avg=p.avg_directional_return_pct==null?'—':`${Number(p.avg_directional_return_pct).toFixed(2)}٪`;
      const lead=p.median_sequence_lead_to_scout_minutes==null?'—':`${Number(p.median_sequence_lead_to_scout_minutes).toFixed(0)} دقیقه`;
      return `${directionName(p.direction)} / رژیم ${regimeName(p.market_regime)}: ${seq}؛ موفقیت ${rate} از ${Number(p.samples)}؛ کنترل ${control}؛ اختلاف ${lift}؛ بازده هم‌جهت ${avg}؛ فاصله میانه تا مشاهده ${lead}`;
    }).join(' | ');
    box.textContent=`مغز توالی پیش از حرکت · افق ۲۴ساعته · ${Number(data.resolved_target_episodes||0)} اپیزود معتبر، ${Number(data.episodes_with_sequence||0)} توالی استخراج‌شده. ${summaries}. این گزارش گذشته‌نگر است؛ اختلاف با کنترل رابطه علّی یا پیش‌بینی را ثابت نمی‌کند و روی سیگنال/معامله اثری ندارد.`;
  }catch(e){
    box.textContent=`گزارش مغز توالی فعلاً در دسترس نیست: ${String(e.message||e).slice(0,180)}. داده‌های قبلی و دفتر معاملات تغییری نکرده‌اند.`;
    stormSequenceLastFetchAt=Date.now()-STORM_SEQUENCE_REFRESH_MS+60*1000;
  }finally{stormSequenceFetchInFlight=false;}
}
async function pollScoutFollowups(){
  const panel=$('scoutFollowupsPanel'); if(!panel)return;
  void pollStormPreMoveSequence();
  void pollStormProfitFocusValidation();
  try{
    const data=await readApiJson(await fetch(`${API}/api/scout/followups?limit=40`));
    const events=data.events||[], delayedPumps=data.delayed_pumps||[], delayedDumps=data.delayed_dumps||[], delayed=[...delayedPumps,...delayedDumps], recoveries=[...(data.recovered_after_dip||[]),...(data.recovered_after_rally||[])];
    const status=$('scoutFollowupStatus'); if(status) status.textContent=`${events.length} نتیجه ثبت‌شده · ${delayedPumps.length} پامپ دیرهنگام · ${delayedDumps.length} دامپ دیرهنگام`;
    const summary=$('scoutFollowupSummary'); if(summary) summary.textContent=`نتایج جهت‌دار: ${events.length} · پامپ‌های دیرهنگام: ${delayedPumps.length} · دامپ‌های دیرهنگام: ${delayedDumps.length} · بازگشت پس از حرکت نامساعد: ${recoveries.length} · داده فاقد قیمت معتبر، موفق یا ناموفق فرض نمی‌شود.`;
    const pr=data.performance_report||{}, pc=pr.counts||{};
    const categoryLabels=[['immediate_pump','حرکت صعودی سریع'],['immediate_dump','حرکت نزولی سریع'],['next_day_pump','هدف صعودی روز بعد'],['next_day_dump','هدف نزولی روز بعد'],['delayed_pump','پامپ با تأخیر'],['delayed_dump','دامپ با تأخیر'],['recovered_after_dip','هدف صعودی پس از اصلاح'],['recovered_after_rally','هدف نزولی پس از جهش'],['never_reached_target','هدف هم‌جهت محقق‌نشده'],['pending','در انتظار'],['insufficient_observations','داده ناکافی']];
    const categoryBox=$('scoutFollowupCategories');
    if(categoryBox){
      const groups=categoryLabels.map(([k,label])=>{
        const items=(pr.categories||{})[k]||[];
        const names=items.slice(0,30).map(x=>`${esc(x.symbol)} (${esc(x.first_success_horizon||'—')})`).join('، ');
        const extra=items.length>30?` و ${items.length-30} مورد دیگر در API`:'';
        return `<div><b>${label} (${Number(pc[k]||0)}):</b> ${names||'—'}${extra}</div>`;
      }).join('');
      categoryBox.innerHTML=`<b>گزارش تجمیعی همه معرفی‌ها (${Number(pr.total_recommendations||0)} مورد)</b>${groups}`;
    }
    const insightBox=$('scoutFollowupLearning'), insights=data.historical_insights||[];
    if(insightBox) insightBox.textContent=insights.length
      ? 'یادگیری از معرفی‌های قبلی (حداقل ۵ نتیجه واقعی، تفکیک جهت): '+insights.slice(0,4).map(x=>`${x.direction==='down'?'نزولی':'صعودی'} / ${x.phase} / امتیاز ${x.score_band} / ${x.horizon}: موفقیت هم‌جهت ${(Number(x.success_rate)*100).toFixed(0)}٪ از ${x.samples} نمونه (بازه اطمینان ۹۵٪: ${(Number(x.success_rate_ci95?.[0])*100).toFixed(0)} تا ${(Number(x.success_rate_ci95?.[1])*100).toFixed(0)}٪؛ شواهد ${x.evidence_level||'نامشخص'}), بازده هم‌جهت ${Number(x.avg_return_pct).toFixed(2)}٪`).join(' | ')
      : 'هنوز نمونه کافی برای کشف الگوی قابل اتکا وجود ندارد؛ با ثبت نتایج واقعی این بخش به‌روز می‌شود.';
    const pp=data.early_move_report||data.pre_pump_report||{}, ppH=pp.horizons||{};
    const ppBox=$('scoutPrePumpLearning');
    if(ppBox){
      const order=[['1h','۱س'],['4h','۴س'],['24h','۱روز'],['3d','۳روز'],['7d','۷روز']];
      const parts=order.map(([k,label])=>{
        const h=ppH[k]||{}, n=Number(h.samples||0), pending=Number(h.pending||0), missing=Number(h.missing_observations||0);
        const rate=h.success_rate==null?'—':`${(Number(h.success_rate)*100).toFixed(0)}٪`;
        const pathInfo=Number(h.path_observed_samples||0)>0
          ? `، فرصت مسیر ${Number(h.opportunity_successes||0)}، میانگین MFE ${Number(h.avg_mfe_pct||0).toFixed(2)}٪ / MAE ${Number(h.avg_mae_pct||0).toFixed(2)}٪`
          : '، داده مسیر کافی ثبت نشده';
        return `${label}: ${n} نتیجه نهایی، ${Number(h.successes||0)} موفق (${rate})${pathInfo}${pending?`، ${pending} در انتظار`:''}${missing?`، ${missing} مشاهده مفقود`:''}`;
      }).join(' | ');
      const gradeNames={exchange_taker:'تیکر واقعی',candle_proxy:'پروکسی کندلی',unknown:'نامشخص'};
      const gradeStats=pp.flow_grade_horizons||{};
      const grades=Object.entries(pp.flow_grades||{}).map(([k,v])=>{
        const h24=(gradeStats[k]||{})['24h']||{}, h3d=(gradeStats[k]||{})['3d']||{};
        const rate=x=>x.success_rate==null?'—':`${(Number(x.success_rate)*100).toFixed(0)}٪ از ${Number(x.samples||0)}`;
        return `${gradeNames[k]||k}: ${Number(v.events||0)} رویداد؛ ۱روز ${rate(h24)}؛ ۳روز ${rate(h3d)}`;
      }).join(' | ');
      const scoreBands=pp.score_band_horizons||{};
      const scoreInfo=Object.entries(scoreBands).map(([k,v])=>{
        const h=v['24h']||{}; return Number(h.samples||0)>=5?`امتیاز ${k}: موفقیت روزانه ${(Number(h.success_rate||0)*100).toFixed(0)}٪ از ${h.samples}`:null;
      }).filter(Boolean).join(' | ');
      const moveTypes=pp.event_types||{}, pumpN=Number(moveTypes.pump?.events||0), dumpN=Number(moveTypes.dump?.events||0);
      const dirH=pp.directional_horizons||{};
      const dirBrief=['up','down'].map(side=>{
        const h=(dirH[side]||{})['24h']||{};
        return `${side==='down'?'نزولی':'صعودی'} ۲۴س: ${Number(h.successes||0)} موفق از ${Number(h.samples||0)}`;
      }).join(' · ');
      ppBox.textContent=Number(pp.total_events||0)
        ? `ارزیابی مستقل سیگنال‌های هر دو جهت: ${Number(pp.total_events||0)} رویداد یکتا از ${Number(pp.unique_symbols||0)} نماد؛ ${pumpN} پیش‌پامپ و ${dumpN} پیش‌دامپ (تکرار هر نماد تا ۲۴ ساعت حذف می‌شود). ${dirBrief}. ${parts}. ${grades||''} ${scoreInfo}. آستانه‌ها فعلاً ثابت‌اند؛ بازبینی فقط پس از حداقل ${Number(pp.minimum_samples_for_review||30)} نتیجه معتبر در هر افق. ${pp.threshold_policy_note||''}`
        : 'هنوز رویداد پیش‌پامپ یا پیش‌دامپی برای ارزیابی ثبت نشده است؛ پس از گذشت زمان و دریافت قیمت واقعی، نتیجه جهت‌دار ۱ساعته تا ۷روزه اینجا نمایش داده می‌شود.';
    }
    const comboBox=$('scoutPrePumpPatternLearning');
    if(comboBox){
      const cohorts=(pp.feature_combo_learning||{}).cohorts||[];
      const explain=(horizon,label)=>{
        const candidates=cohorts
          .map(c=>({c,h:(c.horizons||{})[horizon]||{}}))
          .filter(x=>Number(x.h.samples||0)>=5)
          .sort((a,b)=>Number(b.h.samples||0)-Number(a.h.samples||0));
        const chosen=[], seen=new Set();
        // Show the strongest supported cohort from each BTC regime first so
        // a high-volume regime cannot hide the others in the compact panel.
        ['UP','DOWN','NEUTRAL','UNKNOWN'].forEach(regime=>{
          const item=candidates.find(x=>(x.c.market_regime||'UNKNOWN')===regime);
          if(item){chosen.push(item);seen.add(item.c.key);}
        });
        for(const item of candidates){
          if(chosen.length>=4)break;
          if(!seen.has(item.c.key)){chosen.push(item);seen.add(item.c.key);}
        }
        return chosen.slice(0,4).map(x=>`${esc(x.c.market_regime_label_fa||'وضعیت بازار نامشخص')} · ${esc(x.c.label_fa)} [${esc(x.c.flow_label_fa)}]: ${Number(x.h.successes||0)} موفق، ${Number(x.h.failures||0)} ناموفق از ${Number(x.h.samples||0)}؛ نرخ ${x.h.success_rate==null?'—':(Number(x.h.success_rate)*100).toFixed(0)+'٪'}؛ میانگین ${x.h.avg_return_pct==null?'—':Number(x.h.avg_return_pct).toFixed(2)+'٪'} (${esc(x.h.evidence_level||'نامشخص')})`).join(' | ');
      };
      const regimeNames={UP:'صعودی',DOWN:'نزولی',NEUTRAL:'خنثی',UNKNOWN:'نامشخص'};
      const regimeSummary=Object.entries((pp.feature_combo_learning||{}).regime_cohort_counts||{})
        .map(([k,v])=>`${regimeNames[k]||k}: ${Number(v)} گروه`).join('، ');
      const short24=explain('24h','۱روز'), short3=explain('3d','۳روز');
      comboBox.textContent=cohorts.length
        ? `یادگیری ترکیب پیش‌حرکت صعودی/نزولی بر اساس رژیم بیت‌کوین (صرفاً گزارش): ${regimeSummary?`گروه‌بندی: ${regimeSummary}. `:''}${short24?'نتیجه ۲۴ساعته: '+short24:'برای مقایسه ترکیب‌ها هنوز ۵ نتیجه ۲۴ساعته در یک گروه جمع نشده است.'} ${short3?'نتیجه ۳روزه: '+short3:''} فشار خرید و فشار فروش جداگانه ارزیابی می‌شوند؛ گروه‌های زیر ۱۰ نمونه شواهد ناکافی دارند.`
        : 'هنوز ترکیب قابل ارزیابی از شتاب حجم، فشار خرید/فروش و قدرت نسبی ثبت نشده است.';
    }
    const labels={ '1h':'۱ ساعت','4h':'۴ ساعت','24h':'۱ روز','3d':'۳ روز','7d':'۷ روز' };
    const rows=$('scoutFollowupRows');
    if(rows) rows.innerHTML=events.length?events.map(e=>{
      const good=e.result==='success', fake=e.result==='fake';
      const label=e.recovered_after_dip?'↗️ اصلاح و سپس پامپ':e.recovered_after_rally?'↘️ جهش و سپس دامپ':e.delayed_pump?'🚀 پامپ با تأخیر':e.delayed_dump?'📉 دامپ با تأخیر':good?(e.direction==='down'?'موفق نزولی':'موفق صعودی'):fake?(e.direction==='down'?'جهش خلاف انتظار':'افت خلاف انتظار'):'خنثی';
      const ret=Number(e.return_pct);
      const opportunityLabels={opportunity_success:'فرصت موفق در طول مسیر',adverse_failure:'حرکت نامساعد شدید',no_clear_opportunity:'فرصت روشن ثبت نشد',insufficient_path_data:'داده مسیر ناکافی'};
      const pathText=e.mfe_pct==null?'مسیر ثبت نشده':`MFE +${Number(e.mfe_pct).toFixed(2)}٪ / MAE ${Number(e.mae_pct).toFixed(2)}٪ · برگشت ${Number(e.retracement_from_mfe_pct||0).toFixed(2)}٪ · ${opportunityLabels[e.opportunity_result]||'نامشخص'}`;
      return `<tr><td>${esc(e.symbol)}</td><td>${new Date(e.spotted_at*1000).toLocaleString('fa-IR')}</td><td>${labels[e.horizon]||esc(e.horizon)}</td><td class="${ret>=0?'up':'down'}">${ret>=0?'+':''}${ret.toFixed(2)}٪</td><td>${label}</td><td>${pathText}</td></tr>`;
    }).join(''):'<tr><td colspan="6" class="note">هنوز نتیجه‌ای ثبت نشده؛ با گذشت زمان گزارش‌ها تکمیل می‌شوند.</td></tr>';
    // Optional browser alerts: only newly resolved delayed pumps, once per browser profile.
    for(const e of delayed){
      if(scoutFollowupSeen.has(e.id)) continue;
      scoutFollowupSeen.add(e.id);
      if(!scoutFollowupInitialized){ sessionStorage.setItem('scout-followup-'+e.id,'1'); continue; }
      if(scoutFollowupSeen.size>500) scoutFollowupSeen=new Set(Array.from(scoutFollowupSeen).slice(-250));
      if(window.Notification && Notification.permission==='granted' && !sessionStorage.getItem('scout-followup-'+e.id)){
        const adverse=e.direction==='down'?e.adverse_excursion_pct:e.adverse_excursion_pct;
        const title=e.recovered_after_dip?`اصلاح و سپس پامپ: ${e.symbol}`:e.recovered_after_rally?`جهش و سپس دامپ: ${e.symbol}`:e.delayed_dump?`دامپ با تأخیر: ${e.symbol}`:`پامپ با تأخیر: ${e.symbol}`;
        new Notification(title,{body:`پس از ${labels[e.horizon]||e.horizon} بازده خام ${Number(e.return_pct).toFixed(2)}٪؛ نتیجه بر اساس جهت ${e.direction==='down'?'نزولی':'صعودی'} ارزیابی شده است.`});
        sessionStorage.setItem('scout-followup-'+e.id,'1');
      }
    }
    scoutFollowupInitialized = true;
  }catch(e){const status=$('scoutFollowupStatus');if(status)status.textContent='گزارش موقتاً در دسترس نیست';}
}

async function refreshStormContinuousTrainingStatus(){
  const stateEl=$('stormContinuousTrainingState');
  const detailEl=$('stormContinuousTrainingDetail');
  if(!stateEl||!detailEl)return;
  try{
    const d=await readApiJson(await fetch(`${API}/api/scout/learning/continuous-training`));
    const labels={
      shadow_candidate_saved:'نامزد سایه آموزش دید و از آزمون اولیه عبور کرد',
      evaluated_not_promoted:'آموزش و آزمون انجام شد؛ مدل هنوز تأیید نشد',
      insufficient_samples:'نمونه بالغ کافی نیست؛ آموزش زودهنگام ممنوع است',
      awaiting_profit_focus_snapshots:'در انتظار ثبت معرفی‌های رتبه‌بندی‌شده',
      storm_rank_or_outcome_ledger_not_ready:'دفتر ثبت معرفی یا نتیجه هنوز آماده نیست',
      waiting_for_new_matured_samples:'در انتظار نتیجه‌های بالغ‌شده جدید',
      no_new_matured_data:'داده جدیدی برای آموزش وجود ندارد',
      waiting_for_first_cycle:'در انتظار نخستین چرخه خودکار آموزش',
      waiting_for_new_matured_samples:'در انتظار حداقل ۱۲ نتیجه بالغ تازه',
      cooldown:'فاصله امن بین دورهای آموزش در حال سپری‌شدن است',
      cycle_already_running:'چرخه آموزش در پردازه دیگری فعال است؛ از اجرای موازی جلوگیری شد',
      lease_lost:'قفل ایمنی چرخه آموزش از دست رفت؛ ادامه متوقف شد',
      training_error:'خطا در چرخه آموزش', error:'خطا در سرویس آموزش'
    };
    const horizons=Array.isArray(d.horizons)?d.horizons:[];
    const title=d.worker_alive?'سرویس آموزش پیوسته فعال است':(d.cycle_in_progress?'یک چرخه آموزش در پردازه دیگر در حال اجراست':'وضعیت سرویس آموزش پیوسته');
    stateEl.textContent=title;
    const rows=horizons.map(h=>{
      const n=Number(h.matured_samples||0), tr=Number(h.train_samples||0), te=Number(h.holdout_samples||0);
      const metric=h.metrics||{};
      const brier=metric.holdout_brier==null?'—':Number(metric.holdout_brier).toFixed(3);
      const edge=metric.top_quartile_avg_net_return_pct==null?'—':`${Number(metric.top_quartile_avg_net_return_pct)>0?'+':''}${Number(metric.top_quartile_avg_net_return_pct).toFixed(3)}٪`;
      const comparison=metric.challenger_comparison||{};
      const comparisonLabels={better_on_shared_holdout:'نسل تازه بهتر از مرجع سایه',weaker_on_shared_holdout:'نسل تازه ضعیف‌تر از مرجع سایه',mixed_or_tied:'مقایسه نسل‌ها ترکیبی/نزدیک',no_same_schema_reference:'هنوز مدل مرجع هم‌نسخه ندارد',comparison_unavailable:'مقایسه نسل‌ها در دسترس نیست'};
      const comparisonText=comparisonLabels[comparison.verdict||comparison.status]||'';
      const regimes=metric.regime_diagnostics||{};
      const weak=Array.isArray(regimes.weak_regimes)&&regimes.weak_regimes.length?` · رژیم‌های نیازمند احتیاط: ${regimes.weak_regimes.join('/')}`:'';
      const regimeText=regimes.status==='insufficient_regime_samples'?' · تفکیک رژیم: نمونه ناکافی':` · رژیم‌های ارزیابی‌شده ${Number(regimes.ready_regimes||0).toLocaleString('fa-IR')}`;
      return `${h.horizon}: ${labels[h.status]||h.status||'نامشخص'} · ${n.toLocaleString('fa-IR')} نمونه بالغ · آموزش/آزمون ${tr.toLocaleString('fa-IR')}/${te.toLocaleString('fa-IR')} · Brier ${brier} · میانگین خالص یک‌چهارم برتر ${edge}${comparisonText?' · '+comparisonText:''}${regimeText}${weak}`;
    });
    const last=d.last_error?` · خطای اخیر: ${String(d.last_error).slice(0,140)}`:'';
    const lease=d.cycle_in_progress?' · قفل اجرای یکتا فعال است تا دو پردازه هم‌زمان آموزش ندهند':'';
    const radarPriority=d.radar_priority||{};
    const priorityText=Number(radarPriority.qualified_model_count||0)>0
      ? `\nمدل اولویت رادار: ${Number(radarPriority.qualified_model_count).toLocaleString('fa-IR')} مدل با نرخ موفقیت خارج‌نمونه و شواهد هم‌جهت/هم‌رژیم تأیید شده‌اند.`
      : '\nمدل اولویت رادار: هنوز مدلی حداقل نرخ موفقیت و حد اطمینان لازم را نگذرانده؛ رتبه پایه حفظ می‌شود.';
    detailEl.textContent=(rows.join('\n')||'هنوز چرخه آموزشی ثبت نشده است')+lease+last+priorityText+'\nمدل‌ها فقط ترتیب نمایشی گزینه‌های واجد شرایط را تغییر می‌دهند؛ عضویت سیگنال، امتیاز خام، ستاره، AutoPilot و سفارش‌گذاری تغییر نمی‌کنند.';
  }catch(e){
    stateEl.textContent='وضعیت آموزش پیوسته موقتاً در دسترس نیست';
    detailEl.textContent=String(e.message||e).slice(0,180);
  }
}

async function pollScoutBrainStatus(){
  const panel=$('scoutBrainPanel'); if(!panel)return;
  const put=(id,value)=>{const el=$(id);if(el)el.textContent=value;};
  try{
    const data=await readApiJson(await fetch(`${API}/api/scout/brain/status`));
    const h=data.historical_learning||{}, f=data.forecast_feedback||{}, kb=data.knowledge_bus||{};
    const stateFa={
      starting:'در حال بیدار شدن', running:'بیدار · در حال بررسی آرشیو',
      completed:'اسکن تاریخی کامل شد', completed_cached:'حافظه تاریخی آماده است',
      no_symbols:'متوقف · کندل معتبر ۱س پیدا نشد',
      no_history_archive:'متوقف · آرشیو تاریخی موجود نیست',
      not_started:'هنوز شروع نشده', error:'خطا در یادگیری'
    };
    const serviceFa={
      awake:'موتور مغز: بیدار و در حال اجرای اسکن تاریخی',
      idle_after_completion:'موتور مغز: آماده؛ اسکن تاریخی پایان یافته و در انتظار داده تازه یا اجرای بعدی است',
      blocked:'موتور مغز: متوقف به علت نبود آرشیو یا داده معتبر',
      dormant:'موتور مغز: هنوز اسکن تاریخی شروع نشده'
    };
    const hasUsableHistory=Number(h.symbols||0)>0 && Number(h.candles||0)>0;
    const displayedState=(!hasUsableHistory && ['completed','completed_cached'].includes(h.status))?'no_symbols':(stateFa[h.status]||h.status||'نامشخص');
    put('scoutBrainState',displayedState);
    put('brainHistState',displayedState);
    const serviceState=h.service_state||(h.worker_alive?'awake':(h.status==='completed'||h.status==='completed_cached'?'idle_after_completion':(['error','no_symbols','no_history_archive'].includes(h.status)?'blocked':'dormant')));
    put('brainServiceState',serviceFa[serviceState]||'وضعیت موتور مغز نامشخص است');

    // 100% means an actual completed scan. Missing data and errors are blocked,
    // never painted as completed progress.
    const reallyCompleted=['completed','completed_cached'].includes(h.status)&&hasUsableHistory;
    const progress=reallyCompleted?100:Math.max(0,Math.min(99,Number(h.progress_pct||0)));
    const progressStages={
      starting_worker:'راه‌اندازی پردازشگر یادگیری', checking_cache:'بررسی حافظه یادگیری',
      loading_archive:'بارگذاری آرشیو تاریخی', scanning_patterns:'تحلیل الگوهای پامپ و دامپ',
      saving_cache:'ذخیره نتایج یادگیری', cache_ready:'حافظه تاریخی آماده است',
      complete:'یادگیری تاریخی کامل شد', blocked:'متوقف · داده لازم موجود نیست',
      error:'خطا · پردازش کامل نشد', archive_updated_rescan_queued:'آرشیو به‌روز شد؛ اجرای مجدد در صف است'
    };
    put('brainProgressLabel',progressStages[h.stage]||(reallyCompleted?'یادگیری تاریخی کامل شد':'در انتظار داده معتبر'));
    put('brainProgressPct',`${progress.toLocaleString('fa-IR')}٪`);
    const progressBar=$('brainLearningProgress');
    if(progressBar){progressBar.value=progress;progressBar.setAttribute('aria-valuetext',`${progress}%`);}
    put('brainPumpCount',Number(h.pump_events||0).toLocaleString('fa-IR'));
    put('brainDumpCount',Number(h.dump_events||0).toLocaleString('fa-IR'));
    put('brainPatternCount',Number(h.patterns||0).toLocaleString('fa-IR'));
    const horizons=f.horizons||{}; let resolved=0;
    Object.values(horizons).forEach(x=>resolved+=Number(x.resolved||0));
    put('brainResolvedCount',resolved.toLocaleString('fa-IR'));
    put('brainPendingCount',Number(f.pending||0).toLocaleString('fa-IR'));
    const knowledgeCount=Number(kb.records||0);
    const knowledgeSources=Object.keys(kb.by_source||{}).length;
    const activeKnowledgeSources=Array.isArray(kb.active_sources)?kb.active_sources.length:0;
    const knowledgeAge=kb.latest_observed_at?Math.max(0,Date.now()/1000-Number(kb.latest_observed_at)):Infinity;
    const knowledgeLabel=!kb.available?'حافظه مشترک در دسترس نیست'
      :knowledgeCount===0?'منتظر اولین تبادل دانش'
      :`${activeKnowledgeSources.toLocaleString('fa-IR')} فعال از ${knowledgeSources.toLocaleString('fa-IR')} مغز · ${knowledgeCount.toLocaleString('fa-IR')} بسته${knowledgeAge>300?' · آخرین تبادل قدیمی':''}`;
    put('brainKnowledgeStatus',knowledgeLabel);

    const inv=h.archive_inventory||{}, tf=inv.timeframes||{};
    const tfLabel=k=>`${k}: ${Number(tf[k]?.symbols||0).toLocaleString('fa-IR')} نماد / ${Number(tf[k]?.candles||0).toLocaleString('fa-IR')} کندل`;
    const inventoryText=`آرشیو: ${Number(inv.total_candles||0).toLocaleString('fa-IR')} کندل در کل · ${tfLabel('1h')} · ${tfLabel('4h')} · ${tfLabel('1d')}`;
    const elapsed=h.started_ts&&h.finished_ts?` · زمان آخرین اسکن ${(Math.max(0,h.finished_ts-h.started_ts)).toFixed(1)} ثانیه`:'';
    const cache=h.cache_hit?' · بازیابی از حافظه ذخیره‌شده':'';
    const engine=h.accelerator?` · موتور ${h.accelerator==='numpy'?'NumPy شتاب‌دهنده':'پایتون پایه'} · ${Number(h.workers||0).toLocaleString('fa-IR')} پردازشگر`:'';
    const throughput=h.worker_alive?` · پردازش نماد ${Number(h.symbols_done||0).toLocaleString('fa-IR')}/${Number(h.symbols_total||0).toLocaleString('fa-IR')}`:'';
    const quota=h.candles_truncated?` · سقف منصفانه هر نماد ${Number(h.per_symbol_candle_limit||0).toLocaleString('fa-IR')} کندل اعمال شد`:'';
    const rescan=h.rerun_requested?' · اجرای مجدد پس از تکمیل در صف است':'';
    let detail=`نمادهای معتبر ۱ساعته برای یادگیری: ${Number(h.symbols||0).toLocaleString('fa-IR')} · کندل‌های معتبر پردازش‌شده: ${Number(h.candles||0).toLocaleString('fa-IR')}${throughput}${engine}${elapsed}${cache}${quota}${rescan}\n${inventoryText}`;
    if(h.error) detail=`${h.error}\n${inventoryText}`;
    put('brainHistoryDetail',detail);
    const byH=['1h','4h','24h'].map(k=>`${k}: ${Number(horizons[k]?.resolved||0).toLocaleString('fa-IR')} ارزیابی`).join(' · ');
    put('brainFeedbackDetail',`ارزیابی پیش‌بینی‌ها: ${byH} · موارد فاقد مشاهده معتبر از آمار موفقیت حذف می‌شوند.`);
    const pa=data.price_action_validation||{};
    const paStatus={starting:'در حال آماده‌سازی ارزیابی الگوها',running:'در حال ارزیابی تاریخی کندل‌ها و پرایس‌اکشن',
      completed:'ارزیابی تاریخی پرایس‌اکشن تکمیل شد',blocked:'ارزیابی پرایس‌اکشن متوقف شد',
      error:'خطا در ارزیابی پرایس‌اکشن',not_started:'ارزیابی هنوز شروع نشده'};
    const paTf=Array.isArray(pa.timeframes_available)&&pa.timeframes_available.length?`تایم‌فریم‌ها: ${pa.timeframes_available.join('، ')}`:'تایم‌فریم: '+(pa.timeframe||'در حال کشف');
    const paCounts=`${paTf} · ${Number(pa.symbols_evaluated||0).toLocaleString('fa-IR')} نماد · ${Number(pa.patterns_evaluated||0).toLocaleString('fa-IR')} گروه الگو · ${Number(pa.directional_samples||0).toLocaleString('fa-IR')} نمونه جهت‌دار`;
    const paProgress=pa.status==='running'?` · ${Number(pa.progress_pct||0).toLocaleString('fa-IR')}٪`:'';
    const paError=pa.error?` · ${String(pa.error).slice(0,160)}`:'';
    const paDescribe=x=>`${x.symbol||'—'} ${x.pattern||'—'} / ${Number(x.horizon_bars||0)} کندل: ${x.win_rate_pct==null?'—':Number(x.win_rate_pct).toLocaleString('fa-IR',{maximumFractionDigits:1})+'٪'} برد، میانگین ${x.average_directional_return_pct==null?'—':(Number(x.average_directional_return_pct)>0?'+':'')+Number(x.average_directional_return_pct).toLocaleString('fa-IR',{maximumFractionDigits:3})+'٪'}، ${Number(x.tested_samples||0)} آزمون خارج‌نمونه`;
    const paBest=Array.isArray(pa.top_patterns)?pa.top_patterns.slice(0,2).map(paDescribe).join(' | '):'';
    const paWeak=Array.isArray(pa.weak_patterns)?pa.weak_patterns.slice(0,2).map(paDescribe).join(' | '):'';
    const paDetails=paBest?` · شواهد مثبت‌تر: ${paBest} · شواهد ضعیف‌تر: ${paWeak}`:'';
    put('brainPriceActionDetail',`${paStatus[pa.status]||'وضعیت ارزیابی الگو نامشخص'} · ${paCounts}${paProgress}${paError}${paDetails} · بازده خام و بدون هزینه؛ بدون اثر بر سیگنال یا ریسک.`);
  }catch(e){
    put('scoutBrainState','گزارش موقتاً در دسترس نیست');
    put('brainServiceState','وضعیت زنده موتور مغز از API دریافت نشد');
  }
}

function initStorm(){
  if(!$('stormBanner')) return;
  const priceActionRefresh=$('brainPriceActionRefresh');
  if(priceActionRefresh) priceActionRefresh.onclick=async()=>{
    priceActionRefresh.disabled=true;
    try{
      await readApiJson(await fetch(`${API}/api/scout/learning/price-action-performance?timeframe=auto`,{method:'POST'}));
      log('ارزیابی تاریخی الگوهای کندلی و پرایس‌اکشن دوباره در پس‌زمینه شروع شد.');
      pollScoutBrainStatus();
    }catch(e){log('شروع مجدد ارزیابی پرایس‌اکشن ناموفق بود: '+e.message);}
    finally{setTimeout(()=>{priceActionRefresh.disabled=false;},2500);}
  };
  const soe = $('stormOnlyEarly');
  if(soe) soe.onchange = () => { if(stormLastData) renderStorm(stormLastData); };
  $('stormRefresh').onclick = async () => {
    $('stormRefresh').disabled = true;
    try{ await readApiJson(await fetch(`${API}/api/scout/refresh`, {method:'POST'})); log('دیده‌بان طوفان: بررسی دستی شروع شد…'); }
    catch(e){ log('شروع بررسی دستی ناموفق بود: ' + e.message); }
    setTimeout(() => $('stormRefresh').disabled = false, 4000);
  };
  $('stormClose').onclick = () => { stormDismissedAt = stormLastSeenTs; $('stormBanner').hidden = true; };
  pollStorm();
  pollScoutBrainStatus();
  refreshStormContinuousTrainingStatus();
  pollScoutFollowups();
  const notifyBtn=$('scoutFollowupNotify');
  if(notifyBtn) notifyBtn.onclick=async()=>{
    if(!window.Notification){log('مرورگر از اعلان دسکتاپ پشتیبانی نمی‌کند.');return;}
    const permission=await Notification.requestPermission();
    log(permission==='granted'?'اعلان حرکت‌های صعودی و نزولی دیرهنگام فعال شد.':'مجوز اعلان داده نشد.');
  };
  const radarOn = () => !window.ModulePower || window.ModulePower.isEnabled('stormRadar');
  setInterval(() => { if (radarOn()) pollStorm(); }, 30 * 1000);
  setInterval(() => { if (radarOn()) pollScoutFollowups(); }, 60 * 1000);
  setInterval(() => { if (radarOn()) pollScoutBrainStatus(); }, 10 * 1000);
  setInterval(() => { if (radarOn()) refreshStormContinuousTrainingStatus(); }, 30 * 1000);
}

// ---------------- V19.2: trending coins ----------------
let trendData = null;

function ensureSymbol(sym){
  sym = String(sym || '').toUpperCase();
  if(!sym) return;
  if(!(symbolsData.crypto || []).includes(sym)){
    symbolsData.crypto.push(sym);
    const og = $('symbol').querySelector('optgroup');
    if(og){ const o = document.createElement('option'); o.value = sym; o.textContent = sym; og.appendChild(o); }
  }
}

function analyzeTrend(sym){
  ensureSymbol(sym);
  $('symbol').value = sym;
  onSymbolChange();
  runAnalyze();
}

function renderTrending(){
  const list = $('trendList'), hint = $('trendHint');
  if(!list || !trendData) return;
  const mode = $('trendMode').value;
  const rows = trendData[mode] || [];
  hint.textContent = `منبع: ${trendData.source || 'Binance'} · ${trendData.universe || 0} ارز با حجم کافی (≥ ${(trendData.min_quote_volume/1e6).toFixed(0)}M USDT در ۲۴س)`;
  if(!rows.length){ list.innerHTML = '<div class="note">موردی یافت نشد.</div>'; return; }
  list.innerHTML = rows.map(r => {
    const up = r.change_pct >= 0;
    const vol = r.quote_volume >= 1e9 ? (r.quote_volume/1e9).toFixed(2)+'B' : (r.quote_volume/1e6).toFixed(0)+'M';
    return `<div class="trend-row">
      <span class="trend-sym">${esc(r.base)}</span>
      <span class="${up ? 'up' : 'down'}">${up ? '+' : ''}${Number(r.change_pct).toFixed(2)}٪</span>
      <span class="note">حجم ${esc(vol)}</span>
      <span class="trend-actions">
        <button type="button" class="trend-btn" data-act="analyze" data-sym="${esc(r.symbol)}">تحلیل سه‌گانه</button>
      </span>
    </div>`;
  }).join('');
  list.querySelectorAll('.trend-btn').forEach(b => b.onclick = () => analyzeTrend(b.dataset.sym));
}

async function loadTrending(force){
  const hint = $('trendHint');
  try{
    if(hint) hint.textContent = 'در حال دریافت…';
    const r = await fetch(`${API}/api/trending?limit=12${force ? '&refresh=1' : ''}`);
    trendData = await readApiJson(r);
    renderTrending();
  }catch(e){
    if(hint) hint.textContent = 'دریافت ارزهای ترند ناموفق بود (احتمالاً نیاز به VPN): ' + e.message;
    const list = $('trendList'); if(list) list.innerHTML = '';
  }
}

function initTrending(){
  const panel = $('trendPanel');
  if(!panel) return;
  let initialized = false;
  let refreshTimer = null;
  $('trendMode').onchange = renderTrending;
  $('trendRefresh').onclick = () => loadTrending(true);
  panel.addEventListener('toggle', () => {
    if(panel.open){
      if(!initialized){ initialized = true; loadTrending(false); }
      if(!refreshTimer) refreshTimer = setInterval(() => {
        if(panel.open) loadTrending(false);
      }, 5 * 60 * 1000);
    } else if(refreshTimer){
      clearInterval(refreshTimer);
      refreshTimer = null;
    }
  });
}

function renderAnalystReport(report){
  const body = $('analystBody');
  const engine = $('analystEngine');
  if (!body) return;
  if (!report){
    body.innerHTML = '<div class="note">پس از تحلیل، گزارش خودکار ساخته می‌شود.</div>';
    if (engine) engine.textContent = '—';
    return;
  }
  if (engine){
    const eng = String(report.engine || 'local');
    engine.textContent = eng.startsWith('glm') ? 'GLM' : 'محلی';
    engine.className = 'engine-badge ' + (eng.startsWith('glm') ? 'glm' : 'local');
  }
  const verdict = report.verdict ? `<div class="verdict-box">${esc(report.verdict)}</div>` : '';
  const sections = (report.sections || []).map(s => `
    <div class="rep-section">
      <h4>${esc(s.title)}</h4>
      <div class="rep-body">${String(s.body || '').split('\n').map(line => `<p>${esc(line)}</p>`).join('')}</div>
    </div>`).join('');
  const note = report.note ? `<div class="note rep-note">${esc(report.note)}</div>` : '';
  body.innerHTML = verdict + sections + note +
    `<div class="note rep-disclaimer">${esc(report.disclaimer || '')}</div>`;
}

async function requestDeepReport(){
  const btn = $('analystDeep');
  if (!btn) return;
  if (!lastSignal){ log('اول یک تحلیل اجرا کن، بعد گزارش عمیق بگیر.'); return; }
  const symbol = $('symbol').value, timeframe = $('tf').value;
  const limit = +($('limit').value || 1500);
  const source = $('source').value;
  const threshold = lastThreshold || parseFloat($('threshold').value);
  const strength = $('strength') ? $('strength').value : 'balanced';
  btn.disabled = true;
  const old = btn.textContent;
  btn.textContent = 'در حال ساخت گزارش عمیق…';
  const body = $('analystBody');
  if (body) body.innerHTML = '<div class="note">در حال گفتگو با GLM… معمولاً چند ثانیه طول می‌کشد.</div>';
  try {
    const r = await fetch(API + '/api/analyst/report', {
      method: 'POST', headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({symbol, timeframe, limit, source, threshold, strength, deep: true})
    });
    const d = await r.json();
    if (!r.ok){ throw new Error(d.error || 'خطا'); }
    renderAnalystReport(d.report);
    log(`گزارش عمیق ساخته شد (${(d.report && d.report.engine) || 'local'}).`);
  } catch(e){
    log('✖ گزارش عمیق: ' + e.message);
    if (body) body.innerHTML = `<div class="note">گزارش عمیق ناموفق بود: ${esc(e.message)}</div>`;
  } finally {
    btn.disabled = false;
    btn.textContent = old;
  }
}

async function loadAnalystStatus(){
  const btn = $('analystDeep');
  const hint = $('analystHint');
  if (!btn || !hint) return;
  try {
    const r = await fetch(API + '/api/analyst/status');
    const d = await r.json();
    if (d.available){ hint.textContent = 'گزارش عمیق GLM فعال است.'; }
    else { hint.textContent = d.note || 'برای گزارش عمیق، ZAI_API_KEY را در .env تنظیم کن.'; }
  } catch(e){ hint.textContent = 'وضعیت گزارش عمیق نامشخص است.'; }
}

function renderSignal(sig){
  const card = $('signalCard'), badge = $('sigBadge');
  card.className = 'sigcard ' + sig.kind.toLowerCase();
  badge.className = 'sigbadge ' + sig.kind.toLowerCase();
  const advTag = sig.advisory ? ' (مشورتی)' : '';
  if(sig.kind === 'BUY'){
    badge.textContent = '🟢 BUY / خرید' + advTag;
    $('sigPower').textContent = (sig.power*100).toFixed(0) + '%';
    $('sigPower').className = 'up';
  } else if(sig.kind === 'SELL'){
    badge.textContent = '🔴 SELL / فروش' + advTag;
    $('sigPower').textContent = (sig.power*100).toFixed(0) + '%';
    $('sigPower').className = 'down';
  } else {
    badge.textContent = '⏸ HOLD / صبر' + advTag;
    $('sigPower').textContent = (sig.power*100).toFixed(0) + '%';
    $('sigPower').className = 'neutral';
  }
  const provisional = Boolean(sig.levels_provisional || sig.kind === 'HOLD');
  $('sigEntry').textContent = fmt(sig.entry);
  $('sigTp').textContent = fmt(sig.tp);
  $('sigSl').textContent = fmt(sig.sl);
  $('sigEntryLabel').textContent = provisional ? 'قیمت مبنا' : 'ورود';
  $('sigTpLabel').textContent = provisional ? 'هدف سناریویی' : 'حد سود (TP)';
  $('sigSlLabel').textContent = provisional ? 'حد ضرر سناریویی' : 'حد ضرر (SL)';
  const list = (sig.reasons||[]).map(r => `<li class="${esc(r[0])}">${r[0]==='pos'?'✔':r[0]==='neg'?'✖':'•'} ${esc(r[1])}</li>`).join('');
  let agreeHtml = '';
  if (sig.agreement) {
    const lbl = sig.agreement === 'high' ? 'بالا ✓ (مدل‌های داخلی هم‌رأیی‌اند — قابل اعتمادتر)'
              : sig.agreement === 'medium' ? 'متوسط'
              : 'پایین ⚠ (مدل‌های داخلی اختلاف دارند — احتیاط)';
    agreeHtml = `<div class="note" style="margin-top:6px">هم‌رأیی مدل‌ها: <strong>${lbl}</strong> (انحراف: ${(sig.agreement_std||0).toFixed(3)})</div>`;
  }
  let poolHtml = '';
  if (sig.pool_consensus && sig.pool_consensus.n) {
    const pc = sig.pool_consensus;
    const dirFa = pc.consensus_dir === 'UP' ? 'صعودی' : 'نزولی';
    poolHtml = `<div class="note" style="margin-top:6px">🧠 اجماع همه آموزش‌ها: <strong>${pc.n} مدل رای دادند</strong> · تمایل ${dirFa} · P=${Number(pc.consensus_prob).toFixed(3)} · هم‌جهتی ${(pc.agreement*100).toFixed(0)}٪` +
      (pc.blend_weight ? ` · وزن ترکیب در احتمال نهایی: ${(pc.blend_weight*100).toFixed(0)}٪` : '') + `</div>`;
  }
  $('sigReason').innerHTML = `
    <div style="margin-bottom:6px"><strong>${esc(sig.reason)}</strong></div>
    ${provisional ? `<div class="note">سطوح نمایش‌داده‌شده فقط سناریوی مرجع ${sig.levels_side === 'SHORT' ? 'نزولی' : 'صعودی'} هستند و به معنی توصیه به ورود نیستند.</div>` : ''}
    <div class="note">امتیاز صعود: ${sig.bull_score.toFixed(1)} · امتیاز نزول: ${sig.bear_score.toFixed(1)} · خالص: ${sig.net_score.toFixed(1)}</div>
    ${agreeHtml}
    ${poolHtml}
    <ul>${list}</ul>
  `;
  const stLbl = {conservative:'محافظه‌کارانه', balanced:'متعادل', assertive:'جسورانه'}[sig.strength_profile] || sig.strength_profile || 'متعادل';
  const stNote = $('sigStrengthNote');
  if (stNote) {
    stNote.textContent = `قدرت سیگنال فعال: ${stLbl}` +
      (sig.strength_profile === 'assertive' ? ' (حداقل‌های اجماع پایین‌ترند؛ گیت برتری خارج‌ازنمونه همچنان فعال است)' : '') +
      (sig.brain_confirmed ? ' · تأیید مغز مرکزی ✓' : '');
  }
}

function renderIndicators(ind){
  const fields = [
    ['RSI (14)', ind.rsi_14, v => v.toFixed(1) + (v>70?' اشباع خرید':v<30?' اشباع فروش':'')],
    ['RSI (7)', ind.rsi_7, v => v.toFixed(1)],
    ['RSI (21)', ind.rsi_21, v => v.toFixed(1)],
    ['EMA 20', ind.ema_20, v => fmt(v)],
    ['EMA 50', ind.ema_50, v => fmt(v)],
    ['EMA 100', ind.ema_100, v => fmt(v)],
    ['EMA 200', ind.ema_200, v => fmt(v)],
    ['MACD خط', ind.macd_line, v => fmt(v)],
    ['MACD سیگنال', ind.macd_signal, v => fmt(v)],
    ['MACD هیستوگرام', ind.macd_hist, v => fmt(v) + (v>0?' +':v<0?' -':'')],
    ['Stochastic %K', ind.stoch_k, v => v.toFixed(1)],
    ['Stochastic %D', ind.stoch_d, v => v.toFixed(1)],
    ['Williams %R', ind.williams_r_14, v => v.toFixed(1)],
    ['CCI (20)', ind.cci_20, v => v.toFixed(1)],
    ['ATR (14)', ind.atr_14, v => fmt(v)],
    ['ATR (7)', ind.atr_7, v => fmt(v)],
    ['Bollinger %', ind.bb_pct, v => (v*100).toFixed(1) + '%'],
    ['Bollinger Width', ind.bb_width, v => v.toFixed(4)],
    ['MFI (14)', ind.mfi_14, v => v.toFixed(1)],
    ['CMF (20)', ind.cmf_20, v => v.toFixed(3)],
    ['ADX (14)', ind.adx_14, v => v.toFixed(1) + (v>25?' روند قوی':'')],
    ['+DI', ind.plus_di, v => v.toFixed(1)],
    ['-DI', ind.minus_di, v => v.toFixed(1)],
    ['Aroon Up', ind.aroon_up, v => v.toFixed(1)],
    ['Aroon Down', ind.aroon_down, v => v.toFixed(1)],
    ['Supertrend', ind.supertrend, v => v > 0 ? 'صعودی 🟢' : 'نزولی 🔴'],
    ['Ichimoku Tenkan', ind.ich_tenkan, v => fmt(v)],
    ['Ichimoku Kijun', ind.ich_kijun, v => fmt(v)],
    ['Coppock', ind.coppock, v => v.toFixed(2)],
    ['TSI', ind.tsi, v => v.toFixed(2)],
    ['Ultimate Osc', ind.uo, v => v.toFixed(1)],
    ['OBV', ind.obv, v => fmt(v)],
    ['Force Index', ind.force_index_13, v => fmt(v)],
  ];
  const rows = fields.filter(f => f[1] != null && !isNaN(f[1]))
    .map(f => `<tr><td>${f[0]}</td><td>${f[2](f[1])}</td></tr>`);
  $('indicators').innerHTML = '<tbody>' + (rows.length ? rows.join('') : '<tr><td class="note">داده‌ای موجود نیست</td></tr>') + '</tbody>';
}

function renderHistory(hist){
  const tb = $('sigHistory');
  if(!hist.length){
    tb.innerHTML = '<tr><td colspan="8" class="note">در بازه فعلی سیگنال تأییدشده‌ای ثبت نشد.</td></tr>';
    return;
  }
  tb.innerHTML = hist.map((h,i) => {
    const t = new Date(h.ts).toLocaleString('fa-IR', {month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit'});
    const cls = h.kind === 'BUY' ? 'buy' : 'sell';
    const resCls = h.result === 'win' ? 'win' : h.result === 'loss' ? 'loss'
                 : h.result === 'ambiguous' ? 'neutral' : 'open';
    const resTxt = h.result === 'win' ? 'برد ✔' : h.result === 'loss' ? 'باخت ✖'
                 : h.result === 'ambiguous' ? 'مبهم ~' : 'باز';
    const ret = (h.result === 'open' || h.result === 'ambiguous')
      ? '—' : (h.ret_pct>=0?'+':'') + h.ret_pct.toFixed(2) + '%';
    return `<tr>
      <td>${i+1}</td>
      <td>${t}</td>
      <td class="${cls}">${h.kind}</td>
      <td>${fmt(h.entry)}</td>
      <td class="up">${fmt(h.tp)}</td>
      <td class="down">${fmt(h.sl)}</td>
      <td class="${resCls}" title="مبهم: در یک کندل هم حد سود و هم حد ضرر لمس شده — ترتیب برخورد از OHLC معلوم نیست">${resTxt}</td>
      <td class="${resCls}">${ret}</td>
    </tr>`;
  }).join('');
}

// ============ Chart (TradingView Lightweight Charts) ============
let tvChart = null;
let tvCandleSeries = null;
let tvVolumeSeries = null;
let tvEma20 = null;
let tvEma50 = null;
let tvMarkers = [];
// V20: precision, analysis price lines, manual trendlines, OHLC hover legend
let tvPriceLines = [];
let tvTrendLines = [];
let tvDrawing = false;
let tvDrawPoint1 = null;
let tvChartTimes = [];
let tvLastPrecision = 2;
let tvDrawCtx = null;

function emaSeries(values, period){
  const k=2/(period+1), out=[]; let prev=null;
  values.forEach(value=>{ const v=Number(value); prev=prev==null?v:(v*k+prev*(1-k)); out.push(prev); });
  return out;
}

function toUnix(ts){
  const n = Number(ts);
  if(!Number.isFinite(n)) return null;
  return n > 1e12 ? Math.floor(n/1000) : Math.floor(n);
}

function destroyTvChart(){
  if(tvChart){
    try{ tvChart.remove(); }catch(_){}
  }
  tvChart = null; tvCandleSeries = null; tvVolumeSeries = null; tvEma20 = null; tvEma50 = null;
  tvPriceLines = []; tvTrendLines = []; tvDrawing = false; tvDrawPoint1 = null; tvChartTimes = [];
}

function ensureTvChart(){
  const el = $('tvChart');
  if(!el) return null;
  if(tvChart) return tvChart;
  if(typeof LightweightCharts === 'undefined'){
    el.innerHTML = '<div class="note" style="padding:20px">کتابخانه نمودار بارگذاری نشد. اتصال اینترنت را بررسی کن.</div>';
    return null;
  }
  tvChart = LightweightCharts.createChart(el, {
    layout: {
      background: { type: 'solid', color: '#091321' },
      textColor: '#a8bad2',
      fontFamily: 'Tahoma, Vazirmatn, sans-serif',
    },
    grid: {
      vertLines: { color: 'rgba(94,121,155,.12)', style: 2 },
      horzLines: { color: 'rgba(94,121,155,.16)', style: 2 },
    },
    crosshair: {
      mode: LightweightCharts.CrosshairMode.Normal,
      vertLine: { color: 'rgba(85,214,232,.55)', width: 1, style: 2, labelBackgroundColor: '#1a2a3d' },
      horzLine: { color: 'rgba(85,214,232,.55)', width: 1, style: 2, labelBackgroundColor: '#1a2a3d' },
    },
    rightPriceScale: {
      borderColor: 'rgba(94,121,155,.35)',
      scaleMargins: { top: 0.10, bottom: 0.24 },
      minimumWidth: 72,
      entireTextOnly: true,
    },
    timeScale: {
      borderColor: 'rgba(94,121,155,.35)',
      timeVisible: true,
      secondsVisible: false,
      rightOffset: 7,
      barSpacing: 8,
      minBarSpacing: 3,
      fixLeftEdge: true,
      lockVisibleTimeRangeOnResize: true,
      tickMarkFormatter: (time) => {
        if (typeof time === 'number') { const d = new Date(time * 1000); return d.toLocaleString('fa-IR', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' }); }
        return '';
      },
    },
    handleScroll: { mouseWheel: true, pressedMouseMove: true, horzTouchDrag: true, vertTouchDrag: true },
    handleScale: { axisPressedMouseMove: true, mouseWheel: true, pinch: true },
  });
  tvCandleSeries = tvChart.addCandlestickSeries({
    upColor: '#16c79a', downColor: '#f05d75',
    borderUpColor: '#16c79a', borderDownColor: '#f05d75',
    wickUpColor: '#16c79a', wickDownColor: '#f05d75',
    lastValueVisible: true, priceLineVisible: true,
  });
  tvVolumeSeries = tvChart.addHistogramSeries({
    priceFormat: { type: 'volume' },
    priceScaleId: '',
    scaleMargins: { top: 0.82, bottom: 0 },
  });
  tvEma20 = tvChart.addLineSeries({ color: '#f2bd63', lineWidth: 2, priceScaleId: 'right', lastValueVisible: false, priceLineVisible: false, crosshairMarkerVisible: false });
  tvEma50 = tvChart.addLineSeries({ color: '#91a4ff', lineWidth: 2, priceScaleId: 'right', lastValueVisible: false, priceLineVisible: false, crosshairMarkerVisible: false });
  // V20: manual trendline drawing + OHLC hover legend
  tvChart.subscribeClick(onChartClick);
  tvChart.subscribeCrosshairMove(updateOhlcLegend);
  const resizeChart = ()=>{
    if(!tvChart || !el) return;
    tvChart.applyOptions({ width: el.clientWidth, height: Math.max(360, el.clientHeight || 460) });
  };
  if(typeof ResizeObserver !== 'undefined'){
    const ro = new ResizeObserver(resizeChart);
    ro.observe(el);
  } else {
    window.addEventListener('resize', resizeChart);
  }
  resizeChart();
  return tvChart;
}

function setupChartInteractions(){
  // Lightweight Charts handles crosshair, zoom, pan natively.
  ensureTvChart();
}

function formatChartStat(value){
  const n = Number(value);
  if(!Number.isFinite(n)) return '—';
  return n.toLocaleString('en-US',{maximumFractionDigits: pricePrecisionFor([n]), minimumFractionDigits: 0});
}
function updateChartQuickStats(candles){
  if(!candles || !candles.length) return;
  const last = candles[candles.length-1];
  const prev = candles.length > 1 ? candles[candles.length-2] : null;
  const change = prev && Number(prev.close) ? ((last.close-prev.close)/prev.close)*100 : null;
  const high = Math.max(...candles.map(c=>Number(c.high)).filter(Number.isFinite));
  const low = Math.min(...candles.map(c=>Number(c.low)).filter(Number.isFinite));
  const put=(id,value,cls='')=>{const el=$(id);if(el){el.textContent=value;el.className=cls;}};
  put('chartStatPrice',formatChartStat(last.close));
  put('chartStatChange',change==null?'—':`${change>=0?'+':''}${change.toFixed(2)}٪`,change==null?'':change>=0?'up':'down');
  put('chartStatHigh',formatChartStat(high));
  put('chartStatLow',formatChartStat(low));
  put('chartStatVolume',Number(last.volume||0).toLocaleString('en-US',{maximumFractionDigits:2}));
}

function drawChart(){
  if(!lastCandles || !lastCandles.length) return;
  const chart = ensureTvChart();
  if(!chart || !tvCandleSeries) return;

  const requested = Number($('chartRange')?.value || 100);
  const arr = lastCandles.slice(-Math.min(requested, lastCandles.length));
  if(!arr.length) return;

  const candles = [];
  const volumes = [];
  const closes = [];
  arr.forEach(c=>{
    const t = toUnix(c.t);
    if(t == null) return;
    const o=+c.o, h=+c.h, l=+c.l, cl=+c.c, v=+c.v||0;
    candles.push({ time: t, open: o, high: h, low: l, close: cl, volume: v });
    volumes.push({ time: t, value: v, color: cl >= o ? 'rgba(32,201,151,.35)' : 'rgba(255,101,122,.35)' });
    closes.push(cl);
  });
  if(!candles.length) return;

  // V20: full decimal precision — give every price series enough digits based on
  // the smallest price magnitude on screen (fixes truncated decimals).
  const prec = pricePrecisionFor([...closes, ...candles.map(c=>c.high), ...candles.map(c=>c.low)]);
  tvLastPrecision = prec;
  const pf = { type: 'price', precision: prec, minMove: Math.pow(10, -prec) };
  tvCandleSeries.applyOptions({ priceFormat: pf });
  tvEma20.applyOptions({ priceFormat: pf });
  tvEma50.applyOptions({ priceFormat: pf });

  tvCandleSeries.setData(candles);
  tvVolumeSeries.setData(volumes);

  tvChartTimes = candles.map(c=>c.time);
  updateChartQuickStats(candles);
  // V20: trendlines belong to a market — clear them when symbol/timeframe changes
  const drawCtx = ($('symbol')?.value||'') + '|' + ($('chartTf')?.value||'');
  if(tvDrawCtx && tvDrawCtx !== drawCtx && tvTrendLines.length){
    tvTrendLines.forEach(s=>{ try{ tvChart.removeSeries(s); }catch(_){}});
    tvTrendLines = [];
    log('خطوط روند به‌خاطر تغییر بازار پاک شدند.');
  }
  tvDrawCtx = drawCtx;

  const e20 = emaSeries(closes, 20);
  const e50 = emaSeries(closes, 50);
  tvEma20.setData(candles.map((c,i)=>({ time: c.time, value: e20[i] })));
  tvEma50.setData(candles.map((c,i)=>({ time: c.time, value: e50[i] })));

  // Signal markers from history
  const markers = [];
  const tsMap = new Map(candles.map((c,i)=>[c.time, i]));
  (lastHistory||[]).forEach(h=>{
    const t = toUnix(h.ts);
    if(t == null || !tsMap.has(t)) return;
    const buy = h.kind === 'BUY';
    markers.push({
      time: t,
      position: buy ? 'belowBar' : 'aboveBar',
      color: buy ? '#20c997' : '#ff657a',
      shape: buy ? 'arrowUp' : 'arrowDown',
      text: buy ? 'خرید' : 'فروش',
    });
  });
  // Current signal
  const sig = lastSignal || {};
  if(sig.kind === 'BUY' || sig.kind === 'SELL'){
    const lastT = candles[candles.length-1].time;
    markers.push({
      time: lastT,
      position: sig.kind === 'BUY' ? 'belowBar' : 'aboveBar',
      color: sig.kind === 'BUY' ? '#20c997' : '#ff657a',
      shape: sig.kind === 'BUY' ? 'arrowUp' : 'arrowDown',
      text: sig.kind === 'BUY' ? 'سیگنال خرید' : 'سیگنال فروش',
    });
  }
  markers.sort((a,b)=> a.time - b.time);
  tvCandleSeries.setMarkers(markers);

  // V24: Professor SMC zones (OB / FVG / POC / Swing H/L) + multi-pane options
  if (typeof chart.setChartOptions === 'function') chart.setChartOptions(chartOverlayState);
  if (typeof chart.setSmartOverlays === 'function') chart.setSmartOverlays(lastTechnicalBrain?.smc_overlay || null);

  // V20/V24: نتیجه تحلیل روی نمودار — خطوط افقی ورود/TP1/TP2/TP3/SL/ابطال + نشانگرها
  clearTvPriceLines();
  addSignalPriceLines(sig);

  chart.timeScale().fitContent();

  const sub = $('chartSubtitle');
  const tf = $('chartTf')?.value || $('tf')?.value || '';
  const pUp = Number(lastProb || 0.5);
  if(sub){
    sub.textContent = `${$('symbol')?.value||''} · ${tf} · ${candles.length} کندل · احتمال صعود ${(pUp*100).toFixed(1)}٪ · احتمال نزول ${((1-pUp)*100).toFixed(1)}٪`;
  }
  const foot = $('chartFootnote');
  const isTrade = sig && (sig.kind === 'BUY' || sig.kind === 'SELL');
  if(foot){
    foot.textContent = isTrade
      ? `سیگنال ${sig.kind} فعال است؛ خطوط ورود/TP1/TP2/TP3/SL و نواحی SMC پروفسور رسم شدند. اسکرول برای زوم، درگ برای جابه‌جایی، دابل‌کلیک برای ریست.`
      : 'نمودار چندپنله نهادی (EMA 9/20/50/200 · ابر بولینگر · VWAP · SMC · RSI/MACD) · اسکرول برای زوم و درگ برای جابه‌جایی.';
  }
  updateChartSigOverlay();
}

// ---------- V20: precision, analysis price lines, trendline tool, OHLC legend ----------
function pricePrecisionFor(values){
  let min = Infinity;
  for(const v of values){
    const x = Math.abs(Number(v));
    if(x > 0 && isFinite(x) && x < min) min = x;
  }
  if(!isFinite(min)) return 2;
  let p = 2;
  if(min >= 100) p = 2;
  else if(min >= 10) p = 3;
  else if(min >= 1) p = 4;
  else if(min >= 0.01) p = 6;
  else if(min >= 0.0001) p = 8;
  else p = 10;
  return Math.min(p, 10);
}

function clearTvPriceLines(){
  if(!tvCandleSeries) return;
  tvPriceLines.forEach(l=>{ try{ tvCandleSeries.removePriceLine(l); }catch(_){}});
  tvPriceLines = [];
}

function addSignalPriceLines(sig){
  if(!tvCandleSeries || !sig) return;
  const mk = (price, color, title) => {
    const v = Number(price);
    if(price == null || !isFinite(v) || v <= 0) return;
    tvPriceLines.push(tvCandleSeries.createPriceLine({
      price: v, color, lineWidth: 1, lineStyle: 2,
      axisLabelVisible: true, title,
    }));
  };
  const isTrade = sig.kind === 'BUY' || sig.kind === 'SELL';
  const tp = lastTechnicalBrain?.trade_plan || null;
  if(isTrade){
    mk(sig.entry, '#38bdf8', 'ورود');
    mk(tp?.tp1 || sig.tp, '#22c55e', 'TP1');
    if (tp?.tp2) mk(tp.tp2, '#10b981', 'TP2');
    if (tp?.tp3) mk(tp.tp3, '#34d399', 'TP3');
    mk(sig.sl || tp?.sl, '#f43f5e', 'SL');
    const inv = sig.scenario ? sig.scenario.invalidation : null;
    mk(inv, '#f59e0b', 'ابطال');
  } else if(tp && tp.tp1 && tp.sl) {
    mk(tp.entry, '#38bdf8', 'ورود پیشنهادی');
    mk(tp.tp1, '#22c55e', 'TP1');
    mk(tp.tp2, '#10b981', 'TP2');
    mk(tp.sl, '#f43f5e', 'SL');
  } else if(sig.entry != null){
    mk(sig.entry, 'rgba(143,162,189,.85)', 'مبنای قیمت');
  }
}

function updateChartSigOverlay(){
  const el = $('chartSigOverlay');
  if(!el) return;
  const sig = lastSignal;
  if(!sig || !lastCandles.length){ el.hidden = true; return; }
  const isTrade = sig.kind === 'BUY' || sig.kind === 'SELL';
  const cls = sig.kind === 'BUY' ? 'buy' : sig.kind === 'SELL' ? 'sell' : 'hold';
  const rr = (sig.scenario && sig.scenario.reward_risk != null) ? Number(sig.scenario.reward_risk).toFixed(2) : null;
  const pUp = Number(lastProb || 0.5);
  el.innerHTML =
    `<span class="cs-badge ${cls}">${sig.kind === 'BUY' ? '🟢 BUY' : sig.kind === 'SELL' ? '🔴 SELL' : '⏸ HOLD'} · قدرت ${(Number(sig.power||0)*100).toFixed(0)}٪</span>` +
    `<span class="cs-chip">احتمال صعود ${(pUp*100).toFixed(1)}٪</span>` +
    `<span class="cs-chip">ورود ${fmt(sig.entry)}</span>` +
    (isTrade
      ? `<span class="cs-chip tp">TP ${fmt(sig.tp)}</span><span class="cs-chip sl">SL ${fmt(sig.sl)}</span>` +
        (rr ? `<span class="cs-chip">پاداش/ریسک ${rr}</span>` : '')
      : '');
  el.hidden = false;
}

function toggleTrendDraw(){
  tvDrawing = !tvDrawing;
  tvDrawPoint1 = null;
  const btn = $('trendDraw');
  if(btn) btn.classList.toggle('active', tvDrawing);
  const stage = $('chartStage');
  if(stage) stage.classList.toggle('drawing', tvDrawing);
  const foot = $('chartFootnote');
  if(foot) foot.textContent = tvDrawing
    ? '📈 حالت خط روند فعال — دو نقطه کلیک کن؛ خط تا ۶ کندل بعد از لبه راست امتداد می‌یابد. (خروج با همان دکمه)'
    : 'زوم با اسکرول · درگ برای جابه‌جایی · کراس‌هیر فعال · دکمه «خط روند» برای رسم خط دستی.';
  log(tvDrawing ? '📈 حالت خط روند فعال شد: نقطه اول و دوم را روی نمودار کلیک کن. (خروج: دوباره دکمه را بزن)'
                : 'حالت خط روند خاموش شد.');
}

function undoLastTrendLine(){
  const s = tvTrendLines.pop();
  if(!s){ log('خطی برای حذف نیست.'); return; }
  try{ tvChart.removeSeries(s); log('آخرین خط روند حذف شد.'); }catch(_){}
}

function clearTrendLines(){
  if(!tvTrendLines.length){ log('خطی برای پاک‌کردن نیست.'); return; }
  tvTrendLines.forEach(s=>{ try{ tvChart.removeSeries(s); }catch(_){}});
  tvTrendLines = [];
  log('همه خطوط روند پاک شدند.');
}

function snapTimeToBars(t){
  const times = tvChartTimes;
  if(!times || !times.length || t == null || !isFinite(t)) return t;
  const first = times[0], last = times[times.length-1];
  const dt = times.length > 1 ? (last - first) / (times.length - 1) : 3600;
  if(t >= last) return last + Math.max(1, Math.round((t - last) / dt)) * dt;
  if(t <= first) return first;
  const k = Math.round((t - first) / dt);
  return Math.max(first, Math.min(last, first + k * dt));
}

function onChartClick(param){
  if(!tvDrawing || !tvCandleSeries || !param || !param.point) return;
  const price = tvCandleSeries.coordinateToPrice(param.point.y);
  let t = (typeof param.time === 'number') ? param.time : tvChart.timeScale().coordinateToTime(param.point.x);
  if(price == null || !isFinite(price) || t == null || !isFinite(t)) return;
  t = snapTimeToBars(Math.floor(t));
  if(tvDrawPoint1 == null){
    tvDrawPoint1 = { t, price };
    log(`نقطه اول ثبت شد: ${fmt(price)} — حالا نقطه دوم را کلیک کن.`);
    return;
  }
  const p1 = tvDrawPoint1;
  tvDrawPoint1 = null;
  if(Math.abs(t - p1.t) < 1){ tvDrawPoint1 = { t, price }; return; }
  drawTrendLine(p1, { t, price });
}

function drawTrendLine(a, b){
  let t1 = a.t, p1 = a.price, t2 = b.t, p2 = b.price;
  if(t1 > t2){ [t1, p1, t2, p2] = [t2, p2, t1, p1]; }
  const prec = tvLastPrecision || 2;
  const times = tvChartTimes;
  const lastT = times.length ? times[times.length-1] : t2;
  const firstT = times.length ? times[0] : t1;
  const dt = times.length > 1 ? (lastT - firstT) / (times.length - 1) : 3600;
  const t3 = t2 + Math.max(1, Math.round((lastT - t2) / dt) + 6) * dt;   // امتداد تا ۶ کندل بعد از لبه راست
  const slope = (p2 - p1) / (t2 - t1);
  const s = tvChart.addLineSeries({
    color: '#f4bd60', lineWidth: 1, lineStyle: 0,
    priceLineVisible: false, lastValueVisible: false, crosshairMarkerVisible: false,
    priceFormat: { type: 'price', precision: prec, minMove: Math.pow(10, -prec) },
  });
  s.setData([{ time: t1, value: p1 }, { time: t3, value: p1 + slope * (t3 - t1) }]);
  tvTrendLines.push(s);
  log(`📈 خط روند کشیده شد (${fmt(p1)} → ${fmt(p2)}).`);
}

function updateOhlcLegend(param){
  const el = $('ohlcLegend');
  if(!el) return;
  if(!param || param.time == null || !tvCandleSeries){ el.innerHTML = ''; return; }
  const bar = param.seriesData ? param.seriesData.get(tvCandleSeries) : null;
  if(!bar){ el.innerHTML = ''; return; }
  const vol = (param.seriesData && tvVolumeSeries) ? param.seriesData.get(tvVolumeSeries) : null;
  const chg = bar.open ? (bar.close - bar.open) / bar.open * 100 : 0;
  const cls = chg >= 0 ? 'up' : 'down';
  el.innerHTML =
    `<span>O <b>${fmt(bar.open)}</b></span>` +
    `<span>H <b class="up">${fmt(bar.high)}</b></span>` +
    `<span>L <b class="down">${fmt(bar.low)}</b></span>` +
    `<span>C <b class="${cls}">${fmt(bar.close)}</b></span>` +
    `<span class="${cls}">${chg >= 0 ? '+' : ''}${chg.toFixed(2)}٪</span>` +
    (vol ? `<span>حجم <b>${fmtCompact(vol.value)}</b></span>` : '');
}

// Start
window.addEventListener('DOMContentLoaded', init);


// v6: news and macro-event monitor
let newsPollTimer = null;
async function pollNews(){
  const symbolEl=document.getElementById('symbol');
  const symbol=(symbolEl && symbolEl.value) || 'BTCUSDT';
  try{const response=await fetch(`${API}/api/news/impact?symbol=${encodeURIComponent(symbol)}`);
    if(!response.ok)throw new Error(`HTTP ${response.status}`); renderNewsAlert(await response.json());
  }catch(err){const body=document.getElementById('newsBody');if(body)body.textContent='دریافت اخبار موقتاً ناموفق است؛ فیلتر خبری غیرفعال نشده اما داده تازه نداریم.';}
}
function renderNewsAlert(data){
  const panel=document.getElementById('newsPanel'),dot=document.getElementById('newsDot'),body=document.getElementById('newsBody'),updated=document.getElementById('newsUpdated');
  if(!panel||!dot||!body)return; const danger=!!data.block_trading;
  panel.classList.toggle('danger',danger);dot.className='news-dot '+(danger?'danger':'ok');
  if(updated)updated.textContent=new Date().toLocaleTimeString('fa-IR');
  body.replaceChildren();
  const add=(tag,label,text,url)=>{
    const row=document.createElement('div'); row.className='news-item';
    const badge=document.createElement('span'); badge.className='tag '+tag; badge.textContent=label;
    const content=document.createElement(url?'a':'span');
    content.textContent=text;
    if(url){ content.href=url; content.target='_blank'; content.rel='noopener'; content.className='news-link'; }
    row.append(badge,content); body.append(row);
  };
  if(data.alert_text) add('high','هشدار',data.alert_text);
  (data.macro_events||[]).slice(0,6).forEach(e=>{
    const m=Number(e.minutes_away);
    const title = e.title_fa || e.title || 'رویداد اقتصادی';
    add('high','اقتصادی',`${title} (${e.currency||'USD'}) — ${m>=0?`${m} دقیقه دیگر`:`${Math.abs(m)} دقیقه پیش`}`);
  });
  const sent=data.sentiment||{};
  if(sent.label) add(sent.label==='bullish'?'bull':sent.label==='bearish'?'bear':'neutral','احساسات',`${data.asset||''}: ${sent.label_fa || 'خنثی'} (${Number(sent.score||0).toFixed(2)})`);
  (data.breaking||[]).slice(0,6).forEach(a=>{
    const fa = (a.title_fa||'').trim();
    const en = (a.title||'').trim();
    let text = fa;
    if(!text || text.includes('موقتاً در دسترس نیست') || text.includes('عنوانی برای ترجمه')) text = en || 'خبر بدون عنوان';
    else if(en && fa !== en && !fa.includes(en.slice(0,12))) text = fa + (en ? ` · ${en}` : '');
    add('neutral','خبر', text, a.url || null);
  });
  if(data.fear_greed) add('neutral','ترس/طمع',`${data.fear_greed.classification_fa || data.fear_greed.classification || 'خنثی'} (${data.fear_greed.value}/100)`);
  const st = data.sources_status || {};
  const srcParts = [];
  if(st.coindesk_rss) srcParts.push('CoinDesk');
  if(st.fear_greed) srcParts.push('Fear&Greed');
  if(st.macro_calendar) srcParts.push('تقویم اقتصادی');
  if(srcParts.length) add('neutral','منابع', srcParts.join(' · '));
  const genesis=data.genesis_news_context || {};
  if(genesis.scope === 'NEWS_PANEL_ONLY'){
    const count=Number(genesis.article_count || 0);
    const detail=genesis.news_packet_ready
      ? `بستهٔ خبری برای Genesis ثبت شد (${count} خبر دارای زمان و شناسهٔ منبع). این فقط ورودی خبری است؛ زنجیرهٔ کامل درس‌های ۱ تا ۶۴ هنوز تأیید نشده است.`
      : 'ممیزی ورودی خبر Genesis کامل نیست؛ تازگی یا شناسهٔ یکی از منابع نیازمند بررسی است. هیچ احساسات یا سیگنال خبری ساخته نشد.';
    add('neutral','Genesis · اخبار',detail);
  }
  if(!body.children.length) body.textContent='هشدار فعالی گزارش نشده است. دکمه ↻ را بزن یا چند لحظه صبر کن.';
}

// V22.1 P5: lightweight, read-only observability and experiment performance view.
async function refreshPerformanceCenter(){
  const summary=document.getElementById('performanceSummary');
  const list=document.getElementById('performanceExperiments');
  if(!summary||!list)return;
  summary.textContent='در حال دریافت وضعیت…'; list.textContent='';
  try{
    const [h,p]=await Promise.all([
      fetch(`${API}/api/observability/health`).then(r=>{if(!r.ok)throw new Error('health');return r.json()}),
      fetch(`${API}/api/performance/center`).then(r=>{if(!r.ok)throw new Error('performance');return r.json()})
    ]);
    const free=h.storage?.free_bytes;
    const freeText=Number.isFinite(free)?`${(free/1024/1024/1024).toFixed(1)} GB`:'نامشخص';
    summary.textContent=`وضعیت: ${h.status==='ok'?'سالم':'نیازمند بررسی'} · آموزش: ${h.training?.running?'در حال اجرا':'متوقف'} · مدل‌ها: ${h.models?.count??0} · فضای آزاد: ${freeText} · رویدادهای خطا در نمونه اخیر: ${h.events?.error_events_sampled??0}`;
    const items=p.recent_experiments||[];
    list.textContent=`آزمایش‌ها: ${p.total_experiments_started??0} شروع · ${p.total_experiments_finished??0} پایان · ${p.negative_results_count??0} نتیجه منفی/ناموفق`;
    if(items.length){
      const ul=document.createElement('ul'); ul.style.paddingRight='20px';
      items.slice(0,8).forEach(x=>{const li=document.createElement('li');const metric=Object.entries(x.metrics||{}).slice(0,3).map(([k,v])=>`${k}: ${typeof v==='number'?v.toFixed(3):String(v)}`).join(' · ');li.textContent=`${x.symbol||'—'} ${x.timeframe||''} · ${x.status||'—'} · ${metric}`;ul.append(li)});
      list.append(ul);
    }
    const note=document.createElement('div');note.className='note';note.textContent=p.note||'اطلاعات عملکردی صرفاً توصیفی است.';list.append(note);
  }catch(e){summary.textContent='مرکز پایش فعلاً در دسترس نیست؛ اتصال API را بررسی کنید.';}
}
document.addEventListener('DOMContentLoaded',()=>{
  const btn=document.getElementById('refreshPerformance');
  if(btn)btn.addEventListener('click',refreshPerformanceCenter);
  refreshPerformanceCenter();
});

// V22.6: public new-listing discovery with explicit cold-start / risk labels.
async function refreshNewListings(){
  const box=document.getElementById('newListingList'), meta=document.getElementById('newListingMeta');
  if(!box||!meta)return;
  meta.textContent='در حال جستجو در صرافی‌ها…'; box.textContent='';
  try{
    const r=await fetch(`${API}/api/scout/new-listings?days=30&limit=30`);
    if(!r.ok)throw new Error('منابع در دسترس نیستند');
    const d=await r.json(); const items=d.items||[];
    meta.textContent=`${d.count||0} مورد · ${d.source_ok_count||0} منبع پاسخ‌گو`;
    if(!items.length){box.textContent='در این بررسی، ارز تازه‌وارد با زمان فهرست‌شدن قابل تأیید پیدا نشد.';return;}
    items.forEach(x=>{
      const row=document.createElement('div');row.className='storm-row';
      const age=x.age_days==null?'سن نامشخص':`${x.age_days} روز`;
      const vol=Number(x.quote_volume||0);
      const risk=x.risk==='very_high'?'ریسک بسیار بالا':'ریسک بالا';
      const status=x.status==='cold_start_watch'?'قابل پایش اولیه':x.status==='thin_market'?'نقدشوندگی ناکافی':x.status==='age_unknown'?'زمان لیست نامشخص':'خارج از بازه';
      const label=document.createElement('span');
      label.textContent=`${x.exchange} · ${x.symbol} · ${age} · حجم ۲۴س: ${vol.toLocaleString('en-US',{maximumFractionDigits:0})} USDT · ${risk} · ${status} — ${x.advice}`;
      const analyze=document.createElement('button'); analyze.type='button'; analyze.className='learn'; analyze.textContent='تحلیل سریع';
      analyze.addEventListener('click',()=>analyzeNewListing(x, row, analyze));
      const walls=document.createElement('button'); walls.type='button'; walls.className='learn'; walls.textContent='پایش دیوارها';
      walls.addEventListener('click',()=>monitorNewListingWalls(x,row,walls));
      row.append(label, analyze, walls); box.append(row);
    });
  }catch(e){meta.textContent='خطا در دریافت اطلاعات';box.textContent='اتصال منابع عمومی برقرار نشد؛ بعداً دوباره تلاش کن.';}
}


async function monitorNewListingWalls(item, row, button){
  button.disabled=true; button.textContent='در حال بررسی دفتر…';
  try{
    const q=new URLSearchParams({exchange:item.exchange,symbol:item.symbol,levels:'20'});
    const r=await fetch(`${API}/api/scout/new-listings/walls?${q}`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({exchange:item.exchange,symbol:item.symbol,levels:20})});
    const d=await r.json(); if(!r.ok)throw new Error(d.error||d.status||'دفتر سفارش در دسترس نیست');
    const prior=row.querySelector('.wall-watch-result'); if(prior)prior.remove();
    const panel=document.createElement('div');panel.className='note wall-watch-result';
    const c=d.wall_counts||{};
    panel.textContent=`وضعیت دفتر: ${d.status} · دیوار جدید: ${c.appeared||0} · پایدار در snapshot: ${c.persisted||0} · ناپدیدشده: ${c.disappeared||0} · ${d.warning||'تغییر دیوارها به‌تنهایی جهت بازار را اثبات نمی‌کند.'}`;
    row.append(panel);
  }catch(e){button.textContent='خطا؛ تلاش مجدد';}
  finally{button.disabled=false;if(button.textContent==='در حال بررسی دفتر…')button.textContent='پایش دیوارها';}
}

async function analyzeNewListing(item, row, button){
  button.disabled=true; button.textContent='در حال تحلیل…';
  try{
    const q=new URLSearchParams({exchange:item.exchange,symbol:item.symbol,base:item.base||'',quote:item.quote||'USDT'});
    const r=await fetch(`${API}/api/scout/new-listings/analyze?${q}`);
    const d=await r.json(); if(!r.ok)throw new Error(d.error||'تحلیل ناموفق بود');
    const panel=document.createElement('div'); panel.className='note';
    const lines=(d.analyses||[]).map(a=>`${a.timeframe}: ${a.status==='analysis_ready'?`${a.trend} · بازده ۲۰ کندل ${a.return_20_bars_pct}% · ATR ${a.atr14_pct}%`:'داده ناکافی'}`);
    panel.textContent=`وضعیت: ${d.status} · هویت قرارداد: ${d.identity_status||'تأییدنشده'} · ${lines.join(' | ')} · ${d.advice}`;
    const prior=row.querySelector('.cold-start-result'); if(prior)prior.remove(); panel.classList.add('cold-start-result'); row.append(panel);
  }catch(e){button.textContent='خطا؛ تلاش مجدد';}
  finally{button.disabled=false; if(button.textContent==='در حال تحلیل…')button.textContent='تحلیل سریع';}
}

// V22.7.8: New Listings is a truly on-demand panel; no startup fetch/open.
document.addEventListener('DOMContentLoaded',()=>{
  const panel=document.getElementById('newListingPanel');
  const nav=document.querySelector('.side-link[data-section="newListingPanel"]');
  const refresh=document.getElementById('newListingRefresh');
  const close=document.getElementById('newListingClose');
  if(!panel)return;
  const setClosed=()=>{
    panel.hidden=true; panel.setAttribute('aria-hidden','true'); panel.style.display='none';
    if(nav){nav.classList.remove('active');nav.setAttribute('aria-expanded','false');}
  };
  const openPanel=(event)=>{
    if(event)event.preventDefault();
    panel.hidden=false; panel.setAttribute('aria-hidden','false'); panel.style.display='';
    if(nav){nav.classList.add('active');nav.setAttribute('aria-expanded','true');}
    panel.scrollIntoView({behavior:'smooth',block:'start'});
    refreshNewListings();
  };
  const closePanel=(event)=>{if(event)event.preventDefault();setClosed();};
  // Force closed even if an old browser session retained #newListingPanel.
  setClosed();
  if(window.location.hash==='#newListingPanel'){
    history.replaceState(null,'',window.location.pathname+window.location.search);
  }
  if(nav)nav.addEventListener('click',event=>{
    event.preventDefault();
    if(panel.hidden || panel.style.display==='none')openPanel();else closePanel();
  });
  if(refresh)refresh.addEventListener('click',()=>refreshNewListings());
  if(close)close.addEventListener('click',closePanel);

  // Blob-based download for ZIP & docs so sandboxed preview iframes don't fail direct attachment navigations
  document.querySelectorAll('[data-blob-download]').forEach(el => {
    el.addEventListener('click', async event => {
      event.preventDefault();
      const href = el.getAttribute('href');
      const filename = el.getAttribute('data-blob-download') || el.getAttribute('download') || 'download.zip';
      const oldHtml = el.innerHTML;
      try {
        el.style.pointerEvents = 'none';
        el.textContent = '⏳ در حال آماده‌سازی…';
        setStatus('⏳ در حال آماده‌سازی فایل دانلود…');
        const resp = await fetch(`${API}${href}`, { cache: 'no-store' });
        if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
        const blob = await resp.blob();
        if (!blob || !blob.size) throw new Error('فایل دریافتی خالی بود');
        const blobUrl = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = blobUrl;
        a.download = filename;
        a.style.display = 'none';
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(blobUrl), 15000);
        setStatus(`✓ دانلود ${filename} ارسال شد`);
        log(`دانلود ${filename} (${(blob.size / 1024).toFixed(0)} KB) شروع شد. اگر مرورگر در پیش‌نمایش AI Studio اجازه دانلود نداد، از دکمه Download app در نوار بالای AI Studio یا Open in new tab استفاده کنید.`);
      } catch (err) {
        setStatus('⚠ خطا در دانلود داخل پیش‌نمایش', 'err');
        log(`دانلود مستقیم مسدود شد (${err?.message || err}). برای دانلود مطمئن، از آیکون Download app در نوار بالای خود AI Studio یا باز کردن صفحه در تب جدید استفاده کنید.`);
      } finally {
        el.style.pointerEvents = '';
        el.innerHTML = oldHtml;
      }
    });
  });
});
