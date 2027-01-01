# Carluz WA 0.1.183 — Dock imersiva e descoberta

- Barra flutuante com o backdrop real já usado pelo chrome: uma cápsula de módulos e uma segunda superfície redonda para a lupa; sem faixa sólida.
- Um toque na lupa quando está fora do Feed leva ao Feed. Estando no Feed, um toque abre a busca global. Não existe janela de duplo toque ou atraso. Feed também continua acessível pelo gesto existente da tela de Conversas.
- O item ativo do dock conserva a animação de mola e o título, respeitando a redução de movimento e o modo somente ícones. A lupa indica o Feed ativo sem selecionar Conversas simultaneamente.
- As preferências existentes dos módulos continuam; a lupa fica presa ao lado, mas pode ser ocultada ou restaurada nas opções da barra. Se Conversas for ocultada, o Feed ainda pode abrir pela lupa. Busca inacessível durante bloqueio ou seleção de mensagens continua protegida.
- Modo suave ou hardware sem RenderEffect mantém a versão tonal com contraste. Nenhuma alteração de protocolo, armazenamento ou sincronização.
- Validação: testes de navegação, busca global, ocultação, dimensões da cápsula, claro/escuro e fonte grande; Samsung precisa confirmar efeito de GPU e interação física.

Correção após teste no Samsung da 0.1.182: os menus fixos superiores não pintam mais um retângulo de fundo. Só os controles individuais são opacos, com o conteúdo rolando entre e atrás deles. O modo suave antigo estava fixado em ON; o backdrop compartilhado imersivo agora pode usar RenderEffect em hardware MID/HIGH, sem liberar efeitos alheios nem exigir novo ajuste do usuário. O topo permanece totalmente desfocado até após o título e o gradiente se dissipa apenas na borda inferior. O fallback mantém legibilidade; testes de pixels confirmam ausência da faixa, e teste físico confirma o efeito GPU.
