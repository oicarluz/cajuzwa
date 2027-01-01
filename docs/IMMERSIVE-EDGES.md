# Carluz WA 0.1.182 — bordas imersivas

- O desfoque progressivo usa o backdrop já integrado ao app, com tonalidade discreta da cor de destaque, apenas no cabeçalho até a barra de status e na faixa de navegação do Android.
- O conteúdo rolável permanece inteiro; o espaçamento de segurança fica dentro da lista. Cabeçalho, controles fixos, área de digitação e ações continuam nítidos, sem borda colorida lateral.
- Conversas, detalhes do contato, listas do início, feed, Agenda/Kanban, Notas, Finanças, Ajustes e editores em tela cheia usam o padrão. Painéis modais curtos e autenticação mantêm isolamento de janela e insets próprios.
- Modo suave ou sem RenderEffect usa gradiente tonal leve, sem captura adicional. O teclado não recebe efeito de navegação. O efeito nunca remove FLAG_SECURE.
- Testar no Samsung com Android em navegação de três botões e gestos, nos temas claro/escuro, todas as cores, rolagem longa, contatos, editores, IME, navegação, abas e bloqueio. Capturas Robolectric validam layout e fallback; não comprovam o desfoque de GPU real.
- Não há alteração de protocolo, sincronização, dados financeiros ou credenciais.
