# CAJUZ WA — Plano de localização pt-BR

## Política de idioma

- Novas instalações: português brasileiro (`pt-BR`), inclusive em dispositivos configurados em outro idioma.
- Preservar preferências de idioma existentes, inclusive a opção de seguir o sistema; não é possível distinguir a antiga preferência automática de uma seleção consciente.
- Permitir escolha manual dos idiomas disponíveis.
- O idioma é global ao aplicativo, compartilhado entre contas. Não traduzir mensagens, nomes de contatos ou dados do usuário.

## Etapas

1. **0.1.5:** recursos iniciais pt-BR e seletor de idiomas.
2. **0.1.6:** padrão pt-BR aplicado à inicialização, configuração e fallback de preferências inválidas; testes da política de idioma; layout responsivo em duas colunas.
3. **0.1.7 (planejada):** inventariar textos faltantes; traduzir navegação, conversa, configuração, vinculação, permissões, chamadas, notificações, mensagens de erro, atalhos, plurais e acessibilidade. Revisar textos fixos no Kotlin e preservar marcadores de formatação.
4. **0.2.0:** exigir auditoria de cobertura e revisão em aparelho físico, incluindo DeX, telas pequenas, dark mode, formatação brasileira de data/hora, pluralização e truncamento.

## Critérios de aceitação

- Instalação limpa inicia em pt-BR sem intervenção.
- Idioma manual permanece após reinício, troca de conta e atualização.
- Todos os textos próprios do aplicativo aparecem em pt-BR ao escolher esse idioma; textos de terceiros e conteúdo do usuário permanecem originais.
- Recursos localizados conservam argumentos, plurais e semântica.
- Não alterar identificador Android, assinatura ou protocolo de comunicação.

A tradução atual é parcial. O layout desktop inicial terá duas colunas; a barra lateral independente de etiquetas permanece prevista para uma iteração posterior.

## Inventário de localização (11/12/2026)

Antes desta etapa: 155 de 2.147 recursos textuais traduzíveis localizados (strings e plurais; exclui translatable=false). Nesta etapa: 299 strings adicionais, com verificação de marcadores de formatação. Cobertura atual estimada: 454/2147 (21.1%). Não equivale à cobertura de telas nem à tradução completa. Restam 1693 recursos; validar plurais, recursos em outros XML e textos fixos em Kotlin.

### Lote 3 — contatos, chamadas e mensagens do sistema

+240 recursos localizados, total 694/2147 (32.3%). Foram verificadas chaves existentes, duplicações e marcadores de formatação. Ainda falta revisão visual e linguística em aparelho.

### Lote 4 — aparência e configurações avançadas

+220 recursos localizados, total 914/2147 (42.6%). Mantidas as ressalvas experimentais de vinculação e as distinções entre exclusão local e sincronizada. Revisão física pendente.

### Lote 5 — chamadas, mídias, câmera, enquetes e agendamentos

+240 recursos localizados, total 1154/2147 (53.7%). Chaves e parâmetros conferidos antes do commit; validação do pipeline e revisão em aparelho pendentes.

### Lote 6 — contas, contatos, comunidades, canais, diagnóstico e restauração

+189 recursos localizados, total 1343/2147 (62.6%). Conferência de chaves e parâmetros antes do commit. O aviso de Play Protect foi redigido de modo a não incentivar a desativação da proteção. Compilação e revisão física pendentes.

### Lote 7 — diálogos, status, cofre de mídia, figurinhas e controles por conversa

+225 recursos localizados, total 1568/2147 (73.0%). Marcadores de formatação conferidos, inclusive números decimais. Compilação e revisão física pendentes.

### Lote 8 — mensagens, inicialização, backups, localização, status e controles

+210 recursos localizados, total 1778/2147 (82.8%). Chaves e parâmetros conferidos. Compilação e revisão física pendentes.

### Lote 9 — sincronização, atualização, temas, áudio e filtros de chamadas

+150 recursos localizados; total 1928/2147 (89.8%). Chaves e marcadores conferidos; build e revisão física pendentes.

### Lote 10 — conclusão do inventário de strings e plurais

+219 recursos localizados, total 2147/2147 (100%). Inclui plurais, atualização, estilos, filtros, segurança, acessibilidade e chamadas. A cobertura integral é do inventário de recursos; textos fixos em Kotlin/Rust e telas físicas ainda devem ser auditados. Compilação final pendente.
