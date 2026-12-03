<?php
declare(strict_types=1);
namespace WebSitePlus\Kpi;

/** Official Community Manager sheet: eight percentages, six daily activity rows. */
final class CommunityManagerScore
{
    public const INDICATORS = [
        'cuentas', 'copys_guiones', 'cronogramas', 'interacciones',
        'campanas_ads', 'calidad', 'coordinacion', 'reportes',
    ];

    /** Monthly calendars and per-campaign ADS can be inapplicable in a given week. */
    private const OPTIONAL_WHEN_UNPLANNED = [2, 4];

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
            $planned = $row['planned'] ?? null;
            $completed = self::completedFromDays($payload, $registered, $index);
            if (!is_int($planned) || $planned < 0 || $planned > 100000 || $completed === null) return null;
            if ($planned === 0 && in_array($index, self::OPTIONAL_WHEN_UNPLANNED, true)) continue;
            $count++;
            if ($planned === 0) continue;
            $threshold = (int)$goals[$index];
            if ($threshold < 1 || $threshold > 100) return null;
            // A finished item without traceable evidence is not confirmed production.
            $evidence = trim((string)($row['evidence'] ?? ''));
            if ($completed > 0 && mb_strlen($evidence) < 5) continue;
            $actualPct = min(100.0, $completed / $planned * 100.0);
            $sum += min(100.0, $actualPct / $threshold * 100.0);
        }
        if ($count === 0) return null;
        // Unsubmitted scheduled days remain 0%; one day cannot earn a full week.
        return round(min(100.0, $sum / $count * count($registered) / count($eligible)), 2);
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
    private static function completedFromDays(array $payload, array $registered, int $index): ?int
    {
        if ($index === 7) {
            $saturday = false;
            foreach (($payload['days'] ?? []) as $row) {
                if (!is_array($row) || empty($row['registered'])) continue;
                $date = self::date((string)($row['date'] ?? ''));
                if ($date !== null && isset($registered[$date]) && (int)date('N', strtotime($date)) === 6)
                    $saturday = true;
            }
            return $saturday && trim((string)($payload['achievements'] ?? '')) !== ''
                && trim((string)($payload['actionPlan'] ?? '')) !== '' ? 1 : 0;
        }
        $fields = match ($index) {
            0 => [0], 1 => [1,2], 2 => [3], 3 => [4],
            4 => [5], 5 => [8], 6 => [6,7], default => [],
        };
        $total = 0;
        $seen = [];
        foreach (($payload['days'] ?? []) as $row) {
            if (!is_array($row) || empty($row['registered'])) continue;
            $date = self::date((string)($row['date'] ?? ''));
            if ($date === null || !isset($registered[$date])) continue;
            if (isset($seen[$date])) return null;
            $seen[$date] = true;
            $counts = $row['counts'] ?? null;
            if (!is_array($counts) || !array_is_list($counts) || count($counts) !== 9) return null;
            foreach ($fields as $field) {
                $number = $counts[$field];
                if (!is_int($number) || $number < 0 || $number > 100000) return null;
                $total += $number;
            }
        }
        return $total <= 100000 ? $total : null;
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
