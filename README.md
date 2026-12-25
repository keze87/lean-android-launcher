# 🦫 Carpincho Launcher

Launcher liviano, sin publicidad y de bajo consumo para **teléfonos y tablets Android** (Android 13+, `minSdk = 33` / `targetSdk = 37`).

---

## 🎯 Meta del proyecto

Carpincho Launcher nace para ofrecer una **pantalla de inicio rápida, limpia y privada**, sin anuncios, sin telemetría ni cuentas obligatorias. Busca combinar la fluidez de un launcher minimalista con personalización real —efectos de cristal líquido, adaptación automática entre teléfono y tablet, widgets nativos y clima integrado— manteniendo un consumo bajo de batería y memoria.

---

## ✨ Qué incluye

- **Pantalla de inicio y dock configurables**: grilla adaptable para teléfonos, tablets y pantalla dividida (incluso al cambiar de orientación o usar fuentes grandes), más dock persistente de hasta 12 accesos o carpetas (con opción para **ocultarlo** o llenarlo con **sugerencias locales** de apps recientes y más usadas).
- **Carpetas y buscador instantáneo**: carpetas translúcidas con ordenamiento manual, alfabético o por uso, **modo portada** (elegís una app como ícono: tap abre la carpeta, swipe hacia arriba abre esa app) y búsqueda rápida de aplicaciones (con apertura directa al escribir desde un teclado físico o con `Ctrl+F`).
- **Estilo Cristal líquido y legibilidad adaptativa**: superficies estándar, esmeriladas o cristal líquido que ajustan automáticamente el contraste según el fondo de pantalla, y reducen efectos cuando activás el ahorro de batería o movimiento reducido.
- **Íconos adaptativos, formas y notificaciones**: **25 formas configurables** (paths SVG `100×100`, incluyendo **Carpincho**, gato, hexágono, corazón, trébol, arco y más), **forma propia para carpetas**, soporte para íconos temáticos y **puntos de notificación** en inicio, dock y dentro de carpetas.
- **Gestos y vibración háptica**: acciones personalizables al deslizar hacia abajo/arriba o con doble toque (panel de notificaciones, **ajustes rápidos**, buscador, rotar fondo, abrir ajustes/fondos o **mostrar/ocultar dock**) y toggle para desactivar la vibración háptica.
- **Clima y reloj integrado**: widget adaptable en el inicio con vista detallada por hora, precipitaciones, viento, UV y pronóstico extendido (usando `wttr.in`), con formato de fecha adaptado al idioma activo.
- **Fondos dinámicos**: rotación automática con fondos de **Wallhaven** (filtrables por categoría, resolución y API key opcional), selección desde tu galería o uso del fondo del sistema, con efecto parallax horizontal o por inclinación.
- **Widgets nativos de Android**: selector agrupado por aplicación, configuración y redimensionamiento por celdas desde el modo edición.
- **Multi-idioma**: soporte nativo de **Español (Argentina)** e **Inglés** (default), con selector por app en Ajustes (`LocaleManager` de Android 13+).
- **Privacidad y respaldo**: ocultá aplicaciones protegidas con biometría/PIN del dispositivo y exportá o importá tu diseño completo en JSON (sin incluir claves personales).
- **Accesibilidad y navegación física**: áreas táctiles amplias, etiquetas para lectores de pantalla y navegación completa con teclado o D-pad.

---

## 📸 Capturas de pantalla

| Inicio | Carpeta abierta | Detalle de clima |
| :---: | :---: | :---: |
| <img src="docs/screenshots/home.png" alt="Pantalla de inicio" width="240" /> | <img src="docs/screenshots/folder.png" alt="Carpeta translúcida abierta" width="240" /> | <img src="docs/screenshots/weather.png" alt="Detalle de clima y pronóstico" width="240" /> |

| Buscador de apps | Modo edición | Ajustes |
| :---: | :---: | :---: |
| <img src="docs/screenshots/search.png" alt="Buscador instantáneo de apps" width="240" /> | <img src="docs/screenshots/edit_mode.png" alt="Modo edición de grilla y dock" width="240" /> | <img src="docs/screenshots/settings.png" alt="Pantalla de ajustes" width="240" /> |

---

## 🔐 Permisos

Carpincho Launcher solicita únicamente los permisos necesarios para sus funciones:

- **Internet y estado de red** (`INTERNET`, `ACCESS_NETWORK_STATE`): solo para consultar el clima y descargar fondos de pantalla cuando lo activás.
- **Desplegar barra de estado** (`EXPAND_STATUS_BAR`): para abrir el panel de notificaciones o ajustes rápidos mediante gestos en la pantalla de inicio.
- **Acceso a notificaciones** (`BIND_NOTIFICATION_LISTENER_SERVICE`, *opcional*): requerido por Android solo si activás **Puntos de notificación**. No lee ni guarda el contenido de los mensajes: únicamente cuenta cuántas notificaciones activas tiene cada app (ignorando notificaciones continuas y resúmenes de grupo).
- **Visibilidad de apps y widgets**: para listar tus aplicaciones instaladas y alojar widgets nativos en el escritorio.

---

## 📲 Instalación y compilación

### Opción 1: Instalar con Obtainium

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522ar.carpincho.launcher%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fkeze87%252Flean-android-launcher%2522%252C%2522author%2522%253A%2522keze87%2522%252C%2522name%2522%253A%2522Carpincho%2520Launcher%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Atrue%257D%2522%257D">
    <img src="https://img.shields.io/badge/Obtainium-Instalar_APK-6D28D9?style=for-the-badge&logo=android&logoColor=white" alt="Instalar con Obtainium" />
  </a>
  <br /><br />
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522ar.carpincho.launcher%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fkeze87%252Flean-android-launcher%2522%252C%2522author%2522%253A%2522keze87%2522%252C%2522name%2522%253A%2522Carpincho%2520Launcher%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Atrue%257D%2522%257D">
    <img src="docs/obtainium-qr.png" alt="QR para agregar Carpincho Launcher en Obtainium" width="220" />
  </a>
</p>

> Escaneá el QR con tu cámara o tocá el botón para agregar **Carpincho Launcher** a **Obtainium**.

### Opción 2: Compilar desde el código fuente

Requiere **JDK 21** y Android SDK configurado (ver [`keystore.properties.example`](keystore.properties.example) si querés firmar un release local).

```bash
# Compilar e instalar debug
./gradlew installDebug

# Compilar (solo si hubo cambios) e instalar release por ADB (USB o TCP)
./deploy.sh
```

### Documentación técnica

Si querés ver la arquitectura interna (`domain/`, `data/`, `ui/`, `widgets/`, `benchmark/`), el pipeline de íconos, el motor de cristal líquido y los comandos de verificación, revisá [`docs/architecture.md`](docs/architecture.md).

---

## ⚠️ Estado del proyecto

Este proyecto **no tiene soporte** ni se aceptan pedidos de nuevas funcionalidades. Si te sirve o querés sumar algo que te haga falta, sentite más que invitado a hacer un fork y animarte a agregar lo que quieras bajo los términos de la licencia.

---

## 🤖 Metodología de desarrollo

El código de este proyecto fue generado con asistencia de inteligencia artificial, bajo dirección humana continua en arquitectura, diseño de producto y revisión técnica. No se trata de generación sin control.

---

## 📜 Atribuciones y Licencias de Terceros

Distribuido bajo licencia [MIT](LICENSE). Incluye Gradle Wrapper (`Apache-2.0`), Coil (`Apache-2.0`) y librerías AndroidX / Jetpack Compose (`Apache-2.0`).
