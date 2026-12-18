# Discord cada 5

App Android con una sola funcion: abrir Discord en cada multiplo de 5 minutos del reloj
(12:00, 12:05, 12:10...), las 24 horas.

## Obtener el APK

**Opcion A, GitHub (sin instalar nada):**
1. Sube esta carpeta a un repositorio nuevo en GitHub.
2. Pestana *Actions* > *Build APK* > espera a que termine.
3. Descarga el artefacto `DiscordCada5-apk` (contiene `app-debug.apk`).

**Opcion B, Android Studio:** abre la carpeta y ejecuta *Build > Build APK(s)*.

## Configuracion en el telefono (una sola vez)
1. Instala el APK (permite "instalar apps desconocidas").
2. Abre la app y pulsa **1) Permitir mostrar sobre otras apps**: sin esto Android bloquea abrir Discord desde segundo plano.
3. Pulsa **2) Sin restricciones de bateria** (recomendado, sobre todo en Xiaomi, Samsung, Huawei, etc.).
4. Pulsa **Activar**.

## Notas
- Usa `AlarmManager.setAlarmClock`: es exacta y no la frena el modo Doze. Por eso Android muestra un icono de alarma en la barra de estado mientras esta activa.
- Se reprograma sola tras reiniciar el telefono.
- Si cierras la app a la fuerza desde Ajustes, Android cancela las alarmas; vuelve a abrirla y pulsa Activar.
