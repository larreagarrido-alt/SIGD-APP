package pe.net.ws.kpiweb.features.common;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SigdAwardFormatterTest {

    @Test
    public void formatsModalitiesAndPeriodsInSpanish() {
        assertEquals("Por posición en el ranking", SigdAwardFormatter.modalityLabel("RANKING_POSICION"));
        assertEquals("Por canje de puntos", SigdAwardFormatter.modalityLabel("CANJE_PUNTOS"));
        assertEquals("Por cumplimiento de metas", SigdAwardFormatter.modalityLabel("CUMPLIMIENTO_METAS"));
        assertEquals("Reconocimiento directo", SigdAwardFormatter.modalityLabel("RECONOCIMIENTO_DIRECTO"));

        assertEquals("Noviembre 2026", SigdAwardFormatter.formatPeriodLabel("2026-11"));
        assertEquals("Enero 2027", SigdAwardFormatter.formatPeriodLabel("2027-01"));
    }

    @Test
    public void summarizesPrizeObtainingConditionsAccurately() {
        JsonObject rankPrize = new JsonObject();
        rankPrize.addProperty("modalidad_obtencion", "RANKING_POSICION");
        JsonObject rule = new JsonObject();
        JsonArray positions = new JsonArray();
        positions.add(1);
        positions.add(2);
        positions.add(3);
        rule.add("posiciones", positions);
        rule.addProperty("alcance_ranking", "GENERAL");
        rankPrize.add("regla_premiacion", rule);
        String rankSummary = SigdAwardFormatter.formatPrizeConditionSummary(rankPrize);
        assertTrue(rankSummary.contains("Tres primeros puestos"));

        JsonObject pointsPrize = new JsonObject();
        pointsPrize.addProperty("modalidad_obtencion", "CANJE_PUNTOS");
        pointsPrize.addProperty("puntos_requeridos", 250);
        assertTrue(SigdAwardFormatter.formatPrizeConditionSummary(pointsPrize).contains("250 pts"));

        JsonObject goalPrize = new JsonObject();
        goalPrize.addProperty("modalidad_obtencion", "CUMPLIMIENTO_METAS");
        JsonObject gRule = new JsonObject();
        gRule.addProperty("min_porcentaje", 90);
        gRule.addProperty("min_kpis_aprobados", 3);
        goalPrize.add("regla_premiacion", gRule);
        String gSummary = SigdAwardFormatter.formatPrizeConditionSummary(goalPrize);
        assertTrue(gSummary.contains("90%"));
        assertTrue(gSummary.contains("3 metas aprobadas"));
    }

    @Test
    public void resolvesExactOfficialEmptyStates() {
        SigdAwardFormatter.EmptyStateCopy provisional =
                SigdAwardFormatter.resolveAdminWinnersEmptyState(false, 2, false, false, "");
        assertEquals("El período aún no ha finalizado", provisional.title);
        assertEquals("Los ganadores se determinarán cuando se complete el cierre oficial", provisional.subtitle);

        SigdAwardFormatter.EmptyStateCopy noPrizes =
                SigdAwardFormatter.resolveAdminWinnersEmptyState(true, 0, false, false, "");
        assertEquals("No hay premios asociados a este período", noPrizes.title);

        SigdAwardFormatter.EmptyStateCopy allDelivered =
                SigdAwardFormatter.resolveAdminWinnersEmptyState(true, 2, false, true, "");
        assertEquals("Todas las entregas están al día", allDelivered.title);

        assertEquals("Tus próximos reconocimientos comienzan aquí", SigdAwardFormatter.EMPTY_COLLAB_MY_AWARDS_TITLE);
        assertEquals("Los premios que obtengas aparecerán en esta sección", SigdAwardFormatter.EMPTY_COLLAB_MY_AWARDS_SUBTITLE);
    }

    @Test
    public void formatsDeliveryStatusDatesAndInitials() {
        assertEquals("Pendiente de entrega", SigdAwardFormatter.deliveryStatusLabel("PENDIENTE_ENTREGA"));
        assertEquals("Entregado", SigdAwardFormatter.deliveryStatusLabel("ENTREGADO"));
        assertEquals("Anulado", SigdAwardFormatter.deliveryStatusLabel("ANULADO"));
        assertEquals("15 nov 2026", SigdAwardFormatter.formatDate("2026-11-15 10:30:00"));
        assertEquals("AP", SigdAwardFormatter.initials("Ana Pérez Gómez"));
        assertEquals("C", SigdAwardFormatter.initials("Carlos"));
    }
}
