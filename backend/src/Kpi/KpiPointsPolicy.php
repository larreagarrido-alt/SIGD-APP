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
    public static function forApprovedPeriod(float $percentage, string $period, array $coverage,
                                             ?int $submittedDays = null): int
    {
        $base = self::forPercentage($percentage);
        if ($base === 0 || !in_array($period, ['SEMANAL', 'MENSUAL'], true)) return $base;
        $dates = [];
        foreach (($coverage['dias'] ?? []) as $day) {
            if (!is_array($day) || (int)($day['turnos_exigibles'] ?? 0) <= 0) continue;
            $date = (string)($day['fecha'] ?? '');
            if (preg_match('/^20\d{2}-\d{2}-\d{2}$/D', $date)
                && $date >= KpiOfficialScore::LAUNCH_DATE) $dates[$date] = true;
        }
        if (!$dates) throw new \InvalidArgumentException('Missing eligible KPI days');
        $days = count($dates);
        // Do not award points for days without a confirmed form. A full week
        // at 90% still uses the same 20-point tier as six 90% daily forms.
        return min($base * $days, 20 * max(0, min($days, $submittedDays ?? $days)));
    }

    /** Count unique required dates present in immutable, linked report snapshots. */
    public static function submittedDaysFromReports(array $reports, array $coverage): int
    {
        $eligible = [];
        foreach (($coverage['dias'] ?? []) as $day) {
            if (is_array($day) && (int)($day['turnos_exigibles'] ?? 0) > 0
                && (string)($day['fecha'] ?? '') >= KpiOfficialScore::LAUNCH_DATE)
                $eligible[(string)$day['fecha']] = true;
        }
        $submitted = [];
        foreach ($reports as $report) {
            if (!is_array($report)) continue;
            $type = (string)($report['tipo_formulario'] ?? '');
            $payload = $report['payload'] ?? null;
            if (!is_array($payload)) continue;
            foreach (KpiFormCompletion::units($type, $payload) as $unit => $_) {
                $date = substr((string)$unit, 0, 10);
                if (isset($eligible[$date])) $submitted[$date] = true;
            }
        }
        return count($submitted);
    }
}
