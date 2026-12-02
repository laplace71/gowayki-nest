# domain — Modelos y puertos del dominio (Clean Architecture)

Capa pura: **sin** Android, Compose ni Ktor. Solo Kotlin.

- `model/` — modelos de dominio (`User`, `AuthError`, `AuthPolicy`, `ChatModels`, `Report`, …)
- `repository/` — interfaces (puertos) que la capa `data` implementa (`AuthRepository`, `ChatRepository`)

**Cuándo mirar aquí:** defines un modelo de dominio o un contrato de repositorio.
**Mapa completo:** `docs/MAPA.md`
