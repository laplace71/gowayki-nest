#!/usr/bin/env python3
"""Genera docs/Wayki_Nest_Exposicion.pptx siguiendo el Informe del Trabajo Final
(TECSUP · Programación en Móviles 2026-02 · Waiky Nest · Equipo Visionarios).

Ejecutar: python3 scripts/generar_exposicion.py
"""

from pathlib import Path

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.util import Inches, Pt

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs" / "Wayki_Nest_Exposicion.pptx"
SHOTS = ROOT / "docs" / "screenshots"

BG = RGBColor(0x12, 0x13, 0x1A)
SURFACE = RGBColor(0x1E, 0x1F, 0x2A)
SURFACE2 = RGBColor(0x2A, 0x2B, 0x38)
TEXT = RGBColor(0xE8, 0xE9, 0xF2)
MUTED = RGBColor(0xA0, 0xA3, 0xB8)
PRIMARY = RGBColor(0x9B, 0xA3, 0xC0)
ACCENT = RGBColor(0xB9, 0xA7, 0xD6)
GREEN = RGBColor(0x8F, 0xC7, 0xA8)
RED = RGBColor(0xCF, 0x66, 0x79)
FONT = "DejaVu Sans"
MONO = "DejaVu Sans Mono"

prs = Presentation()
prs.slide_width = Inches(13.333)
prs.slide_height = Inches(7.5)
BLANK = prs.slide_layouts[6]


def rect(slide, x, y, w, h, fill=SURFACE, line=None):
    shape = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h))
    shape.fill.solid()
    shape.fill.fore_color.rgb = fill
    if line is None:
        shape.line.fill.background()
    else:
        shape.line.color.rgb = line
        shape.line.width = Pt(1)
    return shape


def text(slide, x, y, w, h, value, size=16, color=TEXT, bold=False, font=FONT,
         align=PP_ALIGN.LEFT, valign=MSO_ANCHOR.TOP, spacing=1.12, italic=False):
    box = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    frame = box.text_frame
    frame.word_wrap = True
    frame.vertical_anchor = valign
    frame.margin_left = frame.margin_right = Inches(0.02)
    frame.margin_top = frame.margin_bottom = Inches(0.02)
    for i, line in enumerate(value.split("\n")):
        p = frame.paragraphs[0] if i == 0 else frame.add_paragraph()
        p.text = line
        p.alignment = align
        p.line_spacing = spacing
        p.space_after = Pt(4)
        for run in p.runs:
            run.font.name = font
            run.font.size = Pt(size)
            run.font.bold = bold
            run.font.italic = italic
            run.font.color.rgb = color
    return box


def bullets(slide, x, y, w, h, items, size=14, color=TEXT, gap=8):
    box = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    frame = box.text_frame
    frame.word_wrap = True
    frame.margin_left = frame.margin_right = Inches(0.02)
    for i, item in enumerate(items):
        p = frame.paragraphs[0] if i == 0 else frame.add_paragraph()
        p.text = "•  " + item
        p.line_spacing = 1.1
        p.space_after = Pt(gap)
        for run in p.runs:
            run.font.name = FONT
            run.font.size = Pt(size)
            run.font.color.rgb = color
    return box


def new_slide():
    slide = prs.slides.add_slide(BLANK)
    rect(slide, 0, 0, 13.333, 7.5, BG)
    return slide


def footer(slide, label, page):
    rect(slide, 0, 7.08, 13.333, 0.015, SURFACE2)
    text(slide, 0.6, 7.12, 10.0, 0.25,
         "Waiky Nest · Equipo Visionarios · Exposición de la funcionalidad de la app · " + label,
         size=9, color=MUTED)
    text(slide, 12.1, 7.12, 0.65, 0.25, f"{page:02d}", size=9, color=MUTED, align=PP_ALIGN.RIGHT)


