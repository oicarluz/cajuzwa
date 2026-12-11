# CAJUZ WA — substituir etiquetas locais por etiquetas sincronizadas

## Requisito revisado
Usar as etiquetas/listas personalizadas reais da conta do WhatsApp, sem exigir duplicação manual. CAJUZ acrescenta regras locais de visibilidade na Entrada. Nomes, identificadores, cores, ordem e associações originais pertencem à conta; políticas de Entrada pertencem ao CAJUZ.

## Evidência técnica
A revisão do Cargo.toml confirma whatsapp-rust fixado em d1e0791fa3722f9d1664cefc4b0d51beef104aa0. Nessa revisão, src/features/labels.rs expõe client.labels().guard(), GuardedLabels.view(), rebuild_if_uninitialized(), write_label(), add_chat_label(), remove_chat_label(), apply_chat_labels(). wacore/src/types/labels.rs define ChatLabelsView, ChatLabelMembership e estados Uninitialized, Partial e Synced. A leitura materializada não garante atualização instantânea; a sincronização incremental e a reconstrução de baseline devem ser verificadas. A projeção documentada é de etiquetas/listas personalizadas; etiquetas Business predefinidas e de mensagens precisam de teste específico, sem presumir suporte idêntico.
Fonte: https://github.com/hanzalaramz/whatsapp-rust/blob/d1e0791fa3722f9d1664cefc4b0d51beef104aa0/src/features/labels.rs
Fonte: https://github.com/hanzalaramz/whatsapp-rust/blob/d1e0791fa3722f9d1664cefc4b0d51beef104aa0/wacore/src/types/labels.rs

## Implementação por fases (prioridade após localização, antes de automação de pendências)
1. Ponte Rust/JNI somente leitura, com resultado tipado, conta e geração de sessão; leitura e reconstrução somente se não inicializada. Diferenciar falha, parcial e vazio confirmado. Não esconder conversas por dados incompletos.
2. Projeção de etiquetas reais e membros, reconciliada por ID remoto e JID canônico; apresentar origem/situação de sincronização. Configuração por (accountId, remoteLabelId), armazenada localmente; padrão inicial conservador Sempre exibir.
3. Editor de visibilidade separado do editor de etiqueta: Sempre, Não lidas, Nunca; depois retorno por nova mensagem até responder ou resolver. Aplicar precedência mais restritiva em múltiplas etiquetas; preservar acesso em Todas, busca e etiqueta, respeitar bloqueio/arquivamento. Não modificar confirmações de leitura ou notificações para simular visibilidade.
4. Migração das listas antigas: preservar backup e disponibilizar vinculação manual a uma etiqueta real por ID com confirmação. Não criar, renomear, excluir nem associar etiquetas remotas automaticamente; não igualar listas por nome.
5. Após validar leitura real, permitir operações de criação/edição e associação com GuardedLabels, confirmar resultado, reconciliar antes de repetir. Preservar metadados; não gerar ID que colida; respeitar imutabilidade, desconexões, troca de conta e resultados incertos.
6. Homologação com conta de teste: criar etiqueta no WhatsApp, verificar importação, associação e remoção, renomear sem perder configuração CAJUZ, receber mensagem, abrir, responder, trocar de conta, reconectar, reiniciar, validar modo offline e proteção de conversas bloqueadas. Validar WhatsApp Business e listas personalizadas do WhatsApp comum separadamente.

## Critério de aceite
A mesma etiqueta já existente no WhatsApp aparece sem recriação no CAJUZ, com suas conversas, e o usuário pode configurar sua visibilidade na Entrada sem alterar a organização do WhatsApp oficial. Não considerar entregue antes de teste de sincronização com sessão real.

## Execução 0.1.8 — etapa 1

Ponte Rust/JNI somente leitura e prévia de etiquetas no gerenciador. A sessão exige diretório da conta esperada, autenticação e geração válida; reconstrução apenas sem baseline, timeout de 20 s. Dados parciais/erros não são apresentados como coleção vazia. Prévia não persiste nem modifica etiqueta, membro ou regras de Entrada; contadores limitados a conversas visíveis. Próxima etapa: homologação da leitura e política por identificador remoto.

## Execução 0.1.8.1 — etapa 2

Projeção opcional das etiquetas verificadas na tela inicial e filtro Entrada, com políticas locais por ID remoto, conta e identidade vinculada. Padrão Sempre; Não lidas preserva a regra de pendência manual já existente; Nunca tem precedência. Listas antigas continuam armazenadas separadamente; não se misturam às etiquetas reais no modo ativo. Ativação e atualização manuais por sessão (não há sincronização contínua). Sem conexão, dados remotos não devem ocultar conversas; falha de leitura invalida projeção. Nenhuma gravação de etiquetas/membros no WhatsApp. Cores remotas ainda não são renderizadas; fase posterior. Homologação e compilação pendentes.

## 0.1.8.2 — correção visual a partir do print da 0.1.7

Entrada e Todas ficam fixas; somente etiquetas rolam horizontalmente. Pendências, gerenciamento, criação local e filtros secundários passam para menu compacto. Toque na etiqueta seleciona; toque prolongado abre editor, sem abrir editor ao tocar novamente. Criação de lista local não aparece no modo de etiquetas sincronizadas. Compilação e teste visual em tela estreita e DeX pendentes.

