# Carluz Social — armazenamento pessoal v1

Regra de produto atualizada em 27/12: tudo permanece pessoal. Social é um espaço para organizar fotos, vídeos e documentos no próprio Drive; nenhum convidado, publicação para terceiros, colaboração ou compartilhamento automático. A futura grade/feed pessoal não altera o Feed de canais e status WhatsApp. O nome permanece Social, sem acoplar a estrutura a Família.

## Contrato
- Conta Google verificada e vinculada ao perfil WhatsApp; autorização incremental exclusiva `drive.file`, sem escopo global. Os módulos existentes continuam em seus próprios escopos e dados. Usar pasta normal proprietária, criada explicitamente no Meu Drive; o espaço `appDataFolder` dos outros módulos fica intocado.
- Marcadores appProperties `carluzSocialSchema=1`, `carluzSocialCircle=<UUID v4>`, `carluzSocialKind=circle|asset`; identidade = ID Drive + UUID. Arquivos nomeados e adicionados explicitamente, sem autoimportação ou publicação. Nome não é identidade.
- Fail closed: pasta e arquivo devem pertencer ao usuário autenticado (`ownedByMe`), possuir uma única permissão ativa `type=user,role=owner` e o mesmo ID do proprietário da raiz. A ACL deve ser lida integralmente. Não mostrar, mover, alterar ou publicar espaço/arquivo compartilhado, shortcut, fora da pasta ou sem marcador. Não cancelar permissões existentes automaticamente. Sem ação de compartilhar/gerenciar convidados.
- Criar mediante confirmação; reserva ID Drive para retry e verifica ID, nome, marcador, ACL. Upload de até 32 MiB através do seletor, confirmado pelo usuário: repetir com mesmo ID e verificar tamanho + SHA-256 remoto; resposta perdida não cria cópia. O arquivo abre no Google Drive oficial após nova checagem de permissão. Não guardar tokens em URLs ou pastas. Limite de vídeo maior, visualização nativa e perfil/grid de mídia pessoal são próximas etapas.
- Revalidar conta e ACL na abertura/refresh, limpar lista em erro/conta trocada; não publicar dados pessoais em logs. Android e Web devem usar o mesmo contrato; nenhum VPS ou conta de serviço necessária. Acesso em tempo real fora do app e gravações offline não foram implementados.
 
## Homologação
1. Android: Entrada → Feed → ícone Social. Web: Social no menu superior. Autorize somente arquivos do Social. Criar espaço, selecionar arquivo de teste, enviar com confirmação e conferir no outro cliente com a mesma conta. Nenhum dado real alterado durante CI.
2. Testar segunda conta: mesmo nome de espaço não inclui nem revela os arquivos do primeiro usuário. Testar ACL adicional (inclusive leitor): pasta e/ou arquivo devem sair da visualização sem alterar ACL real. Testar perda de resposta, retry, 401/403 e conta alterada.
3. Só depois evoluir grade/feed cronológico pessoal, thumbnails e reprodução no app. Não introduzir compartilhamento sem nova solicitação.

Referências: https://developers.google.com/workspace/drive/api/guides/api-specific-auth ; https://developers.google.com/workspace/drive/api/guides/manage-sharing .
