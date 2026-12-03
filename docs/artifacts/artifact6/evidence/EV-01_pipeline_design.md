# EV-01 — Pipeline design

**Supports:** `1 Inventory`, SensorManager capture row.

**Source:** `docs/architecture/feature_extractor/pipeline.md`

**Evidence:** El diseño define que `ForegroundService` registra listeners de `SensorManager` para `Sensor.TYPE_ACCELEROMETER` y `Sensor.TYPE_GYROSCOPE`, y que la extracción corre dentro del servicio.

**Scope assessed:** Captura continua de sensores de movimiento con frecuencia acotada por el diseño del servicio.

**Limitation:** Evidencia de diseño; el permiso/comportamiento real aún no fue ejercitado en un dispositivo.
