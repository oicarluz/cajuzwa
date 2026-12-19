import {connect, disconnect, google, savedAccount} from './google-panel-client.mjs';
import {calendarView, today, todayView} from './google-calendar.mjs';
import {driveView} from './google-drive-ui.mjs';

import {tripView} from './google-trips.mjs';

const byId = id => document.getElementById(id);
const workspace = byId('workspace');
const status = byId('status');
const embedded = window.parent && window.parent !== window;
if (embedded) {
  document.documentElement.dataset.panel = '';
  const applyTheme = theme => {
    if (theme === 'light' || theme === 'dark') document.documentElement.dataset.theme = theme;
  };
  applyTheme(new URLSearchParams(location.search).get('theme'));
  window.addEventListener('message', event => {
    if (event.origin === 'https://web.whatsapp.com' && event.source === window.parent) {
      applyTheme(event.data?.carluzTheme);
      if(event.data?.carluzFocusNotes===true && document.documentElement.dataset.service==='notes')state.notes?.focusSearch?.();
    }
  });
}
let account;
let revision = 0;
let busy = false;
const state = {};
export function el(tag, text, attributes = {}) {
  const node = document.createElement(tag);
  if (text !== undefined) node.textContent = text;
  for (const [key, value] of Object.entries(attributes)) node.setAttribute(key, value);
  return node;
}
export function button(label, action) {
  const node = el('button', label, {type:'button'});
  node.addEventListener('click', () => run(action));
  return node;
}
export function field(form, title, input) {
  const label = el('label', title);
  label.append(input);
  form.append(label);
  return input;
}
export function confirmAction(message) {
  return new Promise(resolve => {
    const dialog=el('dialog',undefined,{'aria-label':message});
    const form=el('form',undefined,{method:'dialog'});
    form.append(el('p',message),el('button','Voltar',{value:'cancel',autofocus:''}),el('button','Confirmar',{value:'confirm'}));
    dialog.append(form);
    document.body.append(dialog);
    dialog.addEventListener('close',()=>{
      resolve(dialog.returnValue==='confirm');
      dialog.remove();
    },{once:true});
    dialog.showModal();
  });
}
export async function run(action) {
  if (busy) return;
  busy = true;
  status.textContent = '';
  const current = revision;
  try { await action(); }
  catch (error) {
    if (current === revision) {
      setPanelError(error);
    }
  } finally { busy = false; }
}
const serviceNames={calendar:'Calendário',notes:'Anotações',kanban:'Kanban',travel:'Viagens',today:'Hoje',account:'Conta Google'};
const controls=byId('google-controls');
const connectButton=byId('connect');
const disconnectButton=byId('disconnect');
const openCalendar=byId('open-calendar');
const parentOrigin='https://web.whatsapp.com';
let todayRefresh;

function setPanelError(error) {
  status.textContent=error.message||'Não foi possível carregar este módulo.';
}

