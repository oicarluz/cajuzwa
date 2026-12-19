# Carluz Web 0.17.12

Menu compacto e WhatsApp em tela inteira, com o tema claro ou escuro do próprio
WhatsApp. O rodapé fica reservado ao Perfil. Ao voltar para o WhatsApp, a
extensão tenta restaurar o foco anterior sem interromper o rascunho. No modo compacto, passe o mouse para ver o nome dos ícones.

## Migração para quem ainda usa 0.6.0 ou anterior

As versões 0.1–0.6 foram carregadas sem um ID fixo. A partir da 0.7.0, o Carluz tem identidade
permanente para que cópias extraídas em pastas diferentes não recebam IDs
diferentes. Os cartões antigos não somem sozinhos.

1. Abra chrome://extensions (ou edge://extensions).
2. Remova os cartões Carluz Desktop antigos, identificados pela versão 0.6.0
   ou inferior. Isso não desvincula o WhatsApp Web.
3. Extraia este ZIP em uma pasta fixa e carregue a pasta `carluz-desktop`
   uma única vez, usando **Carregar sem compactação**.
4. Recarregue o WhatsApp Web.

## Próximas atualizações

Substitua os arquivos dentro da mesma pasta e clique em **Recarregar** no
mesmo cartão. Não desinstale a extensão: isso pode apagar dados locais.
Depois recarregue a página do WhatsApp Web. Preserve o campo público `key` do manifest.json conforme
IDENTIDADE.md. Esta extensão não é atualizada automaticamente pelo navegador.

Calendário usa o Google Calendar; Anotações e Kanban usam o Drive.

Em Anotações, a galeria mostra cartões coloridos em seções Fixadas e Outras
anotações. A busca e a criação ficam no topo. Ao abrir uma nota, o editor
aparece à direita (em telas estreitas, ocupa o espaço da galeria). Fechar
o editor retorna à galeria; as alterações são salvas automaticamente no
dispositivo e sincronizadas com o Drive ao reconectar. Use o lápis para
editar o texto e o botão de prévia para voltar à visualização formatada,
incluindo checklists interativos. A paleta existente e o contrato Drive
schema 1 são preservados para compatibilidade com o Android.

### 0.17.10 — Viagens (experimental)

- O botão Viagens na dock abre o espaço Privado: cadastro por nome, origem e destino.
- As viagens ficam na conta Google privada conectada, em operações separadas das Anotações e do Kanban. Não há compartilhamento neste piloto; Casal está indisponível.
- Para testar a integração, use o mesmo projeto Google e a mesma conta no Android e no Edge. Crie uma viagem fictícia; o segundo cliente deve mostrá-la uma vez. Uma conta diferente não deve vê-la.
- A autorização Google/Edge depende do cadastro preexistente para o ID permanente e permanece sem validação real neste pacote.

### 0.17.9 — Barra de Conversas
- Etiquetas nativas e personalizadas encaminham a ativação ao controle
  atual do WhatsApp, inclusive após substituição da lista, com estado
  selecionado sincronizado quando exposto pelo cliente.
- Atalhos de navegação com ícone e texto; etiquetas e atalhos centralizados
  em uma linha, com rolagem horizontal e duas linhas em telas estreitas.
- Etiquetas indisponíveis no cliente WhatsApp continuam identificadas como
  indisponíveis (não são filtros locais inventados).
- Anotações 0.17.8, Agenda, Kanban, permissões OAuth e identidade preservados.
- Testes locais com controles simulados; interação real depende de homologação
  com o WhatsApp Web.

### 0.17.8 — Galeria de Anotações
- Nova composição inspirada no mockup aprovado: cartões, papel de edição,
  cabeçalho e dock de vidro com contraste entre superfícies.
- Pesquisa por título/conteúdo, fixação, cores, exportação, exclusão com
  confirmação, prévia formatada e sincronização existentes.
