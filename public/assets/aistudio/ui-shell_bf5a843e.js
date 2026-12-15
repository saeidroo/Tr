/* Navigation + compact workspace shell (Paper Trading & AutoPilot removed). */
(() => {
  const sidebar = document.getElementById('appSidebar');
  const mobileToggle = document.getElementById('mobileNavToggle');
  const mobileBackdrop = document.getElementById('sidebarBackdrop');
  const desktopToggle = document.getElementById('sidebarRailToggle');
  if (!sidebar) return;
  const links = [...sidebar.querySelectorAll('.side-link')];
  const smallScreen = () => window.matchMedia('(max-width: 760px)').matches;
  const closeMobile = () => {
    sidebar.classList.remove('open');
    if (mobileToggle) mobileToggle.setAttribute('aria-expanded', 'false');
    if (mobileBackdrop) mobileBackdrop.hidden = true;
  };
  const openMobile = () => {
    sidebar.classList.add('open');
    if (mobileToggle) mobileToggle.setAttribute('aria-expanded', 'true');
    if (mobileBackdrop) mobileBackdrop.hidden = false;
  };
  if (mobileToggle) mobileToggle.addEventListener('click', () => sidebar.classList.contains('open') ? closeMobile() : openMobile());
  if (mobileBackdrop) mobileBackdrop.addEventListener('click', closeMobile);

  const sidebarKey = 'trading-ai-sidebar-expanded-v1';
  const setSidebarExpanded = (expanded, persist = true) => {
    sidebar.classList.toggle('expanded', !!expanded);
    document.body.classList.toggle('sidebar-expanded', !!expanded && !smallScreen());
    if (desktopToggle) {
      desktopToggle.setAttribute('aria-expanded', String(!!expanded));
      desktopToggle.setAttribute('aria-label', expanded ? 'جمع کردن منوی اصلی' : 'باز کردن منوی اصلی');
      desktopToggle.title = expanded ? 'جمع کردن منو' : 'باز کردن منو';
    }
    if (persist) { try { localStorage.setItem(sidebarKey, expanded ? '1' : '0'); } catch (_) {} }
  };
  let initialExpanded = false;
  try { initialExpanded = localStorage.getItem(sidebarKey) === '1'; } catch (_) {}
  setSidebarExpanded(initialExpanded, false);
  if (desktopToggle) desktopToggle.addEventListener('click', () => setSidebarExpanded(!sidebar.classList.contains('expanded')));
  window.addEventListener('resize', () => {
    document.body.classList.toggle('sidebar-expanded', sidebar.classList.contains('expanded') && !smallScreen());
    if (!smallScreen()) closeMobile();
  }, { passive: true });

  links.forEach(link => {
    const label = (link.textContent || '').replace(/\s+/g, ' ').trim();
    link.dataset.tooltip = label;
    link.setAttribute('aria-label', label);
    link.addEventListener('click', () => {
      links.forEach(x => x.classList.toggle('active', x === link));
      closeMobile();
    });
  });

  const targets = links.map(a => document.getElementById(a.dataset.section)).filter(Boolean);
  if ('IntersectionObserver' in window) {
    const observer = new IntersectionObserver(entries => {
      const visible = entries.filter(e => e.isIntersecting).sort((a, b) => b.intersectionRatio - a.intersectionRatio)[0];
      if (!visible) return;
      links.forEach(a => a.classList.toggle('active', a.dataset.section === visible.target.id));
    }, { rootMargin: '-18% 0px -68% 0px', threshold: [0, 0.15, 0.35] });
    targets.forEach(el => observer.observe(el));
  }
  document.addEventListener('keydown', e => { if (e.key === 'Escape') closeMobile(); });
})();

