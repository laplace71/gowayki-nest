# Guion de exposición — Waiky Nest

Basado en el **Informe del Trabajo Final** (TECSUP · Diseño y Desarrollo de Software ·
Programación en Móviles 2026-02 · docente Dennis Elfer Apaza Huarcaya · Equipo Visionarios).
Se exponen **solo la funcionalidad de la app**: cada integrante defiende la sección vinculada
a la tarea que realizó, según la Tabla 3 del informe.

## Cómo usarlo

- 6 integrantes · una sección cada uno · **75 segundos por sección**.
- Apertura 40 s + 6 × 75 s + cierre 30 s = **9 a 10 minutos**.
- Cada sección tiene: guion listo para leer, qué mostrar en pantalla, código real del repo y transición.
- Diapositivas: **`docs/Wayki_Nest_Exposicion.pptx`** (23 láminas: portada, índice, introducción,
  objetivos/RF, arquitectura, equipo, dos por integrante, problemas, investigación, conclusiones,
  bibliografía y cierre).
- Regenerar las diapositivas: `python3 scripts/generar_exposicion.py`.

### Orden de exposición

| # | Integrante | Rol (informe) | Sección |
|---|---|---|---|
| 1 | Melany Quispe Lope | Analista de Negocio · 65% | Introducción, módulos y requerimientos |
| 2 | Daixa Mamani Yucra | Diseñadora UI/UX · 100% | Diseño de la app y S.O.S en el mapa |
| 3 | Rodrigo Ttito Suni | Analista de Negocio · 90% | Recorrido y mapa: seguimiento GPS y calidad |
| 4 | Eduardo Paricahua Morales | Desarrollador Full Stack · 100% | Comunicación en tiempo real y notas de voz |
| 5 | Fabrizzio Vizcardo Añari | Desarrollador Full Stack · 100% | Acceso JWT, turnos, rutas y líneas |
| 6 | Jean Valle Herrera | Desarrollador Full Stack · 100% | Configuración, roles y soporte |

---

## Apertura (Melany Quispe Lope, 40 s)

> Buenas tardes. Somos el **Equipo Visionarios** y presentamos **Waiky Nest**, una aplicación
> móvil para choferes de combis de Arequipa. El problema es claro: los conductores enfrentan robos
> y emergencias sin una herramienta que junte comunicación, seguimiento de la unidad y alertas de
> seguridad, y no pueden sacar el celular porque deben mantener las manos en el volante. Por eso
> la app es **audio-first**: se usa con la voz. Tiene siete módulos —Inicio, Comunicación,
> Recorrido, Mapa, Configuración, Soporte técnico y S.O.S— y se conecta por Bluetooth a un botón
> físico con ESP32 que marca la zona de peligro en el mapa. Hoy explicaremos solo la funcionalidad
> de la app, cada uno la parte que implementó. Empiezo con los requerimientos.

---

## Sección 1 — Melany Quispe Lope: módulos y requerimientos (75 s)

> Como analista de negocio levanté los requerimientos y el backlog del producto e investigué apps
> similares: Swiftly, Pysae, Samsara, Zello, TuRuta y Alerta Pasajero. De ahí salieron los cinco
> requerimientos funcionales. **RF01**: inicio de sesión con JWT. **RF02**: seguimiento de la
> unidad en el mapa con GPS por WebSocket. **RF03**: comunicación de ruta con chat y mensajes de
> voz PTT. **RF04**: S.O.S con tres toques del botón físico, que activa la alerta y marca la zona
> de peligro; con un toque se graba la voz. **RF05**: consulta de turnos, rutas y líneas. Los dos
> no funcionales son el uso con manos libres y que la alerta aparezca en máximo un minuto. En la
> app esos requerimientos se convierten en siete módulos, y la navegación los ordena con rutas
> tipadas en `Routes` y `WaykiNav`, para que cada pantalla reciba siempre el argumento correcto.

**Mostrar:** el orden de los módulos en la barra inferior y la pantalla de acceso.
**Código:** `README.md`, `app/navigation/Routes.kt`, `app/navigation/WaykiNav.kt`, Tabla 2 del informe.
**Transición:** «La interfaz de esos módulos la diseñó `[Daixa]`; ella explica el S.O.S.»

---

## Sección 2 — Daixa Mamani Yucra: diseño y S.O.S (75 s)

