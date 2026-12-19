(() => {
  'use strict';
  const doc=document.documentElement;
  const tabs=[/^(mídia|mídias|midias|media)$/i,/^(documentos|documents)$/i,/^(links)$/i];
  const titles=/^(ligações|chamadas|calls|status|canais|channels|comunidades|communities|perfil|profile|configurações|settings|conta|account|privacidade|privacy|notificações|notifications)$/i;
  const closeLabel=/^(fechar|close|fechar mídia|fechar mídias|close media)$/i;
  const buttons='button,[role="tab"],[role="button"]';
  let media, front, underneath, intro, menu, coveredInert=false, pending=false;
  const label=el=>(el.getAttribute('aria-label') || el.getAttribute('title') || el.textContent || '').trim();
  const visible=el=>el.getClientRects().length>0 && getComputedStyle(el).visibility!=='hidden';
  function updateMedia(node){
    if(node!==media){
      if(media && !node && doc.dataset.carluzView==='whatsapp' && doc.getAttribute('data-cl-native-pane')==='Mídias')
        doc.removeAttribute('data-cl-native-pane');
      media?.removeAttribute('data-carluz-media-full');
      media=node;
      media?.setAttribute('data-carluz-media-full','');
    }
    doc.toggleAttribute('data-carluz-media-open',Boolean(media));
  }
  function findMedia(app){
    const viewport=document.documentElement;
    const known=[...document.querySelectorAll('[role="dialog"],[aria-modal="true"],dialog[open]')];
    const controls=[...document.querySelectorAll(buttons)].filter(x=>!x.closest('#pane-side') && (!x.closest('#main') || x.closest('[role=dialog],dialog,[aria-modal=true]')));
    const hits=tabs.map(re=>controls.filter(el=>re.test(label(el)) && visible(el)));
    if(hits.some(list=>!list.length))return null;
    for(const first of hits[0]) {
      let group=first.parentElement;
      while(group && group!==document.body && group!==app){
        const matches=hits.map(set=>set.find(x=>group.contains(x)));
        if(matches.every(Boolean)){
          const y=matches.map(el=>el.getBoundingClientRect().top);
          if(Math.max(...y)-Math.min(...y)>85)break;
          for(let panel=group;panel && panel!==document.body && panel!==app;panel=panel.parentElement){
            if(panel.querySelector('#pane-side,#main'))break;
            const box=panel.getBoundingClientRect();
            if(box.width<viewport.clientWidth*.43 || box.height<viewport.clientHeight*.44)continue;
            const nativeClose=[...panel.querySelectorAll(buttons)].some(el=>closeLabel.test(label(el)) || el.querySelector('[data-icon="x"],[data-icon="close"],[data-icon="x-alt"]'));
            if(nativeClose || known.some(el=>el===panel || el.contains(panel)))return panel;
          }
          break;
        }
        group=group.parentElement;
      }
    }
    return null;
  }
  function resetAlternate(){
    front?.removeAttribute('data-carluz-secondary-pane');
    front?.style.removeProperty('--cl-secondary-shift');
    underneath?.removeAttribute('data-carluz-covered-pane');
    if(coveredInert)underneath?.removeAttribute('inert');
    coveredInert=false;
    front=underneath=null;
  }
  function adjustAlternate(app){
    const chat=app.querySelector('#pane-side');
    if(!chat){resetAlternate();return;}
    const appBox=app.getBoundingClientRect();
    const headers=[...app.querySelectorAll('header h1,header h2,header [role="heading"],h1,h2,[role="heading"],header span[dir]')]
      .filter(e=>titles.test(e.textContent.trim()));
    const settingsKeys=[/^(perfil|profile)\b/i,/^(conta|account)\b/i,/^(privacidade|privacy)\b/i,/^(notificações|notifications)\b/i];
    const adjustment=doc.hasAttribute('data-cl-adjustment-open');
    const candidates=[...app.querySelectorAll(buttons+',span, [role="heading"]')]
      .filter(el=>!el.closest('#pane-side,[role="dialog"],[data-carluz-rail]') && visible(el));
    const settings=candidates.map(el=>[el,settingsKeys.findIndex(re=>{
      const name=label(el);
      if(re.test(name))return true;
      const first=[...el.children].find(child=>child.textContent.trim()&&child.textContent.trim().length<42);
      return first && re.test(first.textContent.trim());
    })])
      .filter(([,key])=>key>=0);
    const knownSettings=p=>new Set(settings.filter(([el])=>p.contains(el)).map(([,k])=>k)).size>=2;
    let topPanel=null, oldPanel=null, gap=0;
    for(const heading of [...headers,...settings.map(([el])=>el)]){
      if(!visible(heading) || heading.closest('#pane-side,#main,[role="dialog"]'))continue;
      const requiresPair=!headers.includes(heading);
      for(let p=heading.parentElement;p&&p!==app;p=p.parentElement){
        if(p.contains(chat)||p.querySelector('#main'))break;
        const isSettings=knownSettings(p);
        if(requiresPair && !isSettings)continue;
        const b=p.getBoundingClientRect();
        const currentShift=p===front?Number.parseFloat(p.style.getPropertyValue('--cl-secondary-shift'))||0:0;
        const left=b.left-currentShift;
        const delta=left-appBox.left;
        if(b.width<185 || b.height<appBox.height*.6 || delta<(isSettings||adjustment?-6:8) || delta>155 || b.top>appBox.top+58)continue;
        let base=chat;
        while(base.parentElement && base.parentElement!==app && !base.parentElement.contains(p) &&
              !base.parentElement.querySelector('#main')){
          const parent=base.parentElement, r=parent.getBoundingClientRect();
          if(r.width>appBox.width*.62)break;
          base=parent;
        }
        const old=base.getBoundingClientRect();
        if((!isSettings && old.left>=left-6) || old.right<left+120)continue;
        topPanel=p;oldPanel=base;gap=delta;break;
      }
      if(topPanel)break;
    }
    if(!topPanel){resetAlternate();return;}
    if(front!==topPanel || underneath!==oldPanel)resetAlternate();
    front=topPanel;underneath=oldPanel;
    front.setAttribute('data-carluz-secondary-pane','');
    front.style.setProperty('--cl-secondary-shift',(-Math.round(gap))+'px');
    underneath.setAttribute('data-carluz-covered-pane','');
    if(!underneath.hasAttribute('inert')){
      underneath.setAttribute('inert','');
      coveredInert=true;
    }
  }
  function closeOnMenu(event){
    const clicked=event.composedPath().find(x=>x instanceof Element &&
      x.matches('[data-view],[data-native-route],[data-adjustment]'));
    if(!clicked || clicked.dataset.nativeRoute==='Mídias')return;
    const close=[...media?.querySelectorAll(buttons) || []].find(el=>closeLabel.test(label(el)) ||
      el.querySelector('[data-icon="x"],[data-icon="close"],[data-icon="x-alt"]'));
    close?.click();
  }
  function tick(){
    const host=document.getElementById('carluz-workspace');
    if(host!==menu){
      menu?.removeEventListener('click',closeOnMenu,true);
      menu=host;menu?.addEventListener('click',closeOnMenu,true);
    }
    const app=doc.dataset.carluzView==='whatsapp'?document.querySelector('#app'):null;
    if(!app){updateMedia(null);resetAlternate();coverIntro(null);return;}
    updateMedia(findMedia(app));
    if(!media)adjustAlternate(app);
    if(!doc.hasAttribute('data-cl-adjustment-open')&&!front){coverIntro(null);return;}
    const main=app.querySelector('#main');
    if(!main || main.querySelector('footer,[contenteditable="true"]')){coverIntro(null);return;}
    const welcome=main.querySelector('[data-testid="intro"],[data-testid="intro-md-beta"],[data-testid="welcome-screen"]')
      || [...main.querySelectorAll(buttons)].find(el=>/^(acessar a aba ligações|go to (the )?calls tab)$/i.test(label(el)));
    coverIntro(welcome ? main : null);
  }
  function coverIntro(node){
    if(node===intro)return;
    intro?.removeAttribute('data-carluz-intro-covered');
    intro=node;
    intro?.setAttribute('data-carluz-intro-covered','');
  }
  const schedule=()=>{if(pending)return;pending=true;requestAnimationFrame(()=>{pending=false;tick();});};
  const observer=new MutationObserver(schedule);
  observer.observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:['role','aria-hidden','aria-selected','open']});
  observer.observe(doc,{attributes:true,attributeFilter:['data-carluz-view','data-cl-native-pane','data-cl-adjustment-open']});
  addEventListener('resize',schedule);
  schedule();
})();
