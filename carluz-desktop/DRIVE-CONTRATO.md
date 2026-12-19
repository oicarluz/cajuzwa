# Contrato proposto para Android e Carluz Desktop

O Chrome implementa o esquema abaixo. Confirmar o mesmo formato no Android antes de liberar o piloto. Use OAuth no mesmo projeto pessoal, Drive REST v3, escopo `https://www.googleapis.com/auth/drive.appdata` e o espaço `appDataFolder`. Cada conta mantém uma fila e uma projeção próprias. A Agenda continua com seu próprio escopo e API.

## Arquivo e operação

Um JSON UTF-8 imutável por operação. Pai Drive `appDataFolder`, MIME `application/json`, appProperties `carluzSchema="1"` e, quando disponível, `carluzOpId="<opId>"`. O nome sugerido é `op-<opId>.json`. A leitura aceita arquivos do esquema 1 sem a propriedade opcional. Grave UUIDs canônicos minúsculos no envelope:

```json
{
  "schema": 1,
  "opId": "cf22d680-3574-4782-9aab-9c2be8e8ca5e",
  "entityId": "5038231c-b969-4af5-b622-4421d4775ab0",
  "kind": "note",
  "parents": [],
  "deleted": false,
  "data": {"title": "Anotação fictícia", "body": "Texto de exemplo"}
}
```

| kind | data quando deleted=false |
|---|---|
| note | title string, body string |
| board | title string |
| column | boardId UUID, title string, position número JSON finito |
| card | boardId UUID, columnId UUID, title string, body string, position número JSON finito |

Título até 300 e corpo até 100.000 unidades UTF-16. O Chrome envia texto puro. Ordene colunas dentro do quadro e cartões dentro da coluna por position crescente, com desempate pelo entityId. Registre a mudança de coluna no mesmo cartão, conservando o entityId. Novos itens entram no fim com incremento de 1024. Uma exclusão tem deleted=true e data=null. Uma operação ativa de Anotações pode trazer `noteStyle` no envelope, com `pinned` booleano e `tone` entre `plain`, `rose`, `lilac`, `mint` e `sand`. Notas anteriores sem esse campo usam o estilo padrão. Os checklists permanecem texto no `body`, com uma linha por item no formato `- [ ] item` ou `- [x] item`. Versões anteriores conseguem ler o texto, mas podem descartar a cor e a fixação ao editar. Pais são **opIds**, nunca IDs de arquivo do Drive. Criação sem pais. Edição ou exclusão usa o opId efetivamente aberto pelo usuário. Resolução explícita usa todos os opIds que o usuário resolveu.

## Concorrência e reenvio

1. Grave primeiro a operação em armazenamento local por conta. Una operações pelo opId e compare o conteúdo se o ID repetir. Trate mesmo ID com conteúdo diferente como erro de integridade.
2. Leia toda a paginação de arquivos do esquema e preserve operações locais pendentes. Para enviar, reserve um file ID com files.generateIds usando space=appDataFolder. Persista esse ID na fila antes do primeiro files.create. Em retry use o mesmo ID. Em 409, recupere o arquivo e confira o conteúdo antes de dar a operação por sincronizada.
3. Para cada kind/entityId, uma versão é atual quando nenhuma outra operação conhecida da mesma entidade aponta para ela em parents. Uma versão atual apagada oculta apenas a entidade sem outros ramos. Múltiplas versões atuais aparecem para resolução explícita, inclusive quando uma delas é exclusão. Preserve o arquivo e a história das versões.
4. A aba da extensão permite edição offline com conta conectada anteriormente e conserva a fila local ao fechar. Sincroniza ao abrir, ao reconectar e a cada 30 s enquanto visível, além do botão manual. O piloto não compacta arquivos, não compartilha dados entre contas e não importa automaticamente registros de outro aplicativo.

## Prova obrigatória antes do piloto

Registre os dois OAuth clients no mesmo projeto. Na conta A, crie uma operação fictícia no Android e confirme que o Chrome encontra o mesmo opId, depois faça o inverso. Na conta B, confirme ausência dos opIds da conta A e faça um registro próprio. Se o escopo devolver compartimentos distintos, registre projeto, tipo de cliente e resultado sem dados do usuário. Uma possível alternativa a avaliar é Drive file scope com seleção explícita de um arquivo de sincronização, sujeita à validação do compartilhamento entre os dois clientes. Mantenha o escopo atual até haver evidência.

Depois verifique edição offline concorrente, exclusão concorrente, perda de rede após files.create e movimentação de cartão em ambos os sentidos. O ZIP contém a implementação do Chrome. O aceite entre dispositivos depende do APK com integração e do projeto Google configurado.

## Viagens (piloto privado)

O envelope v1 tem o mesmo formato das operações pessoais, mas appProperties
carluzSchema é `travel-1` e kind é `trip`. O payload tem somente `title`,
`origin` e `destination`: textos não vazios, sem espaços externos e com até
160 unidades UTF-16. A criação tem parents vazio; os IDs de operação e entidade
são UUIDs independentes. Não compartilhar nem colocar no namespace de notas.

A edição mantém o entityId, usa novo opId e inclui apenas o opId da revisão
editada em parents. Online, o cliente consulta o Drive antes de gravar e
recusa um formulário desatualizado. Offline, permite editar a última revisão
local conhecida da conta vinculada (inclusive outra edição ainda pendente);
ancestralidade incompleta ou conflito não podem servir de base.

A alteração offline entra no armazenamento persistente da extensão, separado
por ID da conta Google. O card distingue “Aguardando sincronização” de “No Drive”. Mesmo quando a
última revisão já foi enviada, só mostra “No Drive” quando os antecessores
necessários também estiverem confirmados.
Ao reconectar com o painel aberto (ou ao reabri-lo), ele verifica a conta antes
de transmitir, reserva e reutiliza o mesmo ID do arquivo em novas tentativas.
Desconectar ou trocar de conta não transfere alterações. Nada roda com o
navegador fechado; reabra Viagens para enviar a fila.

Se outro dispositivo editar a mesma revisão, os dois ramos aparecem juntos
em um único cartão. Não há escolha nem substituição automática da versão.
Teste com dados fictícios: editar offline, fechar/reabrir, reconectar, abrir
no outro cliente e verificar um cartão. Depois editar nos dois clientes
desconectados e consultar ambos após reconectar; os dois textos devem aparecer
no mesmo cartão com aviso de conflito. Casal segue desativado.
