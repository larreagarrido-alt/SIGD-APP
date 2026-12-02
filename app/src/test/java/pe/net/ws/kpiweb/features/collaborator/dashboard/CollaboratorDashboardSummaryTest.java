package pe.net.ws.kpiweb.features.collaborator.dashboard;

import com.google.gson.JsonParser;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class CollaboratorDashboardSummaryTest {

    @Test
    public void countsRequiredShiftsUpToTodayExcludingApprovedLeaveAndFutureDays() {
        String json = "{"
                + "\"calendario_laboral\": {"
                + "  \"dias\": ["
                + "    {\"fecha\":\"2026-11-25\",\"manana\":true,\"tarde\":true,\"permiso_aprobado\":false},"
                + "    {\"fecha\":\"2026-11-26\",\"manana\":true,\"tarde\":false,\"permiso_aprobado\":true},"
                + "    {\"fecha\":\"2026-11-28\",\"manana\":true,\"tarde\":true,\"permiso_aprobado\":false},"
                + "    {\"fecha\":\"2026-11-29\",\"manana\":true,\"tarde\":true,\"permiso_aprobado\":false}"
                + "  ]"
                + "}}";
        int required = CollaboratorDashboardActivity.countRequiredShiftsUpToToday(
                JsonParser.parseString(json).getAsJsonObject(), "2026-11-28");
        assertEquals(4, required);
    }

    @Test
    public void parsesOwnRankingPositionAndParticipants() {
        String json = "{"
                + "\"id_trabajador\": 7,"
                + "\"periodo_clave\": \"2026-11\","
                + "\"resumen\": {\"participantes\": 5},"
                + "\"ranking\": ["
                + "  {\"id_trabajador\": 3, \"puesto\": 1},"
                + "  {\"id_trabajador\": 7, \"puesto\": 2}"
                + "]}";
        com.google.gson.JsonObject data = JsonParser.parseString(json).getAsJsonObject();
        assertEquals(Integer.valueOf(2), CollaboratorDashboardActivity.parseOwnRankingPosition(data, 7));
        assertEquals(5, CollaboratorDashboardActivity.parseRankingParticipants(data));
        assertNull(CollaboratorDashboardActivity.parseOwnRankingPosition(data, 99));
    }
}
