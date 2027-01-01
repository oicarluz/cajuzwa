/* Carluz personal Passport collector. No public web endpoint; no bank write APIs. */
const PASSPORT_BASE = 'https://api.pluggy.ai';
const DRIVE_BASE = 'https://www.googleapis.com/drive/v3/files';
const FILE_NAME = 'Carluz-Passport.json';
const MAX_BYTES = 8 * 1024 * 1024;
const ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function checkedJson(url, options) {
  const response = UrlFetchApp.fetch(url, Object.assign({
    muteHttpExceptions: true, followRedirects: false
  }, options));
  const code = response.getResponseCode();
  if (code < 200 || code >= 300) throw Error('Serviço indisponível (' + code + ')');
  const text = response.getContentText();
  if (text.length > MAX_BYTES) throw Error('Resposta acima do limite');
  try { return JSON.parse(text); } catch (_) { throw Error("Resposta inválida do serviço"); }
}

function loadConfig() {
  const p = PropertiesService.getScriptProperties();
  const ids = (p.getProperty('PASSPORT_ITEM_IDS') || '').split(',').map(s => s.trim()).filter(Boolean);
  const clientId = p.getProperty('PASSPORT_CLIENT_ID');
  const clientSecret = p.getProperty('PASSPORT_CLIENT_SECRET');
  if (!clientId || !clientSecret || ids.length < 1 || ids.length > 5 || new Set(ids).size !== ids.length || !ids.every(s => ID.test(s)))
    throw Error('Configure o acesso pessoal no Passport e nas propriedades do script.');
  return {p, clientId, clientSecret, ids};
}

function listAccounts(get, itemId) {
  let result = [];
  for (let page = 1; page <= 20; page++) {
    const r = get('/accounts?itemId=' + encodeURIComponent(itemId) + '&pageSize=500&page=' + page);
    if (!Array.isArray(r.results) || !Number.isInteger(r.totalPages) || r.totalPages > 20)
      throw Error('Página de contas inválida');
    result = result.concat(r.results);
    if (page >= r.totalPages) return result;
  }
  throw Error('Limite de páginas de contas');
}

function listTransactions(get, accountId, from, to) {
  let query = '?accountId=' + encodeURIComponent(accountId) + '&dateFrom=' + from + '&dateTo=' + to;
  const seen = new Set(), rows = [];
  for (let step = 0; step < 100; step++) {
    if (seen.has(query)) throw Error('Cursor repetido');
    seen.add(query);
    const r = get('/v2/transactions' + query);
    if (!Array.isArray(r.results)) throw Error('Página de transações inválida');
    rows.push(...r.results);
    if (r.next === null) return rows;
    if (typeof r.next !== 'string' || !r.next.startsWith('?') || r.next.length > 8192)
      throw Error('Cursor inválido');
    query = r.next; // only appended to a fixed HTTPS endpoint, never to an external URL
  }
  throw Error('Limite de páginas de transações');
}

function cents(value) {
  if (typeof value !== 'number' || !Number.isFinite(value) || Math.abs(value) >= 1e9)
    return null;
  const n = Math.round(Math.abs(value) * 100);
  if (Math.abs(Math.abs(value) * 100 - n) > 0.000001) return null;
  return String(value < 0 ? -n : n);
}
function cleanText(s, max) {
  return typeof s === 'string' ? s.replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, max) : '';
}

