<?php
declare(strict_types=1);
namespace WebSitePlus\Controllers;

use DateTimeImmutable;
use PDO;
use WebSitePlus\Auth\Authorization;
use WebSitePlus\Auth\KpiLaborCalendar;
use WebSitePlus\Core\Database;
use WebSitePlus\Core\Request;
use WebSitePlus\Core\Response;
use WebSitePlus\Kpi\KpiFormCompletion;
use WebSitePlus\Kpi\KpiOfficialGoals;
use WebSitePlus\Kpi\KpiOfficialScore;

/**
 * Authoritative Monthly KPI Report endpoint ("Por Mes").
 * Aggregates server-confirmed reports from wp_kpi_formularios_detalle, official evaluations
 * from wp_kpi_evaluaciones, credited points from wp_puntos_ledger, and real Asistencias coverage.
 */
/** Reportes KPI mensuales (Por Mes).
 *
 * @author Jadiel - Equipo de desarrollo SIGD
 */
final class KpiMonthlyController
{
    private const MONTH_NAMES_ES = [
        1 => 'Enero', 2 => 'Febrero', 3 => 'Marzo', 4 => 'Abril',
        5 => 'Mayo', 6 => 'Junio', 7 => 'Julio', 8 => 'Agosto',
        9 => 'Septiembre', 10 => 'Octubre', 11 => 'Noviembre', 12 => 'Diciembre',
    ];
    private const MONTH_SHORT_ES = [
        1 => 'ENE', 2 => 'FEB', 3 => 'MAR', 4 => 'ABR',
        5 => 'MAY', 6 => 'JUN', 7 => 'JUL', 8 => 'AGO',
        9 => 'SEP', 10 => 'OCT', 11 => 'NOV', 12 => 'DIC',
    ];