/* Compact workspaces: autopilotPanel, marketIntelligenceGroup & marketWorkspace open by default on desktop. */
(() => {
  const targets = ['autopilotPanel', 'marketIntelligenceGroup', 'marketWorkspace', 'historicalBrainPanel', 'archivePanel', 'labWorkspace', 'performanceCenter'];
  const storageKey = 'trading-ai-section-state-v5';
  let saved = {};
  try { saved = JSON.parse(localStorage.getItem(storageKey) || '{}') || {}; } catch (_) { saved = {}; }
  const sectionNames = {
    autopilotPanel: '🤖 اتوپایلوت هدف‌محور هوشمند (تکنیکال ۳۵٪ + جنسیس ۳۵٪ + تاریخچه ۲۰۰ ارز ۳۰٪)',
    marketIntelligenceGroup: 'هوشمندی بازار، رادار طوفان و یادگیری اولِ حرکت',
    marketWorkspace: 'بازار، نمودار پیشرفته و اجماع سه‌مغز (۳۵٪ / ۳۵٪ / ۳۰٪)',
    historicalBrainPanel: '📚 مغز حافظه تاریخی ۲۰۰ ارز برتر (۲۰۱۵ تا الان · سهم ۳۰٪)',
    archivePanel: 'آرشیو تاریخی',
    labWorkspace: 'اندیکاتورها و جزئیات مدل تاریخی',
    performanceCenter: 'مرکز پایش و عملکرد',
  };
  const sectionMeta = {
    autopilotPanel: ['🤖', 'تعیین سرمایه و هدف سود (مثلاً ۱۰۰ دلار ← ۱۰ دلار سود)؛ ورود و مدیریت کاملاً خودکار'],
    marketIntelligenceGroup: ['✦', 'رادار ۱۰ ویژگی اول حرکت، لینک مستقیم TradingView اسپات و نظر جنسیس روی همه ارزها'],
    marketWorkspace: ['◈', 'نمودار کندلی چندپنله (RSI/MACD/SMC) + پروفسور تکنیکال ۳۵٪ + جنسیس ۶۴ درس ۳۵٪ + تاریخچه ۲۰۰ ارز ۳۰٪'],
    historicalBrainPanel: ['📚', 'جایگزین آموزش چندساعته: آموزش روی ۲۰۰ ارز برتر (۲۰۱۵ تا الان) برای تحلیل فوری هر ارز'],
    archivePanel: ['▤', 'وضعیت و خروجی آرشیو کندل‌ها'],
    labWorkspace: ['⚗', 'اندیکاتورها و شاخص‌های آماری OOS'],
    performanceCenter: ['⌖', 'شاخص‌های عملکرد و کیفیت مدل‌ها'],
  };
  const titleOf = el => el.getAttribute('aria-label') || el.querySelector('h2,h3,.card-head h2,.charthead h2')?.textContent?.trim() || el.id;
  const setOpen = (el, body, button, open, persist = true) => {
    el.classList.toggle('is-collapsed', !open);
    body.hidden = !open;
    button.setAttribute('aria-expanded', String(open));
    const state = button.querySelector('.compact-toggle-state');
    if (state) state.textContent = open ? 'باز است' : 'بسته';
    if (persist) { saved[el.id] = open; try { localStorage.setItem(storageKey, JSON.stringify(saved)); } catch (_) {} }
  };
  const records = new Map();
  targets.forEach(id => {
    const el = document.getElementById(id);
    if (!el || el.dataset.compactReady === '1') return;
    el.dataset.compactReady = '1';
    const body = document.createElement('div');
    body.className = 'compact-section-body';
    while (el.firstChild) body.appendChild(el.firstChild);
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'compact-section-toggle';
    button.setAttribute('aria-controls', id + '-compact-body');
    const meta = sectionMeta[id] || ['◇', ''];
    const icon = document.createElement('span');
    icon.className = 'compact-toggle-icon';
    icon.setAttribute('aria-hidden', 'true');
    icon.textContent = meta[0];
    const copy = document.createElement('span');
    copy.className = 'compact-toggle-copy';
    const label = document.createElement('span');
    label.className = 'compact-toggle-title';
    label.textContent = el.dataset.sectionTitle || sectionNames[id] || titleOf(body) || titleOf(el);
    const hint = document.createElement('span');
    hint.className = 'compact-toggle-hint';
    hint.textContent = meta[1];
    const state = document.createElement('span');
    state.className = 'compact-toggle-state';
    copy.append(label, hint);
    button.append(icon, copy, state);
    body.id = id + '-compact-body';
    body.hidden = true;
    el.append(button, body);
    const isDesktop = !window.matchMedia('(max-width: 760px)').matches;
    const defaultOpen = (id === 'autopilotPanel' || id === 'marketWorkspace' || id === 'marketIntelligenceGroup') && isDesktop;
    const open = Object.prototype.hasOwnProperty.call(saved, id) ? !!saved[id] : defaultOpen;
    button.addEventListener('click', () => setOpen(el, body, button, body.hidden));
    setOpen(el, body, button, open, false);
    records.set(id, { el, body, button });
  });
  const reveal = id => {
    const target = document.getElementById(id);
    if (!target) return false;
    let node = target;
    const chain = [];
    while (node && node !== document.body) {
      if (node.classList?.contains('is-collapsed')) chain.push(node);
      node = node.parentElement;
    }
    chain.reverse().forEach(el => {
      const rec = records.get(el.id);
      if (rec) setOpen(rec.el, rec.body, rec.button, true);
    });
    return true;
  };
  window.TradingUIShell = Object.assign(window.TradingUIShell || {}, { revealSection: reveal });
  document.querySelectorAll('.side-link[href^="#"]').forEach(link => link.addEventListener('click', () => reveal(link.getAttribute('href').slice(1))));
})();

/* Visual FX — lightweight scroll progress & reveal, no paper/autopilot hooks. */
(() => {
  try {
    const doc = document, win = window, reduce = !!(win.matchMedia && win.matchMedia('(prefers-reduced-motion: reduce)').matches);
    const safe = fn => { try { fn(); } catch (_) {} };
    safe(() => {
      const reveal = 'IntersectionObserver' in win && !reduce
        ? new IntersectionObserver(entries => entries.forEach(e => {
          if (e.isIntersecting) { e.target.classList.add('fx-visible'); reveal.unobserve(e.target); }
        }), { threshold: 0.06 })
        : null;
      if (reveal) doc.querySelectorAll('.panel,.market-glance,.storm-banner,.brain-status-panel').forEach(el => { el.classList.add('fx-reveal'); reveal.observe(el); });
    });
    safe(() => {
      const bar = doc.createElement('div');
      bar.className = 'fx-scroll-progress';
      bar.setAttribute('aria-hidden', 'true');
      doc.body.appendChild(bar);
      let ticking = false;
      win.addEventListener('scroll', () => {
        if (ticking) return;
        ticking = true;
        win.requestAnimationFrame(() => {
          const h = doc.documentElement.scrollHeight - win.innerHeight;
          const p = h > 0 ? win.scrollY / h : 0;
          bar.style.transform = 'scaleX(' + Math.max(0, Math.min(1, p)) + ')';
          ticking = false;
        });
      }, { passive: true });
    });
  } catch (_) {}
})();
