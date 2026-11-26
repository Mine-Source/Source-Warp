# SourceTravel

Plugin de teletransportación para **Spigot / Paper** (Minecraft 1.20.6 a 1.21.11, Java 21).

## Estado de esta versión

Implementado y listo para compilar en GitHub Actions:

- Warps: crear, actualizar, eliminar, públicos y privados, permisos individuales por warp, contador de visitas, validación de nombres.
- ServerWarps: `/setspawn` y `/spawn`.
- Homes: `/sethome`, `/home`, `/delhome`, `/homes`, límites por permisos, homes ilimitadas para administradores, soporte multimundo, confirmación para sobrescribir, protección ante mundos eliminados.
- Motor central de teletransportación: cuenta regresiva, cancelación al moverse, recibir daño o atacar, cooldowns independientes por función, bypass por permisos.
- Almacenamiento SQLite con migraciones versionadas, escrituras asíncronas en un único hilo dedicado y caché en memoria.
- Mensajes en español en `messages_es.yml`.
- Pruebas unitarias para validación de nombres y codificación de ubicaciones.

**Pendiente (no implementado todavía):** GUIs, PlayerWarps, RTP, portales, WarpSigns, TPA/TPAHere/Back, economía con Vault, PlaceholderAPI, integraciones (WorldGuard, LuckPerms, Multiverse, EssentialsX), importación/exportación, copias de seguridad, comandos `/travel`, API pública y eventos personalizados, modo de mantenimiento.

Los módulos pendientes no aparecen en `plugin.yml` ni en la documentación como funciones disponibles.

## Compilación

La compilación se realiza en GitHub Actions (`.github/workflows/build.yml`):

- Cada push a `main` ejecuta `mvn verify` (compila y ejecuta las pruebas) y publica el JAR como artifact.
- Cada etiqueta `v*` crea un GitHub Release con el JAR adjunto.

Para compilar manualmente: `mvn -B package` (requiere JDK 21 y acceso al repositorio de Spigot).

## Instalación

1. Copia `SourceTravel-1.0.0.jar` en `plugins/`.
2. Reinicia el servidor. Se generan `config.yml`, `messages_es.yml` y `sourcetravel.db` en `plugins/SourceTravel/`.

## Permisos principales

| Permiso | Función |
|---|---|
| `sourcetravel.warp.use` | Usar warps públicos (por defecto: todos) |
| `sourcetravel.warp.use.<nombre>` | Acceso individual a un warp |
| `sourcetravel.warp.set` / `delete` | Crear, modificar y eliminar warps propios |
| `sourcetravel.warp.admin` | Gestionar cualquier warp |
| `sourcetravel.home.use` / `set` / `delete` | Homes |
| `sourcetravel.homes.<n>` / `sourcetravel.homes.unlimited` | Límite de homes |
| `sourcetravel.spawn` / `sourcetravel.spawn.set` | Spawn |
| `sourcetravel.bypass.cooldown` / `bypass.delay` | Ignorar cooldowns o la cuenta regresiva |

Para restringir un warp a un grupo: quita `sourcetravel.warp.use` al grupo y concede `sourcetravel.warp.use.<nombre>` solo a quien deba entrar.

## Arquitectura

```
dev.sourcetravel
├── SourceTravelPlugin     bootstrap, carga de datos y registro de comandos/eventos
├── model                  Place (ubicación serializable), Warp, Home (records inmutables)
├── storage                DataStore (SQLite, migraciones, hilo de E/S), repositorios SQL
├── service                WarpService, HomeService (caché + persistencia asíncrona)
├── teleport               TeleportService (motor central), TeleportListener (cancelaciones)
├── command                TravelCommand (comandos y autocompletado)
└── util                   Messages, Names, Perms
```

Decisiones:

- **Hilo principal:** solo lee la caché en memoria y llama a la API de Bukkit. Las escrituras SQL se ejecutan en un hilo dedicado. Al apagar el servidor se espera a que terminen las escrituras pendientes.
- **Carga inicial:** los warps y homes se cargan una vez al arrancar, antes de aceptar jugadores.
- **Ubicaciones:** se guardan como texto (`mundo;x;y;z;yaw;pitch`) y se validan al leerlas. Un mundo inexistente se detecta al teletransportar, no al cargar.
- **Compatibilidad:** se compila contra la API de Spigot 1.20.6, sin NMS, sin reflexión y sin métodos exclusivos de Paper. El mensaje de la barra de acción usa la API de Spigot.

## Pruebas

`mvn verify` ejecuta las pruebas de `Names` y `Place`. Las pruebas de integración con servidor real no están incluidas en esta versión.