    /** GET /api/v1/kpi/mensual?periodo_clave=YYYY-MM&id_trabajador=123 */
    public function show(Request $request, array $session): void
    {
        $callerWorker = (int)($session['id_trabajador'] ?? 0);
        if ($callerWorker <= 0) {
            Response::error('Trabajador no vinculado', 403, 'FORBIDDEN');
        }

        $period = trim((string)($request->getQuery('periodo_clave', '') ?? ''));
        if ($period === '') {
            $period = date('Y-m');
        }
        if (preg_match('/^20\d{2}-(0[1-9]|1[0-2])$/D', $period) !== 1) {
            Response::error('Periodo mensual invalido (use YYYY-MM)', 422, 'VALIDATION_FAILED');
        }

        $perms = Authorization::permissions($session);
        $canBrowseTeam = isset($perms['kpi.revisar']) || isset($perms['kpi.administrar']);
        $requestedWorker = filter_var($request->getQuery('id_trabajador', $callerWorker), FILTER_VALIDATE_INT);
        $targetWorker = ($canBrowseTeam && $requestedWorker !== false && $requestedWorker > 0)
            ? (int)$requestedWorker
            : $callerWorker;

        if ($targetWorker !== $callerWorker) {
            Authorization::require($session, 'kpi.revisar', $targetWorker);
        } else {
            Authorization::require($session, 'kpi.ver', $callerWorker);
        }

        $attDb = Database::getAttendanceConnection();
        $wpDb = Database::getConnection();

        $workersList = $this->loadAuthorizedWorkers($attDb, $session, $canBrowseTeam, $callerWorker);
        $workerInfo = null;
        foreach ($workersList as $w) {
            if ((int)$w['id_trabajador'] === $targetWorker) {
                $workerInfo = $w;
                break;
            }
        }
        if ($workerInfo === null) {
            $workerInfo = $this->loadSingleWorker($attDb, $targetWorker);
            if ($workerInfo === null) {
                Response::error('Trabajador no disponible', 404, 'NOT_FOUND');
            }
        }

        $cargoId = (int)$workerInfo['id_cargo'];
        $formType = $this->resolveFormType($wpDb, $cargoId, (string)$workerInfo['cargo_nombre']);
        $weeks = self::buildCalendarWeeks($period);

        $year = (int)substr($period, 0, 4);
        $monthNum = (int)substr($period, 5, 2);
        $firstDay = sprintf('%04d-%02d-01', $year, $monthNum);
        $lastDay = date('Y-m-t', strtotime($firstDay));

        // Fetch all server-confirmed forms for this worker in a bounded window around the month
        $windowStart = (new DateTimeImmutable($weeks[0]['desde']))->modify('-7 days')->format('Y-m-d');
        $windowEnd = (new DateTimeImmutable($weeks[count($weeks) - 1]['hasta']))->modify('+7 days')->format('Y-m-d');
        $formsSt = $wpDb->prepare(
            'SELECT id_detalle, id_cargo, tipo_formulario, registro_uid, revision, meta_revision, payload_json, actualizado_en
             FROM wp_kpi_formularios_detalle
             WHERE id_trabajador=? AND actualizado_en >= ? AND actualizado_en <= ?
             ORDER BY id_detalle DESC LIMIT 400'
        );
        $formsSt->execute([$targetWorker, $windowStart . ' 00:00:00', $windowEnd . ' 23:59:59']);
        $allForms = $formsSt->fetchAll(PDO::FETCH_ASSOC);

        // Compute weekly aggregates strictly from confirmed server forms + real Asistencias coverage
        $weekRows = [];
        $sumRealized = 0;
        $sumMonthlyGoal = 0;
        $sumPct = 0.0;
        $evaluatedWeeks = 0;
        $eligibleWeeks = 0;
        $weeksMet = 0;
        $confirmedFormIds = [];

        foreach ($weeks as $week) {
            $wFrom = $week['desde'];
            $wTo = $week['hasta'];
            $coverage = null;
            try {
                $coverage = KpiLaborCalendar::periodCoverage($targetWorker, $wFrom, $wTo);
            } catch (\Throwable $ignored) {
                $coverage = ['turnos_programados' => 0, 'turnos_exigibles' => 0, 'dias' => []];
            }
            $weekEligibleShifts = (int)($coverage['turnos_exigibles'] ?? 0);
            $isWeekEligible = $weekEligibleShifts > 0;
            if ($isWeekEligible) {
                $eligibleWeeks++;
            }

            $agg = $this->aggregateWeek(
                $wpDb,
                $formType,
                $allForms,
                $wFrom,
                $wTo,
                $coverage,
                $confirmedFormIds
            );

            $sumMonthlyGoal += $agg['meta_semanal'];
            if ($agg['has_data']) {
                $sumRealized += $agg['realizado'];
                $sumPct += $agg['porcentaje'];
                $evaluatedWeeks++;
                if ($agg['porcentaje'] >= 80.0) {
                    $weeksMet++;
                }
            }

            $weekRows[] = [
                'semana_indice' => $week['indice'],
                'lunes' => $wFrom,
                'sabado' => $wTo,
                'rango_corto' => $week['rango_corto'],
                'es_semana_actual' => $week['es_semana_actual'],
                'exigible' => $isWeekEligible,
                'turnos_exigibles' => $weekEligibleShifts,
                'tiene_datos' => $agg['has_data'],
                'realizado' => $agg['realizado'],
                'meta_semanal' => $agg['meta_semanal'],
                'porcentaje' => $agg['porcentaje'],
            ];
        }

        // Denominator: eligible weeks (or total calendar weeks if schedule not yet assigned); omitted eligible weeks count as 0%
        $totalWeeksCount = max(1, count($weekRows));
        $denomWeeks = $eligibleWeeks > 0 ? $eligibleWeeks : $totalWeeksCount;
        $monthlyAvgPct = $evaluatedWeeks > 0 ? round(min(100.0, $sumPct / $denomWeeks), 2) : 0.0;
        $productionPct = ($sumMonthlyGoal > 0 && $evaluatedWeeks > 0)
            ? round(min(100.0, ($sumRealized * 100.0) / $sumMonthlyGoal), 2)
            : 0.0;

        // Official evaluations & points (strictly separated from raw submitted reports)
        $evalStats = $this->loadOfficialEvaluationStats($wpDb, $targetWorker, $firstDay, $lastDay, $period);
        $monthlyObs = $this->loadObservation($wpDb, $targetWorker, $period);

        $isGerente = str_contains(mb_strtoupper((string)$workerInfo['cargo_nombre']), 'GERENTE');

        Response::success([
            'fuente' => 'SERVIDOR',
            'periodo_clave' => $period,
            'mes_titulo' => (self::MONTH_NAMES_ES[$monthNum] ?? '') . ' ' . $year,
            'mes_codigo' => (self::MONTH_SHORT_ES[$monthNum] ?? '') . ' ' . $year,
            'desde' => date('d / m / Y', strtotime($firstDay)),
            'hasta' => date('d / m / Y', strtotime($lastDay)),
            'trabajador' => [
                'id_trabajador' => (int)$workerInfo['id_trabajador'],
                'nombre_completo' => (string)$workerInfo['nombre_completo'],
                'cargo_nombre' => (string)$workerInfo['cargo_nombre'],
                'tipo' => (string)$workerInfo['tipo'],
                'agencia_nombre' => (string)$workerInfo['agencia_nombre'],
                'supervisor_nombre' => (string)$workerInfo['supervisor_nombre'],
                'tipo_formulario' => $formType,
                'excluido_ranking' => $isGerente,
            ],
            'semanas' => $weekRows,
            'resumen' => [
                'total_realizado' => $sumRealized,
                'meta_mensual' => $sumMonthlyGoal,
                'semanas_totales' => $totalWeeksCount,
                'semanas_exigibles' => $eligibleWeeks,
                'semanas_evaluadas' => $evaluatedWeeks,
                'semanas_en_meta' => $weeksMet,
                'porcentaje_mensual' => $monthlyAvgPct,
                'porcentaje_produccion' => $productionPct,
                'porcentaje_semanas_evaluadas' => round(min(100.0, ($evaluatedWeeks * 100.0) / $denomWeeks), 2),
                'porcentaje_semanas_en_meta' => round(min(100.0, ($weeksMet * 100.0) / $denomWeeks), 2),
                'nivel' => self::levelForPercentage($evaluatedWeeks > 0 ? $monthlyAvgPct : -1.0),
            ],
            'estado_oficial' => [
                'reportes_enviados' => count($confirmedFormIds),
                'evaluaciones_aprobadas' => $evalStats['aprobadas'],
                'evaluaciones_pendientes' => $evalStats['pendientes'],
                'evaluaciones_observadas' => $evalStats['observadas'],
                'promedio_aprobado' => $evalStats['promedio_aprobado'],
                'puntos_acreditados' => $evalStats['puntos_acreditados'],
                'mes_cerrado' => $evalStats['mes_cerrado'],
            ],
            'observacion_mensual' => $monthlyObs,
            'puede_editar_observacion' => $canBrowseTeam || ($targetWorker === $callerWorker && !$evalStats['mes_cerrado']),
            'puede_filtrar_equipo' => $canBrowseTeam,
            'trabajadores_disponibles' => $canBrowseTeam ? $workersList : [$workerInfo],
        ]);
    }

