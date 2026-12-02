<?php
declare(strict_types=1);

// Runs only inside integration.php's owned, isolated MariaDB laboratory.
$repairName='audit'.$suffix.'_repair_test';
$admin->exec("CREATE DATABASE `$repairName` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
$repair=new PDO('mysql:host=127.0.0.1;port='.$testPort.';dbname='.$repairName.';charset=utf8mb4',
    getenv('WSP_TEST_ADMIN') ?: 'root', getenv('WSP_TEST_PASSWORD') ?: '',
    [PDO::ATTR_ERRMODE=>PDO::ERRMODE_EXCEPTION]);
$repair->exec('CREATE TABLE wp_kpi_formularios_detalle (
    id_detalle BIGINT PRIMARY KEY,id_trabajador INT,id_cargo INT,
    tipo_formulario VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin,
    registro_uid VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin,
    payload_json LONGTEXT,payload_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin)');
$repair->exec('CREATE TABLE wp_kpi_reporte_evaluaciones (id_detalle BIGINT PRIMARY KEY)');
$repair->exec('CREATE TABLE wp_permisos (id_permiso INT PRIMARY KEY,codigo VARCHAR(80) UNIQUE)');
$repair->exec('CREATE TABLE wp_rol_permisos (id_rol INT,id_permiso INT,
    alcance ENUM("PROPIO","EQUIPO","AGENCIA","TODOS"),PRIMARY KEY(id_rol,id_permiso))');
$repair->exec('CREATE TABLE wp_configuracion (clave VARCHAR(80) PRIMARY KEY,valor VARCHAR(80))');
$repair->exec("INSERT INTO wp_permisos VALUES (1,'ranking.ver')");
$repair->exec("INSERT INTO wp_configuracion VALUES ('ranking_visibilidad','EMPRESA')");
$before=json_encode(['fecha'=>'02 / 12 / 2026','turno'=>null],JSON_UNESCAPED_UNICODE);
$seed=$repair->prepare('INSERT INTO wp_kpi_formularios_detalle VALUES (15,12,6,\'PROGRAMACION\',?,?,?)');
$seed->execute(['8d6537d7-df8f-31aa-8378-3d5848eb385f',$before,hash('sha256',$before)]);
$sql=file_get_contents(dirname(__DIR__,2).'/database/proposals/REPARAR_FICHA_15_Y_RANKING_2026-12-02.sql');
$runRepair=static function() use ($repair,$sql):array {
    $result=[];
    foreach (WebSitePlus\Core\SqlScript::statements($sql) as $statement) {
        if (str_starts_with($statement,'SELECT @ficha_corregida'))
            $result=$repair->query($statement)->fetch(PDO::FETCH_ASSOC);
        else $repair->exec($statement);
    }
    return $result;
};
$first=$runRepair();
check((int)$first['ficha_corregida']===1 && (int)$first['permisos_agregados']===2
    && (int)$first['roles_con_ranking_empresa']===2
    && str_contains($first['turno_ficha'],'Mañana'),
    'production repair fixes only confirmed morning form and missing ranking grants');
$row=$repair->query('SELECT payload_json,payload_sha256 FROM wp_kpi_formularios_detalle WHERE id_detalle=15')->fetch(PDO::FETCH_ASSOC);
check(hash('sha256',$row['payload_json'])===$row['payload_sha256'],
    'production repair keeps form payload hash consistent');
$again=$runRepair();
check((int)$again['ficha_corregida']===0 && (int)$again['permisos_agregados']===0,
    'production repair is idempotent');
$repair->prepare('UPDATE wp_kpi_formularios_detalle SET payload_json=?,payload_sha256=? WHERE id_detalle=15')
    ->execute([$before,hash('sha256',$before)]);
$repair->exec('INSERT INTO wp_kpi_reporte_evaluaciones VALUES (15)');
$linked=$runRepair();
check((int)$linked['ficha_corregida']===0,
    'production repair refuses to alter a form already linked to an evaluation');