def header(slide, kicker, title, subtitle, member=None):
    rect(slide, 0.6, 0.42, 0.09, 0.95, ACCENT)
    text(slide, 0.85, 0.4, 11.8, 0.3, kicker.upper(), size=11, color=ACCENT, bold=True)
    text(slide, 0.85, 0.7, 11.8, 0.62, title, size=28, color=TEXT, bold=True)
    if subtitle:
        text(slide, 0.87, 1.34, 11.7, 0.36, subtitle, size=12.5, color=MUTED)
    if member:
        rect(slide, 9.6, 0.4, 3.15, 0.4, SURFACE2)
        text(slide, 9.68, 0.45, 3.0, 0.3, member, size=10.5, color=PRIMARY,
             bold=True, align=PP_ALIGN.CENTER)


def card(slide, x, y, w, h, title, accent=ACCENT):
    rect(slide, x, y, w, h, SURFACE)
    rect(slide, x, y, 0.06, h, accent)
    text(slide, x + 0.25, y + 0.17, w - 0.4, 0.35, title.upper(), size=12, color=accent, bold=True)
    return x + 0.25, y + 0.6, w - 0.5, h - 0.78


def photo(slide, name, x, y, w, h, caption):
    rect(slide, x, y, w, h, SURFACE)
    path = SHOTS / name
    if path.exists():
        from PIL import Image
        with Image.open(path) as im:
            iw, ih = im.size
        scale = min((w - 0.4) / iw, (h - 0.9) / ih)
        pw, ph = iw * scale, ih * scale
        slide.shapes.add_picture(str(path), Inches(x + (w - pw) / 2), Inches(y + 0.42),
                                 width=Inches(pw), height=Inches(ph))
    text(slide, x + 0.2, y + h - 0.38, w - 0.4, 0.28, caption, size=10, color=MUTED,
         align=PP_ALIGN.CENTER, italic=True)


def rows(slide, items, y=1.95, h=0.69, gap=0.075, x=0.7, w=11.95, size=12.5):
    for label, value in items:
        rect(slide, x, y, w, h, SURFACE)
        text(slide, x + 0.22, y + 0.08, 3.25, h - 0.12, label, size=size, color=TEXT, bold=True)
        text(slide, x + 3.5, y + 0.08, w - 3.75, h - 0.12, value, size=size - 0.5, color=MUTED)
        y += h + gap


page = 1

# 01 — Portada
s = new_slide()
rect(s, 0, 0, 13.333, 0.22, ACCENT)
text(s, 0.9, 0.95, 11.6, 0.35, "TECSUP · DISEÑO Y DESARROLLO DE SOFTWARE", size=13, color=ACCENT, bold=True)
text(s, 0.85, 1.5, 11.6, 1.1, "Waiky Nest", size=58, color=TEXT, bold=True)
text(s, 0.9, 2.65, 11.4, 0.85,
     "Aplicación móvil para comunicación, seguimiento de recorridos y alertas de seguridad",
     size=20, color=PRIMARY)
rect(s, 0.9, 3.8, 11.5, 0.04, SURFACE2)
text(s, 0.9, 4.1, 11.4, 1.15,
     "Programación en Móviles · 2026-02     |     Equipo Visionarios\n"
     "Docente: Dennis Elfer Apaza Huarcaya     |     Arequipa, Perú · 2026",
     size=15, color=MUTED)
rect(s, 0.9, 5.8, 11.5, 0.68, SURFACE)
text(s, 1.15, 5.96, 11.0, 0.4,
     "Exposición del trabajo final: funcionalidad de la app · una sección por integrante",
     size=14, color=TEXT)
footer(s, "Portada", page); page += 1

# 02 — Orden de exposición
s = new_slide()
header(s, "Orden de exposición", "Seis integrantes, seis secciones de la app",
       "Cada expositor presenta la parte que implementó, según la división de tareas del informe")
