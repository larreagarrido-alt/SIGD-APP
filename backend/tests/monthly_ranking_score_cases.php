<?php
declare(strict_types=1);

require_once __DIR__ . '/../src/Kpi/KpiOfficialScore.php';
require_once __DIR__ . '/../src/Kpi/KpiPointsPolicy.php';
require_once __DIR__ . '/../src/Kpi/MonthlyRankingScore.php';
require_once __DIR__ . '/../src/Kpi/MonthlyLiveRanking.php';

use WebSitePlus\Kpi\MonthlyLiveRanking;
use WebSitePlus\Kpi\MonthlyRankingScore;
use WebSitePlus\Kpi\KpiPointsPolicy;

function check(bool $condition, string $message): void {
    if (!$condition) throw new RuntimeException($message);
}
function day(string $date, int $required = 1): array {
    return ['fecha' => $date, 'turnos_exigibles' => $required];
}
function evaluation(string $date, string $period, float $percentage, float $weight = 1): array {
    return ['fecha_limite' => $date . ' 23:59:59', 'periodo_tipo' => $period,
        'porcentaje_cumplimiento' => $percentage, 'peso_snapshot' => $weight];
}

check(MonthlyRankingScore::window('2026-12', 'SEMANAL') === ['2026-11-30', '2026-12-27'], 'December weekly attribution');
check(MonthlyRankingScore::window('2027-01', 'SEMANAL') === ['2026-12-28', '2027-01-31'], 'January crossing week');
check(MonthlyRankingScore::liveWindow('2026-12', 'DIARIO', '2026-12-03') === ['2026-12-02', '2026-12-02'], 'live daily excludes today');
check(MonthlyRankingScore::liveWindow('2026-12', 'SEMANAL', '2026-12-03') === null, 'live weekly waits for Sunday deadline');
check(MonthlyRankingScore::liveWindow('2026-12', 'SEMANAL', '2026-12-07') === ['2026-12-02', '2026-12-06'], 'live weekly begins after Sunday');
check(MonthlyRankingScore::liveWindow('2026-12', 'SEMANAL', '2026-12-08') === ['2026-12-02', '2026-12-06'], 'live weekly begins after due date');

$coverage = ['dias' => [day('2026-12-02'), day('2026-12-03'), day('2026-12-04'), day('2026-12-05')]];
$score = MonthlyRankingScore::calculate([
    evaluation('2026-12-02', 'DIARIO', 75), evaluation('2026-12-03', 'DIARIO', 100),
    evaluation('2026-12-04', 'DIARIO', 100), evaluation('2026-12-05', 'DIARIO', 50),
], $coverage);
check($score === ['porcentaje' => 81.25, 'dias_exigibles' => 4, 'dias_aprobados' => 4], 'daily discrete percentages average smoothly');

$score = MonthlyRankingScore::calculate([evaluation('2026-12-02', 'DIARIO', 100)], $coverage);
check($score === ['porcentaje' => 25.0, 'dias_exigibles' => 4, 'dias_aprobados' => 1], 'missing required dates count zero');

$leave = ['dias' => [day('2026-12-02'), day('2026-12-03', 0), day('2026-12-04')]];
$score = MonthlyRankingScore::calculate([
    evaluation('2026-12-02', 'DIARIO', 75), evaluation('2026-12-04', 'DIARIO', 100),
], $leave);
check($score === ['porcentaje' => 87.5, 'dias_exigibles' => 2, 'dias_aprobados' => 2], 'approved leave excluded');

$weekly = ['dias' => []];
foreach (['2026-12-07','2026-12-08','2026-12-09','2026-12-10','2026-12-11','2026-12-12',
          '2026-12-14','2026-12-15','2026-12-16','2026-12-17','2026-12-18','2026-12-19'] as $date) {
    $weekly['dias'][] = day($date);
}
$score = MonthlyRankingScore::calculate([evaluation('2026-12-13', 'SEMANAL', 100)], $weekly);
check($score === ['porcentaje' => 50.0, 'dias_exigibles' => 12, 'dias_aprobados' => 6], 'one missing weekly report counts six zeros');

$sameSixDays = ['dias' => array_map('day',
    ['2026-12-07','2026-12-08','2026-12-09','2026-12-10','2026-12-11','2026-12-12'])];
$daily75 = array_map(static fn(string $date): array => evaluation($date, 'DIARIO', 75),
    ['2026-12-07','2026-12-08','2026-12-09','2026-12-10','2026-12-11','2026-12-12']);
$dailyScore = MonthlyRankingScore::calculate($daily75, $sameSixDays);
$weeklyScore = MonthlyRankingScore::calculate(
    [evaluation('2026-12-13', 'SEMANAL', 75)], $sameSixDays);
check($dailyScore === $weeklyScore && $dailyScore['porcentaje'] === 75.0,
    'daily and weekly reviews of the same six days have the same ranking percentage');
check(KpiPointsPolicy::forPercentage(75) * 6 ===
    KpiPointsPolicy::forApprovedPeriod(75, 'SEMANAL', $sameSixDays, 6),
    'daily and weekly reviews of six submitted days can earn the same points');

$score = MonthlyRankingScore::calculate([evaluation('2026-12-02', 'DIARIO', 0)], ['dias' => [day('2026-11-30'), day('2026-12-02')]]);
check($score === ['porcentaje' => 0.0, 'dias_exigibles' => 1, 'dias_aprobados' => 1], 'prelaunch day excluded');

$rows = [
    ['id_trabajador' => 1, 'fecha_limite' => '2026-12-02 23:59:59', 'periodo_tipo' => 'DIARIO',
        'porcentaje_cumplimiento' => 100, 'peso_snapshot' => 1, 'puntos_otorgados' => 20],
    ['id_trabajador' => 2, 'fecha_limite' => '2026-12-02 23:59:59', 'periodo_tipo' => 'DIARIO',
        'porcentaje_cumplimiento' => 50, 'peso_snapshot' => 1, 'puntos_otorgados' => 12],
    ['id_trabajador' => 2, 'fecha_limite' => '2026-12-03 23:59:59', 'periodo_tipo' => 'DIARIO',
        'porcentaje_cumplimiento' => 100, 'peso_snapshot' => 1, 'puntos_otorgados' => 20],
];
$live = MonthlyLiveRanking::fromEvaluations($rows, '2026-12', '2026-12-05',
    static fn(int $id, string $from, string $to): array => [
        'tipo_historico_confirmado' => true, 'incidencias' => 0,
        'dias' => [day('2026-12-02'), day('2026-12-03'), day('2026-12-04', $id === 1 ? 1 : 0)],
    ]);
check(count($live) === 2 && (int)$live[0]['id_trabajador'] === 2
    && (float)$live[0]['porcentaje_cumplimiento'] === 75.0
    && (int)$live[0]['kpis_asignados'] === 2 && (int)$live[0]['puesto'] === 1,
    'live ranking uses elapsed eligible days and excludes approved leave');
check((int)$live[1]['id_trabajador'] === 1
    && (float)$live[1]['porcentaje_cumplimiento'] === 33.33
    && (int)$live[1]['kpis_asignados'] === 3 && (int)$live[1]['puesto'] === 2,
    'live ranking counts missing elapsed days as zero');

echo "Monthly ranking score cases passed.\n";
