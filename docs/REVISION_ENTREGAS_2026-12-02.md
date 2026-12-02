# Revisión de entregas KPI para distribuir SIGD — 2 de diciembre de 2026

## Contador de turnos

La versión anterior de Inicio infería `entregados = turnos exigibles - pendientes`. Esa resta no demuestra que exista una ficha por cada turno. Ahora la API devuelve `turnos_kpi_entregados` a partir de las unidades reales de los formularios, y Android utiliza ese dato. El contador de pendientes visible se obtiene de los turnos exigibles menos los entregados para mantener los tres números coherentes. Las fichas de Programación y Diseño Junior sin turno identificable ya no cubren artificialmente todo el día.

En Programación también se fija la fecha y el turno visibles inmediatamente antes de guardar la ficha. Al pasar de mañana a tarde, el modelo recibe el nuevo turno aunque el selector no dispare su callback.
El servidor rechaza nuevas fichas de Programación sin fecha y turno válidos, con un error claro; así no quedan entregas aceptadas que luego no se puedan contar.

Se retiró de la ficha de Diseño Junior el botón visible «Alarmas / BD» que lanzaba notificaciones de prueba. Los avisos oficiales del servidor y del teléfono no dependen de ese botón.

El APK v22 se instaló encima del debug previo sin borrar datos en el Motorola conectado. Tras cerrar el proceso y abrirlo, conservó la sesión y mostró **1/2** KPI entregados con la API anterior. La captura anterior mostraba **2/2**. Aún faltaba publicar el PHP nuevo para comprobar el dato autoritativo y la fecha de próxima entrega de esa misma cuenta.

## Comprobaciones realizadas

- Servidor aislado con bases sintéticas: **886 comprobaciones correctas** (el número exacto puede variar al volver a ejecutar la batería). Incluye acceso por cargo, envío e idempotencia, revisión, puntos, ranking, avisos y retorno de trabajadores activos.
- Pruebas directas de `KpiFormCompletion`: una ficha de mañana cuenta un turno; una ficha de Programación sin turno no cuenta como día entero.
- Pruebas unitarias Android, compilación debug y release, y lint de release: correctos.
- La firma release conserva el certificado SHA-256 `c1b49c2648f5c76a0f9865239afe6c2662d49ecb634d3ef6f11ac4df8999dc08` de la entrega anterior. `versionCode` avanza de 21 a 22.
- Los archivos Firebase y la clave de firma permanecen fuera de Git.

## Verificación pendiente en producción

### Hallazgos confirmados en producción

La consulta del 2 de diciembre encontró **una sola ficha** de Programación, `id_detalle=15`, trabajador `12`, cargo `6`. El campo `turno` se guardó vacío. Su identificador de envío corresponde inequívocamente a **mañana** y no hay evaluación vinculada; por eso la lectura anterior podía interpretarla como dos turnos. La reparación puntual está en `REPARAR_FICHA_15_Y_RANKING_2026-12-02.sql`: agrega solo ese turno a la ficha si todos los datos siguen coincidiendo. El cálculo queda en **1/2 entregados**, con la tarde pendiente. No concede puntos ni aprueba la ficha.

La configuración `ranking_visibilidad` es `EMPRESA`, pero la consulta de permisos no devolvió `ranking.ver` para los roles 5 y 6. La misma reparación agrega ese permiso con alcance `TODOS`, respetando la visibilidad ya configurada y sin incluir al administrador en la clasificación. Las excepciones individuales `DENEGAR` siguen teniendo prioridad.

La reparación requiere un respaldo actualizado de la base antes de ejecutarla. En producción se observó `turno_ficha=Turno Mañana...` y `roles_con_ranking_empresa=2`. La ejecución repetida devolvió `ficha_corregida=0` y `permisos_agregados=0`: no duplicó la ficha ni los permisos. El SQL se probó también en una base sintética con cotejos distintos, comprobando que corrige una ficha válida, conserva su hash, se puede repetir y no altera una ficha ya vinculada a evaluación.

Después de la reparación, el APK v22 instalado en el Motorola mostró **2 turnos exigibles, 1 entregado y 1 pendiente**. «Mi ranking» dejó de mostrar «No disponible» y pasó a «Sin evaluaciones aprobadas». Esto confirma que el acceso ya responde; la posición solo aparecerá después de una evaluación real aprobada. La captura se tomó con la sesión conservada después de reiniciar el proceso de la app.

1. Publicar la revisión final de `KpiFormsController.php`, que rechaza futuras fichas de Programación sin fecha o turno. La versión anterior de ese archivo ya estaba publicada; el PHP final aún requiere reemplazo.
2. Repetir un ciclo real con el administrador: recibir ficha, ver fecha y turno, aprobar u observar, confirmar que solo una aprobación suma puntos y que el ranking muestra ese movimiento. La batería aislada no sustituye esa observación en producción.
3. Comprobar aviso FCM con SIGD cerrada en un segundo teléfono. Antes de este despliegue solo se había observado un dispositivo con token. Cada teléfono debe abrir sesión y conceder notificaciones.
4. El catálogo de premios de producción quedó vacío tras retirar cuatro premios de prueba. Publicar premios y reglas reales antes de prometer premios por posición mensual.

El porcentaje del KPI se calcula con metas oficiales, pero las actividades declaradas por una persona requieren revisión de evidencias por el administrador. El software no puede probar por sí solo que una tarea descrita fue realizada.
