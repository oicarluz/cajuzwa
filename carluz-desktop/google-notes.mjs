import {button, confirmAction, el, run} from './google-ui.mjs';

const tones = {plain:'Padrão', rose:'Rosa', lilac:'Lilás', mint:'Menta', sand:'Areia'};
const task = /^- \[([ xX])\](?: (.*))?$/;
const icons = {
  plus:'<path d="M12 5v14M5 12h14"/>',
  pin:'<path d="m9 4 8 3-2 5 1 4-10-4 4-2zm1 10-3 6"/>',
  trash:'<path d="M4 7h16M9 7V4h6v3m3 0-1 13H7L6 7m4 3v7m4-7v7"/>',
  view:'<path d="M2 12s4-6 10-6 10 6 10 6-4 6-10 6-10-6-10-6Z"/><circle cx="12" cy="12" r="2.5"/>',
  download:'<path d="M12 3v12m-4-4 4 4 4-4M5 17v4h14v-4"/>',
  close:'<path d="m6 6 12 12M18 6 6 18"/>',
  search:'<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',
  edit:'<path d="m4 20 4-.8L20 7l-3-3L5 16zM14 7l3 3"/>',
  list:'<path d="M9 6h11M9 12h11M9 18h11m-17-6h1m-1-6h1m-1 12h1"/>',
  checklist:'<rect x="4" y="4" width="16" height="16" rx="2"/><path d="m8 12 3 3 5-6"/>',
  sync:'<path d="M20 7v5h-5M4 17v-5h5m10.6-.6a8 8 0 0 0-13.3-5M4.4 12.6a8 8 0 0 0 13.3 5"/>'
};
function tool(icon, label, action, text) {
  const node = button(text || '',action);
  node.className='notes-icon';
  node.setAttribute('aria-label',label);
  node.title=label;
  if (icon) {
    const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');
    svg.setAttribute('viewBox','0 0 24 24');
    svg.setAttribute('aria-hidden','true');
    svg.innerHTML=icons[icon];
    node.append(svg);
  }
  return node;
}
const fold = value => value.normalize('NFD').replace(/\p{M}/gu,'').toLowerCase();
const styles = note => ({pinned:Boolean(note?.noteStyle?.pinned),tone:note?.noteStyle?.tone || 'plain'});
const same = (a,b) => a.title===b.title && a.body===b.body && a.tone===b.tone && a.pinned===b.pinned;
const draftOf = note => ({title:note?.data.title || '',body:note?.data.body || '',...styles(note)});

