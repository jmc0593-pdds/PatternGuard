# Dossier de gobernanza — Hallazgos del proyecto y preparación de la defensa

Fuente: [Governance Dossier - 25009590.docx](../artifacts/final/Governance%20Dossier%20-%2025009590.docx). Documento complementario: [Preparación de la rúbrica capstone](rubric-prep.es.md).

Preparado el 2026-12-01 a partir del dossier local, cuya fecha de corte de evidencia original es 2026-11-30 y cuyo historial incluye una sincronización del Artefacto 1 del 2026-12-01. Este es un resumen de los hallazgos del dossier, no una nueva auditoría, ejecución de pruebas, opinión legal ni confirmación de que una brecha abierta se haya cerrado. Los números de sección, IDs de evidencia (`E*`) e IDs de brecha (`BR-*`) que aparecen a continuación se refieren al dossier.

## 1. Conclusión general

**Continuar la investigación local acotada; no autorizar producción sin restricciones.** El proyecto demuestra un pipeline de anomalías de movimiento implementado y un análisis de gobernanza sustancial, pero no una eficacia de autenticación validada, cumplimiento operativo ni aseguramiento independiente.

El dossier evalúa más que si la aplicación funciona: pregunta si los datos, decisiones, riesgos, controles y la recomendación de despliegue están respaldados por evidencia. Su distinción central es **diseño documentado ≠ control implementado ≠ control probado ≠ operación sostenida**.

- **Sistema real:** captura local de movimiento en Android, enrolamiento, puntuación con Isolation Forest en Kotlin, revisión local y reentrenamiento. Las ventanas son de 30 segundos; el registro canónico tiene 29 valores y el modelo de movimiento usa 17 entradas.
- **Significado de la salida:** una puntuación de anomalía, no una probabilidad de identidad, prueba de intrusión ni determinación de uso malicioso.
- **Capacidades excluidas actualmente:** bloqueo autónomo del teléfono, captura amplia entre aplicaciones, AccessibilityService, captura de UsageStats, puntuación en la nube y un LLM de terceros. La autenticación nativa de Android permanece independiente.
- **Evaluación de preparación:** 22 filas en la matriz: **0 Cumplido, 14 Parcial, 5 Brecha, 3 Decisión pendiente**. Son hallazgos de preparación condicional, no una certificación ni prueba de que la investigación local sea ilegal.
- **Registro de brechas abiertas:** 19 brechas; 15 bloquean la producción actual sin restricciones, una condiciona la adopción futura de un proveedor, una condiciona el bloqueo futuro y dos conciernen al aseguramiento/entrega.

Fuente: resumen ejecutivo; §§2–3, 6, 8.

## 2. Lo que los nueve artefactos encontraron sobre PatternGuard

