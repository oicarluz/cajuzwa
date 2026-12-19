(() => {
  'use strict';
  const doc = document.documentElement;
  const id = 'carluz-workspace';
  const names = {agenda:'Agenda',notes:'Anotações',travel:'Viagens',whatsapp:'WhatsApp'};
  const submenus={
    agenda:[['calendar','Calendário','agenda'],['kanban','Kanban','kanban']]
  };
  const sections={agenda:'calendar'};
  const glyph = {
    travel:'<rect x="4" y="7" width="16" height="13" rx="3"/><path d="M9 7V4h6v3M9 10v7m6-7v7"/>',
    kanban:'<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M9 4v16m6-16v16m-10-12h2m4 2h2m4 3h2"/>',
    notes:'<path d="M6 3h8l4 4v14H6zM14 3v5h5M9 12h6m-6 4h6"/>',
    send:'<path d="m3 11 17-8-5 18-4-7zm17-8-9 11"/>',
    settings:'<circle cx="12" cy="12" r="3"/><path d="m12 2 2 3 4-.5 1 4 3 3-3 3-1 4-4-.5-2 3-2-3-4 .5-1-4-3-3 3-3 1-4 4 .5z"/>',
    spark:'<path d="m12 2 2.5 7.5L22 12l-7.5 2.5L12 22l-2.5-7.5L2 12l7.5-2.5z"/>',
    archive:'<path d="M4 9h16v11H4zM3 4h18v5H3zm6 9h6"/>',
    trash:'<path d="M4 7h16m-2 0-1 14H7L6 7m3 0V4h6v3m-5 4v6m4-6v6"/>',
    agenda:'<rect x="3" y="5" width="18" height="16" rx="3"/><path d="M7 3v4m10-4v4M3 11h18"/>',
    whatsapp:'<path d="M21 11.5a8.5 8.5 0 0 1-12.8 7.4L4 20l1-4a8.5 8.5 0 1 1 16-4.5Z"/>',
    phone:'<path d="M6 3h4l1 5-3 2a13 13 0 0 0 6 6l2-3 5 1v4a2 2 0 0 1-2 2A16 16 0 0 1 4 5a2 2 0 0 1 2-2Z"/>',
    status:'<circle cx="12" cy="12" r="8" stroke-dasharray="9 4"/>',
    channels:'<path d="M4 4h16v13H9l-5 3zM8 8h8m-8 4h6"/>',
    people:'<circle cx="9" cy="8" r="3"/><path d="M3 20v-2a6 6 0 0 1 12 0v2m1-15a3 3 0 0 1 0 6m5 9v-2a6 6 0 0 0-3-5"/>',
    chevron:'<path d="m6 9 6 6 6-6"/>',
    inbox:'<path d="M4 6h16l2 9v4H2v-4zM2 15h6l2 2h4l2-2h6"/>',
    media:'<rect x="6" y="3" width="15" height="14" rx="2"/><path d="M3 7v12a2 2 0 0 0 2 2h12M7 15l5-5 3 3 2-2 4 4"/><circle cx="16" cy="8" r="1"/>',
    profile:'<circle cx="12" cy="8" r="3"/><path d="M5 21v-2a7 7 0 0 1 14 0v2"/>',
    more:'<path d="M4 12h.1m7.9 0h.1m7.9 0h.1" stroke-width="3"/>',
    search:'<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',
    back:'<path d="m15 6-6 6 6 6"/>',next:'<path d="m9 6 6 6-6 6"/>'
  };
  const icon = name => '<svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">'+glyph[name]+'</svg>';
  let activeApp, root, view='whatsapp', priorFocus, addedInert=false, lastTheme;
  let nativeRail, actions=new Map();
  let focusController, footerRail, profileControl, settingsControl, settingsOpen=false;
  function setSettings(open){
    settingsOpen=open;
    root.querySelector('.profile-route').setAttribute('aria-expanded',String(open));
    root.getElementById('carluz-settings-menu').hidden=!open;
  }
  let loadState='initial', readyNotice=false, noticeTimer;
  const profilePattern=/^(você|voce|vocês?|meu perfil|perfil|you|my profile|profile|profile-photo|profile-picture|profile-avatar)$/i;
  const mediaPattern=/^(m[ií]dias?|multim[eé]dia|arquivos de m[ií]dia|biblioteca de m[ií]dias?|hub de m[ií]dias?|central de m[ií]dias?|todas as m[ií]dias|galeria(?: de m[ií]dias?)?|conte[uú]do de m[ií]dia|media(?: library| hub| gallery| files| center)?|(?:all-media|media-(?:library|hub|gallery|overview|collection|outline|refreshed)|gallery|collections|images|photos|photo-library)(?:[-_](?:outline|refreshed|filled|button|tab|icon|24|20))*|media-(?:button|tab))$/i;
  const settingsPattern=/^(configurações|configuracoes|ajustes|settings|settings-outline|settings-refreshed|settings-tab)$/i;
  function controlNames(el){
    return [el.getAttribute('aria-label'),el.getAttribute('title'),el.getAttribute('data-navbar-item'),
      el.getAttribute('data-testid'),el.getAttribute('data-tooltip'),el.getAttribute('data-tooltip-content'),el.getAttribute('data-icon'),el.querySelector('[data-icon]')?.getAttribute('data-icon'),el.querySelector('svg title')?.textContent]
      .filter(Boolean).map(x=>x.trim().replace(/\s*\(\d+\)$/,''));
  }
  function findControl(list,re){
    const matches=list.filter(el=>controlNames(el).some(x=>re.test(x)));
    const outer=matches.filter(el=>!matches.some(other=>other!==el && other.contains(el)));
    return outer.length===1?outer[0]:null;
  }
  function unmarkRail(node){
    node?.removeAttribute('data-carluz-rail-collapsed');
    node?.removeAttribute('data-carluz-zero-grid');
  }
  function collapseRail(node){
    if(!node)return;
    const parent=node.parentElement;
    if(parent && parent.firstElementChild===node && parent.children.length===2 &&
       getComputedStyle(parent).display.includes('grid'))node.setAttribute('data-carluz-zero-grid','');
    else node.removeAttribute('data-carluz-zero-grid');
    node.setAttribute('data-carluz-rail-collapsed','');
  }
  function unmarkFooter(){
    unmarkRail(footerRail);
    footerRail=null;
  }
  function renderProfile(control){
    profileControl=control;
    const b=root.querySelector('.profile-route'), photo=b.querySelector('img'), fallback=b.querySelector('.profile-fallback');
    const source=control?.querySelector('img');
    const url=source?.currentSrc || source?.getAttribute('src') || '';
    let allowed=false;
    try {
      const u=new URL(url);
      allowed=(u.protocol==='blob:' && u.origin===location.origin) ||
        (u.protocol==='https:' && /(^|\.)(whatsapp\.(net|com)|fbcdn\.net)$/i.test(u.hostname));
    } catch {}
    if(allowed && photo.getAttribute('src')!==url)photo.src=url;
    if(!allowed)photo.removeAttribute('src');
    photo.hidden=!allowed || !photo.complete || !photo.naturalWidth;
    fallback.hidden=!photo.hidden;
    root.querySelector('[data-adjustment=profile]').hidden=!control || !settingsControl || control===settingsControl;
  }
  function findFooter(controls, mainRail, bounds){
    const lower=controls.filter(el=>mainRail.contains(el) || footerRail?.contains(el) ||
      el.getBoundingClientRect().top>=bounds.top + bounds.height*0.62);
    let profile=findControl(lower,profilePattern);
    if(!profile) {
      const images=lower.filter(el=>el.querySelector('img') &&
        (footerRail?.contains(el) || el.getBoundingClientRect().top>=bounds.bottom-96));
      if(images.length===1)profile=images[0];
    }
    const media=findControl(lower,mediaPattern);
    let container=null;
    if(profile && media && (!mainRail.contains(profile)||!mainRail.contains(media))){
      if(footerRail?.contains(profile) && footerRail.contains(media))container=footerRail;
      else {
        let p=profile;
        while(p && p!==activeApp && !p.contains(media))p=p.parentElement;
        while(p && p!==activeApp && p!==mainRail && !p.querySelector('#side,#pane-side,#main,[role="dialog"]')){
          const box=p.getBoundingClientRect();
          if(box.width<26 || box.width>112 || Math.abs(box.left-bounds.left)>20)break;
          container=p;p=p.parentElement;
        }
      }
    }
    if(container && container!==footerRail) {
      const settings=findControl(lower,settingsPattern);
      const known=[profile,media,settings].filter(Boolean);
      const actionsInFooter=lower.filter(n=>container.contains(n) &&
        !lower.some(parent=>parent!==n && container.contains(parent) && parent.contains(n)));
      if(actionsInFooter.some(n=>!known.some(k=>k===n || n.contains(k) || k.contains(n))))container=null;
    }
    if(container!==footerRail){unmarkFooter();footerRail=container;}
    const settings=findControl(lower,settingsPattern);
    return {profile,media,settings};
  }
  const routes=[
    ['Conversas',/^(conversas|chats|chat(-outline|-refreshed|-filled)?|chat-list|chat-unread|chats-tab)$/i,'whatsapp'],
    ['Ligações',/^(ligações|chamadas|calls?|phone|call-(outline|refreshed|filled|tab|history)|calls-tab)$/i,'phone'],
    ['Status',/^(status|status-(outline|refreshed|filled))$/i,'status'],
    ['Canais',/^(canais|channels|newsletter(-outline|-refreshed|-filled)?|newsletter-tab|channels-tab)$/i,'channels'],
    ['Comunidades',/^(comunidades|communities|community(-outline|-refreshed|-filled)?)$/i,'people'],
    ['Meta AI',/^(meta ai|meta-ai(?:-outline|-refreshed)?|ai-tab)$/i,'spark']
  ];
  function unsetRail() {
    nativeRail?.removeAttribute('data-carluz-rail');
    unmarkRail(nativeRail);
    nativeRail=null;actions.clear();unmarkFooter();
    settingsControl=null;
    if(root){renderProfile(null);root.querySelector('[data-adjustment=settings]').hidden=true;}
  }
  function nativeNav() {
    if(!root)return;
    const bounds=activeApp.getBoundingClientRect();
    const candidates=[...activeApp.querySelectorAll('button,[role="button"],[role="tab"],[tabindex="0"][aria-label],[tabindex="0"][data-navbar-item]')].filter(el=>{
      if(el.closest('#side,#pane-side,#main,[role="dialog"]'))return false;
      if(nativeRail?.contains(el)||footerRail?.contains(el))return true;
      const b=el.getBoundingClientRect();
      return b.width>0 && b.width<88 && b.left>=bounds.left-14 && b.left<bounds.left+104 && b.height<88;
    });
    const found=routes.map(([name,re,key])=>{
      return [name,findControl(candidates,re),key];
    }).filter(row=>row[1]);
    const area=root.querySelector('#section-whatsapp');
    if(found.length<2 || !found.some(([name])=>name==='Conversas')) {
      if(nativeRail)unsetRail();
      if(area.childElementCount)area.replaceChildren();
      return;
    }
    const anchors=found.map(row=>row[1]);
    let rail=anchors[0];
    while(rail && rail!==activeApp && !anchors.every(a=>rail.contains(a)))rail=rail.parentElement;
    if(!rail||rail===activeApp||rail.querySelector('#side,#pane-side,#main')||(rail!==nativeRail && rail.getBoundingClientRect().width>112)){
      if(nativeRail)unsetRail();if(area.childElementCount)area.replaceChildren();return;
    }
    // The upper shortcuts can be a nested element. Hide the whole narrow column
    // when identified, including the native profile/settings strip at the bottom.
    if(nativeRail && nativeRail.contains(rail))rail=nativeRail;
    else {
      const appLeft=activeApp.getBoundingClientRect().left;
      while(rail.parentElement && rail.parentElement!==activeApp) {
        const parent=rail.parentElement, box=parent.getBoundingClientRect();
        if(box.width<32 || box.width>112 || Math.abs(box.left-appLeft)>18 ||
           parent.querySelector('#side,#pane-side,#main,[role="dialog"]')) break;
        rail=parent;
      }
    }
    if(rail!==nativeRail){unsetRail();nativeRail=rail;}
    nativeRail.setAttribute('data-carluz-rail','');
    const {profile,media,settings}=findFooter(candidates,nativeRail,bounds);
    settingsControl=settings;
    renderProfile(profile);
    root.querySelector('[data-adjustment=settings]').hidden=!(settingsControl||profile);
    root.querySelector('.settings-empty').hidden=Boolean(profile||settingsControl);
    if(media)found.push(['Mídias',media,'media']);
    const known=[...found.map(([,control])=>control),profile,settingsControl].filter(Boolean);
    const nativeButtons=[...nativeRail.querySelectorAll('button,[role="button"],[role="tab"],a[href],[tabindex="0"]')];
    if(nativeButtons.every(button=>known.some(control=>control.contains(button)||button.contains(control))))
      collapseRail(nativeRail);
    else unmarkRail(nativeRail);
    collapseRail(footerRail);
    const unchanged=found.length===actions.size && found.every(([label,el])=>actions.get(label)===el);
    if(!unchanged){
      actions=new Map(found.map(([label,el])=>[label,el]));
      area.replaceChildren();
      for(const [label,,key] of found) {
        const b=document.createElement('button');b.type='button';b.dataset.nativeRoute=label;b.title=label;b.setAttribute('aria-label',label);
        b.innerHTML=icon(key)+'<span class="nav-label">'+(label==='Ligações'?'Chamadas':label)+'</span>';
        b.addEventListener('click',()=>{const control=actions.get(label);if(control?.isConnected){nativeContext(label);control.click();}});
        area.append(b);
      }

    }
    const current=found.find(([,el])=>['true','page'].includes(el.getAttribute('aria-current')) || el.getAttribute('aria-pressed')==='true' || el.getAttribute('aria-selected')==='true');
    if(doc.hasAttribute('data-cl-native-pane'))updateTitle(doc.getAttribute('data-cl-native-pane'));
    else{
      if(current)updateTitle(current[0]);
      else if(!doc.hasAttribute('data-cl-native-pane') && activeApp.querySelector('#pane-side'))updateTitle('Conversas');
    }
  }
  function updateTitle(label){
    if(view!=='whatsapp'||!root)return;
    root.querySelector('h1').textContent=label;
    for(const b of root.querySelectorAll('[data-native-route]')) {
      if(b.dataset.nativeRoute===label)b.setAttribute('aria-current','page');
      else b.removeAttribute('aria-current');
    }
  }
  function nativeContext(label){
    if(label==='Conversas')doc.removeAttribute('data-cl-native-pane');
    else doc.setAttribute('data-cl-native-pane',label);
    doc.toggleAttribute('data-cl-adjustment-open',label==='Ajustes'||label==='Perfil');
    updateTitle(label);
    updateSummary();
  }
  function setInert(hide) {
    if (!activeApp) return;
    if (hide && !activeApp.hasAttribute('inert')) {activeApp.setAttribute('inert','');addedInert=true;}
    if (!hide && addedInert) {activeApp.removeAttribute('inert');addedInert=false;}
  }
  function theme() {
    const declared=document.body.dataset.theme || doc.dataset.theme;
    const dark=declared==='dark' || (declared!=='light' && document.body.classList.contains('dark'));
    if(lastTheme===dark)return;
    lastTheme=dark;
    doc.style.setProperty('--cl-card',dark?'#1c1e29':'#ffffff');
    doc.style.setProperty('--cl-line',dark?'#353745':'#e1e2ee');
    doc.style.setProperty('--cl-bg',dark?'#11131c':'#f7f7fb');
    doc.style.setProperty('--cl-text',dark?'#f4f4fa':'#171f30');
    doc.style.setProperty('--cl-muted',dark?'#abb0c0':'#616b80');
    doc.style.setProperty('--cl-soft',dark?'#3c2432':'#f5e9ed');
    doc.style.setProperty('--cl-accent',dark?'#ff9ab5':'#891436');
    if(root) {
      root.host.toggleAttribute('data-dark',dark);
      for(const frame of root.querySelectorAll('iframe')) sendTheme(frame);
    }
  }
  const googleOrigin=chrome.runtime.getURL('').slice(0,-1);
  function sendTheme(frame) {
    if(frame.hasAttribute('src'))frame.contentWindow?.postMessage({carluzTheme:lastTheme?'dark':'light'},googleOrigin);
  }
  function loadGoogleFrame(frame,route) {
    if(frame.dataset.route===route)return;
    const url=new URL(frame.getAttribute('src')||chrome.runtime.getURL('google.html?panel=1'));
    if(!frame.hasAttribute('src'))url.searchParams.set('theme',lastTheme?'dark':'light');
    url.hash=route;
    frame.dataset.route=route;
    frame.src=url.href;
  }
  let dateRequest=0;
  function syncGooglePanel(date) {
    const frame=root.querySelector('.google-frame');
    const service=view==='agenda'?sections.agenda:({notes:'notes',travel:'travel',account:'account'})[view];
    frame.hidden=!service;
    if(!service)return;
    const route=(service==='calendar' && date) ? 'calendar?date='+date+'&request='+ ++dateRequest :
      frame.dataset.route?.split('?')[0]===service ? frame.dataset.route : service;
    loadGoogleFrame(frame,route);
  }
  let summarySide;
  const summarySize=new ResizeObserver(()=>updateSummary());
  function updateSummary(){
    if(!root || !activeApp)return;
    const card=root.querySelector('.chat-agenda');
    const list=activeApp.querySelector('#pane-side');
    const side=activeApp.querySelector('#side')||list;
    if(summarySide!==side){summarySize.disconnect();summarySide=side;if(side)summarySize.observe(side);}
    const openChat=activeApp.querySelector('#main > footer,#main [contenteditable="true"],[data-testid="conversation-panel-messages"]');
    const alt=activeApp.querySelector('[data-carluz-secondary-pane]') ||
      doc.hasAttribute('data-carluz-media-open') || doc.hasAttribute('data-cl-native-pane');
    const welcome=side && [...activeApp.querySelectorAll('button[aria-label],button,[role="button"]')].some(el=>{
      if(side.contains(el) || el.closest('[role="dialog"]'))return false;
      const label=(el.getAttribute('aria-label') || el.textContent || '').trim();
      return /^(acessar a aba ligações|ir para (a aba )?ligações|go to (the )?calls tab|open calls tab)$/i.test(label);
    });
    const intro=activeApp.querySelector('[data-testid="intro"],[data-testid="intro-md-beta"],[data-testid="welcome-screen"]');
    const bounds=side?.getBoundingClientRect();
    const canShow=view==='whatsapp' && Boolean(list&&bounds) && !openChat && !alt &&
      (Boolean(welcome||intro)) && bounds.width>100 && (innerWidth-bounds.right)>220;
    card.hidden=!canShow;
    if(!canShow)return;
    card.style.setProperty('--summary-start',Math.round(bounds.right)+'px');
    card.style.setProperty('--summary-top',Math.max(0,Math.round(activeApp.getBoundingClientRect().top))+'px');
    loadGoogleFrame(card,'today');
  }
  function whatsappState() {
    if(!activeApp) return 'loading';
    if(activeApp.querySelector('#pane-side') || nativeRail?.isConnected) return 'ready';
    if(activeApp.querySelector('[data-testid="qrcode"],[data-testid="qr-code"],[data-ref] canvas,canvas[aria-label*="QR"]'))return 'link';
    if(activeApp.querySelector('[data-testid="error-screen"],[data-testid="offline-screen"]'))return 'check';
    return 'loading';
  }
  function nativeProgress(){
    const el=activeApp?.querySelector('progress[value],[role="progressbar"][aria-valuenow]');
    if(!el)return null;
    const number=el.getAttribute(el.tagName==='PROGRESS'?'value':'aria-valuenow');
    if(number===null || !number.trim())return null;
    const n=Number(number), limit=Number(el.getAttribute(el.tagName==='PROGRESS'?'max':'aria-valuemax') || (el.tagName==='PROGRESS'?1:100));
    return Number.isFinite(n) && Number.isFinite(limit) && limit>0 && n>=0 && n<=limit?Math.round(n/limit*100):null;
  }
  function updateNotice() {
    if(!root)return;
    const state=whatsappState();
    if(state!==loadState){
      clearTimeout(noticeTimer);
      readyNotice=state==='ready' && loadState!=='initial';
      loadState=state;
      if(readyNotice)noticeTimer=setTimeout(()=>{readyNotice=false;updateNotice();},3200);
    }
    const panel=root.querySelector('.load-notice'), action=panel.querySelector('button'), bar=panel.querySelector('progress');
    panel.hidden=view==='whatsapp'||(state==='ready' && !readyNotice);
    const text={loading:'WhatsApp carregando…',ready:'WhatsApp pronto',link:'Conecte o WhatsApp',check:'Verifique o WhatsApp'}[state];
    const message=panel.querySelector('[data-load-message]');
    if(message.textContent!==text)message.textContent=text;
    bar.hidden=state!=='loading';
    const percent=state==='loading'?nativeProgress():null;
    if(percent===null)bar.removeAttribute('value');
    else if(bar.getAttribute('value')!==String(percent))bar.value=percent;
    action.hidden=state==='loading'||state==='ready';
    action.textContent=state==='link'?'Conectar':'Abrir';
  }
  function select(name, focus=false, child=null, date=null) {
    if(!Object.hasOwn(names,name) && name!=='account')return;
    if(child && !submenus[name]?.some(([key])=>key===child))return;
    if(child)sections[name]=child;
    if(!root) return;
    if(view===name && focus && !child) return;
    view=name;
    doc.dataset.carluzView=name;
    setInert(name!=='whatsapp');
    const activeChild=submenus[name]?.find(([key])=>key===sections[name]);
    root.querySelector('.module-heading').hidden=name==='whatsapp';
    root.querySelector('h1').textContent=activeChild?.[1] || ({whatsapp:'WhatsApp',agenda:'Calendário',account:'Conta Google',notes:'Carluz Web'})[name] || names[name];
    for(const button of root.querySelectorAll('[data-subview]')){
      const current=button.dataset.parent===name && button.dataset.subview===sections[name];
      button.classList.toggle('section-child',current);
      if(current)button.setAttribute('aria-current','page');
      else button.removeAttribute('aria-current');
    }
    for(const el of root.querySelectorAll('[data-view]')) {
      if(el.dataset.view===name)el.setAttribute('aria-current','page');
      else el.removeAttribute('aria-current');
    }
    root.querySelector('#section-whatsapp').hidden=name!=='whatsapp';
    root.querySelector('.toolbar').dataset.module=name;
    root.querySelector('.notes-search-route').hidden=name!=='notes';
    root.querySelector('.filter-slot').hidden=name!=='whatsapp';
    setSettings(false);
    for(const group of root.querySelectorAll('[data-children]'))group.hidden=group.dataset.children!==name;
    for(const button of root.querySelectorAll('[data-view]')) {
      if(button.hasAttribute('aria-controls'))button.setAttribute('aria-expanded',String(button.dataset.view===name));
      button.classList.toggle('section-open',button.dataset.view===name);
    }
    syncGooglePanel(date);
    if(name==='whatsapp')nativeNav();
    else if(whatsappState()==='ready')nativeNav();
    updateNotice();updateSummary();
    if(focus && name==='whatsapp' && priorFocus?.isConnected && activeApp.contains(priorFocus) && priorFocus.getClientRects().length)priorFocus.focus({preventScroll:true});
  }
  function detach() {
    if(!root) return;
    chrome.runtime.onMessage.removeListener(openWorkspace);
    focusController?.abort();summarySize.disconnect();summarySide=null;
    clearTimeout(noticeTimer);loadState='initial';readyNotice=false;settingsOpen=false;
    setInert(false);unsetRail();
    root.host.remove();root=null;activeApp=null;priorFocus=null;view='whatsapp';lastTheme=undefined;
    for(const attr of ['data-carluz','data-carluz-view','data-cl-native-pane','data-cl-adjustment-open'])
      doc.removeAttribute(attr);
    for(const token of ['card','line','bg','text','muted','soft','accent'])doc.style.removeProperty('--cl-'+token);
  }
  function navSection(key,label) {
    return '<button type="button" data-view="'+key+'" aria-label="'+label+'"><span class="dock-tile">'+icon(key)+'</span></button>';
  }
  function toolbarSection(key,children) {
    return '<div class="subnav" role="group" aria-label="'+names[key]+'" id="section-'+key+'" data-children="'+key+'" hidden>'+
      children.map(([id,title,glyphName])=>'<button type="button" data-parent="'+key+'" data-subview="'+id+'" title="'+title+'" aria-label="'+title+'">'+icon(glyphName)+'</button>').join('')+'</div>';
  }
  function openWorkspace(message, sender, respond) {
    if(sender.id!==chrome.runtime.id || sender.tab || message?.openCarluzWorkspace!==true)return;
    select('agenda',false,'calendar');
    respond(true);
  }
  function mount(app, initial='agenda') {
    activeApp=app;
    focusController=new AbortController();
    app.addEventListener('click',event=>{
      const path=event.composedPath();
      const route=[...actions].find(([,control])=>path.includes(control));
      if(route)nativeContext(route[0]);
      else if(settingsControl && path.includes(settingsControl))nativeContext('Ajustes');
      else if(profileControl && path.includes(profileControl))nativeContext(settingsControl?'Perfil':'Ajustes');
      else if(event.target.closest?.('#pane-side'))nativeContext('Conversas');
    },{capture:true,signal:focusController.signal});
    app.addEventListener('focusin',event=>{if(view==='whatsapp' && !nativeRail?.contains(event.target))priorFocus=event.target;},{signal:focusController.signal});
    const host=document.createElement('div');host.id=id;
    root=host.attachShadow({mode:'open'});
    root.innerHTML=`
      <style>
      :host{all:initial;--bg:#f7f7fb;--sidebar:#f5f4fa;--card:#fff;--text:#171f30;--secondary:#616b80;--line:#e1e2ee;--accent:#891436;--soft:#f5e9ed;font:13px system-ui,sans-serif;color:var(--text)}
      :host([data-dark]){--bg:#11131c;--sidebar:#181a25;--card:#1c1e29;--text:#f4f4fa;--secondary:#b1b6c8;--line:#33364a;--accent:#ff9ab5;--soft:#3c2432}
      *{box-sizing:border-box}[hidden]{display:none!important}
      button{font:inherit;color:inherit;cursor:pointer}button:focus-visible{outline:2px solid var(--accent);outline-offset:-2px}
      .canvas{position:fixed;inset:0;background:
        radial-gradient(ellipse 280px 105px at 48% 100%,color-mix(in srgb,var(--accent) 11%,transparent),transparent),
        radial-gradient(ellipse 160px 85px at 57% 100%,#8396d822,transparent),var(--bg);
        z-index:1;pointer-events:none}
      .dock-zone{position:fixed;z-index:6;inset:auto 0 0;height:var(--cl-bottom);
        border-top:1px solid var(--line);background:color-mix(in srgb,var(--bg) 78%,var(--line));pointer-events:none}
      .dock{pointer-events:auto;--glass-fill:color-mix(in srgb,var(--card) 42%,transparent);--glass-edge:#ffffffca;--glass-light:#ffffffb8;
        position:absolute;bottom:var(--cl-dock-gap);left:50%;transform:translateX(-50%);
        z-index:6;display:flex;align-items:center;justify-content:center;gap:5px;padding:4px 7px 6px;
        max-width:calc(100% - 16px);border-radius:24px;border:1px solid var(--glass-edge);
        background:
          radial-gradient(ellipse at 17% -28%,var(--glass-light),transparent 63%),
          linear-gradient(144deg,color-mix(in srgb,var(--card) 50%,transparent),transparent 52%),
          var(--glass-fill);
        -webkit-backdrop-filter:blur(22px) saturate(150%);backdrop-filter:blur(22px) saturate(150%);
        box-shadow:inset 0 1px 1px #ffffffa8,inset 0 -1px 1px #ffffff96,
          0 2px 0 color-mix(in srgb,var(--line) 75%,transparent),0 7px 18px #1d153321}
      :host([data-dark]) .dock{--glass-fill:color-mix(in srgb,var(--card) 42%,transparent);
        --glass-edge:#ffffff38;--glass-light:#ffffff25;
        box-shadow:inset 0 1px 1px #ffffff30,inset 0 -1px 1px #ffffff12,0 7px 20px #0007}
      .dock button{position:relative;display:grid;place-items:center;width:38px;height:38px;padding:0;border:0;background:transparent;border-radius:14px;isolation:isolate}
      .dock-tile{display:grid;place-items:center;width:33px;height:33px;border-radius:10px;color:var(--text);
        background:linear-gradient(158deg,color-mix(in srgb,var(--card) 94%,transparent),color-mix(in srgb,var(--card) 45%,transparent));
        box-shadow:inset 0 1px 1px var(--glass-light),inset 0 0 0 1px color-mix(in srgb,var(--line) 92%,transparent),0 3px 6px #15152620;
        transition:transform 170ms cubic-bezier(.2,.78,.28,1.22);transform-origin:center bottom}
      .dock-tile svg{width:19px;height:19px}
      .dock button[aria-current="page"] .dock-tile{color:var(--accent);background:linear-gradient(155deg,var(--card),var(--soft));box-shadow:inset 0 1px 1px var(--glass-light),inset 0 0 0 1px color-mix(in srgb,var(--accent) 30%,var(--line)),0 3px 6px #15152620}
      .dock button[aria-current="page"]::before{content:"";position:absolute;left:calc(50% - 2px);bottom:-4px;width:4px;height:4px;border-radius:50%;background:var(--accent)}
      .dock button::after{content:attr(aria-label);position:absolute;left:50%;bottom:calc(100% + 13px);transform:translateX(-50%);
        white-space:nowrap;padding:5px 9px;border:1px solid var(--line);border-radius:9px;background:var(--card);color:var(--text);
        box-shadow:0 3px 12px #15152618;opacity:0;pointer-events:none;transition:opacity 140ms;font-size:12px;font-weight:600}
      .dock button:focus-visible{z-index:2}.dock button:focus-visible .dock-tile{transform:translateY(-2px) scale(1.12)}
      .dock button:focus-visible::after{opacity:1}
      @media(hover:hover) and (pointer:fine){
        .dock button:hover{z-index:2}.dock button:hover .dock-tile{transform:translateY(-3px) scale(1.2)}
        .dock button:hover::after{opacity:1}.dock button:hover+button .dock-tile,.dock button:has(+button:hover) .dock-tile{transform:translateY(-1px) scale(1.07)}
      }
      @media(prefers-reduced-motion:reduce){.dock button::after,.dock-tile{transition:none}.dock button .dock-tile{transform:none!important}}
      @media(forced-colors:active){.dock,.dock-tile{background:Canvas;border:1px solid ButtonText}.dock button[aria-current] .dock-tile{border:2px solid Highlight}.dock button[aria-current]::before{background:Highlight}}
      .subnav button:hover,.subnav button[aria-current],.profile-route:hover,.profile-route[aria-expanded=true]{background:var(--soft);color:var(--accent)}
      .toolbar{position:fixed;inset:4px var(--cl-gutter) auto calc(var(--cl-left) + var(--cl-gutter));z-index:5;height:var(--cl-toolbar);display:flex;align-items:center;justify-content:space-between;gap:12px;padding:0 14px;background:var(--card);border:1px solid var(--line);border-radius:15px}
      .toolbar:not([data-module=whatsapp]){height:calc(var(--cl-top) - 9px);padding-inline:var(--cl-gutter)}
      .module-heading{display:flex;align-items:baseline;gap:10px;min-width:0}.module-heading h1{font-size:clamp(15px,2vw,19px);letter-spacing:-.6px;margin:0}
      .toolbar:not([data-module=whatsapp]) .subnav{padding:2px;border-radius:13px;border:1px solid var(--line);background:var(--card)}
      .filter-slot{flex:1 1 auto;min-width:0}
      .tools-slot{display:flex;align-items:center;gap:4px;position:relative;margin-inline-start:auto;min-width:0}
      .subnav{display:flex;align-items:center;gap:3px;overflow-x:auto;scrollbar-width:thin}
      .subnav button,.profile-route{display:grid;place-items:center;flex:0 0 32px;width:32px;height:32px;border:0;border-radius:10px;background:transparent}
      .subnav .nav-label{display:none}
      .settings-list{position:absolute;inset:calc(100% + 10px) 0 auto auto;min-width:190px;padding:5px;background:var(--card);border:1px solid var(--line);border-radius:12px;box-shadow:0 8px 22px #15152620}
      .settings-empty{font-size:11px;margin:6px;color:var(--secondary);line-height:1.35}
      .settings-list button{display:flex;align-items:center;gap:8px;min-height:36px;width:100%;border:0;border-radius:8px;padding:0 7px;text-align:left;background:transparent}
      .settings-list button:hover{background:var(--soft)}.settings-list svg{flex:none}
      .profile-route img,.profile-fallback{width:27px;height:27px;border-radius:50%;object-fit:cover}.profile-fallback{display:grid;place-items:center;background:var(--soft);color:var(--accent)}
      @media(max-width:780px){
        .toolbar[data-module=whatsapp]{display:grid;grid-template-columns:minmax(0,1fr);align-content:center;gap:0;padding-inline:7px}
        .toolbar[data-module=whatsapp] .filter-slot{grid-row:2}
        .toolbar[data-module=whatsapp] .tools-slot{grid-row:1;max-width:100%}
        :host-context(html[data-cl-native-pane]) .toolbar[data-module=whatsapp],
        :host-context(html:has(#app [data-carluz-secondary-pane])) .toolbar[data-module=whatsapp]{display:flex;gap:4px}
        .module-heading h1{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
        .toolbar:not([data-module=whatsapp]){padding-inline:7px}
      }
      .screen{position:fixed;inset:var(--cl-top) var(--cl-gutter) var(--cl-bottom) calc(var(--cl-left) + var(--cl-gutter));z-index:3;overflow:auto}
      .google-frame{width:calc(100% - var(--cl-left) - 2 * var(--cl-gutter));height:calc(100% - var(--cl-top) - var(--cl-bottom));border:0;background:var(--bg)}
      .chat-agenda{position:fixed;inset:var(--summary-top,0) var(--cl-gutter) var(--cl-bottom) var(--summary-start);width:calc(100% - var(--summary-start) - var(--cl-gutter));height:calc(100% - var(--summary-top,0px) - var(--cl-bottom));z-index:3;border:0;background:var(--bg)}
      :host-context(html:has(#app #main > footer,#app #main [contenteditable="true"],#app [data-testid="conversation-panel-messages"])) .chat-agenda,
      :host-context(html[data-carluz-media-open]) .chat-agenda,
      :host-context(html[data-cl-native-pane]) .chat-agenda,
      :host-context(html:has(#app [data-carluz-secondary-pane])) .chat-agenda{display:none}
      :host-context(html[data-cl-native-pane]) .toolbar[data-module=whatsapp] .filter-slot,
      :host-context(html:has(#app [data-carluz-secondary-pane])) .toolbar[data-module=whatsapp] .filter-slot{display:none}
      :host-context(html[data-cl-native-pane]) .toolbar[data-module=whatsapp] .module-heading{display:flex!important}
      .load-notice{position:fixed;right:22px;bottom:calc(var(--cl-bottom) + 10px);z-index:4;width:min(250px,calc(100vw - var(--cl-left) - 32px));padding:12px 14px;border-radius:13px;border:1px solid var(--line);background:var(--card);box-shadow:0 6px 25px #17152a1b}
      .load-notice p{margin:0;font-size:13px;font-weight:650;color:var(--text)}.load-notice progress{display:block;margin:8px 0 0;width:100%;height:5px;accent-color:var(--accent)}.load-notice button{margin-top:8px;padding:5px 9px;border-radius:7px;border:1px solid var(--line);background:var(--soft);color:var(--accent)}
      :host-context(html[data-carluz-view=notes]) .canvas{background:#e2e5ec}
      :host([data-dark]):host-context(html[data-carluz-view=notes]) .canvas{background:#11141e}
      :host-context(html[data-carluz-view=notes]) .google-frame{background:transparent}
      :host-context(html[data-carluz-view=notes]) .dock-zone{border:0;background:transparent}
      :host-context(html[data-carluz-view=notes]) .dock{gap:16px;width:min(390px,calc(100% - 32px));padding:7px 20px;border-radius:999px;box-shadow:inset 0 1px 1px var(--glass-light),0 7px 23px #28364b24}
      :host-context(html[data-carluz-view=notes]) .dock button{width:72px;height:48px;border-radius:999px}
      :host-context(html[data-carluz-view=notes]) .dock-tile{width:100%;height:44px;border-radius:999px}
      :host-context(html[data-carluz-view=notes]) .dock-tile svg{width:26px;height:26px}
      :host-context(html[data-carluz-view=notes]) .dock button[aria-current=page]::before{display:none}
      /* Conversas: one centered strip; labels and actions have the same vertical center. */
      .toolbar[data-module=whatsapp]{justify-content:center;gap:14px}
      .toolbar[data-module=whatsapp] .filter-slot{flex:0 1 auto;min-width:0;max-width:100%}
      .toolbar[data-module=whatsapp] .tools-slot{flex:0 1 auto;min-width:0;margin-inline-start:0;gap:5px;justify-content:center}
      .toolbar[data-module=whatsapp] #section-whatsapp{justify-content:safe center;flex:0 1 auto;min-width:0;gap:3px;max-width:100%;overflow-x:auto;overflow-y:hidden}
      .toolbar[data-module=whatsapp] #section-whatsapp button{
        display:inline-flex;align-items:center;justify-content:center;gap:5px;flex:0 0 auto;width:auto;min-width:0;height:32px;padding:0 8px;border-radius:999px;white-space:nowrap;font-size:12px;font-weight:570;
      }
      .toolbar[data-module=whatsapp] #section-whatsapp button svg{flex:none;width:17px;height:17px}
      .toolbar[data-module=whatsapp] #section-whatsapp .nav-label{display:inline}
      .toolbar[data-module=whatsapp] .profile-route{display:inline-flex;align-items:center;justify-content:center;gap:5px;width:auto;flex:0 0 auto;padding:0 7px;border-radius:999px}
      .toolbar[data-module=whatsapp] .profile-route .profile-label{display:inline;font-size:12px;font-weight:570;white-space:nowrap}
      .profile-label{display:none}
      @media(max-width:1180px){
        .toolbar[data-module=whatsapp]{display:grid;grid-template-columns:minmax(0,1fr);grid-template-rows:auto auto;align-content:center;gap:2px;padding-inline:8px}
        .toolbar[data-module=whatsapp] .filter-slot{grid-row:1;justify-self:center;width:100%;max-width:max-content}
        .toolbar[data-module=whatsapp] .tools-slot{grid-row:2;justify-self:center;max-width:100%;width:max-content}
        :host-context(html[data-cl-native-pane]) .toolbar[data-module=whatsapp],
        :host-context(html:has(#app [data-carluz-secondary-pane])) .toolbar[data-module=whatsapp]{display:flex;gap:6px}
        :host-context(html[data-cl-native-pane]) .toolbar[data-module=whatsapp] .tools-slot,
        :host-context(html:has(#app [data-carluz-secondary-pane])) .toolbar[data-module=whatsapp] .tools-slot{justify-content:safe center;min-width:0}
      }
      .toolbar[data-module=notes]{inset:10px var(--cl-gutter) auto;height:calc(var(--cl-top) - 23px);border-radius:999px;padding:0 18px 0 24px;background:color-mix(in srgb,var(--card) 78%,transparent);border-color:#ffffffa8;box-shadow:0 7px 19px #29374e17;backdrop-filter:blur(20px) saturate(130%)}
      :host([data-dark]) .toolbar[data-module=notes]{border-color:#ffffff20;box-shadow:0 7px 19px #0005}
      .toolbar[data-module=notes] .module-heading h1{font-size:clamp(18px,2vw,26px);font-weight:760;letter-spacing:-.04em}
      .toolbar[data-module=notes] .tools-slot{gap:8px}
      .notes-search-route{display:grid;place-items:center;width:38px;height:38px;border-radius:50%;border:0;background:color-mix(in srgb,var(--card) 60%,var(--line))}
      .notes-search-route:hover{color:var(--accent);background:var(--soft)}
      .toolbar[data-module=notes] .profile-route{width:40px;height:40px;flex-basis:40px;border-radius:50%}
      .toolbar[data-module=notes] .profile-route img,.toolbar[data-module=notes] .profile-fallback{width:36px;height:36px}
      @media(max-width:720px){:host-context(html[data-carluz-view=notes]) .dock{gap:6px;padding:4px 10px;width:min(320px,calc(100% - 24px))}.toolbar[data-module=notes]{padding-inline:16px}}
      </style>
      <div class="canvas"></div>
      <div class="dock-zone"><nav class="dock" aria-label="Dock do Carluz">${Object.entries(names).map(([key,label])=>navSection(key,label)).join('')}</nav></div>
      <div class="toolbar" role="region" aria-label="Navegação superior do Carluz">
      <div class="module-heading" hidden><h1></h1></div><div class="filter-slot"></div><div class="tools-slot">
      ${Object.entries(submenus).map(([key,items])=>toolbarSection(key,items)).join('')}
      <div id="section-whatsapp" class="subnav" role="group" aria-label="Seções do WhatsApp" hidden></div>
      <button type="button" class="notes-search-route" aria-label="Buscar anotações" title="Buscar anotações" hidden>${icon('search')}</button>
      <button type="button" class="profile-route" title="Ajustes" aria-label="Ajustes" aria-controls="carluz-settings-menu" aria-expanded="false"><span class="profile-fallback">${icon('settings')}</span><img alt="" referrerpolicy="no-referrer" hidden><span class="profile-label">Perfil</span></button>
      <div class="settings-list" id="carluz-settings-menu" hidden><button type="button" data-adjustment="profile" title="Meu perfil" hidden>${icon('profile')}<span class="nav-label">Meu perfil</span></button><button type="button" data-adjustment="settings" title="Configurações do WhatsApp" hidden>${icon('settings')}<span class="nav-label">Configurações do WhatsApp</span></button><button type="button" data-google-account>${icon('profile')}<span>Conta Google</span></button><p class="settings-empty">Aguardando o WhatsApp.</p></div></div></div>
      <iframe class="screen google-frame" title="Ferramentas Google do Carluz" referrerpolicy="no-referrer" hidden></iframe>
      <iframe class="chat-agenda" title="Resumo da Agenda no WhatsApp" referrerpolicy="no-referrer" hidden></iframe>
      <div class="load-notice" hidden><p data-load-message role="status"></p><progress aria-label="Carregamento do WhatsApp" max="100"></progress><button type="button">Abrir</button></div>`;
    const profileButton=root.querySelector('.profile-route'), avatar=profileButton.querySelector('img');
    avatar.addEventListener('load',()=>{if(avatar.hasAttribute('src')){avatar.hidden=false;profileButton.querySelector('.profile-fallback').hidden=true;}});
    avatar.addEventListener('error',()=>{avatar.hidden=true;profileButton.querySelector('.profile-fallback').hidden=false;});
    profileButton.addEventListener('click',()=>setSettings(!settingsOpen));
    root.querySelector('.notes-search-route').addEventListener('click',()=>{
      const frame=root.querySelector('.google-frame');
      if(view==='notes' && frame.dataset.route==='notes'){
        frame.focus();
        frame.contentWindow?.postMessage({carluzFocusNotes:true},googleOrigin);
      }
    });
    document.addEventListener('pointerdown',e=>{
      if(settingsOpen && !e.composedPath().includes(root.querySelector('.tools-slot')))setSettings(false);
    },{signal:focusController.signal});
    document.addEventListener('keydown',e=>{
      if(settingsOpen && e.key==='Escape'){setSettings(false);profileButton.focus();e.preventDefault();}
    },{signal:focusController.signal});
    for(const button of root.querySelectorAll('[data-adjustment]'))button.addEventListener('click',()=>{
      const type=button.dataset.adjustment;
      const native=type==='profile'?profileControl:settingsControl||profileControl;
      if(!native?.isConnected)return;
      if(view!=='whatsapp')select('whatsapp',true);
      nativeContext(type==='profile'?'Perfil':'Ajustes');
      native.click();
      setSettings(false);
    });
    const summary=root.querySelector('.chat-agenda');
    const options={signal:focusController.signal};
    for(const frame of root.querySelectorAll('iframe')) frame.addEventListener('load',()=>sendTheme(frame),options);
    window.addEventListener('message',event=>{
      if(event.origin!==googleOrigin)return;
      if(event.data?.carluzOpenAccount===true &&
          (event.source===summary.contentWindow || event.source===root.querySelector('.google-frame').contentWindow)){
        select('account',true);
        return;
      }
      if(event.source!==summary.contentWindow)return;
      const date=event.data?.carluzOpenDate;
      if(typeof date==='string' && /^\d{4}-\d{2}-\d{2}$/.test(date)) select('agenda',true,'calendar',date);
    },options);
    root.querySelector('[data-google-account]').addEventListener('click',()=>select('account',true));
    chrome.runtime.onMessage.addListener(openWorkspace);
    root.querySelectorAll('[data-subview]').forEach(el=>el.addEventListener('click',()=>select(el.dataset.parent,true,el.dataset.subview)));
    root.querySelectorAll('[data-view]').forEach(el=>el.addEventListener('click',()=>select(el.dataset.view,true)));
    root.querySelector('.load-notice button').addEventListener('click',()=>select('whatsapp',true));
    doc.setAttribute('data-carluz','');theme();document.body.append(host);select(initial);
  }
  function reconcile() {
    if(!root && document.getElementById(id))return;
    const app=document.querySelector('#app');
    if(!app){detach();return;}
    if(activeApp!==app){const initial=root?view:'agenda';detach();mount(app,initial);}
    else {theme();nativeNav();updateNotice();updateSummary();}
  }
  if(document.getElementById(id))return;
  let pending=false;
  const schedule=()=>{if(pending)return;pending=true;requestAnimationFrame(()=>{pending=false;reconcile();});};
  const observer=new MutationObserver(schedule);
  observer.observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:['aria-selected','aria-current','aria-pressed','aria-label','title','src','value','max','aria-valuenow','aria-valuemax','role','data-ref','data-testid','data-carluz-secondary-pane','contenteditable']});
  const themeObserver=new MutationObserver(schedule);
  themeObserver.observe(document.body,{attributes:true,attributeFilter:['class','data-theme']});
  themeObserver.observe(doc,{attributes:true,attributeFilter:['data-theme','data-carluz-media-open','data-cl-native-pane','data-cl-adjustment-open']});
  addEventListener('resize',schedule);
  document.addEventListener('visibilitychange',schedule);
  setInterval(()=>{if(!document.hidden)updateSummary();},60000);
  reconcile();
})();
