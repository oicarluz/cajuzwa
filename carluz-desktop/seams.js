(() => {
  'use strict';
  const doc=document.documentElement;
  let scheduled=false, marked=new Map();
  const layoutUnits=(str,ref)=>{
    if(!str || str==='auto')return NaN;
    const n=Number.parseFloat(str);
    return str.endsWith('%')?n*ref/100:n;
  };
  function next(){
    const marks=new Map();
    const put=(el,attr)=>{if(!marks.has(el))marks.set(el,new Set());marks.get(el).add(attr);};
    const app=doc.dataset.carluzView==='whatsapp'?document.querySelector('#app'):null;
    const side=app?.querySelector('#side')||app?.querySelector('#pane-side');
    if(side){
      const root=app.getBoundingClientRect();
      const thread=app.querySelector('#main,[data-testid="conversation-panel-wrapper"]');
      const surfaces=[side,thread].filter(Boolean).map(node=>node.getBoundingClientRect());
      // In-panel guides are not the real boundary between chat and list.
      const inside=(x,y,h)=>surfaces.some(box=>x>box.left+3 && x<Math.min(box.right-4,box.left+145) &&
        h>=Math.min(root.height,box.height)*.73 && y<root.top+65);
      const accept=node=>!node.closest('[role="dialog"],[role="menu"],[role="listitem"],[role="row"],button,input,[contenteditable="true"],[data-testid="conversation-panel-messages"]');
      const candidates=new Set(app.querySelectorAll('[role="separator"],[data-testid*="separator"],[data-testid*="divider"],[data-testid*="resize-handle"]'));
      for(const surface of [side,thread,app].filter(Boolean)){
        for(let p=surface,i=0;p && i<9;i++,p=p.parentElement){
          candidates.add(p);
          for(const child of p.children)if(child.localName==='div' || child.localName==='span')candidates.add(child);
          if(p===document.body)break;
        }
      }
      for(const node of candidates){
        if(!accept(node) || node.id==='carluz-workspace' || (!app.contains(node) && !node.contains(app) && node.childElementCount!==0))continue;
        const r=node.getBoundingClientRect();
        if(!r.height)continue;
        const positioned=getComputedStyle(node);
        const overlay=['absolute','fixed'].includes(positioned.position);
        if(node.childElementCount===0 && r.width>0 && r.width<=7 && inside(r.x,r.y,r.height))
          put(node,'data-cl-seam');
        if(overlay && node!==side && node!==thread && node!==app){
          if(layoutUnits(positioned.borderLeftWidth,r.width)>0 && inside(r.left,r.top,r.height))put(node,'data-cl-guide-left');
          if(layoutUnits(positioned.borderRightWidth,r.width)>0 && inside(r.right-1,r.top,r.height))put(node,'data-cl-guide-right');
        }
        for(const kind of ['before','after']){
          const pseudo=getComputedStyle(node,'::'+kind);
          if(!['absolute','fixed'].includes(pseudo.position) || !['""',"''"].includes(pseudo.content))continue;
          const basis=pseudo.position==='fixed'?{left:0,top:0,right:innerWidth,bottom:innerHeight,width:innerWidth,height:innerHeight}:r;
          const w=layoutUnits(pseudo.width,basis.width), h=layoutUnits(pseudo.height,basis.height);
          if(!(w>=0 && w<=7 && h>0))continue;
          const left=layoutUnits(pseudo.left,basis.width), right=layoutUnits(pseudo.right,basis.width);
          const top=layoutUnits(pseudo.top,basis.height);
          const x=Number.isFinite(left)?basis.left+left:Number.isFinite(right)?basis.right-right-w:NaN;
          const y=basis.top+(Number.isFinite(top)?top:0);
          if(inside(x,y,h))put(node,'data-cl-seam-'+kind);
        }
      }
    }
    for(const [node,flags] of marked)for(const attr of flags)if(!marks.get(node)?.has(attr))node.removeAttribute(attr);
    for(const [node,flags] of marks)for(const attr of flags)if(!node.hasAttribute(attr))node.setAttribute(attr,'');
    marked=marks;
  }
  const schedule=()=>{if(scheduled)return;scheduled=true;requestAnimationFrame(()=>{scheduled=false;next();});};
  const observer=new MutationObserver(schedule);
  observer.observe(document.body,{childList:true,subtree:true});
  observer.observe(doc,{attributes:true,attributeFilter:['data-carluz-view']});
  addEventListener('resize',schedule);
  schedule();
})();
