import {edgeToken, cacheEdgeToken, removeEdgeToken, clearEdgeTokens} from './google-edge-auth.mjs';

export const scopes = {
  calendar: ['https://www.googleapis.com/auth/calendar.calendarlist.readonly', 'https://www.googleapis.com/auth/calendar.events', 'https://www.googleapis.com/auth/calendar.events.freebusy'],
  drive: ['https://www.googleapis.com/auth/drive.appdata']
};
const identityScope = 'https://www.googleapis.com/auth/userinfo.email';
const authorizationKey='workspace';
const requested=[identityScope,...scopes.calendar,...scopes.drive];
const urls = {
  calendar: 'https://www.googleapis.com/calendar/v3',
  drive: 'https://www.googleapis.com'
};
export class GoogleError extends Error {
  constructor(message, code) { super(message); this.code = code; }
}
const pinKey = 'carluzGoogleAccount';
const edge = () => /Edg\//.test(globalThis.navigator?.userAgent || '') ||
  globalThis.navigator?.userAgentData?.brands?.some(({brand}) => brand === 'Microsoft Edge') ||
  !chrome.identity.getAuthToken;
if (globalThis.chrome?.storage?.local?.setAccessLevel) {
  chrome.storage.local.setAccessLevel({accessLevel: 'TRUSTED_CONTEXTS'}).catch(() => {});
}
let profileEpoch = 0;
chrome.storage.onChanged.addListener((changes, area) => {
  if (area === 'local' && Object.hasOwn(changes, pinKey)) profileEpoch++;
});
export const savedAccount = async () => (await chrome.storage.local.get(pinKey))[pinKey] || null;
export async function disconnect() {
  await navigator.locks.request('carluz-google-account', async () => {
    await chrome.storage.local.remove(pinKey);
    await clearEdgeTokens();
    if (!edge()) await chrome.identity.clearAllCachedAuthTokens?.();
  });
}
let renewal, renewalMissUntil=0;
async function token(interactive, account) {
  const email=account?.email;
  try {
    const cached=await edgeToken(authorizationKey,requested,false,email);
    return {token:cached,web:true};
  }catch{}
  if(!edge() && chrome.runtime.getManifest().oauth2?.client_id){
    try{
      const result=await chrome.identity.getAuthToken({
        interactive,scopes:requested,enableGranularPermissions:true,
        ...(account?.id ? {account:{id:account.id}} : {})
      });
      if(result.token && (!result.grantedScopes || requested.every(scope=>result.grantedScopes.includes(scope))))
        return {token:result.token,web:false};
    }catch{}
  }
  if(interactive){
    try{return {...await edgeToken(authorizationKey,requested,true,email),web:true};}
    catch{throw new GoogleError('Autorize Calendário e Drive em Ajustes → Conta Google.','auth');}
  }
  if(account?.unified && Date.now()>=renewalMissUntil){
    renewal ??= (async()=>{
      const grant=await edgeToken(authorizationKey,requested,false,email,true);
      const current=await identify(grant.token);
      return navigator.locks.request('carluz-google-account',async()=>{
        if(current.id!==account.id || (await savedAccount())?.id!==account.id)
          throw new GoogleError('A sessão Google pertence a outra conta.','account');
        await cacheEdgeToken(authorizationKey,grant,current.email);
        return {...grant,web:true};
      });
    })().finally(()=>{renewal=null;});
    try{return await renewal;}
    catch{renewalMissUntil=Date.now()+60000;}
  }
  throw new GoogleError('Conecte ou renove a conta em Ajustes → Conta Google.','auth');
}
async function discard(authorization) {
  if(authorization.web)await removeEdgeToken(authorizationKey);
  else await chrome.identity.removeCachedAuthToken({token:authorization.token});
}
async function request(url, accessToken, init = {}) {
  const {body, headers, multipart, ...options} = init;
  let response;
  try {
    response = await fetch(url, {
      ...options, signal: AbortSignal.timeout(20000), credentials: 'omit', cache: 'no-store',
      redirect: 'error', referrerPolicy: 'no-referrer',
      headers: {Authorization: 'Bearer ' + accessToken, ...(body === undefined || multipart ? {} : {'Content-Type':'application/json'}), ...headers},
      body: multipart ? body : body === undefined ? undefined : JSON.stringify(body)
    });
  } catch { throw new GoogleError('O Google não respondeu. Confira o resultado antes de repetir uma alteração.', 'network'); }
  if (!response.ok) {
    const text = {401:'Reconecte a conta Google.',403:'O Google recusou o acesso. Confira a autorização e a API do serviço.',409:'O registro mudou. Atualize a lista.',412:'O registro mudou. Atualize a lista antes de editar.',429:'Limite temporário do Google. Aguarde e atualize.'};
    throw new GoogleError(text[response.status] || 'O Google recusou a solicitação.', response.status);
  }
  return response.status === 204 ? null : response.json();
}
async function identify(accessToken) {
  const data = await request('https://www.googleapis.com/oauth2/v2/userinfo', accessToken);
  if (!data.id || !data.email || data.verified_email !== true) throw new GoogleError('Não foi possível verificar a conta Google.', 'auth');
  return {id: data.id, email: data.email};
}
export async function connect() {
  const execute = async () => {
    const previous = await savedAccount();
    const authorization = await token(true,previous);
    const accessToken = authorization.token;
    const current = await identify(accessToken);
    if (previous && previous.id !== current.id) {
      await discard(authorization);
      throw new GoogleError('Este perfil está vinculado a outra conta Google.', 'account');
    }
    if (authorization.web && authorization.expiresAt) await cacheEdgeToken(authorizationKey,authorization,current.email);
    const profile={...current,unified:true};
    if(!previous?.unified || previous.email!==current.email)await chrome.storage.local.set({[pinKey]:profile});
    renewalMissUntil=0;
    return profile;
  };
  return navigator.locks.request('carluz-google-account', execute);
}
export function google(service, account) {
  return async (path, {query, ...options} = {}) => {
    if (!path.startsWith('/') || path.startsWith('//')) throw new Error('Rota inválida.');
    const epoch = profileEpoch;
    if ((await savedAccount())?.id !== account.id) throw new GoogleError('Atualize esta aba após trocar de conta.', 'account');
    const authorization = await token(false,account);
    const accessToken = authorization.token;
    try {
      const actual = await identify(accessToken);
      if (actual.id !== account.id || epoch !== profileEpoch || (await savedAccount())?.id !== account.id) {
        throw new GoogleError('A autorização pertence a outra conta. Reconecte neste perfil.', 'account');
      }
      const url = new URL(urls[service] + path);
      for (const [key, value] of Object.entries(query || {})) if (value !== undefined && value !== '') url.searchParams.set(key, value);
      const result = await request(url, accessToken, options);
      if (epoch !== profileEpoch || (await savedAccount())?.id !== account.id) throw new GoogleError('Conta alterada. Atualize a aba.', 'account');
      return result;
    } catch (error) {
      if (error.code === 401) await discard(authorization);
      throw error;
    }
  };
}
export const part = encodeURIComponent;
export async function pages(api, path, field, query = {}) {
  const results = [];
  let pageToken;
  do {
    const page = await api(path, {query:{...query, pageToken}});
    results.push(...(page[field] || []));
    pageToken = page.nextPageToken;
  } while (pageToken);
  return results;
}
