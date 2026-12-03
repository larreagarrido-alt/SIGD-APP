<?php
declare(strict_types=1);
namespace WebSitePlus\Kpi;

/** Monthly competition score: every required day has the same denominator. */
final class MonthlyRankingScore
{
    public static function window(string $month, string $period): array
    {
        $first = new \DateTimeImmutable($month . '-01');
        $last = $first->modify('last day of this month');
        if ($period !== 'SEMANAL') return [$first->format('Y-m-d'), $last->format('Y-m-d')];
        $monday = $first->modify('-' . ((int)$first->format('N') - 1) . ' days');
        $sunday = $last->modify('+' . (7 - (int)$last->format('N')) . ' days');
        if ($sunday > $last) $sunday = $sunday->modify('-7 days');
        return [$monday->format('Y-m-d'), $sunday->format('Y-m-d')];
    }

    /** Only elapsed daily deadlines or completed weekly deadlines enter a live score. */
    public static function liveWindow(string $month, string $period, string $today): ?array
    {
        [$start, $end] = self::window($month, $period === 'MIXTO' ? 'SEMANAL' : $period);
        $start = max($start, KpiOfficialScore::LAUNCH_DATE);
        $yesterday = (new \DateTimeImmutable($today))->modify('-1 day');
        if ($period === 'SEMANAL' || $period === 'MIXTO') {
            $yesterday = $yesterday->modify('-' . ((int)$yesterday->format('N') % 7) . ' days');
        }
        $end = min($end, $yesterday->format('Y-m-d'));
        return $start <= $end ? [$start, $end] : null;
    }

    /** Approved evaluations cover their scheduled dates; all other eligible dates score zero. */
    public static function calculate(array $evaluations, array $coverage): array
    {
        $eligible = [];
        foreach (($coverage['dias'] ?? []) as $day) {
            if (!is_array($day) || (int)($day['turnos_exigibles'] ?? 0) <= 0) continue;
            $date = (string)($day['fecha'] ?? '');
            if ($date >= KpiOfficialScore::LAUNCH_DATE) $eligible[$date] = true;
        }
        if (!$eligible) return ['porcentaje' => null, 'dias_exigibles' => 0, 'dias_aprobados' => 0];
        $byDay = [];
        foreach ($evaluations as $evaluation) {
            if (!is_array($evaluation) || !isset($evaluation['fecha_limite'])) continue;
            $end = substr((string)$evaluation['fecha_limite'], 0, 10);
            $when = \DateTimeImmutable::createFromFormat('!Y-m-d', $end);
            if (!$when || $when->format('Y-m-d') !== $end) continue;
            $period = (string)($evaluation['periodo_tipo'] ?? '');
            $from = match ($period) {
                'DIARIO' => $when,
                'SEMANAL' => $when->modify('-' . ((int)$when->format('N') - 1) . ' days'),
                'MENSUAL' => $when->modify('first day of this month'),
                default => null,
            };
            if ($from === null) continue;
            $pct = max(0.0, min(100.0, (float)($evaluation['porcentaje_cumplimiento'] ?? 0)));
            $weight = (float)($evaluation['peso_snapshot'] ?? 0);
            if ($weight <= 0) continue;
            for ($date = $from; $date <= $when; $date = $date->modify('+1 day')) {
                $key = $date->format('Y-m-d');
                if (!isset($eligible[$key])) continue;
                $byDay[$key] ??= ['weighted' => 0.0, 'weight' => 0.0];
                $byDay[$key]['weighted'] += $pct * $weight;
                $byDay[$key]['weight'] += $weight;
            }
        }
        $sum = 0.0;
        foreach ($byDay as $value) $sum += $value['weighted'] / $value['weight'];
        return ['porcentaje' => round($sum / count($eligible), 2),
            'dias_exigibles' => count($eligible), 'dias_aprobados' => count($byDay)];
    }
}