- Layout responsivo e tratamento dos temas claro/escuro.
- Calendário, Kanban e Conversas não foram redesenhados nesta versão.
- Validação local: sintaxe de todos os scripts e teste com DOM simulado;
  a renderização e o OAuth real no Chrome/Edge ainda precisam de homologação.

A extensão não usa o antigo servidor nem envia as mensagens ou a sessão do WhatsApp para ele.

Quando identificados na barra original, o perfil do próprio usuário aparece
no rodapé do Carluz e Mídias entra no menu do WhatsApp. São atalhos para os
mesmos controles nativos. A foto é exibida no navegador e não é enviada ao Carluz.
Se a barra não for reconhecida, o WhatsApp conserva seus controles originais.

Os filtros da lista de conversas ganham Liquid Glass. O realce desliza quando
o WhatsApp informa qual filtro está ativo. Os filtros e atalhos continuam nativos;
quando a barra não pode ser reconhecida com segurança, o visual original é mantido.

O menu segue a hierarquia do Cajuz: marca no topo, seções com ícones e setas,
subitens recuados, destaque na seção ativa e Perfil no rodapé. Foram mantidos
somente os módulos pessoais já disponíveis no Carluz Desktop.

A Agenda abre como telas opacas. A conversa não fica visível nem
interativa por baixo; ao voltar para WhatsApp, a aba e o rascunho continuam abertos.

Menu pessoal: Agenda (Calendário e Kanban), Anotações, Social e WhatsApp. Social agrupa
Publicações, Programadas e Desempenho. Não usa contas do antigo sistema escolar.

O módulo E-mail foi retirado sem alterar mensagens nem rascunhos no Gmail.
Rascunhos que já tiveram o salvamento confirmado continuam no Gmail. Se houver
um texto ainda aberto e não salvo no antigo editor, salve-o antes de recarregar.

A lista e o chat não recebem mais as linhas de contorno da extensão. O
separador vertical nativo, quando identificado, fica visualmente discreto
sem remover sua área de interação.

Mídias ocupa toda a área à direita do menu. A ampliação preserva os controles
nativos de Mídias, Documentos e Links. Em Ligações e outras telas nativas
reconhecidas, a lista de conversas não fica aparecendo atrás do painel ativo.

Ao abrir o WhatsApp Web, o Carluz mostra primeiro a Agenda. O WhatsApp
carrega normalmente em segundo plano. O aviso mostra progresso real quando
a página fornece um valor, e fica indeterminado caso contrário. Quando o
WhatsApp estiver pronto, o aviso desaparece sem tirar você da Agenda. Se
precisar vincular, o aviso dá acesso ao QR original pelo botão Conectar.

Os atalhos nativos reconhecidos ficam dentro do submenu WhatsApp. A foto do
usuário abre Ajustes no rodapé; ali estão o perfil e as configurações quando
os controles nativos correspondentes estão disponíveis.

Na tela inicial das conversas, o painel sem conversa aberta mostra Hoje e os próximos
sete dias. Clique numa data para abri-la no calendário. Se a Agenda não estiver
conectada, o painel não inventa compromissos nem indica que não há eventos.
A conversa, as telas de navegação nativas e Mídias continuam separadas desse painel.

A estreita faixa original de Perfil e Mídias é recolhida depois que os
controles equivalentes foram encontrados. Quando o WhatsApp reserva uma coluna
no layout, a extensão zera somente a largura dessa coluna. Se não puder
reconhecer controles da faixa separada, a extensão deixa essa faixa acessível.

A versão 0.13.0 neutraliza os traços decorativos que cruzam o início da lista
de conversas, inclusive separadores renderizados como pseudo-elementos.
Não altera a área clicável dos divisores nem a de botões ou mensagens.

