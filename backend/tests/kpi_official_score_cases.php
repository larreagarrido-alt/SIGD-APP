<?php
declare(strict_types=1);
require dirname(__DIR__).'/src/Kpi/KpiFormCompletion.php';
require dirname(__DIR__).'/src/Kpi/KpiFormMeasurement.php';
require dirname(__DIR__).'/src/Core/HttpException.php';
require dirname(__DIR__).'/src/Kpi/KpiOfficialGoals.php';
require dirname(__DIR__).'/src/Kpi/CommunityManagerScore.php';
require dirname(__DIR__).'/src/Kpi/KpiOfficialScore.php';
use WebSitePlus\Kpi\KpiOfficialScore as Score;
use WebSitePlus\Kpi\KpiOfficialGoals as Goals;

function checkScore(bool $ok, string $case): void {
    if (!$ok) throw new RuntimeException($case);
}
function documentedTask(string $type, string $status='Entregado'): array {
    return ['tipo'=>$type,'estado'=>$status,'proyecto'=>'SIGD',
        'descripcion'=>'Implementación revisada del módulo','horaInicio'=>'08:00','horaFin'=>'09:00'];
}
// Use a full Mon-Sat post-launch week (2026-12-07 to 2026-12-12) so launchCoverage does not mask Mon-Fri
$days=[];
for ($i=0;$i<6;$i++) $days[]=['fecha'=>date('Y-m-d',strtotime('2026-12-07 +'.$i.' days')),
    'turnos_programados'=>1,'turnos_exigibles'=>1];
$week=['dias'=>$days,'turnos_programados'=>6,'turnos_exigibles'=>6];
$daily=['dias'=>[$days[0]],'turnos_programados'=>1,'turnos_exigibles'=>1];
$program=['fecha'=>'2026-12-07','turno'=>'Mañana','actividades'=>[
    documentedTask('Desarrollo'),documentedTask('Corrección')]];
checkScore(Score::percentage('PROGRAMACION',$program,'2026-12-07',$daily)===100.0,
    'Programming uses the documented task count for the selected day');
checkScore(Score::percentage('PROGRAMACION',$program,'2026-12-07',$daily,[2,2,2,1,1,2])===100.0,
    'A published numeric goal controls the daily denominator');
$otherOnly=['fecha'=>'2026-12-07','turno'=>'Mañana','actividades'=>[
    documentedTask('Corrección')]];
checkScore(Score::percentage('PROGRAMACION',$otherOnly,'2026-12-07',$daily)===100.0
    && Score::programmerBreakdown($otherOnly,'2026-12-07',$daily,[1,1,1,1,1,1])['entregadas_tipo']===1,
    'A valid task from another category counts toward the daily numeric goal');
$wednesday=['fecha'=>'2026-12-09','turno'=>'Mañana','actividades'=>[
    documentedTask('Corrección')+['bugs'=>6],
    documentedTask('Integración / API'),
    documentedTask('Desarrollo','Pendiente'),
    documentedTask('Otro')]];
checkScore(Score::percentage('PROGRAMACION',$wednesday,'2026-12-09',
    ['dias'=>[$days[2]],'turnos_programados'=>1,'turnos_exigibles'=>1])===50.0
    && Score::programmerBreakdown($wednesday,'2026-12-09',
        ['dias'=>[$days[2]],'turnos_programados'=>1,'turnos_exigibles'=>1],
        [1,2,2,1,1,2])['entregadas_otras']===1,
    'Wednesday correction and API count as two of four tasks; bugs do not add extra points');
$emptyClaim=['fecha'=>'2026-12-09','turno'=>'Mañana','actividades'=>[
    ['tipo'=>'Mejora','estado'=>'Entregado']]];
checkScore(Score::percentage('PROGRAMACION',$emptyClaim,'2026-12-09',
    ['dias'=>[$days[2]],'turnos_programados'=>1,'turnos_exigibles'=>1])===0.0,
    'A declared delivery without project, description and hours does not score');
$pickerTime=['fecha'=>'2026-12-09','turno'=>'Mañana','actividades'=>[
    array_replace(documentedTask('Corrección'),['horaInicio'=>'08:00 am','horaFin'=>'09:00 am']),
    array_replace(documentedTask('Integración / API'),['horaInicio'=>'12:30 pm','horaFin'=>'01:30 pm'])]];
checkScore(Score::percentage('PROGRAMACION',$pickerTime,'2026-12-09',
    ['dias'=>[$days[2]],'turnos_programados'=>1,'turnos_exigibles'=>1],
    [1,4,4,1,1,4])===50.0,
    'AM/PM picker values count; two of four Wednesday tasks give 50 percent');
