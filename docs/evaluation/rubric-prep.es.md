# Preparación de la rúbrica — Defensa capstone (Luis Leal)

Fuente: `rúbrica capstone Luis Leal.pdf`. Total 100 pts + hasta 25 de bonificación.
Este archivo mapea cada criterio con la evidencia del proyecto y las preguntas anticipadas.
Preparado el 2026-12-01, alineado con `docs/presentations/final/`.

Perspectiva complementaria: [Dossier de gobernanza — hallazgos del proyecto y preparación de la defensa](governance-dossier-summary.es.md) resume los nueve artefactos, los límites de evidencia, las brechas abiertas y las preguntas de gobernanza relevantes para la defensa.

## 1. Funcionalidad y objetivos (25 pts)

Subpuntajes: objetivo general (10) · objetivos específicos (10) · casos borde/errores (5).

**Evidencia:**
- App funcionando: servicio de captura, flujo de enrolamiento, puntuación, cola de revisión, diagnósticos — capturas reales en `docs/presentations/final/screenshots/`.
- Casos borde manejados: rechazo por versión de esquema de enrolamientos obsoletos (1.1.0→1.2.0 fuerza re-enrolamiento), etiquetas "fuente no observada" para dimensiones faltantes, estado `Recovery required` en Ajustes, contadores de muestras rechazadas/tardías/inválidas en Diagnósticos.
- Las puertas de validación se niegan a mezclar silenciosamente distribuciones — una decisión deliberada de corrección.

**Preguntas anticipadas:**
- *"¿Detecta intrusos?"* → Solo evidencia exploratoria: 1/33 alertas de ventana interior, fracción de falsas alertas del propietario del 1.90%, 3 sesiones no pueden establecer detección. Decirlo claramente — la rúbrica premia el alcance funcional, no las afirmaciones infladas.
- *"¿Qué funciona de extremo a extremo?"* → Captura → vectores de 29 dimensiones → Room → puntuación → alertas por umbral → cola de revisión → worker de reentrenamiento. Demo en vivo.

**Brecha a mencionar si preguntan:** los canales de tacto/uso están reservados en el esquema pero no se recolectan (entregable de solo movimiento).

## 2. Calidad técnica (20 pts)

Subpuntajes: estructura (5) · modularidad/reuso (5) · nomenclatura/legibilidad (5) · gestión de dependencias (5).

**Evidencia:**
- Repo de tres módulos: app `android/`, librerías JVM reutilizables `kotlinAlgorithm/` (`lib`, `featureExtractor`, `benchmarks`), `prototype/` en Python.
- `lib` es **Kotlin puro sin dependencias** (`org.json` solo para tests); el build compuesto consume fuentes — historia de dependencias limpia.
- `docs/architecture/` documenta componentes, ciclo de vida del modelo, esquema de características, contratos de señal.
- AGENTS.md por módulo documenta contratos de build/test/verificación.

## 3. Técnicas de IA (20 pts) — vía "entrenamiento de modelo"

Subpuntajes: preprocesamiento (5) · división train/val/test (3) · selección/configuración del modelo (6) · entrenamiento documentado (6).

**Evidencia:**
- Isolation Forest implementado desde cero en Kotlin puro: árboles de aislamiento, longitud de ruta, normalizador `c(n)`, puntuación `2^(-E(h)/c(n))`.
- **Paridad vs scikit-learn: desviación máxima 3.07e-12** sobre 848 longitudes de ruta + puntuaciones (`docs/results/iforest-python-parity-2026-11-30.md`).
- Prototipo en Python validado con HMOG público antes del port; división enrolamiento→train→validación(umbral)→test definida.
- Justificación lista: detección de anomalías de una clase porque no existen datos etiquetados de "intruso" — respuesta sólida para "¿por qué Isolation Forest?".

**Punto débil (ser honesto):** la calibración del umbral es por dispositivo desde el enrolamiento; aún no hay EER/FAR/FRR validado — señalado en próximos pasos.

## 4. Experimentación y evaluación (15 pts)

Subpuntajes: diseño del experimento (4) · métricas (4) · ejecución/registro (4) · análisis (3).

