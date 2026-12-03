package pe.net.ws.kpiweb.features.kpi;

import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

import pe.net.ws.kpiweb.features.kpi.data.KpiMonthlyDataAggregator;
import pe.net.ws.kpiweb.features.kpi.community.model.CommunityManagerOfficialReport;
import pe.net.ws.kpiweb.features.kpi.data.KpiScoreGoalConfig;
import pe.net.ws.kpiweb.features.kpi.designer.model.KpiDesignerDayRecord;
import pe.net.ws.kpiweb.features.kpi.designer.model.KpiDesignerWeekReport;
import pe.net.ws.kpiweb.features.kpi.junior.model.KpiJuniorActivity;
import pe.net.ws.kpiweb.features.kpi.junior.model.KpiJuniorDayRecord;
import pe.net.ws.kpiweb.features.kpi.junior.model.KpiJuniorProductionGoal;
import pe.net.ws.kpiweb.features.kpi.manager.model.KpiGeneralManagerDayRecord;
import pe.net.ws.kpiweb.features.kpi.manager.model.KpiGeneralManagerWeekReport;
import pe.net.ws.kpiweb.features.kpi.model.KpiActivityItem;
import pe.net.ws.kpiweb.features.kpi.model.KpiDailyReport;
import pe.net.ws.kpiweb.features.kpi.model.KpiProductionGoal;
import pe.net.ws.kpiweb.features.kpi.senior.model.KpiSeniorDayRecord;
import pe.net.ws.kpiweb.features.kpi.ui.KpiMonthlyReportsFragment;
import pe.net.ws.kpiweb.features.kpi.ui.KpiReportsHubFragment;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Pruebas integrales de la integración final de KPI en SIGD:
 * - Metas oficiales de los 13 cargos (KpiScoreGoalConfig + KpiMonthlyDataAggregator)
 * - Fórmulas híbridas con tope 100% por componente (Diseñador, Diseñador Senior, Diseñador Junior)
 * - Semana incompleta (1/6 días nunca da 100%)
 * - Programador Junior con escala oficial 20/17/14/12/10 y tope 100%
 * - Gerente General numérico (3,2,4,2,3,1) y promedio semanal
 * - Reportes Mensuales ("Por Mes"): 4 y 5 semanas reales, niveles 90/80/60/40, parseo de servidor
 * - Nomenclatura oficial de archivos PDF A4
 */
public class KpiFinalIntegrationTest {

    @Test
    public void scoreGoalConfigMatchesAll13OfficialRoles() {
        assertArrayEquals(new int[]{3, 2, 4, 2, 3, 1}, KpiScoreGoalConfig.defaults("Gerente General"));
        assertArrayEquals(new int[]{4, 5, 4, 5, 4, 2}, KpiScoreGoalConfig.defaults("Administrador"));
        assertArrayEquals(new int[]{23, 11, 11, 9, 14, 4}, KpiScoreGoalConfig.defaults("Asistente Administrativo"));
        assertArrayEquals(new int[]{45, 17, 24, 12, 8, 12}, KpiScoreGoalConfig.defaults("Contador"));
        assertArrayEquals(new int[]{3, 3, 3, 3, 3, 2}, KpiScoreGoalConfig.defaults("Fotógrafo"));
        assertArrayEquals(new int[]{1, 2, 2, 2, 2, 1}, KpiScoreGoalConfig.defaults("Videógrafo"));
        assertArrayEquals(new int[]{2, 2, 2, 2, 2, 1}, KpiScoreGoalConfig.defaults("Trafficker Digital"));
        assertArrayEquals(new int[]{100, 95, 100, 90, 95, 100, 95, 100}, KpiScoreGoalConfig.defaults("Community Manager"));
        assertArrayEquals(new int[]{25}, KpiScoreGoalConfig.defaults("Diseñador Gráfico"));
        assertArrayEquals(new int[]{24}, KpiScoreGoalConfig.defaults("Diseñador Gráfico Senior"));
        assertArrayEquals(new int[]{4, 2, 2, 1}, KpiScoreGoalConfig.defaults("Diseñador Gráfico Junior"));
        assertArrayEquals(new int[]{1, 4, 4, 1, 1, 4}, KpiScoreGoalConfig.defaults("Programador Junior"));
        assertArrayEquals(new int[]{100, 60, 30, 50, 15, 3}, KpiScoreGoalConfig.defaults("Asesor de Ventas"));
    }