orden = [
    ("Melany Quispe Lope", "Analista de Negocio · 65%", "Introducción, módulos y requerimientos de la app"),
    ("Daixa Mamani Yucra", "Diseñadora UI/UX · 100%", "Diseño de la app y módulo S.O.S en el mapa"),
    ("Rodrigo Ttito Suni", "Analista de Negocio · 90%", "Recorrido y mapa: seguimiento GPS y calidad"),
    ("Eduardo Paricahua Morales", "Desarrollador Full Stack · 100%", "Comunicación en tiempo real y notas de voz"),
    ("Fabrizzio Vizcardo Añari", "Desarrollador Full Stack · 100%", "Acceso JWT, turnos, rutas y líneas"),
    ("Jean Valle Herrera", "Desarrollador Full Stack · 100%", "Configuración, roles y soporte en la app"),
]
y = 1.92
for i, (name, role, sec) in enumerate(orden, 1):
    rect(s, 0.7, y, 11.95, 0.7, SURFACE)
    rect(s, 0.7, y, 0.55, 0.7, SURFACE2)
    text(s, 0.7, y + 0.16, 0.55, 0.35, str(i), size=15, color=ACCENT, bold=True, align=PP_ALIGN.CENTER)
    text(s, 1.42, y + 0.07, 3.15, 0.32, name, size=13, color=TEXT, bold=True)
    text(s, 1.42, y + 0.38, 3.5, 0.28, role, size=10.5, color=MUTED)
    text(s, 5.1, y + 0.16, 7.25, 0.4, sec, size=12.5, color=PRIMARY)
    y += 0.77
footer(s, "Orden de exposición", page); page += 1

# 03 — Introducción
s = new_slide()
header(s, "1. Introducción", "El problema y la solución Waiky Nest",
       "Choferes de combis de Arequipa sin una herramienta que junte comunicación, ruta y seguridad")
cx, cy, cw, ch = card(s, 0.7, 1.95, 5.85, 3.1, "El problema", RED)
bullets(s, cx, cy, cw, ch, [
    "Robos y extorsión sin aviso en la ruta",
    "El chofer no puede sacar el celular: debe mantener las manos en el volante",
    "No hay un canal único para avisar a la central y a otros choferes",
], size=13.5)
cx, cy, cw, ch = card(s, 6.8, 1.95, 5.85, 3.1, "La solución: enfoque audio-first", GREEN)
bullets(s, cx, cy, cw, ch, [
    "Módulos: Inicio, Comunicación, Recorrido, Mapa, Configuración, Soporte técnico y S.O.S",
    "Botón físico ESP32 por Bluetooth que marca la zona de peligro en el mapa",
    "Notas de voz (PTT) para comunicarse sin soltar el timón",
], size=13.5)
rect(s, 0.7, 5.3, 11.95, 1.2, SURFACE)
text(s, 0.95, 5.45, 11.5, 0.3, "OBJETIVO GENERAL", size=11, color=ACCENT, bold=True)
text(s, 0.95, 5.78, 11.5, 0.6,
     "Desarrollar una app móvil que permita a los choferes comunicarse, seguir su recorrido y pedir ayuda "
     "rápido desde el mapa o con un botón físico.", size=14, color=TEXT)
footer(s, "Introducción", page); page += 1

# 04 — Objetivos y requerimientos
s = new_slide()
header(s, "1. Introducción · 2.1 Requerimientos", "Objetivos específicos y requerimientos",
       "Lo que se espera de la app y cómo quedó documentado en el informe")
