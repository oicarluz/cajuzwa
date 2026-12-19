import {pages, part} from './google-api.mjs';
import {button, confirmAction, el, field, run} from './google-ui.mjs';

export const today = () => localValue(new Date().toISOString(), Intl.DateTimeFormat().resolvedOptions().timeZone).slice(0,10);
export function localValue(value, timeZone) {
  const parts = Object.fromEntries(new Intl.DateTimeFormat('sv-SE', {
    timeZone, year:'numeric', month:'2-digit', day:'2-digit', hour:'2-digit', minute:'2-digit', hourCycle:'h23'
  }).formatToParts(new Date(value)).map(p => [p.type,p.value]));
  return `${parts.year}-${parts.month}-${parts.day}T${parts.hour}:${parts.minute}`;
}
const dateShift = (date, days) => {
  const value = new Date(date + 'T12:00Z');
  value.setUTCDate(value.getUTCDate()+days);
  return value.toISOString().slice(0,10);
};
export function eventTimes(allDay, start, end, zone) {
  if (!start || !end || (allDay ? end < start : end <= start)) throw Error('Confira as datas de início e fim.');
  if (allDay) return {start:{date:start}, end:{date:dateShift(end,1)}};
  new Intl.DateTimeFormat('pt-BR', {timeZone:zone});
  return {start:{dateTime:start + ':00',timeZone:zone}, end:{dateTime:end + ':00',timeZone:zone}};
}
const eventPath = (calendar, event) => '/calendars/' + part(calendar) + '/events' + (event ? '/' + part(event) : '');

const browserZone=()=>Intl.DateTimeFormat().resolvedOptions().timeZone;
const calendarDate=date=>new Date(date+'T12:00:00Z');
const formatDate=(date,options)=>calendarDate(date).toLocaleDateString('pt-BR',{...options,timeZone:'UTC'});
const dayStart=date=>new Date(date+'T00:00:00').toISOString();
const weekStart=date=>dateShift(date,-calendarDate(date).getUTCDay());

const canEdit=calendar=>['owner','writer'].includes(calendar?.accessRole);
const freeBusyOnly=calendar=>calendar.accessRole==='freeBusyReader';

async function listCalendars(api) {
  const calendars=await pages(api,'/users/me/calendarList','items',{maxResults:250,showHidden:true});
  return calendars.map(calendar=>({...calendar,summary:calendar.summaryOverride||calendar.summary||'Agenda sem nome'}));
}

async function eventsIn(api,calendars,from,to) {
  const timeMin=dayStart(from),timeMax=dayStart(to);
  const availability=calendars.filter(freeBusyOnly);
  const requests=calendars.filter(calendar=>!freeBusyOnly(calendar)).map(async calendar=>{
    const items=await pages(api,eventPath(calendar.id),'items',{timeMin,timeMax,singleEvents:true,orderBy:'startTime',maxResults:250});
    return {
      events:items.filter(event=>event.start&&event.end).map(event=>({calendar,event})),
      missing:0
    };
  });
  for(let index=0;index<availability.length;index+=50){
    const group=availability.slice(index,index+50);
    requests.push((async()=>{
      const result=await api('/freeBusy',{method:'POST',body:{timeMin,timeMax,items:group.map(({id})=>({id}))}});
      const events=[];
      let missing=0;
      for(const calendar of group){
        const answer=result.calendars?.[calendar.id];
        if(!answer || answer.errors?.length){missing++;continue;}
        for(const slot of answer.busy||[])events.push({calendar,event:{
          summary:'Ocupado',start:{dateTime:slot.start},end:{dateTime:slot.end}
        }});
      }
      return {events,missing};
    })().catch(error=>{error.calendarCount=group.length;throw error;}));
  }
  const results=await Promise.allSettled(requests);
  const complete=results.filter(result=>result.status==='fulfilled');
  if(results.length&&!complete.length)throw results[0].reason;
  const events=complete.flatMap(result=>result.value.events).sort((a,b)=>{
    const key=event=>event.start.date || new Date(event.start.dateTime).toISOString();
    return key(a.event).localeCompare(key(b.event));
  });
  const missing=results.reduce((count,result)=>count+(result.status==='fulfilled'?result.value.missing:result.reason.calendarCount||1),0);
  return {events,missing};
}

export function isOnDate(event,date) {
  if(event.start.date)return event.start.date<=date && event.end.date>date;
  return Date.parse(event.start.dateTime)<Date.parse(dayStart(dateShift(date,1))) &&
    Date.parse(event.end.dateTime)>Date.parse(dayStart(date));
}