// Only plain text and fixed DOM elements. Stored note content is never evaluated as HTML.
function inline(node, text) {
  const pattern=/(\*\*([^*]+)\*\*|_([^_]+)_|\+\+([^+]+)\+\+|~~([^~]+)~~)/g;
  let offset=0;
  for (const match of text.matchAll(pattern)) {
    node.append(text.slice(offset,match.index));
    const i=match.slice(2).findIndex(v=>v!==undefined);
    node.append(el(['strong','em','u','s'][i],match[i+2]));
    offset=match.index+match[0].length;
  }
  node.append(text.slice(offset));
}
export function notePreview(note, onToggle, compact=false) {
  const preview=el('div',undefined,{class:'note-preview'});
  let list=null;
  for (const [index,line] of note.data.body.split('\n').entries()) {
    const entry=line.match(task);
    const formatted=line.match(/^(#{1,3}|>|[-*]|\d+\.) (.*)$/);
    if (entry) {
      list=null;
      const checked=entry[1]!==' ';
      const label=el(compact?'div':'label',undefined,{class:'note-check'});
      if (compact) {
        const mark=el('span',checked?'✓':'',{'class':'note-checkmark','data-checked':String(checked),'aria-hidden':'true'});
        const text=el('span',undefined,{'class':checked?'task-done':''});
        inline(text,entry[2] || 'Item da lista');
        label.append(mark,text);
        preview.append(label);
        continue;
      }
      const check=el('input',undefined,{type:'checkbox','aria-label':entry[2] || 'Item da lista'});
      check.checked=checked;
      check.disabled=!onToggle;
      if (onToggle) check.addEventListener('change',()=>{
        check.checked=checked;
        void run(()=>onToggle(index,!checked));
      });
      const text=el('span');
      inline(text,entry[2] || 'Item da lista');
      label.append(check,text);
      preview.append(label);
    } else if (formatted && /^[-*]$|^\d+\.$/.test(formatted[1])) {
      const type=formatted[1].endsWith('.')?'OL':'UL';
      if (list?.tagName!==type) {
        list=el(type.toLowerCase());
        if (type==='OL') list.start=Number.parseInt(formatted[1],10);
        preview.append(list);
      }
      const item=el('li');
      inline(item,formatted[2]);
      list.append(item);
    } else {
      list=null;
      const type=formatted ? (formatted[1]==='>' ? 'blockquote' : 'h'+formatted[1].length) : 'p';
      const block=el(type);
      inline(block,formatted?.[2] ?? (line || '\u00a0'));
      preview.append(block);
    }
  }
  return preview;
}

export function notesBoard({root, toolbar, contents, editor, state, commit, sync}) {
  root.classList.add('notes-board');
  toolbar.classList.add('notes-toolbar');
  contents.classList.add('notes-index');
  editor.classList.add('notes-edit');
  const shell=el('div',undefined,{class:'notes-split'});
  const gallery=el('section',undefined,{class:'notes-gallery','aria-label':'Minhas anotações'});
  const search=el('input',undefined,{type:'search',placeholder:'Buscar anotações…','aria-label':'Buscar anotações'});
  search.value=state.noteSearch || '';
  const searchBox=el('div',undefined,{class:'notes-search-box'});
  const searchIcon=document.createElementNS('http://www.w3.org/2000/svg','svg');
  searchIcon.setAttribute('viewBox','0 0 24 24');
  searchIcon.setAttribute('aria-hidden','true');
  searchIcon.innerHTML=icons.search;
  searchBox.append(searchIcon,search);
  const newNote=tool('plus','Nova anotação',async()=>activate(null,true));
  newNote.classList.add('notes-create');
  newNote.append(el('span','Nova anotação'));
  const galleryHead=el('div',undefined,{class:'notes-gallery-head'});
  galleryHead.append(el('h1','Anotações',{class:'notes-heading'}),searchBox,newNote);
  gallery.append(galleryHead,contents);
  editor.setAttribute('aria-label','Editor de anotação');
  editor.hidden=true;
  shell.append(gallery,editor);
  root.append(shell);
  state.focusSearch=()=>{search.focus();search.select();};

  let visible=[], pendingOps=new Set(), online=navigator.onLine, disputed=false, active=null, draft=null, baseline=null;
  let saving=null, timer, revision=0, previewing=false, saveFailure='', openingNew=false;
  const title=el('input',undefined,{placeholder:'Sem título','aria-label':'Título',maxlength:'300'});
  const body=el('textarea',undefined,{placeholder:'Escreva sua anotação…','aria-label':'Sua anotação',maxlength:'100000',spellcheck:'true'});
  const main=el('div',undefined,{class:'note-document',hidden:''});
  const titlebar=el('div',undefined,{class:'note-titlebar'});
  const info=el('div',undefined,{class:'notes-info',role:'status'});
  const rendered=el('div',undefined,{class:'note-rendered',hidden:''});
  const format=el('div',undefined,{class:'notes-format',role:'group','aria-label':'Formatação'});
  const close=tool('close','Fechar anotação',async()=>{
    await flush();
    closeEditor();
    (contents.querySelector('[data-note-id="'+(state.selectedNote||'')+'"]') || search).focus({preventScroll:true});
  });
  close.classList.add('notes-close');
  const pin=tool('pin','Fixar anotação',async()=>{
    draft.pinned=!draft.pinned;
    changed();
    updateTools();
  });
  const preview=tool('edit','Editar texto',async()=>displayMode(!previewing,true));
  preview.classList.add('notes-preview-toggle');
  const refresh=tool('sync','Sincronizar agora',async()=>{await flush(); await sync(true);});
  const download=tool('download','Baixar nota em texto',async()=>{
    await flush();
    if (!draft) return;
    const blob=new Blob([draft.title ? draft.title+'\n\n' : '',draft.body],{type:'text/plain;charset=utf-8'});
    const url=URL.createObjectURL(blob);
    const a=el('a',undefined,{href:url,download:(draft.title.replace(/[\\/:*?"<>|]/g,'_').slice(0,80)||'anotacao')+'.txt'});
    a.click();
    setTimeout(()=>URL.revokeObjectURL(url),1000);
  });
  const remove=tool('trash','Excluir anotação',async()=>{
    await flush();
    if (!active || !await confirmAction('Excluir esta anotação?')) return;
    clearTimeout(timer);
    const previous=active;
    active=null;
    state.selectedNote=null;
    draft=baseline=null;
    try { await commit('note',previous.entityId,[previous.opId],null,false); }
    catch (error) { state.selectedNote=previous.entityId; hydrate(previous); showEditor(); throw error; }
    closeEditor();
    drawIndex();
    search.focus({preventScroll:true});
  });
  const tone=el('select',undefined,{'aria-label':'Cor da anotação'});
  for (const [value,label] of Object.entries(tones)) tone.append(el('option',label,{value}));
  tone.addEventListener('change',()=>{if(draft){draft.tone=tone.value;changed();updateTools();}});
  titlebar.append(pin,remove,download,refresh,info,close);
  function modify(transform) {
    if (!draft) return;
    if (previewing) displayMode(false);
    const [start,end]=[body.selectionStart,body.selectionEnd];
    const result=transform(body.value,start,end);
    if (result.value.length>100000) return;
    body.value=result.value;
    body.focus();
    body.setSelectionRange(result.start,result.end);
    changed();
  }
  function wrap(mark) {
    modify((value,start,end)=>({value:value.slice(0,start)+mark+value.slice(start,end)+mark+value.slice(end),
      start:start+mark.length,end:end+mark.length}));
  }
  function lineFormat(mark) {
    modify((value,start,end)=>{
      const begin=value.lastIndexOf('\n',start-1)+1;
      const after=value.indexOf('\n',end);
      const stop=after<0?value.length:after;
      const lines=value.slice(begin,stop).split('\n');
      const replacement=lines.map((line,i)=>{
        const prefix=mark==='number'?(i+1)+'. ':mark;
        return prefix+line.replace(/^(?:#{1,3}|>|[-*](?: \[[ xX]\])?|\d+\.) /,'');
      }).join('\n');
      return {value:value.slice(0,begin)+replacement+value.slice(stop),start:begin+replacement.length,end:begin+replacement.length};
    });
  }
  format.append(
    ...[['¶','Parágrafo',''],['H1','Título nível 1','# '],['H2','Título nível 2','## '],['H3','Título nível 3','### ']]
      .map(([symbol,name,mark])=>tool(null,name,async()=>lineFormat(mark),symbol)),
    ...[['B','Negrito','**'],['I','Itálico','_'],['U','Sublinhado','++'],['S','Riscado','~~']]
      .map(([symbol,name,mark])=>tool(null,name,async()=>wrap(mark),symbol)),
    tool('list','Lista com marcadores',async()=>lineFormat('- ')),
    tool(null,'Lista numerada',async()=>lineFormat('number'),'1≡'),
    tool('checklist','Lista de tarefas',async()=>lineFormat('- [ ] ')),
    tool(null,'Citação',async()=>lineFormat('> '),'❝'),
    tone);
  const paper=el('div',undefined,{class:'note-paper'});
  const titleWrap=el('div',undefined,{class:'note-title-wrap'});
  titleWrap.append(title,preview);
  paper.append(titleWrap,format,body,rendered);
  main.append(titlebar,paper);
  editor.append(main);
  title.addEventListener('input',changed);
  body.addEventListener('input',changed);
  main.addEventListener('keydown',event=>{
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase()==='s') {
      event.preventDefault();
      void run(flush);
    }
  });

  function updateTools() {
    if (!draft) return;
    tone.value=draft.tone;
    main.dataset.tone=draft.tone;
    pin.setAttribute('aria-pressed',String(draft.pinned));
    remove.hidden=!active;
  }
  function updateInfo() {
    if (!draft) return;
    const pending=active && pendingOps.has(active.opId);
    const unsaved=!same(draft,baseline);
    const syncState=!online?'offline':saving || unsaved || pending || saveFailure?'pending':active?'synced':'';
    const message=saveFailure ? 'Não foi possível salvar. '+saveFailure
      : !online ? (unsaved ? 'Sem conexão. Salvando no dispositivo…' : 'Sem conexão')
      : saving || unsaved ? 'Salvando…'
      : pending ? 'Salva no dispositivo. Sincronizando…'
      : active ? 'Salva no Drive' : '';
    info.replaceChildren();
    if (syncState) info.append(el('span',undefined,{class:'note-sync-dot','data-state':syncState,'aria-hidden':'true'}));
    if (message) info.append(el('span',message));
  }
  function changed() {
    if (!draft) return;
    draft={...draft,title:title.value,body:body.value};
    revision++;
    saveFailure='';
    updateInfo();
    clearTimeout(timer);
    timer=setTimeout(()=>{ void flush().catch(()=>{}); },180);
  }
  async function flush() {
    clearTimeout(timer);
    while (saving) await saving;
    if (!draft || same(draft,baseline)) return;
    if (!active && !draft.title.trim() && !draft.body.trim()) return;
    const snapshot={...draft}, savedRevision=revision;
    const taskSave=(async()=>{
      const local=await commit('note',active?.entityId,active?[active.opId]:[],
        {title:snapshot.title,body:snapshot.body},false,{pinned:snapshot.pinned,tone:snapshot.tone});
      active=local;
      state.selectedNote=local.entityId;
      openingNew=false;
      baseline=snapshot;
      drawIndex();
      updateTools();
    })();
    saving=taskSave;
    updateInfo();
    try { await taskSave; saveFailure=''; }
    catch (error) { saveFailure=error.message || 'Tente novamente.'; throw error; }
    finally { saving=null; updateInfo(); }
    if (revision!==savedRevision) await flush();
  }
  function displayMode(enable, focus=false) {
    previewing=enable;
    preview.setAttribute('aria-pressed',String(!enable));
    preview.setAttribute('aria-label',enable?'Editar texto':'Ver anotação formatada');
    preview.title=enable?'Editar texto':'Ver anotação formatada';
    preview.querySelector('svg').innerHTML=icons[enable?'edit':'view'];
    body.hidden=enable;
    rendered.hidden=!enable;
    if (enable) {
      rendered.replaceChildren(notePreview({data:{body:draft.body}},async (index,value)=>{
        const lines=draft.body.split('\n');
        if (!task.test(lines[index] || '')) return;
        lines[index]=lines[index].replace(task,(_,mark,text)=>'- ['+(value?'x':' ')+'] '+(text||''));
        body.value=lines.join('\n');
        changed();
        await flush();
        displayMode(true);
      }));
    } else if (focus) body.focus();
  }
  function hydrate(note, formatted=Boolean(note)) {
    active=note;
    draft=draftOf(note);
    baseline={...draft};
    revision++;
    saveFailure='';
    title.value=draft.title;
    body.value=draft.body;
    updateTools();
    updateInfo();
    displayMode(formatted);
  }
  function closeEditor() {
    clearTimeout(timer);
    openingNew=false;
    active=draft=baseline=null;
    state.editorOpen=false;
    editor.hidden=true;
    main.hidden=true;
    shell.removeAttribute('data-editor-open');
    drawIndex();
  }
  function showEditor() {
    state.editorOpen=true;
    editor.hidden=false;
    main.hidden=false;
    shell.setAttribute('data-editor-open','');
  }
  async function activate(note, create=false) {
    await flush();
    if (!root.isConnected) return;
    const next=create ? null : visible.find(n=>n.entityId===note.entityId);
    if (!create && !next) return;
    if (create || active?.opId!==next.opId) hydrate(next);
    state.selectedNote=next?.entityId || null;
    openingNew=create;
    showEditor();
    drawIndex();
    if (create) title.focus();
    else if (previewing) preview.focus({preventScroll:true});
    else body.focus({preventScroll:true});
  }
  function drawIndex() {
    const focused=contents.contains(document.activeElement) ? document.activeElement.dataset.noteId : null;
    const query=fold(search.value.trim());
    const results=visible.filter(note=>fold(note.data.title+' '+note.data.body).includes(query));
    contents.replaceChildren();
    if (!results.length && (query || !disputed)) {
      const empty=el('div',undefined,{class:'notes-empty'});
      empty.append(el('h2',query?'Nenhuma anotação encontrada':'Nenhuma anotação'));
      if(!query)empty.append(el('p','Crie uma anotação para começar.'),button('Nova anotação',async()=>activate(null,true)));
      contents.append(empty);
    }
    for(const [heading,pinned] of [['Fixadas',true],['Outras anotações',false]]) {
      const group=results.filter(note=>styles(note).pinned===pinned);
      if (!group.length) continue;
      const section=el('section',undefined,{class:'notes-card-section','data-pinned':String(pinned)});
      section.append(el('h2',heading,{class:'notes-caption'}));
      const grid=el('div',undefined,{class:'notes-card-grid'});
      for(const note of group) {
        const row=el('article',undefined,{class:'note-card','data-tone':styles(note).tone});
        const open=button('',async()=>activate(note));
        open.className='note-card-open';
        open.dataset.noteId=note.entityId;
        open.setAttribute('aria-label','Abrir anotação: '+(note.data.title || 'Sem título'));
        const isActive=state.editorOpen && note.entityId===state.selectedNote;
        if(isActive){open.setAttribute('aria-current','true');row.setAttribute('data-current','');}
        const title=el('div',undefined,{class:'note-card-title'});
        title.append(el('strong',note.data.title || 'Sem título'));
        if(pinned){
          const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');
          svg.setAttribute('viewBox','0 0 24 24');
          svg.setAttribute('aria-hidden','true');
          svg.innerHTML=icons.pin;
          title.append(svg);
        }
        const body=el('div',undefined,{class:'note-card-body','aria-hidden':'true'});
        // Limit only the gallery preview; the actual note body is never truncated.
        const excerpt=note.data.body.split('\n').slice(0,14).join('\n').slice(0,1600);
        body.append(notePreview({data:{body:excerpt}},null,true));
        const syncState=!online?'offline':pendingOps.has(note.opId)?'pending':'synced';
        const syncLabel={offline:'Sem conexão',pending:'Sincronizando',synced:'Salva no Drive'}[syncState];
        const footer=el('div',undefined,{class:'note-card-footer'});
        footer.append(el('span',undefined,{class:'note-card-color','aria-hidden':'true'}));
        if(syncState!=='synced')footer.append(el('span',undefined,{class:'note-sync-dot','data-state':syncState,role:'img','aria-label':syncLabel,title:syncLabel}));
        row.append(title,body,footer,open);
        grid.append(row);
      }
      section.append(grid);
      contents.append(section);
    }
    if (focused) [...contents.querySelectorAll('[data-note-id]')].find(row=>row.dataset.noteId===focused)?.focus({preventScroll:true});
  }
  search.addEventListener('input',()=>{state.noteSearch=search.value;drawIndex();});
  state.flushNote=flush;
  return (notes, conflicts, pending=new Set(), connected=navigator.onLine) => {
    pendingOps=pending;
    online=connected;
    visible=[...notes].sort((a,b)=>Number(Boolean(b.noteStyle?.pinned))-Number(Boolean(a.noteStyle?.pinned))
      || a.data.title.localeCompare(b.data.title,'pt-BR') || a.entityId.localeCompare(b.entityId));
    disputed=conflicts;
    if (state.editorOpen && !saving && !openingNew && (!draft || same(draft,baseline))) {
      const matching=visible.find(n=>n.entityId===state.selectedNote);
      if (matching && matching.opId!==active?.opId) {
        hydrate(matching,active?previewing:true);
        showEditor();
      } else if (!matching && active) {
        // A removed/conflicted note is no longer editable at this head.
        closeEditor();
      } else if (!matching && !draft) {
        state.editorOpen=false;
      }
    }
    drawIndex();
    updateInfo();
  };
}
