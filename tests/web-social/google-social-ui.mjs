import {social} from './google-panel-client.mjs';
import {validName,validMime,MAX_SOCIAL_UPLOAD,decodeUpload} from './google-social.mjs';
import {heads,activePosts,newPost,editPost,deletePost,profileRevision,revision} from './social-post-wire.mjs';
import {el,confirmAction} from './google-ui.mjs';

const svg={
 back:'<path d="m15 6-6 6 6 6"/>',add:'<path d="M12 5v14M5 12h14"/>',more:'<path d="M4 12h.1m7.9 0h.1m7.9 0h.1" stroke-width="3"/>',
 profile:'<circle cx="12" cy="8" r="3"/><path d="M5 21v-2a7 7 0 0 1 14 0v2"/>',lock:'<rect x="5" y="10" width="14" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3"/>',
 photo:'<rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="16" cy="9" r="1.5"/><path d="M3 17l6-6 4 4 3-3 5 5"/>',
 video:'<rect x="3" y="4" width="18" height="16" rx="3"/><path d="m10 8 6 4-6 4z"/>',
 document:'<path d="M6 3h8l4 4v14H6zM14 3v5h5M9 12h6m-6 4h6"/>',
 refresh:'<path d="M20 11a8 8 0 1 0-2 6M20 5v6h-6"/>',
 channels:'<path d="M4 4h16v13H9l-5 3zM8 8h8m-8 4h6"/>',
 edit:'<path d="m5 16 12-12 3 3L8 19H5z"/>',
 close:'<path d="m6 6 12 12M18 6 6 18"/>'
};
function icon(label,action,key){
 const b=el('button',undefined,{type:'button','aria-label':label,title:label,class:'social-icon'});
 b.innerHTML='<svg aria-hidden="true" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">'+svg[key]+'</svg>';
 b.addEventListener('click',action);return b;
}
function action(label,fn,className=''){const b=el('button',label,{type:'button',class:className});b.addEventListener('click',fn);return b;}
const keyOf=a=>a.rootId+':'+a.fileId+':'+a.sha256;
const formatDate=t=>new Date(t).toLocaleString('pt-BR',{dateStyle:'short',timeStyle:'short'});
function toBase64(bytes){
 let raw='';const a=new Uint8Array(bytes);
 for(let i=0;i<a.length;i+=32768)raw+=String.fromCharCode(...a.subarray(i,i+32768));return btoa(raw);
}
function makeDraft(prior=null){return {prior,caption:prior?.post?.caption||'',album:prior?.post?.album||'',tags:prior?.post?.tags?.join(', ')||'',existing:[...(prior?.post?.attachments||[])],picks:[]};}
function newProfileDraft(prior){return {prior,name:prior?.profile?.name||'Meu perfil',bio:prior?.profile?.bio||'',avatar:prior?.profile?.avatar,pick:null};}
const frozen=d=>Boolean(d?.revision||d?.pick?.reservedId||d?.picks?.some(p=>p.reservedId));
const same=(a,b)=>JSON.stringify(a)===JSON.stringify(b);

