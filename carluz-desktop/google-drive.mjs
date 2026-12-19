const root = '/drive/v3/files';
const uuid = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/;
const id = value => typeof value === 'string' && uuid.test(value);
const shape = {
  trip: {title:'place',origin:'place',destination:'place'},
  note: {title:'title',body:'text'},
  board: {title:'title'},
  column: {boardId:'id',title:'title',position:'number'},
  card: {boardId:'id',columnId:'id',title:'title',body:'text',position:'number'}
};
function validValue(value,type) {
  if (type === 'number') return typeof value === 'number' && Number.isFinite(value);
  if (type === 'place') return typeof value === 'string' && value.length > 0 && value.length <= 160 && value.trim() === value;
  if (type === 'id') return id(value);
  return typeof value === 'string' && value.length <= (type === 'title' ? 300 : 100000);
}
export function validOperation(op) {
  if (!op || typeof op !== 'object' || !Object.hasOwn(shape,op.kind) || op.schema !== 1
    || !id(op.opId) || !id(op.entityId) || typeof op.deleted !== 'boolean'
    || !Array.isArray(op.parents) || !op.parents.every(id) || op.parents.includes(op.opId)
    || new Set(op.parents).size !== op.parents.length) return false;
  if (Object.hasOwn(op,'noteStyle') && (op.kind !== 'note' || op.deleted
    || !op.noteStyle || Object.keys(op.noteStyle).length !== 2
    || typeof op.noteStyle.pinned !== 'boolean'
    || !['plain','rose','lilac','mint','sand'].includes(op.noteStyle.tone))) return false;
  if (op.deleted) return op.data === null;
  const fields = Object.entries(shape[op.kind]);
  return op.data && Object.keys(op.data).length === fields.length
    && fields.every(([key,type])=>Object.hasOwn(op.data,key) && validValue(op.data[key],type));
}
function canonical(value) {
  if (Array.isArray(value)) return JSON.stringify(value.map(canonical));
  if (value && typeof value === 'object') return JSON.stringify(Object.keys(value).sort().map(k=>[k,canonical(value[k])]));
  return JSON.stringify(value);
}
export const sameOperation = (left,right) => canonical(left) === canonical(right);
export function heads(ops) {
  const groups = new Map();
  for (const op of ops) {
    if (!validOperation(op)) continue;
    const key = op.kind+'/'+op.entityId;
    if (!groups.has(key)) groups.set(key,new Map());
    groups.get(key).set(op.opId,op);
  }
  return [...groups.values()].map(group=>{
    const superseded = new Set([...group.values()].flatMap(op=>op.parents));
    return [...group.values()].filter(op=>!superseded.has(op.opId)).sort((a,b)=>a.opId.localeCompare(b.opId));
  }).filter(group=>group.length);
}

// Resolve trip ancestry before displaying a revision. Drive can list a child
// before its parent. A partial graph must never become a writable base.
export function tripGroups(rows) {
  const entities=new Map();
  for (const rec of rows) {
    if (rec.op.kind!=='trip' || !validOperation(rec.op)) continue;
    if (!entities.has(rec.op.entityId)) entities.set(rec.op.entityId,new Map());
    entities.get(rec.op.entityId).set(rec.op.opId,rec);
  }
  return [...entities.values()].map(revisions=>{
    const ready=[], children=new Map(), missing=new Map(), superseded=new Set();
    for (const [id,{op}] of revisions) {
      if (!op.parents.length) ready.push(id);
      missing.set(id,op.parents.length);
      for (const parent of op.parents) {
        if (!children.has(parent)) children.set(parent,[]);
        children.get(parent).push(id);
      }
    }
    const accepted=new Set(), pendingAncestry=new Set();
    for (let index=0;index<ready.length;index++) {
      const id=ready[index];
      accepted.add(id);
      const {op,pending}=revisions.get(id);
      if (pending || op.parents.some(parent=>pendingAncestry.has(parent))) pendingAncestry.add(id);
      for (const parent of op.parents) superseded.add(parent);
      for (const child of children.get(id)||[]) {
        const n=missing.get(child)-1;
        missing.set(child,n);
        if (n===0) ready.push(child);
      }
    }
    return {incomplete:accepted.size!==revisions.size,
      versions:[...accepted].filter(id=>!superseded.has(id)).sort().map(id=>({...revisions.get(id),pending:pendingAncestry.has(id)}))};
  });
}

