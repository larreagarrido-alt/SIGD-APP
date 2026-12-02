package pe.net.ws.kpiweb.features.kpi.model;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import org.junit.Test;

public class KpiProgrammerDailyScoreTest {
    private static void document(KpiActivityItem item) {
        item.setProyecto("SIGD");
        item.setDescripcion("Implementación revisada del módulo");
        item.setHoraInicio("08:00");
        item.setHoraFin("09:00");
    }
    @Test public void dailyGoalCountsDeliveredTasksAcrossValidCategories() {
        KpiActivityItem correction = new KpiActivityItem();
        correction.setTipo("Corrección");
        correction.setEstado("Entregado");
        correction.setBugs(9);
        document(correction);
        KpiActivityItem unrelated = new KpiActivityItem();
        unrelated.setTipo("Desarrollo");
        unrelated.setEstado("Entregado");
        document(unrelated);
        KpiActivityItem pending = new KpiActivityItem();
        pending.setTipo("Corrección");
        pending.setEstado("Pendiente");
        KpiProgrammerDailyScore.Result result = KpiProgrammerDailyScore.calculate(
                1, new int[]{1, 2, 2, 1, 1, 2}, Arrays.asList(correction, unrelated, pending));
        assertEquals(2, result.matching);
        assertEquals(0, result.other);
        assertEquals(100, result.percent());
    }

    @Test public void previewNeverExceedsOfficialHundredPercent() {
        KpiActivityItem first = new KpiActivityItem();
        first.setTipo("Corrección");
        first.setEstado("Entregado");
        document(first);
        KpiActivityItem second = new KpiActivityItem();
        second.setTipo("Corrección");
        second.setEstado("Entregado");
        document(second);
        assertEquals(100, KpiProgrammerDailyScore.calculate(1, new int[]{1, 1, 2, 1, 1, 2},
                Arrays.asList(first, second)).percent());
    }

    @Test public void wednesdayCountsCorrectionAndApiAgainstTwoTaskGoal() {
        KpiActivityItem correction = new KpiActivityItem();
        correction.setTipo("Corrección");
        correction.setEstado("Entregado");
        correction.setBugs(6);
        document(correction);
        KpiActivityItem api = new KpiActivityItem();
        api.setTipo("Integración / API");
        api.setEstado("Entregado");
        document(api);
        assertEquals(100, KpiProgrammerDailyScore.calculate(2, new int[]{1, 2, 2, 1, 1, 2},
                Arrays.asList(correction, api)).percent());
    }

    @Test public void emptyClaimsDoNotCountAsProduction() {
        KpiActivityItem empty = new KpiActivityItem();
        empty.setTipo("Mejora");
        empty.setEstado("Entregado");
        KpiProgrammerDailyScore.Result result = KpiProgrammerDailyScore.calculate(2,
                new int[]{1, 2, 2, 1, 1, 2}, Arrays.asList(empty));
        assertEquals(0, result.percent());
        assertEquals(1, result.undocumented);
    }

    @Test public void timePickerHoursCountAgainstFourTaskWednesdayGoal() {
        KpiActivityItem correction = new KpiActivityItem();
        correction.setTipo("Corrección");
        correction.setEstado("Entregado");
        document(correction);
        correction.setHoraInicio("08:00 am");
        correction.setHoraFin("09:00 am");
        KpiActivityItem api = new KpiActivityItem();
        api.setTipo("Integración / API");
        api.setEstado("Entregado");
        document(api);
        api.setHoraInicio("12:30 pm");
        api.setHoraFin("01:30 pm");
        KpiProgrammerDailyScore.Result result = KpiProgrammerDailyScore.calculate(
                2, new int[]{1, 4, 4, 1, 1, 4}, Arrays.asList(correction, api));
        assertEquals(2, result.matching);
        assertEquals(0, result.undocumented);
        assertEquals(50, result.percent());
    }

    @Test public void fourDocumentedTasksOfDifferentCategoriesCompleteWednesday() {
        String[] types = {"Corrección", "Mejora", "Integración / API", "Mantenimiento Web"};
        java.util.ArrayList<KpiActivityItem> tasks = new java.util.ArrayList<>();
        for (String type : types) {
            KpiActivityItem task = new KpiActivityItem();
            task.setTipo(type);
            task.setEstado("Entregado");
            document(task);
            tasks.add(task);
        }
        KpiProgrammerDailyScore.Result result = KpiProgrammerDailyScore.calculate(
                2, new int[]{1, 4, 4, 1, 1, 4}, tasks);
        assertEquals(4, result.matching);
        assertEquals(100, result.percent());
    }
}
