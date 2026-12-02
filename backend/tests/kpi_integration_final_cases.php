<?php
declare(strict_types=1);

require dirname(__DIR__) . '/src/Core/HttpException.php';
require dirname(__DIR__) . '/src/Kpi/KpiFormCompletion.php';
require dirname(__DIR__) . '/src/Kpi/KpiFormMeasurement.php';
require dirname(__DIR__) . '/src/Kpi/KpiOfficialGoals.php';
require dirname(__DIR__) . '/src/Kpi/KpiOfficialScore.php';
require dirname(__DIR__) . '/src/Kpi/KpiPointsPolicy.php';
require dirname(__DIR__) . '/src/Controllers/KpiMonthlyController.php';

use WebSitePlus\Controllers\KpiMonthlyController;
use WebSitePlus\Kpi\KpiOfficialGoals as Goals;
use WebSitePlus\Kpi\KpiOfficialScore as Score;
use WebSitePlus\Kpi\KpiPointsPolicy as Points;

$passed = 0;
$failed = 0;

function assertCase(bool $cond, string $label, string $detail = ''): void {
    global $passed, $failed;
    if ($cond) {
        $passed++;
        echo "[PASS] {$label}\n";
    } else {
        $failed++;
        echo "[FAIL] {$label}" . ($detail !== '' ? " ({$detail})" : "") . "\n";
    }
}

// Post-launch full week: Mon 2026-12-07 .. Sat 2026-12-12
$days = [];
for ($i = 0; $i < 6; $i++) {
    $days[] = ['fecha' => date('Y-m-d', strtotime("2026-12-07 +{$i} days")), 'turnos_programados' => 1, 'turnos_exigibles' => 1];
}
$fullWeek = ['dias' => $days, 'turnos_programados' => 6, 'turnos_exigibles' => 6];
$singleDay = ['dias' => [$days[0]], 'turnos_programados' => 1, 'turnos_exigibles' => 1];

// 1. Official goal defaults for all 13 roles
assertCase(Goals::defaults('GERENCIA') === [3, 2, 4, 2, 3, 1], 'GERENCIA defaults [3,2,4,2,3,1] (sum=15)');
assertCase(Goals::defaults('ADMINISTRACION') === [4, 5, 4, 5, 4, 2], 'ADMINISTRACION defaults [4,5,4,5,4,2] (sum=24)');
assertCase(Goals::defaults('ASISTENCIA_ADMIN') === [23, 11, 11, 9, 14, 4], 'ASISTENCIA_ADMIN defaults [23,11,11,9,14,4] (sum=72)');
assertCase(Goals::defaults('CONTABILIDAD') === [45, 17, 24, 12, 8, 12], 'CONTABILIDAD defaults [45,17,24,12,8,12] (sum=118)');
assertCase(Goals::defaults('FOTOGRAFIA') === [3, 3, 3, 3, 3, 2], 'FOTOGRAFIA defaults [3,3,3,3,3,2] (sum=17)');
assertCase(Goals::defaults('VIDEO') === [1, 2, 2, 2, 2, 1], 'VIDEO defaults [1,2,2,2,2,1] (sum=10)');
assertCase(Goals::defaults('TRAFFICKER') === [2, 2, 2, 2, 2, 1], 'TRAFFICKER defaults [2,2,2,2,2,1] (sum=11)');
assertCase(Goals::defaults('COMMUNITY') === [11, 14, 13, 12, 9, 6], 'COMMUNITY defaults [11,14,13,12,9,6] (sum=65)');
assertCase(Goals::defaults('DISENADOR') === [25], 'DISENADOR default [25]');
assertCase(Goals::defaults('DISENADOR_SENIOR') === [24], 'DISENADOR_SENIOR default [24]');
assertCase(Goals::defaults('DISENADOR_JUNIOR') === [4, 2, 2, 1], 'DISENADOR_JUNIOR defaults [4,2,2,1]');
assertCase(Goals::defaults('PROGRAMACION') === [1, 4, 4, 1, 1, 4], 'PROGRAMACION defaults [1,4,4,1,1,4]');
assertCase(Goals::defaults('VENTAS') === [100, 60, 30, 50, 15, 3], 'VENTAS defaults [100,60,30,50,15,3]');

