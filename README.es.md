<p align="center"><img src="docs/assets/hero.svg" alt="Carluz WA — aplicación Android de código abierto" width="100%"></p>

<p align="center"><a href="README.md">Português</a> · <a href="README.en.md">English</a> · <a href="README.es.md"><strong>Español</strong></a></p>

<h1 align="center">Tu día. Tus conversaciones. Tu espacio.</h1>

<p align="center">Una aplicación Android independiente y de código abierto que reúne mensajería y organización personal en una experiencia diseñada para el día a día.</p>

<p align="center"><a href="https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144">Explorar el código en desarrollo</a> · <a href="https://github.com/oicarluz/cajuzwa/releases/download/v0.1.144/CARLUZ-WA-GOOGLE-PILOT-0.1.144-arm64.apk"><strong>Descargar APK 0.1.144 (previa)</strong></a> · <a href="https://github.com/oicarluz/cajuzwa/releases">Versiones públicas</a> · <a href="https://github.com/oicarluz/cajuzwa/issues">Participar</a></p>

---

## Una nueva forma de organizar tu día

**Carluz WA** (antes Cajuz WA) nació de una idea sencilla: las conversaciones, los eventos, las tareas y la información personal no tienen por qué vivir en aplicaciones separadas. Es un proyecto brasileño de un cliente Android no oficial para WhatsApp, con herramientas de productividad personal integradas y una interfaz inspirada en Material 3 Expressive.

<p align="center">
  <img src="docs/assets/inbox-light.jpg" alt="Lista de conversaciones en modo claro" width="29%">
  <img src="docs/assets/chat-dark.jpg" alt="Conversación abierta en modo oscuro" width="29%">
  <img src="docs/assets/inbox-dark.jpg" alt="Lista de conversaciones en modo oscuro" width="29%">
</p>
<p align="center"><sub>Capturas reales de pruebas de interfaz con datos ficticios, versión de desarrollo 0.1.144.</sub></p>

## Qué puedes explorar

| | Experiencia |
|:--|:--|
| **Conversaciones** | Bandeja de entrada, etiquetas, grupos, comunidades, chats bloqueados y notificaciones. |
| **Canales y estados** | Feed cronológico de canales, estados en formato de historias y controles multimedia. |
| **Agenda y tareas** | Calendario, integración opcional con Google Calendar, tareas Kanban y eventos del día en la bandeja de entrada. |
| **Notas** | Notas y listas en una experiencia basada en tarjetas, con sincronización mediante Google Drive. |
| **Finanzas** | Cuentas, tarjetas, movimientos, categorías y un resumen de ingresos y gastos. |
| **Viajes** | Itinerarios, escalas, transporte, alojamientos, actividades y mapas diarios. |

Estas funciones forman parte de la línea de desarrollo. Algunas todavía están en fase de validación y pueden variar según la versión, el dispositivo y la cuenta utilizada.

## Diseño y tecnología

- **Material 3 Expressive:** temas claro y oscuro, navegación fluida, acciones contextuales y énfasis en la legibilidad.
- **Kotlin + Jetpack Compose:** interfaz nativa de Android.
- **Rust:** motor de comunicación integrado en la aplicación.
- **Room:** persistencia local; Google Drive y Calendar opcionales para los módulos compatibles.

## Estado del proyecto

| Línea | Estado |
|:--|:--|
| [Código en desarrollo](https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144) | Candidata Android **0.1.144**, ARM64. [Compilación y pruebas automatizadas](https://github.com/oicarluz/cajuzwa/actions/runs/52276393137) finalizadas. Queda pendiente la validación con dispositivo y cuenta reales. |
| [Versiones públicas](https://github.com/oicarluz/cajuzwa/releases) | [Pre-release 0.1.144](https://github.com/oicarluz/cajuzwa/releases/tag/v0.1.144) publicada con APK ARM64 firmado y SHA-256. Las versiones anteriores siguen disponibles. |
| Rama `main` | Base histórica inicial y documentación del proyecto. El desarrollo reciente está en la rama indicada arriba. |

Carluz WA está en **desarrollo activo**. El objetivo es evolucionar con estabilidad, no acumular funciones sin probar.

## Cómo participar

1. Explora el [código fuente de la candidata](https://github.com/oicarluz/cajuzwa/tree/feature/profile-hide-ical-0.1.144) y la [compilación de referencia](https://github.com/oicarluz/cajuzwa/actions/runs/52276393137).
2. Abre una [issue](https://github.com/oicarluz/cajuzwa/issues) con una sugerencia o un problema reproducible. Incluye la versión de la aplicación, la versión de Android y los pasos para reproducirlo.
3. Para contribuir con código, crea una rama a partir de la línea de desarrollo y describe los cambios y las pruebas.

No publiques números de teléfono, conversaciones reales, tokens, claves de firma ni otros datos privados en issues, capturas o commits.

## Independencia y privacidad

Carluz WA **no es una aplicación oficial** de Meta ni de WhatsApp y no cuenta con afiliación, patrocinio ni respaldo de estas empresas. La integración no oficial puede cambiar, dejar de funcionar o provocar restricciones de cuenta. Utiliza una cuenta de prueba antes de considerar su uso cotidiano. No se garantiza la compatibilidad total, la entrega de mensajes ni la sincronización.

Las integraciones con Google dependen de la autorización del usuario y de los permisos aplicables. El proyecto todavía no ha pasado por una auditoría de seguridad independiente.

## Agradecimientos y licencia

Derivado de [Wupp v1.1.2](https://github.com/hanzalaramz/Wupp/tree/v1.1.2), commit original `74d3b0cd50c055f65fe829107c78cc7accf65377`. Gracias a los colaboradores de Wupp y a los proyectos de código abierto utilizados.

Licencia [MIT](LICENSE), conservando los avisos de derechos de autor originales.

<p align="center"><strong>Creado en Brasil. Abierto a la colaboración.</strong></p>