    @Test
    public void monthlyRoleMetaMatchesOfficialWeeklyTotals() {
        assertEquals(15, KpiMonthlyDataAggregator.getRoleMeta("Gerente General").defaultWeeklyGoal);
        assertEquals(22, KpiMonthlyDataAggregator.getRoleMeta("Administrador").defaultWeeklyGoal);
        assertEquals(72, KpiMonthlyDataAggregator.getRoleMeta("Asistente Administrativo").defaultWeeklyGoal);
        assertEquals(118, KpiMonthlyDataAggregator.getRoleMeta("Contador").defaultWeeklyGoal);
        assertEquals(17, KpiMonthlyDataAggregator.getRoleMeta("Fotógrafo").defaultWeeklyGoal);
        assertEquals(10, KpiMonthlyDataAggregator.getRoleMeta("Videógrafo").defaultWeeklyGoal);
        assertEquals(11, KpiMonthlyDataAggregator.getRoleMeta("Trafficker Digital").defaultWeeklyGoal);
        assertEquals(100, KpiMonthlyDataAggregator.getRoleMeta("Community Manager").defaultWeeklyGoal);
        assertEquals(25, KpiMonthlyDataAggregator.getRoleMeta("Diseñador Gráfico").defaultWeeklyGoal);
        assertEquals(24, KpiMonthlyDataAggregator.getRoleMeta("Diseñador Gráfico Senior").defaultWeeklyGoal);
        assertEquals(12, KpiMonthlyDataAggregator.getRoleMeta("Diseñador Gráfico Junior").defaultWeeklyGoal);
        assertEquals(9, KpiMonthlyDataAggregator.getRoleMeta("Programador Junior").defaultWeeklyGoal);
        assertEquals(258, KpiMonthlyDataAggregator.getRoleMeta("Asesor de Ventas").defaultWeeklyGoal);
    }

    @Test
    public void communityManagerResultUsesConfirmedDaysAndOfficialThreshold() {
        CommunityManagerOfficialReport report = new CommunityManagerOfficialReport();
        CommunityManagerOfficialReport.Day monday = new CommunityManagerOfficialReport.Day();
        monday.registered = true;
        monday.counts[1] = 9;
        monday.counts[2] = 10;
        report.days.add(monday);
        CommunityManagerOfficialReport.Day tuesday = new CommunityManagerOfficialReport.Day();
        tuesday.counts[1] = 50;
        report.days.add(tuesday);
        assertEquals(19, report.completedFor(1));
        CommunityManagerOfficialReport.Indicator copy = report.indicators.get("copys_guiones");
        assertNotNull(copy);
        copy.planned = 20;
        copy.completed = report.completedFor(1);
        assertEquals(95, copy.actualPercent());
        assertEquals(100, copy.targetCompliance(CommunityManagerOfficialReport.TARGETS[1]));
    }

    @Test
    public void designerHybridComponentsCapEachAt100AndWeekAveragesSixDays() {
        // Lunes: meta 2 diseños + 2 videos. Si hace 4 diseños y 0 videos -> promedio(min(100,200), 0) = 50%
        KpiDesignerDayRecord monday = new KpiDesignerDayRecord(
                "30/11/2026", "LUNES", "B", "2V + 2D",
                2, 2, 0, 4, 0, 0, "", true);
        assertEquals(50, monday.getCompliancePercentage());

        // Sobre-meta en ambos componentes: 5 diseños + 5 videos -> tope 100%, conserva crudos
        KpiDesignerDayRecord overDay = new KpiDesignerDayRecord(
                "01/12/2026", "MARTES", "A", "6D",
                6, 0, 0, 12, 0, 0, "", true);
        assertEquals(100, overDay.getCompliancePercentage());
        assertEquals(12, overDay.getDesignsCompleted());

        // Semana incompleta (solo 1 día de 6 al 100%): debe promediar ~17%, nunca 100%
        KpiDesignerWeekReport week = new KpiDesignerWeekReport("Semana 49", 49, "30/11 - 05/12", "", "En progreso");
        List<KpiDesignerDayRecord> days = new ArrayList<>();
        days.add(overDay);
        for (int i = 0; i < 5; i++) {
            days.add(new KpiDesignerDayRecord("02/12/2026", "DIA", "A", "6D", 6, 0, 0, 0, 0, 0, "", false));
        }
        week.setDays(days);
        assertEquals(17, week.getTotalCompliancePercentage());
        assertEquals("DEFICIENTE", week.getKpiLevel());
    }

    @Test
    public void seniorDesignerHybridComponentsCapEachAt100() {
        // Lunes Senior: 4V + 2D. Con 10V y 0D => avg(100, 0) = 50%
        KpiSeniorDayRecord rec = new KpiSeniorDayRecord("30/11/2026", "Lunes", "Lun");
        rec.setVideosGoal(4);
        rec.setDesignsGoal(2);
        rec.setVideosCount(10);
        rec.setDesignsCount(0);
        assertEquals(50, rec.getDailyCompliancePercentage());

        // Jueves Senior: 2D + 1F. Con 2D + 1F => 100%
        KpiSeniorDayRecord thu = new KpiSeniorDayRecord("03/12/2026", "Jueves", "Jue");
        thu.setDesignsGoal(2);
        thu.setPhotosGoal(1);
        thu.setDesignsCount(2);
        thu.setPhotoSessionsCount(1);
        assertEquals(100, thu.getDailyCompliancePercentage());
    }

