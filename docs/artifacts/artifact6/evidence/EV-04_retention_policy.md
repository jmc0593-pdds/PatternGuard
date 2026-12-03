# EV-04 — Retention policy

**Supports:** `1 Inventory`, Room local database row.

**Source:** `docs/architecture/feature_extractor/retention_policy.md`

**Evidence:** La política separa enrollment y operación normal, con eventos crudos limitados a un ring buffer de 5–10 minutos y vectores retenidos para la ventana de reentrenamiento.

**Scope assessed:** Retención mínima de datos biométricos conductuales y límites de almacenamiento.

**Limitation:** La política está documentada, pero cifrado de Room, exclusión de backup y cleanup real aún no están implementados.
