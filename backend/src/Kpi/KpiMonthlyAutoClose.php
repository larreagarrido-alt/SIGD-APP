<?php
declare(strict_types=1);
namespace WebSitePlus\Kpi;

use PDO;
use Throwable;
use WebSitePlus\Core\Database;

/** Archives finished KPI months when all received team reports have been resolved. */
final class KpiMonthlyAutoClose
{
    public static function run(): void
    {
        $db=Database::getConnection();
        $months=$db->prepare('SELECT DISTINCT DATE_FORMAT(e.fecha_limite,"%Y-%m") AS month_key
            FROM wp_kpi_evaluaciones e
            LEFT JOIN wp_ranking_cierres c ON c.periodo_clave=DATE_FORMAT(e.fecha_limite,"%Y-%m")
            WHERE e.fecha_limite>=? AND e.fecha_limite<? AND c.id_cierre IS NULL
            ORDER BY month_key ASC LIMIT 12');
        $months->execute([KpiOfficialScore::LAUNCH_DATE.' 00:00:00', date('Y-m-01 00:00:00')]);
        foreach ($months->fetchAll(PDO::FETCH_COLUMN) as $month) {
            try { self::closeIfReady((string)$month); }
            catch (Throwable $error) {
                // Ranking reads must remain available if archiving encounters a server problem.
                error_log('SIGD monthly ranking close failed: '.get_class($error));
            }
        }
    }

    private static function closeIfReady(string $month): void
    {
        // Delegates to MonthlyAwardEngine: skips automatically if there are pending evaluations,
        // unreviewed reports, or unresolved tie/stock conflicts requiring explicit admin decision.
        \WebSitePlus\Services\MonthlyAwardEngine::tryAutoClose($month);
    }
}
