import {validId,validCircle,validName,validMime,MAX_SOCIAL_UPLOAD} from './google-social.mjs';
export const SOCIAL_POST_SCHEMA=1,PROFILE='profile',MAX_ATTACHMENTS=10;
const sha=/^[a-f0-9]{64}$/;
const require=(v,msg='Publicação inválida')=>{if(!v)throw Error(msg)};
const newId=()=>crypto.randomUUID();
const text=(s,max)=>typeof s==='string'&&s.length<=max&&!s.includes('\u0000');
const distinct=a=>new Set(a).size===a.length;
const integer=x=>Number.isSafeInteger(x)&&x>0;
const only=(o,keys)=>{require(o&&typeof o==='object'&&!Array.isArray(o)&&Object.keys(o).every(k=>keys.includes(k)));};
function attachment(a){
  only(a,['fileId','rootId','circleId','name','mime','size','sha256']);
  require(validId(a.fileId)&&validId(a.rootId)&&validCircle(a.circleId)&&validName(a.name)&&validMime(a.mime)&&integer(a.size)&&a.size<=MAX_SOCIAL_UPLOAD&&sha.test(a.sha256));
  return {fileId:a.fileId,rootId:a.rootId,circleId:a.circleId,name:a.name,mime:a.mime,size:a.size,sha256:a.sha256};
}
export function revision(o){
  only(o,['schema','id','entityId','kind','parents','createdAt','modifiedAt','deleted','post','profile']);
  require(o.schema===SOCIAL_POST_SCHEMA&&validCircle(o.id)&&((o.kind==='post'&&validCircle(o.entityId))||(o.kind==='profile'&&o.entityId===PROFILE)));
  require(integer(o.createdAt)&&integer(o.modifiedAt)&&o.modifiedAt>=o.createdAt&&(o.kind!=='profile'||o.createdAt===1)&&Array.isArray(o.parents)&&o.parents.length<=64&&distinct(o.parents)&&!o.parents.includes(o.id)&&o.parents.every(validCircle)&&typeof o.deleted==='boolean');
  const result={schema:1,id:o.id,entityId:o.entityId,kind:o.kind,parents:[...o.parents],createdAt:o.createdAt,modifiedAt:o.modifiedAt,deleted:o.deleted};
  if(o.deleted)require(o.kind==='post'&&o.parents.length>0&&o.post===undefined&&o.profile===undefined);
  else if(o.kind==='post'){
    require(o.profile===undefined);only(o.post,['caption','album','tags','attachments']);const d=o.post;
    require(text(d.caption,10000)&&text(d.album,120)&&Array.isArray(d.tags)&&d.tags.length<=12&&d.tags.every(s=>text(s,64)&&s.trim().length>0)&&distinct(d.tags)&&Array.isArray(d.attachments)&&d.attachments.length<=MAX_ATTACHMENTS);
    const attachments=d.attachments.map(attachment);
    require(distinct(attachments.map(a=>a.rootId+':'+a.fileId))&&(d.caption.trim().length>0||attachments.length>0));
    result.post={caption:d.caption,album:d.album,tags:[...d.tags],attachments};
  }else {
    require(o.post===undefined);only(o.profile,['name','bio','avatar']);const d=o.profile;
    require(text(d.name,100)&&d.name.trim().length>0&&text(d.bio,300));
    const avatar=d.avatar===undefined?undefined:attachment(d.avatar);require(!avatar||avatar.mime.startsWith('image/'));
    result.profile={name:d.name,bio:d.bio,...(avatar?{avatar}:{})};
  }
  return result;
}
export function heads(ops){
  require(Array.isArray(ops)&&ops.length<=10000);
  const unique=new Map();
  for(const candidate of ops){const op=revision(candidate),prior=unique.get(op.id);require(!prior||JSON.stringify(prior)===JSON.stringify(op));unique.set(op.id,op);}
  const groups=new Map();
  for(const op of unique.values()){const key=op.kind+':'+op.entityId;if(!groups.has(key))groups.set(key,[]);groups.get(key).push(op);}
  return [...groups.values()].map(group=>{
    require(new Set(group.map(x=>x.createdAt)).size===1);
    const ids=new Map(group.map(x=>[x.id,x])),counts=new Map(),children=new Map();
    require(group.some(x=>x.parents.length===0));
    for(const op of group){counts.set(op.id,op.parents.length);for(const p of op.parents){require(ids.has(p));if(!children.has(p))children.set(p,[]);children.get(p).push(op.id);}}
    const queue=group.filter(x=>x.parents.length===0).map(x=>x.id);let visited=0;
    for(let i=0;i<queue.length;i++){const id=queue[i];visited++;for(const child of children.get(id)||[]){const count=counts.get(child)-1;counts.set(child,count);if(count===0)queue.push(child);}}
    require(visited===group.length,'Ciclo de revisão');
    const covered=new Set(group.flatMap(x=>x.parents));const latest=group.filter(x=>!covered.has(x.id)).sort((a,b)=>a.id<b.id?-1:a.id>b.id?1:0);
    require(latest.length>0);return latest;
  });
}
export function activePosts(ops){return heads(ops).filter(h=>h.length===1).map(h=>h[0]).filter(x=>x.kind==='post'&&!x.deleted).sort((a,b)=>b.createdAt-a.createdAt||(a.entityId<b.entityId?-1:a.entityId>b.entityId?1:0));}
export const newPost=(post,now=Date.now())=>revision({schema:1,id:newId(),entityId:newId(),kind:'post',parents:[],createdAt:now,modifiedAt:now,deleted:false,post});
export function editPost(prior,post,now=Date.now()){require(prior.kind==='post'&&!prior.deleted);return revision({...prior,id:newId(),parents:[prior.id],modifiedAt:Math.max(prior.modifiedAt,now),post});}
export function deletePost(prior,now=Date.now()){require(prior.kind==='post'&&!prior.deleted);const {post,...rest}=prior;return revision({...rest,id:newId(),parents:[prior.id],modifiedAt:Math.max(prior.modifiedAt,now),deleted:true});}
export function profileRevision(prior,profile,now=Date.now()){require(!prior||(prior.kind==='profile'&&prior.entityId===PROFILE));return revision({schema:1,id:newId(),entityId:PROFILE,kind:'profile',parents:prior?[prior.id]:[],createdAt:1,modifiedAt:Math.max(prior?.modifiedAt||1,now),deleted:false,profile});}
export function mergeTimeline(posts,channels){return [...posts.map(post=>({key:'personal:'+post.entityId,timestamp:post.createdAt,kind:'personal',post})),...channels.map(channel=>({...channel,key:'channel:'+channel.key,kind:'channel'}))].sort((a,b)=>b.timestamp-a.timestamp||(a.key<b.key?-1:a.key>b.key?1:0));}