// 2. Over-goal 100% cap while preserving raw counts > goal
$gmOver = ['days' => array_map(static fn(int $i, array $d): array => [
    'date' => $d['fecha'], 'isRegistered' => true, 'priorityCount' => [10, 10, 10, 10, 10, 10][$i]
], array_keys($days), $days)];
$gmSum = Score::weeklySummary('GERENCIA', $gmOver, '2026-12-12', $fullWeek);
assertCase($gmSum['porcentaje'] === 100.0 && $gmSum['realizado'] === 60 && $gmSum['meta_semanal'] === 15,
    'GERENCIA caps compliance at 100% while preserving raw count 60/15', json_encode($gmSum));

// 3. Incomplete week: 1 full day out of 6 MUST NOT yield 100% (must be ~16.67%)
$adminOneDay = ['days' => [
    ['date' => $days[0]['fecha'], 'registered' => true, 'gestionesCount' => 4, 'seguimientosCount' => 0, 'reunionesCount' => 0],
]];
$adminOnePct = Score::percentage('ADMINISTRACION', $adminOneDay, '2026-12-12', $fullWeek);
assertCase(abs(($adminOnePct ?? -1) - 16.67) < 0.02,
    'Incomplete week (1 of 6 eligible days = 100% day) averages to 16.67%, never 100%', (string)$adminOnePct);

// 4. Hybrid simultaneous goals (DISENADOR): 4 designs + 0 videos on Monday (2D+2V) MUST be 50% for Monday, NOT 100%!
$designerMonOnly = ['days' => [
    ['date' => $days[0]['fecha'], 'biometricVerified' => true, 'designsCompleted' => 4, 'videosCompleted' => 0, 'photosCompleted' => 0],
]];
$monCoverage = ['dias' => [$days[0]], 'turnos_programados' => 1, 'turnos_exigibles' => 1];
$designerHybridPct = Score::percentage('DISENADOR', $designerMonOnly, '2026-12-07', $monCoverage);
assertCase($designerHybridPct === 50.0,
    'DISENADOR Monday (2D+2V): 4D+0V gives 50% (100% cap per component), never 100%', (string)$designerHybridPct);

// 5. Hybrid simultaneous goals (DISENADOR_SENIOR): 10 videos + 0 designs on Monday (4V+2D) MUST be 50%, NOT 100%!
$seniorMonOnly = ['days' => [
    ['date' => $days[0]['fecha'], 'isRegistered' => true, 'designsCount' => 0, 'videosCount' => 10, 'photoSessionsCount' => 0],
]];
$seniorHybridPct = Score::percentage('DISENADOR_SENIOR', $seniorMonOnly, '2026-12-07', $monCoverage);
assertCase($seniorHybridPct === 50.0,
    'DISENADOR_SENIOR Monday (4V+2D): 10V+0D gives 50% (100% cap per component)', (string)$seniorHybridPct);

// 6. Hybrid mixed mode (DISENADOR_JUNIOR): 5 POST + 0 VIDEO on PRODUCCION_MIXTA (2P+1V) MUST be 50%, NOT 100%!
$juniorMixed = ['date' => '2026-12-07', 'shift' => 'Mañana', 'biometricVerified' => true, 'goal' => 'PRODUCCION_MIXTA',
    'activities' => [
        ['type' => 'POST', 'status' => 'ENTREGADO'],
        ['type' => 'POST', 'status' => 'ENTREGADO'],
        ['type' => 'POST', 'status' => 'ENTREGADO'],
        ['type' => 'POST', 'status' => 'ENTREGADO'],
        ['type' => 'POST', 'status' => 'ENTREGADO'],
    ]];
