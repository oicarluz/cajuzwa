# Agenda, Anotações e Kanban no Carluz Web 0.17.2

A Dock abre Agenda e Anotações, e o Kanban fica dentro de Agenda dentro do Carluz no WhatsApp Web. As telas do Google rodam em documento de origem `chrome-extension://` incorporado ao painel. O painel envia apenas a data escolhida e o comando para abrir o Calendário. O processo de segundo plano da extensão gerencia o OAuth e acessa as APIs do Google. Só o documento da extensão recebe os dados para renderização. No Edge, a sessão anterior pode ser reutilizada quando o escopo ainda estiver válido.

## Google Cloud

1. Em um projeto pessoal, habilite **Google Calendar API** e **Google Drive API** em APIs e serviços → Biblioteca.
2. Em **Google Auth Platform → Branding**, cadastre Carluz e um e-mail pessoal de suporte. Em **Audience**, selecione **External** e **Testing**, e adicione individualmente as duas contas Google a **Test users**.
3. Em **Data Access**, cadastre os escopos `userinfo.email`, `calendar.calendarlist.readonly`, `calendar.events`, `calendar.events.freebusy` e `drive.appdata`, usando os URIs completos de `google-api.mjs`. A extensão pede os escopos juntos em Ajustes → Conta Google.
4. Em **Clients → Create client → Chrome Extension**, use o Item ID `dfpajpmlokmhdgkkeklohamddopfpjjp`. Conserve a chave pública `key` existente no manifesto. O cadastro do Android deve usar `br.cajuz.messenger` e a SHA-1 do certificado permanente verificada no APK assinado 0.1.75: `F2:5E:39:A8:8E:39:C7:EF:D6:B6:D3:10:46:72:B7:40:4A:56:B2:C4`. Consta nos blocos v2 e v3 e no certificado do ZIP.
5. O ID público do Chrome já está no manifesto. O projeto Carluz mantém os clientes Android e Chrome separados e o público em modo de teste.

6. Atualize os arquivos na pasta já carregada da extensão e clique em **Recarregar** em `chrome://extensions`. Confirme o ID fixo. Use um perfil do Chrome por pessoa, com sua conta Google. Cada pessoa conecta Agenda e a sincronização do Drive no próprio perfil. **Desconectar perfil** limpa a autorização local mantida pelo Chrome e libera o vínculo local.

Consulte [DRIVE-CONTRATO.md](DRIVE-CONTRATO.md) para configuração do protocolo, dados e verificação entre Android e Chrome. A extensão usa o mesmo módulo Anotações e Kanban no menu existente.

## Validação de ponta a ponta

- Use um evento fictício de dia inteiro e uma série semanal no Android. Na extensão, altere uma ocorrência, confira a série e valide a alteração no Android. Repita com um evento em outro fuso e verifique o cancelamento.
- Em perfis separados, verifique que cada pessoa só vê a própria agenda e seus dados do Drive. Revogue uma permissão no Google, abra a extensão e confira **Reconectar**.

## Limites desta compilação

O Chrome usa autorização nativa. O Edge usa launchWebAuthFlow com a URL de retorno gerada pelo navegador, validação de state e tokens temporários no armazenamento de sessão da extensão. O cliente Web Carluz Desktop Edge tem o retorno chromiumapp.org/google-oauth registrado no Google Cloud. O login completo ainda precisa ser verificado no Edge. Caso o Google recuse a URL, registre apenas o código do erro, sem copiar a URL de retorno nem seu conteúdo. Eventos são carregados sob demanda com Atualizar. Remover o módulo E-mail não exige desconectar a conta Google ou excluir dados no Gmail. A validação com conta real e sincronização Android–extensão dependem da configuração do projeto e da compilação Android com integração.
