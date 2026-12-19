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
