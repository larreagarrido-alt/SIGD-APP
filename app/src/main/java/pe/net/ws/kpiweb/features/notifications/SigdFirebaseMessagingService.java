package pe.net.ws.kpiweb.features.notifications;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminNotificationsActivity;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminRankingActivity;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminRewardsActivity;
import pe.net.ws.kpiweb.features.collaborator.notifications.CollaboratorNotificationsActivity;
import pe.net.ws.kpiweb.features.collaborator.ranking.CollaboratorRankingPointsActivity;
import pe.net.ws.kpiweb.features.collaborator.rewards.CollaboratorRewardsActivity;

public final class SigdFirebaseMessagingService extends FirebaseMessagingService {
    public static final String CHANNEL = "sigd_kpi_push";

    public static void createChannel(android.content.Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Avisos SIGD",
                NotificationManager.IMPORTANCE_HIGH);
        channel.enableVibration(true);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(channel);
    }

    @Override public void onNewToken(@NonNull String token) {
        PushRegistration.register(this, token);
    }

    @Override public void onMessageReceived(@NonNull RemoteMessage message) {
        SessionManager session = new SessionManager(this);
        if (!session.isLoggedIn() || session.getWorkerId() <= 0) return;
        pe.net.ws.kpiweb.features.settings.data.SettingsPreferences settings =
                pe.net.ws.kpiweb.features.settings.data.SettingsPreferences.getInstance(this);
        if (!settings.isMasterNotifEnabled()) return;
        String type = message.getData().get("type");
        if (type != null && type.startsWith("KPI_") && !settings.isKpiNotifEnabled()) return;
        String worker = message.getData().get("worker_id");
        if (worker == null || !worker.equals(String.valueOf(session.getWorkerId()))) return;
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        RemoteMessage.Notification remote = message.getNotification();
        String title = message.getData().get("title");
        String body = message.getData().get("body");
        if (title == null && remote != null) title = remote.getTitle();
        if (body == null && remote != null) body = remote.getBody();
        if (title == null || body == null) return;
        createChannel(this);
        Intent targetIntent = resolveDestinationIntent(session.getRoleId() == 1, message.getData());
        int reqCode = 4602;
        String id = message.getData().get("notice_id");
        if (id != null) {
            try { reqCode = Integer.parseInt(id); } catch (NumberFormatException ignored) {}
        }
        PendingIntent pending = PendingIntent.getActivity(this, reqCode,
                targetIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notice = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.collab_ic_nav_bell)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setContentIntent(pending).setAutoCancel(true);
        try {
            NotificationManagerCompat.from(this).notify(reqCode, notice.build());
        } catch (SecurityException ignored) { }
    }

    private Intent resolveDestinationIntent(boolean isAdmin, java.util.Map<String, String> data) {
        String tipo = data.get("type");
        String period = data.get("referencia_periodo");
        String refIdRaw = data.get("referencia_id");
        int refId = 0;
        if (refIdRaw != null) {
            try { refId = Integer.parseInt(refIdRaw); } catch (NumberFormatException ignored) {}
        }
        if (isAdmin) {
            if ("GANADORES_DEFINIDOS".equalsIgnoreCase(tipo)) {
                Intent i = new Intent(this, AdminRewardsActivity.class);
                i.putExtra(AdminRewardsActivity.EXTRA_INITIAL_TAB, AdminRewardsActivity.TAB_WINNERS);
                if (period != null && !period.isEmpty()) i.putExtra(AdminRewardsActivity.EXTRA_PERIOD_KEY, period);
                return i;
            }
            if ("PREMIOS_PENDIENTES".equalsIgnoreCase(tipo)) {
                Intent i = new Intent(this, AdminRewardsActivity.class);
                i.putExtra(AdminRewardsActivity.EXTRA_INITIAL_TAB, AdminRewardsActivity.TAB_WINNERS);
                i.putExtra(AdminRewardsActivity.EXTRA_STATUS_FILTER, "PENDIENTE_ENTREGA");
                if (period != null && !period.isEmpty()) i.putExtra(AdminRewardsActivity.EXTRA_PERIOD_KEY, period);
                return i;
            }
            if ("CIERRE_MENSUAL".equalsIgnoreCase(tipo)) {
                Intent i = new Intent(this, AdminRankingActivity.class);
                if (period != null && !period.isEmpty()) i.putExtra(AdminRankingActivity.EXTRA_PERIOD_KEY, period);
                return i;
            }
            return new Intent(this, AdminNotificationsActivity.class);
        } else {
            if ("PREMIO_GANADO".equalsIgnoreCase(tipo)
                    || "PREMIO_ENTREGADO".equalsIgnoreCase(tipo)
                    || "PREMIO_ACTUALIZADO".equalsIgnoreCase(tipo)) {
                Intent i = new Intent(this, CollaboratorRewardsActivity.class);
                i.putExtra(CollaboratorRewardsActivity.EXTRA_INITIAL_TAB, CollaboratorRewardsActivity.TAB_MIS_PREMIOS);
                if (refId > 0) i.putExtra(CollaboratorRewardsActivity.EXTRA_AWARD_ID, refId);
                return i;
            }
            if ("RANKING_DISPONIBLE".equalsIgnoreCase(tipo)) {
                Intent i = new Intent(this, CollaboratorRankingPointsActivity.class);
                i.putExtra(CollaboratorRankingPointsActivity.EXTRA_INITIAL_TAB, CollaboratorRankingPointsActivity.TAB_RANKING);
                if (period != null && !period.isEmpty()) i.putExtra(CollaboratorRankingPointsActivity.EXTRA_PERIOD_KEY, period);
                return i;
            }
            return new Intent(this, CollaboratorNotificationsActivity.class);
        }
    }
}