> Yo diseñé la interfaz en Figma y el módulo del botón de pánico con ESP32. La app usa Material
> Design 3 con `NeshTheme`: la paleta Nesh, tipografías, esquinas y el modo claro u oscuro. El
> enfoque audio-first se ve en el diseño: botones grandes, estados claros y notas de voz siempre a
> la mano. En el módulo S.O.S, la pantalla `SosScreen` muestra si el ESP32 está conectado por
> Bluetooth y dónde está el chofer. El ViewModel recibe el evento con `handlePress()`;
> `handleTriplePress()` dispara la emergencia grave y `handleSinglePress()` graba la voz. La
> alerta se dibuja en el mapa con la zona de referencia, y el estado del pulsador se explica
> visualmente para que el chofer sepa qué ocurrió sin leer textos largos.

**Mostrar:** pantalla S.O.S., estado BLE, pulsación simulada triple y la alerta en el mapa.
**Código:** `core/theme/NeshTheme.kt`, `core/theme/core/AppColors.kt`,
`sos/presentation/screens/SosScreen.kt`, `sos/stateflow/SosViewModel.kt` (`handleTriplePress`,
`handleSinglePress`), `common/ui/shared/WaykiBottomNav.kt`.
**Transición:** «Esa zona del mapa se alimenta del GPS; `[Rodrigo]` explica el recorrido.»

---

## Sección 3 — Rodrigo Ttito Suni: recorrido y mapa (75 s)

> Me encargué de las pruebas unitarias, la integración y el control de calidad. Desde la app,
> el módulo **Mapa** cumple el RF02: `MapScreen` dibuja la ida y la vuelta con sus paraderos, y
> la posición del teléfono se proyecta sobre la ruta para calcular distancias y tiempos al inicio.
> `ActiveDriversStore.updateSelf()` publica mi ubicación y `updateRemoteDriver()` muestra a los
> compañeros que llegan por WebSocket. La calidad se cuida en dos frentes: las 11 pruebas de
> `shared/src/commonTest` y el manejo de errores con estados `Loading`, `Success` y `Error`, para
> que la app nunca se quede esperando sin avisar. En las pruebas del 26 de noviembre verificamos
> que la alerta aparece en el mapa en **30 segundos a 1 minuto**, dentro del RNF02.

**Mostrar:** mapa, alternar ida/vuelta, ubicación, una combi activa y aviso de distancia.
**Código:** `map/presentation/screens/MapScreen.kt` (`routeTotalMeters`, `projectProgressMeters`),
`map/data/ActiveDriversStore.kt` (`updateSelf`, `updateRemoteDriver`), `shared/src/commonTest/`.
**Transición:** «Durante el recorrido el chofer se comunica; `[Eduardo]` explica ese módulo.»

---

## Sección 4 — Eduardo Paricahua Morales: comunicación (75 s)

> Yo trabajé la arquitectura hexagonal del backend, el canal WebSocket de comunicación, el
> almacenamiento de notas de voz y el despliegue en el VPS. En la app, el RF03 se ve en
> **Comunicación**: `ConversationsViewModel` filtra los chats y lleva el contador de no leídos;
> `ChatViewModel.send()` envía texto y notas de voz. `KtorChatRepository.refreshConversations()`
> sincroniza los grupos de ruta y subruta por WebSocket, así que los mensajes entrantes aparecen
> sin recargar. Los grupos se identifican por la subruta real, no por el nombre del chat: por eso
> «Limpiar chat» solo borra para quien lo ejecuta y borrar un grupo queda pendiente 72 horas.
> Las notas de voz se guardan en `.m4a` y se reproducen con ondas interactivas: es el corazón del
> enfoque audio-first.

**Mostrar:** abrir el grupo de la subruta, escribir, grabar una nota de voz y ver el badge.
**Código:** `communication/presentation/chat/ChatViewModels.kt` (`ChatViewModel.send`,
`ConversationsViewModel.clearChat`), `data/repository/KtorChatRepository.kt`
(`refreshConversations`, `sendMessage`), `core/io/AudioFileUtils.kt`, `AudioRecorder`.
**Transición:** «Todo eso empieza con el acceso; `[Fabrizzio]` explica el login y los turnos.»

---

## Sección 5 — Fabrizzio Vizcardo Añari: acceso y turnos (75 s)

> Yo implementé la API REST con Java Spring Boot y PostgreSQL, creé y gestioné los endpoints y
> conecté el backend con el frontend móvil y el panel. En la app eso se traduce en los RF01 y
> RF05. `AuthViewModel.verifyPin()` valida DNI y PIN contra la API y guarda el token JWT cifrado;
> `startBlockTimer()` bloquea el acceso tras intentos fallidos, y las mismas funciones cubren
> registro, recuperación y cambio de PIN. `UserSession.saveUser()` guarda el nombre, el rol y la
> subruta para todas las pantallas. Después, `TurnoSession.refresh()` consulta el turno activo y
> `RouteAssignmentDialog` muestra el catálogo: línea, subrutas con sus combis y la opción
> «TOMAR ESTA COMBI». Al terminar la ruta se libera la unidad para otro chofer.

