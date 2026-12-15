/**
 * Per-Module Power Manager (ON/OFF Switches for CPU/RAM & Network Saving) — V24.5
 * Allows turning off any heavy subsystem (polling + animations + panel display) independently.
 */
(() => {
  'use strict';
  const STORAGE_KEY = 'tsai_module_power_v1';

  const MODULES = [
    { key: 'marketGlance',  label: 'نبض بازار',         selectors: ['#marketGlance'] },
    { key: 'stormRadar',    label: 'رادار طوفان',       selectors: ['#stormBanner', '#stormRadarShowcase', '#stormCommandCenter', '#opportunityRadar', '#scoutBrainPanel', '#scoutFollowupsPanel'] },
    { key: 'radarAlerts',   label: 'صدای هشدار رادار',  selectors: [] },
    { key: 'autopilot',     label: 'اتوپایلوت',         selectors: ['#autopilotPanel'] },
    { key: 'newsFeed',      label: 'اخبار زنده',        selectors: ['#newsCard', '.news-panel', '#newsBox'] },
    { key: 'genesisBoard',  label: 'جنسیس ۶۴',          selectors: ['#genesis64Showcase'] },
    { key: 'trainingTools', label: 'حافظه تاریخی و آموزش', selectors: ['#historicalBrainPanel', '#radarLearningPanel', '#archivePanel', '#labWorkspace', '#performanceCenter'] },
  ];

  const DEFAULT_STATE = {
    marketGlance: true,
    stormRadar: true,
    radarAlerts: true,
    autopilot: true,
    newsFeed: true,
    genesisBoard: true,
    trainingTools: true,
  };

  function loadState() {
    try {
      const raw = JSON.parse(localStorage.getItem(STORAGE_KEY) || '{}');
      return { ...DEFAULT_STATE, ...(raw && typeof raw === 'object' ? raw : {}) };
    } catch {
      return { ...DEFAULT_STATE };
    }
  }

  let powerState = loadState();

  function saveState() {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(powerState)); } catch (_) {}
  }

  function applyDomVisibility() {
    for (const mod of MODULES) {
      const enabled = Boolean(powerState[mod.key]);
      for (const sel of mod.selectors) {
        document.querySelectorAll(sel).forEach(el => {
          if (enabled) {
            el.classList.remove('module-powered-off');
            el.removeAttribute('data-powered-off');
          } else {
            el.classList.add('module-powered-off');
            el.setAttribute('data-powered-off', '1');
          }
        });
      }
      const btn = document.querySelector(`[data-power-key="${mod.key}"]`);
      if (btn) {
        btn.classList.toggle('is-on', enabled);
        btn.classList.toggle('is-off', !enabled);
        btn.setAttribute('aria-pressed', enabled ? 'true' : 'false');
        const st = btn.querySelector('.pw-state');
        if (st) st.textContent = enabled ? 'روشن' : 'خاموش';
      }
    }
    const activeCount = MODULES.filter(m => powerState[m.key]).length;
    const summary = document.getElementById('powerBarSummary');
    if (summary) summary.textContent = `${activeCount}/${MODULES.length} ماژول فعال`;
  }

  function setEnabled(key, on) {
    if (!(key in DEFAULT_STATE)) return;
    powerState[key] = Boolean(on);
    saveState();
    applyDomVisibility();
    document.dispatchEvent(new CustomEvent('tsai:power-changed', { detail: { key, enabled: powerState[key], state: { ...powerState } } }));
  }

  function setPreset(mode) {
    if (mode === 'lite') {
      powerState = {
        marketGlance: false,
        stormRadar: true,
        radarAlerts: true,
        autopilot: false,
        newsFeed: false,
        genesisBoard: true,
        trainingTools: false,
      };
    } else {
      powerState = { ...DEFAULT_STATE };
    }
    saveState();
    applyDomVisibility();
    document.dispatchEvent(new CustomEvent('tsai:power-changed', { detail: { preset: mode, state: { ...powerState } } }));
  }

  function renderPowerBar() {
    const mount = document.getElementById('modulePowerBar');
    if (!mount) return;
    const switchesHtml = MODULES.map(m => {
      const on = Boolean(powerState[m.key]);
      return `<button type="button" class="pw-switch ${on ? 'is-on' : 'is-off'}" data-power-key="${m.key}" aria-pressed="${on ? 'true' : 'false'}" title="روشن/خاموش کردن ${m.label} برای کنترل مصرف CPU">
        <span class="pw-dot" aria-hidden="true"></span>
        <span class="pw-label">${m.label}</span>
        <span class="pw-state">${on ? 'روشن' : 'خاموش'}</span>
      </button>`;
    }).join('');

    mount.innerHTML = `
      <div class="pw-bar-head">
        <div class="pw-title"><strong>⚡ کنترل مصرف CPU و ماژول‌ها</strong> <span class="note" id="powerBarSummary"></span></div>
        <div class="pw-presets">
          <button type="button" class="pw-preset-btn" id="pwLiteBtn" title="فقط تحلیل + رادار + جنسیس (کمترین فشار روی سیستم)">🪶 حالت سبک</button>
          <button type="button" class="pw-preset-btn" id="pwAllOnBtn">✅ روشن کردن همه</button>
        </div>
      </div>
      <div class="pw-switches-row">${switchesHtml}</div>
    `;

    mount.querySelectorAll('[data-power-key]').forEach(btn => {
      btn.addEventListener('click', () => {
        const k = btn.dataset.powerKey;
        setEnabled(k, !powerState[k]);
      });
    });
    const liteBtn = document.getElementById('pwLiteBtn');
    if (liteBtn) liteBtn.addEventListener('click', () => setPreset('lite'));
    const allBtn = document.getElementById('pwAllOnBtn');
    if (allBtn) allBtn.addEventListener('click', () => setPreset('all'));

    applyDomVisibility();
  }

  window.ModulePower = {
    isEnabled: (key) => (key in powerState ? Boolean(powerState[key]) : true),
    setEnabled,
    toggle: (key) => setEnabled(key, !powerState[key]),
    getAll: () => ({ ...powerState }),
    setPreset,
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', renderPowerBar);
  } else {
    renderPowerBar();
  }
})();
