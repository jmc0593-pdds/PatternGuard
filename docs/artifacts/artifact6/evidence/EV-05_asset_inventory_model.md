# EV-05 — Model and configuration asset inventory

**Supports:** `1 Inventory`, Isolation Forest model + threshold/config row.

**Source:** `docs/artifacts/artifact1/asset_inventory.md`

**Evidence:** `MOD-01` registra el Isolation Forest propio en Kotlin; `DAT-02` registra umbral/estado de enrollment; `DAT-03` registra el modelo serializado y baseline del propietario.

**Scope assessed:** Protección de integridad, procedencia y mutabilidad del baseline conductual.

**Limitation:** El artefacto de modelo, firma/integridad y control de versiones aún son diseño, no implementación.
