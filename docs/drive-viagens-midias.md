# Anexos de Viagens privadas

Uma mídia imutável por arquivo no Google Drive **da conta ativa**, no espaço `appDataFolder`. Metadados Drive: `mimeType=application/json`, pai `appDataFolder`, nome aparado (máx. 160 unidades UTF-16), e exatamente estas appProperties emitidas pelos clientes:

| Campo | Valor |
| --- | --- |
| carluzSchema | travel-media-1 |
| tripId / attachmentId | UUID minúsculo da viagem / do anexo |
| targetKind | stop ou activity |
| targetId | UUID da parada ou atividade; origin/destination também válidos para stop |
| mime | image/jpeg, image/png, image/webp ou application/pdf, detectado pela assinatura dos bytes |
| bytes | decimal, 12 a 4.194.304 |
| sha256 | soma dos bytes, hex minúsculo |

A mídia Drive é JSON com exatamente `{schema:1,attachmentId,sha256,base64}` (Base64 padrão, com padding). A lista usa campos Drive de metadados, sem obter conteúdo. Abrir ou guardar offline verifica ID do anexo, tamanho, tipo e SHA-256 antes de entregar bytes. Não é usado link público nem renderer HTML. Android abre PDF explicitamente por FileProvider, em um visualizador escolhido pelo aparelho. Web oferece PDF via download local, sem carregar página pública. JPG/PNG/WebP têm prévia; Android limita tamanho decodificado da imagem.

A fila local usa chave de perfil/conta/trip. Android armazena no armazenamento sandbox sem backup; Web utiliza IndexedDB da extensão. O ID do Drive reservado é gravado antes do upload. Se o envio tiver resposta perdida ou 409, a operação é reconhecida somente se arquivo, escopo, metadados e conteúdo conferirem; nunca duplica anexo. Remota ausente não apaga conteúdo local. O fluxo não habilita compartilhamento Casal nem grava em outra conta.

## Pontos de conexão
- Android: `TravelMedia.kt` em domain/google, `CajuzTravelMediaDialog.kt` em ui/screens, recursos en/pt-BR em res. O diálogo recebe trip ID e lista `TravelMediaTarget(kind,id,label)` a partir das paradas/atividades válidas. O botão fica no cartão da viagem. Para sincronizar também com o diálogo fechado, execute `TravelMediaRepository(...).sync(tripId, remote, pendingOnly=true)` por roteiro acessível, usando proteção de conta e dispatcher de IO; sem pendências há zero chamadas Drive.
- Web: `google-travel-media.mjs` e `google-trip-media-view.mjs`. Instancie `tripMediaView({root:shell,api,account})` no painel e use `open(op,[{kind,id,label}])`, `accessible(ids)` e `drain(ids)` com o conjunto de roteiros acessíveis. O selector, drop, visualização e pin vivem somente dentro da extensão. Sem pendências, dreno só consulta o armazenamento local.
- Fotos devem ser feitas pelo app Câmera do Android e depois selecionadas pelo botão de anexar; este patch não pede permissão de câmera nem captura diretamente.
- Não há exclusão de anexo, migração de privado a Casal ou galeria pública neste recorte. O armazenamento local só é confirmado como “No Drive” após confirmação remota.

`node verify-travel-media.mjs`: fachada Drive simulada e store injetado. Exercita MIME, gravação offline, reabertura, destino parada/atividade, reconexão/idempotência, hash incompleto, leitura/pin offline, segregação de conta e dreno sem rede quando vazio. O teste Android `TravelMediaTest` valida conteúdo, metadados local/remoto, escopo e tipos, a executar no CI. Não foram usados dados reais. Drive/Edge/Android reais ainda precisam homologação.