cx, cy, cw, ch = card(s, 0.7, 1.95, 5.85, 4.7, "Objetivos específicos")
bullets(s, cx, cy, cw, ch, [
    "Aplicar Jetpack Compose y Material Design 3",
    "MVVM con StateFlow y Clean Architecture escalable",
    "API REST con JWT y WebSocket para GPS y chat",
    "Integrar el botón S.O.S con el mapa y el ESP32 por BLE",
    "Persistencia local y sincronización",
    "Realizar el backend Spring Boot y el panel administrativo",
], size=13, gap=9)
cx, cy, cw, ch = card(s, 6.8, 1.95, 5.85, 4.7, "Requerimientos funcionales y no funcionales", GREEN)
text(s, cx, cy, cw, ch,
     "RF01  Login con autenticación JWT\n"
     "RF02  Unidad en el mapa con GPS por WebSocket\n"
     "RF03  Chat y mensajes de voz (PTT)\n"
     "RF04  S.O.S: tres toques = alerta en el mapa;\n"
     "       un toque = grabar voz\n"
     "RF05  Consulta de turnos, rutas y líneas\n\n"
     "RNF01  Uso con voz y manos libres (audio-first)\n"
     "RNF02  Alerta visible en máximo 1 minuto",
     size=11.5, color=PRIMARY, font=MONO, spacing=1.18)
footer(s, "Objetivos y requerimientos", page); page += 1

# 05 — Arquitectura
s = new_slide()
header(s, "2.2 Arquitectura y tecnologías", "Cómo está hecha la app",
       "Kotlin Multiplatform + Compose Multiplatform: lógica e interfaz compartidas entre Android e iOS")
tech = [
    ("Interfaz", "Compose Multiplatform · Material Design 3 (NeshTheme) · Scaffold, ModalNavigationDrawer, LazyColumn · Navigation Compose · claro/oscuro"),
    ("Arquitectura", "MVVM + Clean Architecture en presentation / domain / data · inyección manual (AppDi, AuthDi, ChatDi) · expect/actual para hardware"),
    ("Estado y seguridad", "Coroutines · StateFlow / Flow · collectAsState() · SharedPreferences y NSUserDefaults · token JWT cifrado con AES-256 GCM (Keystore)"),
    ("Servicios y nube", "Ktor · API REST Spring Boot con JWT · /ws/chat en tiempo real · BLE con ESP32 · MQTT · Docker en VPS · panel Django"),
]
pos = [(0.7, 1.95), (6.8, 1.95), (0.7, 4.35), (6.8, 4.35)]
for (x, y), (title, body) in zip(pos, tech):
    cx, cy, cw, ch = card(s, x, y, 5.85, 2.15, title)
    text(s, cx, cy, cw, ch, body, size=12, color=TEXT)
footer(s, "Arquitectura y tecnologías", page); page += 1

# 06 — División de tareas
s = new_slide()
header(s, "2.3.1 División de tareas", "Equipo Visionarios: responsabilidades",
       "Tabla 3 del informe · cada integrante defendrá la funcionalidad vinculada a su trabajo")
tareas = [
    ("Melany Quispe Lope", "Requerimientos y backlog, investigación de apps similares y pitch"),
    ("Daixa Mamani Yucra", "Diseño UI/UX en Figma, módulo de pánico ESP32 y documentación"),
    ("Rodrigo Ttito Suni", "Pruebas unitarias, integración y control de calidad"),
    ("Eduardo Paricahua Morales", "Arquitectura hexagonal, WebSockets, notas de voz y despliegue"),
    ("Fabrizzio Vizcardo Añari", "API REST con Spring Boot y PostgreSQL; integración con los frontends"),
    ("Jean Valle Herrera", "Casos de uso y frontend del panel administrativo"),
]
rows(s, tareas, y=1.95, h=0.69, gap=0.075, size=12)
footer(s, "División de tareas", page); page += 1

