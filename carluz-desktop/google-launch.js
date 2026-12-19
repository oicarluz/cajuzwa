chrome.action.onClicked.addListener(async tab => {
  if (tab.id !== undefined) {
    try {
      if (await chrome.tabs.sendMessage(tab.id,{openCarluzWorkspace:true})) return;
    } catch {
      // The active tab has no Carluz content script.
    }
  }
  await chrome.tabs.create({url:'https://web.whatsapp.com/'});
});

import {connect, disconnect, google, savedAccount, scopes} from './google-api.mjs';

const panel=chrome.runtime.getURL('google.html');
chrome.runtime.onMessage.addListener((message,sender,respond) => {
  if (sender.id!==chrome.runtime.id || !sender.url || !message?.carluzGoogle) return;
  const source=new URL(sender.url);
  source.search='';
  source.hash='';
  if (source.href!==panel) return;
  const execute=async () => {
    const {carluzGoogle:command,service,accountId,path,options}=message;
    if (command==='disconnect') return disconnect();
    if (command==='connect') return connect();
    if (!Object.hasOwn(scopes,service)) throw Error('Serviço Google inválido.');
    if (command!=='request') throw Error('Operação inválida.');
    const account=await savedAccount();
    if (!account || account.id!==accountId) throw Error('A conta do painel mudou. Atualize a página.');
    if (!allowedPath(service,path)) throw Error('Endereço de API inválido.');
    return google(service,account)(path,options);
  };
  execute().then(value=>respond({ok:true,value})).catch(error=>{
    respond({ok:false,message:error.code?error.message:'Não foi possível concluir a operação do Google.',code:error.code});
  });
  return true;
});

function allowedPath(service,path) {
  if (typeof path!=='string' || path.includes('\\') || path.includes('?') || path.includes('#') || /\/(?:\.|%2e){1,2}(?:\/|$)/i.test(path)) return false;
  if (service==='calendar') return path==='/users/me/calendarList' || path==='/freeBusy' || /^\/calendars\/[^/]+\/events(?:\/[^/]+)?$/.test(path);
  return service==='drive' && /^\/(?:upload\/)?drive\/v3\/files(?:\/[\w-]+)?$/.test(path);
}
