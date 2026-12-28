import {socialView} from './google-social-ui.mjs';
export function el(tag, text, attributes = {}) {
  const node = document.createElement(tag);
  if (text !== undefined) node.textContent = text;
  for (const [key, value] of Object.entries(attributes)) node.setAttribute(key, value);
  return node;
}
export function confirmAction(message) {
  return new Promise(resolve => {
    const dialog=el('dialog',undefined,{'aria-label':message});
    const form=el('form',undefined,{method:'dialog'});
    form.append(el('p',message),el('button','Voltar',{value:'cancel',autofocus:''}),el('button','Confirmar',{value:'confirm'}));
    dialog.append(form);
    document.body.append(dialog);
    dialog.addEventListener('close',()=>{
      resolve(dialog.returnValue==='confirm');
      dialog.remove();
    },{once:true});
    dialog.showModal();
  });
}

socialView({root:document.getElementById('workspace'),account:{id:'mock',email:'teste@example.invalid'}});
