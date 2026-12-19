# CajuzWA + CajuzWeb — aceite conjunto (piloto)

Base Android: 0.1.78, branch feature/carluz-google-pilot. Extensão de referência: 0.16.1, DRIVE-CONTRATO.md. Uma conta Google por perfil. Nunca reutilizar caches, tokens ou filas de outra identidade sub.

## 0.1.79: Gmail leitura
- Fios reais de Gmail (threads.list/get); até 40 fios recentes por pasta, leitura HTML pelo sanitizador já existente, sem imagens remotas.
- Cursor historyId em memória por conta e pasta: cursor anterior ao snapshot inicial, leitura paginada de history, somente metadados de fios alterados ou novos na janela; fallback snapshot se cursor expirado/incompleto. Tela E-mail ativa consulta a cada 20 s (60 s após erro), sem promessa de push ou segundo plano quando encerrada.
- Ainda somente gmail.readonly. Ações Gmail, drafts, anexos do Gmail, busca avançada, cursor durável e paginação de fios antigos permanecem pendentes. Não confundir com ações IMAP existentes.

## Contrato Drive v1
- Mesmo projeto OAuth, drive.appdata, appDataFolder, arquivo imutável por opId UUID; file ID reservado não é opId. Mesmo opId com conteúdo diferente é erro; retries com o mesmo file ID, verificar conteúdo no 409. Pais são opIds, concorrência conserva todos os heads, tombstones e resolução explícita. Posicionamento por position e entityId, manter entityId ao mover cartão. Validar com os dois clientes OAuth reais, sem assumir que appDataFolder é compartilhado.

## Próximos critérios obrigatórios (Work + Sage)
1. Gmail: solicitar gmail.modify com consentimento Google; rascunho nativo Gmail salvo no celular e retomado na extensão, mesma draftId; arquivar fio no Android e sair da Entrada no navegador, retorno inverso. Responder no threadId com In-Reply-To/References; não repetir envio incerto.
2. Calendar: evento criado no Android, edição na extensão, edição inversa, série vs ocorrência, conflito ETag sem perda; medir sincronização incremental por agenda.
3. Drive: criar cartão de teste no Android, mover no navegador e voltar; conflito offline e retry após perda de resposta; preservar todas as versões. Testar operação fictícia nos dois sentidos com opId igual.
4. Conta B: não deve acessar rascunhos, eventos, opIds ou fila local da conta A; repetir as ações em B com dados fictícios próprios.
5. Meta de 30 s com ambos ativos. Registrar tempos e resultados reais, sem endereços, textos, IDs reais ou credenciais. Não marcar aceite com testes unitários ou build apenas.

Sem dependência de WordPress ou VPS para os módulos Google. Sem mudança do motor WhatsApp ou assets.
