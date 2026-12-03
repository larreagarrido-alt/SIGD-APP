<?php
declare(strict_types=1);

/**
 * Pure automated tests for SIGD Monthly Award Engine & Period Formatting.
 * Runs locally with PHP CLI without touching any production database.
 */

require_once __DIR__ . '/../src/Core/HttpException.php';
require_once __DIR__ . '/../src/Services/RewardNotificationService.php';
require_once __DIR__ . '/../src/Services/MonthlyAwardEngine.php';

use WebSitePlus\Services\MonthlyAwardEngine;
use WebSitePlus\Services\RewardNotificationService;

$passed = 0;
$failed = 0;

function assertTrue(bool $cond, string $label): void
{
    global $passed, $failed;
    if ($cond) {
        $passed++;
        echo "[PASS] {$label}\n";
    } else {
        $failed++;
        echo "[FAIL] {$label}\n";
    }
}

function assertSame(mixed $expected, mixed $actual, string $label): void
{
    $ok = $expected === $actual;
    if (!$ok) {
        $label .= ' (expected=' . json_encode($expected) . ', actual=' . json_encode($actual) . ')';
    }
    assertTrue($ok, $label);
}

$workersMap = [
    1 => ['id_trabajador' => 1, 'nombre_completo' => 'Admin Principal', 'codigo_trabajador' => 'ADM01', 'id_cargo' => 1, 'id_agencia' => 1, 'estado' => 'Activo'],
    2 => ['id_trabajador' => 2, 'nombre_completo' => 'Admin Rol Uno', 'codigo_trabajador' => 'ADM02', 'id_cargo' => 3, 'id_agencia' => 1, 'estado' => 'Activo'],
    10 => ['id_trabajador' => 10, 'nombre_completo' => 'Ana Pérez', 'codigo_trabajador' => 'COL010', 'id_cargo' => 3, 'id_agencia' => 1, 'estado' => 'Activo'],
    11 => ['id_trabajador' => 11, 'nombre_completo' => 'Luis Soto', 'codigo_trabajador' => 'COL011', 'id_cargo' => 4, 'id_agencia' => 1, 'estado' => 'Activo'],
    12 => ['id_trabajador' => 12, 'nombre_completo' => 'Carla Díaz', 'codigo_trabajador' => 'COL012', 'id_cargo' => 4, 'id_agencia' => 2, 'estado' => 'Activo'],
    13 => ['id_trabajador' => 13, 'nombre_completo' => 'Mario Cruz', 'codigo_trabajador' => 'COL013', 'id_cargo' => 5, 'id_agencia' => 2, 'estado' => 'Inactivo'],
];
$adminWorkers = [1 => true, 2 => true];

$ranking = [
    // Admin entries injected intentionally to verify engine NEVER awards admins
    ['id_trabajador' => 1, 'puesto' => 1, 'porcentaje_cumplimiento' => 100.0, 'puntos_kpi_periodo' => 500, 'kpis_aprobados' => 5, 'nombre_completo' => 'Admin Principal', 'codigo_trabajador' => 'ADM01', 'id_cargo' => 1, 'id_agencia' => 1],
    ['id_trabajador' => 2, 'puesto' => 1, 'porcentaje_cumplimiento' => 99.5, 'puntos_kpi_periodo' => 490, 'kpis_aprobados' => 5, 'nombre_completo' => 'Admin Rol Uno', 'codigo_trabajador' => 'ADM02', 'id_cargo' => 3, 'id_agencia' => 1],
    ['id_trabajador' => 10, 'puesto' => 1, 'porcentaje_cumplimiento' => 96.5, 'puntos_kpi_periodo' => 300, 'kpis_aprobados' => 4, 'nombre_completo' => 'Ana Pérez', 'codigo_trabajador' => 'COL010', 'id_cargo' => 3, 'id_agencia' => 1],
    ['id_trabajador' => 11, 'puesto' => 2, 'porcentaje_cumplimiento' => 91.0, 'puntos_kpi_periodo' => 250, 'kpis_aprobados' => 3, 'nombre_completo' => 'Luis Soto', 'codigo_trabajador' => 'COL011', 'id_cargo' => 4, 'id_agencia' => 1],
    ['id_trabajador' => 12, 'puesto' => 3, 'porcentaje_cumplimiento' => 88.0, 'puntos_kpi_periodo' => 220, 'kpis_aprobados' => 3, 'nombre_completo' => 'Carla Díaz', 'codigo_trabajador' => 'COL012', 'id_cargo' => 4, 'id_agencia' => 2],
    ['id_trabajador' => 13, 'puesto' => 1, 'porcentaje_cumplimiento' => 99.0, 'puntos_kpi_periodo' => 400, 'kpis_aprobados' => 5, 'nombre_completo' => 'Mario Cruz', 'codigo_trabajador' => 'COL013', 'id_cargo' => 5, 'id_agencia' => 2],
];