# Secciones por integrante (7 a 18)
SECCIONES = [
    dict(n=1, name="Melany Quispe Lope", role="Analista de Negocio · 65%",
         kicker="Integrante 1 · Introducción y requerimientos",
         title="Qué hace la app y para quién",
         sub="Del problema de los choferes a los módulos y requerimientos RF/RNF",
         fun=["Problema: robos y emergencias sin canal rápido ni discreto",
              "Solución audio-first: se usa con la voz, sin soltar el volante",
              "Módulos: Inicio, Comunicación, Recorrido, Mapa, Configuración, Soporte y S.O.S",
              "RF01-RF05: acceso, GPS, chat/voz, S.O.S y consulta de turnos",
              "RNF01-RNF02: manos libres y alerta visible en ≤ 1 minuto",
              "Investigación de apps similares: Zello, TuRuta, Samsara, Pysae…"],
         code=["README.md → mapa de funcionalidades",
               "app/navigation/Routes.kt",
               "app/navigation/WaykiNav.kt",
               "docs/EXPOSICION.md",
               "Informe: Tabla 2 (RF/RNF)"],
         demo="Demo: recorrido rápido por los siete módulos desde la navegación.",
         shot="01-portada.png", caption="Acceso a la app"),
    dict(n=2, name="Daixa Mamani Yucra", role="Diseñadora UI/UX · 100%",
         kicker="Integrante 2 · Diseño y S.O.S",
         title="Diseño de la app y alerta S.O.S en el mapa",
         sub="Interfaz en Figma, Material Design 3 y flujo visual del botón de pánico",
         fun=["Diseño UI/UX en Figma: identidad, paleta y pantallas",
              "Material Design 3 con NeshTheme: modo claro y oscuro",
              "Enfoque audio-first: botón grande y notas de voz visibles",
              "Tres toques del ESP32 activan la alerta y marcan la zona de peligro",
              "Un toque graba voz; la app muestra el estado BLE y el GPS",
              "Transiciones animadas y navegación con barra inferior"],
         code=["NeshTheme.kt · AppColors.kt",
               "sos/presentation/screens/SosScreen.kt",
               "sos/stateflow/SosViewModel.kt",
               "  handleTriplePress() · handleSinglePress()",
               "common/ui/shared/WaykiBottomNav.kt"],
         demo="Demo: abrir S.O.S., simular pulsación triple y señalar la alerta en el mapa.",
         shot=None, caption=""),
    dict(n=3, name="Rodrigo Ttito Suni", role="Analista de Negocio · 90%",
         kicker="Integrante 3 · Recorrido y mapa",
         title="Seguimiento de la unidad (RF02)",
         sub="Mapa con ida y vuelta, GPS en tiempo real y pruebas de calidad de la app",
         fun=["Mapa con recorrido de ida y vuelta y paraderos",
              "GPS del celular y posición de otras combis por WebSocket",
              "Distancia y tiempo al inicio del recorrido",
              "La alerta S.O.S aparece en el mapa dentro de 1 minuto (RNF02)",
              "Pruebas unitarias, integración y control de calidad",
              "Manejo de errores: estados Loading / Success / Error"],
         code=["map/presentation/screens/MapScreen.kt",
               "  routeTotalMeters() · projectProgressMeters()",
               "map/data/ActiveDriversStore.kt",
               "  updateSelf() · updateRemoteDriver()",
               "shared/src/commonTest/ (11 pruebas)"],
         demo="Demo: alternar ida/vuelta, mostrar la ubicación y una combi activa.",
         shot="03-mapa.png", caption="Mapa de la ruta con paraderos"),
    dict(n=4, name="Eduardo Paricahua Morales", role="Desarrollador Full Stack · 100%",
         kicker="Integrante 4 · Comunicación",
         title="Chat y notas de voz en tiempo real (RF03)",
         sub="Canal de la línea, mensajes PTT y sincronización por WebSocket",
         fun=["Grupos de comunicación por ruta y subruta",
              "Mensajes de texto y notas de voz (.m4a) con ondas interactivas",
              "Los mensajes llegan por WebSocket sin recargar la pantalla",
              "Contador de no leídos y filtro por conversaciones",
              "Limpiar chat afecta solo a quien lo ejecuta",
              "Borrar grupo queda pendiente 72 horas"],
         code=["communication/presentation/chat/ChatViewModels.kt",
               "  ChatViewModel.send()",
               "  ConversationsViewModel.clearChat()",
               "data/repository/KtorChatRepository.kt",
               "  refreshConversations() · sendMessage()",
               "core/io/AudioFileUtils.kt · AudioRecorder"],
         demo="Demo: abrir el grupo de la subruta, escribir y enviar una nota de voz.",
         shot="04-comunicacion.png", caption="Pantalla de Comunicación"),
    dict(n=5, name="Fabrizzio Vizcardo Añari", role="Desarrollador Full Stack · 100%",
         kicker="Integrante 5 · Acceso y turnos",
         title="Acceso JWT y consulta de turnos (RF01, RF05)",
         sub="La API REST con Spring Boot y PostgreSQL vista desde la app",
         fun=["Login con DNI y PIN; token JWT cifrado en el dispositivo",
              "Bloqueo por intentos fallidos y recuperación de acceso",
              "Registro, cambio de PIN y perfil desde la app",
              "Catálogo de líneas, subrutas y combis del backend",
              "El chofer toma una combi de su subruta",
              "Terminar ruta libera la unidad para otro chofer"],
         code=["sign_in/stateflow/AuthViewModel.kt",
               "  verifyPin() · startBlockTimer()",
               "  register() · cambiarPin()",
               "core/session/UserSession.kt · saveUser()",
               "core/session/TurnoSession.kt → refresh()",
               "home/components/RouteAssignmentDialog.kt"],
         demo="Demo: entrar con DNI/PIN y elegir una combi en Mi ruta / unidad.",
         shot="02-turno.png", caption="Selector Mi ruta / unidad"),
    dict(n=6, name="Jean Valle Herrera", role="Desarrollador Full Stack · 100%",
         kicker="Integrante 6 · Configuración y roles",
         title="Ajustes, roles y soporte en la app",
         sub="Casos de uso y decisiones del panel administrativo reflejadas en la app",
         fun=["Perfil con nombre, foto y subruta asignada",
              "Ajustes: alertas de tiempo, puntos de control y búsqueda del ESP32",
              "Tema claro/oscuro persistente con AppColors reactivo",
              "ADMIN ve todo; JEFE_RUTA solo su subruta; CHOFER solo su turno",
              "Cambio de ruta por solicitud: jefe → administrador",
              "Soporte técnico desde el menú lateral"],
         code=["profile/presentation/screens/ProfileScreen.kt",
               "settings/presentation/screens/SettingsScreen.kt",
               "  CambioSubrutaDialog()",
               "core/theme/ThemeManager.kt → setDark()",
               "app/navigation/Routes.kt · WaykiNav.kt",
               "  abrirSoporte()"],
         demo="Demo: perfil con la subruta, cambio de tema y solicitud de cambio.",
         shot="05-combis-del-jefe.png", caption="Combis de la subruta del jefe"),
]