| Artefacto | Hallazgo principal del proyecto | Implicación de la evaluación / límite no resuelto |
|---|---|---|
| **A1 — Descripción del sistema y riesgo** | La arquitectura actualizada separa las capas implementadas del trabajo futuro. El inventario evalúa 26 activos con confidencialidad/integridad/disponibilidad, amenazas, controles y riesgos residuales; los límites de confianza TB-1–TB-5 están documentados. Reactor está **fuera de alcance**, con el riesgo de bloqueo futuro mantenido distinto de la capacidad actual. | Un límite de sistema concreto es una fortaleza. Un alto impacto interno no establece la clasificación legal de alto riesgo del AI Act. Explicar el alcance de solo movimiento en lugar de presentar la propuesta original como completamente implementada. (§4.1; E1-01–03; BR-06) |
| **A2 — Procedencia y gobernanza de datos** | Se identifican seis categorías de datos. Las muestras de movimiento en crudo **se persisten en Room**, contrario a la afirmación histórica de que los datos crudos nunca se persisten. La limpieza actual usa un búfer de muestras crudas de diez minutos mientras se ejecuta y una ventana de vectores de 30 días; los registros de puntuación carecen de limpieza demostrada por antigüedad. Existe un cribado de DPIA, pero no una DPIA completa firmada. | El procesamiento local no basta para probar minimización, cifrado, procesamiento lícito o consentimiento. El procesamiento de usuarios secundarios, los registros de consentimiento de participantes y la licencia/propósito de HMOG necesitan resolución. (§4.2; E2-01/02, E9-07/08; BR-04/08/09/10) |
| **A3 — Modelos de terceros y cadena de suministro** | Ni BehaviorVault ni TypingDNA fueron adoptados. BehaviorVault permanece como referencia de arquitectura; su EER estimado del 20–25% no se midió. TypingDNA contiene lenguaje de prueba local/TFLite copiado, inconsistente con una API REST. | El puntuador actual es la implementación Kotlin propia del proyecto. Las evaluaciones de candidatos no deben describirse como integraciones exitosas o pruebas de modelo ejecutadas. La adopción futura necesita revisión separada de procedencia, idoneidad y contratos. (§4.3; E3-01/02; BR-06/16) |
| **A4 — Sesgo y rendimiento** | Los experimentos históricos con HMOG encontraron tasas de falsas alertas del propietario muy desiguales entre tareas. Los umbrales específicos por tarea redujeron la brecha agregada pero redistribuyeron errores y dejaron a muchos propietarios individuales por encima del objetivo. El piloto de Android es una evaluación exploratoria separada y débil. | Es evidencia de un compromiso contextual equidad/seguridad, no prueba de autenticación equitativa. Las etiquetas de tarea de HMOG no son etiquetas de grupo protegido, y los umbrales de tarea oracle no son una mitigación instalada en Android. (§4.4; E4-01–03, E9-02; BR-02/15/17) |
| **A5 — Transparencia y supervisión humana** | Existen documentación técnica, avisos propuestos y arreglos de supervisión. El aviso propuesto dice correctamente que el movimiento inusual no identifica a un intruso. Una respuesta en dos días hábiles y una revisión mensual son objetivos de diseño, no servicios probados. | Las etiquetas locales no establecen revisión independiente, un canal de apelación con personal ni intervención humana efectiva. No afirmar explicaciones SHAP/LIME, confianza de identidad calibrada ni un SLA de soporte en vivo. (§4.5; E5-01; BR-01/13) |
| **A6 — Modelo de amenazas y control de acceso** | STRIDE destaca el envenenamiento del enrolamiento/reentrenamiento, la exposición del almacenamiento y la autoridad de reacción futura excesiva. Tres escenarios de ataque son ejercicios cualitativos de diseño, **no pruebas adversariales ejecutadas**. Los filtros de elegibilidad actuales y la publicación atómica del modelo abordan solo parte del riesgo. | Una puntuación de anomalía baja no establece que los datos de entrenamiento provinieron del propietario. El almacenamiento privado de la app y las copias de seguridad deshabilitadas no prueban cifrado de Room a nivel de aplicación; el reemplazo atómico no es un archivo histórico inmutable de reversión. (§4.6; E6-01–03, E9-05–08; BR-10/15) |
| **A7 — Responsabilidad y escalación** | FAIR registra 12 riesgos; RACI asigna 14 decisiones; siete disparadores definen la escalación. Las estimaciones financieras mezclan prosa en EUR con encabezados en dólares y carecen de calibración empírica. Jorge Cardona es el único contribuidor real. | Los nombres de roles académicos no prueban revisores independientes, funciones de seguridad con personal, aceptación de riesgo firmada ni cobertura 24/7. Distinguir la autoridad de contención, suspensión y reinicio. (§4.7; E7-01; BR-05/07/11) |
| **A8 — Conformidad regulatoria y evidencia** | El mapa histórico de diez obligaciones y las cinco brechas de evidencia se consolidan en la matriz de 22 filas. El código y los informes existentes mejoran la base de evidencia, pero la supervisión, precisión/robustez, registro, DPIA y monitoreo operativo permanecen incompletos. | Ninguna fila se declara Cumplida. La inspección de código, un plan y la prueba operativa tienen distinta fuerza probatoria. La aplicabilidad legal y el acceso del evaluador permanecen sin resolver. (§4.8; E8-01; BR-01–06/12/14) |
| **A9 — Monitoreo y respuesta a incidentes** | Un plan de monitoreo/respuesta de diez señales propone umbrales, severidad, responsables y decisiones de notificación. Explícitamente no demuestra telemetría centralizada, respuesta de guardia con personal ni un servicio de monitoreo ejercitado. | Revisar solo anomalías no puede estimar el FPR del propietario: se necesitan ventanas legítimas representativas. Los informes preliminares de dispositivo/recursos no establecen preparación para producción ni cierran las brechas de respuesta a incidentes. (§4.9; E9-01–04; BR-02/05/15/18) |