// 1. Period formatting
assertSame('Noviembre 2026', RewardNotificationService::formatPeriodEs('2026-11'), 'Formats YYYY-MM in Spanish');
assertSame('Enero 2027', RewardNotificationService::formatPeriodEs('2027-01'), 'Formats January in Spanish');

// 2. General 1st place + Admin & Inactive exclusion
$planGeneral = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $ranking, [[
    'id_premio' => 101,
    'titulo' => 'Bono Top 1 General',
    'modalidad_obtencion' => 'RANKING_POSICION',
    'destino_tipo' => 'GENERAL',
    'destinatarios' => [],
    'stock_ilimitado' => 1,
    'stock_disponible' => 0,
    'cupos_premiacion' => 1,
    'regla_premiacion' => ['posiciones' => [1], 'alcance_ranking' => 'GENERAL'],
]], $workersMap, $adminWorkers);
assertSame(0, count($planGeneral['conflictos']), 'General 1st place has no conflicts');
assertSame(1, count($planGeneral['candidatos']), 'General 1st place picks only 1 eligible active non-admin winner');
assertSame(10, $planGeneral['candidatos'][0]['id_trabajador'], 'Admins (id 1 & 2) and inactive (id 13) excluded; worker 10 wins');
assertSame(1, $planGeneral['candidatos'][0]['puesto_definitivo'], 'Winner has definitive rank #1');
assertSame('cierre:2026-10:premio:101:trab:10:pos:1', $planGeneral['candidatos'][0]['evento_clave'], 'Deterministic idempotent event key');
assertSame('Bono Top 1 General', $planGeneral['candidatos'][0]['premio_snapshot']['titulo'], 'Immutable prize snapshot recorded');

// 3. By Cargo / Area with GRUPO scope (worker 11 is #2 general, #1 in cargo 4!)
$planCargoGroup = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $ranking, [[
    'id_premio' => 102,
    'titulo' => 'Líder de Área 4',
    'modalidad_obtencion' => 'RANKING_POSICION',
    'destino_tipo' => 'CARGOS',
    'destinatarios' => [4],
    'stock_ilimitado' => 0,
    'stock_disponible' => 1,
    'cupos_premiacion' => 1,
    'regla_premiacion' => ['posiciones' => [1], 'alcance_ranking' => 'GRUPO'],
]], $workersMap, $adminWorkers);
assertSame(0, count($planCargoGroup['conflictos']), 'Cargo group 1st place has no conflicts');
assertSame(1, count($planCargoGroup['candidatos']), 'Cargo group picks 1 winner');
assertSame(11, $planCargoGroup['candidatos'][0]['id_trabajador'], 'Worker 11 wins 1st place inside cargo 4 group');
assertSame('GRUPO', $planCargoGroup['candidatos'][0]['alcance_ranking'], 'Scope recorded as GRUPO');

// 4. By Agency with GRUPO scope (worker 12 is #1 in agency 2!)
$planAgency = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $ranking, [[
    'id_premio' => 103,
    'titulo' => 'Top Agencia 2',
    'modalidad_obtencion' => 'RANKING_POSICION',
    'destino_tipo' => 'AGENCIAS',
    'destinatarios' => [2],
    'stock_ilimitado' => 1,
    'stock_disponible' => 0,
    'cupos_premiacion' => 1,
    'regla_premiacion' => ['posiciones' => [1], 'alcance_ranking' => 'GRUPO'],
]], $workersMap, $adminWorkers);
assertSame(1, count($planAgency['candidatos']), 'Agency 2 picks 1 active winner (inactive worker 13 excluded)');
assertSame(12, $planAgency['candidatos'][0]['id_trabajador'], 'Worker 12 wins Top Agencia 2');

// 5. Personalized target automatically marks award private (es_privado = true)
$planPersonal = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $ranking, [[
    'id_premio' => 104,
    'titulo' => 'Meta Personal Especial',
    'modalidad_obtencion' => 'CUMPLIMIENTO_METAS',
    'destino_tipo' => 'PERSONAS',
    'destinatarios' => [11],
    'stock_ilimitado' => 1,
    'stock_disponible' => 0,
    'cupos_premiacion' => null,
    'regla_premiacion' => ['min_porcentaje' => 90, 'min_kpis_aprobados' => 3],
]], $workersMap, $adminWorkers);
assertSame(1, count($planPersonal['candidatos']), 'Personalized goal prize matches target worker');
assertSame(true, $planPersonal['candidatos'][0]['es_privado'], 'Personalized prize sets es_privado = true');
assertSame(null, $planPersonal['candidatos'][0]['puesto_definitivo'], 'Goal-based prize NEVER sets ranking position');