function isoDay(value) {
  const day = cleanText(value, 64).slice(0, 10);
  return /^\d{4}-\d{2}-\d{2}$/.test(day) ? day : '';
}
function month(value) {
  const m=cleanText(value, 12);
  return /^\d{4}-(0[1-9]|1[0-2])$/.test(m) ? m : '';
}
function referenceHash(value) {
  const ref=cleanText(value, 128);
  // Only a strong Pix end-to-end reference can be compared across accounts.
  // Never store raw counterparties, bank numbers, tax numbers or payment IDs.
  if (!/^E[A-Za-z0-9]{25,40}$/.test(ref)) return '';
  return Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, ref, Utilities.Charset.UTF_8)
    .map(b=>((b+256)%256).toString(16).padStart(2,'0')).join('');
}
// Keep only the kind of holder; a CPF/CNPJ must never be exported.
function holderKind(account) {
  const value=typeof account.taxNumber==='string'?account.taxNumber:'';
  const digits=value.replace(/[^0-9]/g,'');
  return digits.length===11?'PF':digits.length===14?'PJ':'';
}
function makeSnapshot(get, ids, email, now) {
  const to = Utilities.formatDate(now, 'America/Maceio', 'yyyy-MM-dd');
  const from = Utilities.formatDate(new Date(now.getTime() - 90*86400000), 'America/Maceio', 'yyyy-MM-dd');
  const accounts = [], transactions = [], connections = [], accountIds = new Set(), transactionIds = new Set(), bills = new Map();
  for (const itemId of ids) {
    const item = get('/items/' + itemId);
    if (item.id !== itemId) throw Error('Identidade da conexão incorreta');
    const connectionName = cleanText(item.connector && item.connector.name, 100) || 'Banco';
    connections.push({id:itemId, name:connectionName, status: cleanText(item.status, 64),
      updatedAt: cleanText(item.lastUpdatedAt, 64)});
    if (item.status !== 'UPDATED') continue;
    for (const a of listAccounts(get, itemId)) {
      if (!ID.test(a.id) || accountIds.has(a.id)) throw Error('Identidade de conta inválida');
      if (a.currencyCode !== 'BRL' || !['BANK','CREDIT'].includes(a.type) || a.type === 'CREDIT' && a.subtype !== 'CREDIT_CARD') continue;
      accountIds.add(a.id);
      accounts.push({id:a.id, itemId, type:a.type, name:cleanText(a.name || a.marketingName, 100) || connectionName,
        balanceCents:cents(a.balance), creditLimitCents:cents(a.creditData && a.creditData.creditLimit),
        availableCreditLimitCents:cents(a.creditData && a.creditData.availableCreditLimit),
        subtype:cleanText(a.subtype,40),brand:cleanText(a.creditData && a.creditData.brand,40),holderKind:holderKind(a),
        closeDate:isoDay(a.creditData && a.creditData.balanceCloseDate),
        dueDate:isoDay(a.creditData && a.creditData.balanceDueDate)});
      for (const t of listTransactions(get, a.id, from, to)) {
        if (!ID.test(t.id) || t.accountId !== a.id || transactionIds.has(t.id)) throw Error('Identidade da transação inválida');
        transactionIds.add(t.id);
        const rawAmount = t.amountInAccountCurrency == null ? t.amount : t.amountInAccountCurrency;
        const v = cents(rawAmount);
        const date = typeof t.date === 'string' ? t.date.slice(0,10) : '';
        if (v === null || !/^\d{4}-\d{2}-\d{2}$/.test(date) || !['DEBIT','CREDIT'].includes(t.type))
          throw Error('Transação inválida');
        if(Number(v)===0)continue;
        const meta = t.creditCardMetadata || {};
        const billId=ID.test(meta.billId||'')?meta.billId:'';
        if(a.type==='CREDIT'&&billId&&!bills.has(billId)){
          // Optional bill enrichment. Failure cannot erase the complete transaction snapshot.
          let b=null;
          try {const data=get('/bills/'+billId);if(data.id===billId&&(!data.accountId||data.accountId===a.id)&&data.totalAmountCurrencyCode==='BRL')b=data;} catch(e) {}
          bills.set(billId,b);
        }
        const bill=bills.get(billId);
        transactions.push({id:t.id, accountId:a.id, providerId:cleanText(t.providerId,256),
          day:date, cents:String(Math.abs(Number(v))), direction:t.type,
          status:cleanText(t.status,64), title:cleanText(t.description,200) || 'Movimentação',
          category:cleanText(t.category,80), installmentNumber:Number.isInteger(meta.installmentNumber)?meta.installmentNumber:null,
          totalInstallments:Number.isInteger(meta.totalInstallments)?meta.totalInstallments:null,
          paymentMethod:cleanText(t.paymentData && t.paymentData.paymentMethod,40),
          operationType:cleanText(t.operationType,64),categoryId:cleanText(t.categoryId,40),
          purchaseDay:isoDay(meta.purchaseDate),billId:billId,billPostDate:isoDay(meta.billPostDate),
          billDueDate:isoDay(bill&&bill.dueDate),billCloseDate:isoDay(bill&&bill.billClosingDate),
          forecastMonth:month(meta.billForecastDate),referenceHash:referenceHash(t.paymentData && t.paymentData.referenceNumber)});
      }
    }
  }
  return {schema:2,source:'pluggy-passport',ownerEmail:email.toLowerCase(),generatedAt:now.toISOString(),from,to,
    connections,accounts,transactions};
}

