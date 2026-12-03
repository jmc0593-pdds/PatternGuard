# EV-20 — Data model review for indirect input

**Supports:** `3 Injection & permissions`, Vector row.

**Source:** `docs/architecture/feature_extractor/data_model.md`

**Evidence:** `RawTouchEvent`, `RawSensorEvent` y `FeatureVector` describen cómo la actividad del usuario se convierte en datos consumidos por el modelo. La actividad de un atacante puede entrar por esa misma ruta si usa el dispositivo.

**Limitation:** No existe etiqueta confiable de “owner-generated” por ventana en el modelo actual.
