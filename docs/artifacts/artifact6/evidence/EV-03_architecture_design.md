# EV-03 — Architecture design

**Supports:** `1 Inventory`, UsageStatsManager row.

**Source:** `docs/architecture/feature_extractor/README.md` y `docs/artifacts/artifact1/asset_inventory.md`

**Evidence:** La arquitectura contempla `UsageStatsManager`/`UsageStatsCollector` para duración de sesiones y apps usadas (`SRC-04`, `CMP-04`).

**Scope assessed:** Necesidad de features temporales de uso frente al permiso especial `PACKAGE_USAGE_STATS`.

**Limitation:** El diseño no especifica todavía una allowlist estricta de campos de uso a conservar.
