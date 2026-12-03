<?php
declare(strict_types=1);
namespace WebSitePlus\Kpi;

/**
 * Recomputes official KPI percentages from raw form counts and the report's goal revision.
 *
 * Contract rules:
 * - Visual/official compliance is capped at 100% per component and per day/period; raw counts > goal are preserved.
 * - Hybrid simultaneous goals (DISENADOR, DISENADOR_SENIOR, DISENADOR_JUNIOR mixta) evaluate each active component
 *   separately with a 100% cap so excess in one component never hides a missing component.
 * - Weekly evaluations average across all eligible days in the week (unregistered eligible days count as 0%;
 *   1 day of a 6-day week never produces 100%).
 * - Approved vacations/leaves/holidays/unscheduled days are excluded via Asistencias coverage.
 *
 * @author Jadiel - Equipo de desarrollo SIGD
 */
final class KpiOfficialScore
{
    // Inicio oficial confirmado para la instalación general de hoy.
    // Los formularios de pruebas anteriores no generan obligaciones ni puntos.
    public const LAUNCH_DATE = '2026-12-02';
    private const SALES_UNITS = ['LLAMADAS','VISITAS','COTIZACIONES','SEGUIMIENTOS','PROSPECTOS','CLIENTES'];
    private const PROGRAM_KINDS = [
        1 => 'Desarrollo', 2 => 'Corrección', 3 => 'Mejora',
        4 => 'Maquetación', 5 => 'Integración / API', 6 => 'Mantenimiento Web',
    ];

    /** Default per-day component goals [designs, videos, photos] for DISENADOR (total=25). */
    private const DESIGNER_DAY_GOALS = [
        0 => [2, 2, 0], // Lunes: 2V + 2D
        1 => [6, 0, 0], // Martes: 6D
        2 => [2, 2, 0], // Miércoles: 2V + 2D
        3 => [6, 0, 0], // Jueves: 6D
        4 => [2, 2, 0], // Viernes: 2V + 2D
        5 => [0, 0, 1], // Sábado: 1F
    ];

    /** Default per-day component goals [designs, videos, photos] for DISENADOR_SENIOR (total=24). */
    private const SENIOR_DAY_GOALS = [
        0 => [2, 4, 0], // Lunes: 4V + 2D
        1 => [1, 2, 0], // Martes: 2V + 1D
        2 => [1, 2, 0], // Miércoles: 2V + 1D
        3 => [2, 0, 1], // Jueves: 2D + 1F
        4 => [2, 4, 0], // Viernes: 4V + 2D
        5 => [2, 0, 1], // Sábado: 2D + 1F
    ];

    public static function period(string $type): ?string
    {
        return match ($type) {
            'PROGRAMACION', 'DISENADOR_JUNIOR' => 'DIARIO',
            'VENTAS', 'DISENADOR', 'DISENADOR_SENIOR', 'ADMINISTRACION', 'ASISTENCIA_ADMIN',
            'CONTABILIDAD', 'COMMUNITY', 'COMMUNITY_MANAGER', 'FOTOGRAFIA', 'TRAFFICKER', 'VIDEO', 'GERENCIA' => 'SEMANAL',
            default => null,
        };
    }

    public static function percentage(string $type, array $payload, string $day, array $coverage, array $goals = []): ?float
    {
        $coverage = self::launchCoverage($coverage, $day);
        $period = self::period($type);
        if ($period === null || empty($coverage['dias'])) return null;
        if (!$goals) $goals = KpiOfficialGoals::defaults($type);
        $scheduled = (int)($coverage['turnos_programados'] ?? 0);
        $eligible = (int)($coverage['turnos_exigibles'] ?? 0);
        if ($scheduled <= 0 || $eligible <= 0) return null;

        if ($type === 'PROGRAMACION') return self::programmer($payload, $day, $coverage, $goals);
        if ($type === 'COMMUNITY_MANAGER') return CommunityManagerScore::percentage($payload, $coverage, $goals);
        if ($type === 'DISENADOR_JUNIOR') return self::junior($payload, $coverage, $goals);
        if ($type === 'VENTAS') return self::sales($payload, $day, $eligible, $scheduled, $goals);
        if ($type === 'GERENCIA') return self::generalManager($payload, $coverage, $goals);
        if ($type === 'DISENADOR' || $type === 'DISENADOR_SENIOR') {
            return self::hybridCreative($type, $payload, $coverage, $goals);
        }

        // Daily-goal weekly roles: ADMINISTRACION, ASISTENCIA_ADMIN, CONTABILIDAD, COMMUNITY, FOTOGRAFIA, TRAFFICKER, VIDEO
        return self::dailyGoalWeeklyRole($type, $payload, $day, $coverage, $goals);
    }

