const pinKey='carluzGoogleAccount';
export const savedAccount = async () => (await chrome.storage.local.get(pinKey))[pinKey] || null;

async function call(command, args) {
  let reply;
  try { reply=await chrome.runtime.sendMessage({carluzGoogle:command,...args}); }
  catch { throw Error('Recarregue a página do Carluz para reconectar a extensão.'); }
  if (!reply?.ok) {
    const error=Error(reply?.message || 'O serviço Google não respondeu.');
    error.code=reply?.code;
    throw error;
  }
  return reply.value;
}
export const connect = () => call('connect');
export const disconnect = () => call('disconnect');
export const google = (service, account) => (path, options) => call('request',{service,accountId:account.id,path,options});

export const social = (account,operation,args={}) => call('social',{accountId:account.id,operation,args});