    /** PUT /api/v1/kpi/mensual/observacion */
    public function saveObservation(Request $request, array $session): void
    {
        $callerWorker = (int)($session['id_trabajador'] ?? 0);
        $callerUser = (int)($session['id_usuario'] ?? 0);
        if ($callerWorker <= 0 || $callerUser <= 0) {
            Response::error('Sesion no autorizada', 403, 'FORBIDDEN');
        }
        $period = trim((string)$request->input('periodo_clave', ''));
        if (preg_match('/^20\d{2}-(0[1-9]|1[0-2])$/D', $period) !== 1) {
            Response::error('Periodo mensual invalido', 422, 'VALIDATION_FAILED');
        }
        $targetWorker = filter_var($request->input('id_trabajador', $callerWorker), FILTER_VALIDATE_INT);
        if ($targetWorker === false || $targetWorker <= 0) {
            Response::error('Trabajador invalido', 422, 'VALIDATION_FAILED');
        }
        $obs = trim((string)$request->input('observacion', ''));
        if (mb_strlen($obs) > 5000) {
            Response::error('Observacion demasiado extensa', 422, 'VALIDATION_FAILED');
        }

        $perms = Authorization::permissions($session);
        $canReview = isset($perms['kpi.revisar']) || isset($perms['kpi.administrar']);
        if ((int)$targetWorker !== $callerWorker) {
            Authorization::require($session, 'kpi.revisar', (int)$targetWorker);
        } else {
            Authorization::require($session, 'kpi.ver', $callerWorker);
        }

        $wpDb = Database::getConnection();
        if (!$canReview) {
            $closed = $wpDb->prepare('SELECT 1 FROM wp_ranking_cierres WHERE periodo_clave=?');
            $closed->execute([$period]);
            if ($closed->fetchColumn()) {
                Response::error('El mes ya esta cerrado y no puede editarse', 409, 'MONTH_CLOSED');
            }
        }

        try {
            $st = $wpDb->prepare(
                'INSERT INTO wp_kpi_mensual_observaciones (id_trabajador, periodo_clave, observacion, actualizado_por)
                 VALUES (?, ?, ?, ?)
                 ON DUPLICATE KEY UPDATE observacion = VALUES(observacion), actualizado_por = VALUES(actualizado_por)'
            );
            $st->execute([(int)$targetWorker, $period, $obs, $callerUser]);
        } catch (\Throwable $e) {
            Response::error('Falta aplicar la migracion V035 en la base de datos para guardar observaciones mensuales.', 503, 'MIGRATION_REQUIRED');
        }

        Response::success([
            'id_trabajador' => (int)$targetWorker,
            'periodo_clave' => $period,
            'observacion' => $obs,
        ], 'Observacion mensual guardada');
    }