**Evidencia — cinco informes de resultados fechados en `docs/results/`:**
- Piloto en dispositivo físico: 3 sesiones de participantes, control retrospectivo del propietario (420 ventanas), análisis de sensibilidad a límites (11.6% → 3.0% bajo selección de interior estricto).
- A/B de CPU/memoria: 3 ejecuciones, metodología `/proc/stat` + `dumpsys meminfo`.
- Batería: descarga en reposo pareada habilitado/deshabilitado (~0.6 pts/h de delta), con advertencias explícitas de ruido.
- Reconciliación de gravedad: corrección a nivel de contrato con verificación en ambos objetivos.
- Cada informe documenta procedencia, script de reproducción y limitaciones — este es el diferenciador más fuerte.

**Pregunta anticipada:** *"¿Por qué no hay una métrica de precisión real?"* → No existe un dataset público propietario-vs-intruso; las etiquetas retrospectivas son aproximadas; se eligió un análisis honesto de límites sobre números de precisión fabricados.

## 5. Documentación (10 pts)

README (build/test/privacidad), AGENTS.md por módulo, `docs/architecture/`, `docs/results/`, mockups+capturas en `docs/ui/`, handoff del prototipo + README. Cubierto.

## 6. Demo y presentación (10 pts)

- Demo: app en el AVD `PatternGuard` (o Pixel 8) — estado, captura corriendo, diagnósticos con contadores en vivo, ajustes, revisión.
- Deck: `docs/presentations/final/slides_vivid.html` (15 diapositivas) o exportación `slides.pdf`.
- Practicar la narrativa de números honestos: los resultados del piloto son exploratorios, no afirmaciones de precisión.

## Penalizaciones a evitar

| Riesgo | Mitigación |
|---|---|
| **Discrepancia con la propuesta (−15): tacto/uso fuera de alcance** | Justificar explícitamente: reducción de alcance documentada en `docs/results/physical-device-pilot-2026-11-28.md` ("fuera del alcance capstone establecido") + `.devin/rules/capstone-scope.md`; la UI de consentimiento ya dice "Touch is not collected". Enmarcarlo como acotación deliberada y documentada — no omisión silenciosa. |
| Dependencias no especificadas (−5) | `prototype/requirements.txt`, catálogos de versiones de Gradle — cubierto. |
| Sin instrucciones (−5) | Comandos de build/test en README por módulo — cubierto. |

## Bonificaciones a reclamar (tope +15 total)

- **Tests automatizados (+4)**: `:lib:test` incl. `SklearnParityTest`, `:featureExtractor:test`, tests unitarios de la app, tests instrumentados (`PipelineInstrumentedTest`, `ServiceCaptureInstrumentedTest`, tests de ciclo de vida), `tests/` de Python.
- **Consideraciones de eficiencia/optimización (+3)**: módulo JMH `benchmarks`, informes de medición de CPU/memoria/batería.
- **Documentación excepcional (+3)**: informes de evidencia fechados con scripts de reproducción y limitaciones explícitas.
- Despliegue (+5): no aplica — app en dispositivo, sin backend; no reclamar.
- Publicación open-source/dataset (+5): no reclamado.

## Preguntas difíciles probables — respuestas cortas

1. *"¿Por qué la detección casi siempre falló?"* → Señal de solo movimiento + umbral calibrado con el propietario; las ventanas de participantes puntuaron por debajo del umbral. Documentado honestamente; multi-señal es el siguiente experimento.
2. *"¿11.6% o 3.0% es la tasa de detección real?"* → Ninguna es una tasa validada: selección con límites inclusivos vs interior estricto; la dispersión misma muestra sensibilidad a los límites — un hallazgo, no un fallo.
3. *"¿Solo envolvieron scikit-learn?"* → No: port desde cero a Kotlin, verificado contra sklearn hasta 3e-12; RNG de entrenamiento/divisiones diferentes documentados como fuera de alcance.
4. *"¿Por qué AccessibilityService en la propuesta pero no en la app?"* → Decisión de privacidad + alcance; la captura de accesibilidad a nivel de sistema fue excluida deliberadamente y la UI de consentimiento lo refleja.
5. *"¿Costo de batería?"* → ~0.6 pts/h de delta en reposo, una sola ejecución pareada — preliminar; la atribución con batterystats es el siguiente paso documentado.