## 0.1.8.3 — simplificação solicitada pelo usuário

Somente Entrada fica fixa na barra, seguida de etiquetas com rolagem. Todas continua disponível no menu de filtros para consulta sem restrições de etiquetas; mantém as demais regras de segurança. Não altera a lógica de visibilidade, somente a apresentação. Compilação e homologação pendentes.

## 0.1.8.4 — atualização automática

O modo de etiquetas reais passa a ser persistido por conta e identidade após Aplicar etiquetas. Releitura automática da projeção local verificada a cada 15 s com ViewModel ativo e conectado; a biblioteca continua responsável pelo recebimento das alterações remotas. Não força reconstrução de baseline durante a atualização automática; somente leitura explícita pode reconstruir. Leituras serializadas; resultados de conta, identidade, geração ou revisão de políticas antigas descartados. Dados incompletos e desconexão suspendem regras, sem apagar políticas. Etiqueta removida deixa de filtrar e seleção correspondente retorna à Entrada. Retorno às listas locais desativa a atualização automática. Não há gravações remotas. Homologação real pendente.

## 0.1.8.5 — segurança de aplicação de políticas

Ao salvar políticas no editor, não reaplicar membros da prévia possivelmente antiga. A Entrada permanece sem filtros remotos até a próxima leitura verificada; as políticas locais continuam persistidas por conta e identidade. Estados do editor são reiniciados quando a identidade vinculada muda. Nenhuma alteração no protocolo ou gravação remota.

### Roteiro obrigatório de homologação (conta de teste)

- Criar duas listas no WhatsApp oficial, incluindo nomes iguais se permitido; confirmar IDs distintos e membros no CAJUZ.
- Com o editor aberto no CAJUZ, remover uma conversa de uma etiqueta no WhatsApp oficial; salvar uma regra restritiva no CAJUZ. A associação antiga não deve voltar a esconder a conversa após salvar.
- Validar Sempre, Não lidas e Nunca; abrir a conversa pela etiqueta e pelo filtro Todas; verificar que busca, arquivamento e bloqueio preservam suas regras.
- Renomear ou excluir a etiqueta no WhatsApp oficial; confirmar atualização sem perder a política de uma etiqueta renomeada.
- Desconectar, alternar conta, revincular outra identidade e reiniciar. Nenhuma política de uma identidade anterior deve afetar outra.
- Testar separadamente WhatsApp pessoal e Business. Registrar versão, tipo de conta, resultado e captura sem dados pessoais.

Não liberar criação, edição ou associação remota antes de homologar os casos acima.

## P0 #12 — 0.1.9, ciclo de atenção

Motor puro em InboxAttention.kt, sem dependência de unreadCount. Mantém compatibilidade dos valores armazenados ALWAYS/NEVER/UNREAD, com UNREAD passando a significar retorno por mensagem nova quando integrado. Testes de atribuição, recebimento, leitura neutra, resposta, resolução, duplicatas, snapshot parcial e precedência. Próximo: persistência por conta/identidade, canonização de estado quando aliases mudarem, integrar evento novo confirmado e envio confirmado, reconciliar baseline usando relógio da mensagem e validar unidade temporal, integrar filtro e textos. Não publicar apenas o motor isolado.

### Integração inicial do ciclo

Persistência por conta e identidade, reconciliação apenas de snapshots SYNCED, evento novo recebido após inserção inédita e fora de histórico, encerramento após envio confirmado no outbox ou Resolver. Os filtros de etiquetas reais passam a consultar a atenção persistida. Listas locais ainda mantêm comportamento legado. Pendências: casos de mensagem no intervalo anterior à primeira reconciliação, envios fora do outbox/dispositivo oficial, precisão de timestamps, mudanças de alias, testes de persistência e integração, interface e CI. Não publicar ainda.

### Interface e CI 0.1.9

Duas opções dependentes no editor de etiquetas reais; valores legados preservados. Recursos pt-BR e inglês. Teste de regressão do filtro real independente de unreadCount. Normalização temporal em segundos para mensagens aceitas no mesmo segundo da atribuição; histórico e duplicatas devem ser rejeitados na origem. Se o estado local estiver indisponível, exibir conversa por segurança. CI experimental, não integrar antes de revisar a janela entre a alteração remota e sua primeira observação, envios fora do outbox e homologação real.

### Revisão de eventos 0.1.9

Mensagens próprias inéditas, confirmadas e recebidas ao vivo de outro dispositivo também encerram a atenção; não usar histórico, falha, envio local ou pendente. Resposta antiga em fila usa o timestamp original para não fechar uma pendência mais nova. Testes de serialização, identidade e elegibilidade do evento adicionados. Evitar exibir regras legadas durante restauração do modo remoto. A sincronização ainda observa associações com atraso potencial de 15 s; mensagem recebida antes de detectar a associação não é garantidamente reconhecida como posterior. Homologação real e validação de eventos do dispositivo oficial continuam obrigatórias.
