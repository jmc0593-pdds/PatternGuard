import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyBboxPatch, FancyArrowPatch

fig, ax = plt.subplots(figsize=(16, 20))
ax.set_xlim(0, 100)
ax.set_ylim(0, 130)
ax.axis("off")

CAPTURA = "#D6EAF8"; PROC = "#FDEBD0"; DATOS = "#D5F5E3"
ML = "#E8DAEF"; REAC = "#FADBD8"; EXT = "#F2F3F4"
EDGE = "#2C3E50"

def box(x, y, w, h, lines, fc, fontsize=11, title_bold=True, ec=EDGE):
    ax.add_patch(FancyBboxPatch((x, y), w, h,
                 boxstyle="round,pad=0.4", fc=fc, ec=ec, lw=1.8))
    text = "\n".join(lines)
    ax.text(x + w/2, y + h/2, text, ha="center", va="center",
            fontsize=fontsize, color="#1B2631",
            fontweight="bold" if title_bold else "normal")

def arrow(x1, y1, x2, y2, label=None, color="#34495E", style="-|>", lw=2.0, ls="-"):
    ax.add_patch(FancyArrowPatch((x1, y1), (x2, y2), arrowstyle=style,
                 mutation_scale=22, lw=lw, color=color, linestyle=ls))
    if label:
        ax.text((x1+x2)/2 + 1.5, (y1+y2)/2, label, fontsize=10,
                color="#922B21", fontweight="bold")

def layer(x, y, w, h, title):
    ax.add_patch(FancyBboxPatch((x, y), w, h, boxstyle="round,pad=0.4",
                 fc="white", ec="#7F8C8D", lw=1.2, alpha=0.35, zorder=0))
    ax.text(x + w/2, y + h - 1.2, title, ha="center", fontsize=13,
            fontweight="bold", color="#2C3E50")

# ---------- CAPA CAPTURA ----------
layer(8, 84, 84, 42, "CAPA DE CAPTURA DE SEÑALES")
box(12, 108, 36, 12, ["CMP-01 · ForegroundService",
    "SRC-01 · SensorManager",
    "Acelerómetro + Giroscopio"], CAPTURA)
box(52, 108, 36, 12, ["CMP-02 · AccessibilityService",
    "SRC-02 · Touch / Scroll / Swipe",
    "(system-wide)"], CAPTURA)
box(12, 92, 36, 12, ["CMP-03 · IME personalizado",
    "SRC-03 · Typing dynamics",
    "(fase futura)"], CAPTURA, fontsize=10)
box(52, 92, 36, 12, ["CMP-04 · UsageStatsCollector",
    "SRC-04 · UsageStatsManager",
    "Sesiones + apps usadas"], CAPTURA, fontsize=10)

# ---------- FEATURE EXTRACTOR ----------
layer(8, 66, 84, 14, "PROCESAMIENTO")
box(30, 68, 40, 9, ["CMP-05 · FeatureExtractor",
    "Ventanas de N seg → vector de features",
    "(media/std acel., vel. swipe, dwell, presión, sesión)"], PROC, fontsize=10)

# ---------- PERSISTENCIA ----------
layer(8, 50, 84, 12, "PERSISTENCIA (on-device)")
box(12, 52, 34, 7, ["DAT-01 · Room DB (SQLite)",
    "Buffer de feature vectors + log de eventos"], DATOS, fontsize=10)
box(54, 52, 34, 7, ["DAT-02 · SharedPreferences",
    "Umbral + estado enrollment   |   DAT-03 · Modelo serializado"], DATOS, fontsize=9)

# ---------- ML ----------
layer(8, 30, 84, 16, "MODELO DE ML (Kotlin puro, on-device)")
box(12, 33, 24, 9, ["CMP-06 · Enrollment",
    "Calibración del baseline",
    "del owner"], ML, fontsize=10)
box(38, 33, 24, 9, ["MOD-01 · Isolation Forest",
    "Árboles de aislamiento",
    "path length → score"], ML)
box(64, 33, 24, 9, ["CMP-07 · WorkManager",
    "Reentrenamiento periódico",
    "ventana deslizante"], ML, fontsize=10)

# ---------- REACTOR ----------
ax.add_patch(plt.Polygon([[50, 27], [62, 20], [50, 13], [38, 20]],
             closed=True, fc=REAC, ec=EDGE, lw=1.8))
ax.text(50, 20, "CMP-08 · Reactor\nscore < umbral?", ha="center",
        va="center", fontsize=10, fontweight="bold", color="#1B2631")

# ---------- ACCIONES ----------
box(6, 3, 26, 7, ["ACT-01", "Notificación al usuario"], REAC, fontsize=10)
box(37, 3, 26, 7, ["ACT-02", "Bloqueo del dispositivo"], REAC, fontsize=10)
box(68, 3, 26, 7, ["ACT-03", "Log de evento → Room DB"], REAC, fontsize=10)

# ---------- TITULO ----------
ax.text(50, 129, "PATTERNGUARD — Arquitectura e inventario de componentes",
        ha="center", fontsize=16, fontweight="bold", color="#1B2631")

# ---------- FLECHAS ----------
arrow(48, 112, 50, 77.5)   # CMP-01 -> FE (borde interno)
arrow(52, 112, 50, 77.5)   # CMP-02 -> FE (borde interno)
arrow(30, 92, 50, 77.5)
arrow(70, 92, 50, 77.5)
arrow(50, 68, 50, 59)
arrow(29, 52, 24, 42)   # DB -> Enrollment
arrow(29, 52, 76, 42)   # DB -> WorkManager
arrow(50, 52, 50, 42)   # DB -> IF (scoring)
arrow(36, 37.5, 38, 37.5)   # Enrollment -> IF
arrow(64, 37.5, 62, 37.5)   # WM -> IF
arrow(50, 33, 50, 27)   # IF -> Reactor
arrow(40, 17, 20, 10, "Sí (anómalo)")
arrow(50, 13, 50, 10, "Sí (grave)")
arrow(60, 17, 80, 10, "Siempre")

# External dependencies note
ax.text(50, 0.5,
        "Dependencias externas: EXT-01 Android OS (permisos Accessibility, PACKAGE_USAGE_STATS, FOREGROUND_SERVICE)  |  "
        "DAT-04 Dataset público HMOG/UCI HAR (solo prototipado en Python)",
        ha="center", fontsize=10, color="#566573", style="italic")

plt.tight_layout()
plt.savefig("pattern_guard_diagram_v2.png", dpi=160, bbox_inches="tight",
            facecolor="white")
print("OK")
