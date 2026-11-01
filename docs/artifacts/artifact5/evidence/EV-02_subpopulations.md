# PatternGuard — Artifact 2: Subpopulations for Bias Evaluation

> Análisis de subpoblaciones: qué datos personales están presentes, su base legal y si se debe evaluar sesgo.

| Subgroup | Attribute present in data? | Legal basis to process | Will be evaluated? | Note / limitation |
|---|---|---|---|---|
| Age | No | N/A — no se recopila | No | No hay campo de edad explícito. Los patrones de uso podrían correlacionar indirectamente con la edad, pero no es una inferencia confiable. Se declara como data gap. |
| Gender | No | N/A — no se recopila | No | No se recopila ni se infiere en esta iteración. |
| National origin | No | N/A — no se recopila | No | No se recopila; fuera del alcance de esta iteración. |
| Disability / motor accessibility needs | Partial | Art. 9 categoría especial — requiere consentimiento explícito o excepción de interés público sustancial; actualmente se procesa implícitamente bajo Art. 6(1)(f) interés legítimo para seguridad del dispositivo. | **Yes** | Riesgo de equidad muy relevante: las discapacidades motoras pueden alterar patrones de touch, scroll y movimiento, aumentando los falsos positivos. Se recomienda evaluar cuando haya datos etiquetados. Mientras tanto, umbral conservador y desbloqueo manual son mitigaciones. |
| Handedness (left/right) | Yes | Derivado de datos de sensores/touch bajo Art. 6(1)(f) interés legítimo; no es categoría especial por sí mismo. | **Yes** | La lateralidad afecta la orientación del dispositivo y los patrones táctiles. El baseline de enrollment debe capturar la lateralidad del propietario; el uso con la otra mano por un intruso puede ser una señal útil, pero también fuente de falsos positivos para usuarios secundarios legítimos. |
| Device model / screen size / hardware generation | Yes | Características del dispositivo recopiladas para normalización de features bajo Art. 6(1)(f) interés legítimo. | **Yes** | Las diferencias de hardware pueden desplazar las distribuciones de features y producir drift del modelo o bloqueos injustos. Se debe evaluar la estrategia de normalización. |
| Age x gender (intersectional) | No | N/A — no se recopila | No | No se recopila; fuera del alcance de esta iteración. |
| Secondary users / intruders (legitimate family vs. impostor) | Yes | Art. 6(1)(f) interés legítimo del propietario para prevención de fraude; no se obtiene consentimiento explícito del usuario secundario, lo que constituye un riesgo residual. | Partial | Diferencia operativa importante pero no un atributo legalmente protegido. Se debe evaluar la equidad hacia usuarios secundarios legítimos (p. ej., familiares) para evitar falsos positivos excesivos. |
| Vulnerable groups (children) | Partial | Los niños que usan el dispositivo son monitoreados implícitamente; pueden aplicarse el Art. 8 GDPR o normas locales de protección infantil. | **Yes** | Si el dispositivo lo usan menores, sus datos conductuales se procesan sin consentimiento parental verificable. Esta brecha debe abordarse antes de la distribución. |

## Notes

- **Atributos protegidos no recopilados explícitamente:** edad, género y origen nacional no están disponibles. No se pueden evaluar sesgos basados en ellos en esta iteración.
- **Atributos sensibles implícitos:** discapacidad motora y edad (inferida indirectamente) pueden manifestarse en los patrones de uso. Estos son los riesgos de equidad más importantes para este sistema.
- **Dual legal basis:** todo atributo que pueda revelar una categoría especial requiere consentimiento explícito (Art. 9 GDPR) o una excepción aplicable, además del interés legítimo del Art. 6(1)(f).
- **Recommendation:** antes de distribuir la app, se debe diseñar un protocolo de evaluación que incluya personas con diferentes capacidades motoras, tamaños de mano, dispositivos y patrones de uso, reportando FAR/FRR/EER por subgrupo cuando sea posible.