    /**
     * Authoritative weekly summary used by Monthly Reports ("Por Mes"):
     * returns ['has_data' => bool, 'realizado' => int, 'meta_semanal' => int, 'porcentaje' => float].
     */
    public static function weeklySummary(
        string $type,
        array $payload,
        string $referenceDay,
        array $coverage,
        array $goals = []
    ): array {
        $defaults = KpiOfficialGoals::defaults($type);
        if (!$goals) $goals = $defaults;
        if ($type === 'COMMUNITY_MANAGER') {
            $summary = CommunityManagerScore::weeklySummary($payload, self::launchCoverage($coverage, $referenceDay), $goals);
            return $summary;
        }
        $defaultWeeklyGoal = self::sumWeeklyGoal($type, $goals);
        $units = KpiFormCompletion::units($type, $payload);
        if (!$units) {
            return ['has_data' => false, 'realizado' => 0, 'meta_semanal' => $defaultWeeklyGoal, 'porcentaje' => 0.0];
        }
        $pct = self::percentage($type, $payload, $referenceDay, $coverage, $goals);
        $realized = self::weeklyRawCount($type, $payload, $referenceDay);
        $effectiveGoal = self::effectiveWeeklyGoal($type, $coverage, $goals);
        return [
            'has_data' => true,
            'realizado' => $realized,
            'meta_semanal' => max(1, $effectiveGoal),
            'porcentaje' => $pct === null ? 0.0 : round(min(100.0, max(0.0, $pct)), 2),
        ];
    }

    private static function sales(array $payload, string $day, int $eligible, int $scheduled, array $goals): ?float
    {
        $total = 0.0;
        foreach (self::SALES_UNITS as $index => $unit) {
            $goal = $goals[$index] ?? 0;
            if ($goal <= 0) return null;
            $actual = KpiFormMeasurement::value('VENTAS', $payload, $unit, $day, 'SEMANAL');
            if ($actual === null) return null;
            $effective = $goal * $eligible / $scheduled;
            $total += min(100.0, $actual / max(0.01, $effective) * 100.0);
        }
        return round(min(100.0, $total / count(self::SALES_UNITS)), 2);
    }

    private static function generalManager(array $payload, array $coverage, array $goals): ?float
    {
        $eligibleDays = self::eligibleDaysByDate($coverage);
        if (!$eligibleDays) return null;

        $rowsByDate = self::indexRowsByDate($payload['days'] ?? []);
        $isLegacySingleGoal = (count($goals) === 1);
        $hasPriorityField = false;
        $hasLegacyTracking = false;
        foreach ($rowsByDate as $row) {
            if (!empty($row['isRegistered'])) {
                if (array_key_exists('priorityCount', $row)) {
                    $hasPriorityField = true;
                } elseif (trim((string)($row['trackingPerformed'] ?? '')) !== '') {
                    $hasLegacyTracking = true;
                }
            }
        }

        // Legacy compatibility: old records without priorityCount using non-empty trackingPerformed strings
        if (!$hasPriorityField && $hasLegacyTracking) {
            $done = 0;
            foreach ($rowsByDate as $date => $row) {
                if (!empty($row['isRegistered']) && isset($eligibleDays[$date])
                    && trim((string)($row['trackingPerformed'] ?? '')) !== '') {
                    $done++;
                }
            }
            $legacyGoal = $isLegacySingleGoal ? ($goals[0] ?? 6) : 6;
            $target = count($eligibleDays) * ($legacyGoal / 6.0);
            return $target > 0 ? round(min(100.0, $done / $target * 100.0), 2) : null;
        }

        $dailyGoals = count($goals) === 6 ? $goals : KpiOfficialGoals::defaults('GERENCIA');
        $pctSum = 0.0;
        $hasAnyRegistered = false;
        foreach ($eligibleDays as $date => $calDay) {
            $dowIdx = (int)date('N', strtotime($date)) - 1;
            if ($dowIdx < 0 || $dowIdx > 5) continue;
            $dayGoal = max(1, (int)($dailyGoals[$dowIdx] ?? 1));
            $row = $rowsByDate[$date] ?? null;
            if ($row !== null && !empty($row['isRegistered'])) {
                $hasAnyRegistered = true;
                $qty = max(0, (int)($row['priorityCount'] ?? 0));
                $pctSum += min(100.0, ($qty / $dayGoal) * 100.0);
            }
            // Unregistered eligible day contributes 0% to the week's average.
        }
        return $hasAnyRegistered ? round(min(100.0, $pctSum / count($eligibleDays)), 2) : null;
    }