$fourKinds=['fecha'=>'2026-12-09','turno'=>'Mañana','actividades'=>[
    documentedTask('Corrección'), documentedTask('Mejora'),
    documentedTask('Integración / API'), documentedTask('Mantenimiento Web')]];
checkScore(Score::percentage('PROGRAMACION',$fourKinds,'2026-12-09',
    ['dias'=>[$days[2]],'turnos_programados'=>1,'turnos_exigibles'=>1],
    [1,4,4,1,1,4])===100.0,
    'Four documented delivered tasks of different types fulfill Wednesday 4/4');
$junior=['date'=>'2026-12-07','shift'=>'Mañana','biometricVerified'=>true,
    'goal'=>'PRODUCCION_AUDIOVISUAL','activities'=>[
        ['type'=>'VIDEO','status'=>'ENTREGADO'],['type'=>'VIDEO','status'=>'PENDIENTE']]];
checkScore(Score::percentage('DISENADOR_JUNIOR',$junior,'2026-12-07',$daily)===50.0,
    'One of two official videos is 50 percent');
$community=[];
foreach ([11,14,13,12,9,6] as $i=>$count) $community[]=['date'=>$days[$i]['fecha'],'registered'=>true,
    'publicacionesCount'=>$count,'interaccionesCount'=>0,'otrasActividadesCount'=>0];
checkScore(Score::percentage('COMMUNITY',['days'=>$community],'2026-12-12',$week)===100.0,
    'Community six distinct daily targets sum to 65');
$partial=$week;
for ($i=2;$i<6;$i++) $partial['dias'][$i]['turnos_exigibles']=0;
$partial['turnos_exigibles']=2;
checkScore(Score::percentage('COMMUNITY',['days'=>array_slice($community,0,2)],'2026-12-12',$partial)===100.0,
    'Approved leave removes four days from the expected Community goal');
$sales=['days'=>[['fullDateFormatted'=>'Lunes, 7 de diciembre de 2026','saved'=>true,
    'llamadas'=>100,'visitas'=>60,'cotizaciones'=>30,'seguimiento'=>50,'prospectos'=>15,'clientes'=>3]]];
checkScore(Score::percentage('VENTAS',$sales,'2026-12-12',$week)===100.0,
    'Sales uses six weekly goals, not sum of unrelated units');
checkScore(Score::percentage('VENTAS',$sales,'2026-12-12',$week,[200,60,30,50,15,3])===91.67,
    'Sales goal override changes only its own measured unit');
$weeklyCases=[
    'ADMINISTRACION'=>[[4,5,4,5,4,2],['gestionesCount','seguimientosCount','reunionesCount']],
    'ASISTENCIA_ADMIN'=>[[23,11,11,9,14,4],['gestionesCount','documentosCount','coordinacionesCount']],
    'CONTABILIDAD'=>[[45,17,24,12,8,12],['registrosCount','conciliacionesCount','comprobantesCount']],
    'FOTOGRAFIA'=>[[3,3,3,3,3,2],['sesionesCount','fotosCapturadasCount','fotosEditadasCount']],
    'TRAFFICKER'=>[[2,2,2,2,2,1],['campanasCount','ajustesCount','reportesCount']],
    'VIDEO'=>[[1,2,2,2,2,1],['videosGrabadosCount','videosEditadosCount','ajustesCorreccionesCount']],
];
$photoDay=['dias'=>[$days[0]],'turnos_programados'=>1,'turnos_exigibles'=>1];
checkScore(Score::percentage('FOTOGRAFIA',['days'=>[['date'=>'2026-12-07','registered'=>true,
    'sesionesCount'=>1,'fotosCapturadasCount'=>42,'fotosEditadasCount'=>30]]],
    '2026-12-07',$photoDay)===100.0,
    'One session, capture block and edit block meet the three activity goal');
checkScore(Score::percentage('FOTOGRAFIA',['days'=>[['date'=>'2026-12-07','registered'=>true,
    'sesionesCount'=>0,'fotosCapturadasCount'=>42,'fotosEditadasCount'=>0]]],
    '2026-12-07',$photoDay)===33.33,
    'Forty-two captured photos alone count as one activity block, not 42 activities');
