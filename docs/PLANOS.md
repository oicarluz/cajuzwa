# Planos do Carluz

## Agenda: ordem de evolução

A prioridade é poder confiar no calendário em qualquer aparelho. Primeiro, fazer o mesmo compromisso aparecer uma vez, na hora certa e no calendário certo. Depois, melhorar a navegação e ligar o Kanban à rotina.

**Divisão:** Muse executa a Agenda principal **no CarluzWA e no Carluz Web**, sempre em `muse/agenda`. Sage mantém a ordem de trabalho, revisa os commits, verifica regressões e coordena a integração e as versões. Carluz não precisa autorizar cada etapa; só entra quando faltar acesso, houver uma decisão de produto sem alternativa conservadora ou uma ação irreversível.

### Os dois clientes são uma entrega só

- **Android:** código em `app/`, a partir do APK 0.1.100.
- **Web:** extensão Carluz Web em `carluz-desktop/`, a partir da 0.17.12 já entregue. O ID, as permissões e a instalação existente continuam iguais.
- Antes de cada etapa, localize o fluxo nos **dois** clientes. Implemente o comportamento equivalente, usando a interface apropriada a cada tela. Se um lado já cumpre o critério, mostre a evidência em vez de modificar código só por simetria.
- A etapa só fica **concluída** com resultados separados para Android e Web e um percurso entre eles quando houver sincronização. Se um lado estiver bloqueado, use a outra plataforma para adiantamento, registre o que falta e mantenha a etapa em aberto. Nunca trate uma entrega de plataforma única como concluída.
- A extensão em `muse/agenda` é uma base de trabalho, não um ZIP novo para publicar. Sage integra as duas partes depois de revisar. Não dispare compilação nem substitua o Web da viagem por esta cópia.

### Ponto de partida verificado no código

- Android: já há tela de Agenda, Google Calendar, fontes iCal e testes de recorrência. A regra de eventos do dia na Entrada já tem código próprio, ligado às fontes locais configuradas. A paridade com os eventos Google ainda precisa ser comprovada.
- Web: já lista ocorrências do Google e tem edição da ocorrência ou da série. A criação chama `POST` sem enviar um ID de operação no corpo, enquanto o Android já usa um ID escolhido pelo cliente. Isso é uma diferença a testar quando a resposta se perde, não um bug confirmado em conta real.
- Testes e leitura de código não confirmam que a mesma conta já sincroniza corretamente entre Android, Edge e Google Calendar.

### Entregas pequenas, nesta ordem

