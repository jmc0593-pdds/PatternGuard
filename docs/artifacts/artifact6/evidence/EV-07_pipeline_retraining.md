# EV-07 — Pipeline retraining design

**Supports:** `1 Inventory`, WorkManager retraining row.

**Source:** `docs/architecture/feature_extractor/pipeline.md`

**Evidence:** El diseño asigna el reentrenamiento periódico a `WorkManager`, consultando vectores de los últimos 30 días y actualizando el modelo.

**Scope assessed:** Necesidad de cadencia limitada, entradas de calidad, intercambio versionado y rollback.

**Limitation:** No existe job de WorkManager ni mecanismo implementado de procedencia/influencia de ventanas.
