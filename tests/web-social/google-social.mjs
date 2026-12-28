// Dedicated normal-Drive namespace. Do not use appData or a whole-Drive scope.
export const SOCIAL_SCOPE='https://www.googleapis.com/auth/drive.file';
export const MAX_SOCIAL_UPLOAD=32*1024*1024;
const folder='application/vnd.google-apps.folder', fields='id,name,mimeType,trashed,parents,size,sha256Checksum,appProperties,ownedByMe,capabilities(canAddChildren,canShare)';
export const validId=s=>typeof s==='string' && /^[A-Za-z0-9_-]{1,256}$/.test(s);
export const validCircle=s=>typeof s==='string'&&/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(s);
export const validName=s=>typeof s==='string'&&s.trim().length>0&&s.length<=120&&!/[\u0000-\u001f\u007f-\u009f/\\]/.test(s);
export const validMime=s=>typeof s==='string'&&s.length<=127&&/^[A-Za-z0-9][A-Za-z0-9_.+-]*\/[A-Za-z0-9][A-Za-z0-9_.+-]*$/.test(s)&&!s.startsWith('application/vnd.google-apps.');
const fail=message=>{throw Error(message)};
const assert=(condition,message='Acesso privado não confirmado.')=>{if(!condition)fail(message)};
const active=acl=>acl.filter(p=>p.deleted!==true);
export function privateAcl(acl) {
  return Array.isArray(acl)&&active(acl).length>0&&active(acl).filter(p=>p.role==='owner').length===1&&
    active(acl).every(p=>p.type==='user'&&['owner','reader','commenter'].includes(p.role)&&validId(p.id));
}
export function marker(circle,kind){assert(validCircle(circle)&&['circle','asset'].includes(kind));return {carluzSocialSchema:'1',carluzSocialCircle:circle,carluzSocialKind:kind};}
const ownsMarker=(f,circle,kind)=>validCircle(circle)&&f.appProperties?.carluzSocialSchema==='1'&&f.appProperties?.carluzSocialCircle===circle&&f.appProperties?.carluzSocialKind===kind;
export function parseCircle(f,acl){
  const id=f?.appProperties?.carluzSocialCircle;
  if(!f||!validId(f.id)||!validName(f.name)||f.trashed!==false||f.mimeType!==folder||!ownsMarker(f,id,'circle')||!privateAcl(acl))return null;
  return {fileId:f.id,circleId:id,name:f.name,canAdd:f.capabilities?.canAddChildren===true,canShare:f.capabilities?.canShare===true,owned:f.ownedByMe===true};
}
const ids=acl=>new Set(active(acl).map(p=>p.id));
const sameIds=(a,b)=>a.size===b.size&&[...a].every(id=>b.has(id));
export function parseAsset(f,circle,acl,audience){
  if(!f||!validId(f.id)||!validName(f.name)||f.trashed!==false||!validMime(f.mimeType)||f.parents?.length!==1||f.parents[0]!==circle.fileId||
    !ownsMarker(f,circle.circleId,'asset')||!privateAcl(acl)||![...ids(acl)].every(id=>audience.has(id)))return null;
  const size=Number(f.size);
  return {fileId:f.id,name:f.name,mimeType:f.mimeType,size:f.size===undefined||!Number.isSafeInteger(size)||size<0?null:size};
}
const rootQuery="trashed = false and mimeType = '"+folder+"' and appProperties has { key='carluzSocialSchema' and value='1' } and appProperties has { key='carluzSocialKind' and value='circle' }";
const folderPath=id=>{assert(validId(id));return '/drive/v3/files/'+id};
export async function checksum(bytes){
  return [...new Uint8Array(await crypto.subtle.digest('SHA-256',bytes))].map(b=>b.toString(16).padStart(2,'0')).join('');
}
export function decodeUpload(encoded){
  assert(typeof encoded==='string'&&encoded.length>0&&encoded.length<=4*Math.ceil(MAX_SOCIAL_UPLOAD/3)&&/^[A-Za-z0-9+/]*={0,2}$/.test(encoded),'Arquivo inválido ou maior que 32 MB.');
  let decoded;try{decoded=atob(encoded)}catch{fail('Arquivo inválido.')}
  assert(decoded.length>0&&decoded.length<=MAX_SOCIAL_UPLOAD,'Arquivo inválido ou maior que 32 MB.');
  return Uint8Array.from(decoded,c=>c.charCodeAt(0));
}
export function socialStorage(api){
  async function pages(path,query,key){
    const out=[],seen=new Set();let pageToken;
    do{
      const data=await api(path,{query:{...query,pageToken}});
      assert(data&&(!data[key]||Array.isArray(data[key])));
      out.push(...(data[key]||[]));pageToken=data.nextPageToken||undefined;
      assert(out.length<=5000&&(!pageToken||!seen.has(pageToken))&&seen.size<100);
      if(pageToken)seen.add(pageToken);
    }while(pageToken);
    return out;
  }
  const permissions=id=>pages(folderPath(id)+'/permissions',{pageSize:100,fields:'nextPageToken,permissions(id,type,role,deleted)'},'permissions');
  const metadata=id=>api(folderPath(id),{query:{fields}});
  async function openCircle(id){
    const f=await metadata(id);assert(f.id===id);
    const row=parseCircle(f,await permissions(id));assert(row);return row;
  }
  const expectedCircle=async circle=>{assert(circle&&validCircle(circle.circleId));const live=await openCircle(circle.fileId);assert(live.circleId===circle.circleId);return live;};
  async function listCircles(){
    const rows=await pages('/drive/v3/files',{spaces:'drive',q:rootQuery,pageSize:100,fields:'nextPageToken,files(id)',orderBy:'name'},'files');
    const verified=[];
    for(const r of rows){if(!validId(r.id))continue;try{verified.push(await openCircle(r.id))}catch(e){if(![403,404].includes(e.code)&&e.message!=='Acesso privado não confirmado.')throw e;}}
    return verified;
  }
  async function reserve(){
    const result=await api('/drive/v3/files/generateIds',{query:{space:'drive',count:1,type:'files'}});
    const id=result?.ids?.[0];assert(validId(id));return id;
  }
  async function createCircle({fileId,circleId,name}){
    assert(validId(fileId)&&validCircle(circleId)&&validName(name));
    try{await api('/drive/v3/files',{method:'POST',query:{fields:'id'},body:{id:fileId,name,mimeType:folder,writersCanShare:false,appProperties:marker(circleId,'circle')}})}
    catch(e){if(e.code!==409)throw e;}
    const result=await openCircle(fileId);
    assert(result.circleId===circleId&&result.name===name&&result.owned);
    return result;
  }
  async function checkedAsset(circle,id){
    const live=await expectedCircle(circle),acl=await permissions(live.fileId);assert(privateAcl(acl));
    const audience=ids(acl),f=await metadata(id);
    assert(f.id===id);
    const item=parseAsset(f,live,await permissions(id),audience);assert(item);
    const latest=await permissions(live.fileId);assert(privateAcl(latest)&&sameIds(ids(latest),audience));
    return {item,remote:f};
  }
  async function listAssets(circle){
    const live=await expectedCircle(circle),acl=await permissions(live.fileId);assert(privateAcl(acl));const audience=ids(acl);
    const q="'"+live.fileId+"' in parents and trashed = false and appProperties has { key='carluzSocialSchema' and value='1' } and appProperties has { key='carluzSocialCircle' and value='"+live.circleId+"' } and appProperties has { key='carluzSocialKind' and value='asset' }";
    const files=await pages('/drive/v3/files',{spaces:'drive',q,pageSize:100,fields:'nextPageToken,files('+fields+')',orderBy:'name'},'files'),result=[];
    for(const f of files){if(!validId(f.id))continue;try{const row=parseAsset(f,live,await permissions(f.id),audience);if(row)result.push(row);}
      catch(e){if(![403,404].includes(e.code))throw e;}}
    await expectedCircle(circle);const latest=await permissions(live.fileId);assert(privateAcl(latest)&&sameIds(ids(latest),audience));
    return result;
  }
  async function uploadAsset({circle,fileId,name,mime,bytes}){
    assert(validId(fileId)&&validName(name)&&validMime(mime)&&bytes instanceof Uint8Array&&bytes.length>0&&bytes.length<=MAX_SOCIAL_UPLOAD);
    const live=await expectedCircle(circle);assert(live.owned&&live.canAdd);
    const hash=await checksum(bytes);
    const metadata={id:fileId,name,mimeType:mime,parents:[live.fileId],appProperties:marker(live.circleId,'asset')};
    const boundary='carluz_'+crypto.randomUUID();
    const body=new Blob(['--'+boundary+'\r\nContent-Type: application/json; charset=utf-8\r\n\r\n',JSON.stringify(metadata),'\r\n--'+boundary+'\r\nContent-Type: '+mime+'\r\n\r\n',bytes,'\r\n--'+boundary+'--\r\n'],{type:'multipart/related; boundary='+boundary});
    try{await api('/upload/drive/v3/files',{method:'POST',query:{uploadType:'multipart',fields:'id'},headers:{'Content-Type':body.type},multipart:true,body})}
    catch(e){if(e.code!==409)throw e;}
    const {item,remote}=await checkedAsset(live,fileId);
    assert(item.name===name&&item.mimeType===mime&&item.size===bytes.length&&remote.sha256Checksum===hash,'O arquivo remoto não corresponde ao envio.');
    return item;
  }
  return {listCircles,openCircle,reserve,createCircle,listAssets,uploadAsset,verifyAsset:async(circle,id)=>(await checkedAsset(circle,id)).item,
    verifyManage:async circle=>{const live=await expectedCircle(circle);assert(live.owned&&live.canShare);return live}};
}
