<?php
declare(strict_types=1);

// Run from a private cPanel cron. This is never an HTTP endpoint.
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
if (!is_file(dirname(__DIR__).'/config/config.php')) {
    fwrite(STDERR,"No se encontró la configuración privada del backend.\n");
    exit(1);
}
require dirname(__DIR__).'/src/Core/Autoloader.php';
\WebSitePlus\Core\Autoloader::register();

try {
    \WebSitePlus\Core\Config::load(dirname(__DIR__).'/config/config.php');
    date_default_timezone_set('America/Lima');
    $due=\WebSitePlus\Controllers\PremiosPublicacionesController::dispatchScheduled();
    echo json_encode(['premios_vigentes_revisados'=>$due],JSON_THROW_ON_ERROR).PHP_EOL;
} catch (Throwable $error) {
    fwrite(STDERR,"No se pudieron actualizar los avisos de premios.\n");
    exit(1);
}