## 3. Números que conviene conocer para la defensa

### HMOG histórico: errores contextuales, no precisión actual de Android

Protocolo: Isolation Forest de scikit-learn, ventanas de diez segundos, 29 características, contaminación 0.05, semilla 42, 100 modelos de propietario y divisiones aleatorias 70/30 de ventanas sin holdout temporal. Las tasas reportadas son promedios macro por propietario; las ventanas adyacentes pueden sobreestimar la generalización.

| Resultado HMOG | Hallazgo |
|---|---|
| FPR global base del propietario / TPR de intruso | **4.98% / 14.22%**; AUC global **0.7019** |
| FPR base del propietario: escritura vs mapa | **1.59% vs 12.27%**: brecha de tarea de **10.68 puntos porcentuales** |
| Tras umbrales específicos por tarea | Brecha agregada de FPR por tarea de **0.66 puntos**, pero el **42% de los propietarios** aún supera una brecha individual de tarea de cinco puntos (antes 90%) |
| Compromiso seguridad/usabilidad | El FPR de mapa mejora **12.27% → 5.85%**, mientras el TPR de mapa cae **21.54% → 12.02%**; el FPR de escritura empeora **1.59% → 5.19%** |

El objetivo de equidad elegido reduce las diferencias contextuales de falsas alertas del propietario; no establece simultáneamente una detección de intrusos igual. La equidad por grupo protegido no se midió. El monitor propuesto requiere al menos 30 ventanas legítimas confirmadas por contexto e investigación de una brecha superior a cinco puntos, en cada ajuste y al menos semanalmente. **No está operativo**. (§4.4; E4-01–03)

### Piloto de Android y verificación posterior: mantener las afirmaciones separadas

| Evidencia | Lo que respalda | Lo que no respalda |
|---|---|---|
| Tres sesiones de no propietario: **5/43** alertas de ventanas históricas de participantes vs **1/33** alertas de interior estricto | Las fracciones de alerta descriptivas de **11.6% vs 3.0%** revelan sensibilidad a los límites de traspaso. | TPR validado, precisión de detección estable, replicación independiente o tiempo hasta detección. |
| Control retrospectivo del propietario declarado: **8/420 = 1.90%** | Una fracción descriptiva de alertas del propietario; la sensibilidad de margen cero es 10/427 = 2.34%. | FPR de población verificado independientemente o ground truth fuerte. |
| Bosques exportados idénticos: desviación máxima de puntuación reportada **3.07e-12** | Paridad estrecha de puntuación Kotlin/scikit-learn, incluidas 848 longitudes de ruta por árbol. | Igualdad de entrenamiento, comportamiento del extractor, calibración o calidad de autenticación; se excluye la igualdad exacta de umbrales de división. |
| Comparaciones de CPU/memoria y un par de batería habilitado/deshabilitado | Observaciones preliminares de recursos; contraste de batería aproximadamente **+0.6 puntos porcentuales/hora**. | Costo energético aislado del servicio, eficiencia sostenida, impacto de batería replicado o autonomía proyectada. |

El piloto/demo usó **esquema 1.1.0 con gravedad**; el código actualizado usa **esquema 1.2.0 con aceleración lineal**. El dossier registra la instalación/re-enrolamiento como diferida. No transferir silenciosamente las conclusiones del piloto al nuevo contrato de señal ni afirmar que la corrección mejoró la detección. (§§2.2, 4.4, 4.9; E9-02–04/12/13)