// 6. Tie exceeding available slots BLOCKS close (never arbitrary ID/name tie-breaking!)
$tiedRanking = [
    ['id_trabajador' => 10, 'puesto' => 1, 'porcentaje_cumplimiento' => 95.0, 'puntos_kpi_periodo' => 300, 'kpis_aprobados' => 4, 'nombre_completo' => 'Ana Pérez', 'codigo_trabajador' => 'COL010', 'id_cargo' => 3, 'id_agencia' => 1],
    ['id_trabajador' => 11, 'puesto' => 1, 'porcentaje_cumplimiento' => 95.0, 'puntos_kpi_periodo' => 80, 'kpis_aprobados' => 4, 'nombre_completo' => 'Luis Soto', 'codigo_trabajador' => 'COL011', 'id_cargo' => 4, 'id_agencia' => 1],
];
$tiePrize = [[
    'id_premio' => 201,
    'titulo' => 'Trofeo Único 1er Puesto',
    'modalidad_obtencion' => 'RANKING_POSICION',
    'destino_tipo' => 'GENERAL',
    'destinatarios' => [],
    'stock_ilimitado' => 0,
    'stock_disponible' => 1,
    'cupos_premiacion' => 1,
    'regla_premiacion' => ['posiciones' => [1], 'alcance_ranking' => 'GENERAL'],
]];
$planTieBlocked = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $tiedRanking, $tiePrize, $workersMap, $adminWorkers);
assertSame(0, count($planTieBlocked['candidatos']), 'Unresolved tie produces 0 auto-selected winners');
assertSame(1, count($planTieBlocked['conflictos']), 'Unresolved tie produces CONFLICTO_EMPATE');
assertSame('CONFLICTO_EMPATE', $planTieBlocked['conflictos'][0]['tipo'], 'Conflict type is CONFLICTO_EMPATE');
assertSame(2, count($planTieBlocked['conflictos'][0]['candidatos_empatados']), 'Equal percentages tie even when weekly and daily raw points differ');

// 7. Invalid tie resolution (justification too short) still blocks
$planBadRes = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $tiedRanking, $tiePrize, $workersMap, $adminWorkers, [[
    'id_premio' => 201,
    'ganadores_elegidos' => [11],
    'justificacion' => 'corto',
]]);
assertSame(1, count($planBadRes['conflictos']), 'Too-short tie justification is rejected');

// 8. Valid documented tie resolution succeeds and records audit metadata
$planGoodRes = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $tiedRanking, $tiePrize, $workersMap, $adminWorkers, [[
    'id_premio' => 201,
    'ganadores_elegidos' => [11],
    'justificacion' => 'Desempate aprobado por gerencia según entregas anticipadas documentadas.',
]]);
assertSame(0, count($planGoodRes['conflictos']), 'Documented tie resolution clears conflicts');
assertSame(1, count($planGoodRes['candidatos']), 'Documented tie resolution selects authorized winner');
assertSame(11, $planGoodRes['candidatos'][0]['id_trabajador'], 'Chosen tied winner is worker 11');
assertTrue(is_array($planGoodRes['candidatos'][0]['resolucion_empate']), 'Tie resolution metadata attached for audit');

// 9. Zero stock blocks cleanly with CONFLICTO_STOCK
$planNoStock = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $ranking, [[
    'id_premio' => 202,
    'titulo' => 'Premio Sin Stock',
    'modalidad_obtencion' => 'RANKING_POSICION',
    'destino_tipo' => 'GENERAL',
    'destinatarios' => [],
    'stock_ilimitado' => 0,
    'stock_disponible' => 0,
    'cupos_premiacion' => 1,
    'regla_premiacion' => ['posiciones' => [1], 'alcance_ranking' => 'GENERAL'],
]], $workersMap, $adminWorkers);
assertSame(1, count($planNoStock['conflictos']), 'Zero stock produces conflict');
assertSame('CONFLICTO_STOCK', $planNoStock['conflictos'][0]['tipo'], 'Conflict type is CONFLICTO_STOCK');

// 10. Non-automatic modalities (CANJE_PUNTOS, RECONOCIMIENTO_DIRECTO) never auto-assigned at close
$planIgnored = MonthlyAwardEngine::evaluateAwardsPlan('2026-10', $ranking, [
    ['id_premio' => 301, 'titulo' => 'Canje', 'modalidad_obtencion' => 'CANJE_PUNTOS', 'destino_tipo' => 'GENERAL', 'stock_ilimitado' => 1],
    ['id_premio' => 302, 'titulo' => 'Directo', 'modalidad_obtencion' => 'RECONOCIMIENTO_DIRECTO', 'destino_tipo' => 'GENERAL', 'stock_ilimitado' => 1],
], $workersMap, $adminWorkers);
assertSame(0, count($planIgnored['candidatos']), 'Point redemption and direct recognition never auto-assigned at monthly close');
assertSame(0, count($planIgnored['conflictos']), 'No conflicts from non-automatic modalities');

echo "\nSUMMARY: {$passed} passed, {$failed} failed\n";
exit($failed > 0 ? 1 : 0);