    /** Generates the 4 or 5 real calendar weeks (Mon–Sat whose Thursday falls in YYYY-MM). */
    public static function buildCalendarWeeks(string $period): array
    {
        $year = (int)substr($period, 0, 4);
        $month = (int)substr($period, 5, 2);
        $first = new DateTimeImmutable(sprintf('%04d-%02d-01', $year, $month));
        $cursorMonday = $first->modify('monday this week');
        $todayMonday = (new DateTimeImmutable('today'))->modify('monday this week')->format('Y-m-d');

        $weeks = [];
        $idx = 1;
        while ($idx <= 6) {
            $thursday = $cursorMonday->modify('+3 days');
            $thYear = (int)$thursday->format('Y');
            $thMonth = (int)$thursday->format('n');
            if ($thYear > $year || ($thYear === $year && $thMonth > $month)) {
                break;
            }
            if ($thYear === $year && $thMonth === $month) {
                $saturday = $cursorMonday->modify('+5 days');
                $from = $cursorMonday->format('Y-m-d');
                $to = $saturday->format('Y-m-d');
                $weeks[] = [
                    'indice' => $idx++,
                    'desde' => $from,
                    'hasta' => $to,
                    'rango_corto' => $cursorMonday->format('d/m') . ' al ' . $saturday->format('d/m'),
                    'es_semana_actual' => ($from === $todayMonday),
                ];
            }
            $cursorMonday = $cursorMonday->modify('+7 days');
        }
        return $weeks;
    }

