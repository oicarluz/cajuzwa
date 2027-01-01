# Carluz — Pluggy Passport pessoal (sem VPS)
Solução de consulta **somente leitura**, para as contas do próprio titular. O contrato é independente do WhatsApp e não altera os servidores da Meta.

## Instalação do coletor privado
1. Abra https://passport.pluggy.ai/ e verifique a conta com seu CPF por uma conta PF. Conecte até cinco instituições/conexões de que é titular. Em **Acesso via API**, selecione as conexões, crie as credenciais e copie os IDs das conexões.
2. Na mesma conta Google usada no Carluz, crie um projeto **privado e independente** em https://script.google.com/. Não implante como aplicativo Web, não publique, não compartilhe com colaboradores.
3. Copie o arquivo Passport.gs para o editor. Em configurações do projeto, mostre o manifesto appsscript.json e substitua pelo manifesto fornecido. A permissão Drive é `drive.file` (somente o arquivo criado pelo coletor), não acesso geral à conta.
4. Em **Configurações do projeto > Propriedades do script**, crie PASSPORT_CLIENT_ID, PASSPORT_CLIENT_SECRET e PASSPORT_ITEM_IDS (IDs separados por vírgula). Não cole segredos no código, GitHub, conversas ou planilhas. O segredo fica só no projeto privado.
5. Execute `installPassportSync`, confirme as permissões Google e aguarde terminar. A função faz a primeira consulta e só instala o acionador se ela funcionar. Produz `Carluz-Passport.json` no Meu Drive, atualizando o mesmo arquivo a cada 12h (a Pluggy coleta no banco em geral a cada 24h). Não compartilhe esse arquivo.
6. No WA, Finanças > Open Finance > Selecionar arquivo. Escolha o arquivo pelo seletor de documentos do Android (Google Drive). Consulte os dados, selecione a conta correspondente já cadastrada e revise cada movimento. O arquivo é lido novamente ao abrir essa área e a cada cinco minutos enquanto estiver aberta; o botão atualizar repete a leitura, não força o banco a sincronizar.
7. Os lançamentos conciliados entram no diário existente e seguem a sincronização Google Drive já usada pelo Carluz Web. Não há novas credenciais na extensão. Não afirmar paridade de consulta ao extrato bruto no Web antes de implementar e testar o fluxo de seleção de arquivo equivalente.

## Rotação e desconexão
- Para trocar um banco: revogue no Passport e remova seu itemId da propriedade PASSPORT_ITEM_IDS, adicione o novo ID e execute syncPassport. Revogar só o acesso local no WA não revoga o banco. A opção Desconectar no WA remove a autorização local do arquivo.
- Para parar tudo, execute stopPassportSync, revogue Acesso via API e consentimentos no Passport. O histórico já conciliado permanece. Exclua o arquivo privado se quiser deixar de armazenar o extrato bruto.
- Se o Client Secret expirar, gere outro no Passport e substitua a propriedade no script; não armazene o secret no celular.
- Captura rolling de 90 dias com saldo e limites reportados, não reclassifica automaticamente saldos iniciais, movimentações pendentes, parcelas, estornos, transferências ou pagamentos de fatura. O saldo bancário observado é distinguido do saldo calculado pelo diário. Uma falha de qualquer página mantém a última captura válida.
- Autorização expirada ou conexões indisponíveis não são interpretadas como saldo zero. A idade da captura e da conexão bloqueia registros desatualizados. Não importar dados de outro Google (validação do email do arquivo escolhido).
- A conciliação usa centavos, conta, data, IDs externos convertidos em hash e metadados opcionais no diário, preservando categoria e tags do lançamento existente. Não recria registros apagados. Valores coincidentes exigem revisão; pagamentos e transferências usam os editores existentes. Nenhum lançamento automático é inferido de descrição ou valor sozinho. Antes de importar qualquer movimento, comparar saldo inicial e extrato; importar compras antigas indiscriminadamente duplica o saldo.

## Testes e homologação
`node integrations/passport/test.cjs` cobre dados fictícios, saldo, paginação, revogação e cursores inválidos. Testes Kotlin PassportSnapshotTest verificam proprietário, datas, centavos, deduplicação, vínculo existente, tombstones e transações complexas. Próximo: executar CI, ver a tela no Samsung, conectar uma conta real de teste e verificar leitura/atualização de arquivo Google (o provedor Android pode atrasar). Conferir saldo informado versus diário e conciliar um lançamento fictício, verificar a leitura pelo Web. Não testar com credenciais ou dados financeiros reais em CI.

Documentação oficial: https://www.pluggy.ai/passport ; https://v2.docs.pluggy.ai/pt/docs/guides/meu-pluggy-personal-use ; https://docs.pluggy.ai/pt/docs/security/credentials ; https://developers.google.com/apps-script/guides/triggers/installable ; https://developers.google.com/drive/api/guides/api-specific-auth.