    @Test
    public void juniorDesignerMixedModeCapsPerComponentAndUsesOfficialPoints() {
        // Modalidad Mixta (2P + 1V): 5 posts entregados y 0 videos -> avg(100, 0) = 50% => Regular (12 pts)
        KpiJuniorDayRecord mixed = new KpiJuniorDayRecord();
        mixed.setGoal(KpiJuniorProductionGoal.PRODUCCION_MIXTA);
        List<KpiJuniorActivity> acts = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            acts.add(new KpiJuniorActivity(i, "Cliente", "Post " + i,
                    KpiJuniorActivity.Type.POST, "09:00", "10:00", KpiJuniorActivity.Status.ENTREGADO, 0));
        }
        mixed.setActivities(acts);
        mixed.recalculateMetrics();
        assertEquals(50, mixed.getGoalCompliancePercentage());
        assertEquals(12.0, mixed.getFinalGrade(), 0.01);
        assertEquals("Regular", mixed.getProductivityLevel());

        // Añadir 1 video entregado => 100% => Excelente (20 pts)
        acts.add(new KpiJuniorActivity(6, "Cliente", "Video 1",
                KpiJuniorActivity.Type.VIDEO, "10:00", "11:00", KpiJuniorActivity.Status.ENTREGADO, 0));
        mixed.setActivities(acts);
        mixed.recalculateMetrics();
        assertEquals(100, mixed.getGoalCompliancePercentage());
        assertEquals(20.0, mixed.getFinalGrade(), 0.01);
        assertEquals("Excelente", mixed.getProductivityLevel());
    }

    @Test
    public void programmerDailyReportCapsAt100AndUsesOfficial20_17_14_12_10Scale() {
        KpiDailyReport report = new KpiDailyReport();
        report.setMetas(Collections.singletonList(new KpiProductionGoal("Corrección", "2 correcciones", "bug", 0, 0)));

        // 1 de 2 correcciones => 50% => REGULAR => 12 pts
        KpiActivityItem a1 = new KpiActivityItem();
        a1.setTipo("Corrección");
        a1.setEstado("Entregado");
        report.setActividades(new ArrayList<>(Collections.singletonList(a1)));
        report.recalcularResumen();
        assertEquals(50, report.getCumplimientoMeta());
        assertEquals("REGULAR", report.getNivelProductividad());
        assertEquals(12, report.getPuntaje());

        // 4 de 2 correcciones => tope 100% => EXCELENTE => 20 pts
        KpiActivityItem a2 = new KpiActivityItem(); a2.setTipo("Corrección"); a2.setEstado("Entregado");
        KpiActivityItem a3 = new KpiActivityItem(); a3.setTipo("Corrección"); a3.setEstado("Entregado");
        KpiActivityItem a4 = new KpiActivityItem(); a4.setTipo("Corrección"); a4.setEstado("Entregado");
        report.setActividades(Arrays.asList(a1, a2, a3, a4));
        report.recalcularResumen();
        assertEquals(100, report.getCumplimientoMeta());
        assertEquals("EXCELENTE", report.getNivelProductividad());
        assertEquals(20, report.getPuntaje());
    }

    @Test
    public void generalManagerDayAndWeekClampComplianceAt100() {
        KpiGeneralManagerDayRecord mon = new KpiGeneralManagerDayRecord("30/11/2026", "Lunes", "LUN", "Ind", "3", "Ventas");
        mon.setPriorityCount(5);
        mon.setOwnCompliancePct(140);
        mon.setRegistered(true);
        assertEquals(100, mon.getOwnCompliancePct());

        KpiGeneralManagerWeekReport week = new KpiGeneralManagerWeekReport("Semana 49", 49, "30/11 - 05/12");
        week.setDays(Collections.singletonList(mon));
        assertEquals(1, week.getRegisteredDaysCount());
        assertEquals(100, week.getAverageOwnCompliance());
    }

    @Test
    public void monthlyCalendarBuilds4And5WeeksAndParsesOfficialServerPayload() {
        List<KpiMonthlyDataAggregator.WeekRow> nov2026 =
                KpiMonthlyDataAggregator.buildCalendarWeeksForMonth(2026, Calendar.NOVEMBER, 15);
        List<KpiMonthlyDataAggregator.WeekRow> oct2026 =
                KpiMonthlyDataAggregator.buildCalendarWeeksForMonth(2026, Calendar.OCTOBER, 15);
        assertEquals(4, nov2026.size());
        assertEquals(5, oct2026.size());

        assertEquals("EXCELENTE", KpiMonthlyDataAggregator.resolveOfficialLevel(90));
        assertEquals("MUY_BUENO", KpiMonthlyDataAggregator.resolveOfficialLevel(80));
        assertEquals("BUENO", KpiMonthlyDataAggregator.resolveOfficialLevel(60));
        assertEquals("REGULAR", KpiMonthlyDataAggregator.resolveOfficialLevel(40));
        assertEquals("DEFICIENTE", KpiMonthlyDataAggregator.resolveOfficialLevel(39));
        assertEquals("SIN_DATOS", KpiMonthlyDataAggregator.resolveOfficialLevel(-1));

        String json = "{"
                + "\"periodo_clave\":\"2026-11\",\"mes_titulo\":\"Noviembre 2026\",\"mes_codigo\":\"NOV 2026\","
                + "\"desde\":\"01 / 11 / 2026\",\"hasta\":\"30 / 11 / 2026\","
                + "\"trabajador\":{\"id_trabajador\":10,\"nombre_completo\":\"Carlos Jair Larrea\",\"cargo_nombre\":\"Programador Junior\",\"agencia_nombre\":\"Sede Principal\",\"supervisor_nombre\":\"Gerencia\",\"excluido_ranking\":false},"
                + "\"estado_oficial\":{\"reportes_enviados\":4,\"evaluaciones_aprobadas\":3,\"evaluaciones_pendientes\":1,\"evaluaciones_observadas\":0,\"puntos_acreditados\":60,\"mes_cerrado\":false},"
                + "\"resumen\":{\"total_realizado\":32,\"meta_mensual\":36,\"semanas_evaluadas\":4,\"semanas_exigibles\":4,\"semanas_en_meta\":3,\"porcentaje_mensual\":88,\"porcentaje_produccion\":89,\"porcentaje_semanas_evaluadas\":100,\"porcentaje_semanas_en_meta\":75},"
                + "\"observacion_mensual\":\"Buen avance mensual\",\"puede_editar_observacion\":true,"
                + "\"semanas\":["
                + "  {\"semana_indice\":1,\"lunes\":\"2026-11-02\",\"rango_corto\":\"02/11 al 07/11\",\"es_semana_actual\":false,\"exigible\":true,\"turnos_exigibles\":6,\"tiene_datos\":true,\"realizado\":9,\"meta_semanal\":9,\"porcentaje\":100},"
                + "  {\"semana_indice\":2,\"lunes\":\"2026-11-09\",\"rango_corto\":\"09/11 al 14/11\",\"es_semana_actual\":false,\"exigible\":true,\"turnos_exigibles\":6,\"tiene_datos\":true,\"realizado\":8,\"meta_semanal\":9,\"porcentaje\":89},"
                + "  {\"semana_indice\":3,\"lunes\":\"2026-11-16\",\"rango_corto\":\"16/11 al 21/11\",\"es_semana_actual\":false,\"exigible\":true,\"turnos_exigibles\":6,\"tiene_datos\":true,\"realizado\":8,\"meta_semanal\":9,\"porcentaje\":89},"
                + "  {\"semana_indice\":4,\"lunes\":\"2026-11-23\",\"rango_corto\":\"23/11 al 28/11\",\"es_semana_actual\":true,\"exigible\":true,\"turnos_exigibles\":6,\"tiene_datos\":true,\"realizado\":7,\"meta_semanal\":9,\"porcentaje\":78}"
                + "]}";

        KpiMonthlyDataAggregator.MonthlySummary summary =
                KpiMonthlyDataAggregator.fromServerJson(JsonParser.parseString(json).getAsJsonObject());
        assertNotNull(summary);
        assertTrue(summary.fromServer);
        assertEquals(10, summary.workerId);
        assertEquals("Programador Junior", summary.roleName);
        assertEquals(4, summary.weeks.size());
        assertEquals(4, summary.submittedReportsCount);
        assertEquals(3, summary.approvedEvaluationsCount);
        assertEquals(1, summary.pendingEvaluationsCount);
        assertEquals(60, summary.creditedPoints);
        assertFalse(summary.monthClosed);
        assertEquals(88, summary.monthlyAvgPct);
        assertEquals("Buen avance mensual", summary.serverObservation);
    }

    @Test
    public void pdfFileNamesFollowOfficialFormat() {
        String weekly = KpiReportsHubFragment.buildOfficialReportFileName("Trafficker Digital", "María Fernanda López Ruiz");
        assertTrue(weekly.startsWith("Trafficker_Digital_María_López_"));

        String monthly = KpiMonthlyReportsFragment.buildMonthlyPdfFileName("Gerente General", "Noviembre 2026");
        assertEquals("KPI_Mensual_Gerente_General_Noviembre_2026", monthly);
    }
}