export function socialView({root,account,openChannels=()=>{}}){
 let stopped=false,busy=false,refreshing=false,connected=false,error='',page='feed',previous='feed',detailReturn='feed',detailId=null;
 let posts=[],ops=[],roots=[],profile=null,conflicts=[],draft=null,profileDraft=null,rootReservation=null,pendingDelete=null,pendingConflict=null;
 let renderedMedia=[],mediaObserver,videoObserver,activeVideo=null,loading=0,queue=[],syncTimer,period,viewEpoch=0;
 const cache=new Map(),draftUrls=new Set();
 const shell=el('section',undefined,{class:'social-v2'});root.append(shell);
 const rpc=(op,args)=>social(account,op,args);
 const revoke=url=>{if(url)URL.revokeObjectURL(url)};
 function wipeMedia(){viewEpoch++;mediaObserver?.disconnect();videoObserver?.disconnect();queue=[];renderedMedia.forEach(x=>{x.pause?.();x.removeAttribute?.('src');});renderedMedia=[];activeVideo=null;for(const v of cache.values())revoke(v.url);cache.clear();}
 function clearRows(){posts=[];ops=[];roots=[];profile=null;conflicts=[];wipeMedia();}
 function clearDraft(d){for(const p of [...(d?.picks||[]),...(d?.pick?[d.pick]:[])])if(p.preview){revoke(p.preview);draftUrls.delete(p.preview)}}
 function apply(snapshot){
  roots=snapshot.roots;ops=snapshot.ops.map(revision);const h=heads(ops);
  posts=activePosts(ops);profile=h.find(g=>g.length===1&&g[0].kind==='profile')?.[0]||null;conflicts=h.filter(g=>g.length>1);
 }
 async function latest(){const data=await rpc('post-refresh');apply(data);return data.ops;}
 function groupFor(records,kind,id){return heads(records).find(h=>h[0].kind===kind&&h[0].entityId===id)||[];}
 function basis(records,prior){if(prior&&groupFor(records,prior.kind,prior.entityId).map(x=>x.id).join()!==prior.id)throw Error('A publicação mudou no outro dispositivo. Atualize antes de editar.')}
 async function ensureRoot(prior){
  if(prior){const live=roots.find(r=>r.fileId===prior.fileId&&r.circleId===prior.circleId&&r.postRoot&&r.canAdd);if(!live)throw Error('Armazenamento privado indisponível.');return live}
  const root=roots.find(r=>r.postRoot&&r.canAdd);if(root)return root;
  rootReservation??={fileId:await rpc('post-reserve'),circleId:crypto.randomUUID()};
  const made=await rpc('post-root',rootReservation);rootReservation=null;roots=[...roots,made];return made;
 }
 async function uploadPick(root,pick){
  if(pick.uploaded){await rpc('post-verify-media',{attachment:pick.uploaded});return pick.uploaded;}
  pick.reservedId??=await rpc('post-reserve');
  const result=await rpc('post-upload',{root,fileId:pick.reservedId,name:pick.file.name,mime:pick.mime,encoded:toBase64(await pick.file.arrayBuffer())});
  pick.uploaded=result;return result;
 }
 async function confirmRevision(root,id,op){
  await rpc('post-publish',{root,fileId:id,op});
  const rows=(await rpc('post-refresh')).ops;
  if(!rows.some(x=>same(revision(x),op)))throw Error('A publicação ainda não foi confirmada.');
  await latest();
 }
 function success(){shell.dataset.confirmed='';clearTimeout(syncTimer);syncTimer=setTimeout(()=>delete shell.dataset.confirmed,2600);}
 function handle(e){error=e.message||'Não foi possível confirmar a sincronização.';clearRows();
  if(['auth','account',401].includes(e.code))connected=false;
 }
 async function perform(fn){
  if(stopped||busy||refreshing)return;
  busy=true;error='';render();
  try{await fn();}catch(e){if(!stopped)handle(e)}
  finally{busy=false;if(!stopped)render()}
 }
 async function refresh(quiet=false){
  if(stopped||busy||refreshing)return;
  refreshing=true;let needsRender=!quiet;if(!quiet)render();
  try{
   const old=JSON.stringify(ops);
   const snapshot=await rpc('post-refresh');
   if(stopped)return;apply(snapshot);connected=true;error='';
   const allowed=new Set([...posts.flatMap(p=>p.post.attachments),...(profile?.profile?.avatar?[profile.profile.avatar]:[])].map(keyOf));
   let invalid=false;
   for(const [key,val] of cache){if(!allowed.has(key)){revoke(val.url);cache.delete(key);invalid=true;continue;}
    try{await rpc('post-verify-media',{attachment:val.attachment})}catch{revoke(val.url);cache.delete(key);invalid=true;}
   }
   needsRender=needsRender||old!==JSON.stringify(ops)||invalid;
  }catch(e){if(!stopped){handle(e);needsRender=true}}
  finally{refreshing=false;if(needsRender&&!stopped)render()}
 }
 function show(next){page=next;render();}
 function compose(prior=null){
  if(draft&&!frozen(draft)&&draft.prior?.entityId!==prior?.entityId){clearDraft(draft);draft=null}
  draft??=makeDraft(prior);previous=page;show('compose');
 }
 function detail(post){detailId=post.entityId;detailReturn=page;show('detail')}
 function editProfile(){profileDraft??=newProfileDraft(profile);show('edit-profile')}
 async function publish(){
  const d=draft;if(!d)return;
  const tags=[...new Set(d.tags.split(',').map(x=>x.trim()).filter(Boolean))];
  if(d.caption.length>10000||d.album.length>120||tags.length>12||tags.some(x=>x.length>64)||(!d.caption.trim()&&!d.existing.length&&!d.picks.length))
   throw Error('Revise a legenda, os marcadores e os anexos.');
  const records=await latest(),already=d.revision&&records.find(x=>x.id===d.revision.id);
  if(already){if(!same(revision(already),d.revision))throw Error('Conflito de publicação.');}
  else{
   basis(records,d.prior);d.root=await ensureRoot(d.root);
   const attachments=[...d.existing];for(const pick of d.picks)attachments.push(await uploadPick(d.root,pick));
   const data={caption:d.caption,album:d.album.trim(),tags,attachments};
   d.revision??=d.prior?editPost(d.prior,data):newPost(data);
   d.reservation??=await rpc('post-reserve');await confirmRevision(d.root,d.reservation,d.revision);
  }
  clearDraft(d);draft=null;page=previous;success();
 }
 async function saveProfile(){
  const d=profileDraft;if(!d)return;
  if(!d.name.trim()||d.name.length>100||d.bio.length>300)throw Error('Revise o perfil.');
  const records=await latest(),already=d.revision&&records.find(x=>x.id===d.revision.id);
  if(already){if(!same(revision(already),d.revision))throw Error('Conflito de perfil.');}
  else{
   if(d.prior)basis(records,d.prior);else if(groupFor(records,'profile','profile').length)throw Error('O perfil mudou.');
   d.root=await ensureRoot(d.root);
   const avatar=d.pick?await uploadPick(d.root,d.pick):d.avatar;
   d.revision??=profileRevision(d.prior,{name:d.name.trim(),bio:d.bio,...(avatar?{avatar}:{})});
   d.reservation??=await rpc('post-reserve');await confirmRevision(d.root,d.reservation,d.revision);
  }
  clearDraft(d);profileDraft=null;page='profile';success();
 }
 async function removePost(post){
  if(!await confirmAction('Excluir esta publicação? Os arquivos originais permanecerão privados no Drive.'))return;
  await perform(async()=>{
   const records=await latest();let pending=pendingDelete?.op?.entityId===post.entityId?pendingDelete:null;
   if(pending&&records.some(x=>same(revision(x),pending.op))){pendingDelete=null;page=detailReturn;success();return;}
   basis(records,post);
   if(!pending){const root=await ensureRoot();pending={root,id:await rpc('post-reserve'),op:deletePost(post)};pendingDelete=pending;}
   await confirmRevision(pending.root,pending.id,pending.op);pendingDelete=null;page='feed';success();
  })
 }
 async function resolve(group,choice){
  await perform(async()=>{
   const records=await latest();
   let pending=pendingConflict?.op?.entityId===choice.entityId?pendingConflict:null;
   if(pending&&records.some(x=>same(revision(x),pending.op))){pendingConflict=null;return}
   const live=groupFor(records,choice.kind,choice.entityId);
   if(live.length<2||!group.every(x=>live.some(y=>y.id===x.id))||live.length!==group.length)throw Error('As versões mudaram; atualize.');
   if(!pending){
    const op=revision({...choice,id:crypto.randomUUID(),parents:live.map(x=>x.id).sort(),modifiedAt:Math.max(Date.now(),...live.map(x=>x.modifiedAt))});
    pending={root:await ensureRoot(),id:await rpc('post-reserve'),op};pendingConflict=pending;
   }
   await confirmRevision(pending.root,pending.id,pending.op);pendingConflict=null;success();
  });
 }
 function picks(fileList,profileOnly=false){
  const d=profileOnly?profileDraft:draft;if(stopped||!d||frozen(d)||busy)return;
  const count=profileOnly?1:Math.max(0,10-d.existing.length-d.picks.length);
  const files=Array.from(fileList).slice(0,count);
  for(const file of files){
   const mime=file.type||'application/octet-stream';
   if(!validName(file.name)||!validMime(mime)||file.size<1||file.size>MAX_SOCIAL_UPLOAD||profileOnly&&!mime.startsWith('image/')){error='Selecione arquivos válidos de até 32 MB.';continue}
   const preview=URL.createObjectURL(file);draftUrls.add(preview);
   const pick={file,mime,preview};
   if(profileOnly){if(d.pick){revoke(d.pick.preview);draftUrls.delete(d.pick.preview)}d.pick=pick}else d.picks.push(pick);
  }
  render();
 }
 function filePicker(types,profileOnly=false){
  const input=el('input',undefined,{type:'file',accept:types,hidden:''});
  if(!profileOnly)input.multiple=true;
  input.addEventListener('change',()=>{picks(input.files,profileOnly);input.remove()},{once:true});
  shell.append(input);input.click();
 }
 function mediaElement(attachment,{grid=false,detail=false,avatar=false}={}){
  const div=el('div',undefined,{class:avatar?'social-avatar-media':grid?'social-grid-media':'social-media',tabindex:'0'});
  if(!attachment.mime.startsWith('image/')&&!attachment.mime.startsWith('video/')){
   div.classList.add('social-document');div.append(el('span',attachment.name),icon('Abrir documento',()=>loadMedia(div,attachment,false,true),'document'));
   return div;
  }
  div.classList.add('social-media-loading');
  div.append(el('span',attachment.mime.startsWith('video/')?'▶':'▧',{'aria-hidden':'true'}));
  div._social={attachment,grid,detail,avatar};div.dataset.mediaKey=keyOf(attachment);
  mediaObserver?.observe(div);return div;
 }
 function pump(){
  while(loading<2&&queue.length){const job=queue.shift();loading++;job().finally(()=>{loading--;pump()});}
 }
 function loadMedia(div,a,grid=false,doc=false,detail=false,avatar=false){
  if(stopped||div.dataset.started==='yes')return;div.dataset.started='yes';
  const epoch=viewEpoch,cacheKey=keyOf(a);
  queue.push(async()=>{
   try{
    let current=cache.get(cacheKey);
    if(!current){
      const encoded=await rpc('post-media',{attachment:a});
      if(stopped||epoch!==viewEpoch)return;
      const bytes=decodeUpload(encoded);if(bytes.length!==a.size)throw Error('Mídia incompleta.');
      const url=URL.createObjectURL(new Blob([bytes],{type:a.mime}));
      current={url,attachment:a,touched:Date.now()};cache.set(cacheKey,current);
    }
    if(stopped||epoch!==viewEpoch||!div.isConnected)return;
    current.touched=Date.now();
    if(doc){
      const aTag=el('a','Baixar '+a.name,{href:current.url,download:a.name});div.replaceChildren(aTag);aTag.click();return;
    }
    div.replaceChildren();div.classList.remove('social-media-loading');
    if(a.mime.startsWith('video/')){
      const video=el('video',undefined,{src:current.url,playsinline:''});
      video.muted=true;video.loop=!detail;video.preload='metadata';video.controls=detail;
      if(grid||avatar){video.preload='metadata';video.addEventListener('loadedmetadata',()=>{try{video.currentTime=.1}catch{}},{once:true});}
      else {videoObserver?.observe(video);renderedMedia.push(video);if(detail)video.play().catch(()=>{})}
      div.append(video);if(grid)div.append(el('span','▶',{class:'social-video-indicator'}));
    }else{const img=el('img',undefined,{src:current.url,alt:a.name,loading:'lazy'});div.append(img)}
    trimCache(cacheKey);
   }catch{if(!stopped&&epoch===viewEpoch&&div.isConnected){div.replaceChildren(el('span','Mídia indisponível'));div.dataset.started='';}}
  });pump();
 }
 function trimCache(keep){
  let total=[...cache.values()].reduce((n,v)=>n+v.attachment.size,0);
  if(total<=128*1024*1024)return;
  for(const [key,value] of [...cache.entries()].sort((a,b)=>a[1].touched-b[1].touched)){
   if(total<=128*1024*1024)break;
   if(key===keep)continue;
   const related=[...shell.querySelectorAll('[data-media-key]')].filter(n=>n.dataset.mediaKey===key);
   if(related.some(n=>n.dataset.visible==='yes'))continue;
   for(const node of related){node.querySelectorAll('video').forEach(v=>v.pause());node.replaceChildren(el('span','▧'));node.dataset.started='';node.classList.add('social-media-loading');}
   revoke(value.url);cache.delete(key);total-=value.attachment.size;
  }
 }
 function avatar(data,size=''){
  const node=el('span',undefined,{class:'social-avatar '+size});
  if(data?.avatar)node.append(mediaElement(data.avatar,{avatar:true,grid:true}));
  else node.textContent=(data?.name||'Meu perfil').trim().slice(0,1).toUpperCase();return node;
 }
 function postCard(post,detailMode=false){
  const d=post.post,card=el('article',undefined,{class:'social-post','data-post-id':post.entityId});
  const header=el('div',undefined,{class:'social-post-head'});
  const who=el('button',undefined,{type:'button',class:'social-avatar-button','aria-label':'Meu perfil'});who.append(avatar(profile?.profile));who.addEventListener('click',()=>show('profile'));
  const name=el('div',undefined,{class:'social-post-who'}),line=el('div');line.append(el('strong',profile?.profile?.name||'Meu perfil'),el('span','Só você',{class:'social-lock-tag'}));
  name.append(line,el('small',formatDate(post.createdAt)));
  const more=el('div',undefined,{class:'social-more-wrap'});
  const menu=el('div',undefined,{class:'social-post-menu',hidden:''});
  menu.append(action('Editar',()=>compose(post)),action('Excluir',()=>removePost(post),'danger'));
  more.append(icon('Mais opções',()=>{menu.hidden=!menu.hidden},'more'),menu);
  header.append(who,name,more);card.append(header);
  if(d.attachments.length){
   let index=0;const stage=el('div',undefined,{class:'social-carousel'});
   function slide(){
    stage.querySelectorAll('video').forEach(v=>{v.pause();videoObserver?.unobserve(v)});stage.replaceChildren();
    const media=mediaElement(d.attachments[index],{detail:detailMode});
    if(!detailMode){media.classList.add('social-open-media');if(d.attachments[index].mime.startsWith('image/')||d.attachments[index].mime.startsWith('video/'))media.addEventListener('click',()=>detail(post));}
    stage.append(media);
    if(d.attachments.length>1){
     const count=el('span',(index+1)+'/'+d.attachments.length,{class:'social-slide-count'});
     const prev=action('‹',()=>{index--;slide()},'social-slide-prev'),next=action('›',()=>{index++;slide()},'social-slide-next');
     prev.setAttribute('aria-label','Anterior');next.setAttribute('aria-label','Próximo');prev.hidden=index===0;next.hidden=index===d.attachments.length-1;
     stage.append(count,prev,next);
    }
   }slide();card.append(stage);
  }
  if(d.caption){const caption=el('p',d.caption,{class:'social-caption'});if(!detailMode)caption.addEventListener('click',()=>detail(post));card.append(caption)}
  if(d.album||d.tags.length)card.append(el('p',[d.album,...d.tags].filter(Boolean).join(' · '),{class:'social-meta'}));
  return card;
 }
 function openConflicts(){
  const dialog=el('dialog',undefined,{'aria-label':'Revisões conflitantes'});dialog.append(el('h3','Escolha a versão que deseja manter'));
  for(const group of conflicts){const block=el('div',undefined,{class:'social-conflict'});
   for(const choice of group)block.append(action(choice.deleted?'Excluir publicação':choice.post?.caption||choice.profile?.name||'Publicação sem legenda',()=>{dialog.close();resolve(group,choice)}));
   dialog.append(block)}
  dialog.append(action('Cancelar',()=>dialog.close()));document.body.append(dialog);dialog.addEventListener('close',()=>dialog.remove(),{once:true});dialog.showModal();
 }
 function header(title,back,items){
  const h=el('div',undefined,{class:'social-v2-header'});if(back)h.append(icon('Voltar',back,'back'));
  h.append(el('h2',title));const tools=el('div',undefined,{class:'social-head-tools'});for(const b of items)tools.append(b);h.append(tools);return h;
 }
 function renderFeed(){
  const p=el('button',undefined,{type:'button',class:'social-avatar-button','aria-label':'Meu perfil'});p.append(avatar(profile?.profile));p.addEventListener('click',()=>show('profile'));
  shell.append(header('Feed',null,[p,icon('Nova publicação',()=>compose(),'add'),icon('Abrir canais do WhatsApp',openChannels,'channels'),icon('Atualizar',()=>refresh(),'refresh')]));
  const feed=el('div',undefined,{class:'social-timeline'});
  if(conflicts.length)feed.append(action(conflicts.length+' conflitos',openConflicts,'social-warning'));
  if(!posts.length&&!refreshing)feed.append(el('div','Crie sua primeira publicação.',{class:'social-empty'}),action('Nova publicação',()=>compose(),'social-primary'));
  for(const post of posts)feed.append(postCard(post));
  shell.append(feed);
 }
 function renderProfile(){
  shell.append(header('Meu perfil',()=>show('feed'),[icon('Nova publicação',()=>compose(),'add'),icon('Atualizar',()=>refresh(),'refresh')]));
  const info=el('div',undefined,{class:'social-profile-info'}),picture=el('div',undefined,{class:'social-profile-avatar'});
  picture.append(avatar(profile?.profile,'large'),icon('Editar perfil',editProfile,'edit'));
  info.append(picture,el('h3',profile?.profile?.name||'Meu perfil'),el('p',profile?.profile?.bio||''),
    el('div','Privado · Só você · '+posts.length+' publicações',{class:'social-profile-count'}));
  shell.append(info);
  if(conflicts.length)shell.append(action(conflicts.length+' conflitos',openConflicts,'social-warning'));
  const grid=el('div',undefined,{class:'social-profile-grid','aria-label':'Grade de publicações'});
  for(const post of posts){
   const tile=el('button',undefined,{class:'social-profile-tile',type:'button','aria-label':'Abrir publicação '+(post.post.caption||post.entityId)});
   const a=post.post.attachments[0];if(a)tile.append(mediaElement(a,{grid:true}));else tile.append(el('p',post.post.caption,{class:'social-grid-text'}));
   tile.addEventListener('click',()=>detail(post));grid.append(tile);
  }
  shell.append(grid);
  if(!posts.length)shell.append(action('Nova publicação',()=>compose(),'social-primary'));
 }
 function addField(parent,label,value,change,max,textarea=false,disabled=false){
  const holder=el('label',label),control=el(textarea?'textarea':'input',undefined,{maxlength:String(max)});
  control.value=value;control.disabled=disabled;control.addEventListener('input',()=>change(control.value));holder.append(control);parent.append(holder);return control;
 }
 function renderComposer(){
  if(!draft){page='feed';renderFeed();return}
  const d=draft,locked=frozen(d);
  const publishButton=action(locked?'Tentar novamente':'Publicar',()=>perform(publish),'social-primary');
  const valid=()=>{publishButton.disabled=busy||refreshing||!(d.caption.trim()||d.existing.length||d.picks.length)};
  valid();shell.append(header(d.prior?'Editar publicação':'Nova publicação',()=>show(previous),[publishButton]));
  const editor=el('div',undefined,{class:'social-editor'});
  if(d.existing.length||d.picks.length){const previews=el('div',undefined,{class:'social-editor-previews'});
   const remove=(item,local)=>{if(locked||busy)return;if(local){d.picks=d.picks.filter(x=>x!==item);revoke(item.preview);draftUrls.delete(item.preview)}else d.existing=d.existing.filter(x=>x!==item);render()};
   for(const a of d.existing){const cell=el('div',undefined,{class:'social-editor-preview'});cell.append(mediaElement(a,{grid:true}),icon('Remover',()=>remove(a,false),'close'));previews.append(cell);}
   for(const pick of d.picks){const cell=el('div',undefined,{class:'social-editor-preview'});
    if(pick.mime.startsWith('image/'))cell.append(el('img',undefined,{src:pick.preview,alt:pick.file.name}));
    else if(pick.mime.startsWith('video/'))cell.append(el('video',undefined,{src:pick.preview,preload:'metadata',muted:'',playsinline:''}));
    else cell.append(el('p',pick.file.name));cell.append(icon('Remover',()=>remove(pick,true),'close'));previews.append(cell)}
   editor.append(previews)
  }
  addField(editor,'Legenda',d.caption,v=>{d.caption=v;valid()},10000,true,locked).placeholder='Escreva uma legenda…';
  const attachments=el('div',undefined,{class:'social-attach-tools'});
  for(const [label,mime,key] of [['Fotos','image/*','photo'],['Vídeo','video/*','video'],['Documento','*/*','document']]){
   const b=icon(label,()=>filePicker(mime),'photo');b.innerHTML='<svg aria-hidden="true" width="25" height="25" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7">'+svg[key]+'</svg>';b.append(el('span',label));b.disabled=locked||busy||d.existing.length+d.picks.length>=10;attachments.append(b)
  }
  editor.append(attachments);
  addField(editor,'Álbum (opcional)',d.album,v=>d.album=v,120,false,locked);
  addField(editor,'Marcadores',d.tags,v=>d.tags=v,768,false,locked).placeholder='viagem, praia';
  editor.append(el('div','🔒 Só você · Publicação privada',{class:'social-privacy'}));
  editor.append(action('Descartar rascunho',async()=>{if(await confirmAction('Descartar esta tentativa? Arquivos já enviados permanecem privados no Drive.')){clearDraft(d);draft=null;show(previous)}},'social-discard'));
  shell.append(editor);
 }
 function renderProfileEditor(){
  const d=profileDraft;if(!d){page='profile';renderProfile();return}
  const save=action(frozen(d)?'Tentar novamente':'Salvar',()=>perform(saveProfile),'social-primary');
  shell.append(header('Editar perfil',()=>show('profile'),[save]));
  const editor=el('div',undefined,{class:'social-editor'}),photo=el('button',undefined,{type:'button','aria-label':'Alterar foto',class:'social-profile-avatar'});
  photo.append(d.pick?el('img',undefined,{src:d.pick.preview,alt:'Foto escolhida'}):avatar({name:d.name,avatar:d.avatar},'large'));
  photo.addEventListener('click',()=>filePicker('image/*',true));photo.disabled=frozen(d);editor.append(photo);
  if(d.pick||d.avatar)editor.append(action('Remover foto',()=>{if(frozen(d))return;if(d.pick){revoke(d.pick.preview);draftUrls.delete(d.pick.preview)}d.pick=null;d.avatar=undefined;render()}));
  addField(editor,'Nome',d.name,v=>{d.name=v;save.disabled=!v.trim()},100,false,frozen(d));
  addField(editor,'Bio',d.bio,v=>d.bio=v,300,true,frozen(d));
  shell.append(editor);
 }
 function render(){
  if(stopped)return;viewEpoch++;mediaObserver?.disconnect();videoObserver?.disconnect();queue=[];
  for(const video of renderedMedia)video.pause();renderedMedia=[];activeVideo=null;
  shell.replaceChildren();shell.setAttribute('aria-busy',String(busy||refreshing));
  const visibleVideos=new Map();
  videoObserver=new IntersectionObserver(entries=>{
   for(const e of entries)visibleVideos.set(e.target,e.isIntersecting?e.intersectionRatio:0);
   const candidate=[...visibleVideos].filter(([v,n])=>n>=.5&&v.isConnected).sort((a,b)=>b[1]-a[1])[0]?.[0];
   if(candidate!==activeVideo){activeVideo?.pause();activeVideo=candidate;if(activeVideo&&!document.hidden&&page==='feed')activeVideo.play().catch(()=>{});}
  },{threshold:[0,.25,.5,.75,1]});
  mediaObserver=new IntersectionObserver(entries=>{
   for(const entry of entries){const node=entry.target,a=node._social;if(!a)continue;node.dataset.visible=entry.isIntersecting?'yes':'no';if(entry.isIntersecting)loadMedia(node,a.attachment,a.grid,false,a.detail,a.avatar);}
  },{rootMargin:'180px'});
  if(!connected){
   shell.append(header('Social',null,[]));const card=el('section',undefined,{class:'social-empty'});
   card.append(el('h3','Seu espaço pessoal'),el('p','Conecte apenas os arquivos do Social. O restante dos seus dados fica separado.'),
    action('Conectar Social',()=>perform(async()=>{await rpc('connect');apply(await rpc('post-refresh'));connected=true}),'social-primary'));
   shell.append(card);
  }else if(page==='feed')renderFeed();
  else if(page==='profile')renderProfile();
  else if(page==='compose')renderComposer();
  else if(page==='edit-profile')renderProfileEditor();
  else {const post=posts.find(x=>x.entityId===detailId);if(!post){page='profile';renderProfile()}else{shell.append(header('Publicação',()=>show(detailReturn),[]),postCard(post,true));}}
  if(error)shell.append(el('p',error,{class:'social-error',role:'status'}));
  if(busy||refreshing)shell.append(el('progress',undefined,{'aria-label':'Sincronizando',class:'social-progress'}));
  if(busy)for(const b of shell.querySelectorAll('button,input,textarea'))b.disabled=true;
 }
 const onVisibility=()=>{if(document.hidden){activeVideo?.pause();for(const v of renderedMedia)v.pause();}else if(connected&&!draft&&!profileDraft){if(activeVideo&&page==='feed')activeVideo.play().catch(()=>{});void refresh(true)}};
 document.addEventListener('visibilitychange',onVisibility);
 render();void refresh();
 period=setInterval(()=>{if(!stopped&&!document.hidden&&connected&&!draft&&!profileDraft&&!busy)void refresh(true)},30000);
 return {dispose(){stopped=true;clearInterval(period);clearTimeout(syncTimer);document.removeEventListener('visibilitychange',onVisibility);wipeMedia();clearDraft(draft);clearDraft(profileDraft);for(const url of draftUrls)revoke(url);draftUrls.clear();shell.replaceChildren();}};
}
