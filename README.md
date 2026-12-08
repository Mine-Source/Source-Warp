# SourceWarp

**Plugin de teletransportación todo en uno para servidores de Minecraft (Paper 1.21+, Java 21).**
Warps, warps de jugadores con estrellas, casas, solicitudes entre jugadores, teletransporte aleatorio, spawn, portales y un panel de administración, todo con **menús** que se manejan con el ratón.

*English: all-in-one teleportation plugin for Paper 1.21+ (Java 21): server warps, player warps with star ratings, homes, TPA, random teleport, spawn, portals, admin panel, all GUI-driven. English language file included (`language: en`).*

> Esta guía está escrita para quien **no sabe mucho de plugins**. Si es tu primera vez, lee las secciones 1 a 3 y ya tienes el plugin funcionando.

---

## Índice

1. [Qué es SourceWarp y qué puede hacer](#1-qué-es-sourcewarp-y-qué-puede-hacer)
2. [Instalación paso a paso](#2-instalación-paso-a-paso)
3. [Primeros pasos (5 minutos)](#3-primeros-pasos-5-minutos)
4. [Guía para jugadores](#4-guía-para-jugadores)
5. [Guía para administradores](#5-guía-para-administradores)
6. [Portales (explicado fácil)](#6-portales-explicado-fácil)
7. [Permisos](#7-permisos)
8. [Configuración: qué hace cada archivo](#8-configuración-qué-hace-cada-archivo)
9. [Menús y textos: cómo personalizarlos](#9-menús-y-textos-cómo-personalizarlos)
10. [Compatibilidad con otros plugins](#10-compatibilidad-con-otros-plugins)
11. [Base de datos](#11-base-de-datos)
12. [Seguridad](#12-seguridad)
13. [Subir a GitHub y obtener el .jar](#13-subir-a-github-y-obtener-el-jar)
14. [Preguntas frecuentes y problemas comunes](#14-preguntas-frecuentes-y-problemas-comunes)
15. [Glosario](#15-glosario)

---

## 1. Qué es SourceWarp y qué puede hacer

Un *plugin* es un programa que se añade a tu servidor para darle funciones nuevas. SourceWarp se encarga de **todo lo relacionado con moverse por el mundo**:

| Función | Para qué sirve | Comando principal |
|---|---|---|
| **Menú principal** | Entrada a todo desde un solo menú | `/sw` |
| **Warps del servidor** | Lugares oficiales creados por el staff (tienda, minijuegos, ciudad...) | `/warp`, `/warps` |
| **Warps de jugadores** | Lugares creados por los jugadores, con descripción, categoría, precio opcional, **estrellas** y favoritos | `/pwarp` |
| **Homes (casas)** | Puntos personales de cada jugador | `/home`, `/sethome`, `/homes` |
| **TPA** | Pedir teletransportarse a otro jugador (o que venga a ti) | `/tpa`, `/tpahere` |
| **RTP** | Teletransporte aleatorio a un sitio seguro | `/rtp` |
| **Spawn** | Punto de aparición, por mundo o por grupo | `/spawn` |
| **Portales** | Zonas del mundo que teletransportan al entrar, con relleno, partículas, sonidos y comandos | `/portal` |
| **Back** | Volver al lugar anterior (también al morir, si lo permites) | `/back` |
| **Top** | Subir al bloque más alto de tu posición | `/top` |
| **Herramientas de staff** | Teletransportar a jugadores, estadísticas, registro de actividad | `/tp`, `/tphere`, `/tpall`, `/swadmin` |

Cosas que hace por ti sin que lo pidas:

- **Cuenta atrás** antes de teletransportar (se cancela si te mueves o te hacen daño).
- **Lugar seguro**: si el destino tiene lava, está en el aire o dentro de un bloque, busca un sitio cercano seguro o cancela el viaje.
- **Cooldowns** (tiempos de espera) y **costes** opcionales con economía (necesita Vault).
- **Dos idiomas**: español e inglés. Cada jugador puede elegir el suyo con `/sw lang`.
- **Todo editable**: los menús y los textos son archivos que puedes cambiar sin saber programar.

---

## 2. Instalación paso a paso

**Lo que necesitas:**

- Un servidor **Paper 1.21 o superior** (no funciona en Spigot "puro" ni en Bukkit).
- **Java 21**.
- El archivo `SourceWarp-x.y.z.jar` (ver [sección 13](#13-subir-a-github-y-obtener-el-jar) para conseguirlo).

**Pasos:**

1. Apaga el servidor.
2. Copia el `.jar` dentro de la carpeta `plugins/` de tu servidor.
3. Enciende el servidor. Se crea la carpeta `plugins/SourceWarp/` con todos los archivos de configuración.
4. En la consola debe aparecer un mensaje de que SourceWarp se activó. Si ves un error en rojo, ve a [Problemas comunes](#14-preguntas-frecuentes-y-problemas-comunes).
5. Entra al juego y escribe `/sw`. Si se abre el menú, ya funciona.

**Plugins opcionales** (el plugin los detecta solo; si no están, simplemente esa función no se usa):

| Plugin | Qué añade |
|---|---|
| **Vault** + un proveedor de economía (Source-Economy, EssentialsX Economy, etc.) | Costes de teletransporte, precio de warps, tarifa de creación |
| **PlaceholderAPI** | Datos de SourceWarp en scoreboards, tab, hologramas (ver [sección 10](#10-compatibilidad-con-otros-plugins)) |
| **Multiverse-Core** | Carga automática de mundos de destino |
| **WorldGuard** | Respeta regiones protegidas; importar una región como portal |
| **WorldEdit** | Usar tu selección de WorldEdit para crear portales |

---

## 3. Primeros pasos (5 minutos)

Si eres administrador (operador), haz esto:

1. **Crea tu spawn:** ponte donde quieras y escribe `/setspawn`. Prueba con `/spawn`.
2. **Crea un warp oficial:** ponte en el sitio y escribe `/setwarp ciudad`. Luego `/warp ciudad` o abre `/warps`.
3. **Prueba el menú:** `/sw` abre el menú principal. Todo se puede hacer desde ahí.
4. **Elige el idioma del servidor:** en `plugins/SourceWarp/config.yml` cambia `language: es` por `en` si quieres inglés. Después usa `/sw reload`.
5. **Activa el RTP en tus mundos:** en `teleport.yml`, sección `rtp`, la línea `enabled-worlds: [world]` es la lista de mundos donde funciona. Pon los nombres de tus mundos.
6. **Mira el panel de admin:** `/swadmin` abre un menú con warps de jugadores, estadísticas, actividad y más.

Los jugadores normales **no necesitan configurar nada**: pueden usar `/sw` desde el primer momento.

---

## 4. Guía para jugadores

### 4.1 El menú principal
Escribe `/sw` (o `/sourcewarp`). Desde ahí llegas a warps, warps de jugadores, homes, RTP, spawn y ajustes. Casi todo lo que se explica abajo se puede hacer **solo con clics**.

### 4.2 Warps del servidor
- `/warps` abre el menú con los lugares oficiales.
- `/warp <nombre>` te lleva directamente.

### 4.3 Warps de jugadores (`/pwarp`)
Son lugares creados por otros jugadores: tiendas, granjas, casas, parkours... Se abren con `/pwarp` (alias `/pw` y `/playerwarp`).

**Cómo se ordenan:** los warps **mejor valorados y más visitados en los últimos 7 días salen primero**. Una sola valoración alta no basta para ser el primero: cuenta tanto la nota como cuánta gente lo usa de verdad, y la fama antigua se va apagando con el tiempo.

**Qué puedes hacer:**

| Quiero... | Comando o menú |
|---|---|
| Ver la lista | `/pwarp` |
| Buscar | `/pwarp search <texto>` |
| Ir a uno | `/pwarp go <nombre>` o clic en el menú |
| Ver los detalles (dueño, visitas, nota, precio) | `/pwarp info <nombre>` |
| Valorarlo con 1 a 5 estrellas | `/pwarp rate <nombre> <1-5>` (antes debes haberlo visitado) |
| Guardarlo en favoritos | `/pwarp favorite <nombre>` o click derecho en la tarjeta del warp (también en los warps de servidor) |
| Ver solo tus favoritos | Botón ⭐ **Solo favoritos** dentro de *Warps de jugadores* y de *Warps del servidor* (respeta la categoría en la que estés), o `/pwarp favorites` |
| Filtrar por categoría, precio, dueño o **estrellas mínimas** | Botón de filtros del menú |
| Cambiar el orden (destacados, recientes, nota, precio, nombre, favoritos...) | Botón de orden del menú |

**Crear y gestionar tu propio warp:**

| Quiero... | Comando |
|---|---|
| Crear uno donde estoy | `/pwarp create <nombre>` |
| Abrir su panel de gestión | `/pwarp manage <nombre>` |
| Cambiar nombre | `/pwarp rename <nombre> <nuevo>` |
| Cambiar descripción | `/pwarp describe <nombre> <texto>` |
| Poner precio de entrada | `/pwarp price <nombre> <cantidad>` |
| Cambiar categoría | `/pwarp category <nombre> <categoría>` |
| Cambiar el icono | `/pwarp icon <nombre> [material]` |
| Mover el warp a donde estoy | `/pwarp relocate <nombre>` |
| Borrarlo | `/pwarp delete <nombre>` |

Cada jugador tiene un **límite de warps** (por defecto 3). El staff puede darte más con permisos (ver [sección 7](#7-permisos)).

### 4.4 Homes (casas)
- `/sethome <nombre>`: guarda tu posición como casa.
- `/home <nombre>`: vuelves a ella.
- `/homes`: menú con todas tus casas.
- `/delhome <nombre>` y `/renamehome <viejo> <nuevo>`.

Límite por defecto: 3 casas.

### 4.5 Teletransportarte hacia otros jugadores (TPA)
1. `/tpa <jugador>`: pides ir hacia él.
2. `/tpahere <jugador>`: pides que **él venga a ti**.
3. El otro jugador recibe un mensaje con botones para aceptar o rechazar (`/tpaccept`, `/tpdeny`). La petición caduca a los 60 segundos.

Otros comandos: `/tpacancel` (cancela tu petición), `/tptoggle` (no recibir peticiones de nadie), `/tpignore <jugador>` (ignorar a uno).

### 4.6 RTP, spawn, back y top
- `/rtp`: te manda a un lugar aleatorio y seguro (evita océanos, ríos y zonas protegidas). Tiene un tiempo de espera largo (por defecto 5 minutos) y puede tener coste y límite diario.
- `/spawn`: vas al punto de aparición.
- `/back`: vuelves al lugar donde estabas antes de teletransportarte. Con `/back list` ves las últimas posiciones. Si el servidor lo permite, también sirve para volver al **lugar donde moriste**.
- `/top`: subes al bloque más alto sobre ti (si tienes permiso).

### 4.7 Qué pasa durante un teletransporte
Al lanzar un viaje empieza una **cuenta atrás** (por defecto 3 segundos) con barra de progreso. **No te muevas**: si caminas, recibes daño o atacas, el viaje se cancela. Es una protección contra abusos en combate, igual que en la mayoría de servidores.

---

## 5. Guía para administradores

### 5.1 Warps oficiales
| Acción | Comando |
|---|---|
| Crear en tu posición | `/setwarp <nombre>` |
| Borrar | `/delwarp <nombre>` |
| Editar propiedades | `/warpedit <warp> <propiedad> <valor>` (el comando te lista las propiedades) |

Propiedad especial: **`insecure`** (inseguro). Con `/warpedit <warp> insecure true` los jugadores llegan **al punto exacto**, sin la búsqueda de lugar seguro. Útil para arenas en el aire, vacío, parkour sobre lava. Los warps de jugadores nunca pueden ser inseguros (evita trampas).

### 5.2 Spawn
- `/setspawn` o `/setspawn global`: spawn general.
- `/setspawn world [mundo]`: spawn de un mundo.
- `/setspawn group <nombre>`: spawn para un grupo de jugadores (según permisos).
- `/setspawn remove <clave>`: borra uno.
- `/setspawn gui`: menú de gestión.

En `teleport.yml`, sección `spawn`, puedes elegir si los jugadores aparecen en el spawn al entrar, al entrar por primera vez, o al reaparecer tras morir.

### 5.3 Teletransportes de staff
- `/tp <jugador>`, `/tp <jugador> <destino>`, `/tp <x> <y> <z> [mundo]`
- `/tphere <jugador>`: traes a un jugador.
- `/tpall`: traes a todos.

No tienen cuenta atrás ni cooldown.

### 5.4 Panel de administración (`/swadmin`)
Abre un menú con:

- **Warps de jugadores**: ver, suspender o devolver warps (`/swadmin suspend <warp>` / `release`).
- **Actividad / logs**: quién hizo qué (se guarda 30 días por defecto).
- **Homes** de cualquier jugador.
- **Límites** por jugador: `/swadmin limit` y `/swadmin limits <jugador>`.
- **Categorías** de warps: crear, borrar, cambiar icono (`/swadmin category ...`).
- **Estadísticas**, **estado de la base de datos** (`/swadmin db`) y **plugins detectados** (`/swadmin info`).
- **Recargar** la configuración sin reiniciar: `/sw reload`.

### 5.5 Categorías de los warps de jugadores
Vienen 11 categorías de ejemplo en `categories.yml` (editable). Las puedes añadir, quitar o cambiar su icono desde `/swadmin category` o editando el archivo.

---

## 6. Portales (explicado fácil)

Un **portal** es una **zona rectangular** del mundo (como una caja invisible). Cuando un jugador entra en ella, pasa algo: lo teletransporta, ejecuta comandos, suena un efecto... Sirve para entradas a minijuegos, ciudades, puertas, etc.

> Necesitas `sourcewarp.portal.admin`. Los operadores lo reciben mediante `sourcewarp.admin`; para otros rangos, asigna el permiso explícitamente.

### 6.1 Crear un portal
1. Escribe `/portal wand`: recibes una **varita** (por defecto una vara de blaze).
2. **Clic izquierdo** en un bloque = esquina 1. **Clic derecho** en otro bloque = esquina 2.
3. Mientras seleccionas, el plugin **dibuja la caja con partículas** (esquina 1 verde, esquina 2 roja, contorno azul con esquinas blancas) y te muestra el tamaño en la barra de acción. El contorno se queda visible 2 minutos o mientras llevas la varita.
4. Escribe `/portal create <nombre>`. ¡Listo!

**Alternativas a la varita:**
- Si usas **WorldEdit**, puedes seleccionar con su varita (`//wand`) y hacer `/portal create <nombre>` directamente: usa tu selección de WorldEdit.
- Para copiar una región de **WorldGuard**: `/portal region <portal> wg <nombreDeLaRegión>`.

### 6.2 Editarlo todo desde menús
Escribe `/portal` (o `/swadmin portals`) y elige tu portal. El menú de edición permite:

| Botón | Qué hace |
|---|---|
| Activar / desactivar | Enciende o apaga el portal |
| Ver región | Dibuja su contorno durante 20 segundos para que lo encuentres |
| Redefinir región | Usa tu selección actual como nueva zona |
| Región de WorldGuard | Copia los límites de una región |
| Coste, cooldown, permiso | Cuánto cuesta usarlo, cada cuánto se puede repetir y qué permiso hace falta |
| Destino | Aquí (tu posición), spawn, un warp, el spawn de un mundo, o **sin destino** (solo efectos y comandos) |
| Teleport inseguro | Llega al punto exacto sin buscar lugar seguro |
| **Contenido** | Rellena la zona (ver abajo) |
| **Partículas y sonidos** | Elige partícula, modo, cantidad, sonidos, volumen y tono |
| **Comandos** | Comandos que se ejecutan al usar el portal |
| Eliminar | Borra el portal (con confirmación) |

Cuando el menú te pide un valor (un coste, un nombre...), **escríbelo en el chat**; si te equivocas, el plugin te lo dice.

### 6.3 Contenido: rellenar el portal
En el submenú **Contenido** eliges con qué se llena la zona:

| Opción | Resultado |
|---|---|
| Vacío | Quita el contenido |
| Agua | Agua que **no se desborda** |
| Lava | Lava que no se desborda (¡quema!) |
| Portal del Nether | El panel violeta. No te lleva al Nether de verdad |
| Portal del End | La superficie negra con estrellas |
| Puerta del End | El haz de luz de la puerta |
| Telaraña | Ralentiza al que pasa |

Detalles importantes:
- Solo se reemplaza el **aire** (y el relleno anterior): tus construcciones no se tocan.
- Para el panel del Nether, haz la zona **plana** (1 bloque de grosor), si no, no se ve bien.
- El relleno tiene un tamaño máximo (8192 bloques por defecto) para no bloquear el servidor, y se coloca poco a poco.
- Por seguridad, el contenido **no se borra automáticamente** al eliminar o cambiar la región (`clear-on-delete: false` y `clear-on-region-change: false` por defecto). Si activas esas opciones, se elimina todo bloque del material elegido dentro de la región, incluso si ya existía antes del portal. Usa `/portal delete <nombre> keep` para conservar el relleno.

### 6.4 Partículas y sonidos
- **Partícula:** elige de una lista permitida (`portals.allowed-particles` en `teleport.yml`, puedes ampliarla).
- **Modo:** *Bordes* (dibuja el contorno) o *Relleno* (niebla dentro de la zona).
- **Cantidad:** de 1 a 50.
- **Sonido al entrar / al llegar:** elige uno de la lista del menú o escribe cualquier sonido de Minecraft (por ejemplo `entity.enderman.teleport`). Clic con **shift** para escuchar antes de elegir. También sirven sonidos de resource packs (`espacio:nombre`).
- **Volumen** (0 a 2) y **tono** (0,5 a 2).

### 6.5 Comandos del portal
Un portal puede ejecutar comandos cuando alguien lo usa. Hay **4 tipos**:

| Tipo | Quién lo ejecuta | Riesgo |
|---|---|---|
| **Jugador** | El propio jugador | Ninguno: no puede hacer más de lo que ya puede |
| **Mensaje** | Solo envía un texto al jugador (admite colores `&a`, `&l`) | Ninguno |
| **Consola** | El servidor, con todos los poderes | Alto |
| **Op** | El jugador, con op **solo mientras dura el comando** | Muy alto, **desactivado por defecto** |

**Variables** que puedes usar en el comando: `<player>` (nombre), `<uuid>`, `<world>`, `<portal>`, `<x>`, `<y>`, `<z>`.

Ejemplo (tipo consola): `give <player> bread 1` entrega pan a quien cruce el portal.

Por línea de comandos:
```
/portal cmd <portal> add PLAYER spawn
/portal cmd <portal> add CONSOLE give <player> bread 1
/portal cmd <portal> add MESSAGE &aBienvenido a la ciudad
/portal cmd <portal> list
/portal cmd <portal> remove 1
/portal cmd <portal> clear
```
Las medidas de seguridad están en la [sección 12](#12-seguridad).

### 6.6 Comandos de portal, resumen
`/portal wand` · `/portal create <n>` · `/portal delete <n> [keep]` (con `keep` no se borran los bloques) · `/portal list` · `/portal info <n>` · `/portal show <n>` · `/portal tp <n>` · `/portal toggle <n>` · `/portal region <n> [wg <región>]` · `/portal fill <n> <tipo>` · `/portal cmd <n> ...` · `/portal edit <n> <propiedad> [valor]`.

Si creas un portal con un nombre que ya usaste antes, **empieza desde cero**: nada del anterior se conserva.

---

## 7. Permisos

Un *permiso* decide quién puede hacer qué. Se dan con un plugin de permisos (como **LuckPerms**). Los operadores (`/op`) tienen casi todos; los jugadores normales tienen los marcados como "todos".

### 7.1 Jugadores (todos los tienen por defecto)
`sourcewarp.use` incluye: menú, warps, warps de jugadores (usar, crear, valorar, favoritos), homes, TPA, RTP, spawn y `/back`.

### 7.2 Solo operadores por defecto
| Permiso | Para qué |
|---|---|
| `sourcewarp.warp.create` / `.delete` / `.edit` | Gestionar warps oficiales |
| `sourcewarp.spawn.set` | `/setspawn` |
| `sourcewarp.top.use` | `/top` |
| `sourcewarp.back.death` | Volver al punto de muerte |
| `sourcewarp.admin` | Todo el panel de admin (ver `sourcewarp.admin.*`: reload, warps, logs...) |
| `sourcewarp.bypass.cooldown` / `.cost` / `.warmup` / `.safety` | Saltarse esperas, costes, cuenta atrás o la comprobación de lugar seguro |
| `sourcewarp.playerwarp.unlimited` / `sourcewarp.home.unlimited` | Sin límite de warps / casas |

### 7.3 Nunca se dan automáticamente (ni a los operadores)
Hay que concederlos a propósito:

| Permiso | Para qué |
|---|---|
| `sourcewarp.portal.admin` | Crear, editar y borrar portales |
| `sourcewarp.portal.commands` | Añadir comandos de tipo jugador y mensaje a portales |
| `sourcewarp.portal.commands.console` | Comandos de **consola** en portales |
| `sourcewarp.portal.commands.op` | Comandos **op** en portales (además de activarlo en la config) |
| `sourcewarp.bypass.limit` / `.region` / `.spam` / `.world` | Saltarse límites, regiones de WorldGuard, antispam y listas de mundos |
| `sourcewarp.admin.limits` | Cambiar límites desde los menús |
| `sourcewarp.tpa.bypass` | Que no puedan rechazar tus peticiones TPA |
| `sourcewarp.playerwarp.free` | Crear warps sin pagar la tarifa |

### 7.4 Límites por rango
Dale más warps o casas a un rango con estos permisos (se aplica **el número más alto** que tenga el jugador):

```
sourcewarp.limit.playerwarps.10     → 10 warps de jugador
sourcewarp.limit.homes.5            → 5 casas
sourcewarp.rtp.limit.3              → 3 usos de RTP al día
```

Ejemplo con LuckPerms: `/lp group vip permission set sourcewarp.limit.homes.10 true`.

---

## 8. Configuración: qué hace cada archivo

Todo está en `plugins/SourceWarp/`. Después de cambiar algo, escribe `/sw reload` (no hace falta reiniciar).

| Archivo | Para qué sirve |
|---|---|
| `config.yml` | Idioma, base de datos, límites, warps de jugadores (ranking), menús, notificaciones, integraciones |
| `teleport.yml` | Cuenta atrás, cooldowns, seguridad, efectos, back, homes, TPA, RTP, spawn, portales |
| `economy.yml` | Costes y descuentos (necesita Vault) |
| `sounds.yml` | Sonidos de cada evento |
| `categories.yml` | Categorías de los warps de jugadores |
| `languages/es.yml`, `en.yml` | Todos los textos del plugin |
| `menus/*.yml` | Cada menú (ver sección 9) |

### Lo que más se toca (y dónde)

**Cuenta atrás y esperas por acción** (`teleport.yml` → `actions`):
```yaml
actions:
  warp: { warmup: 3, cooldown: 0 }   # warmup = segundos de cuenta atrás, cooldown = segundos entre usos
  rtp:  { warmup: 5, cooldown: 300 }
```
La carga asíncrona del chunk de destino tiene un límite independiente: `teleport.chunk-load-timeout-seconds: 30`. Si el servidor no logra cargarlo a tiempo, el viaje falla y libera el estado pendiente.

**Seguridad del destino** (`teleport.yml` → `safety`): `enabled` (activa o no la comprobación), `search-radius` (cuánto busca un sitio seguro), `dangerous-blocks` (bloques peligrosos), `blocked-worlds` (mundos a los que no se puede viajar).

**Límites** (`config.yml` → `limits`): `playerwarps-default: 3`, `homes-default: 3`, largos de nombre y descripción, palabras prohibidas.

**Orden de los warps de jugadores** (`config.yml` → `player-warps.ranking`):
```yaml
ranking:
  rating-weight: 0.55   # importancia de la nota en estrellas
  usage-weight: 0.45    # importancia de las visitas recientes
  window-days: 7        # cuántos días cuentan las visitas
```
Sube `rating-weight` si quieres que mande más la nota; sube `usage-weight` si quieres que mande más la popularidad.

**RTP** (`teleport.yml` → `rtp`): mundos activos (`enabled-worlds`), radio mínimo y máximo, centro, biomas bloqueados, coste, límite diario, ajustes por mundo (el Nether ya viene con valores propios).

**TPA** (`teleport.yml` → `tpa`): tiempo de caducidad, TPA entre mundos, coste, y `allow-unsafe-target` (si es `true`, te teletransporta aunque el otro jugador esté nadando o volando; por defecto `false`).

**Portales** (`teleport.yml` → `portals`): varita, cooldown, tamaño máximo, relleno, partículas y sonidos permitidos, y la política de comandos.

**Conflictos con otros plugins** (`config.yml` → `integrations.command-conflicts`): `takeover` (SourceWarp responde a los comandos repetidos; recomendado), `warn` (solo avisa) u `off`.

---

## 9. Menús y textos: cómo personalizarlos

### 9.1 Cambiar un texto
Abre `languages/es.yml` (o `en.yml`), busca la frase y cámbiala. Los colores usan un formato llamado **MiniMessage**:

```
<#36D1DC>texto en cian</#36D1DC>   <gold>texto dorado</gold>   <bold>negrita</bold>
```
Los nombres y descripciones que escriben los jugadores **nunca** se interpretan como formato, así que nadie puede romper los menús con ellos.

### 9.2 Cambiar un menú
Cada archivo de `menus/` es un menú. Un ejemplo sencillo:

```yaml
title: "<#36D1DC>Mi menú"
size: 27
items:
  ciudad:
    material: COMPASS
    slot: 13
    name: "<gold>Ir a la ciudad"
    actions:
      - "[PLAYER_COMMAND] warp ciudad"
```
- `size`: número de casillas (9, 18, 27, 36, 45 o 54).
- `slot`: posición del objeto (empieza en 0, arriba a la izquierda).
- `actions`: lo que pasa al hacer clic. Algunas acciones útiles: `[OPEN_MENU] nombre`, `[PLAYER_COMMAND] comando`, `[CLOSE_MENU]`, `[BACK]`, `[MESSAGE] texto`, `[PLAY_SOUND] sonido`.
- Para distinguir clics: `left-click-actions`, `right-click-actions`, `shift-left-click-actions`...
- Los objetos pueden tener `view-requirement` (por ejemplo `perm sourcewarp.admin`) para mostrarse solo a quien cumpla la condición.

**Los menús que vienen incluidos:** principal, warps, warps de jugadores (explorador), mis warps, filtros, orden, categorías, homes, TPA, RTP, spawn, ajustes, confirmaciones, portales (6 menús) y los menús de administración.

> **A prueba de errores (poka-yoke):** los comandos que no se pueden deshacer (`/delwarp`, `/delhome`, `/portal delete`, `/tpall`, quitar una categoría) piden **repetir el mismo comando en 15 segundos**; en los menús se pide confirmación al borrar, y al **pagar un viaje** se muestra el precio antes de cobrar (`economy.yml` → `confirm-paid-teleports`). Los nombres duplicados, precios inválidos y radios de RTP incoherentes (mínimo ≥ máximo) se rechazan con un aviso. En portales, click otra vez sobre el mismo bloque con la varita (o `/portal clear`) borra la selección, y al crear el portal la selección desaparece sola.

> Por seguridad, la acción `[CONSOLE_COMMAND]` en menús está **desactivada** (`menus.allow-console-actions: false`). Actívala solo si confías en todo el que pueda editar archivos de tu servidor.

> **Si vienes de una versión anterior:** borra las carpetas `plugins/SourceWarp/menus` y `plugins/SourceWarp/languages` (haz copia si las editaste) y reinicia, para que se creen los menús y textos nuevos. La base de datos se actualiza sola.

> Consejo: antes de tocar un menú, haz una copia del archivo. Si el plugin detecta un error en un menú, avisa en la consola con el nombre del archivo y la línea del problema, y sigue funcionando.

---

## 10. Compatibilidad con otros plugins

| Plugin | Qué hace SourceWarp con él |
|---|---|
| **Vault** | Usa su economía para costes, premios y tarifas. Sin Vault, todo es gratis |
| **PlaceholderAPI** | Añade datos para scoreboards, tab y hologramas (ver abajo) |
| **Multiverse-Core** | Carga mundos de destino si no están cargados |
| **WorldGuard** | No deja teletransportar donde la región lo prohíbe (salvo permiso `bypass.region`), el RTP evita regiones y se pueden importar como portales |
| **WorldEdit / FAWE** | Usa tu selección para crear portales |
| **EssentialsX, CMI y similares** | Si comparten comandos (`/home`, `/warp`, `/spawn`, `/back`, `/tpa`...), SourceWarp responde a ellos por defecto y lo anota en la consola. Para evitar hacer las cosas por duplicado, desactiva en ese plugin sus homes, warps, spawn y TPA |
| **Multiverse-Portals, AdvancedPortals** | Se avisa al arrancar. Mantén sus zonas **separadas** de las de SourceWarp para que no se pisen |

**Placeholders de PlaceholderAPI** (se escriben así: `%sourcewarp_nombre%`):

| Placeholder | Devuelve |
|---|---|
| `warps_total` / `playerwarps_total` / `portals_total` | Cuántos warps oficiales, de jugadores y portales hay |
| `player_warps` / `player_warps_limit` | Warps del jugador y su límite |
| `player_homes` / `player_homes_limit` | Casas del jugador y su límite |
| `player_visits` / `player_earnings` | Visitas y ganancias de sus warps |
| `favorites` | Cuántos favoritos tiene |
| `tpa_enabled` / `tpa_pending` | Si recibe peticiones / cuántas tiene pendientes |
| `back_count` | Posiciones guardadas para `/back` |
| `language` | Idioma del jugador |
| `rtp_world` / `rtp_remaining` | Mundo de RTP y usos que le quedan hoy |

Ejemplo: `Tus warps: %sourcewarp_player_warps%/%sourcewarp_player_warps_limit%`.

---

## 11. Base de datos

SourceWarp guarda warps, casas, portales, valoraciones, visitas y favoritos. El driver SQLite se descarga mediante la sección `libraries` de `plugin.yml`; si el servidor no tiene acceso a Internet durante el primer arranque, permite la descarga o instala previamente la dependencia.

- **Por defecto: SQLite.** Es un archivo en `plugins/SourceWarp/database/sourcewarp.db`. **No necesitas instalar un motor externo.** Paper descarga el driver JDBC automáticamente al iniciar SourceWarp.
- **Opcional: MySQL / MariaDB.** Útil si varios servidores comparten datos. En `config.yml`:
  ```yaml
  database:
    type: mysql
    mysql:
      host: localhost
      port: 3306
      database: sourcewarp
      user: usuario
      password: "contraseña"
  ```
  Reinicia el servidor tras cambiarlo.
- **Actualizaciones:** cuando instalas una versión nueva, la base de datos se **actualiza sola** al arrancar, sin perder datos.
- **Copias de seguridad:** copia la carpeta `plugins/SourceWarp/database/` con el servidor apagado (o usa las copias de tu hosting).

Para ver el estado: `/swadmin db`.

---

## 12. Seguridad

Lo que SourceWarp hace para protegerte:

- **Los nombres y descripciones de los jugadores nunca se interpretan como formato**, así que no pueden meter colores raros, enlaces clicables ni comandos.
- **Comprobación de lugar seguro** antes de teletransportar (se puede saltar solo en los sitios que tú marques como `insecure`).
- **Antispam** de comandos y **una sola petición** de teletransporte a la vez por jugador.
- La administración de portales forma parte de `sourcewarp.admin`. Los permisos para ejecutar comandos de portal como consola/OP y los bypass delicados siguen siendo independientes y no se conceden a jugadores normales.
- **Comandos de portal, por capas:**
  1. Jugador y mensaje no pueden dar más poder del que ya tiene el jugador.
  2. Consola y op necesitan **su propio permiso**, estar **activados en la config**, y que el comando **no esté bloqueado**.
  3. **Op viene desactivado** (`portals.commands.allow-op: false`).
  4. Siempre bloqueados para consola/op: `op`, `deop`, `stop`, `restart`, `reload`, `ban`, `whitelist`, `execute`, `lp`, `luckperms`, `pex`, `sudo`, `plugman` y comandos del propio plugin. Puedes añadir más en `portals.commands.blocked-commands`.
  5. Solo existen las variables `<player>`, `<uuid>`, `<world>`, `<portal>`, `<x>`, `<y>`, `<z>`; el nombre del jugador se valida antes de usarlo.
  6. Máximo 10 comandos por portal y 256 caracteres cada uno; sin saltos de línea ni caracteres de control.
  7. Si el servidor se cae mientras alguien tenía op temporal, **se le quita al volver a arrancar**.
  8. Cada ejecución queda en la consola (`portals.commands.log-executions`).
- **Registro de actividad**: se guarda quién creó, editó o borró cosas (`audit-log: true`, 30 días).

**Recomendaciones:** da `sourcewarp.portal.commands.console` solo a gente de máxima confianza, deja el op desactivado, y revisa de vez en cuando `/swadmin activity`.

---

## 13. Subir a GitHub y obtener el .jar

No necesitas compilar nada en tu ordenador: **GitHub lo hace por ti**.

1. Crea una cuenta en [github.com](https://github.com) y un **repositorio nuevo**.
2. Sube el contenido de esta carpeta a la **raíz** del repositorio: la carpeta `.github`, la carpeta `src`, y los archivos `pom.xml`, `README.md`, `LICENSE` y `.gitignore`. (Si subes por la web y te limita a menos de 100 archivos a la vez, súbelo en varias tandas.)
3. Al subir, GitHub ejecuta solo la compilación (pestaña **Actions**). Tarda 1-2 minutos.
4. Cuando termina, en la parte derecha del repositorio, apartado **Releases**, aparece una versión nueva (`v1.0.1`, `v1.0.2`...) con el archivo **`SourceWarp-x.y.z.jar`** para descargar.
5. Cada vez que subas cambios se crea un Release nuevo con número siguiente.

**Si quieres una versión con número propio** (por ejemplo `1.2.0`), crea una etiqueta:
```
git tag v1.2.0
git push origin v1.2.0
```

**Si algo falla:** entra a la pestaña **Actions**, abre la ejecución en rojo y verás la línea del error. Si el Release no se crea, revisa en *Settings → Actions → General → Workflow permissions* que esté en **Read and write permissions**.

---

## 14. Preguntas frecuentes y problemas comunes

**El plugin no carga / sale en rojo en `/plugins`.**
Revisa que usas **Paper** (no Spigot), versión **1.21+**, con **Java 21**. Mira la consola al arrancar: indica la causa.

**`/sw` dice que no tengo permiso.**
Nadie debería necesitar permisos para el menú. Mira si otro plugin de permisos quita `sourcewarp.menu`.

**Los comandos `/home`, `/warp`... los responde otro plugin.**
Por defecto SourceWarp los toma para sí (`integrations.command-conflicts: takeover`). Si no ocurre, escribe `/swadmin info` para ver qué detecta, o desactiva esas funciones en EssentialsX/CMI.

**"Destino no seguro" al teletransportar.**
El destino tiene lava, está en el aire, bajo el agua o no hay suelo cerca. Solución: crea el warp en un sitio firme o, si es intencional (arena en el aire), márcalo `insecure` con `/warpedit <warp> insecure true`.

**El RTP dice que el mundo no está permitido.**
Añade el mundo a `rtp.enabled-worlds` en `teleport.yml` y `/sw reload`.

**El RTP me deja en un sitio raro o tarda.**
Sube `rtp.max-attempts` o `rtp.timeout-seconds`, o reduce los radios.

**Los jugadores no pueden crear más warps.**
Límite por defecto: 3 (`config.yml` → `limits.playerwarps-default`). Para dar más a un rango: `sourcewarp.limit.playerwarps.<n>` (ej. `/lp group vip permission set sourcewarp.limit.playerwarps.10 true`); si tiene varios, cuenta el mayor. `sourcewarp.playerwarp.unlimited` quita el límite.

**No veo los portales que he creado.**
Los portales no se ven por sí solos: para ver el contorno usa `/portal show <nombre>`; para que se vean siempre, activa las partículas en el menú del portal.

**Mi portal rellenado de agua se rompe o fluye.**
El plugin impide que fluya. Si lo hace, comprueba que otro plugin (WorldGuard, un plugin de física) no esté cambiando esos bloques.

**El comando de portal no se ejecuta.**
Mira la consola: dirá si está bloqueado, o si `portals.commands.enabled` / `allow-console` / `allow-op` están desactivados.

**No funciona la economía.**
Instala **Vault** y un plugin de economía. Sin eso los costes se ignoran.

**¿Puedo cambiar el idioma de un solo jugador?**
Sí: `/sw lang`.

**¿Cómo actualizo el plugin?**
Apaga el servidor, reemplaza el `.jar` viejo por el nuevo y enciende. La base de datos se actualiza sola. Tus configuraciones y menús se conservan.

**¿Cómo reseteo un archivo de configuración a su estado original?**
Bórralo (o cámbiale el nombre) y reinicia: se vuelve a crear.

---

## 15. Glosario

| Palabra | Significado |
|---|---|
| **Plugin** | Programa que se añade al servidor |
| **Paper** | El programa de servidor sobre el que funciona SourceWarp |
| **Warp** | Lugar guardado al que se puede viajar |
| **Home** | Warp personal de un jugador |
| **TPA** | "Teleport Ask": pedir permiso para teletransportarse a alguien |
| **RTP** | "Random Teleport": viaje a un sitio aleatorio |
| **Cooldown** | Tiempo que hay que esperar para volver a usar algo |
| **Warmup** | Cuenta atrás antes de teletransportar |
| **Permiso** | Autorización para usar una función |
| **Op** | Operador: administrador del servidor |
| **Consola** | Terminal del servidor, con todos los poderes |
| **MiniMessage** | Formato de colores y estilos para textos |
| **YAML (.yml)** | Tipo de archivo de configuración: texto con sangrías, sin tabuladores |
| **Región** | Zona protegida (WorldGuard) |
| **Placeholder** | Etiqueta como `%sourcewarp_player_homes%` que otros plugins cambian por un valor |
| **Release** | Versión descargable publicada en GitHub |

---

*SourceWarp · Licencia incluida en `LICENSE`.*


### Convivencia con otros plugins de teletransporte

SourceWarp no depende de EssentialsX, CMI, zEssentials ni SunLight. El modo `integrations.command-conflicts: takeover` (predeterminado) hace que SourceWarp responda a los comandos compartidos después de cargar el servidor; las rutas con namespace del otro plugin se conservan. Al desactivar o descargar SourceWarp, restaura los propietarios de comandos que desplazó. Mantén desactivadas las funciones duplicadas del otro plugin (homes, warps, spawn, back y TPA) para evitar dos sistemas de persistencia o eventos de teletransporte.


### Interacción con límites de minijuegos

SourceWarp ejecuta los teletransportes mediante el flujo asíncrono de Paper y revierte el cargo de Vault cuando el teletransporte falla o un listener externo lo cancela. Por ejemplo, si SourceGames impide que un participante salga de su arena, el jugador no pierde dinero por ese intento. SourceWarp no necesita SourceGames para funcionar.


Automated ecosystem-boundary tests verify that SourceWarp has no dependency on another Source plugin and owns the teleport command family.


Al restaurar comandos desplazados, SourceWarp solo vuelve a instalar el propietario anterior si el mapa de comandos todavía apunta a su propio comando. Así no pisa una modificación posterior hecha por otro plugin.
