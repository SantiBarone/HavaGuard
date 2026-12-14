# TimeGuard – Control de uso y penalización sonora (Android)

Aplicación móvil Android 100% offline (Kotlin + Jetpack Compose + Room + Foreground Service) que monitoriza el tiempo de uso diario de aplicaciones seleccionadas y reproduce una penalización sonora persistente cuando se supera el límite configurado, sin bloquear ni cerrar las aplicaciones vigiladas.

## Características implementadas

- **Dashboard interactivo (`Panel`)**:
  - Control global de encendido/pausa del servicio y métricas del día (uso total, apps vigiladas, apps excedidas).
  - **Gestión rápida de límites**: botones `-5m`, `+5m` y diálogo editor con presets (`15m`, `30m`, `60m`, `90m`, `120m`, `180m`), deslizador y entrada exacta en minutos (`1–1440`).
  - **Control de sonidos en el Dashboard**: cambiar entre audios integrados (**Hava Nagila** por defecto, **Sirena de Alerta**, **Alarma Digital**) o importar cualquier archivo de audio local del dispositivo; botón **Probar / Detener**; interruptor de sonido y controles para **Cancelar sonido (15m)** o **Silenciar hoy**.
  - Activar/pausar o eliminar aplicaciones vigiladas en cualquier momento.
- **Selector de aplicaciones instaladas**: búsqueda en tiempo real con íconos reales del dispositivo y selección individual de límite diario.
- **Motor de detección y penalización (`TimeGuardMonitorService` + `UsageStatsTracker` + `PenaltyAudioController`)**:
  - Calcula el tiempo acumulado desde la medianoche local (`00:00`) usando `UsageStatsManager.queryEvents()`.
  - Cuando una app vigilada alcanza o supera su límite diario y permanece en primer plano, eleva el volumen multimedia (`STREAM_MUSIC`) al máximo (respetando restricciones del sistema) y reproduce en bucle el audio configurado con `MediaPlayer`.
  - Se detiene al cerrar la app, cambiar a otra aplicación o apagar la pantalla, y se reactiva si se vuelve a abrir cualquier app excedida.
  - Reinicio automático diario al cruzar la medianoche local (y mediante `SystemEventReceiver` para cambios de fecha/hora/zona horaria o reinicio del dispositivo).
- **Estadísticas y Ajustes**:
  - Comparativa visual uso vs. límite, lista de apps excedidas e historial de los últimos 7 días guardado localmente en Room (`timeguard.db`).
  - Privacidad total: no declara el permiso `INTERNET`.

## Estructura del proyecto

- `app/src/main/java/com/timeguard/app/domain/LimitEvaluator.kt`: lógica pura de evaluación de límites, silenciados y medianoche.
- `app/src/main/java/com/timeguard/app/data/usage/UsageStatsTracker.kt`: lectura de eventos de `UsageStatsManager` y cálculo de tiempo diario.
- `app/src/main/java/com/timeguard/app/data/local/`: entidades Room (`MonitoredAppEntity`, `DailyUsageEntity`), `TimeGuardDao` y `TimeGuardDatabase`.
- `app/src/main/java/com/timeguard/app/data/preferences/SettingsRepository.kt`: preferencias en DataStore.
- `app/src/main/java/com/timeguard/app/service/PenaltyAudioController.kt`: control de `MediaPlayer` y volumen `AudioManager`.
- `app/src/main/java/com/timeguard/app/service/TimeGuardMonitorService.kt`: servicio en primer plano (`mediaPlayback`) con notificaciones interactivas.
- `app/src/main/java/com/timeguard/app/ui/`: `TimeGuardViewModel`, `DashboardScreen`, `AppPickerSheet`, `StatisticsScreen`, `SettingsScreen` y diálogos.
- `app/src/main/res/raw/`: `hava_nagila.wav`, `siren_alert.wav` y `digital_alarm.wav`.

## Cómo abrir y compilar

1. Abre la carpeta `TimeGuard` en **Android Studio** (Ladybug / Koala o superior con JDK 17 y Android SDK 35).
2. Permite que Android Studio sincronice Gradle y descargue las dependencias configuradas en `gradle/libs.versions.toml`.
3. Ejecuta los tests unitarios (`LimitEvaluatorTest` y `UsageStatsCalculationTest`) o instala la app en un dispositivo/emulador Android (API 26+).
4. En el primer arranque, concede el permiso **Acceso a estadísticas de uso** desde el aviso del Panel.
