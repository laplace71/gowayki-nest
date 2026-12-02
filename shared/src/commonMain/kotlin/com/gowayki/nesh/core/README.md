# core — Infraestructura compartida

Tema, red, sesión, config, audio, MQTT. Sin lógica de negocio de features.

- `theme/` — tokens Material 3 (colores, spacing, radius, text styles)
- `network/` — `HttpClientFactory` (client/authClient/uploadClient/wsClient)
- `session/` — token (Keystore), `UserSession`, `LastDniStore`, `TurnoSession`
- `config/` — `AppConfig` (generado desde `.env`, no editar a mano)
- `audio/`, `mqtt/`, `io/` — audio, MQTT, utilidades de archivos

**Cuándo mirar aquí:** tema visual, timeouts HTTP, token, URL del backend.
**Mapa completo:** `docs/MAPA.md`