    /** Hybrid simultaneous-goals scorer (100% cap per component) for DISENADOR & DISENADOR_SENIOR. */
    private static function hybridCreative(string $type, array $payload, array $coverage, array $goals): ?float
    {
        $eligibleDays = self::eligibleDaysByDate($coverage);
        if (!$eligibleDays) return null;

        $rowsByDate = self::indexRowsByDate($payload['days'] ?? []);
        $defaultMap = $type === 'DISENADOR_SENIOR' ? self::SENIOR_DAY_GOALS : self::DESIGNER_DAY_GOALS;
        $defaultWeeklySum = $type === 'DISENADOR_SENIOR' ? 24 : 25;
        $revisionWeeklyGoal = (isset($goals[0]) && $goals[0] > 0) ? (int)$goals[0] : $defaultWeeklySum;
        $scaleFactor = $revisionWeeklyGoal / (float)$defaultWeeklySum;

        $pctSum = 0.0;
        $hasAnyRegistered = false;
        foreach ($eligibleDays as $date => $calDay) {
            $dowIdx = (int)date('N', strtotime($date)) - 1;
            if ($dowIdx < 0 || $dowIdx > 5) continue;
            $row = $rowsByDate[$date] ?? null;
            $registered = $row !== null && ($type === 'DISENADOR'
                ? !empty($row['biometricVerified'])
                : !empty($row['isRegistered']));
            if (!$registered) {
                continue; // Omitted eligible day contributes 0%
            }
            $hasAnyRegistered = true;

            if ($type === 'DISENADOR') {
                $dActual = max(0, (int)($row['designsCompleted'] ?? 0));
                $vActual = max(0, (int)($row['videosCompleted'] ?? 0));
                $pActual = max(0, (int)($row['photosCompleted'] ?? 0));
            } else {
                $dActual = max(0, (int)($row['designsCount'] ?? 0));
                $vActual = max(0, (int)($row['videosCount'] ?? 0));
                $pActual = max(0, (int)($row['photoSessionsCount'] ?? 0));
            }

            // Use authoritative default component structure (scaled only if admin edited total weekly goal)
            $base = $defaultMap[$dowIdx] ?? [0, 0, 0];
            $dGoal = $base[0] > 0 ? max(1, (int)round($base[0] * $scaleFactor)) : 0;
            $vGoal = $base[1] > 0 ? max(1, (int)round($base[1] * $scaleFactor)) : 0;
            $pGoal = $base[2] > 0 ? max(1, (int)round($base[2] * $scaleFactor)) : 0;

            $activeComponents = 0;
            $compPctSum = 0.0;
            if ($dGoal > 0) { $activeComponents++; $compPctSum += min(100.0, ($dActual / $dGoal) * 100.0); }
            if ($vGoal > 0) { $activeComponents++; $compPctSum += min(100.0, ($vActual / $vGoal) * 100.0); }
            if ($pGoal > 0) { $activeComponents++; $compPctSum += min(100.0, ($pActual / $pGoal) * 100.0); }

            $dayPct = $activeComponents > 0
                ? min(100.0, $compPctSum / $activeComponents)
                : (($dActual + $vActual + $pActual) > 0 ? 100.0 : 0.0);
            $pctSum += $dayPct;
        }

        return $hasAnyRegistered ? round(min(100.0, $pctSum / count($eligibleDays)), 2) : null;
    }

