# KPI oficial de Community Manager

La ficha nueva aplica solo al cargo **Community Manager** (cargo 13). Junior y Senior conservan sus KPI.

## Metas semanales usadas en el cálculo

| Indicador | Meta |
| --- | ---: |
| Cuentas gestionadas | 12 |
| Publicaciones de contenidos | 20 |
| Cronogramas de publicaciones | 3 |
| Copys elaborados | 20 |
| Guiones para videos | 20 |
| Gestión de campañas ADS | 4 |
| Coordinación con clientes | 3 |
| Supervisión de calidad de contenidos | 6 |

La imagen inicial del reporte decía 25 copys y 25 guiones. La distribución diaria confirmada suma 20 de cada uno; el usuario confirmó que **20 semanales** es la cifra oficial. La ficha, el editor y el servidor deben usar 20.

## Plan diario

| Actividad | Lun | Mar | Mié | Jue | Vie | Sáb |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Cuentas gestionadas | 2 | 2 | 2 | 2 | 2 | 2 |
| Publicaciones | 5 | — | 5 | — | 5 | 5 |
| Cronogramas | 1 | — | 1 | — | 1 | — |
| Copys | 5 | — | 10 | — | 5 | — |
| Guiones | 5 | — | 10 | — | 5 | — |
| Campañas ADS | — | 2 | — | — | — | 2 |
| Coordinación con clientes | — | 1 | — | 1 | — | 1 |
| Sesión fotográfica | — | 1 | — | 1 | — | — |
| Supervisión de calidad | 1 | 1 | 1 | 1 | 1 | 1 |

El martes y jueves también se atienden mensajes y se interactúa con leads. No se definió una cuota numérica para esas actividades. El plan diario orienta el registro; el porcentaje oficial compara los totales semanales con las ocho metas de la primera tabla. Se pueden registrar tareas adicionales sin alterar las metas.

Las referencias mensuales comunicadas son: 12 cuentas, 12 cronogramas, 100 copys, 100 guiones, 15 campañas ADS, 26 supervisiones de calidad y 12 coordinaciones. Son referencias separadas; no sustituyen las metas semanales.

## Cálculo y revisión

Cada indicador toma su cantidad de las jornadas confirmadas: `cumplimiento = min(100 %, cantidad registrada / meta semanal × 100)`. Los ocho indicadores pesan igual. Una jornada exigible sin enviar limita el porcentaje general a `jornadas enviadas / jornadas exigibles × 100`; no se vuelve a multiplicar cada indicador por esa proporción. Las ausencias autorizadas ajustan cada meta según la distribución diaria del indicador: por ejemplo, si no se exige el sábado, no se exigen las dos campañas ADS programadas ese día. Un número escrito en un campo de resultado no cambia la cantidad calculada. La ficha oficial no tiene un campo de evidencia por indicador: las observaciones diarias permiten describir entregables o añadir enlaces. El administrador revisa la producción y aprueba o rechaza; el envío por sí solo no da puntos ni modifica el ranking.

La política de puntos da la misma oportunidad máxima de **20 puntos por día exigible** a cargos de evaluación diaria y semanal. Una semana de seis días puede acreditar hasta 120 puntos después de una única aprobación semanal; una ausencia autorizada reduce ese máximo porque ese día no fue exigible. El porcentaje alcanzado aplica la escala de 0, 10, 12, 14, 17 o 20 puntos por día. Un límite por jornadas confirmadas impide acreditar puntos de días sin entrega y no penaliza una semana completa que obtuvo 90 %. El cierre mensual promedia **todos los días KPI exigibles**: los días sin entrega aprobada cuentan 0 % y los permisos o vacaciones aprobados no entran en el denominador. La evaluación semanal aporta su porcentaje a cada día exigible de esa semana. Para el cierre, una semana que atraviesa dos meses pertenece al mes en que termina. Los premios por puesto usan este promedio; los puntos brutos no desempatan a favor de cargos con más formularios. Los empates reales requieren la resolución de Gerencia prevista para los premios con cupos limitados.

El editor permite cambiar las ocho metas numéricas y publicarlas como una revisión nueva. Los reportes vinculados a una revisión anterior conservan sus metas históricas, salvo las revisiones antiguas que usaban el formato porcentual reemplazado. El horario de actividades existente se conserva.

## Publicación

La entrega requiere el APK actualizado y los PHP de `backend/src/Kpi` publicados en su misma ruta. La migración `database/migrations/V035__community_manager_oficial.up.sql` se importa **solo si no se había importado**. Después se importa una sola vez `database/migrations/V036__community_manager_metas_semanales.up.sql` para actualizar las etiquetas del horario en el servidor. Comprobar con una cuenta Community Manager y una cuenta administradora: registro diario, tabla semanal, observaciones, aprobación o rechazo, puntos y ranking. Una compilación local no confirma por sí sola el comportamiento del servidor de producción.

La compilación release usa la firma permanente de SIGD. Android no permite instalarla encima de una instalación firmada para desarrollo. En un teléfono que ya tenga la variante de Android Studio, instalar la actualización de desarrollo con la misma firma conserva la sesión y los borradores. Para pasar ese teléfono a release hay que respaldar o sincronizar las fichas pendientes, desinstalar la variante de desarrollo e instalar release. Las nuevas instalaciones deben usar release desde el principio para que sus próximas actualizaciones conserven los datos.
