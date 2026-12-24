# Finanças — contrato do diário de movimentações, v1

Carluz Web 0.17.40 e candidato WA 0.1.112. Implementações de homologação; testar os dois clientes antes de usá-los como espelho integral. Não migrar nem regravar registros antigos.

## Armazenamento
Google Drive appDataFolder (a mesma autorização existente). Namespace separado `finance-ledger-1`, com appProperties.carluzSchema=finance-ledger-1 e appProperties.carluzOpId=opId. Cache Web por conta `carluzFinanceLedger1:<accountId>:<opId>`. Os nomes e dados dos namespaces finance-wallets-1, finance-categories-1, finance-1 continuam sem alterações. O WA antigo não lê o novo diário, por isso seus saldos não incluem estes registros; não apresentar paridade ou homologação real até testar ambos os clientes.

Operação JSON schema 1 no envelope existente: {schema:1,opId:UUID,entityId:UUID,kind,parents:[UUID],deleted:boolean,data:object|null}. IDs minúsculos, datas locais YYYY-MM-DD (2000–2099), ciclos YYYY-MM, centavos positivos em strings inteiras, título de 1–200 caracteres, categoria de 1–80. Revisões imutáveis, pais por opId, tombstone com data=null. Reservar ID do arquivo, preservar recuperação quando POST perde a resposta; GET+comparação semântica em 409. Não persistir as projeções como operações próprias.

| kind | data |
|---|---|
| financeTransfer | {from:UUID,to:UUID,day,cents,title} |
| financePayment | {bankId:UUID,cardId:UUID,cycle,day,cents,title} |
| financeInstallment | {cardId:UUID,day,firstCycle,count,cents,title,category}; count é string inteira 2–120; cents >= count |
| financeRecurring | {target:UUID,start,end,frequency,direction,cents,title,category}; end vazio permitido; frequency monthly/weekly/yearly, direction income/expense |
| financeConfirmation | {templateId:UUID,occurrence,target:UUID,day,direction,cents,title,category} |

Referências sempre usam entityId de bancos, cartões ou caixinhas do namespace existente; Pessoal e Empresa são visualizados juntos, não migram de carteira. Casal não aparece nem é incluído no saldo. Transferência aceita apenas dois alvos de caixa distintos. Pagamento usa banco, cartão e ciclo; não permite pagamento maior que o saldo conhecido em uma nova operação. Fecha/vence conforme dados do cartão. Não presumir pagamentos que não foram registrados.

## Projeção
- Transferência: duas pernas opostas vinculadas a **uma única entidade**. Somar no saldo de cada alvo, excluir de receitas e despesas; mostrar uma vez na visão consolidada. Da conta bancária para caixinha, saldo bancário diminui e saldo guardado aumenta; total interno não muda. Não fazer duas escritas independentes.
- Compra parcelada: total em centavos dividido em N parcelas, resto de centavos distribuído +1 nas primeiras parcelas; primeiro ciclo calculado no cadastro pela data de fechamento e armazenado em firstCycle. Ciclos subsequentes são firstCycle+i meses. Parcela sintética não é regravada; identificar por entityId e índice. Compra é compromisso no dia de aquisição, mesmo se parcela vence depois. Não reduzir caixa até pagamento.
- Fatura: total de compras menos estornos; pago = soma dos pagamentos efetivos no ciclo; restante=total-pago. Saldo do banco reduz pelo pagamento na data real, não se conta como compra por categoria. Fluxo de caixa inclui pagamentos efetivos. Em pagamentos concorrentes que excedam os registros, exibir crédito e solicitar conferência, não apagar nem ocultar valores. Limite estimado = limite cadastrado - soma dos saldos positivos das faturas de todos os ciclos, incluindo parcelas futuras das compras já realizadas. Não equivale ao limite informado por um banco real.
- Recorrência mensal: mesmo dia do mês, reduz para último dia se necessário (31/01→28 ou 29/02→31/03). Semanal usa +7 dias; anual repete mês/dia com ajuste bissexto. Ocorrências são *previstas*, nunca dinheiro real presumido. Confirmar uma ocorrência cuja data já chegou com registro explícito de data efetiva, mesmo alvo/categoria/valor. Não criar registros futuros automaticamente. Identidade lógica de confirmação = templateId|occurrence; réplicas idênticas contam uma vez; divergências bloqueiam o saldo e exigem resolução explícita. Encerrar regra preserva história anterior, não editar valor retroativamente. Cancelar série futura sem confirmações é permitido.
- Não reescrever base financeWallets ao criar dados do diário. Para cada dispositivo, aplicar o mesmo algoritmo de projeção no snapshot; conflitos incompletos ou vínculos ausentes devem bloquear a apresentação de saldo como confirmado.

## Regras de revisão
Revisão de entidade é verificada após puxar o Drive; a criação é uma operação pendente local e subsequentemente sincronizada. Validação de ligações, datas e centavos em ambos os clientes; não confiar apenas em inputs da interface. Desativar conta não apaga movimentos, pagamentos de cartões arquivados ainda podem ser registráveis por banco ativo. Não mudar compra parcelada quando houver pagamentos no cartão sem tratamento explícito. Em remoção de confirmações equivalentes duplicadas, retirar todas as revisões equivalentes; nunca excluir outros dados.

## Testes de referência
1. A com R$1.000 e B com R$500: transferir R$100 A→B mantém saldo consolidado R$1.500 e receita/despesa zero. Transferir mais R$200 A→reserva deixa bancos R$1.300, reserva R$200.
2. Cartão limite R$1.000, compra de R$100 em 3 parcelas: R$33,34 + R$33,33 + R$33,33, limite disponível estimado R$900. Pagar R$10 da primeira fatura deixa R$23,34 na fatura e R$910 de limite, reduz o caixa R$10.
3. Confirmar recorrência de R$50 duas vezes por dispositivos diferentes com o mesmo payload conta uma única vez; se a data efetiva divergir, não contar até resolver. Testar retorno de POST perdido/retry e isolamento de conta.
4. Testar ciclo de fechamento anterior/posterior, vencimento seguinte, fevereiro bissexto, fatura paga parcial/total, compras futuras, transferência entre PF/PJ e caixinha, bloqueio de vínculo arquivado/ausente.
5. Homologação real necessária: mesma conta Google em WA e Edge, operações fictícias nos dois sentidos, desconexão/reconexão, pagamentos, parcelas e recorrências, saldo idêntico nos dois clientes. Só após isso declarar sincronização real.

### Identidade visual de contas (WA 0.1.114)

Metadado opcional no nível da operação `financeBank` ou `financeCard`: `financeBrand` (string). Bancos: `none`, `nu`, `bb`, `caixa`, `mercado-pago`; cartões: `none`, `elo`, `mastercard`, `visa`. Não altera o payload `data`, o identificador, os valores ou os vínculos. Ausência permite identificação por título no WA; uma revisão anterior explícita é herdada pela ancestralidade (inclusive após edição no Web antigo). `none` explícito desativa a identificação. Web 0.17.40 aceita metadado adicional e preserva o histórico de operações, mas ainda não exibe/selecione essa marca.