    /** Daily-goal roles: each eligible day capped at 100% and averaged across all eligible days in the week. */
    private static function dailyGoalWeeklyRole(string $type, array $payload, string $day, array $coverage, array $goals): ?float
    {
        $eligibleDays = self::eligibleDaysByDate($coverage);
        if (!$eligibleDays) return null;

        // Backward compatibility if VIDEO had legacy 1-element [10] revision
        if (count($goals) === 1 && $type === 'VIDEO') {
            $defaultSix = KpiOfficialGoals::defaults('VIDEO'); // [1,2,2,2,2,1] = 10
            $scale = max(0.1, ((float)$goals[0]) / 10.0);
            $goals = array_map(static fn(int $g): int => max(1, (int)round($g * $scale)), $defaultSix);
        }
        if (count($goals) !== 6) return null;

        $rowsByDate = self::indexRowsByDate($payload['days'] ?? []);
        $pctSum = 0.0;
        $hasAnyRegistered = false;
        foreach ($eligibleDays as $date => $calDay) {
            $dowIdx = (int)date('N', strtotime($date)) - 1;
            if ($dowIdx < 0 || $dowIdx > 5) continue;
            $row = $rowsByDate[$date] ?? null;
            if ($row === null || empty($row['registered'])) {
                continue; // Unregistered eligible day = 0%
            }
            $hasAnyRegistered = true;
            $dayTotal = self::rowActivitiesSum($type, $row);
            $planned = max(1, (int)($calDay['turnos_programados'] ?? 1));
            $elig = max(1, (int)($calDay['turnos_exigibles'] ?? 1));
            $effectiveDayGoal = max(0.01, $goals[$dowIdx] * ($elig / (float)$planned));
            $pctSum += min(100.0, ($dayTotal / $effectiveDayGoal) * 100.0);
        }

        return $hasAnyRegistered ? round(min(100.0, $pctSum / count($eligibleDays)), 2) : null;
    }

    private static function programmer(array $payload, string $day, array $coverage, array $goals): ?float
    {
        $breakdown = self::programmerBreakdown($payload, $day, $coverage, $goals);
        if ($breakdown === null) return null;
        return $breakdown['porcentaje'];
    }

    /** Makes a zero from a wrong task category distinguishable from an empty report. */
    public static function programmerBreakdown(array $payload, string $day, array $coverage, array $goals): ?array
    {
        $coverage = self::launchCoverage($coverage, $day);
        $index = (int)date('N', strtotime($day));
        $type = self::PROGRAM_KINDS[$index] ?? null;
        $goal = $goals[$index - 1] ?? 0;
        $scheduled = (int)($coverage['turnos_programados'] ?? 0);
        $eligible = (int)($coverage['turnos_exigibles'] ?? 0);
        if ($type === null || $goal <= 0 || $scheduled <= 0 || $eligible <= 0
            || !isset($payload['actividades']) || !is_array($payload['actividades'])) return null;
        $done = 0; $other = 0; $undocumented = 0; $counts = array_fill(0, 6, 0);
        foreach ($payload['actividades'] as $item) {
            if (!is_array($item) || mb_strtolower(trim((string)($item['estado'] ?? ''))) !== 'entregado') continue;
            $kind = mb_strtolower(trim((string)($item['tipo'] ?? '')));
            $category=match(true) {
                $kind==='desarrollo' => 0,
                in_array($kind,['corrección','correccion'],true) => 1,
                $kind==='mejora' => 2,
                str_starts_with($kind,'maquetaci') => 3,
                str_starts_with($kind,'integraci') || str_starts_with($kind,'api /') => 4,
                str_starts_with($kind,'mantenim') => 5,
                default => -1,
            };
            if ($category < 0) $other++;
            elseif (!self::programmerDocumented($item)) $undocumented++;
            else { $done++; $counts[$category]++; }
        }
        $details=[];
        foreach ($counts as $category => $count) {
            if ($count===0) continue;
            $details[]=['categoria'=>self::PROGRAM_KINDS[$category+1],
                'entregadas'=>$count];
        }
        $effectiveGoal=$goal*$eligible/$scheduled;
        $percentage=round(min(100.0,$done*100.0/max(0.01,$effectiveGoal)),2);
        return ['tipo_esperado' => 'actividades del día', 'entregadas_tipo' => $done, 'entregadas_otras' => $other,
            'entregadas_sin_sustento'=>$undocumented,
            'meta_tareas' => $effectiveGoal,'detalle_categorias'=>$details,'porcentaje'=>$percentage];
    }