    public static function levelForPercentage(float $pct): string
    {
        if ($pct < 0) return 'SIN_DATOS';
        if ($pct >= 90.0) return 'EXCELENTE';
        if ($pct >= 80.0) return 'MUY_BUENO';
        if ($pct >= 60.0) return 'BUENO';
        if ($pct >= 40.0) return 'REGULAR';
        return 'DEFICIENTE';
    }

    private function aggregateWeek(
        PDO $wpDb,
        string $formType,
        array $allForms,
        string $wFrom,
        string $wTo,
        array $coverage,
        array &$confirmedFormIds
    ): array {
        $defaultGoals = KpiOfficialGoals::defaults($formType);
        $defaultWeeklyGoal = $defaultGoals ? (int)array_sum($defaultGoals) : 15;

        // Intern daily roles: PROGRAMACION & DISENADOR_JUNIOR
        if ($formType === 'PROGRAMACION' || $formType === 'DISENADOR_JUNIOR') {
            return $this->aggregateInternWeek($wpDb, $formType, $allForms, $wFrom, $wTo, $coverage, $confirmedFormIds);
        }

        // Sales: combines individual daily payloads for that week
        if ($formType === 'VENTAS') {
            $byDay = [];
            $metaRev = null;
            foreach ($allForms as $form) {
                if ($form['tipo_formulario'] !== 'VENTAS') continue;
                $payload = json_decode((string)$form['payload_json'], true);
                if (!is_array($payload)) continue;
                $units = KpiFormCompletion::units('VENTAS', $payload);
                foreach (array_keys($units) as $u) {
                    $uDate = substr($u, 0, 10);
                    if ($uDate >= $wFrom && $uDate <= $wTo && !isset($byDay[$uDate])) {
                        $byDay[$uDate] = $payload;
                        $confirmedFormIds[(int)$form['id_detalle']] = true;
                        if ($metaRev === null && $form['meta_revision'] !== null) {
                            $metaRev = (int)$form['meta_revision'];
                        }
                    }
                }
            }
            if (!$byDay) {
                return ['has_data' => false, 'realizado' => 0, 'meta_semanal' => $defaultWeeklyGoal, 'porcentaje' => 0.0];
            }
            $goals = $this->safeGoals($wpDb, 'VENTAS', $metaRev);
            $combined = ['days' => array_values($byDay)];
            $refDay = (string)array_key_last($byDay);
            return KpiOfficialScore::weeklySummary('VENTAS', $combined, $refDay, $coverage, $goals);
        }

        // Standard weekly roles
        $matchedForm = null;
        $matchedDay = $wFrom;
        foreach ($allForms as $form) {
            if ($form['tipo_formulario'] !== $formType) continue;
            $payload = json_decode((string)$form['payload_json'], true);
            if (!is_array($payload)) continue;
            $units = KpiFormCompletion::units($formType, $payload);
            foreach (array_keys($units) as $u) {
                $uDate = substr($u, 0, 10);
                if ($uDate >= $wFrom && $uDate <= $wTo) {
                    $matchedForm = $form + ['payload' => $payload];
                    $matchedDay = $uDate;
                    $confirmedFormIds[(int)$form['id_detalle']] = true;
                    break 2;
                }
            }
        }

        if ($matchedForm === null) {
            return ['has_data' => false, 'realizado' => 0, 'meta_semanal' => $defaultWeeklyGoal, 'porcentaje' => 0.0];
        }
        $metaRev = $matchedForm['meta_revision'] === null ? null : (int)$matchedForm['meta_revision'];
        $goals = $this->safeGoals($wpDb, $formType, $metaRev);
        return KpiOfficialScore::weeklySummary($formType, $matchedForm['payload'], $matchedDay, $coverage, $goals);
    }

