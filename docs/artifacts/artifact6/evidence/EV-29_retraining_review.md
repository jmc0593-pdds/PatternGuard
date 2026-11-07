# EV-29 — Retraining review

**Supports:** `3 Injection & permissions`, WorkManager retraining row.

**Source:** `docs/architecture/feature_extractor/pipeline.md`

**Evidence:** El diseño usa una ventana deslizante de vectores para reentrenar. La especificación resultante agrega cadencia restringida, filtros de calidad, influencia limitada, swap atómico y rollback.

**Limitation:** No existe job real ni política implementada para excluir ventanas de usuarios secundarios.