**Mostrar:** login con PIN y selector «Mi ruta / unidad» con una combi de la subruta.
**Código:** `sign_in/stateflow/AuthViewModel.kt` (`verifyPin`, `startBlockTimer`, `register`,
`cambiarPin`), `core/session/UserSession.kt`, `core/session/TurnoSession.kt`,
`home/components/RouteAssignmentDialog.kt`.
**Transición:** «Los permisos y los ajustes los cerró `[Jean]`.»

---

## Sección 6 — Jean Valle Herrera: ajustes, roles y soporte + cierre (75 s + 30 s)

> Yo definí casos de uso y desarrollé el frontend del panel administrativo. En la app ese trabajo
> se refleja en **Configuración** y **Perfil**: `ProfileScreen` muestra la subruta asignada;
> `SettingsScreen` permite configurar alertas de tiempo y puntos de control, buscar el ESP32 y
> cambiar el tema con `ThemeManager.setDark()`. Los roles se respetan en la app: ADMIN ve todo,
> JEFE_RUTA solo su subruta y puede crear combis, CHOFER solo su turno. El cambio de ruta nunca es
> automático: `CambioSubrutaDialog` envía una solicitud —el jefe al administrador y el chofer a
> su jefe—. Y desde el menú lateral está «Soporte técnico», que sale de `WaykiNav`. Con esto
> cerramos la funcionalidad de la app. **¡Muchas gracias por su atención! Quedamos atentos a sus
> preguntas y a la demostración en vivo.**

**Mostrar:** perfil con subruta, cambio de tema, solicitud de cambio y opción de soporte.
**Código:** `profile/presentation/screens/ProfileScreen.kt`,
`settings/presentation/screens/SettingsScreen.kt` (`CambioSubrutaDialog`),
`core/theme/ThemeManager.kt` (`setDark`), `app/navigation/Routes.kt`, `WaykiNav.kt` (`abrirSoporte`).

---

## Demostración rápida de 90 segundos

1. Entrar con DNI y PIN de un usuario de prueba.
2. Abrir «Mi ruta / unidad» y elegir una combi de la subruta.
3. Mostrar el mapa: ida, vuelta, paraderos y ubicación.
4. Enviar un mensaje y una nota de voz al chat de la subruta.
5. Abrir S.O.S.: estado BLE, pulsación triple simulada y alerta con GPS.
6. Cambiar el tema en Ajustes y mostrar la subruta asignada.

Las credenciales de prueba se entregan en persona el día de la demo; no se publican en el
repositorio. Si el backend no responde, usa la APK en modo demostración y escribe a soporte.

## Preguntas probables del jurado

| Pregunta | Respuesta corta |
|---|---|
| ¿Qué significa audio-first? | La app se usa con voz y notas de voz, sin quitar las manos del volante. |
| ¿Por qué tres toques y no uno? | Para evitar falsas alarmas; un toque quedó para grabar voz. |
| ¿Cuánto tarda en aparecer la alerta? | Entre 30 segundos y 1 minuto, verificado el 26/11/2026 (RNF02). |
| ¿Cómo funciona el S.O.S sin Wi-Fi en el ESP32? | El pulsador avisa por BLE al celular y la app envía la alerta por la API con JWT. |
| ¿De dónde sale la ubicación de la alerta? | Del GPS del teléfono, transmitido en tiempo real por la app. |
| ¿Por qué Kotlin Multiplatform? | Lógica e interfaz compartidas entre Android e iOS; un solo contrato de datos. |
| ¿Qué es `StateFlow`? | Estado reactivo: la UI se redibuja sola cuando cambia, sin recargar. |
| ¿El cambio de ruta es automático? | No: es una solicitud que aprueba el jefe o el administrador. |
| ¿Qué pasa si falla una petición? | La app muestra el error con estados Loading / Success / Error y permite reintentar. |
| ¿Cómo se prueba? | 11 pruebas en `shared/src/commonTest` y APK de depuración instalada en el dispositivo. |

## Checklist del día anterior

- [ ] APK compilada e instalada (`./gradlew :androidApp:assembleDebug`).
- [ ] API respondiendo (`curl http://31.220.72.2:8080/api/estado`).
- [ ] Usuarios de prueba con su PIN verificados.
- [ ] Diapositivas abiertas y ensayadas en **9 minutos**.
- [ ] Capturas en `docs/screenshots/` por si falla la demo en vivo.
