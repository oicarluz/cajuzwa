(() => {
  'use strict';
  const doc=document.documentElement;
  const controls='button,[role="button"],[role="tab"],[role="checkbox"],[role="radio"],[tabindex="0"][aria-label]';
  const builtin={
    inbox:/^(não lidas?|nao lidas?|unread|entrada)$/i,
    all:/^(tudo|todas|todos|all)$/i,
    groups:/^(grupos|groups)$/i
  };
  const extras=[['inbox','Entrada'],['all','Todas'],['communities','Comunidades'],['groups','Grupos'],['locked','Trancadas']];
  const titles={
    inbox:'Conversas não lidas no WhatsApp',all:'Todas as conversas',groups:'Grupos do WhatsApp',
    locked:'Abre a pasta protegida do próprio WhatsApp'
  };
  let native, host, root, list, side, signature='', frame=false, comp=[], requestedFilter=null;
  const pillSize=new ResizeObserver(updateActive);
  const label=el=>(el.getAttribute('aria-label') || el.getAttribute('title') || el.textContent || '').trim().replace(/\s+/g,' ');
  const strip=x=>x.replace(/\s+\(?\d+\)?$/,'').replace(/^(n[aã]o lidas?|unread|grupos|groups|tudo|todas?)\d+$/i,'$1');
  const state=el=>el && ['aria-selected','aria-pressed','aria-current','aria-checked','data-state','data-active','data-selected'].some(k=>['true','page','active','selected','checked','on'].includes(el.getAttribute(k)));
  const available=el=>Boolean(el?.isConnected && !el.disabled && el.getAttribute('aria-disabled')!=='true');
  // Forward one full activation to the live native control. Some WhatsApp builds
  // listen to pointer/mouse events on role=button rather than a native <button>.
  function activateNative(el){
    if(!available(el))return false;
    const b=el.getBoundingClientRect(), clientX=b.left+b.width/2,clientY=b.top+b.height/2;
    const options={bubbles:true,cancelable:true,composed:true,view:window,button:0,clientX,clientY};
    for(const type of ['pointerdown','mousedown','pointerup','mouseup']){
      if(!el.isConnected)return true;
      const down=type.endsWith('down');
      const EventClass=type.startsWith('pointer')?window.PointerEvent:window.MouseEvent;
      if(EventClass)el.dispatchEvent(new EventClass(type,{...options,buttons:down?1:0,...(type.startsWith('pointer')?{pointerId:1,pointerType:'mouse',isPrimary:true}:{})}));
    }
    if(el.isConnected)el.dispatchEvent(new MouseEvent('click',{...options,buttons:0,detail:1}));
    return true;
  }
  const leaf=el=>!el.parentElement?.closest(controls);
  const actionable=(region)=>[...region.querySelectorAll(controls)].filter(e=>leaf(e)&&!e.closest('[role="menu"],[role="dialog"]'));
  function findNative(nextSide,nextList){
    const explicit=nextSide.querySelector('[data-testid="chat-list-filters"],[data-testid="chat-filters"],[role="tablist"]');
    const matches=(box)=>{const a=actionable(box);return a.some(e=>builtin.all.test(strip(label(e)))) && a.some(e=>builtin.groups.test(strip(label(e))));};
    if(explicit && !nextList.contains(explicit) && matches(explicit))return explicit;
    const candidates=actionable(nextSide).filter(el=>!nextList.contains(el));
    const base=candidates.find(el=>builtin.all.test(strip(label(el))));
    for(let node=base?.parentElement;node && node!==nextSide && !node.contains(nextList);node=node.parentElement){
      if(matches(node) && (node===native || node.getBoundingClientRect().height<=86))return node;
    }
    return null;
  }
  function findLocked(){
    if(!list)return null;
    const re=/^(conversas trancadas|locked chats|chats bloqueados|conversas bloqueadas)$/i;
    const named=[...list.querySelectorAll('[aria-label],[title]')].find(e=>re.test(e.getAttribute('aria-label')||e.getAttribute('title')||''));
    if(named)return named.closest(controls+',[tabindex="0"]');
    const entry=[...list.querySelectorAll('[data-icon*="lock"]')].slice(0,8).map(e=>e.closest(controls)).find(e=>e&&re.test(label(e)));
    if(entry)return entry;
    const text=[...list.querySelectorAll('span,div[dir]')].find(e=>re.test(e.textContent.trim()) && !e.querySelector('span,div[dir]'));
    return text?.closest(controls+',[tabindex="0"],[role="row"]')||null;
  }
  function routeCommunities(){
    const shell=document.getElementById('carluz-workspace')?.shadowRoot;
    const item=shell?.querySelector('[data-native-route="Comunidades"]');
    if(item?.isConnected)return item;
    const app=document.querySelector('#app');
    return [...app?.querySelectorAll('button[aria-label],[role="button"][aria-label]')||[]].find(e=>!side?.contains(e)&&/^(comunidades|communities)$/i.test(e.getAttribute('aria-label')||''))||null;
  }
  function updateActive(){
    const bar=root?.querySelector('.strip');
    if(!bar)return;
    const active=bar.querySelector('button[aria-pressed="true"]');
    bar.toggleAttribute('data-active',Boolean(active));
    if(!active)return;
    bar.style.setProperty('--pill-left',active.offsetLeft+'px');
    bar.style.setProperty('--pill-width',active.offsetWidth+'px');
  }
  function remove(){
    pillSize.disconnect();
    native?.removeAttribute('data-carluz-native-pills');
    native?.removeAttribute('data-carluz-pills-reveal');
    host?.remove();
    native=host=root=list=side=null;signature='';comp=[];
  }
  function mount(rail){
    native=rail;
    native.setAttribute('data-carluz-native-pills','');
    host=document.createElement('div');host.id='carluz-conversation-pills';
    root=host.attachShadow({mode:'open'});
    root.innerHTML=`<style>
      :host{display:block;min-width:0;max-width:100%;color:var(--cl-text);font:13px system-ui,sans-serif}
      .strip{position:relative;isolation:isolate;display:flex;align-items:center;justify-content:safe center;gap:5px;overflow-x:auto;overflow-y:hidden;padding:3px 1px;scrollbar-width:thin;
        scrollbar-color:var(--cl-line) transparent}
      button{position:relative;z-index:1;flex:none;min-height:30px;padding:0 10px;border:1px solid var(--cl-line);border-radius:999px;
        color:var(--cl-text);background:color-mix(in srgb,var(--cl-card) 83%,transparent);
        font:600 12px system-ui,sans-serif;white-space:nowrap;cursor:pointer;transition:background-color 160ms,border-color 160ms}
      button:hover{background:var(--cl-soft)}
      .strip[data-active]::before{content:"";position:absolute;inset:3px auto auto 0;width:var(--pill-width);height:30px;
        transform:translateX(var(--pill-left));border-radius:999px;background:var(--cl-soft);
        transition:transform 170ms ease,width 170ms ease;pointer-events:none}
      button[aria-pressed="true"]{background:transparent;color:var(--cl-accent);border-color:color-mix(in srgb,var(--cl-accent) 38%,var(--cl-line))}
      button:focus-visible{outline:2px solid var(--cl-accent);outline-offset:-2px}
      [aria-disabled="true"]{color:var(--cl-muted);cursor:not-allowed;opacity:.65}
      .info{position:absolute;top:100%;margin:3px 0;padding:6px 9px;border-radius:8px;background:var(--cl-card);border:1px solid var(--cl-line);color:var(--cl-muted);font-size:11px} .info:empty{display:none}
      @media(prefers-reduced-motion:reduce){button,.strip[data-active]::before{transition:none}}
    </style><div class="strip" role="group" aria-label="Etiquetas de conversas"></div><p class="info" role="status"></p>`;
    const slot=document.getElementById('carluz-workspace')?.shadowRoot?.querySelector('.filter-slot');
    slot ? slot.append(host) : rail.before(host);
    const bar=root.querySelector('.strip');
    pillSize.observe(bar);
    bar.addEventListener('keydown',e=>{
      if(!['ArrowLeft','ArrowRight','Home','End'].includes(e.key))return;
      const buttons=[...bar.querySelectorAll('button')], i=buttons.indexOf(root.activeElement);
      if(i<0)return;
      const to=e.key==='Home'?0:e.key==='End'?buttons.length-1:Math.max(0,Math.min(buttons.length-1,i+(e.key==='ArrowRight'?1:-1)));
      e.preventDefault();buttons[to]?.focus();
    });
  }
  function run(){
    const app=doc.dataset.carluzView==='whatsapp'?document.querySelector('#app'):null;
    const nextSide=app?.querySelector('#side'), nextList=nextSide?.querySelector('#pane-side');
    if(!nextList || doc.hasAttribute('data-cl-native-pane') || app.querySelector('[data-carluz-secondary-pane]')){remove();return;}
    const rail=findNative(nextSide,nextList);
    if(!rail){remove();return;}
    if(rail!==native || !host?.isConnected){remove();mount(rail);}
    side=nextSide;list=nextList;
    const items=actionable(rail), occupancy=new Set();
    const rows=extras.map(([key,title])=>{
      let node=null;
      if(builtin[key])node=items.find(el=>builtin[key].test(strip(label(el))));
      if(key==='communities')node=routeCommunities();
      if(key==='locked')node=findLocked();
      if(node)occupancy.add(node);
      return {key,title,node,ready:available(node)};
    });
    const occurrences=new Map();
    for(const node of items){
      if(occupancy.has(node))continue;
      const title=label(node);
      if(/^instagram$/i.test(strip(title)))continue;
      const more=!title || /^(mais( filtros| etiquetas| listas)?|more( filters| labels)?|show more)$/i.test(title);
      const name=more?'Mais':title.slice(0,56);
      const occurrence=(occurrences.get(name)||0)+1;occurrences.set(name,occurrence);
      rows.push({key:'native:'+name+':'+occurrence,title:name,node,ready:available(node),more});
    }
    const stateKey=rows.map(r=>[r.key,r.title,r.ready,r.more||false]);
    const key=JSON.stringify(stateKey);
    comp=rows;
    if(key!==signature){
      signature=key;
      const bar=root.querySelector('.strip'), scroll=bar.scrollLeft, focused=root.activeElement?.dataset?.pill;
      bar.replaceChildren();
      for(const row of rows){
        const b=document.createElement('button');b.type='button';b.dataset.pill=row.key;
        b.textContent=row.title;b.title=titles[row.key]||row.title;
        b.setAttribute('aria-disabled',String(!row.ready));
        b.addEventListener('click',()=>{
          // The native list may have been replaced since this pill was painted.
          // Refresh the mapping rather than dispatching to a detached filter.
          run();
          const r=comp.find(x=>x.key===b.dataset.pill), info=root?.querySelector('.info');
          if(!available(r?.node)){
            if(info)info.textContent=r?.key==='locked'?'A pasta só abre se estiver disponível no próprio WhatsApp.':'Este atalho não está disponível nesta tela.';
            return;
          }
          if(info)info.textContent='';
          if(r.more){
            // Keep the genuine control visible as the popover's anchor; activate
            // it on every click, including when the native menu needs closing.
            native.setAttribute('data-carluz-pills-reveal','');
          } else if(native.hasAttribute('data-carluz-pills-reveal')){
            native.removeAttribute('data-carluz-pills-reveal');
          }
          if(r.key==='communities'){
            // The proxy in the shell already routes one click to the native UI.
            r.node.click();
          }else if(activateNative(r.node) && !r.more && r.key!=='locked'){
            requestedFilter=r.key;
          }
          schedule();
        });
        bar.append(b);
      }
      bar.scrollLeft=scroll;
      if(focused)[...bar.children].find(x=>x.dataset.pill===focused)?.focus({preventScroll:true});
    }
    const filters=rows.filter(r=>!r.more && !['locked','communities'].includes(r.key));
    const nativeActive=filters.find(r=>state(r.node));
    if(nativeActive)requestedFilter=nativeActive.key;
    for(const b of root.querySelectorAll('[data-pill]')){
      const r=filters.find(x=>x.key===b.dataset.pill);
      if(r)b.setAttribute('aria-pressed',String(r.ready && (nativeActive ? r===nativeActive : r.key===requestedFilter)));
    }
    updateActive();
  }
  function schedule(){if(frame)return;frame=true;requestAnimationFrame(()=>{frame=false;run();});}
  document.addEventListener('pointerdown',e=>{
    if(!native?.hasAttribute('data-carluz-pills-reveal'))return;
    const path=e.composedPath();
    if(path.includes(host)||path.includes(native)||path.some(x=>x instanceof Element && x.matches('[role="menu"],[role="dialog"],[role="menuitem"]')))return;
    native.removeAttribute('data-carluz-pills-reveal');
  },true);
  document.addEventListener('keydown',e=>{
    if(e.key==='Escape')native?.removeAttribute('data-carluz-pills-reveal');
  });
  const observer=new MutationObserver(schedule);
  observer.observe(document.body,{childList:true,subtree:true,attributes:true,
    attributeFilter:['aria-selected','aria-pressed','aria-current','aria-checked','aria-disabled','aria-label','data-state','data-active','data-selected','disabled','data-carluz-secondary-pane']});
  observer.observe(doc,{attributes:true,attributeFilter:['data-carluz-view','data-cl-native-pane']});
  schedule();
})();
