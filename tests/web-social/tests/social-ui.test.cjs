const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
(async()=>{
 const {SOCIAL_TEST_VIDEO}=await import('./social-video-fixture.mjs');
 const browser=await chromium.launch({args:['--no-sandbox','--disable-dev-shm-usage']});
 const page=await browser.newPage({viewport:{width:1200,height:840}});
 try{
  await page.addInitScript(({video64})=>{
   const root={fileId:'root1',circleId:'11111111-1111-4111-8111-111111111111',name:'Carluz Social',owned:true,canAdd:true,postRoot:true};
   const fixture={roots:[root],ops:[],media:new Map(),next:0,calls:[],failOnce:false,revoked:false};
   window.fixture=fixture;
   const canvas=document.createElement('canvas');canvas.width=300;canvas.height=400;
   const ctx=canvas.getContext('2d');ctx.fillStyle='#81c4e0';ctx.fillRect(0,0,300,400);ctx.fillStyle='#fed68a';ctx.beginPath();ctx.arc(220,80,48,0,Math.PI*2);ctx.fill();ctx.fillStyle='#2a7465';ctx.beginPath();ctx.moveTo(0,260);ctx.lineTo(95,120);ctx.lineTo(215,270);ctx.fill();ctx.fillStyle='#318db8';ctx.fillRect(0,260,300,140);
   const image64=canvas.toDataURL('image/png').split(',')[1];
   fixture.image64=image64;
   const hash=async raw=>[...new Uint8Array(await crypto.subtle.digest('SHA-256',raw))].map(b=>b.toString(16).padStart(2,'0')).join('');
   const attachment=async(id,name,mime,b64)=>{const bytes=Uint8Array.from(atob(b64),s=>s.charCodeAt(0));return {fileId:id,rootId:root.fileId,circleId:root.circleId,name,mime,size:bytes.length,sha256:await hash(bytes)}};
   const ready=(async()=>{
    const photo=await attachment('photo1','Praia.png','image/png',image64),video=await attachment('video1','Vídeo.webm','video/webm',video64);
    fixture.media.set(photo.fileId,image64);fixture.media.set(video.fileId,video64);
    const make=(caption,attachments,createdAt)=>({schema:1,id:crypto.randomUUID(),entityId:crypto.randomUUID(),kind:'post',parents:[],createdAt,modifiedAt:createdAt,deleted:false,post:{caption,album:'Viagem',tags:['memória'],attachments}});
    const time=Date.now();
    fixture.ops=[make('Vídeo pessoal',[video],time),make('Um dia para guardar.',[photo],time-1000),make('Roteiro da viagem',[],time-2000),
      {schema:1,id:crypto.randomUUID(),entityId:'profile',kind:'profile',parents:[],createdAt:1,modifiedAt:time,deleted:false,profile:{name:'Pessoa de teste',bio:'Memórias e momentos.',avatar:photo}}];
   })();
   const listeners=[];
   window.chrome={storage:{local:{get:async()=>({carluzGoogleAccount:{id:'mock',email:'teste@example.invalid'}})},onChanged:{addListener:fn=>listeners.push(fn)}},
    runtime:{getManifest:()=>({oauth2:{client_id:'fixture'}}),sendMessage:async m=>{
      await ready;fixture.calls.push({op:m.operation,args:m.args});
      if(m.carluzGoogle!=='social')return {ok:false,message:'fixture unknown'};
      const a=m.args||{};
      if(m.operation==='connect')return {ok:true,value:true};
      if(m.operation==='post-refresh')return {ok:true,value:fixture.revoked?{roots:[],ops:[]}:{roots:fixture.roots,ops:fixture.ops}};
      if(m.operation==='post-reserve')return {ok:true,value:'reserved_'+ ++fixture.next};
      if(m.operation==='post-root'){if(!fixture.roots.length)fixture.roots.push({...root,fileId:a.fileId,circleId:a.circleId});return {ok:true,value:fixture.roots[0]};}
      if(m.operation==='post-upload'){
       const uploaded=await attachment(a.fileId,a.name,a.mime,a.encoded);fixture.media.set(a.fileId,a.encoded);return {ok:true,value:uploaded};
      }
      if(m.operation==='post-publish'){
       if(!fixture.ops.some(x=>x.id===a.op.id))fixture.ops.push(a.op);
       if(fixture.failOnce){fixture.failOnce=false;return {ok:false,code:'network',message:'Resposta perdida de teste.'};}
       return {ok:true,value:true};
      }
      if(m.operation==='post-verify-media')return {ok:!fixture.revoked,value:!fixture.revoked,code:fixture.revoked?403:undefined};
      if(m.operation==='post-media')return {ok:!fixture.revoked,value:fixture.media.get(a.attachment.fileId),code:fixture.revoked?403:undefined};
      return {ok:false,message:'unknown'};
     }}};
  },{video64:SOCIAL_TEST_VIDEO});
  const base=path.resolve(__dirname,'..');
  await page.route('https://social.test/**',async route=>{
   const url=new URL(route.request().url()),file=path.join(base,url.pathname);
   if(!file.startsWith(base+'/')||!fs.existsSync(file)||!fs.statSync(file).isFile())return route.fulfill({status:404});
   const type=file.endsWith('.mjs')||file.endsWith('.js')?'text/javascript':file.endsWith('.css')?'text/css':file.endsWith('.html')?'text/html':'application/octet-stream';
   await route.fulfill({body:fs.readFileSync(file),contentType:type});
  });
  await page.goto('https://social.test/google.html#social');
  await page.getByText('Vídeo pessoal',{exact:true}).waitFor();
  await page.waitForFunction(()=>[...document.querySelectorAll('.social-post video')].some(v=>v.readyState>=2&&!v.paused));
  await page.screenshot({path:'/tmp/carluz-social-post-feed-light.png'});
  const header=()=>page.locator('.social-v2-header');
  await header().getByRole('button',{name:'Meu perfil'}).click();
  await page.getByText('Pessoa de teste',{exact:true}).waitFor();
  const boxes=await page.locator('.social-profile-tile').evaluateAll(nodes=>nodes.map(x=>({width:x.getBoundingClientRect().width,height:x.getBoundingClientRect().height,top:x.getBoundingClientRect().top})));
  assert.equal(boxes.length,3);for(const box of boxes)assert(Math.abs(box.width/box.height-.75)<.02);assert.equal(boxes[0].top,boxes[2].top);
  await page.waitForFunction(()=>[...document.querySelectorAll('.social-profile-tile img')].some(v=>v.complete&&v.naturalWidth>0));
  await page.screenshot({path:'/tmp/carluz-social-post-profile-light.png'});
  await page.evaluate(()=>document.documentElement.dataset.theme='dark');
  await page.screenshot({path:'/tmp/carluz-social-post-profile-dark.png'});
  await header().getByRole('button',{name:'Nova publicação'}).click();
  await page.getByLabel('Legenda').fill('Nova memória');
  await page.getByLabel('Álbum (opcional)').fill('Passeios');
  await page.getByLabel('Marcadores').fill('praia, família');
  const chooserPromise=page.waitForEvent('filechooser');
  await page.getByRole('button',{name:'Fotos'}).click();
  const chooser=await chooserPromise;
  const png=await page.evaluate(()=>fixture.image64);
  await chooser.setFiles({name:'foto.png',mimeType:'image/png',buffer:Buffer.from(png,'base64')});
  await page.locator('.social-editor-preview img').waitFor();
  await page.screenshot({path:'/tmp/carluz-social-post-editor-dark.png'});
  await page.evaluate(()=>fixture.failOnce=true);
  await page.getByRole('button',{name:'Publicar',exact:true}).click();
  await page.getByRole('button',{name:'Tentar novamente'}).waitFor();
  assert.equal(await page.getByLabel('Legenda').inputValue(),'Nova memória');
  await page.getByRole('button',{name:'Tentar novamente'}).click();
  await page.getByRole('button',{name:'Abrir publicação Nova memória'}).waitFor();
  assert.equal(await page.evaluate(()=>fixture.ops.filter(x=>x.post?.caption==='Nova memória').length),1);
  await page.getByRole('button',{name:'Abrir publicação Nova memória'}).click();
  await page.getByRole('button',{name:'Mais opções'}).click();
  await page.getByRole('button',{name:'Editar',exact:true}).click();
  await page.getByLabel('Legenda').fill('Memória editada');
  await page.getByRole('button',{name:'Publicar',exact:true}).click();
  await page.getByText('Memória editada',{exact:true}).waitFor();
  await page.getByRole('button',{name:'Mais opções'}).click();
  await page.getByRole('button',{name:'Excluir',exact:true}).click();
  await page.getByRole('button',{name:'Confirmar',exact:true}).click();
  await header().getByRole('button',{name:'Meu perfil'}).click();
  assert.equal(await page.locator('.social-profile-tile').count(),3);
  await page.getByRole('button',{name:'Editar perfil'}).click();
  await page.getByLabel('Nome').fill('Pessoa atualizada');await page.getByLabel('Bio').fill('Bio nova');
  await page.getByRole('button',{name:'Salvar',exact:true}).click();
  await page.getByText('Pessoa atualizada',{exact:true}).waitFor();
  await page.evaluate(()=>fixture.revoked=true);
  await header().getByRole('button',{name:'Atualizar'}).click();
  await page.getByText('Privado · Só você · 0 publicações').waitFor();
  assert.equal(await page.locator('.social-profile-tile').count(),0);
  console.log('Social Web UI: media playback, 3:4 grid, composer, lost response, edit/delete/profile, revocation passed (fictional services).');
 }finally{await browser.close()}
})().catch(error=>{console.error(error);process.exitCode=1});
