# SourceWarp

Suite premium de teletransportación para **Paper 1.21+** (Java 21): warps del servidor, warps de jugadores con sistema de tiendas, homes, TPA, RTP, spawn, portales, `/back`, panel de administración y un motor de menús configurable por YAML.

*English: premium teleportation suite for Paper 1.21+ (Java 21) — server warps, player warps & shops, homes, TPA, RTP, spawn, portals, `/back`, admin panel, YAML-driven GUI. Full English language file included (`language: en`).*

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
| Tiendas y negocios | 11 categorías por defecto totalmente editables (`categories.yml`), explorador de tiendas, tiendas populares |
| Descubrimiento | Populares, más visitados, recientes, mejor valorados, recomendados, favoritos, mis warps, búsqueda, filtros (categoría/precio/propietario), orden asc/desc, paginación |
| Economía (Vault) | Coste de creación/uso/modificación, pago al propietario con comisión, descuentos por permiso, creación gratis por permiso, límites de precio, historial persistente, cobros con *commit/rollback* |
| Homes | Crear/borrar/renombrar, GUI, iconos, descripciones, favoritas, límites por permiso, costes, cooldowns, mundos prohibidos |
| TPA | `/tpa /tpahere /tpaccept /tpdeny /tpacancel /tptoggle /tpignore`, expiración, anti-spam, mensajes clicables, GUI, bloqueo de jugadores |
| RTP | Config por mundo, radio mín/máx, búsqueda segura acotada, WorldGuard, cooldown, coste, límites por permiso, efectos |
| Spawn | Global, por mundo y por grupo (permiso), al entrar, respawn, coste/cooldown |
| Portales | Selección de región con varita propia (sin WorldEdit), destino, cooldown, partículas, sonidos, permisos, coste, entre mundos (Multiverse opcional) |
| Admin tp | `/tp /tphere /tpall /back /top`, historial de ubicaciones, `/back` tras muerte configurable |
| Seguridad | Servicio central de teletransporte: ubicación segura, mundo existente, permisos, regiones, costes, anti-spam, cooldown, warmup cancelable |
| GUI | 42 menús YAML editables, acciones tipo DeluxeMenus, condiciones, estados visuales, sonidos por acción |
| PlaceholderAPI | `%sourcewarp_warps_total%`, `_player_warps`, `_player_homes`, `_player_visits`, `_player_earnings`, `_favorites`, `_tpa_pending`, `_rtp_world` |

## Estado

- Maven no se ejecutó en el entorno de desarrollo: la primera compilación real es la de GitHub Actions. Si falla, el error aparece en la pestaña Actions.
- No se ha probado en un servidor real. Spigot y Folia no están soportados (`folia-supported: false`).
- Permisos: están declarados en `src/main/resources/plugin.yml`. Límites por permiso: `sourcewarp.limit.homes.<n>`, `sourcewarp.limit.playerwarps.<n>`, `sourcewarp.discount.<porcentaje>`.

## Licencia

MIT — ver [`LICENSE`](LICENSE).