function assertPrivateFile(id, token) {
  if (!/^[A-Za-z0-9_-]{1,256}$/.test(id)) throw Error('Arquivo inválido');
  const f = checkedJson(DRIVE_BASE + '/' + id +
    '?fields=id,name,ownedByMe,shared,trashed,mimeType,appProperties', {headers:{Authorization:'Bearer '+token}});
  if (f.id !== id || f.name !== FILE_NAME || f.ownedByMe !== true || f.shared !== false || f.trashed !== false ||
      f.mimeType !== 'application/json' || !f.appProperties || f.appProperties.carluzPassport !== '1')
    throw Error('Arquivo não é privado ou não pertence ao coletor.');
}
function saveSnapshot(p, snapshot) {
  const token = ScriptApp.getOAuthToken();
  const headers = {Authorization:'Bearer '+token};
  let id = p.getProperty('PASSPORT_FILE_ID');
  const data = JSON.stringify(snapshot);
  if (Utilities.newBlob(data).getBytes().length > MAX_BYTES) throw Error('Arquivo acima do limite');
  if (!id) {
    const f = checkedJson(DRIVE_BASE+'?fields=id', {method:'post', headers,
      contentType:'application/json',payload:JSON.stringify({name:FILE_NAME,mimeType:'application/json',appProperties:{carluzPassport:'1'}})});
    id = f.id;
    if (!/^[A-Za-z0-9_-]{1,256}$/.test(id)) throw Error('Arquivo inválido');
    p.setProperty('PASSPORT_FILE_ID',id);
  }
  assertPrivateFile(id,token);
  checkedJson('https://www.googleapis.com/upload/drive/v3/files/'+id+'?uploadType=media&fields=id',
    {method:'patch',headers,contentType:'application/json',payload:data});
}

// Run by its owner. Failed or partial API reads leave the last complete snapshot untouched.
function syncPassport() {
  const lock = LockService.getScriptLock();
  if (!lock.tryLock(5000)) return;
  try {
    const c = loadConfig();
    const email = Session.getEffectiveUser().getEmail();
    if (!email) throw Error('Conta Google não identificada');
    const auth = checkedJson(PASSPORT_BASE+'/auth', {method:'post',contentType:'application/json',
      payload:JSON.stringify({clientId:c.clientId,clientSecret:c.clientSecret})});
    if (typeof auth.apiKey !== 'string' || !auth.apiKey) throw Error('Autorização indisponível');
    const get = path => checkedJson(PASSPORT_BASE+path,{headers:{'X-API-KEY':auth.apiKey}});
    saveSnapshot(c.p,makeSnapshot(get,c.ids,email,new Date()));
  } finally { lock.releaseLock(); }
}
function installPassportSync() {
  syncPassport(); // do not schedule until authorization and a real read succeed
  stopPassportSync();
  ScriptApp.newTrigger('syncPassport').timeBased().everyHours(12).create();
}
function stopPassportSync() {
  ScriptApp.getProjectTriggers().filter(t=>t.getHandlerFunction()==='syncPassport')
    .forEach(t=>ScriptApp.deleteTrigger(t));
}