## 4. Brechas prioritarias y qué las cerraría

Estos son requisitos de cierre del dossier, no tareas completadas por este resumen. Las fechas son objetivos propuestos/heredados, no compromisos firmados.

| Grupo de brecha | Evidencia / acción requerida | Responsable y plazo propuesto |
|---|---|---|
| **BR-01/03 — Supervisión y pista de auditoría** | Canal de revisión verificado y auditoría de casos; vincular decisiones con la generación del modelo, contexto/calidad conocidos y razones del revisor. | AI Officer / Compliance / Platform; antes de producción. |
| **BR-02/15/17 — Validez y procedencia del modelo** | Etiquetas representativas, monitoreo contextual, evaluación independiente con holdout, procedencia del ajuste y verificación de las diferencias restantes de entrenamiento/extractor/campos. | Data Science / Platform; antes de producción; objetivo del monitor contextual 2027-01-15. |
| **BR-04/06/08 — Privacidad y alcance legal** | Reevaluar la necesidad/proporcionalidad de la DPIA de solo movimiento, la base legal y los usuarios secundarios; preservar registros de consentimiento válidos donde se dependa de ellos; verificar el uso de HMOG y obtener una revisión legal calificada de aplicabilidad. | Compliance; antes de producción/distribución; objetivo DPIA 2026-12-15. |
| **BR-09/10 — Retención y seguridad** | Reconciliar la documentación con los datos persistidos; aprobar/probar los períodos de eliminación y los límites de la app detenida; verificar la protección del almacenamiento y la robustez en un entorno aislado autorizado. | Platform / Compliance / CISO / Data Science; antes de producción. |
| **BR-05/07/11/14 — Gobernanza operativa** | Asignar capacidad real, ejercitar contención/suspensión, ratificar la moneda FAIR y los supuestos, registrar decisiones y evaluar los requisitos faltantes de gestión de proveedor/desplegador. | AI Officer / Compliance / Business Risk; antes de producción. |
| **BR-12 — Acceso de entrega** | Identificar los snapshots exactos entregados, verificar el acceso de lectura del evaluador y reconciliar los hashes. | Propietario del proyecto; antes de la entrega final. Es una condición de entrega, no un bloqueador de producción actual. |

El bloqueo futuro requiere salvaguardas y aprobación separadas (**BR-13**); la adopción futura de un proveedor requiere revisión separada (**BR-16**). Ninguna es una capacidad implementada actualmente. **BR-19** requiere separadamente una política de uso aceptable aprobada y un proceso de excepción de exportación para el alcance actual, propiedad del CISO y requerido antes de producción (objetivo 2026-12-01). El registro completo de 19 filas, incluidos los límites de aseguramiento/recursos, permanece autoritativo en el dossier §6.

## 5. Preguntas de gobernanza que probablemente importen en la evaluación

