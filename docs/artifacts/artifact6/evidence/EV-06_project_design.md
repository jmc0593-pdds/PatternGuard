# EV-06 — Project design

**Supports:** `1 Inventory`, Reactor actions row.

**Source:** `docs/Project description.md` y `docs/artifacts/artifact1/asset_inventory.md`

**Evidence:** El diseño define un `Reactor` que evalúa el score y dispara notificación, bloqueo o log. El inventario registra `ACT-01`, `ACT-02` y `ACT-03`.

**Scope assessed:** Impacto administrativo de una acción de bloqueo basada en un score probabilístico.

**Limitation:** No existe política implementada de N ventanas, opt-in de DeviceAdmin ni vía de desbloqueo del propietario.