for sec in SECCIONES:
    # Funcionalidad
    s = new_slide()
    header(s, sec["kicker"], sec["title"], sec["sub"], sec["name"].upper())
    cx, cy, cw, ch = card(s, 0.7, 1.95, 7.15, 4.85, "Qué hace esta parte de la app")
    bullets(s, cx, cy, cw, ch, sec["fun"], size=13.2, gap=9)
    if sec["shot"]:
        photo(s, sec["shot"], 8.1, 1.95, 4.55, 4.85, sec["caption"])
    else:
        rect(s, 8.1, 1.95, 4.55, 4.85, SURFACE)
        rect(s, 8.1, 1.95, 4.55, 0.06, RED)
        text(s, 8.35, 2.25, 4.05, 0.35, "FLUJO DEL S.O.S", size=12, color=RED, bold=True)
        pasos = ["1. Botón ESP32 en la cabina", "2. Notificación BLE 0xFFF1",
                 "3. GPS del teléfono en la app", "4. Alerta y zona en el mapa",
                 "5. Nota de voz al grupo"]
        y = 2.85
        for p in pasos:
            rect(s, 8.35, y, 4.05, 0.62, SURFACE2)
            text(s, 8.55, y + 0.14, 3.7, 0.35, p, size=12, color=TEXT)
            y += 0.75
        text(s, 8.35, 6.45, 4.05, 0.3, "Diseño: Daixa Mamani", size=11, color=MUTED, italic=True)
    text(s, 0.85, 6.92, 11.8, 0.28, "Guion completo: docs/EXPOSICION.md", size=9, color=MUTED)
    footer(s, f"Integrante {sec['n']} · {sec['name']}", page); page += 1

    # Código y demo
    s = new_slide()
    header(s, f"Integrante {sec['n']} · Código y demostración", sec["title"],
           "Archivos y funciones reales del repositorio gowayki-nest",
           sec["name"].upper())
    cx, cy, cw, ch = card(s, 0.7, 1.95, 6.2, 3.85, "Código que se muestra")
    text(s, cx, cy, cw, ch, "\n".join(sec["code"]), size=11.5, color=PRIMARY, font=MONO, spacing=1.25)
    cx, cy, cw, ch = card(s, 7.1, 1.95, 5.55, 3.85, "Cómo se explica", GREEN)
    bullets(s, cx, cy, cw, ch, [
        "Mostrar la pantalla y decir qué problema resuelve",
        "Mencionar una función concreta del código",
        "Relacionarla con su tarea en el informe",
        "Pasar al siguiente integrante con una transición",
    ], size=13, gap=11)
    rect(s, 0.7, 6.05, 11.95, 0.85, SURFACE2)
    text(s, 0.95, 6.2, 11.5, 0.55, sec["demo"], size=14, color=ACCENT, bold=True,
         valign=MSO_ANCHOR.MIDDLE)
    footer(s, f"Integrante {sec['n']} · código y demo", page); page += 1

