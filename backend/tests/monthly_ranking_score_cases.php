<?php
declare(strict_types=1);

require_once __DIR__ . '/../src/Kpi/KpiOfficialScore.php';
require_once __DIR__ . '/../src/Kpi/MonthlyRankingScore.php';

use WebSitePlus\Kpi\MonthlyRankingScore;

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

$score = MonthlyRankingScore::calculate([evaluation('2026-12-02', 'DIARIO', 0)], ['dias' => [day('2026-11-30'), day('2026-12-02')]]);
check($score === ['porcentaje' => 0.0, 'dias_exigibles' => 1, 'dias_aprobados' => 1], 'prelaunch day excluded');

echo "Monthly ranking score cases passed.\n";
