import test from 'node:test';
import assert from 'node:assert/strict';
import {socialStorage,checksum,marker} from '../google-social.mjs';
import {newPost,activePosts,editPost,deletePost} from '../social-post-wire.mjs';
const owner={id:'owner1',type:'user',role:'owner'};
const circleId='11111111-1111-4111-8111-111111111111';
const data=new Uint8Array([4,8,15,16,23,42]);
const err=code=>Object.assign(new Error('Mock Drive'),{code});
function fixture(){
 const records=new Map();let next=0,loseRevision=false,account='owner',wrongMedia=false,shared=false,writes=0;
 async function api(path,{query={},method,body,rawLimit}={}){
  if(path.endsWith('generateIds'))return {ids:['id_'+ ++next]};
  if(path==='/drive/v3/files'&&method==='POST'){
   if(records.has(body.id))throw err(409);
   records.set(body.id,{meta:{...body,trashed:false,ownedByMe:true,capabilities:{canAddChildren:true}},acl:[owner]});return {id:body.id};
  }
  if(path==='/upload/drive/v3/files'){
   const buf=Buffer.from(await body.arrayBuffer()),boundary=body.type.split('boundary=')[1],b=Buffer.from('--'+boundary);
   const first=buf.indexOf(Buffer.from('\r\n\r\n'))+4, second=buf.indexOf(b,first);
   const meta=JSON.parse(buf.subarray(first,second-2).toString());
   const contentStart=buf.indexOf(Buffer.from('\r\n\r\n'),second)+4,contentEnd=buf.indexOf(b,contentStart)-2;
   const bytes=new Uint8Array(buf.subarray(contentStart,contentEnd));
   if(records.has(meta.id))throw err(409);
   records.set(meta.id,{meta:{...meta,trashed:false,ownedByMe:true,size:String(bytes.length),sha256Checksum:await checksum(bytes)},acl:[owner],bytes});
   writes++;
   if(meta.appProperties.carluzSocialKind==='revision'&&loseRevision){loseRevision=false;throw err('network')}
   return {id:meta.id};
  }
  if(path==='/drive/v3/files'){
   const files=[...records.values()].map(x=>x.meta);
   const filtered=files.filter(f=>{
    if(query.q.includes("value='posts'"))return f.appProperties?.carluzSocialRole==='posts';
    if(query.q.includes("value='revision'"))return f.appProperties?.carluzSocialKind==='revision'&&query.q.includes("'"+f.parents[0]+"' in parents");
    return f.appProperties?.carluzSocialKind==='circle';
   });
   return {files:filtered.map(x=>({id:x.id}))};
  }
  const m=path.match(/^\/drive\/v3\/files\/([^/]+)(\/permissions)?$/);
  if(!m||!records.has(m[1]))throw err(404);
  if(account!=='owner')throw err(403);
  const r=records.get(m[1]);
  if(m[2])return {permissions:shared?[owner,{id:'reader1',type:'user',role:'reader'}]:r.acl};
  if(query.alt==='media'){
   if(!r.bytes||r.bytes.length>rawLimit)throw err(400);
   return wrongMedia?new Uint8Array(r.bytes.length):r.bytes;
  }
  return r.meta;
 }
 return {api,setLose:()=>{loseRevision=true},setShared:v=>{shared=v},setAccount:v=>{account=v},setWrong:v=>{wrongMedia=v},writes:()=>writes,records};
}
test('private role root, actual bytes, revision retry and common wire round trip',async()=>{
 const mock=fixture(),store=socialStorage(mock.api);
 const legacy=await store.createCircle({fileId:await store.reserve(),circleId,name:'Legado'});
 assert.equal(legacy.postRoot,false);assert.deepEqual(await store.postRoots(),[]);
 const root=await store.createPostRoot({fileId:await store.reserve(),circleId});assert(root.postRoot);
 assert.deepEqual((await store.postRoots()).map(r=>r.fileId),[root.fileId]);
 const attachment=await store.uploadAttachment({root,fileId:await store.reserve(),name:'Foto.png',mime:'image/png',bytes:data});
 assert.equal(attachment.sha256,await checksum(data));assert.deepEqual(await store.downloadAttachment(attachment),data);
 const op=newPost({caption:'Memória',album:'Viagens',tags:['praia'],attachments:[attachment]},1000),id=await store.reserve();
 mock.setLose();await assert.rejects(store.uploadRevision({root,fileId:id,op}),e=>e.code==='network');
 await store.uploadRevision({root,fileId:id,op});assert.equal(mock.writes(),2);
 const journal=await store.loadRevisions([root]);assert.deepEqual(activePosts(journal),[op]);
 const edited=editPost(op,{...op.post,caption:'Editado'},2000);
 await store.uploadRevision({root,fileId:await store.reserve(),op:edited});
 assert.equal(activePosts(await store.loadRevisions([root]))[0].post.caption,'Editado');
 const deleted=deletePost(edited,3000);await store.uploadRevision({root,fileId:await store.reserve(),op:deleted});
 assert.deepEqual(activePosts(await store.loadRevisions([root])),[]);
 assert(mock.records.has(attachment.fileId)); // tombstone never removes originals
 mock.setWrong(true);await assert.rejects(store.downloadAttachment(attachment));mock.setWrong(false);
 mock.setShared(true);await assert.rejects(store.postRoots());await assert.rejects(store.downloadAttachment(attachment));mock.setShared(false);
 mock.setAccount('stranger');await assert.rejects(store.postRoots());await assert.rejects(store.downloadAttachment(attachment));
});
