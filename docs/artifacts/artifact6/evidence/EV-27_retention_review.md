# EV-27 — Retention review

**Supports:** `3 Injection & permissions`, Room local data row.

**Source:** `docs/architecture/feature_extractor/retention_policy.md`

**Evidence:** La política reduce eventos crudos a un ring buffer de 5–10 minutos después de enrollment y limita vectores a la ventana de reentrenamiento. La especificación añade protección cifrada, backups excluidos y retención acotada de logs.

**Limitation:** Los mecanismos de cleanup, cifrado y exclusión de backup no están verificados en código Android.
