/* V23.0.306: one-click, read-only comprehensive audit bundle export. */
(() => {
  'use strict';
  async function createAuditBundle() {
    const buttons = [document.getElementById('auditExportBtn'), document.getElementById('stormAuditExportBtn')].filter(Boolean);
    const status = document.getElementById('auditExportStatus');
    const details = document.getElementById('auditExportDetails');
    buttons.forEach(b => { b.disabled = true; b.dataset.oldText = b.textContent; b.textContent = 'در حال جمع‌آوری شواهد…'; });
    if (status) status.textContent = 'در حال ساخت بسته ممیزی؛ ممکن است بسته به حجم تاریخچه کمی زمان ببرد…';
    if (details) details.textContent = '';
    try {
      const response = await fetch('/api/audit-export/create', {method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({})});
      const result = await response.json();
      if (!response.ok || !result.ok) throw new Error(result.detail || result.error || 'ساخت خروجی ناموفق بود');
      if (status) status.textContent = `خروجی آماده شد · ${result.filename}`;
      if (details) {
        const size = (result.size_bytes / 1024 / 1024).toFixed(2);
        details.textContent = `حجم: ${size} MB · تعداد فایل: ${result.file_count} · بخش‌ها: ${result.section_count} · خطاهای جمع‌آوری: ${result.collection_error_count} · ذخیره در: ${result.saved_path}`;
      }
      const link = document.createElement('a');
      link.href = result.download_url;
      link.download = result.filename;
      document.body.appendChild(link); link.click(); link.remove();
    } catch (error) {
      if (status) status.textContent = `خطا در ساخت خروجی: ${error.message}`;
    } finally {
      buttons.forEach(b => { b.disabled = false; b.textContent = b.dataset.oldText || 'ساخت خروجی کامل برای ممیزی'; });
    }
  }
  document.addEventListener('DOMContentLoaded', () => {
    ['auditExportBtn','stormAuditExportBtn'].forEach(id => {
      const button = document.getElementById(id);
      if (button) button.addEventListener('click', createAuditBundle);
    });
  });
})();