1. **"¿Qué revelaron los artefactos más allá de la aplicación funcional?"** Falsas alertas dependientes del contexto, un compromiso usabilidad/detección, procedencia de entrenamiento no verificada, contradicciones de retención, controles de privacidad/supervisión incompletos y brechas de preparación operativa. Apuntar a A2/A4/A6/A8, no solo a la demo.
2. **"¿Es un sistema de autenticación confiable?"** No está establecido. Es una implementación de investigación local de anomalías de movimiento. El piloto físico tiene tres sesiones de no propietario, etiquetas retrospectivas y resultados sensibles a los límites. La autenticación nativa debe permanecer independiente. (§4.4; E9-02)
3. **"¿La mitigación de equidad resolvió el sesgo?"** No. Redujo una brecha agregada de tarea usando etiquetas de tarea HMOG conocidas, empeoró algunos resultados y dejó al 42% de los propietarios por encima del objetivo de brecha individual. No midió la equidad por grupo protegido. (§4.4; E4-03)
4. **"¿Por qué el reentrenamiento aún puede ser envenenado bajo STRICT?"** Ambas políticas excluyen datos confirmados como INTRUDER, pero STRICT puede admitir vectores no puntuados/sin alerta sin una etiqueta OWNER. El filtrado de anomalías no es atribución de identidad. (§4.6; E9-06/07)
5. **"¿Están los datos protegidos porque todo es local?"** El procesamiento solo local reduce la exposición remota, pero las muestras crudas persisten, la limpieza por antigüedad de los registros de puntuación está incompleta y el cifrado de la base de datos a nivel de aplicación no está demostrado. (§4.2; E9-05/07/08)
6. **"¿Se probaron los ataques y los modelos de terceros?"** Los escenarios de ataque citados son predicciones de diseño; las cifras de modelos candidatos no son validación ejecutada. La paridad de puntuación Kotlin es una verificación reportada diferente, de alcance estrecho. (§§4.3–4.6; E3-01/02, E6-02/03, E9-12)
7. **"¿Es legalmente de alto riesgo o conforme?"** Ninguna conclusión está establecida. El tratamiento de alto riesgo es una hipótesis académica conservadora; la aplicabilidad depende del propósito real, rol, jurisdicción y ley vigente. NIST es guía voluntaria y no se reclama certificación ISO. (§2.3; BR-06)
8. **"¿Quién realmente acepta el riesgo y responde a incidentes?"** El documento propone roles responsables, pero hay un solo contribuidor real, sin aseguramiento independiente demostrado ni servicio 24/7 con personal, y las aprobaciones permanecen pendientes. (§4.7; BR-05/07/11)
9. **"¿Por qué la matriz tiene cero filas Cumplidas?"** Evalúa la preparación operativa respaldada por evidencia, no solo la existencia de documentos o código. El progreso parcial se reconoce sin elevar controles incompletos a operación conforme. (§3)
10. **"¿Qué decisión de despliegue se sigue?"** Continuar la investigación acotada con consentimiento apropiado y acceso nativo de Android preservado; no autorizar producción sin restricciones hasta que las brechas bloqueantes tengan cierre verificable y aprobación. (§§1, 6)

## 6. Cómo usar esta perspectiva junto con la rúbrica capstone

- **Fortalezas a demostrar:** límites explícitos de arquitectura y activos; un pipeline local implementado; métricas históricas reproducibles; reconocimiento de compromisos equidad/seguridad; evidencia trazable; límites honestos y requisitos de cierre concretos.
- **Afirmaciones a evitar:** "la detección de intrusos está validada", "el sesgo está resuelto", "STRICT garantiza entrenamiento solo del propietario", "local significa cifrado/conforme", "los ataques fueron bloqueados con éxito" o "los roles y planes prueban preparación operativa".
- **Mantener las rúbricas distintas:** la [rúbrica de gobernanza](../artifacts/final/rubric.md) premia la integración documental, precisión técnica/regulatoria, trazabilidad, utilidad para decisiones, honestidad sobre límites y defensa oral. La rúbrica capstone evalúa separadamente funcionalidad, ingeniería, técnicas de IA y experimentación. La evidencia de gobernanza complementa esos criterios; no reemplaza la validación del modelo.
- **Narrativa de defensa:** "La implementación funciona dentro de un alcance de investigación acotado. Los artefactos muestran dónde su evidencia es fuerte, dónde no respalda afirmaciones de despliegue y qué debe verificarse antes de expandir su autoridad."

### Problemas de consistencia de la fuente a reconocer

La portada/pie del dossier local aún dice **v1.2**, mientras su historial registra **v1.3** para la actualización A1 del 2026-12-01. El Anexo B contiene enlaces compartidos, aunque el texto circundante aún describe las URLs compartidas como pendientes. Este resumen no infiere subidas faltantes ni acceso exitoso: **la versión exacta entregada y los permisos del evaluador aún necesitan reconciliación**. Estas son observaciones de control documental/acceso, no nuevos hallazgos de que los controles de la aplicación fallaron.