    private static function programmerDocumented(array $item): bool
    {
        $project=trim((string)($item['proyecto'] ?? ''));
        $description=trim((string)($item['descripcion'] ?? ''));
        $start=trim((string)($item['horaInicio'] ?? ''));
        $end=trim((string)($item['horaFin'] ?? ''));
        if (mb_strlen($project)<3 || mb_strlen($description)<12) return false;
        $startMinutes=self::programmerTimeMinutes($start);
        $endMinutes=self::programmerTimeMinutes($end);
        return $startMinutes>=0 && $endMinutes>$startMinutes;
    }

    private static function programmerTimeMinutes(string $time): int
    {
        $time=mb_strtolower(trim($time));
        if (preg_match('/^(0?[1-9]|1[0-2]):([0-5]\\d)\\s*(am|pm)$/D',$time,$match)) {
            return (((int)$match[1]%12)+($match[3]==='pm'?12:0))*60+(int)$match[2];
        }
        if (preg_match('/^([01]\\d|2[0-3]):([0-5]\\d)$/D',$time,$match)) {
            return (int)$match[1]*60+(int)$match[2];
        }
        return -1;
    }

    private static function launchCoverage(array $coverage, string $reportDate): array
    {
        if ($reportDate < self::LAUNCH_DATE || empty($coverage['dias'])) return $coverage;
        $eligible = 0;
        foreach ($coverage['dias'] as &$day) {
            if ((string)($day['fecha'] ?? '') < self::LAUNCH_DATE) {
                $day['turnos_exigibles'] = 0;
                $day['manana'] = false;
                $day['tarde'] = false;
                $day['estado'] = 'NO_EXIGIBLE';
            }
            $eligible += (int)($day['turnos_exigibles'] ?? 0);
        }
        unset($day);
        $coverage['turnos_exigibles'] = $eligible;
        return $coverage;
    }

    private static function junior(array $payload, array $coverage, array $goals): ?float
    {
        $goalKind = (string)($payload['goal'] ?? '');
        $ratio = ((int)$coverage['turnos_exigibles']) / max(1, (int)$coverage['turnos_programados']);
        $counts = ['POST' => 0, 'VIDEO' => 0];
        if (!isset($payload['activities']) || !is_array($payload['activities'])) return null;
        foreach ($payload['activities'] as $item) {
            if (!is_array($item) || ($item['status'] ?? null) !== 'ENTREGADO') continue;
            $kind = (string)($item['type'] ?? '');
            if (isset($counts[$kind])) $counts[$kind]++;
        }
        if ($goalKind === 'PRODUCCION_MIXTA') {
            $pGoal = max(0.01, ($goals[2] ?? 2) * $ratio);
            $vGoal = max(0.01, ($goals[3] ?? 1) * $ratio);
            $pPct = min(100.0, ($counts['POST'] / $pGoal) * 100.0);
            $vPct = min(100.0, ($counts['VIDEO'] / $vGoal) * 100.0);
            return round(($pPct + $vPct) / 2.0, 2);
        }
        if ($goalKind === 'DISENO_GRAFICO') {
            $pGoal = max(0.01, ($goals[0] ?? 4) * $ratio);
            return round(min(100.0, ($counts['POST'] / $pGoal) * 100.0), 2);
        }
        if ($goalKind === 'PRODUCCION_AUDIOVISUAL') {
            $vGoal = max(0.01, ($goals[1] ?? 2) * $ratio);
            return round(min(100.0, ($counts['VIDEO'] / $vGoal) * 100.0), 2);
        }
        return null;
    }

    private static function eligibleDaysByDate(array $coverage): array
    {
        $out = [];
        foreach (($coverage['dias'] ?? []) as $day) {
            if (!is_array($day) || empty($day['fecha'])) continue;
            $dow = (int)date('N', strtotime((string)$day['fecha']));
            if ($dow < 1 || $dow > 6) continue;
            if ((int)($day['turnos_exigibles'] ?? 0) > 0) {
                $out[(string)$day['fecha']] = $day;
            }
        }
        return $out;
    }

    private static function indexRowsByDate(array $rows): array
    {
        $map = [];
        foreach ($rows as $row) {
            if (!is_array($row)) continue;
            $date = self::normalizeDate((string)($row['date'] ?? $row['fecha'] ?? $row['fullDateFormatted'] ?? ''));
            if ($date !== null) $map[$date] = $row;
        }
        return $map;
    }

