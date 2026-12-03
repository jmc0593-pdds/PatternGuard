# PatternGuard — Artifact 2: DPIA Screening

> Screening de Evaluación de Impacto en Protección de Datos (DPIA) para el sistema completo PatternGuard.

## Scope

The DPIA is performed **once for the whole system**, not per dataset. The risk arises from the combined processing and the automated decision, not from a single data source (GDPR Art. 35).

## Screening criterion

| Screening criterion | Answer | Note |
|---|---|---|
| Automated decision with significant effect on people? | **Yes** | El sistema toma decisiones automatizadas (bloquear dispositivo, enviar alerta, registrar evento) a partir de scores de anomalía. Bloquear el acceso al dispositivo es un efecto significativo para el usuario actual. La intervención humana solo es posible a posteriori mediante el mecanismo de desbloqueo controlado por el propietario. |
| Large-scale processing of personal data? | **Partial** | A nivel de un solo dispositivo el volumen es pequeño. Sin embargo, si la app se distribuye ampliamente y procesa continuamente datos biométricos conductuales de muchos usuarios, el despliegue se vuelve de gran escala. El procesamiento también es continuo y a largo plazo. |
| Special categories or vulnerable groups? | **Yes** | Los datos biométricos conductuales usados para identificar o verificar a una persona física son una categoría especial bajo el GDPR Art. 9. Niños, personas con discapacidades u otros usuarios secundarios legítimos del dispositivo pueden ser monitoreados sin consentimiento explícito. |
| Systematic monitoring of individuals? | **Yes** | El monitoreo en segundo plano y continuo de gestos táctiles, movimiento del dispositivo, uso de apps y dinámica de escritura es sistemático y permanente mientras el servicio esté activo. |
| Combining or matching datasets? | **Yes** | El sistema combina múltiples fuentes de datos (acelerómetro, giroscopio, eventos de accesibilidad/touch, usage stats) en vectores de features unificados y un único perfil del propietario. La combinación aumenta el riesgo de reidentificación y perfilado. |
| **CONCLUSION: DPIA REQUIRED** | **Yes — DPIA is required** | PatternGuard procesa datos biométricos conductuales de categoría especial, toma decisiones automatizadas con efectos significativos, monitorea sistemáticamente a las personas y combina múltiples fuentes de datos. Se requiere una DPIA completa antes del despliegue. |

## Identified risks and main mitigations

| Risk | Severity | Mitigation |
|---|---|---|
| Falso positivo: bloqueo del propietario legítimo | Alta | Umbral conservador, calibración con validación FAR/FRR/EER, reentrenamiento periódico, opción de desbloqueo manual. |
| Procesamiento de datos biométricos sin base legal sólida | Alta | Solicitar consentimiento explícito al habilitar el servicio; documentar el interés legítimo en la DPIA completa. |
| Captura de datos de terceros (familiares, niños, intrusos) sin consentimiento | Media-Alta | Procesamiento 100 % on-device; no se transmite ni almacena datos crudos de terceros más allá de la ventana de feature extraction; evaluar impacto en subpoblaciones. |
| Rechazo en Google Play por uso de `AccessibilityService` | Media | Documentar explícitamente el propósito de seguridad; cumplir la política "Accessibility API — Permitted Use". |
| Sesgo contra personas con discapacidad motora o necesidades de accesibilidad | Media | Evaluación de subpoblaciones, umbral conservador, opciones de exclusión por app, monitoreo de falsos positivos. |
| Exfiltración de datos si el modelo o logs se exportan | Media | No incluir exportación por defecto; cifrar modelos y logs locales; restringir backups. |

## Additional notes

- La decisión automatizada se produce en tiempo real y no incluye intervención humana previa. Esto justifica una DPIA completa.
- El dataset HMOG (DAT-04) se usa únicamente para validación del algoritmo en el entorno de desarrollo; no se distribuye ni procesa en producción.
- El riesgo residual más importante es la ausencia de consentimiento explícito de usuarios secundarios legítimos del dispositivo. Se recomienda advertir claramente al propietario y ofrecer una lista blanca de usuarios secundarios o una opción para pausar el monitoreo.
