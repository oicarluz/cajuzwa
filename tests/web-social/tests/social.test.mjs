import test from 'node:test';
import assert from 'node:assert/strict';
import {socialStorage,validId,validCircle,validName,validMime,marker,privateAcl,parseCircle,parseAsset,checksum,decodeUpload} from '../google-social.mjs';

const circleId='11111111-1111-4111-8111-111111111111';
const owner={id:'owner1',type:'user',role:'owner'},guest={id:'guest1',type:'user',role:'reader'},stranger={id:'stranger1',type:'user',role:'reader'};
const root={id:'root1',name:'Social',mimeType:'application/vnd.google-apps.folder',trashed:false,ownedByMe:true,
  appProperties:marker(circleId,'circle'),capabilities:{canAddChildren:true}};
const asset={id:'asset1',name:'Foto.jpg',mimeType:'image/jpeg',trashed:false,ownedByMe:true,parents:['root1'],size:'3',
  appProperties:marker(circleId,'asset')};
const row=parseCircle(root,[owner]);
const err=code=>Object.assign(new Error('Drive mock'),{code});
const bytes=new TextEncoder().encode('abc');
test('namespace and ACL: no public, group, missing owner or mismatched folder',()=>{
  assert(validId('root1'));assert(!validId("x' or 1"));assert(validCircle(circleId));assert(!validCircle('root'));
  assert(validName('Fotos e amigos'));assert(!validName('../root'));assert(!validName('a\\b'));
  assert(validMime('application/pdf'));assert(validMime('video/mp4'));assert(!validMime('application/vnd.google-apps.shortcut'));assert(!validMime('image/jpeg\nfoo'));
  assert(privateAcl([owner]));assert(!privateAcl([owner,guest]));assert(!privateAcl([]));assert(!privateAcl([guest]));assert(!privateAcl([owner,{...guest,role:'writer'}]));
  for(const type of ['group','domain','anyone'])assert(!privateAcl([owner,{type,id:'x',role:'reader'}]));
  assert(!parseCircle({...root,trashed:true},[owner]));
  assert(!parseCircle({...root,appProperties:{carluzSocialKind:'circle'}},[owner]));
  assert(parseCircle(root,[owner]).owned);
  assert.equal(parseCircle({...root,ownedByMe:false,capabilities:{}},[owner]),null);
});
test('asset must be inside marked circle and have no outside ACL',()=>{
  const audience=new Set(['owner1']);
  assert.equal(parseAsset(asset,row,[owner],audience).fileId,'asset1');
  assert.equal(parseAsset(asset,row,[owner,guest],audience),null);
  assert.equal(parseAsset({...asset,ownedByMe:false},row,[owner],audience),null);
  assert.equal(parseAsset({...asset,parents:['other']},row,[owner],audience),null);
  assert.equal(parseAsset({...asset,mimeType:'application/vnd.google-apps.shortcut'},row,[owner],audience),null);
  assert.equal(parseAsset(asset,row,[owner,stranger],audience),null);
  assert.equal(parseAsset(asset,row,[owner,{type:'anyone',id:'x',role:'reader'}],audience),null);
});
test('reservation, checksum, lost response and 409 verify same object rather than duplicate',async()=>{
  const contentHash=await checksum(bytes);
  assert.equal(contentHash,'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad');
  assert.deepEqual(decodeUpload('YWJj'),bytes);assert.throws(()=>decodeUpload(''));assert.throws(()=>decodeUpload('%%%'));
  let rooted=false,uploaded=false,writes=0,wrongHash=false;
  const api=async(path,options={})=>{
    const {query={},method,body}=options;
    if(path.endsWith('generateIds'))return {ids:[rooted?'asset1':'root1']};
    if(path.endsWith('/permissions'))return {permissions:[owner]};
    if(path==='/drive/v3/files'&&method==='POST'){
      assert.equal(body.id,'root1');assert.equal(body.mimeType,root.mimeType);assert.equal(body.appProperties.carluzSocialCircle,circleId);
      if(rooted)throw err(409);rooted=true;throw err('network');
    }
    if(path==='/upload/drive/v3/files'){
      if(uploaded)throw err(409);uploaded=true;writes++;
      assert.match(body.type,/multipart\/related/);const payload=await body.text();assert.match(payload,/"id":"asset1"/);assert.match(payload,/abc/);
      throw err('network');
    }
    if(path==='/drive/v3/files/root1'){if(!rooted)throw err(404);return root;}
    if(path==='/drive/v3/files/asset1'){if(!uploaded)throw err(404);return {...asset,sha256Checksum:wrongHash?'x':contentHash};}
    if(path==='/drive/v3/files'&&query.spaces==='drive')return {files:query.q.includes('in parents')?(uploaded?[asset]:[]):(rooted?[{id:'root1'}]:[])};
    throw Error(path);
  };
  const store=socialStorage(api),fileId=await store.reserve(),draft={fileId,circleId,name:'Social'};
  await assert.rejects(store.createCircle(draft),e=>e.code==='network');
  const created=await store.createCircle(draft);
  assert.equal(created.fileId,'root1');assert.deepEqual(await store.listCircles(),[row]);
  const upload={circle:created,fileId:await store.reserve(),name:'Foto.jpg',mime:'image/jpeg',bytes};
  await assert.rejects(store.uploadAsset(upload),e=>e.code==='network');
  assert.equal((await store.uploadAsset(upload)).fileId,'asset1');
  assert.equal(writes,1);wrongHash=true;await assert.rejects(store.uploadAsset(upload),/não corresponde/);
});
test('two fictional identities: no shared or unauthorized data; revocation fails closed',async()=>{
  let caller='owner',revoked=false,publicFile=false,external=false,sharedRoot=false;
  const api=async(path,{query={}}={})=>{
    if(path==='/drive/v3/files')return {files:query.q.includes('in parents')?[asset]:[{id:'root1'}]};
    if(caller==='stranger'||revoked)throw err(403);
    if(path.endsWith('root1/permissions'))return {permissions:sharedRoot?[owner,guest]:[owner]};
    if(path.endsWith('asset1/permissions'))return {permissions:publicFile?[owner,{type:'anyone',role:'reader',id:'pub'}]:external?[owner,stranger]:[owner]};
    if(path.endsWith('root1'))return {...root,ownedByMe:caller==='owner',capabilities:caller==='owner'?root.capabilities:{}};
    if(path.endsWith('asset1'))return {...asset,ownedByMe:caller==='owner'};
    throw Error(path);
  };
  const store=socialStorage(api);
  const [personal]=await store.listCircles();assert.equal(personal.owned,true);
  assert.equal((await store.listAssets(personal)).length,1);
  publicFile=true;assert.deepEqual(await store.listAssets(personal),[]);publicFile=false;
  external=true;assert.deepEqual(await store.listAssets(personal),[]);external=false;
  sharedRoot=true;assert.deepEqual(await store.listCircles(),[]);await assert.rejects(store.listAssets(personal));sharedRoot=false;
  caller='guest';assert.deepEqual(await store.listCircles(),[]);caller='owner';
  revoked=true;assert.deepEqual(await store.listCircles(),[]);await assert.rejects(store.listAssets(personal),e=>e.code===403);
  revoked=false;caller='stranger';assert.deepEqual(await store.listCircles(),[]);
});
test('pagination cannot accept repeated tokens or unverified permissions',async()=>{
  const store=socialStorage(async(path)=>path.endsWith('/permissions')?{permissions:[owner],nextPageToken:'loop'}:
    path.endsWith('root1')?root:{files:[{id:'root1'}]});
  assert.deepEqual(await store.listCircles(),[]);
  await assert.rejects(store.openCircle('root1'),/Acesso privado/);
});
