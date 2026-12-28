<p align="center"><img src="docs/assets/hero.svg" alt="Carluz WA — Android, código aberto" width="100%"></p>

<p align="center"><a href="README.md"><strong>Português</strong></a> · <a href="README.en.md">English</a> · <a href="README.es.md">Español</a></p>

<h1 align="center">Sua rotina. Suas conversas. Seu espaço.</h1>

<p align="center">Um aplicativo Android independente, de código aberto, que une mensagens e organização pessoal em uma experiência visual pensada para o dia a dia.</p>

<p align="center"><a href="https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144">Conhecer o código em desenvolvimento</a> · <a href="https://github.com/oicarluz/cajuzwa/releases/download/v0.1.144/CARLUZ-WA-GOOGLE-PILOT-0.1.144-arm64.apk"><strong>Baixar APK 0.1.144 (prévia)</strong></a> · <a href="https://github.com/oicarluz/cajuzwa/releases">Versões públicas</a> · <a href="https://github.com/oicarluz/cajuzwa/issues">Participar do projeto</a></p>

---

## Uma nova forma de organizar o dia

O **Carluz WA** (anteriormente Cajuz WA) nasceu de uma ideia simples: conversas, eventos, tarefas e informações pessoais não precisam viver em aplicativos separados. É um projeto brasileiro de um cliente Android não oficial para WhatsApp, com ferramentas de produtividade integradas e uma interface inspirada no Material 3 Expressive.

<p align="center">
  <img src="docs/assets/inbox-light.jpg" alt="Conversas em modo claro" width="29%">
  <img src="docs/assets/chat-dark.jpg" alt="Conversa aberta em modo escuro" width="29%">
  <img src="docs/assets/inbox-dark.jpg" alt="Conversas em modo escuro" width="29%">
</p>
<p align="center"><sub>Capturas reais de testes de interface com dados fictícios, versão de desenvolvimento 0.1.144.</sub></p>

## O que você encontra

| | Experiência |
|:--|:--|
| **Conversas** | Caixa de entrada, etiquetas, grupos, comunidades, conversas trancadas e notificações. |
| **Canais e Status** | Feed cronológico dos canais, Status em formato de stories e controles de mídia. |
| **Agenda e tarefas** | Calendário, integração opcional com Google Calendar, tarefas em Kanban e eventos do dia na caixa de entrada. |
| **Anotações** | Notas e listas, em uma experiência inspirada em cartões, com sincronização pelo Google Drive. |
| **Finanças** | Contas, cartões, lançamentos, categorias e visão de despesas e receitas. |
| **Viagens** | Roteiros, escalas, transportes, hospedagens, atividades e mapas por dia. |

As funções acima integram a linha de desenvolvimento. Algumas ainda estão em homologação e podem variar conforme a versão, o dispositivo e a conta utilizada.

## Design e tecnologia

- **Material 3 Expressive:** temas claro e escuro, navegação fluida, ações contextuais e foco na legibilidade.
- **Kotlin + Jetpack Compose:** interface nativa do Android.
- **Rust:** motor de comunicação integrado ao aplicativo.
- **Room:** persistência local; Google Drive e Calendar opcionais para os módulos compatíveis.

## Estado do projeto

| Linha | Situação |
|:--|:--|
| [Código em desenvolvimento](https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144) | Candidata Android **0.1.144**, ARM64. [Compilação e testes automatizados](https://github.com/oicarluz/cajuzwa/actions/runs/52276393137) concluídos. Homologação em aparelho e conta real ainda necessária. |
| [Releases públicas](https://github.com/oicarluz/cajuzwa/releases) | [Pré-release 0.1.144](https://github.com/oicarluz/cajuzwa/releases/tag/v0.1.144) publicada com APK ARM64 assinado e SHA-256. Versões anteriores continuam disponíveis. |
| Branch `main` | Base histórica inicial e documentação do projeto. O desenvolvimento recente está na branch indicada acima. |

O Carluz WA está em **desenvolvimento ativo**. O objetivo é evoluir com estabilidade, não acumular recursos sem teste.

## Como participar

1. Explore o [código-fonte da candidata](https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144) e a [compilação de referência](https://github.com/oicarluz/cajuzwa/actions/runs/52276393137).
2. Abra uma [issue](https://github.com/oicarluz/cajuzwa/issues) com uma sugestão ou um problema reproduzível. Informe versão do aplicativo, versão do Android e passos para reproduzir.
3. Para contribuir com código, crie uma branch a partir da linha em desenvolvimento e descreva a alteração e os testes.

Não publique números de telefone, conversas reais, tokens, chaves de assinatura ou outros dados privados em issues, capturas ou commits.

## Independência e privacidade

O Carluz WA **não é um aplicativo oficial** da Meta ou do WhatsApp e não tem vínculo, patrocínio ou endosso dessas empresas. A integração não oficial pode mudar, deixar de funcionar ou resultar em restrições de conta. Use uma conta de teste antes de considerar o uso cotidiano. Não há garantia de compatibilidade integral, entrega de mensagens ou sincronização.

As integrações com Google dependem de autorização do próprio usuário e das permissões aplicáveis. O projeto ainda não passou por uma auditoria de segurança independente.

## Agradecimentos e licença

Derivado do projeto [Wupp v1.1.2](https://github.com/hanzalaramz/Wupp/tree/v1.1.2), commit de origem `74d3b0cd50c055f65fe829107c78cc7accf65377`. Agradecimentos aos colaboradores do Wupp e aos projetos de código aberto utilizados.

Licenciado sob a [MIT License](LICENSE), mantendo os avisos de direitos autorais de origem.

<p align="center"><strong>Construído no Brasil. Aberto à colaboração.</strong></p>