    /**
     * Interns (PROGRAMACION / DISENADOR_JUNIOR):
     * Only eligible shifts from Asistencias enter the denominator.
     * Approved vacations/leaves/unscheduled days are NOT penalized.
     * Omitted eligible shifts count as 0% (never dropped from the denominator).
     */
    private function aggregateInternWeek(
        PDO $wpDb,
        string $formType,
        array $allForms,
        string $wFrom,
        string $wTo,
        array $coverage,
        array &$confirmedFormIds
    ): array {
        // Index newest confirmed payload per (date:shift)
        $byUnit = [];
        foreach ($allForms as $form) {
            if ($form['tipo_formulario'] !== $formType) continue;
            $payload = json_decode((string)$form['payload_json'], true);
            if (!is_array($payload)) continue;
            $units = KpiFormCompletion::units($formType, $payload);
            foreach (array_keys($units) as $unit) {
                $uDate = substr($unit, 0, 10);
                if ($uDate < $wFrom || $uDate > $wTo) continue;
                if (!isset($byUnit[$unit])) {
                    $byUnit[$unit] = $form + ['payload' => $payload];
                    $confirmedFormIds[(int)$form['id_detalle']] = true;
                }
            }
        }

        $eligibleDays = [];
        foreach (($coverage['dias'] ?? []) as $calDay) {
            if (!is_array($calDay) || empty($calDay['fecha'])) continue;
            $dow = (int)date('N', strtotime((string)$calDay['fecha']));
            if ($dow < 1 || $dow > 6) continue;
            if ((int)($calDay['turnos_exigibles'] ?? 0) > 0) {
                $eligibleDays[] = $calDay;
            }
        }

        if (!$eligibleDays) {
            // No eligible shifts in Asistencias (e.g., full-week vacation or unscheduled) -> do not penalize!
            return ['has_data' => false, 'realizado' => 0, 'meta_semanal' => 0, 'porcentaje' => 0.0];
        }

        $totalRealized = 0;
        $totalGoal = 0;
        $sumDayPct = 0.0;
        $hasData = false;

        foreach ($eligibleDays as $calDay) {
            $date = (string)$calDay['fecha'];
            $shifts = [];
            if (!empty($calDay['manana'])) $shifts[] = 'MANANA';
            if (!empty($calDay['tarde'])) $shifts[] = 'TARDE';
            if (!$shifts) continue;

            $dayPctSum = 0.0;
            foreach ($shifts as $sh) {
                $unitKey = $date . ':' . $sh;
                $entry = $byUnit[$unitKey] ?? ($byUnit[$date . ':DIA'] ?? null);
                $shiftCov = [
                    'turnos_programados' => 1,
                    'turnos_exigibles' => 1,
                    'dias' => [['fecha' => $date, 'turnos_programados' => 1, 'turnos_exigibles' => 1]],
                ];
                if ($entry !== null) {
                    $hasData = true;
                    $metaRev = $entry['meta_revision'] === null ? null : (int)$entry['meta_revision'];
                    $goals = $this->safeGoals($wpDb, $formType, $metaRev);
                    $pct = KpiOfficialScore::percentage($formType, $entry['payload'], $date, $shiftCov, $goals);
                    $dayPctSum += $pct === null ? 0.0 : min(100.0, max(0.0, $pct));
                    if ($formType === 'PROGRAMACION') {
                        $bd = KpiOfficialScore::programmerBreakdown($entry['payload'], $date, $shiftCov, $goals);
                        $totalRealized += $bd ? (int)$bd['entregadas_tipo'] : 0;
                        $totalGoal += $bd ? max(1, (int)round($bd['meta_tareas'])) : 2;
                    } else {
                        $totalRealized += max(0, (int)($entry['payload']['deliveredPieces'] ?? 0));
                        $totalGoal += max(1, (int)($entry['payload']['targetPieces'] ?? 3));
                    }
                } else {
                    // Omitted eligible shift counts as 0% and keeps its base goal in denominator!
                    $dowIdx = (int)date('N', strtotime($date)) - 1;
                    $defGoals = KpiOfficialGoals::defaults($formType);
                    $totalGoal += $formType === 'PROGRAMACION' ? (int)($defGoals[$dowIdx] ?? 2) : 3;
                }
            }
            $sumDayPct += ($dayPctSum / count($shifts));
        }

        return [
            'has_data' => $hasData,
            'realizado' => $totalRealized,
            'meta_semanal' => max(1, $totalGoal),
            'porcentaje' => $hasData ? round(min(100.0, $sumDayPct / count($eligibleDays)), 2) : 0.0,
        ];
    }

