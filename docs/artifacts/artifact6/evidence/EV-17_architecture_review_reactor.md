# EV-17 — Reactor architecture review

**Supports:** `2 Threats`, STRIDE row `E — Elevation of privilege`.

**Sources:** `docs/Project description.md`, `docs/artifacts/artifact1/asset_inventory.md`

**Evidence:** El Reactor puede transformar un score en notificación, log o bloqueo. La acción de bloqueo tiene impacto administrativo mayor que la confianza de una sola ventana anómala.

**Recommended control:** Confirmación temporal, histéresis, opt-in explícito para bloqueo y vía segura de recuperación del propietario.

**Limitation:** No existe implementación del Reactor ni DeviceAdmin.