    private static function normalizeDate(string $raw): ?string
    {
        $raw = trim($raw);
        if (preg_match('/^\d{4}-\d{2}-\d{2}$/D', $raw)) return $raw;
        if (preg_match('/^(\d{2})\s*\/\s*(\d{2})\s*\/\s*(\d{4})$/D', $raw, $m)) {
            return $m[3] . '-' . $m[2] . '-' . $m[1];
        }
        return null;
    }

    private static function rowActivitiesSum(string $type, array $row): float
    {
        if ($type === 'FOTOGRAFIA') {
            return max(0, (int)($row['sesionesCount'] ?? 0))
                + (!empty($row['fotosCapturadasCount']) ? 1 : 0)
                + (!empty($row['fotosEditadasCount']) ? 1 : 0);
        }
        $fields = match ($type) {
            'ADMINISTRACION'   => ['gestionesCount', 'seguimientosCount', 'reunionesCount'],
            'ASISTENCIA_ADMIN' => ['gestionesCount', 'documentosCount', 'coordinacionesCount'],
            'CONTABILIDAD'     => ['registrosCount', 'conciliacionesCount', 'comprobantesCount'],
            'COMMUNITY'        => ['publicacionesCount', 'interaccionesCount', 'otrasActividadesCount'],
            'TRAFFICKER'       => ['campanasCount', 'ajustesCount', 'reportesCount'],
            'VIDEO'            => ['videosGrabadosCount', 'videosEditadosCount', 'ajustesCorreccionesCount'],
            'GERENCIA'         => ['priorityCount'],
            'DISENADOR'        => ['designsCompleted', 'videosCompleted', 'photosCompleted'],
            'DISENADOR_SENIOR' => ['designsCount', 'videosCount', 'photoSessionsCount'],
            default            => [],
        };
        $sum = 0.0;
        foreach ($fields as $f) {
            $v = $row[$f] ?? 0;
            if (is_int($v) || is_float($v)) $sum += max(0.0, (float)$v);
        }
        return $sum;
    }

    private static function weeklyRawCount(string $type, array $payload, string $referenceDay): int
    {
        if ($type === 'VENTAS') {
            $val = KpiFormMeasurement::value('VENTAS', $payload, 'ACTIVIDADES', $referenceDay, 'SEMANAL');
            return $val === null ? 0 : (int)round($val);
        }
        if ($type === 'GERENCIA') {
            $sum = 0;
            foreach (($payload['days'] ?? []) as $row) {
                if (is_array($row) && !empty($row['isRegistered'])) {
                    $sum += max(0, (int)($row['priorityCount'] ?? 0));
                }
            }
            return $sum;
        }
        $sum = 0;
        foreach (($payload['days'] ?? []) as $row) {
            if (!is_array($row)) continue;
            $ok = match ($type) {
                'DISENADOR' => !empty($row['biometricVerified']),
                'DISENADOR_SENIOR' => !empty($row['isRegistered']),
                default => !empty($row['registered']),
            };
            if ($ok) $sum += (int)round(self::rowActivitiesSum($type, $row));
        }
        return $sum;
    }

    private static function sumWeeklyGoal(string $type, array $goals): int
    {
        if (!$goals) return 1;
        return max(1, (int)array_sum($goals));
    }

    private static function effectiveWeeklyGoal(string $type, array $coverage, array $goals): int
    {
        $scheduled = max(1, (int)($coverage['turnos_programados'] ?? 0));
        $eligible = (int)($coverage['turnos_exigibles'] ?? 0);
        if ($eligible <= 0) return self::sumWeeklyGoal($type, $goals);
        if (count($goals) === 6 && !in_array($type, ['VENTAS'], true)) {
            $sum = 0.0;
            foreach (self::eligibleDaysByDate($coverage) as $date => $calDay) {
                $dowIdx = (int)date('N', strtotime($date)) - 1;
                if ($dowIdx < 0 || $dowIdx > 5) continue;
                $p = max(1, (int)($calDay['turnos_programados'] ?? 1));
                $e = (int)($calDay['turnos_exigibles'] ?? 0);
                $sum += $goals[$dowIdx] * ($e / (float)$p);
            }
            return max(1, (int)round($sum));
        }
        return max(1, (int)round(self::sumWeeklyGoal($type, $goals) * ($eligible / (float)$scheduled)));
    }
}