async function show() {
  const [requested,query]=location.hash.slice(1).split('?');
  const params=new URLSearchParams(query);
  const service=Object.hasOwn(serviceNames,requested)?requested:'calendar';
  const previous=document.documentElement.dataset.service;
  const current=++revision;
  clearTimeout(todayRefresh);
  if(previous==='notes' && state.notes?.flushNote && workspace.querySelector('.notes-board') && account){
    try{await state.notes.flushNote();}
    catch{if(current===revision && previous!==service)history.replaceState(null,'','#notes');return;}
    if(current!==revision)return;
  }
  document.documentElement.dataset.service=service;
  const travel=service==='travel';
  const drive=travel||service==='notes'||service==='kanban';
  const activeService=drive?'drive':'calendar';
  controls.prepend(connectButton,disconnectButton);
  workspace.replaceChildren();
  status.textContent='Carregando…';
  byId('title').textContent=serviceNames[service];
  openCalendar.hidden=service!=='today';
  for(const link of document.querySelectorAll('nav a')){
    if(link.hash==='#'+service)link.setAttribute('aria-current','page');
    else link.removeAttribute('aria-current');
  }
  let verifiedAccount;
  try{verifiedAccount=await savedAccount();}
  catch(error){if(current===revision)setPanelError(error);return;}
  if(current!==revision)return;
  account=verifiedAccount;
  byId('account').textContent=account?.email||'';
  disconnectButton.hidden=!account;
  connectButton.hidden=true;
  if(!chrome.runtime.getManifest().oauth2?.client_id){
    status.textContent='O cliente OAuth da extensão precisa ser configurado.';
    return;
  }
  status.textContent='';
  if(service==='account'){
    const card=el('section',undefined,{class:'connect-card account-card'});
    card.append(el('h2',account?.email||'Conectar ao Google'),
      el('p',account?.unified?'A mesma conta dá acesso ao Calendário, às Anotações, ao Kanban e às Viagens.':
        'Autorize Calendário e Drive em uma única etapa.'));
    connectButton.textContent=account?'Renovar acesso':'Conectar Google';
    connectButton.hidden=false;
    card.append(connectButton);
    if(account)card.append(disconnectButton);
    workspace.append(card);
    return;
  }
  if(!account){
    status.textContent=drive?'Conecte a conta Google em Ajustes → Conta Google.':'Conecte a conta em Ajustes → Conta Google para ver os compromissos.';
    return;
  }
  if(service==='today' && !navigator.onLine){
    status.textContent='Sem conexão. Os compromissos estarão disponíveis quando a conexão voltar.';
    return;
  }
  const pane=el('div');
  const viewState=state[service]??={};
  const date=params.get('date');
  if(service==='calendar' && /^\d{4}-\d{2}-\d{2}$/.test(date||'') && viewState.request!==query){
    viewState.request=query;
    viewState.date=date;
    viewState.mode='day';
  }
  workspace.append(pane);
  const viewOptions={root:pane,api:google(activeService,account),account,state:viewState,service};
  try{
    if(travel)await tripView(viewOptions);
    else if(drive)await driveView(viewOptions);
    else if(service==='calendar')await calendarView(viewOptions);
    else {
      status.textContent='Carregando compromissos…';
      await todayView({...viewOptions,openDay:day=>window.parent.postMessage({carluzOpenDate:day},parentOrigin)});
      if(current===revision)status.textContent='';
    }
  }catch(error){if(current===revision)setPanelError(error);}
  finally {
    if(current===revision && service==='today')todayRefresh=setTimeout(()=>{
      if(!document.hidden)void show();
    },300000);
  }
}
openCalendar.addEventListener('click',()=>window.parent.postMessage({carluzOpenDate:today()},parentOrigin));
connectButton.addEventListener('click',()=>run(async()=>{
  await connect();
  await show();
}));
disconnectButton.addEventListener('click',()=>run(async()=>{
  if(document.documentElement.dataset.service==='notes')await state.notes?.flushNote?.();
  await disconnect();
  delete state.calendar;
  delete state.notes;
  delete state.kanban;
  await show();
}));
window.addEventListener('hashchange',()=>{void show();});
for(const type of ['online','offline'])window.addEventListener(type,()=>{
  if(document.documentElement.dataset.service==='today')void show();
});
function saveVisibleNote() {
  if(document.documentElement.dataset.service==='notes')void state.notes?.flushNote?.().catch(()=>{});
}
document.addEventListener('visibilitychange',()=>{
  if(document.hidden)saveVisibleNote();
  else if(document.documentElement.dataset.service==='today')void show();
});
window.addEventListener('pagehide',saveVisibleNote);
chrome.storage.onChanged.addListener((changes,area)=>{
  if(area==='local' && changes.carluzGoogleAccount && (!busy || document.documentElement.dataset.service==='travel')){
    delete state.calendar;
    delete state.notes;
    delete state.kanban;
    delete state.travel;
    void show();
  }
});
void show();