As pílulas seguem a ordem do Carluz WA. Entrada, Todas e Grupos acionam filtros
nativos; Comunidades abre o módulo do WhatsApp. Trancadas só abre a pasta já
disponível na interface oficial e não desbloqueia conversas. Instagram aparece
sem integração nesta versão. Etiquetas nativas preservam seus filtros; Mais
abre as opções nativas adicionais. Em versões não reconhecidas do WhatsApp,
a régua original é mantida.

O painel de Agenda e a lista de conversas não aparecem atrás da tela nativa
de configurações. A proteção vale também quando o cabeçalho de Ajustes mostra
o nome do usuário, em vez do título Configurações.

## 0.17.3

A barra superior reúne as pílulas do WhatsApp à esquerda e os submenus do módulo ativo em ícones à direita, junto do perfil. O menu lateral mantém só as seções principais. Calendário e Kanban ficam dentro de Agenda; a pílula Instagram foi retirada. Os filtros delegam aos controles nativos do WhatsApp e não leem conversas protegidas.

## 0.17.4

O menu principal vira uma Dock vertical de vidro, com ícones que crescem no hover, nomes no foco e um ponto na seção ativa. A animação respeita a preferência de movimento reduzido. Os submenus, o perfil e as etiquetas continuam no topo.

## 0.17.5

Dock flutuante horizontal e centralizada no rodapé, com vidro translúcido, reflexos e ampliação discreta. A conversa e o campo de mensagem terminam acima da Dock. A navegação superior permanece igual.

## 0.17.6

A Agenda e Anotações usam o mesmo cabeçalho. O Calendário distingue hoje da data selecionada e oferece uma ação de conexão quando necessário; as opções da conta Google conectada ficam agrupadas. Anotações mantém a lista ao lado do editor e o botão de criar junto da busca. No WhatsApp, o resumo sem conversa ocupa o painel direito e o filtro nativo de não lidas, inclusive com contador, é representado por Entrada. A Dock permanece no rodapé.

## 0.17.7

A Dock ocupa uma faixa exclusiva no rodapé. Etiquetas, atalhos e perfil dividem o topo. Quando um controle do WhatsApp não tem equivalente no Carluz, a barra original continua disponível.

Ajustes abre a tela nativa de configurações. O painel Hoje só aparece na tela de conversas sem uma conversa aberta. Calendário, Kanban e Anotações usam a mesma conexão configurada em Ajustes → Conta Google. A atualização dos escopos exige uma nova autorização da conta existente. A identidade da extensão e os dados locais são preservados ao atualizar na mesma pasta.

O Calendário lista as agendas da conta, inclusive compartilhadas e ocultas no Google. Agendas compartilhadas podem ser somente leitura, editáveis ou mostrar apenas disponibilidade, conforme as permissões da conta. Hoje exibe compromissos de hoje e dos próximos sete dias. Em Kanban, checklists e anexos por link ficam no texto sincronizado do cartão. O formato do Drive continua compatível com os registros existentes.

## 0.17.11

Em Viagens → Privado, use Editar para mudar o nome, a origem ou o destino
de uma viagem já sincronizada. A edição precisa de conexão e não cria outra
viagem. Se outro dispositivo mudou a versão aberta, o formulário avisa antes
de gravar e mantém os campos digitados. Se duas edições simultâneas já tiverem
sido gravadas, as duas versões aparecem no mesmo cartão, sem sobrescrever
uma à outra. Casal continua indisponível.

## 0.17.12 — Viagens offline

Em Viagens → Privado, edite uma viagem que já está disponível neste perfil,
mesmo sem conexão. O cartão fica “Aguardando sincronização” até o Drive
confirmar. A fila continua após fechar e reabrir, inclusive se o navegador
for reiniciado. Reconecte com Viagens aberto ou reabra o módulo. O navegador
fechado não sincroniza. Uma segunda conta não vê a fila da primeira, e
alterações simultâneas em dois aparelhos ficam juntas no mesmo cartão até
revisão. Casal continua indisponível.