    private function safeGoals(PDO $wpDb, string $formType, ?int $revision): array
    {
        try {
            return KpiOfficialGoals::forReport($wpDb, $formType, $revision);
        } catch (\Throwable $ignored) {
            return KpiOfficialGoals::defaults($formType);
        }
    }

    private function loadOfficialEvaluationStats(PDO $wpDb, int $workerId, string $firstDay, string $lastDay, string $period): array
    {
        $st = $wpDb->prepare(
            'SELECT estado, porcentaje_cumplimiento, puntos_otorgados
             FROM wp_kpi_evaluaciones
             WHERE id_trabajador=? AND DATE(fecha_limite) >= ? AND DATE(fecha_limite) <= ?'
        );
        $st->execute([$workerId, $firstDay, $lastDay]);
        $aprobadas = $pendientes = $observadas = 0;
        $sumApprovedPct = 0.0;
        $evalPoints = 0;
        foreach ($st->fetchAll(PDO::FETCH_ASSOC) as $row) {
            $state = (string)$row['estado'];
            if ($state === 'Aprobado') {
                $aprobadas++;
                $sumApprovedPct += (float)($row['porcentaje_cumplimiento'] ?? 0);
                $evalPoints += (int)($row['puntos_otorgados'] ?? 0);
            } elseif ($state === 'Observado') {
                $observadas++;
            } else {
                $pendientes++;
            }
        }

        $closedSt = $wpDb->prepare('SELECT 1 FROM wp_ranking_cierres WHERE periodo_clave=? LIMIT 1');
        $closedSt->execute([$period]);
        $mesCerrado = (bool)$closedSt->fetchColumn();

        return [
            'aprobadas' => $aprobadas,
            'pendientes' => $pendientes,
            'observadas' => $observadas,
            'promedio_aprobado' => $aprobadas > 0 ? round($sumApprovedPct / $aprobadas, 2) : null,
            'puntos_acreditados' => $evalPoints,
            'mes_cerrado' => $mesCerrado,
        ];
    }

    private function loadObservation(PDO $wpDb, int $workerId, string $period): string
    {
        try {
            $st = $wpDb->prepare('SELECT observacion FROM wp_kpi_mensual_observaciones WHERE id_trabajador=? AND periodo_clave=? LIMIT 1');
            $st->execute([$workerId, $period]);
            $val = $st->fetchColumn();
            return is_string($val) ? $val : '';
        } catch (\Throwable $ignored) {
            return '';
        }
    }

    private function loadAuthorizedWorkers(PDO $attDb, array $session, bool $canBrowseTeam, int $callerWorker): array
    {
        $sql = 'SELECT t.id_trabajador, TRIM(CONCAT(COALESCE(t.nombres,"")," ",COALESCE(t.apellidos,""))) AS nombre_completo,
                t.id_cargo, COALESCE(c.nombre,"Colaborador") AS cargo_nombre,
                COALESCE(t.tipo,"Colaborador") AS tipo,
                COALESCE(a.nombre,"Operaciones") AS agencia_nombre,
                COALESCE(TRIM(CONCAT(COALESCE(sup.nombres,"")," ",COALESCE(sup.apellidos,""))), "Por asignar") AS supervisor_nombre
                FROM trabajadores t
                LEFT JOIN cargos c ON c.id_cargo = t.id_cargo
                LEFT JOIN agencias a ON a.id_agencia = t.id_agencia
                LEFT JOIN trabajadores sup ON sup.id_trabajador = t.id_supervisor
                WHERE t.estado = "Activo"' . ($canBrowseTeam ? '' : ' AND t.id_trabajador = ' . $callerWorker) . '
                ORDER BY c.nombre ASC, nombre_completo ASC';
        $rows = $attDb->query($sql)->fetchAll(PDO::FETCH_ASSOC);
        if (!$canBrowseTeam) return $rows;
        return array_values(array_filter($rows, static fn(array $r): bool =>
            Authorization::allows($session, 'kpi.revisar', (int)$r['id_trabajador'])
            || (int)$r['id_trabajador'] === $callerWorker));
    }