$juniorMixedPct = Score::percentage('DISENADOR_JUNIOR', $juniorMixed, '2026-12-07', $singleDay);
assertCase($juniorMixedPct === 50.0,
    'DISENADOR_JUNIOR Mixta (2P+1V): 5P+0V gives 50%, excess posts cannot hide missing video', (string)$juniorMixedPct);

// 7. Programmer over-goal capped at 100% (not 150%)
$progOver = ['fecha' => '2026-12-07', 'turno' => 'Mañana', 'actividades' => [
    ['tipo' => 'Desarrollo', 'estado' => 'Entregado', 'proyecto' => 'SIGD', 'descripcion' => 'Implementación revisada del módulo', 'horaInicio' => '08:00', 'horaFin' => '09:00'],
    ['tipo' => 'Desarrollo', 'estado' => 'Entregado', 'proyecto' => 'SIGD', 'descripcion' => 'Implementación revisada del módulo', 'horaInicio' => '09:00', 'horaFin' => '10:00'],
    ['tipo' => 'Desarrollo', 'estado' => 'Entregado', 'proyecto' => 'SIGD', 'descripcion' => 'Implementación revisada del módulo', 'horaInicio' => '10:00', 'horaFin' => '11:00'],
]];
$progOverPct = Score::percentage('PROGRAMACION', $progOver, '2026-12-07', $singleDay);
assertCase($progOverPct === 100.0, 'PROGRAMACION over-goal (3/1) caps at 100.0%, never 150%', (string)$progOverPct);

// 8. Half-goal verification across Videógrafo (1,2,2,2,2,1) and Trafficker (2,2,2,2,2,1)
$videoHalf = ['days' => array_map(static fn(int $i, array $d): array => [
    'date' => $d['fecha'], 'registered' => true,
    'videosGrabadosCount' => [0, 1, 1, 1, 1, 0][$i], 'videosEditadosCount' => 0, 'ajustesCorreccionesCount' => 0
], array_keys($days), $days)];
// Day pcts: 0/1=0%, 1/2=50%, 1/2=50%, 1/2=50%, 1/2=50%, 0/1=0% => avg = 200/6 = 33.33%
$videoHalfPct = Score::percentage('VIDEO', $videoHalf, '2026-12-12', $fullWeek);
assertCase(abs(($videoHalfPct ?? -1) - 33.33) < 0.02,
    'VIDEO per-day averaging with [1,2,2,2,2,1] yields 33.33%', (string)$videoHalfPct);

$traffickerHalf = ['days' => array_map(static fn(int $i, array $d): array => [
    'date' => $d['fecha'], 'registered' => true,
    'campanasCount' => [1, 1, 1, 1, 1, 0][$i], 'ajustesCount' => 0, 'reportesCount' => 0
], array_keys($days), $days)];
// 5 days at 50% + Sat 0% = 250/6 = 41.67%
$traffickerHalfPct = Score::percentage('TRAFFICKER', $traffickerHalf, '2026-12-12', $fullWeek);
assertCase(abs(($traffickerHalfPct ?? -1) - 41.67) < 0.02,
    'TRAFFICKER per-day averaging with [2,2,2,2,2,1] yields 41.67%', (string)$traffickerHalfPct);

// 9. Approved vacations/leaves reduce eligible days without penalizing missing days
$vacCoverage = $fullWeek;
$vacCoverage['dias'][3]['turnos_exigibles'] = 0; // Thu vacation
$vacCoverage['dias'][4]['turnos_exigibles'] = 0; // Fri vacation
$vacCoverage['dias'][5]['turnos_exigibles'] = 0; // Sat vacation
$vacCoverage['turnos_exigibles'] = 3;
$fotoMonWed = ['days' => [
    ['date' => $days[0]['fecha'], 'registered' => true, 'sesionesCount' => 3, 'fotosCapturadasCount' => 0, 'fotosEditadasCount' => 0],
    ['date' => $days[1]['fecha'], 'registered' => true, 'sesionesCount' => 3, 'fotosCapturadasCount' => 0, 'fotosEditadasCount' => 0],
    ['date' => $days[2]['fecha'], 'registered' => true, 'sesionesCount' => 3, 'fotosCapturadasCount' => 0, 'fotosEditadasCount' => 0],
]];
assertCase(Score::percentage('FOTOGRAFIA', $fotoMonWed, '2026-12-12', $vacCoverage) === 100.0,
    'Approved leave on Thu-Sat excludes those 3 days from denominator (Mon-Wed = 100%)');

