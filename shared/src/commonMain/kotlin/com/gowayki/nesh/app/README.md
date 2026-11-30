# app — Presentación (Compose Multiplatform)

Pantallas, ViewModels, navegación, DI. La UI nunca habla directo con Ktor:
pasa por repositorios (domain → data).

- `features/` — una carpeta por funcionalidad (sign_in, home, map, …)
- `navigation/` — `Routes` tipadas y `WaykiNav` (NavHost)
- `di/` — `AppDi` (service locator manual), `AuthDi`, `ChatDi`
- `router/` — `AppRootHost`
- `common/` — UI compartida (botones, dialogs, WaykiBackground)

**Cuándo mirar aquí:** UI, flujo de pantallas, inyección de dependencias.
**Mapa completo:** `docs/MAPA.md`