function eventLabel(event,date) {
  if(event.start.date)return 'Dia inteiro';
  const [start,time]=localValue(event.start.dateTime,browserZone()).split('T');
  return start<date ? 'Em andamento' : time;
}

export async function todayView({root,api,openDay}) {
  const from=today();
  const calendars=await listCalendars(api);
  const {events,missing}=await eventsIn(api,calendars,from,dateShift(from,8));
  if(!root.isConnected)return;
  const week=el('div',undefined,{class:'today-list'});
  root.append(week);
  if(missing)week.append(el('p','Algumas agendas estão indisponíveis.',{class:'muted'}));
  for(let index=0;index<8;index++){
    const date=dateShift(from,index);
    const items=events.filter(({event})=>isOnDate(event,date) &&
      (date!==from || event.start.date || Date.parse(event.end.dateTime)>Date.now()));
    if(index===0 && !items.length) week.append(el('p','Nenhum compromisso restante hoje.',{class:'muted'}));
    if(!items.length)continue;
    const group=el('section');
    group.append(button(index===0?'Compromissos de hoje':formatDate(date,{weekday:'long',day:'numeric',month:'long'}),
      async()=>openDay(date)));
    const list=el('ul');
    for(const {event} of items)list.append(el('li',eventLabel(event,date)+' · '+(event.summary||'Sem título')));
    group.append(list);
    week.append(group);
  }
  if(!missing && !week.querySelector('section'))week.append(el('p','Nenhum compromisso restante nos próximos 7 dias.',{class:'muted'}));
}

