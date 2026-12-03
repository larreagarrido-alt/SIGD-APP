# KPI oficial de Community Manager

La ficha entregada por Gerencia el 03/12/2026 aplica solo a **Community Manager** (cargo 13). Community Manager Junior y Senior conservan sus KPI anteriores.

## Indicadores y metas

| Indicador | Meta oficial | Frecuencia |
| --- | ---: | --- |
| Gestión y administración de cuentas | 100 % | Diario |
| Copys y guiones | 95 % o más | Semanal |
| Cumplimiento de cronogramas | 100 % | Mensual |
| Atención e interacción | 90 % o más | Diario |
| Campañas ADS | 95 % o más | Por campaña |
| Calidad de contenidos | 100 % | Diario |
| Coordinación con clientes y producciones | 95 % o más | Semanal |
| Reportes y organización | 100 % | Semanal |

La ficha oficial **no fija cantidades** de cuentas, mensajes, piezas o campañas. Para cada indicador se registra cuántas unidades estaban planificadas y las realizadas salen de los seis registros diarios confirmados. El administrador debe contrastar el plan y la evidencia con las asignaciones reales antes de aprobar. Una cifra escrita por el trabajador no prueba por sí sola que se cumplió el trabajo.

En el editor, el plan oficial resume las tareas de lunes a sábado y muestra las metas diarias, semanales, mensuales y por campaña antes de cualquier entrega. Debajo de cada jornada se muestra el trabajo habitual del cargo, tomado del horario oficial. La fila «META» de la tabla y la columna «META» del resumen KPI muestran los ocho umbrales oficiales y su frecuencia. Al tocar cualquiera de esos porcentajes se abre «Metas del cálculo oficial»; al guardarlo en el servidor, el mismo umbral se utiliza en la ficha del colaborador y en el cálculo del servidor. Los nombres editados de actividades e indicadores también se muestran en el formulario del colaborador. Las rayas de los días y los totales semanales corresponden a resultados registrados y calculados, por eso empiezan sin cifras. La ficha de Gerencia no proporciona cantidades diarias fijas para este cargo.

Para un indicador: `resultado = min(100, realizado / planificado × 100)`. Su cumplimiento es `min(100, resultado / meta oficial × 100)`. Así, por ejemplo, 19 de 20 copys/guiones dan un resultado de 95 % y cumplen al 100 % la meta de ese indicador. Cada indicador aplicable pesa igual en el promedio semanal. Los días exigibles sin ficha confirmada cuentan como cero. Cronogramas y ADS se omiten del promedio semanal cuando no hubo actividad planificada en ese período. El porcentaje final no supera 100 %.

Las cantidades completadas se derivan del control diario, no del campo de resultado. Una evidencia identificable acompaña cada indicador con producción. El formulario y el porcentaje se envían para revisión; **no se acreditan puntos al enviarlo**. El administrador aprueba o rechaza al cierre de la semana, después de verificar las evidencias. Solo la aprobación acredita puntos y afecta al ranking.

La escala de puntos compartida por SIGD es: 90–100 % = 20; 80–89 % = 17; 60–79 % = 14; 40–59 % = 12; 1–39 % = 10; 0 % = 0. La tabla de niveles de la ficha Community Manager (Excelente desde 95 %, Muy Bueno 90–94 %, Bueno 80–89 %, Regular 70–79 %, Deficiente por debajo de 70 %) es **descriptiva** y no cambia esa escala de puntos.

## Publicación

1. Respaldar `wsnet_websiteplus` y los PHP que se reemplazarán.
2. Publicar los archivos nuevos de `backend/src/Kpi` y los controladores actualizados de `backend/src/Controllers` en las mismas rutas del servidor.
3. Importar una sola vez `database/migrations/V035__community_manager_oficial.up.sql` en `wsnet_websiteplus`. Migra solo el cargo 13 y conserva las asignaciones de Junior y Senior.
4. Instalar el APK release firmado con `versionCode 31` sobre el release anterior. Los APK de desarrollo usan otra firma y requieren un procedimiento de migración de instalación.

La compilación y las pruebas aisladas no sustituyen una comprobación con una ficha real de Community Manager en producción. Después de publicar, comprobar el envío, la vista de revisión, la aprobación o rechazo, los puntos y el ranking con una semana cerrada.
