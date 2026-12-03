<?php
declare(strict_types=1);
namespace WebSitePlus\Kpi;

use PDO;
use WebSitePlus\Core\HttpException;

/** Numeric scoring goals, separate from the text and artwork of each sheet. */
final class KpiOfficialGoals
{
    private const ROLES = [
        'ADMINISTRADOR'            => ['ADMINISTRACION',   [4, 5, 4, 5, 4, 2]],
        'ASISTENTE_ADMINISTRATIVO' => ['ASISTENCIA_ADMIN', [23, 11, 11, 9, 14, 4]],
        'CONTADOR'                 => ['CONTABILIDAD',     [45, 17, 24, 12, 8, 12]],
        'COMMUNITY_MANAGER'        => ['COMMUNITY_MANAGER', [12, 20, 3, 20, 20, 4, 3, 6]],
        'COMMUNITY_LEGACY'         => ['COMMUNITY',        [11, 14, 13, 12, 9, 6]],
        'FOTOGRAFO'                => ['FOTOGRAFIA',       [3, 3, 3, 3, 3, 2]],
        'TRAFFICKER_DIGITAL'       => ['TRAFFICKER',       [2, 2, 2, 2, 2, 1]],
        'VIDEOGRAFO'               => ['VIDEO',            [1, 2, 2, 2, 2, 1]],
        'DISENADOR_GRAFICO'        => ['DISENADOR',        [25]],
        'DISENADOR_GRAFICO_SENIOR' => ['DISENADOR_SENIOR', [24]],
        'ASESOR_DE_VENTAS'         => ['VENTAS',           [100, 60, 30, 50, 15, 3]],
        'PROGRAMADOR_JUNIOR'       => ['PROGRAMACION',     [1, 4, 4, 1, 1, 4]],
        'DISENADOR_GRAFICO_JUNIOR' => ['DISENADOR_JUNIOR', [4, 2, 2, 1]],
        'GERENTE_GENERAL'          => ['GERENCIA',         [3, 2, 4, 2, 3, 1]],
    ];

    /** Legacy single-element lengths still accepted when reading historical revisions. */
    private const LEGACY_LENGTHS = [
        'GERENCIA' => [1, 6],
        'VIDEO'    => [1, 6],
    ];

    public static function defaults(string $type): array
    {
        foreach (self::ROLES as [$mapped, $goals]) {
            if ($mapped === $type) {
                return $goals;
            }
        }
        return [];
    }

    /** Validate every numeric configuration before the template revision is published. */
    public static function extract(array $state): array
    {
        $result = [];
        foreach ($state as $key => $value) {
            if (!is_string($key) || !str_ends_with($key, '_official_goals_json')) continue;
            if (!preg_match('/^sem_([A-Z_]+)_official_goals_json$/D', $key, $match)
                || !isset(self::ROLES[$match[1]])) {
                throw new HttpException('Cargo de meta KPI invalido', 422, 'VALIDATION_FAILED');
            }
            $goals = json_decode((string)$value, true);
            $mapped = self::ROLES[$match[1]][0];
            $expected = self::ROLES[$match[1]][1];
            // Old templates used six daily counts or eight percentage thresholds.
            if ($mapped === 'COMMUNITY_MANAGER' && is_array($goals)
                && (count($goals) === 6 || $goals === [100,95,100,90,95,100,95,100])) {
                $goals = $expected;
            }
            $validLengths = self::LEGACY_LENGTHS[$mapped] ?? [count($expected)];
            if (!is_array($goals) || !array_is_list($goals) || !in_array(count($goals), $validLengths, true)) {
                throw new HttpException('Lista de metas KPI incompleta', 422, 'VALIDATION_FAILED');
            }
            foreach ($goals as $goal) {
                if (!is_int($goal) || $goal < 1 || $goal > 100000) {
                    throw new HttpException('Meta KPI fuera de rango', 422, 'VALIDATION_FAILED');
                }
            }
            $result[$mapped] = $goals;
        }
        return $result;
    }

    public static function forReport(PDO $db, string $type, ?int $revision): array
    {
        $defaults = self::defaults($type);
        if ($revision === null || $revision === 0 || !$defaults) return $defaults;
        $st = $db->prepare('SELECT metas_json FROM wp_kpi_metas_versiones WHERE revision=?');
        $st->execute([$revision]);
        $json = $st->fetchColumn();
        if (!is_string($json)) throw new HttpException('Revision de metas KPI no disponible', 409, 'GOALS_REVISION_MISSING');
        $all = json_decode($json, true);
        $goals = is_array($all) ? ($all[$type] ?? null) : null;
        $validLengths = self::LEGACY_LENGTHS[$type] ?? [count($defaults)];
        if ($type === 'PROGRAMACION' && $goals === [1, 2, 2, 1, 1, 2]) return $defaults;
        if ($type === 'ADMINISTRACION' && $goals === [4, 4, 4, 4, 4, 2]) return $defaults;
        if ($type === 'COMMUNITY_MANAGER' && (is_array($goals) && count($goals) === 6
            || $goals === [100,95,100,90,95,100,95,100])) return $defaults;
        return is_array($goals) && array_is_list($goals) && in_array(count($goals), $validLengths, true)
            ? $goals : $defaults;
    }
}