export async function calendarView({root, api, state}) {
  const calendars=await listCalendars(api);
  if(!calendars.length){root.append(el('p','Nenhuma agenda encontrada nesta conta.'));return;}
  state.selected ??= new Set(calendars.filter(c=>!c.hidden && c.selected!==false).map(c=>c.id));
  const writable=calendars.filter(canEdit);
  state.date ??= today();
  state.mode ??= 'month';
  root.classList.add('calendar-detail');
  const bar=el('div',undefined,{class:'row calendar-actions'});
  const format=el('div',undefined,{class:'row calendar-modes',role:'group','aria-label':'Visão do calendário'});
  const modes=[['month','Mês'],['week','Semana'],['day','Dia']].map(([mode,label])=>{
    const control=button(label,async()=>{state.mode=mode;await load();});
    format.append(control);
    return [mode,control];
  });
  const date=el('input',undefined,{type:'date','aria-label':'Data selecionada'});
  const period=el('strong',undefined,{class:'calendar-period','aria-live':'polite'});
  const calendarBox=el('details',undefined,{class:'calendar-sources'});
  calendarBox.append(el('summary','Agendas Google'));
  for(const calendar of calendars){
    const check=el('input',undefined,{type:'checkbox'});
    check.checked=state.selected.has(calendar.id);
    check.addEventListener('change',()=>run(async()=>{
      if(check.checked)state.selected.add(calendar.id);
      else state.selected.delete(calendar.id);
      await load();
    }));
    field(calendarBox,calendar.summary,check);
  }
  const grid=el('div',undefined,{class:'calendar-grid'});
  const list=el('section',undefined,{class:'calendar-events','aria-label':'Eventos do dia'});
  const detail=el('section',undefined,{'aria-label':'Editor de eventos',class:'calendar-editor'});
  const side=el('aside',undefined,{class:'calendar-side'});
  side.append(detail,list);
  const split=el('div',undefined,{class:'calendar-layout'});
  split.append(grid,side);
  let currentEvents=[], missing=0;
  const go=async day=>{
    state.date=day;
    detail.replaceChildren();
    await load();
  };
  const offset=step=>{
    if(state.mode==='month'){
      const month=calendarDate(state.date.slice(0,7)+'-01');
      month.setUTCMonth(month.getUTCMonth()+step);
      return month.toISOString().slice(0,10);
    }
    return dateShift(state.date,step*(state.mode==='week'?7:1));
  };
  date.addEventListener('change',()=>run(async()=>{if(date.value)await go(date.value);}));
  bar.append(button('Anterior',async()=>go(offset(-1))),period,button('Próximo',async()=>go(offset(1))),
    button('Hoje',async()=>go(today())),date,format);
  if(writable.length)bar.append(button('Novo evento',async()=>edit(null,null)));
  root.append(bar,calendarBox,split);

  function eventsFor(day){return currentEvents.filter(({event})=>isOnDate(event,day));}

  function renderDay(){
    list.replaceChildren(el('h2',formatDate(state.date,{weekday:'long',day:'numeric',month:'long'})));
    const events=eventsFor(state.date);
    if(missing)list.append(el('p','Algumas agendas estão indisponíveis.',{class:'muted'}));
    if(!events.length&&!missing)list.append(el('p',state.selected.size?'Nenhum evento nesta data.':'Selecione uma agenda.',{class:'muted'}));
    for(const {event,calendar} of events){
      const item=button(event.summary||'Sem título',async()=>edit(event,calendar));
      item.className='item';
      item.append(el('span',eventLabel(event,state.date)+' · '+calendar.summary));
      list.append(item);
    }
  }

  async function load(){
    const month=state.date.slice(0,7)+'-01';
    const endOfMonth=calendarDate(month);
    endOfMonth.setUTCMonth(endOfMonth.getUTCMonth()+1);
    const nextMonth=endOfMonth.toISOString().slice(0,10);
    const from=state.mode==='month'?weekStart(month):state.mode==='week'?weekStart(state.date):state.date;
    const days=state.mode==='month'?Math.ceil((Date.parse(nextMonth)-Date.parse(from))/604800000)*7:state.mode==='week'?7:1;
    period.textContent=state.mode==='month'?formatDate(state.date,{month:'long',year:'numeric'}):
      state.mode==='week'?formatDate(from,{day:'numeric',month:'short'})+' a '+formatDate(dateShift(from,6),{day:'numeric',month:'short'}):
      formatDate(state.date,{day:'numeric',month:'long',year:'numeric'});
    date.value=state.date;
    for(const [mode,control] of modes)control.setAttribute('aria-pressed',String(state.mode===mode));
    grid.hidden=state.mode==='day';
    split.dataset.mode=state.mode;
    grid.replaceChildren();
    list.replaceChildren(el('p','Carregando compromissos…',{role:'status',class:'muted'}));
    try {
      ({events:currentEvents,missing}=await eventsIn(api,calendars.filter(c=>state.selected.has(c.id)),from,dateShift(from,days)));
    } catch(error) {
      list.replaceChildren(el('p','A Agenda está indisponível.',{class:'muted'}));
      throw error;
    }
    if(!root.isConnected)return;
    renderDay();
    if(grid.hidden)return;
    for(let i=0;i<7;i++)grid.append(el('span',formatDate(dateShift(from,i),{weekday:'short'}),{class:'calendar-weekday'}));
    for(let i=0;i<days;i++){
      const day=dateShift(from,i);
      const items=eventsFor(day);
      const cell=button('',async()=>{
        state.date=day;date.value=day;detail.replaceChildren();
        if(state.mode==='month' && !day.startsWith(month.slice(0,7)))await load();
        else{
          for(const other of grid.querySelectorAll('button'))other.setAttribute('aria-pressed',String(other.dataset.date===day));
          renderDay();
        }
      });
      cell.className='calendar-day';
      cell.dataset.date=day;
      cell.setAttribute('aria-label',formatDate(day,{dateStyle:'full'})+', '+items.length+' evento(s)');
      cell.setAttribute('aria-pressed',String(day===state.date));
      if(day===today())cell.setAttribute('aria-current','date');
      if(state.mode==='month' && !day.startsWith(month.slice(0,7)))cell.classList.add('other');
      cell.append(el('strong',String(Number(day.slice(-2)))),...items.slice(0,2).map(({event})=>
        el('span',event.summary||'Sem título',{class:'calendar-chip'})));
      if(items.length>2)cell.append(el('span','+'+(items.length-2),{class:'muted'}));
      grid.append(cell);
    }
  }

  function edit(event, calendar, series = false) {
    if(event&&!canEdit(calendar)){
      const info=el('div',undefined,{class:'card event-readonly'});
      info.append(el('h2',event.summary||'Sem título'),el('p',calendar.summary),
        el('p',eventLabel(event,state.date)),el('p',event.description||''),
        el('p',freeBusyOnly(calendar)?'Acesso somente à disponibilidade.':'Agenda somente leitura.'),
        button('Fechar detalhes',async()=>detail.replaceChildren()));
      detail.replaceChildren(info);
      return;
    }
    const form = el('form');
    form.append(el('h2',event ? series ? 'Editar toda a série' : event.recurringEventId ? 'Editar só este evento' : 'Editar evento' : 'Novo evento'));
    const picker = el('select');
    for (const item of writable) picker.append(el('option',item.summary,{value:item.id}));
    picker.value=calendar?.id || writable.find(item=>state.selected.has(item.id))?.id || writable[0].id;
    picker.disabled = Boolean(event);
    field(form,'Agenda',picker);
    const title = field(form,'Título',el('input',undefined,{required:''}));
    title.value = event?.summary || '';
    const description = field(form,'Descrição',el('textarea'));
    description.value = event?.description || '';
    const day = field(form,'Dia inteiro',el('input',undefined,{type:'checkbox'}));
    day.checked = Boolean(event?.start?.date);
    const zone = field(form,'Fuso horário (IANA)',el('input',undefined,{required:''}));
    zone.value = event?.start?.timeZone || calendar?.timeZone || Intl.DateTimeFormat().resolvedOptions().timeZone;
    const start = field(form,'Início',el('input',undefined,{required:''}));
    const end = field(form,'Fim',el('input',undefined,{required:''}));
    const setTypes = () => { start.type=end.type=day.checked?'date':'datetime-local';zone.disabled=day.checked; };
    setTypes();
    start.value = event?.start?.date || (event?.start?.dateTime ? localValue(event.start.dateTime,zone.value) : state.date+'T09:00');
    end.value = event?.end?.date ? dateShift(event.end.date,-1) : event?.end?.dateTime ? localValue(event.end.dateTime,zone.value) : state.date+'T10:00';
    day.addEventListener('change', () => {
      const first=start.value.slice(0,10)||state.date;
      const last=end.value.slice(0,10)||first;
      setTypes();
      start.value=day.checked?first:first+'T09:00';
      end.value=day.checked?last:last+'T10:00';
    });
    const recurrence = el('select');
    recurrence.append(el('option','Manter como está',{value:''}),el('option','Sem repetição',{value:'none'}));
    for (const [value,label] of [['DAILY','Diariamente'],['WEEKLY','Semanalmente'],['MONTHLY','Mensalmente'],['YEARLY','Anualmente']]) {
      recurrence.append(el('option',label,{value}));
    }
    if (!event || series || !event.recurringEventId) field(form,'Repetição',recurrence);
    if (event?.recurringEventId) form.append(button('Editar série inteira',async () => {
      edit(await api(eventPath(calendar.id,event.recurringEventId)),calendar,true);
    }));
    form.append(el('button','Salvar',{type:'submit'}),button('Fechar editor',async()=>detail.replaceChildren()));
    if (event) {
      form.append(button(series ? 'Cancelar toda a série' : event.recurringEventId ? 'Cancelar só este evento' : 'Cancelar evento',async () => {
        if (!await confirmAction(series ? 'Cancelar toda a série no Google Agenda?' : 'Cancelar este evento no Google Agenda?')) return;
        await api(eventPath(calendar.id,event.id),{method:'DELETE',headers:event.etag?{'If-Match':event.etag}:{}});
        detail.replaceChildren();
        await load();
      }));
    }
    const draftId = event ? null : [...crypto.getRandomValues(new Uint8Array(16))]
      .map(byte => byte.toString(16).padStart(2,'0')).join('');
    form.addEventListener('submit', e => {
      e.preventDefault();
      void run(async () => {
        if(!title.value.trim())throw Error('Informe o título do evento.');
        const body = {summary:title.value.trim(),description:description.value,...eventTimes(day.checked,start.value,end.value,zone.value.trim())};
        if (recurrence.value === 'none') body.recurrence = [];
        else if (recurrence.value) {
          const existing = event?.recurrence || [];
          body.recurrence = existing.some(rule => rule.startsWith('RRULE:'))
            ? existing.map(rule => rule.startsWith('RRULE:')
              ? rule.replace(/FREQ=[A-Z]+/,'FREQ='+recurrence.value) : rule)
            : ['RRULE:FREQ='+recurrence.value];
        }
        if (!event) { body.id = draftId; picker.disabled = true; }
        try {
          await api(eventPath(picker.value,event?.id),{method:event?'PATCH':'POST',body,headers:event?.etag?{'If-Match':event.etag}:{}});
        } catch (error) {
          // Same client-chosen id: a 409 on retry means the lost first
          // response had already created this draft; do not duplicate it.
          if (event || error.code !== 409) throw error;
        }
        state.selected.add(picker.value);
        detail.replaceChildren();
        await load();
      });
    });
    detail.replaceChildren(form);
    title.focus();
  }
  await load();
}
