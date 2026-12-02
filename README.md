# SourceWarp

Suite premium de teletransportación para **Paper 1.21+** (Java 21): warps del servidor, warps de jugadores con valoración por estrellas, homes, TPA, RTP, spawn, portales, `/back`, panel de administración y un motor de menús configurable por YAML.

*English: premium teleportation suite for Paper 1.21+ (Java 21) — server warps, player warps with star ratings, homes, TPA, RTP, spawn, portals, `/back`, admin panel, YAML-driven GUI. Full English language file included (`language: en`).*

## Instalación

1. Descarga `SourceWarp-x.y.z.jar` desde **Releases** (o desde *Actions → Build → Artifacts*).
2. Cópialo a `plugins/` de un servidor **Paper 1.21+ con Java 21**.
3. Inicia el servidor una vez. Se crea `plugins/SourceWarp/` con toda la configuración.
4. Idioma global en `config.yml` → `language: es|en` (cada jugador puede elegir el suyo con `/sw lang`).

HikariCP y el driver MariaDB los descarga Paper al arrancar (sección `libraries` de `plugin.yml`); el driver SQLite ya viene con Paper. El JAR es pequeño porque no empaqueta dependencias.

### Dependencias opcionales (se detectan solas; si faltan, el plugin sigue funcionando)
Vault (economía) · PlaceholderAPI · Multiverse-Core · WorldGuard.

## Publicar en GitHub y obtener el JAR (sin compilar en tu PC)

1. Crea un repositorio y sube **todo el contenido de esta carpeta** (incluida `.github/`).
2. Cada `push` a `main`/`master` y cada Pull Request ejecutan **Actions → Build**: compila con Java 21 + Maven, corre las pruebas y sube el JAR como *artifact*.
3. Para publicar un **Release** con el JAR adjunto:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
   El workflow fija la versión del JAR a la del tag (`v1.0.0` → `SourceWarp-1.0.0.jar`), construye y crea el Release automáticamente.
4. Si el repositorio es privado o tus Actions tienen permisos restringidos: *Settings → Actions → General → Workflow permissions → Read and write*.

## Qué incluye

| Módulo | Contenido |
|---|---|
| Warps del servidor | CRUD, icono, categoría, coste, permiso, cooldown, límite de usos, públicos/privados, destacados, visitas, registro |
| Warps de jugadores | Propietario, descripción, icono, categoría, precio de entrada, visitas, valoraciones (1-5), favoritos, estadísticas, ingresos, activar/desactivar, privacidad, reportes, suspensión por admins |
| Categorías | 11 categorías por defecto totalmente editables (`categories.yml`) |
| Descubrimiento | `/pwarp` muestra primero los warps mejor valorados (1-5 ★) y más usados en los últimos 7 días (`player-warps.ranking` en config.yml); también recientes, favoritos, mis warps, búsqueda, filtros (categoría/precio/propietario/estrellas mínimas), orden asc/desc, paginación |
| Economía (Vault) | Coste de creación/uso/modificación, pago al propietario con comisión, descuentos por permiso, creación gratis por permiso, límites de precio, historial persistente, cobros con *commit/rollback* |
| Homes | Crear/borrar/renombrar, GUI, iconos, descripciones, favoritas, límites por permiso, costes, cooldowns, mundos prohibidos |
| TPA | `/tpa /tpahere /tpaccept /tpdeny /tpacancel /tptoggle /tpignore`, expiración, anti-spam, mensajes clicables, GUI, bloqueo de jugadores |
| RTP | Config por mundo, radio mín/máx, búsqueda segura acotada, WorldGuard, cooldown, coste, límites por permiso, efectos |
| Spawn | Global, por mundo y por grupo (permiso), al entrar, respawn, coste/cooldown |
| Portales | Todo editable desde menús GUI (`/portal`): región con varita o WorldEdit/WorldGuard, contorno visible, relleno (agua, lava, portal del Nether/End, telaraña), partículas y sonidos por portal, comandos (jugador, mensaje, consola, op) con permisos y bloqueos de seguridad, destino, cooldown, coste, permisos |
| Compatibilidad | WorldEdit y WorldGuard (importar regiones), Multiverse, Essentials/CMI (los comandos repetidos se resuelven con `integrations.command-conflicts`), aviso si hay otros plugins de portales |

**Seguridad de los comandos de portal:** jugador y mensaje no pueden escalar privilegios; consola y op exigen permisos propios (`sourcewarp.portal.commands.console` / `.op`, que no se dan ni a los operadores por defecto), op está desactivado en `teleport.yml`, `op/stop/execute/lp…` están siempre bloqueados para consola/op, las variables son un conjunto cerrado y el op temporal se recupera si el servidor cae.
| Admin tp | `/tp /tphere /tpall /back /top`, historial de ubicaciones, `/back` tras muerte configurable |
| Seguridad | Servicio central de teletransporte (ver `docs/ARCHITECTURE.md`): ubicación segura, mundo existente, permisos, regiones, costes, anti-spam, cooldown, warmup cancelable |
| GUI | 42 menús YAML editables, acciones tipo DeluxeMenus, condiciones, estados visuales, sonidos por acción |
| PlaceholderAPI | `%sourcewarp_warps_total%`, `_player_warps`, `_player_homes`, `_player_visits`, `_player_earnings`, `_favorites`, `_tpa_pending`, `_rtp_world` |

## Documentación

- [`docs/PERMISSIONS.md`](docs/PERMISSIONS.md) — todos los permisos y nodos numéricos.
- [`docs/MENUS.md`](docs/MENUS.md) — formato de menús, acciones, condiciones y seguridad.
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — arquitectura, hilos, almacenamiento, decisiones de compatibilidad.

## Estado y verificación (honesto)

- Código y pruebas están pensados para compilar con `mvn verify` en GitHub Actions. **Maven no se ejecutó en el entorno de desarrollo** (sin acceso a los repositorios Maven); la comprobación previa fue `javac` contra las fuentes de la API de Paper y no reportó errores en el código del proyecto.
- Pruebas ejecutadas localmente (JUnit 5, 80 pruebas, todas correctas): seguridad de ubicaciones, cooldowns, texto/saneado, condiciones de menús, límites por permiso, filtros/orden/paginación, economía (commit, rollback, doble cobro, fallo de pago, conservación del dinero), almacenamiento SQLite real (migraciones, persistencia, valoraciones, favoritos, ledger) y validación de todos los YAML (paridad es/en, MiniMessage, referencias y acciones de menús).
- `MenuParsingTest` (usa `YamlConfiguration` de Bukkit) solo se ejecuta en CI.
- **No probado en un servidor real**: no se ha arrancado Paper, por lo que Vault, PlaceholderAPI, WorldGuard, Multiverse, MySQL/MariaDB, la apariencia real de los menús y los eventos en vivo (warmup, portales, TPA con jugadores conectados) no están verificados en ejecución. No se promete compatibilidad con Spigot ni con Folia (`folia-supported: false`): el plugin usa la API de Paper/Bukkit y no se ha probado en otras plataformas.
- Prueba la primera build en un servidor de pruebas antes de producción y abre un issue con el log si algo falla.

## Licencia

MIT — ver [`LICENSE`](LICENSE).
