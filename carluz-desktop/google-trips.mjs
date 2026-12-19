import {tripGroups, personalDrive} from './google-drive.mjs';
import {el, field} from './google-ui.mjs';

export async function tripView({root,api,account}) {
  const drive=personalDrive(api,account.id,'travel');
  const shell=el('section',undefined,{class:'trip-panel'});
  const add=el('button','+ Nova viagem',{type:'button','aria-expanded':'false'});
  const feedback=el('p',undefined,{role:'status',class:'trip-status'});
  const form=el('form',undefined,{hidden:''});
  const heading=el('h2','Nova viagem');
  form.append(heading);
  const list=el('div',undefined,{class:'trip-list','aria-label':'Minhas viagens'});
  const input=(name,title)=>field(form,title,el('input',undefined,{name,required:'',maxlength:'160',autocomplete:'off'}));
  const fields={title:input('title','Nome da viagem'),origin:input('origin','De onde saio'),destination:input('destination','Para onde vou')};
  const formFeedback=el('p',undefined,{role:'status',class:'trip-status'});
  const save=el('button','Salvar viagem',{type:'submit'});
  const cancel=el('button','Cancelar',{type:'button'});
  const actions=el('div',undefined,{class:'row'});
  actions.append(save,cancel);
  form.append(formFeedback,actions);
  const spaces=el('nav',undefined,{class:'trip-spaces','aria-label':'Espaços de viagem'});
  spaces.append(el('button','Privado',{type:'button','aria-current':'page'}),
    el('button','Casal',{type:'button',disabled:'',title:'Compartilhamento ainda indisponível'}));
  shell.append(spaces,add,form,feedback,list);
  root.append(shell);

  let editing=null,saving=false,stale=false,refreshing=false,timer;
  const available=()=>root.isConnected;
  function controls() {
    save.disabled=saving||stale;
    cancel.disabled=saving;
    add.disabled=saving||!form.hidden;
  }
  function closeForm() {
    form.hidden=true;
    form.reset();
    formFeedback.textContent='';
    add.setAttribute('aria-expanded','false');
    editing=null;
    stale=false;
    controls();
    if (!add.disabled) add.focus();
  }
  function showForm(op=null) {
    if (!form.hidden || saving) { fields.title.focus(); return; }
    editing=op;
    stale=false;
    heading.textContent=op?'Editar viagem':'Nova viagem';
    formFeedback.textContent=op&&!navigator.onLine?'Sem conexão. A alteração será sincronizada ao reconectar.':'';
    for (const [key,input] of Object.entries(fields)) input.value=op?.data[key]||'';
    form.hidden=false;
    add.setAttribute('aria-expanded',String(!op));
    controls();
    fields.title.focus();
  }
  add.addEventListener('click',()=>showForm());
  cancel.addEventListener('click',closeForm);

  function renderVersion(card,rec) {
    const {op,pending}=rec;
    if (op.deleted) {
      card.append(el('p','Uma versão foi removida.'));
      return;
    }
    card.append(el('h2',op.data.title));
    const route=el('dl',undefined,{class:'trip-route'});
    route.append(el('dt','Origem'),el('dd',op.data.origin),el('dt','Destino'),el('dd',op.data.destination));
    card.append(route,el('small',pending?'Aguardando sincronização':'No Drive',{class:'trip-sync'}));
  }

  async function draw() {
    const groups=tripGroups(await drive.records());
    if (!available()) return;
    if (editing) {
      const group=groups.find(x=>x.versions.some(({op})=>op.entityId===editing.entityId));
      const current=group?.versions[0];
      if (!current || group.incomplete || group.versions.length!==1 || current.op.deleted || current.op.opId!==editing.opId) {
        stale=true;
        formFeedback.textContent='A viagem mudou em outro dispositivo. Seus campos foram mantidos. Cancele e abra a versão atual para editar.';
        controls();
      }
    }
    list.replaceChildren();
    let hasTrips=false;
    for (const group of groups) {
      const visible=group.versions.filter(({op})=>!op.deleted);
      if (!visible.length) continue;
      hasTrips=true;
      const card=el('article',undefined,{class:'trip-card'});
      if (group.versions.length>1) {
        card.append(el('small','Há versões em conflito. As duas foram preservadas.',{class:'trip-status'}));
        for (const rec of group.versions) {
          const version=el('section',undefined,{class:'trip-version'});
          renderVersion(version,rec);
          card.append(version);
        }
      } else {
        const rec=visible[0];
        renderVersion(card,rec);
        if (!group.incomplete) {
          const edit=el('button','Editar',{type:'button',class:'trip-edit','aria-label':'Editar '+rec.op.data.title});
          edit.addEventListener('click',()=>showForm(rec.op));
          card.append(edit);
        } else if (group.incomplete) card.append(el('small','Aguardando o histórico completo desta viagem.'));
      }
      list.append(card);
    }
    if (!hasTrips) list.append(el('p',groups.some(x=>x.incomplete)?'Aguardando o histórico das viagens.':'Nenhuma viagem ainda.',{class:'trip-status'}));
  }

  async function refresh() {
    if (refreshing || !available()) return;
    refreshing=true;
    try {
      if (!navigator.onLine) feedback.textContent='Sem conexão';
      else {
        await drive.sync();
        feedback.textContent='';
      }
      await draw();
    } catch (error) {
      feedback.textContent=error.message||'Não foi possível sincronizar.';
      try { await draw(); } catch { list.replaceChildren(); }
    } finally { refreshing=false; }
  }

  form.addEventListener('submit',async event=>{
    event.preventDefault();
    if (save.disabled || form.hidden) return;
    clearTimeout(timer);
    saving=true;
    controls();
    const base=editing;
    formFeedback.textContent='';
    try {
      const data=Object.fromEntries(Object.entries(fields).map(([k,v])=>[k,v.value.trim()]));
      if (base) await drive.editTrip(base.entityId,base.opId,data,available);
      else await drive.save('trip',null,[],data);
      closeForm();
      await draw();
      await refresh();
    } catch (error) {
      if (error.code==='TRIP_STALE') stale=true;
      formFeedback.textContent=error.message||'Não foi possível salvar.';
      if (stale) await draw().catch(()=>{});
    } finally { saving=false;controls();if(form.hidden)add.focus();schedule(); }
  });
  function schedule() {
    clearTimeout(timer);
    if (available()) timer=setTimeout(tick,25000);
  }
  function connectivity() {
    controls();
    if (editing && !stale && !saving) formFeedback.textContent=navigator.onLine?'':'Sem conexão. A alteração será sincronizada ao reconectar.';
    void tick();
  }
  async function tick() {
    if (!available()) {
      window.removeEventListener('online',connectivity);
      window.removeEventListener('offline',connectivity);
      document.removeEventListener('visibilitychange',tick);
      return;
    }
    if (!document.hidden && !saving) await refresh();
    schedule();
  }
  window.addEventListener('online',connectivity);
  window.addEventListener('offline',connectivity);
  document.addEventListener('visibilitychange',tick);
  await draw();
  await tick();
}
