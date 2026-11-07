# EV-11 — Pipeline resource design

**Supports:** `2 Threats`, STRIDE row `D — Denial of service` para captura.

**Source:** `docs/architecture/feature_extractor/pipeline.md`

**Evidence:** El diseño ejecuta callbacks de sensores que insertan filas en Room y un loop de extracción cada ventana. Eventos de alta frecuencia o buffers grandes podrían afectar batería, CPU y almacenamiento si no se limitan.

**Limitation:** No se midieron consumo real de batería, CPU o crecimiento de DB.
