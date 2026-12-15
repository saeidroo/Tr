/* V23.0.300 radial quick navigation. No API calls and no trading side effects. */
(()=>{
  'use strict';
  const dock=document.getElementById('quickDock');
  const toggle=document.getElementById('quickDockToggle');
  const menu=document.getElementById('quickDockMenu');
  if(!dock||!toggle||!menu)return;
  const items=[...menu.querySelectorAll('a[href^="#"]')];
  const setOpen=open=>{
    dock.classList.toggle('open',!!open);
    toggle.setAttribute('aria-expanded',String(!!open));
    toggle.setAttribute('aria-label',open?'بستن منوی میانبرهای گرد':'باز کردن منوی میانبرهای گرد');
    menu.setAttribute('aria-hidden',String(!open));
    menu.inert=!open;
  };
  toggle.addEventListener('click',()=>setOpen(!dock.classList.contains('open')));
  items.forEach(item=>{
    item.addEventListener('click',event=>{
      const id=(item.getAttribute('href')||'').slice(1);
      if(!id)return;
      event.preventDefault();
      setOpen(false);
      if(window.TradingUIShell?.revealSection)window.TradingUIShell.revealSection(id);
      const target=document.getElementById(id);
      if(target){
        history.replaceState(null,'','#'+id);
        window.setTimeout(()=>target.scrollIntoView({behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth',block:'start'}),40);
      }
    });
  });
  document.addEventListener('click',event=>{
    if(dock.classList.contains('open')&&!dock.contains(event.target))setOpen(false);
  });
  document.addEventListener('keydown',event=>{
    if(event.key==='Escape'&&dock.classList.contains('open')){setOpen(false);toggle.focus();}
  });
})();
