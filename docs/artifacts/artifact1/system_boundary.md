# PatternGuard — Evaluación de límites del sistema

> Evaluación del boundary declarado en el Artifact 1: qué queda dentro y fuera
> del sistema, dónde están las fronteras de confianza, qué flujos las cruzan,
> qué supuestos sostiene el diseño y qué amenazas existen en la frontera.

## 1. Declaración del límite

**Dentro del límite** (proceso de la app en el dispositivo del owner):

- Captura de señales de movimiento (`MonitoringForegroundService` +
  `MotionSensorSource`, `MOTION_ONLY`).
- Ingesta y extracción (`CaptureEngine`, `CaptureRepository`,
  `WindowFeatureExtractor`, vector canónico de 29 valores).
- Persistencia local (Room DB, `ModelStore`/`AtomicFile`, SharedPreferences).
- Modelo ML on-device (`Scorer`, Isolation Forest, `EnrollmentManager`).
- UI (enrollment, estado, settings, diagnóstico).

**Fuera del límite**:

- Autenticación inicial del dispositivo (PIN / huella / facial) — la trata el
  OS; PatternGuard asume el dispositivo ya desbloqueado.
- Cualquier servidor, nube o red: la app no tiene permiso de Internet.
- Distribución (Google Play) y actualización de la app.
- Fuentes system-wide descartadas: `AccessibilityService`, `UsageStatsManager`,
  IME personalizado (decisión MOTION_ONLY en `capstone-scope.md`).
- Acciones de respuesta autónomas (Reactor, bloqueo, notificación de anomalía):
  diseño futuro, hoy fuera del límite implementado.
- Integridad de la plataforma: root/jailbreak, OS comprometido, sensores
  manipulados por hardware.

## 2. Fronteras de confianza

| # | Frontera | Lado de confianza | Lado no confiable | Evaluación |
|---|----------|-------------------|--------------------|------------|
| TB-1 | Sensores → `MotionSensorSource` | Proceso de la app | Entrega del OS (timestamps, batching, suspensión screen-off) | El OS puede retrasar/agrupar eventos; la app preserva `SensorEvent.timestamp` y cuenta descartes. No se asume muestreo nominal garantizado. |
| TB-2 | OS → ciclo de vida del servicio | La app quiere correr siempre | Android puede matar el proceso (Doze, force-stop, reboot) | Mitigado con specialUse foreground service + START_STICKY + nueva sesión; sin garantía tras force-stop/reboot (declarado, sin BootReceiver). |
| TB-3 | App → almacenamiento local | Mismo sandbox de app | Acceso externo solo con root/backup | DB excluida de backup/transfer; sin red. Con root, DAT-01/DAT-03 son legibles y modificables — fuera del modelo de amenaza. |
| TB-4 | UI → `EnrollmentManager` | Estado persistido en SharedPreferences | Entradas del usuario (start/cancel/finish/reset) | Validadas por la máquina de estados; reset requiere confirmación; finish deshabilitado sin vectores. |
| TB-5 | Modelo → acciones (futuro) | `Scorer` produce score/umbral | Cualquier actuador que decida sobre el dispositivo | **No existe actuador hoy**: el score se registra, nunca dispara acciones. Esta frontera es donde el falso positivo se convertiría en daño; debe evaluarse antes de implementar Reactor. |

No existe frontera de red: es una decisión de diseño explícita que elimina la
clase completa de amenazas de exfiltración remota.

## 3. Flujos de datos que cruzan fronteras

| Flujo | Cruza | Datos | Clasificación |
|-------|-------|-------|---------------|
| Eventos de sensor → canal acotado | TB-1 | Aceleración lineal + giroscopio crudos | Conductual sensible (transitorio, ≤10 min) |
| Ventanas → Room DB | interno | Vectores de 29 features + metadata | Biometría conductual implícita (30 días) |
| Baseline → AtomicFile | interno | Árboles de aislamiento + umbral | Perfil del owner (persistente) |
| Score → score_logs | interno | Score, umbral, flag de anomalía | Evidencia de decisión |
| Notificación persistente → usuario | TB-2 (visual) | Estado del servicio | Pública (no sensible) |
| (Futuro) Score → Reactor → notificación/bloqueo | TB-5 | Decisión + acción | Crítica |

Ningún flujo clasificado como sensible abandona el dispositivo.

## 4. Puntos de entrada del sistema

1. Inicio manual del servicio de captura (UI).
2. Flujo de enrollment (start / cancel / finish / reset) — único punto donde
   el modelo cambia.
3. Callbacks de `SensorManager` — entrada continua controlada por el OS.
4. Recovery post-kill de Android (`START_STICKY`) — nueva sesión automática.
5. (Futuro) Triggers de WorkManager y eventos de accesibilidad — hoy no existen.

## 5. Supuestos del diseño

- El dispositivo ya fue desbloqueado por el mecanismo nativo; PatternGuard es
  una capa posterior, no un sustituto.
- Existe un único owner cuyo comportamiento es razonablemente estable.
- El sandbox de Android está íntegro (sin root); el OS entrega sensores con
  honestidad.
- El owner no usará el dispositivo de forma sostenidamente atípica durante
  períodos largos (limitación inherente del enfoque one-class).
- Ninguna garantía de seguridad depende de la red, de un backend o de terceros.

## 6. Amenazas de frontera y respuesta

| Amenaza | Frontera | Respuesta actual | Estado |
|---------|----------|------------------|--------|
| Exfiltración remota de datos conductuales | red | Eliminada por diseño: sin permiso de Internet | Cerrada |
| Lectura/alteración de DB o modelo con root | TB-3 | Fuera de modelo de amenaza; declarado | Declarada |
| Baseline contaminado durante enrollment | TB-4 | Enrollment manual + split calibración; sin validación de calidad | Parcial — gap declarado |
| Detención silenciosa del servicio | TB-2 | Notificación persistente + START_STICKY + nueva sesión | Parcial — force-stop/reboot sin cobertura |
| Daño por falso positivo (bloqueo del owner) | TB-5 | Eliminada por no existir actuador | Cerrada hoy; se reabre al implementar Reactor |
| Envenenamiento por reentrenamiento automático | TB-5 | Eliminada: no hay reentrenamiento automático | Cerrada hoy |
| Sensores manipulados a nivel hardware/OS | TB-1 | Sin defensa; supuesto de plataforma íntegra | Declarada |

## 7. Límites declarados del sistema

- La detección es **observacional**: registra anomalías, no las impide.
- Las pruebas no establecen claims de identidad ni autenticación; el esquema de
  extracción y la selección de modelo siguen en evaluación.
- La entrega de sensores con pantalla apagada y el batching son
  device-specific; no hay medición exhaustiva por dispositivo.
- La conformidad documentada no prueba que el sistema sea ético ni seguro en
  producción; es evidencia para un capstone en estado experimental.
