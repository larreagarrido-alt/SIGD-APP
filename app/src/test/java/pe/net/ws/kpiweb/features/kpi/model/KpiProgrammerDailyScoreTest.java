package pe.net.ws.kpiweb.features.kpi.model;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import org.junit.Test;

public class KpiProgrammerDailyScoreTest {
    @Test public void dailyGoalCountsDeliveredTasksAcrossValidCategories() {
        KpiActivityItem correction = new KpiActivityItem();
        correction.setTipo("Corrección");
        correction.setEstado("Entregado");
        correction.setBugs(9);
        KpiActivityItem unrelated = new KpiActivityItem();
        unrelated.setTipo("Desarrollo");
        unrelated.setEstado("Entregado");
        KpiActivityItem pending = new KpiActivityItem();
        pending.setTipo("Corrección");
        pending.setEstado("Pendiente");
        KpiProgrammerDailyScore.Result result = KpiProgrammerDailyScore.calculate(
                1, 2, Arrays.asList(correction, unrelated, pending));
        assertEquals(2, result.matching);
        assertEquals(0, result.other);
        assertEquals(100, result.percent());
    }

    @Test public void previewNeverExceedsOfficialHundredPercent() {
        KpiActivityItem first = new KpiActivityItem();
        first.setTipo("Corrección");
        first.setEstado("Entregado");
        KpiActivityItem second = new KpiActivityItem();
        second.setTipo("Corrección");
        second.setEstado("Entregado");
        assertEquals(100, KpiProgrammerDailyScore.calculate(1, 1,
                Arrays.asList(first, second)).percent());
    }

    @Test public void wednesdayCountsCorrectionAndApiAgainstTwoTaskGoal() {
        KpiActivityItem correction = new KpiActivityItem();
        correction.setTipo("Corrección");
        correction.setEstado("Entregado");
        correction.setBugs(6);
        KpiActivityItem api = new KpiActivityItem();
        api.setTipo("Integración / API");
        api.setEstado("Entregado");
        assertEquals(100, KpiProgrammerDailyScore.calculate(2, 2,
                Arrays.asList(correction, api)).percent());
    }
}
