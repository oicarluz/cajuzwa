# Auditoria de configurações do Carluz WA (0.1.163)

Análise estática dos 295 arquivos Kotlin de produção do app e dos controles expostos na tela Perfil/Ajustes, base 0.1.162. Não é uma homologação em telefone.

## Controle órfão confirmado

- **Anexo dentro do campo de mensagem** (`composerAttachInsideField`): a flag é lida/gravada na configuração, mas não é consumida pelo compositor flutuante nem por outra tela ativa. Removido o controle visual, preservado o campo serializado para compatibilidade de backups antigos.

## Controles redundantes (não confundir com funções órfãs)

- Conta já não precisa de categoria própria: conexões no editor Perfil; privacidade da conta dentro de Privacidade e segurança; associação de links e contatos do aparelho em Integrações Google/links. Contatos bloqueados continuam acessíveis em privacidade e busca global.
- Confirmações de leitura: o motor usa `!hideReadReceipts && !blueTicksAfterReply`, e a rotina de resposta usa `blueTicksAfterReply`. Um seletor com três comportamentos representa os estados efetivos; legado com ambas flags true continua após resposta até escolha explícita.
- Privacidade visual: o antigo switch duplo apenas gravava as mesmas duas flags de ocultar nomes/fotos. Um seletor de quatro opções conserva todas as combinações e as regras por conversa.
- Modos de chamada: o configurador já exibe todos os modos e a coexistência de toque. Removidas cópias da tela principal, mantida a proteção de chamada e o caminho de atualização de silenciamento oficial. Não confundir privacidade da conta com filtros locais.
- Download de mídia: uma entrada, com master e regras de rede quando ativo. Exceções da galeria só aparecem quando a visibilidade global está ativa. Nenhuma máscara/restrição é zerada.
- Avisos de leitura: âmbito e posição na mesma tela, posição oculta quando desligado, valor preservado.
- Backup/restauração juntos, ações e confirmações originais separadas; Drive não substitui backup local de configurações. Log, suporte e atualização permanecem em Sobre e suporte.

## Funcionalidades preservadas por evidência

- Ghost Profiles habilita uma ação na lista de conversas; não é órfão. Modo offline interrompe sincronização; teste de notificações, permissões Android, bateria, chamadas, Feed, câmera, fontes, papel de parede, bloqueio, PIN e captura de tela têm consumidores reais. Não remover só por baixa frequência de uso.
- Finanças e Espacos permanecem seções independentes. Nenhum dado ou configuração real é alterado na abertura do menu.
