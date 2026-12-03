<?php
declare(strict_types=1);
namespace WebSitePlus\Kpi;

/** Official Community Manager sheet: eight weekly quantities from six daily rows. */
final class CommunityManagerScore
{
    public const INDICATORS = [
        'cuentas', 'publicaciones', 'cronogramas', 'copys',
        'guiones', 'campanas_ads', 'coordinacion', 'calidad',
    ];

    private const ACTIVITY_INDEX = [0, 9, 3, 1, 2, 5, 6, 8];
    // The six-day activity plan is used only to prorate approved leave/holidays.
    private const DAILY_TARGETS = [
        [2, 5, 1, 5, 5, 0, 0, 1],
        [2, 0, 0, 0, 0, 2, 1, 1],
        [2, 5, 1, 10, 10, 0, 0, 1],
        [2, 0, 0, 0, 0, 0, 1, 1],
        [2, 5, 1, 5, 5, 0, 0, 1],
        [2, 5, 0, 0, 0, 2, 1, 1],
    ];

    public static function percentage(array $payload, array $coverage, array $goals): ?float
    {
        if (count($goals) !== 8 || !isset($payload['indicators']) || !is_array($payload['indicators'])) return null;
        $eligible = self::eligibleDates($coverage);
        if (!$eligible) return null;
        $registered = [];
        foreach (($payload['days'] ?? []) as $row) {
            if (!is_array($row) || empty($row['registered'])) continue;
            $date = self::date((string)($row['date'] ?? ''));
            if ($date !== null && isset($eligible[$date])) $registered[$date] = true;
        }
        if (!$registered) return null;

        $sum = 0.0;
        $count = 0;
        foreach (self::INDICATORS as $index => $key) {
            $row = $payload['indicators'][$key] ?? null;
            if (!is_array($row)) return null;
            $submittedPlan = $row['planned'] ?? null;
            $completed = self::completedFromDays($payload, $registered, $index);
            if (!is_int($submittedPlan) || $submittedPlan < 0 || $submittedPlan > 100000 || $completed === null) return null;
            $planned = (int)$goals[$index];
            if ($planned < 1 || $planned > 100000) return null;
            $effective = self::effectiveGoal($planned, $eligible, $index);
            if ($effective <= 0.0) continue; // No scheduled work for this indicator on eligible days.
            $count++;
            $sum += min(100.0, $completed / $effective * 100.0);
        }
        if ($count === 0) return null;
        // Daily reporting is mandatory, but missing days cannot penalize the
        // quantity twice. It caps the week instead of multiplying every KPI.
        $attendanceCap = min(100.0, count($registered) / count($eligible) * 100.0);
        return round(min(100.0, $sum / $count, $attendanceCap), 2);
    }

    private static function effectiveGoal(int $weeklyGoal, array $eligible, int $index): float
    {
        $weeklyPlanned = 0;
        foreach (self::DAILY_TARGETS as $row) $weeklyPlanned += $row[$index];
        if ($weeklyPlanned <= 0) return 0.0;
        $eligiblePlanned = 0;
        foreach ($eligible as $date => $_) {
            $weekday = (int)(new \DateTimeImmutable($date))->format('N') - 1;
            if ($weekday >= 0 && $weekday < 6) $eligiblePlanned += self::DAILY_TARGETS[$weekday][$index];
        }
        return $weeklyGoal * $eligiblePlanned / $weeklyPlanned;
    }

    public static function weeklySummary(array $payload, array $coverage, array $goals): array
    {
        $eligible = self::eligibleDates($coverage);
        $registered = 0;
        foreach (($payload['days'] ?? []) as $row) {
            if (!is_array($row) || empty($row['registered'])) continue;
            $date = self::date((string)($row['date'] ?? ''));
            if ($date !== null && isset($eligible[$date])) $registered++;
        }
        $pct = self::percentage($payload, $coverage, $goals);
        return ['has_data' => $pct !== null, 'realizado' => min($registered, count($eligible)),
            'meta_semanal' => count($eligible), 'porcentaje' => $pct ?? 0.0];
    }

    private static function eligibleDates(array $coverage): array
    {
        $dates = [];
        foreach (($coverage['dias'] ?? []) as $day) {
            if (!is_array($day) || (int)($day['turnos_exigibles'] ?? 0) <= 0) continue;
            $date = self::date((string)($day['fecha'] ?? ''));
            if ($date !== null) $dates[$date] = true;
        }
        return $dates;
    }

    /** Confirmed daily quantities are the only source for each numerator. */
    private static function completedFromDays(array $payload, array $registered, int $index): ?float
    {
        $field = self::ACTIVITY_INDEX[$index] ?? null;
        if ($field === null) return null;
        $total = 0;
        $seen = [];
        foreach (($payload['days'] ?? []) as $row) {
            if (!is_array($row) || empty($row['registered'])) continue;
            $date = self::date((string)($row['date'] ?? ''));
            if ($date === null || !isset($registered[$date])) continue;
            if (isset($seen[$date])) return null;
            $seen[$date] = true;
            $counts = $row['counts'] ?? null;
            if (!is_array($counts) || !array_is_list($counts)
                || !in_array(count($counts), [9, 10], true)) return null;
            if (count($counts) === 9) $counts[] = 0; // queued draft from the previous APK
            $number = $counts[$field];
            if (!is_int($number) || $number < 0 || $number > 100000) return null;
            $total += $number;
        }
        return $total <= 100000 ? (float)$total : null;
    }

    private static function date(string $raw): ?string
    {
        if (preg_match('/^(20\d{2})-(\d{2})-(\d{2})$/D', $raw, $m)) {
            $iso = $raw;
        } elseif (preg_match('/^(\d{2})\/(\d{2})\/(20\d{2})$/D', $raw, $m)) {
            $iso = $m[3].'-'.$m[2].'-'.$m[1];
        } else return null;
        $parsed = \DateTimeImmutable::createFromFormat('!Y-m-d', $iso);
        return $parsed && $parsed->format('Y-m-d') === $iso ? $iso : null;
    }
}
