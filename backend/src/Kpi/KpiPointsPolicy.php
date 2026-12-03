<?php
declare(strict_types=1);

namespace WebSitePlus\Kpi;

/** Approved shared points scale for a valid KPI evaluation. */
final class KpiPointsPolicy
{
    public static function forPercentage(float $percentage): int
    {
        if (!is_finite($percentage) || $percentage < 0) {
            throw new \InvalidArgumentException('Invalid KPI percentage');
        }
        return match (true) {
            $percentage <= 0 => 0,
            $percentage >= 90 => 20,
            $percentage >= 80 => 17,
            $percentage >= 60 => 14,
            $percentage >= 40 => 12,
            default => 10,
        };
    }

    /** Equal earning opportunity per required workday, independent of review frequency. */
    public static function forApprovedPeriod(float $percentage, string $period, array $coverage): int
    {
        $base = self::forPercentage($percentage);
        if ($base === 0 || !in_array($period, ['SEMANAL', 'MENSUAL'], true)) return $base;
        $dates = [];
        foreach (($coverage['dias'] ?? []) as $day) {
            if (!is_array($day) || (int)($day['turnos_exigibles'] ?? 0) <= 0) continue;
            $date = (string)($day['fecha'] ?? '');
            if (preg_match('/^20\d{2}-\d{2}-\d{2}$/D', $date)) $dates[$date] = true;
        }
        if (!$dates) throw new \InvalidArgumentException('Missing eligible KPI days');
        $days = count($dates);
        // Weekly percentage already reflects unfulfilled required days. Never
        // credit more than its proportional share of the 20-point daily cap.
        return min($base * $days, (int)round(20 * $days * min(100.0, $percentage) / 100.0));
    }
}