    private function loadSingleWorker(PDO $attDb, int $workerId): ?array
    {
        $st = $attDb->prepare(
            'SELECT t.id_trabajador, TRIM(CONCAT(COALESCE(t.nombres,"")," ",COALESCE(t.apellidos,""))) AS nombre_completo,
             t.id_cargo, COALESCE(c.nombre,"Colaborador") AS cargo_nombre,
             COALESCE(t.tipo,"Colaborador") AS tipo,
             COALESCE(a.nombre,"Operaciones") AS agencia_nombre,
             COALESCE(TRIM(CONCAT(COALESCE(sup.nombres,"")," ",COALESCE(sup.apellidos,""))), "Por asignar") AS supervisor_nombre
             FROM trabajadores t
             LEFT JOIN cargos c ON c.id_cargo = t.id_cargo
             LEFT JOIN agencias a ON a.id_agencia = t.id_agencia
             LEFT JOIN trabajadores sup ON sup.id_trabajador = t.id_supervisor
             WHERE t.id_trabajador = ? LIMIT 1'
        );
        $st->execute([$workerId]);
        $row = $st->fetch(PDO::FETCH_ASSOC);
        return is_array($row) ? $row : null;
    }

    private function resolveFormType(PDO $wpDb, int $cargoId, string $cargoName): string
    {
        if ($cargoId === 13) return 'COMMUNITY_MANAGER';
        if ($cargoId > 0) {
            $st = $wpDb->prepare('SELECT tipo_formulario FROM wp_kpi_formulario_cargos WHERE id_cargo=? AND aprobado_en IS NOT NULL LIMIT 1');
            $st->execute([$cargoId]);
            $mapped = $st->fetchColumn();
            if (is_string($mapped) && $mapped !== '') return $mapped;
        }
        $n = mb_strtoupper($cargoName);
        return match (true) {
            str_contains($n, 'GERENTE') => 'GERENCIA',
            str_contains($n, 'ASISTENTE') => 'ASISTENCIA_ADMIN',
            str_contains($n, 'ADMINISTRADOR') => 'ADMINISTRACION',
            str_contains($n, 'CONTADOR') => 'CONTABILIDAD',
            str_contains($n, 'COMMUNITY') => 'COMMUNITY',
            str_contains($n, 'FOTOGRA') || str_contains($n, 'FOTÓGRA') => 'FOTOGRAFIA',
            str_contains($n, 'VIDEOGRA') || str_contains($n, 'VIDEÓGRA') => 'VIDEO',
            str_contains($n, 'TRAFFICKER') => 'TRAFFICKER',
            str_contains($n, 'SENIOR') => 'DISENADOR_SENIOR',
            str_contains($n, 'JUNIOR') && (str_contains($n, 'DISEN') || str_contains($n, 'DISEÑ')) => 'DISENADOR_JUNIOR',
            str_contains($n, 'DISEN') || str_contains($n, 'DISEÑ') => 'DISENADOR',
            str_contains($n, 'VENTA') || str_contains($n, 'ASESOR') => 'VENTAS',
            str_contains($n, 'PROGRAM') => 'PROGRAMACION',
            default => 'ADMINISTRACION',
        };
    }
}
