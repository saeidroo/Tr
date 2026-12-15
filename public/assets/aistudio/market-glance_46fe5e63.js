/* V23.0.153 — resilient read-only market overview with source/freshness labels. */
(() => {
  'use strict';
  const $ = id => document.getElementById(id);
  const fmt = value => {
    if (value === null || value === undefined || value === '') return '—';
    const n = Number(value);
    if (!Number.isFinite(n)) return '—';
    return new Intl.NumberFormat('en-US', {maximumFractionDigits: n >= 1000 ? 2 : n >= 1 ? 4 : 6}).format(n);
  };
  const pct = value => {
    if (value === null || value === undefined || value === '') return 'تغییر مبنا در دسترس نیست';
    const n = Number(value);
    if (!Number.isFinite(n)) return 'تغییر نامشخص';
    return `${n > 0 ? '+' : ''}${n.toFixed(2)}٪`;
  };
  const asOf = value => {
    const n = Number(value);
    if (!Number.isFinite(n) || n <= 0) return 'زمان منبع نامشخص';
    return new Date(n * 1000).toLocaleString('fa-IR', {month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit'});
  };
  const freshness = item => {
    if (item.stale || item.status === 'stale') return 'آخرین قیمت موفق · داده قدیمی';
    if (item.proxy) return 'قیمت دارایی جایگزین · نه قیمت مستقیم طلا';
    if (item.delayed) return 'داده تأخیری / بسته‌شدن دوره';
    return 'داده دریافتی از منبع';
  };
  async function refresh() {
    if (window.ModulePower && !window.ModulePower.isEnabled('marketGlance')) return;
    try {
      const response = await fetch('/api/market/overview', {cache: 'no-store'});
      const data = await response.json();
      if (!response.ok) throw new Error(data.error || `HTTP ${response.status}`);
      const sources = new Set();
      let good = 0;
      (data.items || []).forEach(item => {
        const price = $('mg' + item.id + 'Price');
        const change = $('mg' + item.id + 'Change');
        const card = document.querySelector(`[data-market="${item.id}"]`);
        if (!price || !change || !card) return;
        const isUsable = item.status === 'ok' || item.status === 'stale';
        const changeValue = item.change_pct === null || item.change_pct === undefined ? NaN : Number(item.change_pct);
        card.classList.toggle('is-up', isUsable && Number.isFinite(changeValue) && changeValue > 0);
        card.classList.toggle('is-down', isUsable && Number.isFinite(changeValue) && changeValue < 0);
        card.classList.toggle('is-stale', item.status === 'stale');
        if (!isUsable || item.price === null || item.price === undefined) {
          price.textContent = 'ناموجود';
          change.textContent = 'منبع معتبر پاسخ نداد';
          card.title = (item.error || 'داده معتبر فعلاً در دسترس نیست') + (item.source_errors?.length ? '\n' + item.source_errors.join('\n') : '');
          return;
        }
        good++;
        price.textContent = fmt(item.price) + ' ' + (item.currency || 'USD');
        change.textContent = `${pct(item.change_pct)} · ${item.source || 'منبع نامشخص'}`;
        card.title = `${item.label || item.id}\n${freshness(item)}\nمنبع: ${item.source || 'نامشخص'}\nزمان داده: ${asOf(item.as_of)}${item.note ? '\n' + item.note : ''}`;
        if (item.source) sources.add(item.source);
      });
      const stamp = new Date((data.updated_at || Date.now()/1000) * 1000).toLocaleTimeString('fa-IR', {hour:'2-digit',minute:'2-digit'});
      if ($('marketGlanceUpdated')) $('marketGlanceUpdated').textContent = `${good}/${(data.items || []).length} بازار قابل نمایش · بررسی ${stamp}`;
      if ($('marketGlanceSource')) $('marketGlanceSource').textContent = `منابع: ${[...sources].join('، ') || 'داده معتبر دریافت نشد'} · برچسب هر کارت، زمان و تأخیری یا جایگزین بودن قیمت را نشان می‌دهد؛ نمای اطلاع‌رسانی است، نه سیگنال معامله.`;
    } catch (error) {
      if ($('marketGlanceUpdated')) $('marketGlanceUpdated').textContent = 'اتصال موقتاً ناموفق';
      if ($('marketGlanceSource')) $('marketGlanceSource').textContent = 'قیمت‌های این بخش دریافت نشد؛ منبع جایگزین در نوبت بعدی دوباره بررسی می‌شود.';
    }
  }
  const init = () => { refresh(); window.setInterval(refresh, 30000); };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init, {once:true});
  else init();
})();