foreach ($weeklyCases as $type=>[$goals,$fields]) {
    $rows=[];
    foreach ($goals as $i=>$goal) {
        $row=['date'=>$days[$i]['fecha'],'registered'=>true];
        foreach ($fields as $field) $row[$field]=0;
        $row[$fields[0]]=$goal;
        $rows[]=$row;
    }
    checkScore(Score::percentage($type,['days'=>$rows],'2026-12-12',$week)===100.0,
        $type.' calculates its own form counts against its official weekly goal');
}
// Hybrid creative roles: exact daily components yield 100%
$designerRows=[
    ['date'=>$days[0]['fecha'],'biometricVerified'=>true,'designsCompleted'=>2,'videosCompleted'=>2,'photosCompleted'=>0],
    ['date'=>$days[1]['fecha'],'biometricVerified'=>true,'designsCompleted'=>6,'videosCompleted'=>0,'photosCompleted'=>0],
    ['date'=>$days[2]['fecha'],'biometricVerified'=>true,'designsCompleted'=>2,'videosCompleted'=>2,'photosCompleted'=>0],
    ['date'=>$days[3]['fecha'],'biometricVerified'=>true,'designsCompleted'=>6,'videosCompleted'=>0,'photosCompleted'=>0],
    ['date'=>$days[4]['fecha'],'biometricVerified'=>true,'designsCompleted'=>2,'videosCompleted'=>2,'photosCompleted'=>0],
    ['date'=>$days[5]['fecha'],'biometricVerified'=>true,'designsCompleted'=>0,'videosCompleted'=>0,'photosCompleted'=>1],
];
checkScore(Score::percentage('DISENADOR',['days'=>$designerRows],'2026-12-12',$week)===100.0,
    'DISENADOR calculates hybrid component goals across all 6 days');
$seniorRows=[
    ['date'=>$days[0]['fecha'],'isRegistered'=>true,'designsCount'=>2,'videosCount'=>4,'photoSessionsCount'=>0],
    ['date'=>$days[1]['fecha'],'isRegistered'=>true,'designsCount'=>1,'videosCount'=>2,'photoSessionsCount'=>0],
    ['date'=>$days[2]['fecha'],'isRegistered'=>true,'designsCount'=>1,'videosCount'=>2,'photoSessionsCount'=>0],
    ['date'=>$days[3]['fecha'],'isRegistered'=>true,'designsCount'=>2,'videosCount'=>0,'photoSessionsCount'=>1],
    ['date'=>$days[4]['fecha'],'isRegistered'=>true,'designsCount'=>2,'videosCount'=>4,'photoSessionsCount'=>0],
    ['date'=>$days[5]['fecha'],'isRegistered'=>true,'designsCount'=>2,'videosCount'=>0,'photoSessionsCount'=>1],
];
checkScore(Score::percentage('DISENADOR_SENIOR',['days'=>$seniorRows],'2026-12-12',$week)===100.0,
    'DISENADOR_SENIOR calculates hybrid component goals across all 6 days');
$managerLegacy=['days'=>array_map(static fn(array $d): array => ['date'=>$d['fecha'],
    'isRegistered'=>true,'trackingPerformed'=>'Activity'], $days)];
checkScore(Score::percentage('GERENCIA',$managerLegacy,'2026-12-12',$week)===100.0,
    'Manager legacy trackingPerformed remains measurable without joining ranking');
$managerNumeric=['days'=>array_map(static fn(int $i, array $d): array => ['date'=>$d['fecha'],
    'isRegistered'=>true,'priorityCount'=>[3,2,4,2,3,1][$i]], array_keys($days), $days)];
checkScore(Score::percentage('GERENCIA',$managerNumeric,'2026-12-12',$week)===100.0,
    'Manager numeric priorityCount 3,2,4,2,3,1 yields 100%');
checkScore(Score::period('GERENCIA')==='SEMANAL' && Score::period('DISENADOR_JUNIOR')==='DIARIO',
    'Distinct periods preserved');
checkScore(Goals::extract(['sem_PROGRAMADOR_JUNIOR_official_goals_json'=>'[2,2,2,1,1,2]'])
    ===['PROGRAMACION'=>[2,2,2,1,1,2]],'Valid edited goals are mapped to the official form');
try {
    Goals::extract(['sem_PROGRAMADOR_JUNIOR_official_goals_json'=>'[0,2,2,1,1,2]']);
    throw new RuntimeException('Zero official goal was accepted');
} catch (WebSitePlus\Core\HttpException $expected) {
    checkScore($expected->status===422,
        'Invalid goal is rejected before publishing');
}
$communityOfficialDays = [];
foreach ($days as $i=>$d) {
    $daily = [
        [2,5,5,1,10,0,0,0,1,5], [2,0,0,0,10,2,1,1,1,0],
        [2,10,10,1,10,0,0,0,1,5], [2,0,0,0,10,0,1,1,1,0],
        [2,5,5,1,10,0,0,0,1,5], [2,0,0,0,10,2,1,0,1,5],
    ];
    $communityOfficialDays[] = ['date'=>$d['fecha'],'registered'=>true,
        'counts'=>$daily[$i],'observations'=>'Registro comprobable'];
}
$communityOfficialIndicators=[];
$planned=[12,20,3,20,20,4,3,6];
foreach (WebSitePlus\Kpi\CommunityManagerScore::INDICATORS as $i=>$key)
    $communityOfficialIndicators[$key]=['planned'=>$planned[$i],
        'completed'=>99999,'evidence'=>'Enlace o acta revisable'];
