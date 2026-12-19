const edgeClientId = '754529981447-oph0rb48trt4ui6v9948k98t4125m28g.apps.googleusercontent.com';
const prefix = 'carluzEdgeOAuth:';
const storage = () => chrome.storage.session;
const key = service => prefix + service;

export async function edgeToken(service, requested, interactive, email, renew=false) {
  const cache = storage();
  if (!cache || !chrome.identity.launchWebAuthFlow || !chrome.identity.getRedirectURL) {
    throw Error('A autorização de extensões está indisponível neste navegador.');
  }
  const saved = (await cache.get(key(service)))[key(service)];
  if (!interactive && !renew && saved?.expiresAt > Date.now() + 30000 && (!email || saved.email === email)) return saved.token;
  if (!interactive && !renew) throw Error('Renove a conta Google em Ajustes.');
  const redirect = new URL(chrome.identity.getRedirectURL('google-oauth'));
  const state = crypto.randomUUID();
  const url = new URL('https://accounts.google.com/o/oauth2/v2/auth');
  url.search = new URLSearchParams({
    client_id: edgeClientId,
    redirect_uri: redirect.href,
    response_type: 'token',
    scope: requested.join(' '),
    state,
    prompt: interactive?(email?'consent':'select_account'):'none'
  });
  if (email) url.searchParams.set('login_hint', email);
  const result = await chrome.identity.launchWebAuthFlow({url:url.href,interactive,...(!interactive?{abortOnLoadForNonInteractive:false,timeoutMsForNonInteractive:6000}:{})});
  if (!result) throw Error('A autorização foi cancelada.');
  const callback = new URL(result);
  if (callback.origin !== redirect.origin || callback.pathname !== redirect.pathname || callback.search) {
    throw Error('O endereço de retorno OAuth não confere.');
  }
  const fields = new URLSearchParams(callback.hash.slice(1));
  if (fields.get('state') !== state || fields.has('error')) throw Error('A autorização OAuth não foi confirmada.');
  const token = fields.get('access_token');
  const lifetime = Number(fields.get('expires_in'));
  const granted = new Set((fields.get('scope') || '').split(/\s+/).map(scope =>
    scope === 'email' ? 'https://www.googleapis.com/auth/userinfo.email' : scope));
  if (!token || !Number.isSafeInteger(lifetime) || lifetime <= 30 ||
    !requested.every(scope => granted.has(scope))) throw Error('Permissões ou validade da autorização incompletas.');
  return {token, expiresAt:Date.now()+Math.min(lifetime,3600)*1000};
}

export async function cacheEdgeToken(service, authorization, email) {
  await storage().set({[key(service)]:{...authorization,email}});
}
export async function removeEdgeToken(service) {
  await storage()?.remove(key(service));
}
export async function clearEdgeTokens() {
  const cache = storage();
  if (cache) await cache.remove(Object.keys(await cache.get(null)).filter(item=>item.startsWith(prefix)));
}
