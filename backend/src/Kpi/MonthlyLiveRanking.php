<?php
declare(strict_types=1);
namespace WebSitePlus\Kpi;

use PDO;
use WebSitePlus\Auth\KpiLaborCalendar;

/** Shared provisional ranking for the Ranking screen and Dashboard. */
final class MonthlyLiveRanking
{
    public static function rows(PDO $db, string $month, string $today): array
    {
        $start = $month . '-01 00:00:00';
        $end = (new \DateTimeImmutable($month . '-01'))->modify('+1 month')->format('Y-m-d 00:00:00');
        $st = $db->prepare('SELECT e.id_trabajador,e.fecha_limite,e.periodo_tipo,
                e.porcentaje_cumplimiento,e.peso_snapshot,e.puntos_otorgados,
                CONCAT(t.nombres," ",t.apellidos) AS nombre_completo,t.foto_perfil,
                t.tipo,t.id_agencia,t.id_supervisor,a.nombre AS agencia_nombre,
                t.id_cargo,c.nombre AS cargo_nombre
            FROM wp_kpi_evaluaciones e
            JOIN trabajadores t ON t.id_trabajador=e.id_trabajador
            LEFT JOIN cargos c ON c.id_cargo=t.id_cargo
            LEFT JOIN agencias a ON a.id_agencia=t.id_agencia
            WHERE e.estado="Aprobado" AND t.estado="Activo" AND e.fecha_calificacion IS NOT NULL
              AND e.porcentaje_cumplimiento IS NOT NULL AND e.puntos_otorgados IS NOT NULL
              AND e.peso_snapshot>0 AND e.fecha_limite>=? AND e.fecha_limite<?
              AND t.id_cargo<>1
              AND NOT EXISTS (SELECT 1 FROM usuarios u WHERE u.id_trabajador=t.id_trabajador AND u.id_rol=1)
              AND EXISTS (SELECT 1 FROM wp_kpi_reporte_evaluaciones l
                  JOIN wp_kpi_formularios_detalle f ON f.id_detalle=l.id_detalle
                  WHERE l.id_evaluacion=e.id_evaluacion AND f.id_cargo<>1
                    AND l.payload_sha256=f.payload_sha256)
              AND NOT EXISTS (SELECT 1 FROM wp_kpi_reporte_evaluaciones l
                  JOIN wp_kpi_formularios_detalle f ON f.id_detalle=l.id_detalle
                  WHERE l.id_evaluacion=e.id_evaluacion AND l.payload_sha256<>f.payload_sha256)
            ORDER BY e.id_trabajador,e.fecha_limite');
        $st->execute([$start, $end]);
        return self::fromEvaluations($st->fetchAll(PDO::FETCH_ASSOC), $month, $today,
            static fn(int $id, string $from, string $to): array => KpiLaborCalendar::periodCoverage($id, $from, $to));
    }

    /** Kept pure so provisional ranking can be checked without production data. */
    public static function fromEvaluations(array $evaluations, string $month, string $today, callable $coverageFor): array
    {
        $persons = [];
        foreach ($evaluations as $row) {
            $id = (int)$row['id_trabajador'];
            if (!isset($persons[$id])) $persons[$id] = ['profile' => $row, 'evaluations' => []];
            $persons[$id]['evaluations'][] = $row;
        }

        $rank = [];
        foreach ($persons as $id => $person) {
            $periods = array_unique(array_column($person['evaluations'], 'periodo_tipo'));
            $period = count($periods) === 1 ? (string)reset($periods) : 'MIXTO';
            $window = MonthlyRankingScore::liveWindow($month, $period, $today);
            if ($window === null) continue;
            try {
                $coverage = $coverageFor($id, $window[0], $window[1]);
            } catch (\Throwable $ignored) {
                continue;
            }
            if (!$coverage['tipo_historico_confirmado'] || $coverage['incidencias'] > 0) continue;
            $elapsed = array_values(array_filter($person['evaluations'], static fn(array $e): bool =>
                substr((string)$e['fecha_limite'], 0, 10) <= $window[1]));
            $score = MonthlyRankingScore::calculate($elapsed, $coverage);
            if ($score['porcentaje'] === null) continue;
            $profile = $person['profile'];
            foreach (['fecha_limite','periodo_tipo','peso_snapshot','puntos_otorgados'] as $field) unset($profile[$field]);
            $profile['porcentaje_cumplimiento'] = $score['porcentaje'];
            $profile['puntos_kpi_periodo'] = array_sum(array_map(static fn(array $e): int => (int)$e['puntos_otorgados'], $elapsed));
            $profile['kpis_asignados'] = $score['dias_exigibles'];
            $profile['kpis_aprobados'] = $score['dias_aprobados'];
            $profile['evaluaciones_aprobadas'] = count($elapsed);
            $rank[] = $profile;
        }
        usort($rank, static fn(array $a, array $b): int =>
            (float)$b['porcentaje_cumplimiento'] <=> (float)$a['porcentaje_cumplimiento']
            ?: (int)$a['id_trabajador'] <=> (int)$b['id_trabajador']);
        $previous = null;
        $position = 0;
        foreach ($rank as $index => &$row) {
            $key = number_format((float)$row['porcentaje_cumplimiento'], 2, '.', '');
            if ($key !== $previous) $position = $index + 1;
            $row['puesto'] = $position;
            $row['medalla'] = match ($position) {1 => 'ORO', 2 => 'PLATA', 3 => 'BRONCE', default => 'NINGUNA'};
            $previous = $key;
        }
        unset($row);
        return $rank;
    }
}