// 10. Non-retroactivity: editing goals today produces a new revision array without altering old revision scoring
$oldRevisionGoals = [1, 1, 1, 1, 1, 1];
$newRevisionGoals = [2, 2, 2, 2, 2, 1];
$oldTrafficker = ['days' => array_map(static fn(array $d): array => [
    'date' => $d['fecha'], 'registered' => true, 'campanasCount' => 1, 'ajustesCount' => 0, 'reportesCount' => 0
], $days)];
$pctWithOldRev = Score::percentage('TRAFFICKER', $oldTrafficker, '2026-12-12', $fullWeek, $oldRevisionGoals);
$pctWithNewRev = Score::percentage('TRAFFICKER', $oldTrafficker, '2026-12-12', $fullWeek, $newRevisionGoals);
assertCase($pctWithOldRev === 100.0 && abs(($pctWithNewRev ?? -1) - 58.33) < 0.02,
    'Goal revision non-retroactivity: old report keeps 100% under old revision, new revision yields 58.33%',
    "old={$pctWithOldRev}, new={$pctWithNewRev}");

// 11. Official SIGD points policy (20/17/14/12/10)
assertCase(Points::forPercentage(100.0) === 20, 'Points 100% => 20');
assertCase(Points::forPercentage(90.0) === 20, 'Points 90% => 20');
assertCase(Points::forPercentage(89.99) === 17, 'Points 89.99% => 17');
assertCase(Points::forPercentage(80.0) === 17, 'Points 80% => 17');
assertCase(Points::forPercentage(79.99) === 14, 'Points 79.99% => 14');
assertCase(Points::forPercentage(60.0) === 14, 'Points 60% => 14');
assertCase(Points::forPercentage(59.99) === 12, 'Points 59.99% => 12');
assertCase(Points::forPercentage(40.0) === 12, 'Points 40% => 12');
assertCase(Points::forPercentage(39.99) === 10, 'Points 39.99% => 10');
assertCase(Points::forPercentage(0.0) === 0, 'Points 0% => 0');

// 12. Monthly calendar weeks: 4-week month (2026-11) vs 5-week month (2026-10)
$novWeeks = KpiMonthlyController::buildCalendarWeeks('2026-11');
$octWeeks = KpiMonthlyController::buildCalendarWeeks('2026-10');
assertCase(count($novWeeks) === 4, 'November 2026 builds 4 ISO Thursday-anchored calendar weeks', 'got=' . count($novWeeks));
assertCase(count($octWeeks) === 5, 'October 2026 builds 5 ISO Thursday-anchored calendar weeks', 'got=' . count($octWeeks));
assertCase($novWeeks[0]['desde'] === '2026-11-02' && $novWeeks[3]['hasta'] === '2026-11-28',
    'November 2026 spans Mon 2026-11-02 through Sat 2026-11-28', json_encode($novWeeks));
assertCase(KpiMonthlyController::levelForPercentage(90.0) === 'EXCELENTE'
    && KpiMonthlyController::levelForPercentage(80.0) === 'MUY_BUENO'
    && KpiMonthlyController::levelForPercentage(60.0) === 'BUENO'
    && KpiMonthlyController::levelForPercentage(40.0) === 'REGULAR'
    && KpiMonthlyController::levelForPercentage(39.9) === 'DEFICIENTE'
    && KpiMonthlyController::levelForPercentage(-1.0) === 'SIN_DATOS',
    'Monthly levels follow official SIGD ranges 90/80/60/40 and SIN_DATOS');

echo "\nSUMMARY: {$passed} passed, {$failed} failed\n";
if ($failed > 0) exit(1);
