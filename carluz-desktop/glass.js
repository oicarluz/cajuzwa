(() => {
  'use strict';
  const doc = document.documentElement;
  const controlSelector='button,[role="button"],[role="tab"]';
  const all=/^(tudo|todas|todos|all)$/i;
  const secondary=/^(não lidas|nao lidas|unread|grupos|groups|favoritas|favorites)$/i;
  let rail, activeWidgets=[], pending=false;
  const resize=new ResizeObserver(schedule);
  function label(el){
    return (el.getAttribute('aria-label') || el.textContent || '').trim().replace(/\s*\(?\d+\)?$/,'');
  }
  function identify(side){
    const native=side.querySelector('[data-testid="chat-list-filters"],[data-testid="chat-filters"],[role="tablist"]');
    if(native && [...native.querySelectorAll(controlSelector)].some(el=>all.test(label(el))) && [...native.querySelectorAll(controlSelector)].some(el=>secondary.test(label(el))))return native;
    const list=side.querySelector('#pane-side');
    const controls=[...side.querySelectorAll(controlSelector)].filter(el=>!list?.contains(el) && !el.closest('[role="dialog"],[role="menu"]'));
    const first=controls.find(el=>all.test(label(el)));
    for(let node=first?.parentElement;node && node!==side;node=node.parentElement){
      if(list && node.contains(list))return null;
      if(controls.some(el=>secondary.test(label(el)) && node.contains(el))){
        const b=node.getBoundingClientRect();
        if(b.height<=80)return node;
        return null;
      }
    }
    return null;
  }
  function select(next){
    if(next===rail)return;
    if(rail){
      rail.removeAttribute('data-carluz-glass');
      rail.removeAttribute('data-carluz-glass-active');
      for(const v of ['x','y','w','h'])rail.style.removeProperty('--glass-'+v);
      rail.removeEventListener('scroll',schedule,true);
    }
    for(const el of activeWidgets)el.removeAttribute('data-carluz-glass-option');
    activeWidgets=[];
    resize.disconnect();
    rail=next;
    if(rail){rail.setAttribute('data-carluz-glass','');resize.observe(rail);rail.addEventListener('scroll',schedule,true);}
  }
  function apply(){
    const side=doc.dataset.carluzView==='whatsapp'?document.querySelector('#app #side'):null;
    const next=side?.querySelector('#pane-side')?identify(side):null;
    select(next);
    if(!rail)return;
    const found=[...rail.querySelectorAll(controlSelector)].filter(el=>!el.parentElement.closest(controlSelector) && !el.closest('[role="menu"],[role="dialog"]'));
    for(const el of activeWidgets)if(!found.includes(el))el.removeAttribute('data-carluz-glass-option');
    activeWidgets=found;
    for(const el of found)el.setAttribute('data-carluz-glass-option','');
    const on=found.filter(el=>el.getAttribute('aria-selected')==='true'||el.getAttribute('aria-pressed')==='true'||el.getAttribute('aria-current')==='true'||el.dataset.state==='active');
    const a=rail.getBoundingClientRect(),b=on.length===1?on[0].getBoundingClientRect():null;
    if(!b || !a.width || !b.width || b.right<a.left || b.left>a.right){rail.removeAttribute('data-carluz-glass-active');return;}
    const x=Math.max(0,b.left-a.left), w=Math.min(b.right,a.right)-Math.max(b.left,a.left);
    for(const [key,n] of Object.entries({x,y:b.top-a.top,w,h:b.height}))rail.style.setProperty('--glass-'+key,n+'px');
    rail.setAttribute('data-carluz-glass-active','');
  }
  function schedule(){if(pending)return;pending=true;requestAnimationFrame(()=>{pending=false;apply();});}
  const observer=new MutationObserver(schedule);
  observer.observe(document.body,{subtree:true,childList:true,attributes:true,
    attributeFilter:['aria-selected','aria-pressed','aria-current','data-state','aria-label']});
  observer.observe(doc,{attributes:true,attributeFilter:['data-carluz-view']});
  schedule();
})();
