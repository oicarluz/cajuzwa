<p align="center"><img src="docs/assets/hero.svg" alt="Carluz WA — open-source Android app" width="100%"></p>

<p align="center"><a href="README.md">Português</a> · <a href="README.en.md"><strong>English</strong></a> · <a href="README.es.md">Español</a></p>

<h1 align="center">Your day. Your conversations. Your space.</h1>

<p align="center">An independent, open-source Android app bringing together messaging and personal organization in a thoughtful everyday experience.</p>

<p align="center"><a href="https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144">Explore the development source</a> · <a href="https://github.com/oicarluz/cajuzwa/releases/download/v0.1.144/CARLUZ-WA-GOOGLE-PILOT-0.1.144-arm64.apk"><strong>Download APK 0.1.144 (preview)</strong></a> · <a href="https://github.com/oicarluz/cajuzwa/releases">Public releases</a> · <a href="https://github.com/oicarluz/cajuzwa/issues">Get involved</a></p>

---

## A new way to organize your day

**Carluz WA** (formerly Cajuz WA) began with a simple idea: conversations, events, tasks and personal information don't have to live in separate apps. It is a Brazilian project for an unofficial WhatsApp Android client, combining personal productivity tools with a Material 3 Expressive-inspired interface.

<p align="center">
  <img src="docs/assets/inbox-light.jpg" alt="Light-mode conversation list" width="29%">
  <img src="docs/assets/chat-dark.jpg" alt="Open conversation in dark mode" width="29%">
  <img src="docs/assets/inbox-dark.jpg" alt="Dark-mode conversation list" width="29%">
</p>
<p align="center"><sub>Actual UI test captures using fictitious data, development version 0.1.144.</sub></p>

## What you can explore

| | Experience |
|:--|:--|
| **Conversations** | Inbox, labels, groups, communities, locked chats and notifications. |
| **Channels and Status** | Chronological channel feed, story-style Status and media controls. |
| **Calendar and tasks** | Calendar, optional Google Calendar integration, Kanban tasks and today's events in the inbox. |
| **Notes** | Notes and checklists in a card-based experience, with Google Drive synchronization. |
| **Finance** | Accounts, cards, transactions, categories and an income and expense overview. |
| **Travel** | Itineraries, stops, transportation, accommodations, activities and daily maps. |

These features are part of the development line. Some are still undergoing validation and may vary by version, device and account.

## Design and technology

- **Material 3 Expressive:** light and dark themes, fluid navigation, contextual actions and a focus on readability.
- **Kotlin + Jetpack Compose:** native Android UI.
- **Rust:** integrated communication engine.
- **Room:** local persistence; optional Google Drive and Calendar for compatible modules.

## Project status

| Development line | Status |
|:--|:--|
| [Development source](https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144) | Android **0.1.144** candidate, ARM64. [Build and automated tests](https://github.com/oicarluz/cajuzwa/actions/runs/52276393137) completed. Real-device and account validation is still needed. |
| [Public releases](https://github.com/oicarluz/cajuzwa/releases) | [0.1.144 pre-release](https://github.com/oicarluz/cajuzwa/releases/tag/v0.1.144) published with signed ARM64 APK and SHA-256. Earlier versions remain available. |
| `main` branch | Original historical baseline and project documentation. Recent development is on the branch linked above. |

Carluz WA is in **active development**. The aim is to improve stability, rather than accumulate untested features.

## Get involved

1. Explore the [candidate source](https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144) and [reference build](https://github.com/oicarluz/cajuzwa/actions/runs/52276393137).
2. Open an [issue](https://github.com/oicarluz/cajuzwa/issues) with an idea or reproducible problem. Include the app version, Android version and steps to reproduce.
3. For code contributions, create a branch from the development line and describe your changes and tests.

Do not publish phone numbers, real chats, tokens, signing keys or other private data in issues, screenshots or commits.

## Independence and privacy

Carluz WA is **not an official** Meta or WhatsApp app and is not affiliated with, sponsored by or endorsed by either company. Unofficial integration can change, stop working or result in account restrictions. Use a test account before considering everyday use. Full compatibility, message delivery and synchronization are not guaranteed.

Google integrations depend on the user's own authorization and applicable permissions. The project has not undergone an independent security audit.

## Acknowledgments and license

Derived from [Wupp v1.1.2](https://github.com/hanzalaramz/Wupp/tree/v1.1.2), original commit `74d3b0cd50c055f65fe829107c78cc7accf65377`. Thanks to Wupp contributors and the open-source projects used here.

Licensed under the [MIT License](LICENSE), retaining the original copyright notices.

<p align="center"><strong>Made in Brazil. Open to collaboration.</strong></p>