export function personalDrive(api, accountId, mode = 'workspace') {
  if (!['workspace','travel'].includes(mode)) throw Error('Módulo do Drive inválido.');
  const schemaTag = mode === 'travel' ? 'travel-1' : '1';
  const belongs = op => validOperation(op) && (op.kind === 'trip') === (mode === 'travel');
  const prefix = (mode === 'travel' ? 'carluzTravel1:' : 'carluzDrive1:')+accountId+':';
  const key = opId => prefix + opId;
  const storage = chrome.storage.local;
  const lock = (suffix,fn) => navigator.locks.request(prefix+suffix,fn);
  const active = async () => {
    if ((await storage.get('carluzGoogleAccount')).carluzGoogleAccount?.id !== accountId) {
      throw Error('A conta mudou. Abra novamente o módulo.');
    }
  };
  const records = async () => {
    await active();
    const rows = Object.entries(await storage.get(null)).filter(([k,v])=>k.startsWith(prefix) && belongs(v?.op)).map(([,v])=>v);
    await active();
    return rows;
  };
  async function save(kind,entityId,parents,data,noteStyle) {
    const op = {schema:1,opId:crypto.randomUUID(),entityId:entityId||crypto.randomUUID(),kind,parents,deleted:data===null,data};
    if (data !== null && noteStyle) op.noteStyle = noteStyle;
    if (!belongs(op)) throw Error('Confira os dados antes de salvar.');
    await active();
    await storage.set({[key(op.opId)]:{op,pending:true}});
    return op;
  }
  async function retrieve(fileId) {
    const operation = await api(root+'/'+encodeURIComponent(fileId), {query:{alt:'media'}});
    if (!belongs(operation)) throw Error('Existe uma operação no Drive que esta versão não consegue interpretar.');
    return operation;
  }
  async function syncLocked() {
      await active();
      let pageToken;
      do {
        const page = await api(root,{query:{spaces:'appDataFolder',q:`appProperties has { key='carluzSchema' and value='${schemaTag}' } and trashed = false`,
          fields:'nextPageToken,files(id,appProperties)',pageSize:100,pageToken}});
        for (const file of page.files||[]) {
          const expected = file.appProperties?.carluzOpId;
          const cached = id(expected) ? (await storage.get(key(expected)))[key(expected)] : null;
          if (cached?.fileId === file.id && !cached.pending) continue;
          const op = await retrieve(file.id);
          if (expected && expected !== op.opId) throw Error('O ID da operação no Drive não confere.');
          const old = (await storage.get(key(op.opId)))[key(op.opId)];
          if (old && !sameOperation(old.op,op)) throw Error('Há duas operações com o mesmo ID. Sincronização pausada.');
          await active();
          await storage.set({[key(op.opId)]:{op,fileId:file.id,pending:false}});
        }
        pageToken=page.nextPageToken;
      } while (pageToken);
      for (const rec of await records()) {
        if (!rec.pending) continue;
        if (!rec.fileId) {
          const ids = await api(root+'/generateIds',{query:{space:'appDataFolder',count:1,type:'files'}});
          rec.fileId=ids.ids?.[0];
          if (!rec.fileId) throw Error('O Drive não reservou um ID de arquivo.');
          await active();
          await storage.set({[key(rec.op.opId)]:rec});
        }
        const metadata={id:rec.fileId,name:'op-'+rec.op.opId+'.json',parents:['appDataFolder'],mimeType:'application/json',
          appProperties:{carluzSchema:schemaTag,carluzOpId:rec.op.opId}};
        const boundary='carluz_'+crypto.randomUUID();
        const body=['--'+boundary,'Content-Type: application/json; charset=UTF-8','',JSON.stringify(metadata),
          '--'+boundary,'Content-Type: application/json; charset=UTF-8','',JSON.stringify(rec.op),'--'+boundary+'--',''].join('\r\n');
        try {
          await api('/upload'+root,{method:'POST',query:{uploadType:'multipart',fields:'id'},multipart:true,headers:{'Content-Type':'multipart/related; boundary='+boundary},body});
        } catch (error) {
          if (error.code !== 409) throw error;
          if (!sameOperation(await retrieve(rec.fileId),rec.op)) throw Error('O arquivo reservado contém outra operação.');
        }
        await active();
        await storage.set({[key(rec.op.opId)]:{...rec,pending:false}});
      }
  }
  const sync=()=>lock('sync',syncLocked);
  async function editTrip(entityId,expectedOpId,data,canSave=()=>true) {
    if (mode!=='travel') throw Error('Módulo do Drive inválido.');
    return lock('sync',async()=>{
      // Online saves first check for a newer version. Offline saves use the
      // cached parent and remain independent of later remote revisions.
      if (navigator.onLine) {
        try { await syncLocked(); }
        catch (error) { if (navigator.onLine && error.code!=='network') throw error; }
      }
      const group=tripGroups(await records()).find(x=>x.versions.some(({op})=>op.entityId===entityId));
      const [current]=group?.versions||[];
      if (!group || group.incomplete || group.versions.length!==1
        || current.op.deleted || current.op.opId!==expectedOpId) {
        const error=Error('A viagem mudou em outro dispositivo. Seus campos foram mantidos. Cancele e abra a versão atual para editar.');
        error.code='TRIP_STALE';
        throw error;
      }
      if (!canSave()) throw Error('A tela de edição foi fechada.');
      if (canonical(current.op.data)===canonical(data)) return current.op;
      return save('trip',entityId,[expectedOpId],data);
    });
  }
  return {save,sync,records,editTrip};
}