$communityOfficial=['days'=>$communityOfficialDays,'indicators'=>$communityOfficialIndicators,
    'achievements'=>'Reporte entregado','actionPlan'=>'Plan siguiente'];
checkScore(Goals::defaults('COMMUNITY_MANAGER')===[12,20,3,20,20,4,3,6]
    && Goals::defaults('COMMUNITY')===[11,14,13,12,9,6],
    'The new manager goals do not change Junior and Senior legacy goals');
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityOfficial,'2026-12-12',$week)===100.0,
    'Eight manager indicators use confirmed daily counts and weekly quantity targets');
checkScore(Goals::extract(['sem_COMMUNITY_MANAGER_official_goals_json'=>'[100,95,100,90,95,100,95,100]'])
    ===['COMMUNITY_MANAGER'=>[12,20,3,20,20,4,3,6]],
    'Old percentage template is migrated to the new weekly quantities');
$communityMissingAccounts=$communityOfficial;
foreach ($communityMissingAccounts['days'] as &$row) $row['counts'][0]=1;
unset($row);
$communityMissingAccounts['indicators']['cuentas']['planned']=1;
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityMissingAccounts,'2026-12-12',$week)<95.0,
    'One account per day cannot satisfy the approved two-account daily plan');
$communityUnbalancedScripts=$communityOfficial;
foreach ($communityUnbalancedScripts['days'] as &$row) $row['counts'][2]=0;
unset($row);
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityUnbalancedScripts,'2026-12-12',$week)<90.0,
    'Extra copies cannot cover missing video scripts');
$communityNoPublications=$communityOfficial;
foreach ($communityNoPublications['days'] as &$row) $row['counts'][9]=0;
unset($row);
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityNoPublications,'2026-12-12',$week)<90.0,
    'Quality reviews alone cannot cover the twenty weekly publications');
$communityNoEvidence=$communityOfficial;
$communityNoEvidence['indicators']['publicaciones']['evidence']='';
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityNoEvidence,'2026-12-12',$week)===100.0,
    'The official sheet has no evidence field per indicator; counts still require manager approval');
$communityNoPhotos=$communityOfficial;
foreach ($communityNoPhotos['days'] as &$row) $row['counts'][7]=0;
unset($row);
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityNoPhotos,'2026-12-12',$week)===100.0,
    'Photo sessions are recorded but have no unapproved weekly KPI quota');
$communityLoweredPlan=$communityOfficial;
$communityLoweredPlan['indicators']['cuentas']['planned']=1;
foreach (array_keys($communityLoweredPlan['days']) as $i) $communityLoweredPlan['days'][$i]['counts'][0]=1;
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityLoweredPlan,'2026-12-12',$week)<95.0,
    'Worker-submitted plans cannot lower the approved weekly account goal');
$communityShiftedCopies=$communityOfficial;
$communityShiftedCopies['days'][0]['counts'][1]=15;
$communityShiftedCopies['days'][2]['counts'][1]=0;
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityShiftedCopies,'2026-12-12',$week)===100.0,
    'The official weekly copy goal permits work shifted between days');
$communityOneDay=$communityOfficial;
$communityOneDay['days']=array_slice($communityOneDay['days'],0,1);
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityOneDay,'2026-12-12',$week)<20.0,
    'One reported day cannot complete the whole manager week');
$communityFiveDays=$communityOfficial;
$communityFiveDays['days']=array_slice($communityFiveDays['days'],0,5);
$communityFiveDays['days'][0]['counts'][0]+=2;
$communityFiveDays['days'][0]['counts'][9]+=5;
$communityFiveDays['days'][0]['counts'][5]+=2;
$communityFiveDays['days'][0]['counts'][6]+=1;
$communityFiveDays['days'][0]['counts'][8]+=1;
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityFiveDays,'2026-12-12',$week)===83.33,
    'A missed eligible day caps the week without multiplying quantity compliance twice');
$communityApprovedLeave=$communityOfficial;
$communityApprovedLeave['days']=array_slice($communityApprovedLeave['days'],0,2);
checkScore(Score::percentage('COMMUNITY_MANAGER',$communityApprovedLeave,'2026-12-12',$partial)===100.0,
    'Approved leave removes non-eligible days and prorates each goal by its own schedule');
$communitySpoofed=$communityOfficial;
foreach ($communitySpoofed['days'] as &$row) $row['counts']=array_fill(0,10,0);
unset($row);
checkScore(Score::percentage('COMMUNITY_MANAGER',$communitySpoofed,'2026-12-12',$week)<20.0,
    'Typing a high completed total cannot replace confirmed daily counts');
echo "Official KPI score cases passed\n";
