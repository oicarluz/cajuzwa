import {social} from './google-panel-client.mjs';
import {validName,validMime,MAX_SOCIAL_UPLOAD} from './google-social.mjs';
import {el,confirmAction} from './google-ui.mjs';

const icon=(label,action,text)=>{const b=el('button',text,{type:'button','aria-label':label,title:label});b.addEventListener('click',action);return b;};
const asSize=size=>size==null?'':size<1024?size+' B':size<1024**2?(size/1024).toLocaleString('pt-BR',{maximumFractionDigits:1})+' KB':(size/1024**2).toLocaleString('pt-BR',{maximumFractionDigits:1})+' MB';
function toBase64(buffer){
  const bytes=new Uint8Array(buffer);let raw='';
  for(let i=0;i<bytes.length;i+=32768)raw+=String.fromCharCode(...bytes.subarray(i,i+32768));
  return btoa(raw);
}
export function socialView({root,account}){
  let disposed=false,busy=false,connected=false,failed='',circles=[],circle=null,assets=[],folderDraft=null,uploadDraft=null;
  let timer;
  const rpc=(op,args)=>social(account,op,args);
  const clear=()=>{circle=null;assets=[];circles=[];};
  const selected=()=>circle;
  const panel=el('section',undefined,{class:'social-workspace'});root.append(panel);
  function render(){
    if(disposed)return;
    panel.replaceChildren();panel.setAttribute('aria-busy',String(busy));
    const head=el('div',undefined,{class:'social-head'}),title=el('h2',circle?.name||'Social');
    if(circle)head.append(icon('Voltar aos espaços',()=>{circle=null;assets=[];uploadDraft=null;render()},'‹'));
    head.append(title,el('span','Privado',{class:'social-badge'}));
    const actions=el('div',undefined,{class:'social-actions'});
    if(connected){
      actions.append(icon('Atualizar',()=>perform(refresh),'↻'));
      if(circle?.owned&&circle.canShare)actions.append(icon('Gerenciar convidados (leitura) no Google Drive',()=>perform(()=>rpc('manage',{circle})),'↗'));
      if(!circle)actions.append(icon('Criar espaço',newFolder,'＋'));
      else if(circle.owned&&circle.canAdd)actions.append(icon('Adicionar arquivo',()=>fileInput.click(),'＋'));
    }
    head.append(actions);panel.append(head);
    const fileInput=el('input',undefined,{type:'file',hidden:''});
    fileInput.addEventListener('change',()=>{const file=fileInput.files?.[0];if(file)void chooseFile(file)});
    panel.append(fileInput);
    if(busy)panel.append(el('progress',undefined,{'aria-label':'Carregando Social'}));
    if(failed)panel.append(el('p',failed,{role:'status',class:'social-error'}));
    if(!connected){
      const empty=el('div',undefined,{class:'social-empty'});
      empty.append(el('h3','Espaços privados'),el('p','Conecte somente os arquivos do Social. Seus demais dados permanecem separados.'),
        icon('Conectar Social',()=>perform(async()=>{await rpc('connect');await refresh()}),'Conectar Social'));
      panel.append(empty);
    }else if(!failed){
      const grid=el('div',undefined,{class:circle?'social-files':'social-grid'});
      if(!circle){
        if(!circles.length&&!busy)grid.append(el('p','Nenhum espaço verificado. Crie um para começar.',{class:'social-empty'}));
        for(const item of circles){
          const b=el('button',undefined,{class:'social-folder',type:'button'});
          b.append(el('span','▰',{class:'social-folder-icon','aria-hidden':'true'}),el('strong',item.name),el('small',item.owned?'Meu espaço':'Convidado'));
          b.addEventListener('click',()=>perform(async()=>{const list=await rpc('assets',{circle:item});circle=item;assets=list}));grid.append(b);
        }
      }else{
        if(!assets.length&&!busy)grid.append(el('p','Nenhum arquivo ainda.',{class:'social-empty'}));
        for(const asset of assets){
          const row=el('div',undefined,{class:'social-file'});
          const info=el('div');info.append(el('strong',asset.name),el('small',asSize(asset.size)));
          row.append(el('span',asset.mimeType.startsWith('image/')?'▧':asset.mimeType.startsWith('video/')?'▶':'□',{'aria-hidden':'true',class:'social-folder-icon'}),info,
            icon('Abrir '+asset.name,()=>perform(()=>rpc('open',{circle,fileId:asset.fileId})),'↗'));
          grid.append(row);
        }
      }
      panel.append(grid);
    }
    if(folderDraft&&!busy){panel.append(icon('Tentar novamente a criação',()=>perform(createFolder),'Tentar criar novamente'),icon('Descartar tentativa',()=>{folderDraft=null;render()},'Cancelar tentativa'));}
    if(uploadDraft&&!busy){panel.append(icon('Tentar enviar novamente',()=>perform(uploadFile),'Tentar enviar novamente'),icon('Descartar tentativa',()=>{uploadDraft=null;render()},'Cancelar tentativa'));}
    if(busy)for(const b of panel.querySelectorAll('button,input'))b.disabled=true;
  }
  async function perform(action){
    if(disposed||busy)return;
    busy=true;failed='';render();
    try{await action();}
    catch(error){
      failed=error.code==='auth'||error.code===401?'Renove a autorização do Social.':(error.message||'Não foi possível confirmar o acesso.');
      if(error.code==='auth'||error.code===401||error.code==='account'){connected=false;clear();folderDraft=null;uploadDraft=null;}
      else if(error.code===403||error.code===404){clear();uploadDraft=null;}
    }
    finally{busy=false;render();}
  }
  async function refresh(){
    const list=await rpc('list');
    connected=true;circles=list;
    const live=list.find(x=>x.fileId===circle?.fileId&&x.circleId===circle?.circleId);
    circle=live||null;assets=circle?await rpc('assets',{circle}):[];
    if(uploadDraft&&uploadDraft.circle.fileId!==circle?.fileId)uploadDraft=null;
  }
  function newFolder(){
    if(busy)return;
    const dialog=el('dialog',undefined,{'aria-label':'Criar espaço'});
    const form=el('form',undefined,{method:'dialog'}),name=el('input',undefined,{placeholder:'Nome do espaço',maxlength:'120',required:''});
    form.append(el('h3','Criar espaço'),name,el('p','Privado por padrão.'),el('button','Cancelar',{value:'cancel',formnovalidate:''}),el('button','Criar',{value:'create'}));
    dialog.append(form);document.body.append(dialog);
    dialog.addEventListener('close',()=>{
      if(dialog.returnValue==='create'&&validName(name.value.trim())){
        folderDraft={name:name.value.trim(),circleId:crypto.randomUUID()};void perform(createFolder);
      }dialog.remove();
    },{once:true});dialog.showModal();name.focus();
  }
  async function createFolder(){
    const draft=folderDraft;if(!draft)return;
    draft.fileId??=await rpc('reserve');
    const created=await rpc('create',draft);
    folderDraft=null;circle=created;await refresh();
  }
  async function chooseFile(file){
    const target=selected(),mime=file.type||'application/octet-stream';
    if(!target||busy||disposed)return;
    if(!validName(file.name)||!validMime(mime)||!file.size||file.size>MAX_SOCIAL_UPLOAD){failed='Selecione um arquivo válido de até 32 MB.';render();return;}
    if(!await confirmAction('Adicionar '+file.name+' em '+target.name+'? Os convidados do espaço poderão acessar este arquivo.'))return;
    if(disposed||circle?.fileId!==target.fileId)return;
    await perform(async()=>{
      uploadDraft={circle:target,name:file.name,mime,encoded:toBase64(await file.arrayBuffer())};
      await uploadFile();
    });
  }
  async function uploadFile(){
    const draft=uploadDraft;if(!draft)return;
    draft.fileId??=await rpc('reserve');
    await rpc('upload',draft);uploadDraft=null;await refresh();
  }
  render();void perform(refresh);
  timer=setInterval(()=>{if(!disposed&&!document.hidden&&!busy&&!folderDraft&&!uploadDraft&&connected)void perform(refresh)},30000);
  const visible=()=>{if(!document.hidden&&connected&&!folderDraft&&!uploadDraft)void perform(refresh)};
  document.addEventListener('visibilitychange',visible);
  window.addEventListener('focus',visible);
  return {dispose(){disposed=true;clearInterval(timer);document.removeEventListener('visibilitychange',visible);window.removeEventListener('focus',visible);clear();folderDraft=null;uploadDraft=null;panel.replaceChildren();}};
}