# 19 — Problemas y soluciones
s = new_slide()
header(s, "2.4 Problemas en la implementación", "Problemas encontrados y soluciones aplicadas",
       "Tabla 6 del informe: decisiones que se ven reflejadas en la funcionalidad de la app")
problemas = [
    ("Falsas alarmas", "El pánico se activaba con un solo toque → ahora tres toques; un toque graba voz"),
    ("Demora de la alerta", "De 30 s a 1 minuto máximo optimizando la comunicación del socket"),
    ("Endpoints sin proteger", "/panico y /reset del ESP32 quedaron bajo autenticación por token"),
    ("Diagrama entidad-relación", "Se reestructuró la base de datos con notación Chen"),
    ("Ubicación del botón", "Se usa la posición GPS enviada en tiempo real por la app"),
]
rows(s, problemas, y=1.95, h=0.78, gap=0.08, x=0.7, w=11.95, size=12)
rect(s, 0.7, 6.55, 11.95, 0.42, SURFACE2)
text(s, 0.95, 6.62, 11.5, 0.3,
     "Manejo de errores: try/catch en repositorios y UiState (Loading / Success / Error).",
     size=11, color=MUTED)
footer(s, "Problemas y soluciones", page); page += 1

# 20 — Investigación
s = new_slide()
header(s, "2.5 Investigación desarrollada", "Lo que se investigó fuera del curso",
       "De la investigación salieron el enfoque audio-first y los módulos de la app")
cx, cy, cw, ch = card(s, 0.7, 1.95, 5.85, 4.7, "Producto y diseño")
bullets(s, cx, cy, cw, ch, [
    "Apps similares: Swiftly, Pysae, Samsara, GroupTalk, TransLoc, Zello, TuRuta y Alerta Pasajero",
    "Referentes por región: India, Latam, Perú y global",
    "Design Thinking: empatizar, definir e idear",
    "Buyer persona: Carlos Mendoza · multivoting 12 de 18 votos",
    "Concepto elegido: audio-first",
], size=12.5, gap=10)
cx, cy, cw, ch = card(s, 6.8, 1.95, 5.85, 4.7, "Tecnología y alternativas", GREEN)
bullets(s, cx, cy, cw, ch, [
    "IoT: ESP32 con BLE, MQTT con Mosquitto, NGINX y SSL",
    "Mapbox para el mapa del módulo S.O.S",
    "Kotlin Multiplatform y API interna con JWT y WebSocket",
    "Botón físico con carcasa 3D y logo Wayki Nest",
    "Panel web de administración y jefes de ruta",
], size=12.5, gap=10)
footer(s, "Investigación", page); page += 1

