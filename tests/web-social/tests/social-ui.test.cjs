const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({args:['--no-sandbox','--disable-dev-shm-usage']});
 const page=await browser.newPage({viewport:{width:1200,height:800}});
 try{
  await page.addInitScript(()=>{
   const fixture={
    circles:[{fileId:'root1',circleId:'11111111-1111-4111-8111-111111111111',name:'Memórias',owned:true,canAdd:true},
      {fileId:'root2',circleId:'22222222-2222-4222-8222-222222222222',name:'Projetos',owned:true,canAdd:true}],
    assets:[],calls:[],next:0,revoked:false
   };
   window.fixture=fixture;
   const listeners=[];
   window.chrome={storage:{local:{get:async()=>({carluzGoogleAccount:{id:'mock',email:'teste@example.invalid'}})},
     onChanged:{addListener:fn=>listeners.push(fn)}},runtime:{getManifest:()=>({oauth2:{client_id:'fixture'}}),sendMessage:async m=>{
      fixture.calls.push({op:m.operation,args:m.args});
      if(m.carluzGoogle!=='social')return {ok:false,message:'fixture unknown'};
      const args=m.args||{};
      if(m.operation==='list')return {ok:true,value:fixture.revoked?[]:fixture.circles};
      if(m.operation==='reserve')return {ok:true,value:'new_'+ ++fixture.next};
      if(m.operation==='create'){const entry={fileId:args.fileId,circleId:args.circleId,name:args.name,owned:true,canAdd:true};fixture.circles.push(entry);return {ok:true,value:entry}}
      if(m.operation==='assets')return {ok:true,value:fixture.revoked?[]:fixture.assets};
      if(m.operation==='upload'){const entry={fileId:args.fileId,name:args.name,mimeType:args.mime,size:3};fixture.assets.push(entry);return {ok:true,value:entry}}
      if(['open','connect'].includes(m.operation))return {ok:true,value:true};
      return {ok:false,message:'unknown'};
     }}};
  });
  const base=path.resolve(__dirname,'..');
  await page.route('https://social.test/**',async route=>{
   const url=new URL(route.request().url()),file=path.join(base,url.pathname);
   if(!file.startsWith(base+'/')||!fs.existsSync(file)||!fs.statSync(file).isFile())return route.fulfill({status:404});
   const type=file.endsWith('.mjs')||file.endsWith('.js')?'text/javascript':file.endsWith('.css')?'text/css':file.endsWith('.html')?'text/html':'application/octet-stream';
   await route.fulfill({body:fs.readFileSync(file),contentType:type});
  });
  await page.goto('https://social.test/google.html#social');
  await page.getByRole('button',{name:'Memórias Meu espaço'}).waitFor();
  assert.equal(await page.getByRole('button',{name:/gerenciar convidados/i}).count(),0);
  await page.screenshot({path:'/tmp/carluz-social-web-light.png'});
  await page.getByRole('button',{name:'Criar espaço'}).click();
  await page.getByPlaceholder('Nome do espaço').fill('Passeios');
  await page.getByRole('button',{name:'Criar',exact:true}).click();
  await page.getByRole('heading',{name:'Passeios'}).waitFor();
  await page.locator('input[type=file]').setInputFiles({name:'foto.jpg',mimeType:'image/jpeg',buffer:Buffer.from('abc')});
  await page.getByRole('button',{name:'Confirmar',exact:true}).click();
  await page.getByText('foto.jpg',{exact:true}).waitFor();
  await page.getByRole('button',{name:'Abrir foto.jpg'}).click();
  assert((await page.evaluate(()=>fixture.calls)).some(c=>c.op==='open'&&c.args.fileId==='new_2'));
  await page.evaluate(()=>document.documentElement.dataset.theme='dark');
  await page.screenshot({path:'/tmp/carluz-social-web-dark.png'});
  await page.evaluate(()=>fixture.revoked=true);
  await page.getByRole('button',{name:'Atualizar'}).click();
  await page.getByText('Nenhum espaço verificado. Crie um para começar.').waitFor();
  assert.equal(await page.getByText('foto.jpg',{exact:true}).count(),0);
  console.log('Social Web: real panel UI with mock service, create/select/upload/open/revoke passed.');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1});
