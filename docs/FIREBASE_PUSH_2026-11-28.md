# Avisos de SIGD con Firebase

## Qué se agregó

El APK registra el token FCM del teléfono para la cuenta que inició sesión. Al cerrar sesión, el servidor desvincula el teléfono. Al recibir un formulario KPI o al aprobar u observar una evaluación, la API envía el aviso por Firebase Cloud Messaging. Los recordatorios de turnos siguen usando las alarmas locales ya existentes y consultan el calendario y los KPI pendientes del servidor antes de mostrarse.

La cuenta de servicio de Firebase permanece en `websiteplus_backend/config/firebase-service-account.json`, fuera de `public_html`. No debe subirse a GitHub ni incluirse en un ZIP público. `google-services.json` se usa solo para compilar el APK y también está excluido del repositorio.

## Publicación en cPanel

1. Respaldar los PHP actuales y la base `wsnet_websiteplus`.
2. Importar una vez `SQL/V033__push_dispositivos.up.sql` en `wsnet_websiteplus`.
3. Subir los archivos de `CPANEL` respetando exactamente sus rutas. Crear `websiteplus_backend/src/Push` si no existe.
4. Subir el JSON de la cuenta de servicio descargado de Firebase a `websiteplus_backend/config/firebase-service-account.json`. Renombrarlo allí. No colocarlo en `public_html`. Dejar permisos de lectura solo para la cuenta del servidor cuando el alojamiento lo permita.
5. Instalar `SIGD-Firebase-debug.apk` sin borrar los datos de la app y abrir una sesión para registrar el token.

El paquete local está en `C:\Users\Jair L.G\Downloads\SIGD_FIREBASE_PUSH_20261128`. La clave privada **no** se incluye en ese paquete.

## Avisos de vencimiento sin abrir la app

El APK programa cuatro alarmas locales y consulta los turnos pendientes al dispararlas. Para que **el servidor** cree y envíe avisos incluso cuando nadie abre SIGD, se incluye `websiteplus_backend/bin/dispatch_kpi_push.php`. Ese archivo requiere un programador de tareas en el alojamiento que ejecute PHP CLI periódicamente; subirlo por sí solo no lo ejecuta. El panel de cPanel visto hasta ahora no ofrece «Trabajos cron», así que esta parte sigue pendiente de configurar con el proveedor de hosting o con otro programador seguro. No afirmar entrega garantizada: Android puede bloquear avisos si el usuario desactiva permisos, silencia el canal o fuerza la detención de la app.

## Verificación

- `assembleDebug`: correcto.
- `testDebugUnitTest`: correcto.
- Sintaxis de los ocho PHP implicados: correcta.
- Pruebas de integración PHP: no ejecutadas; el MySQL local de XAMPP rechaza la conexión.
- Envío real a Firebase: pendiente de publicar SQL, PHP, clave privada y APK, e iniciar sesión en un teléfono.
