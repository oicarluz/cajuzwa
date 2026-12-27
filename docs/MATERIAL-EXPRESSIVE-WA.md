# CarluzWA — Material 3 Expressive

0.1.132: base visual e primeira passagem de Conversas. Mantém os mesmos dados, rotas, perfis, etiquetas, gestos, FABs e módulos da 0.1.131. Não altera extensão, Google Drive, notificações ou motor de mensagens.

- MaterialExpressiveTheme já disponível na dependência existente; direção de movimento Expressive, tipografia normal para títulos principais, escala de formas e superfícies tonais. Claro sálvia/mint e escuro tonal; sete cores continuam disponíveis, com modos claro/escuro/sistema.
- Navegação compacta com indicador sólido no lugar da lente ótica; preserva seleção, deslize, edição de abas e contadores. Pílulas e FABs têm superfícies de tema. Conversas usam cartões conectados, balões agrupados, compositor e ações de chamada tonais.
- Agenda, Finanças, Anotações, Viagens, Feed e Perfil recebem os componentes e papéis comuns. As cores semânticas financeiras e cores intencionais de notas/calendários são preservadas.
- Validação: contraste das 14 variantes e compatibilidade do tema, testes de navegação e regressões existentes. A instalação física e revisão individual das telas em claro/escuro permanecem necessárias; esta versão não implica homologação de todos os detalhes específicos de cada módulo.

Referência: https://developer.android.com/develop/ui/compose/designsystems/material3

## 0.1.133 — composição das conversas

- A referência de Carluz orienta o formato real: segmento ativo sólido com visto, segmentos vizinhos de cantos internos curtos, menu ao lado do perfil, lista em cartões conectados e badges sólidos. As etiquetas e destinos reais do app continuam presentes, incluindo Trancadas. O FAB de busca e a navegação dos módulos permanecem.
- Conversa aberta: barra sólida, chamadas conectadas, campo de mensagem tonal, anexar/câmera à esquerda, voz/enviar realçado à direita; o campo continua expandindo com rascunhos, respostas e teclado. Mantidos os callbacks originais, toque longo de vídeo/agendamento, reações, menus e histórico. O fundo sem papel de parede personalizado fica tonal e liso; fotos/presets escolhidos não são apagados.
- A captura Robolectric/Roborazzi usa dados fictícios e componentes de produção, em pt-BR, claro/escuro e fonte aumentada. Ela é uma composição de teste, não captura de uma conta real ou prova do comportamento do teclado no Samsung.

A revisão das capturas da versão anterior confirmou que o ajuste legado podia manter o anexo dentro do campo. A nova composição prevalece também nas atualizações. Metadados de texto em linha própria, marcador de não lidas e data tonais sem faixa pesada, espaçamento entre grupos, nomes de grupo legíveis em claro/escuro, FAB sem sombra pesada. A ordem original dos destinos e das etiquetas foi preservada; a faixa só rola depois de ser medida.
