<?php
declare(strict_types=1);

namespace WebSitePlus\Controllers;

use WebSitePlus\Auth\Authorization;
use WebSitePlus\Auth\KpiLaborCalendar;
use WebSitePlus\Core\Database;
use WebSitePlus\Core\Request;
use WebSitePlus\Core\Response;
use WebSitePlus\Kpi\KpiFormCompletion;
use WebSitePlus\Kpi\KpiOfficialScore;

final class DashboardController
{
    private static function expectedSubmissions(\PDO $db, \DateTimeImmutable $start, \DateTimeImmutable $weekEnd): array
    {
        $today = (new \DateTimeImmutable('today', new \DateTimeZone('America/Lima')))->format('Y-m-d');
        $workers = $db->query('SELECT v.id_trabajador,v.nombre_completo,v.cargo_nombre,
            (SELECT COUNT(*) FROM usuarios u WHERE u.id_trabajador=v.id_trabajador
                AND u.id_rol IN (5,6)) AS es_equipo,
            MIN(a.fecha_inicio) AS asignado_desde
            FROM vw_wp_empleados_estado v
            JOIN wp_kpi_formulario_cargos m ON m.id_cargo=v.id_cargo AND m.aprobado_en IS NOT NULL
            LEFT JOIN wp_kpi_definiciones d ON d.id_cargo_objetivo=v.id_cargo
                AND d.activo=1 AND d.regla_aprobada_en IS NOT NULL
            LEFT JOIN wp_kpi_asignaciones a ON a.id_trabajador=v.id_trabajador
                AND a.id_kpi=d.id_kpi AND a.activo=1
            WHERE v.condicion_operativa NOT IN ("INACTIVO","DESVINCULADO")
            GROUP BY v.id_trabajador,v.nombre_completo,v.cargo_nombre')->fetchAll(\PDO::FETCH_ASSOC);
        $reports = $db->prepare('SELECT id_trabajador,tipo_formulario,payload_json
            FROM wp_kpi_formularios_detalle WHERE actualizado_en>=? ORDER BY id_detalle DESC');
        $reports->execute([$start->format('Y-m-d H:i:s')]);
        $completed = [];
        foreach ($reports as $report) {
            $payload = json_decode((string)$report['payload_json'], true);
            if (!is_array($payload)) continue;
            $worker = (int)$report['id_trabajador'];
            $completed[$worker] ??= [];
            $completed[$worker] += KpiFormCompletion::units((string)$report['tipo_formulario'], $payload);
        }
        $counts = ['pendientes'=>0,'vencidas'=>0,'abiertas'=>[]];
        $last = $weekEnd->modify('-1 day')->format('Y-m-d');
        foreach ($workers as $worker) {
            $id = (int)$worker['id_trabajador'];
            // A worker with no prior assignment begins on first use; past shifts
            // must not become overdue simply because the app was installed later.
            $activeFrom = max(KpiOfficialScore::LAUNCH_DATE,
                (string)($worker['asignado_desde'] ?: $today));
            try {
                $calendar = KpiLaborCalendar::periodCoverage($id, $start->format('Y-m-d'), $last);
            } catch (\Throwable $ignored) {
                continue;
            }
            foreach ($calendar['dias'] as $day) {
                $date = (string)$day['fecha'];
                if ($date < $activeFrom || $date > $today || !empty($day['permiso_aprobado'])
                    || ($day['estado'] ?? '') !== 'EXIGIBLE') continue;
                $done = $completed[$id] ?? [];
                if (!empty($done[$date.':DIA'])) continue;
                $missing = (int)(!empty($day['manana']) && empty($done[$date.':MANANA']))
                    + (int)(!empty($day['tarde']) && empty($done[$date.':TARDE']));
                if ($missing === 0) continue;
                $status = $date < $today ? 'Vencido' : 'Pendiente';
                $key = $status === 'Vencido' ? 'vencidas' : 'pendientes';
                $counts[$key] += $missing;
                $counts['abiertas'][] = [
                    'id_trabajador'=>$id,'estado'=>$status,'fecha_limite'=>$date,
                    'cantidad'=>$missing,'nombre_completo'=>$worker['nombre_completo'],
                    'cargo_nombre'=>$worker['cargo_nombre'],
                    'manana_pendiente'=>(int)(!empty($day['manana']) && empty($done[$date.':MANANA'])),
                    'tarde_pendiente'=>(int)(!empty($day['tarde']) && empty($done[$date.':TARDE'])),
                    'es_equipo'=>(int)$worker['es_equipo'],
                ];
            }
        }
        return $counts;
    }

    /**
     * GET /api/v1/dashboard/resumen
     * Resumen integral para la pantalla de Administración y Bienestar de tu amiga.
     */
    public function resumen(Request $request, array $session): void
    {
        Authorization::require($session, 'dashboard.admin');
        \WebSitePlus\Auth\LaborPolicy::syncLeaves();
        $db = Database::getConnection();
        $periodo = $request->getQuery('periodo', date('o-\WW')); // Año ISO y semana ISO
        if (!is_string($periodo) || !preg_match('/^(\d{4})-W(\d{2})$/D', $periodo, $parts)) {
            Response::error('Semana inválida', 422, 'VALIDATION_FAILED');
        }
        $start = (new \DateTimeImmutable('now', new \DateTimeZone('America/Lima')))
            ->setISODate((int)$parts[1], (int)$parts[2], 1)->setTime(0, 0);
        if ($start->format('o-\WW') !== $periodo) {
            Response::error('Semana inválida', 422, 'VALIDATION_FAILED');
        }
        $weekEnd = $start->modify('+7 days');
        $hoy = date('Y-m-d');
        $inicioSemana = date('Y-m-d', strtotime('monday this week'));

        // 1. Métricas de Personal (desde vista analítica)
        $stPersonal = $db->query('
            SELECT
                COUNT(*) AS total_empleados,
                SUM(CASE WHEN tipo_trabajador = "Colaborador" AND condicion_operativa = "OPERATIVO" THEN 1 ELSE 0 END) AS colaboradores_activos,
                SUM(CASE WHEN tipo_trabajador = "Practicante" AND condicion_operativa = "OPERATIVO" THEN 1 ELSE 0 END) AS practicantes_activos,
                SUM(CASE WHEN condicion_operativa = "INACTIVO" THEN 1 ELSE 0 END) AS personal_inactivo,
                SUM(CASE WHEN condicion_operativa = "DE_VACACIONES_O_PERMISO" THEN 1 ELSE 0 END) AS personal_de_permiso,
                SUM(CASE WHEN condicion_operativa = "DESVINCULADO" THEN 1 ELSE 0 END) AS desvinculados
            FROM vw_wp_empleados_estado
        ');
        $personal = $stPersonal->fetch();

        // 2. Métricas de KPI en el periodo
        $stKpi = $db->prepare('
            SELECT
                COUNT(*) AS kpis_totales,
                COALESCE(SUM(CASE WHEN estado = "Aprobado" THEN 1 ELSE 0 END), 0) AS kpis_aprobados,
                COALESCE(SUM(CASE WHEN estado = "Entregado" THEN 1 ELSE 0 END), 0) AS kpis_entregados,
                COALESCE(SUM(CASE WHEN estado = "Pendiente" THEN 1 ELSE 0 END), 0) AS kpis_pendientes,
                COALESCE(SUM(CASE WHEN estado = "Vencido" THEN 1 ELSE 0 END), 0) AS kpis_vencidos,
                COALESCE(SUM(CASE WHEN estado = "No exigible" THEN 1 ELSE 0 END), 0) AS kpis_no_exigibles,
                ROUND(AVG(CASE WHEN estado NOT IN ("No exigible", "Cancelado") THEN COALESCE(porcentaje_cumplimiento, 0) ELSE NULL END), 2) AS promedio_cumplimiento
            FROM wp_kpi_evaluaciones
            WHERE periodo_clave = ?
        ');
        $stKpi->execute([$periodo]);
        $kpiMetricas = $stKpi->fetch();
        $stOpenEvaluations = $db->prepare('SELECT e.id_evaluacion,e.id_trabajador,e.estado,e.fecha_limite,
            v.nombre_completo,v.cargo_nombre FROM wp_kpi_evaluaciones e
            LEFT JOIN vw_wp_empleados_estado v ON v.id_trabajador=e.id_trabajador
            WHERE e.periodo_clave=? AND e.estado IN ("Pendiente","Vencido")
            ORDER BY e.fecha_limite,e.id_evaluacion LIMIT 100');
        $stOpenEvaluations->execute([$periodo]);
        $openEvaluations = $stOpenEvaluations->fetchAll();
        // Raw reports are shown separately; they are not approved KPI evaluations or points.
        $formulariosRecibidos = (int) $db->query('SELECT COUNT(*) FROM wp_kpi_formularios_detalle')->fetchColumn();
        $receivedByDay = array_fill(0, 7, 0);
        $stReceivedWeek = $db->prepare('SELECT DATE(actualizado_en) AS dia, COUNT(*) AS cantidad
            FROM wp_kpi_formularios_detalle WHERE actualizado_en>=? AND actualizado_en<?
            GROUP BY DATE(actualizado_en)');
        $stReceivedWeek->execute([$start->format('Y-m-d H:i:s'), $weekEnd->format('Y-m-d H:i:s')]);
        foreach ($stReceivedWeek->fetchAll() as $entry) {
            $index=(int)$start->diff(new \DateTimeImmutable((string)$entry['dia']))->days;
            if ($index>=0 && $index<7) $receivedByDay[$index]=(int)$entry['cantidad'];
        }
        // Entregas exigibles are derived from the same approved cargo mapping and
        // Asistencias calendar used by each worker, not from evaluations created
        // only when an administrator reviews a report.
        $due = self::expectedSubmissions($db, $start, $weekEnd);

        // 3. Métricas de Actividades (Hoy y Semana)
        $stAct = $db->prepare('
            SELECT
                COALESCE(SUM(CASE WHEN fecha_actividad = ? THEN 1 ELSE 0 END), 0) AS actividades_hoy,
                COALESCE(SUM(CASE WHEN fecha_actividad >= ? THEN 1 ELSE 0 END), 0) AS actividades_esta_semana,
                COALESCE(SUM(CASE WHEN estado = "Registrada" THEN 1 ELSE 0 END), 0) AS actividades_pendientes_revision
            FROM wp_actividades
        ');
        $stAct->execute([$hoy, $inicioSemana]);
        $actividades = $stAct->fetch();

        // 4. Ranking Top 5: use the same month and score as RankingController.
        $periodoMes = date('Y-m');
        $stRank = $db->prepare('
            SELECT
                t.id_trabajador,
                CONCAT(t.nombres, " ", t.apellidos) AS nombre_completo,
                t.foto_perfil,
                c.nombre AS cargo_nombre,
                SUM(e.puntos_otorgados) AS puntos_mes,
                ROUND(SUM(e.porcentaje_cumplimiento*e.peso_snapshot)/SUM(e.peso_snapshot), 2) AS cumplimiento_promedio
            FROM trabajadores t
            JOIN cargos c ON t.id_cargo = c.id_cargo
            JOIN wp_kpi_evaluaciones e ON t.id_trabajador = e.id_trabajador
                AND e.estado = "Aprobado" AND e.fecha_calificacion IS NOT NULL
                AND e.porcentaje_cumplimiento IS NOT NULL AND e.puntos_otorgados IS NOT NULL
                AND e.peso_snapshot>0 AND e.fecha_limite >= ? AND e.fecha_limite < ?
            WHERE t.estado = "Activo" AND t.id_cargo<>1
              AND NOT EXISTS (SELECT 1 FROM usuarios u
                  WHERE u.id_trabajador=t.id_trabajador AND u.id_rol=1)
              AND EXISTS (
                SELECT 1 FROM wp_kpi_reporte_evaluaciones l
                JOIN wp_kpi_formularios_detalle f ON f.id_detalle=l.id_detalle
                WHERE l.id_evaluacion=e.id_evaluacion AND f.id_cargo<>1
                    AND l.payload_sha256=f.payload_sha256
            )
            AND NOT EXISTS (SELECT 1 FROM wp_kpi_reporte_evaluaciones l
                JOIN wp_kpi_formularios_detalle f ON f.id_detalle=l.id_detalle
                WHERE l.id_evaluacion=e.id_evaluacion AND l.payload_sha256<>f.payload_sha256)
            GROUP BY t.id_trabajador, t.nombres, t.apellidos, t.foto_perfil, c.nombre
            ORDER BY cumplimiento_promedio DESC, t.id_trabajador ASC
            LIMIT 5
        ');
        $stRank->execute([$periodoMes . '-01', date('Y-m-01', strtotime('first day of next month'))]);
        $topRanking = $stRank->fetchAll();

        // 5. Resumen compacto de reconocimientos del último período cerrado o con premios registrados
        $reconocimientosPeriodo = null;
        try {
            $latestPeriod = $db->query('SELECT periodo_clave, cerrado_en FROM wp_ranking_cierres ORDER BY periodo_clave DESC LIMIT 1')->fetch(\PDO::FETCH_ASSOC);
            $recPeriodKey = $latestPeriod ? (string)$latestPeriod['periodo_clave'] : null;
            if ($recPeriodKey === null) {
                $anyAward = $db->query('SELECT periodo_clave FROM wp_premios_ganadores WHERE estado_entrega<>"ANULADO" ORDER BY periodo_clave DESC LIMIT 1')->fetchColumn();
                $recPeriodKey = $anyAward ? (string)$anyAward : null;
            }
            if ($recPeriodKey !== null) {
                $stRec = $db->prepare(
                    'SELECT COUNT(DISTINCT id_trabajador) AS ganadores_unicos,
                            COUNT(*) AS total_premios,
                            COALESCE(SUM(CASE WHEN estado_entrega="PENDIENTE_ENTREGA" THEN 1 ELSE 0 END), 0) AS pendientes_entrega,
                            COALESCE(SUM(CASE WHEN estado_entrega="ENTREGADO" THEN 1 ELSE 0 END), 0) AS entregados
                     FROM wp_premios_ganadores
                     WHERE periodo_clave = ? AND estado_entrega <> "ANULADO"'
                );
                $stRec->execute([$recPeriodKey]);
                $recRow = $stRec->fetch(\PDO::FETCH_ASSOC) ?: [];
                $reconocimientosPeriodo = [
                    'periodo_clave' => $recPeriodKey,
                    'periodo_etiqueta' => \WebSitePlus\Services\RewardNotificationService::formatPeriodEs($recPeriodKey),
                    'periodo_cerrado' => $latestPeriod !== false && $latestPeriod !== null && $recPeriodKey === (string)$latestPeriod['periodo_clave'],
                    'ganadores_unicos' => (int)($recRow['ganadores_unicos'] ?? 0),
                    'total_premios' => (int)($recRow['total_premios'] ?? 0),
                    'pendientes_entrega' => (int)($recRow['pendientes_entrega'] ?? 0),
                    'entregados' => (int)($recRow['entregados'] ?? 0),
                ];
            }
        } catch (\Throwable $ignored) {
            // Keeps dashboard resilient if V034 is pending deployment on the server.
        }

        Response::success([
            'periodo_consultado' => $periodo,
            'personal'           => $personal,
            'kpi'                => $kpiMetricas,
            'evaluaciones_abiertas' => $openEvaluations,
            'entregas_kpi' => $due,
            'formularios_recibidos_total' => $formulariosRecibidos,
            'formularios_recibidos_semana' => array_sum($receivedByDay),
            'formularios_recibidos_por_dia' => $receivedByDay,
            'actividades'        => $actividades,
            'top_ranking'        => $topRanking,
            'reconocimientos_periodo' => $reconocimientosPeriodo,
        ]);
    }
}
