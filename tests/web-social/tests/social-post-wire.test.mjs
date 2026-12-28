import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {revision,newPost,editPost,deletePost,profileRevision,heads,activePosts,mergeTimeline} from '../social-post-wire.mjs';
const first=revision(JSON.parse(fs.readFileSync(new URL('../../../app/src/test/resources/social_posts_fixture.json',import.meta.url),'utf8')));
const post=first.post;
test('portable fixture and strict private-only schema',()=>{
 assert.equal(first.post.caption,'Memória de teste');assert.equal(first.post.attachments[0].fileId,'fixture_file');
 assert.throws(()=>revision({...first,audience:'public'}));assert.throws(()=>newPost({...post,caption:'',attachments:[]}));
 assert.throws(()=>newPost({...post,attachments:[...post.attachments,...post.attachments]}));
 assert.throws(()=>newPost({...post,attachments:[{...post.attachments[0],sha256:'bad'}]}));
});
test('idempotency, edit date, delete, timeline channel separation',()=>{
 const next=newPost({...post,caption:'Outro'},first.createdAt+100);
 const updated=editPost(first,{...post,caption:'Editado'},first.createdAt+500);
 assert.deepEqual(activePosts([next,first,first,updated]).map(x=>x.entityId),[next.entityId,first.entityId]);
 const timeline=mergeTimeline([updated,next],[{key:'channel01',timestamp:first.createdAt+50}]);
 assert.deepEqual(timeline.map(x=>x.kind),['personal','channel','personal']);
 const removed=deletePost(updated,first.createdAt+600);assert.deepEqual(activePosts([next,first,updated,removed]),[next]);
});
test('conflicts preserved, missing and inconsistent revisions refused',()=>{
 const a=editPost(first,{...post,caption:'A'},first.createdAt+10),b=editPost(first,{...post,caption:'B'},first.createdAt+99);
 assert.deepEqual(new Set(heads([first,a,b])[0].map(x=>x.id)),new Set([a.id,b.id]));
 assert.equal(activePosts([first,a,b]).length,0);assert.throws(()=>heads([a]));assert.throws(()=>heads([first,{...first,post:{...post,caption:'mudou'}}]));
});
test('profile stable and independent',()=>{
 const a=profileRevision(null,{name:'Pessoa',bio:'Memórias'},1000),b=profileRevision(a,{name:'Pessoa',bio:'Atualizada'},2000);
 assert.deepEqual(heads([a,b])[0],[b]);assert.throws(()=>profileRevision(null,{name:'Pessoa',bio:'',avatar:{...post.attachments[0],mime:'video/mp4'}}));
});
