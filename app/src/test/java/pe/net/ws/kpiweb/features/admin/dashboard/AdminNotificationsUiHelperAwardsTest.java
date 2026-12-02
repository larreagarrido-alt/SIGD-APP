package pe.net.ws.kpiweb.features.admin.dashboard;

import com.google.gson.JsonObject;

import org.junit.Test;

import pe.net.ws.kpiweb.features.admin.dashboard.AdminNotificationsUiHelper.AdminNoticeItem;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminNotificationsUiHelper.AdminTarget;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminNotificationsUiHelper.VisualKind;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminNotificationsUiHelper.VisualMeta;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class AdminNotificationsUiHelperAwardsTest {

    @Test
    public void mapsMonthlyCloseWinnersAndPendingDeliveriesTargets() {
        VisualMeta closeMeta = AdminNotificationsUiHelper.resolveVisualMeta("CIERRE_MENSUAL");
        assertEquals(AdminTarget.RANKING_RESULTS, closeMeta.target);
        assertEquals("Consultar resultados", closeMeta.target.actionLabel);
        assertTrue(closeMeta.important);

        VisualMeta winnersMeta = AdminNotificationsUiHelper.resolveVisualMeta("GANADORES_DEFINIDOS");
        assertEquals(VisualKind.TROPHY, winnersMeta.iconKind);
        assertEquals(AdminTarget.REWARDS_WINNERS, winnersMeta.target);
        assertEquals("Ver ganadores", winnersMeta.target.actionLabel);
        assertTrue(winnersMeta.important);

        VisualMeta pendingMeta = AdminNotificationsUiHelper.resolveVisualMeta("PREMIOS_PENDIENTES");
        assertEquals(VisualKind.PACKAGE_CHECK, pendingMeta.iconKind);
        assertEquals(AdminTarget.REWARDS_DELIVERIES, pendingMeta.target);
        assertEquals("Gestionar entregas", pendingMeta.target.actionLabel);
        assertTrue(pendingMeta.important);
    }

    @Test
    public void parsesPriorityCategoryAndPeriodFromServerNotice() {
        JsonObject row = new JsonObject();
        row.addProperty("id_notificacion", 99);
        row.addProperty("tipo", "GANADORES_DEFINIDOS");
        row.addProperty("titulo", "Ganadores definidos del período");
        row.addProperty("mensaje", "Se registraron 3 reconocimientos.");
        row.addProperty("referencia_tipo", "cierre_mensual");
        row.addProperty("referencia_id", 12);
        row.addProperty("creado_en", "2026-11-01 09:00:00");
        row.addProperty("leida", 0);
        row.addProperty("prioridad", "IMPORTANTE");
        row.addProperty("categoria", "PREMIOS");
        row.addProperty("referencia_periodo", "2026-10");

        AdminNoticeItem item = AdminNotificationsUiHelper.parseNotice(row);
        assertNotNull(item);
        assertEquals("IMPORTANTE", item.prioridad);
        assertEquals("PREMIOS", item.categoria);
        assertEquals("2026-10", item.referenciaPeriodo);
        assertTrue(AdminNotificationsUiHelper.isImportant(item));
    }
}
