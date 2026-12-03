# EV-12 — Data model integrity review

**Supports:** `2 Threats`, STRIDE row `T — Tampering` para almacenamiento local.

**Source:** `docs/architecture/feature_extractor/data_model.md`

**Evidence:** Room contendría `RawTouchEvent`, `RawSensorEvent`, `FeatureVector`, configuración y modelo. Esas estructuras determinan los vectores usados para scoring y reentrenamiento; una modificación no autorizada alteraría resultados.

**Limitation:** El modelo de datos es diseño; integridad, cifrado y control de acceso no están implementados.
