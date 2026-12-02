# Mapa de carpetas — Wayki Nest

Índice de dónde vive cada cosa. Si te pierdes, empieza aquí.
Cada carpeta clave también tiene un `README.md` corto dentro.

## Raíz del proyecto

| Carpeta | Qué es | Cuándo mirarla |
|---|---|---|
| `androidApp/` | Contenedor Android: permisos, MainActivity, firma, `google-services.json` | Permisos, build release, iconos, manifest |
| `iosApp/` | Contenedor iOS (Compose Multiplatform) | Compilar/ejecutar en iOS |
| `shared/` | Todo el código común (Kotlin + Compose) | Casi todo el trabajo diario |
| `docs/` | Documentación y capturas | Referencias visuales |
| `scripts/` | Scripts auxiliares de build | Automatización |

## `shared/src/commonMain/kotlin/com/gowayki/nesh/`

### Capas raíz (Clean Architecture)
| Carpeta | Qué es | Cuándo mira[nesh](../shared/src/commonMain/kotlin/com/gowayki/nesh)rla |
|---|---|---|
| `domain/` | Modelos puros y puertos (interfaces) del dominio. **Sin** Android/Compose/Ktor. | Definir un modelo o un contrato de repositorio |
| `data/` | Implementaciones de repositorios, DTOs, tiendas locales | Agregar un endpoint, caché, persistencia |
| `app/` | Presentación: pantallas, ViewModels, navegación, DI | UI, flujo de pantallas, inyección |
| `core/` | Infra compartida: tema, red, sesión, config, audio, MQTT | Tema visual, cliente HTTP, token, URL del backend |
| `infra/` | Integraciones externas: Supabase, auth alterno | Supabase o auth alternativo |

### `app/`
| Carpeta | Qué es | Cuándo mirarla |
|---|---|---|
| `app/common/` | UI compartida (botones, dialogs, WaykiBackground) y plataforma | Componentes reutilizables |
| `app/di/` | Contenedor manual: `AppDi`, `AuthDi`, `ChatDi` | Registrar una dependencia nueva |
| `app/features/` | Una carpeta por funcionalidad (ver tabla abajo) | Trabajar en una feature concreta |
| `app/navigation/` | `Routes` tipadas y `WaykiNav` (NavHost) | Agregar una pantalla / cambiar flujo |
| `app/router/` | `AppRootHost` (entrada al NavHost) | Cambiar la raíz de navegación |

### `app/features/` (pantallas por funcionalidad)
| Feature | Qué hace | Archivos clave |
|---|---|---|
| `sign_in` | Login con DNI+PIN, registro, recuperación, cambio de PIN | `stateflow/AuthViewModel.kt`, `screens/LoginScreen.kt` |
| `welcome` | Pantalla de bienvenida | `screens/WelcomeScreen.kt` |
| `home` | Inicio, turno del día, asignación de ruta | `screens/HomeScreen.kt`, `components/RouteAssignmentDialog.kt` |
| `map` | Mapa, subrutas, ubicación GPS, distancias | `screens/MapScreen.kt`, `domain/model/CombiRoute.kt` |
| `route_detail` | Detalle de una ruta y sus paraderos | `screens/RouteDetailScreen.kt` |
| `communication` | Chat de texto/voz, grupos, no leídos | `chat/ChatScreen.kt`, `chat/ChatViewModels.kt` |
| `sos` | Botón SOS, BLE ESP32, grabación audio/pantalla | `screens/SosScreen.kt`, `stateflow/SosViewModel.kt` |
| `reports` | Reportes/incidencias y mapa OSM | `screens/ReportsScreen.kt`, `components/OsmMap.kt` |
| `profile` | Perfil, foto, nombre para mostrar | `screens/ProfileScreen.kt` |
| `settings` | Ajustes, alertas, búsqueda ESP32 | `screens/SettingsScreen.kt` |

### `core/`
| Carpeta | Qué es | Cuándo mirarla |
|---|---|---|
| `core/theme/` | Tokens Material 3 (colores, spacing, radius, text styles) | Cambiar colores/tamaños visuales |
| `core/network/` | `HttpClientFactory` (client/authClient/uploadClient/wsClient) | Timeouts, cabeceras, backend URL |
| `core/session/` | `AuthTokenStore` (Keystore), `AuthTokenState`, `UserSession`, `LastDniStore`, `TurnoSession` | Token, sesión, DNI recordado, turno |
| `core/config/` | `AppConfig` (generado desde `.env`) | Cambiar URL del backend (no editar a mano) |
| `core/audio/` | Grabación/reproducción de audio | Notas de voz, beeps SOS |
| `core/mqtt/` | Cliente MQTT / Node-RED | Mensajería IoT |
| `core/io/` | Utilidades de archivos/IO | Lectura/escritura de archivos |

### `data/`
| Carpeta | Qué es | Cuándo mirarla |
|---|---|---|
| `data/entities/` | DTOs de auth y backend | Cambiar un payload del backend |
| `data/repository/` | Impl. Ktor de repositorios + tiendas locales (`ProfileStore`, `ChatStore`) | Endpoints, caché, persistencia |

### `domain/`
| Carpeta | Qué es | Cuándo mirarla |
|---|---|---|
| `domain/model/` | Modelos puros: `User`, `AuthError`, `AuthPolicy`, `ChatModels`, `Report`, etc. | Agregar un modelo de dominio |
| `domain/repository/` | Interfaces (puertos): `AuthRepository`, `ChatRepository` | Agregar un contrato de repositorio |

### `infra/`
| Carpeta | Qué es | Cuándo mirarla |
|---|---|---|
| `infra/auth/` | `SupabaseAuthRepository` (alternativo) | Auth con Supabase |
| `infra/supabase/` | Cliente Supabase | Integración Supabase |

## `androidApp/`
| Carpeta | Qué es | Cuándo mirarla |
|---|---|---|
| `androidApp/src/main/kotlin/.../MainActivity.kt` | Entry point Android, permisos, FGS audio | Permisos, arranque |
| `androidApp/src/main/AndroidManifest.xml` | Permisos, servicios, deep links | Permisos nuevos, servicios |
| `androidApp/google-services.json` | Config Firebase/Google Sign-In | Login con Google |
| `androidApp/src/main/res/` | Iconos, layouts, temas, valores | Iconos, strings, colores base |

## `iosApp/`
Contenedor iOS (SwiftUI + Compose Multiplatform). Mismo código de `shared`, solo el host nativo.

## Convenciones rápidas
- **Pantallas**: `app/features/<feature>/presentation/screens/*.kt`
- **ViewModels**: `app/features/<feature>/presentation/stateflow/*ViewModel.kt`
- **Repositorios**: interfaz en `domain/repository/`, impl en `data/repository/`
- **DI**: `app/di/AuthDi.kt`, `ChatDi.kt`, `AppDi.kt` (service locator manual)
- **Navegación**: rutas en `app/navigation/WaykiNav.kt` (`Routes.*`)
- **Config del backend**: `core/config/AppConfig.kt` (generado desde `.env`, no editar a mano)
- **Build**: `./gradlew :androidApp:assembleRelease --offline -Pwayki.versionName=... -Pwayki.versionCode=...`