1. **Confirmar o que quebra.** Montar uma lista curta de cenários com dados fictícios: evento único, série semanal, uma ocorrência movida, ocorrência cancelada, evento de dia inteiro e evento que cruza a meia-noite. Rodar no fluxo existente. Registrar o esperado e o observado, por cliente. Não reescrever o módulo sem reproduzir o problema.
2. **Criar e editar sem duplicar.** Devolver mensagem clara ao salvar, não repetir um envio só porque a resposta sumiu e preservar o rascunho quando a versão no Google mudou. Teste: criar no Android, abrir no Web, editar e reabrir nos dois com um único evento. Simular resposta perdida e atualização concorrente. [Controle de versões do Google Calendar](https://developers.google.com/workspace/calendar/api/guides/version-resources?hl=pt-br).
3. **Recorrência: separar ocorrência de série.** Tornar explícito “Só este evento” e “Toda a série”. Preservar regra, fuso e exceções existentes; não gerar eventos avulsos para imitar uma série. Teste: mover uma quinta-feira sem alterar as outras, cancelar uma ocorrência e, separadamente, editar a série. Adiar “Este e os próximos” até cobrir o corte da série sem perda de exceções. [Eventos recorrentes no Google Calendar](https://developers.google.com/workspace/calendar/api/guides/recurringevents?hl=pt-BR).
4. **Calendários e Entrada úteis no dia a dia.** Mostrar os calendários pessoais que o usuário habilitou e identificar cada fonte por cor e nome quando necessário. Tratar iCal como leitura; diagnosticar cada fonte separadamente sem expor links privados. Na Entrada de Conversas, pôr o evento do dia no fim da lista, até o término ou até a meia-noite local se não houver término. Aceite: a mesma ocorrência não aparece duas vezes quando vem de duas fontes reconhecidamente iguais; calendários privados de contas diferentes nunca se misturam.
5. **Navegação e conexão instável.** Agenda continua com **Calendário** e **Kanban**. Priorizar Hoje e a lista do dia no celular; no Web, dar espaço a semana e mês. Reusar o gesto de puxar para atualizar no Android, sem botão redundante. Manter a última leitura disponível quando a rede cair, com indicação de dados em cache; não fingir que um rascunho foi salvo no Google. Testar retorno do app, troca de conta, horário de verão e mudança de rede.
6. **Kanban no calendário, sem cópia.** Mostrar cartões com prazo numa camada própria, com cor distinta e link para o cartão original. Alterar prazo no cartão deve atualizar o calendário interno sem criar um compromisso Google automaticamente. Teste: mover o prazo no Web, ver a alteração no Android e verificar que não apareceu um evento extra no Google.

### Regra de trabalho

- Muse começa pela etapa 1, corrige o que estiver ao alcance e segue pelas etapas seguintes sem pedir um novo comando a cada conclusão. Um bloqueio em conta real não impede testes fictícios nem o trabalho independente. Cada mudança pequena tem seu próprio commit; ao concluir uma etapa, atualizar este arquivo com hashes, cenário e resultado separados por cliente, evidência da ida e volta, e pendências.
- Trabalhar só em `muse/agenda`. Não dar merge, não alterar workflows, não disparar GitHub Actions e não compilar APK. Nada de puxar Viagens, dock, autenticação Google, e-mail ou código da escola para o escopo.
- Usar uma conta por pessoa e manter calendários pessoais separados. Nenhuma integração, convite, envio ou alteração em dados reais sem autorização. Não apresentar simulação como teste em aparelho ou conta Google.
- Sage revê as diffs e roda o roteiro de aceitação antes de promover uma mudança. A compilação de Viagens das **05h de Aracaju** é independente e não leva alterações do Muse.
- Um resumo de entrega deve responder em poucas linhas: o que mudou, como reproduzir o teste e o que não foi validado.

### Antes de cada rodada e antes de encerrar

1. Atualize a referência da branch (`git fetch origin muse/agenda`) e leia o `docs/PLANOS.md` que está no GitHub, não só a cópia do primeiro prompt. Não descarte mudanças locais para fazer essa conferência.
2. Compare o plano atualizado com os commits e os testes já feitos. Procure instruções adicionadas depois da sua última leitura, itens que ficaram sem evidência e etapas que você pulou. Se uma regra mudou, siga a versão mais recente e ajuste o que estiver incompleto.
3. Trabalhe no próximo item executável sem pedir um novo comando ao Carluz. Se houver um bloqueio, registre o motivo, a evidência e o próximo passo e avance em outro item independente. Não marque um teste como concluído sem ter o resultado.
4. Antes de fechar a rodada, releia o plano remoto, confira o que sobrou e registre o último ponto validado, com hashes e testes. Preserve as alterações do Sage e do Carluz ao atualizar o registro.

### Fila ativa: próximas tarefas do Muse

1. **Fechar as etapas 1–3 antes de marcar pronto (Android e Web).** Simule perda de resposta no POST; no retry, um 409 só confirma o envio depois de consultar o evento pelo ID no mesmo calendário e comparar os campos enviados. Se não corresponder, preserve o rascunho e mostre o conflito. Cubra criação e edição de série e o movimento/cancelamento de uma única ocorrência, preservando exceções. Não reescreva uma regra de recorrência complexa sem validar a combinação resultante. Registre o que foi efetivamente testado em cada cliente.
2. **Na sequência, puxar a etapa 4 (Android e Web).** Seleção de calendários, cor por fonte e eventos do dia na Entrada, com mesmo horário e sem duplicar quando houver identidade comum. Use dados fictícios enquanto a conta real não puder ser testada.
3. **Depois, seguir etapas 5 e 6 em rodadas separadas.** Navegação e leitura offline primeiro; depois, prazos do Kanban visíveis no Calendário sem gravar cópias no Google.

Ao concluir uma rodada, registre a evidência dos dois clientes e puxe o próximo item já listado. Sage revisa os novos resultados e mantém a fila abastecida no GitHub. Não espere um novo comando do Carluz para avançar em itens já autorizados. Se a ferramenta pedir aprovação para uma escrita específica, respeite esse pedido e continue o trabalho que não depende dele.

### Registro

- **Pronto para começar:** diagnóstico e primeira correção da Agenda na branch `muse/agenda`.
- **Aguardando evidência:** sincronização real da mesma conta entre Android e Edge, isolamento de outra conta e tratamento de resposta perdida.
- **Etapas 1–3 em andamento (2026-12-19):** diagnóstico por cliente feito (matriz de cenários: único, série, ocorrência movida/cancelada, dia inteiro, cruza-meia-noite). Web: criação sem ID duplicava em resposta perdida, troca de frequência apagava o restante da RRULE/EXDATE e rótulos não separavam ocorrência de série — corrigido em `91b87f9061cdb62d1a5e79813f48202f233c4ba2` (ID de rascunho por formulário no POST, agenda travada após a 1ª tentativa, 409 na retentativa = já criado, frequência preserva o resto da regra, “só este evento” × “toda a série”). Android: editor fechava e perdia o rascunho em erro, retentativa duplicava e `recurringEventId` era descartado — modelo em `b16b54b0c64e46ea5b10cddc4d37c1fd565752d2`, editor/rascunho/409 em `0385ad4d2eb9c3d2495d72d74afef6214db4688e`. Testes executados: Web, Node sobre os helpers puros do arquivo commitado (`eventTimes` dia inteiro/com hora/inválido, `isOnDate` cruza-meia-noite e fim exclusivo, preservação de RRULE/EXDATE, formato do ID) — 10 asserções, todas passaram; `node --check` OK. Android: nenhum teste executado (sem JDK/Kotlin/Gradle nem clone local neste ambiente; só checagem estática de chaves/parênteses e consistência de `recurringEventId`/`saveError`/`GoogleApiError.status`). Não validado: conta real, ida e volta Android↔Web, resposta perdida real, mover ocorrência/editar série/criar recorrência/múltiplos calendários no Android. Etapas 1–3 seguem abertas até testar os dois lados e a sincronização.
- **Android mover ocorrência (2026-12-19):** editor de evento existente agora abre com início/fim próprios (fim de dia inteiro convertido do exclusivo) e sempre envia `start`/`end` no PATCH — numa ocorrência, o Google grava exceção só dela, sem tocar a série — em `52e3b2b361561d65b10c80eb9903fa936fbf2127`. Teste: só checagem estática (chaves/parênteses); sem compilação neste ambiente. Não validado: aparelho/conta real, ida e volta com o Web. Próximo executável: Android criar recorrência e editar série, múltiplos calendários; depois etapas 4–6.
