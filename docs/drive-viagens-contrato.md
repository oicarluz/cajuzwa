# Carluz Viagens — contrato Drive 1

Viagens é pessoal. O Android e o Carluz Web reutilizam o Google do projeto Carluz e o escopo drive.appdata. Não há servidor próprio, compartilhamento, contas vinculadas a terceiros ou sincronização por nome/e-mail digitado.

- Espaço e pai: appDataFolder. appProperties.carluzSchema = travel-1.
- Identidade da operação: UUID minúsculo opId. Identidade da viagem: outro UUID minúsculo entityId, estável entre clientes. O ID do arquivo Drive não é nenhuma dessas identidades.
- Corpo: schema numérico 1, kind trip, parents (IDs da revisão), deleted booleano, data. Criação usa parents vazio e deleted false. data contém exatamente title, origin, destination como strings não vazias, aparadas, até 160 unidades UTF-16.
- Edição mantém entityId, gera novo opId e lista a revisão aberta como único parent. Atualize do Drive antes de editar. Se a revisão mudou ou existe mais de uma ponta, não sobrescreva. Exiba um item por viagem e preserve as versões concorrentes. Adie operações com ancestral ainda não carregado. Não grava paradas, datas ou fotos.
- Só processar registros do espaço de Viagens. Nunca ler Anotações ou Finanças como viagem. Deduplicar por opId; entradas divergentes com mesmo ID são falha de integridade.
- Clientes devem validar o vínculo Google antes de ler/enviar dados, sem mostrar conteúdo da conta anterior após troca/logout. Não confirmar sincronização se a operação está só no dispositivo.

## Aceite com dados fictícios

1. Em APK assinado, abrir barra inferior > Viagens, conectar a conta A e salvar "Viagem de teste", "Cidade A", "Cidade B". Confirmar que não se trata de uma gravação apenas no aparelho.
2. Abrir barra inferior > Viagens no Edge com a mesma conta A, confirmar os três campos, recarregar o Web e verificar que aparece uma única vez.
3. Trocar para a conta B: a viagem de A não aparece. Retornar à A: a viagem aparece uma única vez.
4. Não usar dados reais na primeira homologação. Teste simulado comprova o formato e o comportamento testado, não substitui a autorização do Drive real.

## Limite desta entrega
Entrada via botão próprio Viagens na barra ou dock inferior. O espaço Privado usa apenas a conta conectada. Não existe promoção automática de privado para compartilhado. Casal é um espaço futuro: não usa appDataFolder privado como se fosse compartilhável e não recebe lançamentos até passar teste com duas contas convidadas. Nenhum convite real é enviado pela homologação.

## Edição sem conexão no Android

- Com o Drive já vinculado ao perfil, é possível abrir uma viagem privada disponível neste aparelho, editar nome/origem/destino e salvar. A edição tem o mesmo entityId, novo opId e a revisão exibida como único pai. Não depende de token para gravar localmente.
- A fila persiste no diário criptografado específico do perfil e da identidade Google. Ao voltar à tela com rede validada e o Drive autorizado para a mesma conta, sincroniza automaticamente. Não envia de outra conta. Não é um serviço permanente em segundo plano.
- Uma edição posterior do mesmo aparelho pode referenciar outra edição pendente. O estado continua pendente até a revisão e sua cadeia ancestral serem confirmadas no Drive. O número de cartões não muda.
- Se o outro cliente editou a mesma revisão enquanto este estava offline, ambas permanecem no mesmo cartão como versões em conflito; não escolhe nem sobrescreve uma versão automaticamente.
- Aceite: com dados fictícios e a viagem já em cache, corte a rede, edite e salve, encerre/reabra o app ainda sem rede e confirme o valor pendente; reconecte usando o mesmo perfil e verifique uma única viagem no Web. Repita fazendo uma edição concorrente no Web enquanto o Android está offline e verifique as duas versões. Desligue o acesso ao Drive e confirme que o diário privado não aparece nem é enviado até reautorizar a mesma conta.

## Paradas do roteiro (Etapa 4)

Paradas ficam sob uma viagem selecionada no espaço Privado. Operações de paradas usam namespace separado `travel-stops-1` no `appDataFolder`, preservando compatibilidade com clientes que só conhecem `travel-1`. Envelope de schema 1, kind `tripStops`, entityId da viagem, opId UUID, parents vazio na primeira versão ou um UUID da versão que está sendo editada, deleted sempre false. Payload exatamente `{"stops":[{"id":"UUID","place":"Local"}]}`, ordenado, com IDs únicos e cada lugar aparado com 1–160 unidades UTF-16. Remover a única parada salva lista vazia. O limite local da operação é 262144 bytes UTF-8, não um número de paradas.

Adicionar, reordenar e remover são propostas de uma única revisão ao salvar. Uma revisão offline é armazenada no diário da conta atual; sincroniza quando o Drive volta e Viagens está aberta. Confirmação só quando a revisão e os ancestrais necessários estão no Drive. Formulário desatualizado é bloqueado sem substituir o rascunho. Versões concorrentes continuam separadas na mesma viagem; não há escolha automática. Não editar quando faltam ancestrais. Não há rotas por mapa, datas, hotéis, atividades ou fotos nesta etapa.

### Horário por trecho

Separado em `travel-timing-1`, tipo `tripTiming`, mesmo ID da viagem e dados
`{legs:[{from,to,departLocal,departOffset,arriveLocal,arriveOffset}]}`.
Cada trecho tem uma combinação única de IDs adjacentes, incluindo os marcadores
`origin` e `destination`. Data/hora local em `YYYY-MM-DDTHH:mm`, fuso fixo
independente por ponta, `±HH:mm` com minutos de 15 em 15, máximo absoluto
14:00, zero `+00:00`. Chegada deve ser posterior à saída em UTC. Em viagem
noturna, use a data seguinte na chegada. A ordem de paradas não altera IDs:
horários de trechos que deixaram de ser adjacentes são mantidos, mas ocultos.
Uma leitura do Drive é necessária antes da primeira edição offline; depois,
o cache do perfil conserva alterações, e versões divergentes continuam visíveis.