# 21 — Conclusiones y mejoras
s = new_slide()
header(s, "3. Observaciones y conclusiones", "Resultados y mejoras futuras",
       "Lo que se logró y lo que viene para Waiky Nest")
cx, cy, cw, ch = card(s, 0.7, 1.95, 5.85, 4.7, "Conclusiones", GREEN)
bullets(s, cx, cy, cw, ch, [
    "Botón físico probado: tres toques activan el pánico, uno graba voz",
    "La alerta aparece en el mapa en 1 minuto como máximo",
    "La app responde a la realidad de los choferes: voz, recorrido y S.O.S",
    "App, panel web y botón se desarrollaron en paralelo",
], size=13, gap=11)
cx, cy, cw, ch = card(s, 6.8, 1.95, 5.85, 4.7, "Mejoras futuras", ACCENT)
bullets(s, cx, cy, cw, ch, [
    "Batería 18650 con cargador TP4056",
    "Mapeo completo de Arequipa",
    "Proteger los endpoints /panico y /reset",
    "Definir mejor cómo se obtiene la ubicación",
    "Privacidad y manejo de falsas alarmas",
], size=13, gap=11)
footer(s, "Conclusiones", page); page += 1

# 22 — Bibliografía
s = new_slide()
header(s, "4. Bibliografía (formato APA)", "Referencias del informe",
       "Fuentes citadas en el trabajo final")
refs = [
    "Google. (2026). Jetpack Compose documentation. Android Developers. developer.android.com/compose",
    "Google. (2026). Guide to app architecture. Android Developers. developer.android.com/topic/architecture",
    "Google. (2026). Room persistence library. Android Developers. developer.android.com/training/data-storage/room",
    "Google. (2026). Firebase documentation. firebase.google.com/docs",
    "Mapbox. (s. f.). Mapbox documentation. docs.mapbox.com",
    "Espressif Systems. (s. f.). ESP32 documentation. docs.espressif.com",
    "Equipo Visionarios. (2026). Wayki Nest: documentación oficial (v0.2) [Documento no publicado]. TECSUP.",
]
y = 2.05
for i, r in enumerate(refs, 1):
    rect(s, 0.7, y, 11.95, 0.6, SURFACE)
    text(s, 0.95, y + 0.11, 11.4, 0.4, f"{i}.  {r}", size=11.5, color=TEXT)
    y += 0.68
footer(s, "Bibliografía", page); page += 1

# 23 — Cierre
s = new_slide()
rect(s, 0, 0, 13.333, 0.22, ACCENT)
text(s, 0.9, 1.5, 11.6, 0.4, "CIERRE", size=13, color=ACCENT, bold=True)
text(s, 0.85, 2.0, 11.6, 1.15, "Waiky Nest", size=52, color=TEXT, bold=True)
text(s, 0.9, 3.2, 11.4, 0.8,
     "Comunicación · seguimiento del recorrido · S.O.S\nSeis integrantes, una app, un flujo continuo.",
     size=20, color=PRIMARY)
rect(s, 0.9, 4.55, 11.5, 0.04, SURFACE2)
text(s, 0.9, 4.85, 11.4, 0.6, "¡Muchas gracias por su atención!", size=24, color=TEXT, bold=True)
text(s, 0.9, 5.6, 11.4, 0.5, "Quedamos atentos a sus preguntas y a la demostración en vivo.",
     size=15, color=MUTED)
footer(s, "Cierre y preguntas", page)

OUT.parent.mkdir(parents=True, exist_ok=True)
prs.save(OUT)
print(f"Generado: {OUT}  ({len(prs.slides._sldIdLst)} diapositivas)")
