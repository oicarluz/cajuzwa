import {notePreview, notesBoard} from './google-notes.mjs';
import {heads, personalDrive} from './google-drive.mjs';
import {button, confirmAction, el, field, run} from './google-ui.mjs';

const order = (a,b) => a.data.position-b.data.position || a.entityId.localeCompare(b.entityId);
const cardTask=/^- \[([ xX])\] (.+)$/;
const linkLine=/^Link: (https:\/\/\S+)$/i;

function cardLink(line) {
  const match=line.match(linkLine);
  if(!match)return null;
  try{
    const url=new URL(match[1]);
    return url.protocol==='https:' && !url.username && !url.password ? url : null;
  }catch{return null;}
}

export async function driveView({root, api, account, service, state}) {
  const store = personalDrive(api,account.id);
  const toolbar = el('div',undefined,{class:'row'});
  const status = el('p',undefined,{role:'status'});
  const contents = el('div');
  const editor = el('div');
  const conflicts = el('div');
  let current = [];
  let syncing;
  let rounds = 0;
  let synced=false;
  let dragged=null;
  const isNotes = service === 'notes';
  root.append(toolbar,status,editor,conflicts,contents);
  const drawNotes = isNotes ? notesBoard({root,toolbar,contents,editor,state,commit,sync}) : null;
  if (!isNotes) toolbar.append(button('Novo quadro',async()=>edit('board')),
    button('Sincronizar agora',async()=>sync(true)));

  async function render() {
    const records = await store.records();
    if (!root.isConnected) return;
    current = heads(records.map(rec=>rec.op));
    const pending=records.filter(rec=>rec.pending && (rec.op.kind==='note')===isNotes).length;
    status.textContent=!navigator.onLine ? 'Sem conexão. As alterações ficam salvas neste dispositivo.' :
      pending ? 'Alterações salvas neste dispositivo. Aguardando sincronização ('+pending+').' :
      !isNotes && synced ? 'Sincronizado com o Drive.' : '';
    const relevant = current.filter(group=>isNotes === (group[0].kind==='note'));
    conflicts.replaceChildren();
    for (const group of relevant.filter(group=>group.length>1)) showConflict(group);
    const visible = relevant.filter(group=>group.length===1 && !group[0].deleted).map(group=>group[0]);
    if (drawNotes) {
      const pendingOps = new Set(records.filter(rec => rec.pending).map(rec => rec.op.opId));
      drawNotes(visible,Boolean(conflicts.childElementCount),pendingOps,navigator.onLine);
      return;
    }
    const focused=contents.contains(document.activeElement)?document.activeElement:null;
    const focusCard=focused?.dataset?.cardId;
    const focusControl=focused?.dataset?.cardAction;
    contents.replaceChildren();
    const boards = visible.filter(op=>op.kind==='board');
    if (!boards.length) { contents.append(el('p','Nenhum quadro disponível.')); return; }
    const board = boards.find(item=>item.entityId===state.boardId) || boards[0];
    state.boardId=board.entityId;
    const select = el('select',undefined,{'aria-label':'Quadro'});
    for (const entry of boards) select.append(el('option',entry.data.title,{value:entry.entityId}));
    select.value=board.entityId;
    select.addEventListener('change',()=>run(async()=>{state.boardId=select.value;await render();}));
    const columns=visible.filter(op=>op.kind==='column' && op.data.boardId===board.entityId).sort(order);
    const boardTools = el('div',undefined,{class:'row'});
    boardTools.append(select,button('Editar quadro',async()=>edit('board',board)),button('Nova coluna',async()=>edit('column',null,{
      boardId:board.entityId,position:(columns.at(-1)?.data.position||0)+1024
    })));
    contents.append(boardTools);
    const grid = el('div',undefined,{class:'kanban-grid'});
    for (const column of columns) {
      const cards = visible.filter(op=>op.kind==='card' && op.data.boardId===board.entityId && op.data.columnId===column.entityId).sort(order);
      const pane=el('section',undefined,{class:'card kanban-column'});
      pane.addEventListener('dragover',event=>{
        if(dragged?.data.boardId!==board.entityId || dragged.data.columnId===column.entityId)return;
        event.preventDefault();
        event.dataTransfer.dropEffect='move';
        pane.classList.add('drop-target');
      });
      pane.addEventListener('dragleave',event=>{
        if(!pane.contains(event.relatedTarget))pane.classList.remove('drop-target');
      });
      pane.addEventListener('drop',event=>{
        if(!dragged || dragged.data.boardId!==board.entityId || dragged.data.columnId===column.entityId)return;
        event.preventDefault();
        pane.classList.remove('drop-target');
        const card=dragged;
        dragged=null;
        void run(async()=>{
          const latest=heads((await store.records()).map(record=>record.op))
            .find(group=>group.some(op=>op.entityId===card.entityId));
          if(latest?.length!==1 || latest[0].opId!==card.opId)throw Error('O cartão mudou. Atualize o quadro.');
          await commit('card',card.entityId,[card.opId],moveToColumn(card.data,column.entityId),false);
          findCardControl(card.entityId,'open')?.focus();
        });
      });
      pane.append(el('h2',column.data.title),button('Editar coluna',async()=>edit('column',column)),
        button('Novo cartão',async()=>edit('card',null,{boardId:board.entityId,columnId:column.entityId,position:(cards.at(-1)?.data.position||0)+1024},columns)));
      for (const [index,card] of cards.entries()) {
        const row=el('div',undefined,{class:'card kanban-item'});
        const open=button(card.data.title,async()=>edit('card',card,null,columns));
        open.dataset.cardId=card.entityId;
        open.dataset.cardAction='open';
        row.append(open);
        const lines=card.data.body.split('\n');
        const tasks=lines.map(line=>line.match(cardTask)).filter(Boolean);
        if(tasks.length)row.append(el('small',tasks.filter(task=>task[1]!==' ').length+'/'+tasks.length+' tarefas'));
        if(lines.some(cardLink))row.append(el('small','Links anexados'));
        const handle=el('span','⠿',{draggable:'true',class:'kanban-grip',title:'Arrastar para outra coluna','aria-hidden':'true'});
        handle.addEventListener('dragstart',event=>{
          dragged=card;
          event.dataTransfer.setData('text/plain','Cartão do Carluz');
          event.dataTransfer.effectAllowed='move';
        });
        handle.addEventListener('dragend',()=>{
          dragged=null;
          for(const column of grid.querySelectorAll('.drop-target'))column.classList.remove('drop-target');
        });
        row.prepend(handle);
        const move = (direction, label) => button(label,async()=>{
          const target=index+direction;
          const adjacent=cards[target].data.position;
          const boundary=cards[target+direction]?.data.position ?? adjacent+direction*2048;
          const position=adjacent+(boundary-adjacent)/2;
          if (position===adjacent || position===boundary) throw Error('Empate de ordem. Mova o cartão para uma coluna e recoloque-o.');
          await commit('card',card.entityId,[card.opId],{...card.data,position},false);
        });
        if (index>0) row.append(move(-1,'Subir'));
        if (index<cards.length-1) row.append(move(1,'Descer'));
        pane.append(row);
      }
      grid.append(pane);
    }
    contents.append(grid);
    if(focusCard)findCardControl(focusCard,focusControl)?.focus({preventScroll:true});
  }
  function findCardControl(id,action) {
    return [...contents.querySelectorAll('[data-card-id]')].find(node=>node.dataset.cardId===id && node.dataset.cardAction===action);
  }
  function moveToColumn(data,columnId) {
    const positions=current.filter(group=>group.length===1).map(group=>group[0])
      .filter(op=>op.kind==='card'&&!op.deleted&&op.data.columnId===columnId).map(op=>op.data.position);
    return {...data,columnId,position:Math.max(0,...positions)+1024};
  }
  async function sync(manual=false) {
    if (!root.isConnected || !navigator.onLine) return;
    if (syncing) return syncing;
    syncing=(async()=>{
      try {
        await store.sync();
        synced=true;
        await render();
        rounds=0;
      } catch (error) {
        rounds++;
        synced=false;
        if (root.isConnected && (manual || rounds===1)) status.textContent=error.message+' As alterações locais foram preservadas.';
        if (manual) throw error;
      }
    })();
    try { await syncing; } finally { syncing=null; }
  }
  async function commit(kind,entityId,parents,data,close=true,noteStyle) {
    const operation=await store.save(kind,entityId,parents,data,noteStyle);
    if (close) editor.replaceChildren();
    await render();
    const previous=syncing;
    // A write that lands during an older upload must get its own pass.
    void Promise.resolve(previous).catch(()=>{}).then(()=>sync());
    return operation;
  }
  function showConflict(group) {
    const card=el('section',undefined,{class:'card'});
    const kindLabels={note:'Anotação',board:'Quadro',column:'Coluna',card:'Cartão'};
    card.append(el('h2',kindLabels[group[0].kind]+' com versões concorrentes'));
    for (const op of group) {
      const record=el('div',undefined,{class:'card'});
      record.append(el('strong',op.deleted?'Exclusão':op.data.title||'Sem título'));
      if (!op.deleted && op.kind==='note') record.append(notePreview(op));
      if (!op.deleted && op.kind==='card') record.append(el('pre',op.data.body));
      if (!op.deleted && op.kind==='card') {
        const column=current.find(g=>g[0].entityId===op.data.columnId && g.length===1)?.[0];
        record.append(el('small',`Coluna ${column?.data?.title||op.data.columnId} · Posição ${op.data.position}`));
      }
      record.append(button(op.deleted?'Confirmar exclusão':'Manter esta versão',async()=>{
        if (!await confirmAction('Resolver o conflito com a versão escolhida?')) return;
        await commit(op.kind,op.entityId,group.map(x=>x.opId),op.data,false,op.noteStyle);
      }));
      card.append(record);
    }
    conflicts.append(card);
  }
  function edit(kind, existing, initial, columns) {
    const data = existing?.data || initial || {};
    const parents = existing ? [existing.opId] : [];
    const form=el('form');
    const title=field(form,'Título',el('input',undefined,{required:'',maxlength:300}));
    title.value=data.title||'';
    let body;
    let destination;
    if(kind==='card'){
      body=field(form,'Descrição',el('textarea',undefined,{maxlength:100000}));
      body.value=data.body||'';
      const extras=el('div',undefined,{class:'card-extras'});
      const tasks=el('fieldset');
      const links=el('fieldset');
      const taskEntry=el('input',undefined,{'aria-label':'Nova tarefa',placeholder:'Nova tarefa',maxlength:300});
      const linkEntry=el('input',undefined,{type:'url','aria-label':'Link HTTPS do anexo',placeholder:'https://…'});
      function appendLine(line){
        const next=body.value+(body.value&&!body.value.endsWith('\n')?'\n':'')+line;
        if(next.length>100000)throw Error('O cartão atingiu o limite de texto.');
        body.value=next;
        drawExtras();
      }
      function drawExtras(){
        tasks.replaceChildren(el('legend','Checklist'));
        links.replaceChildren(el('legend','Links anexados'));
        for(const [index,line] of body.value.split('\n').entries()){
          const task=line.match(cardTask);
          const url=cardLink(line);
          if(task){
            const check=el('input',undefined,{type:'checkbox'});
            check.checked=task[1]!==' ';
            check.addEventListener('change',()=>{
              const lines=body.value.split('\n');
              lines[index]='- ['+(check.checked?'x':' ')+'] '+task[2];
              body.value=lines.join('\n');
            });
            field(tasks,task[2],check);
          }else if(url){
            const item=el('p');
            item.append(el('a',url.hostname,{href:url.href,target:'_blank',rel:'noreferrer noopener',title:url.href}));
            links.append(item);
          }
        }
      }
      const addTask=button('Adicionar tarefa',async()=>{
        const label=taskEntry.value.trim();
        if(!label)return;
        appendLine('- [ ] '+label);
        taskEntry.value='';
        taskEntry.focus();
      });
      const addLink=button('Anexar link',async()=>{
        const line='Link: '+linkEntry.value.trim();
        if(!cardLink(line))throw Error('Informe um link HTTPS válido.');
        appendLine(line);
        linkEntry.value='';
        linkEntry.focus();
      });
      for(const [input,action] of [[taskEntry,addTask],[linkEntry,addLink]])input.addEventListener('keydown',event=>{
        if(event.key==='Enter'&&!event.isComposing){event.preventDefault();action.click();}
      });
      body.addEventListener('input',drawExtras);
      drawExtras();
      extras.append(tasks,el('div',undefined,{class:'row'}),links,el('div',undefined,{class:'row'}));
      extras.children[1].append(taskEntry,addTask);
      extras.children[3].append(linkEntry,addLink);
      form.append(extras);
      destination=field(form,'Coluna',el('select'));
      for(const column of columns) destination.append(el('option',column.data.title,{value:column.entityId}));
      destination.value=data.columnId;
    }
    form.append(el('button','Salvar',{type:'submit'}),button('Fechar',async()=>editor.replaceChildren()));
    form.addEventListener('submit',event=>{
      event.preventDefault();
      void run(async()=>{
        if (!title.value.trim()) throw Error('Informe um título.');
        let next={...data,title:title.value.trim()};
        if (body) next.body=body.value;
        if(destination && destination.value!==data.columnId)next=moveToColumn(next,destination.value);
        await commit(kind,existing?.entityId,parents,next);
      });
    });
    editor.replaceChildren(form);
    title.focus();
  }

  await render();
  void sync();
  const onOnline=()=>{
    // If Chrome reconnects during an older request, wait for that attempt
    // before retrying. Otherwise the online event can be swallowed.
    if (isNotes) void render();
    const previous = syncing;
    void Promise.resolve(previous).catch(() => {}).then(() => sync());
  };
  const onOffline=()=>{ if(root.isConnected)void render(); };
  window.addEventListener('online',onOnline);
  window.addEventListener('offline',onOffline);
  const timer=setInterval(()=>{
    if (!root.isConnected) {
      clearInterval(timer);
      window.removeEventListener('online',onOnline);
      window.removeEventListener('offline',onOffline);
    } else if (!document.hidden && rounds<3) void sync();
  },30000);
}
