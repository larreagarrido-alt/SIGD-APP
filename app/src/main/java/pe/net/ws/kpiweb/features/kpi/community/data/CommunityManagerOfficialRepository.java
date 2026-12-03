package pe.net.ws.kpiweb.features.kpi.community.data;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Arrays;
import java.util.Locale;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.kpi.community.model.CommunityManagerOfficialReport;
import pe.net.ws.kpiweb.features.kpi.sync.KpiFormSyncManager;

/** Account-scoped drafts; confirmed snapshots are queued durably for the server. */
public final class CommunityManagerOfficialRepository {
    private static final Gson GSON = new Gson();
    private final Context app;
    private final SharedPreferences prefs;

    public CommunityManagerOfficialRepository(Context context) {
        app = context.getApplicationContext();
        SessionManager session = new SessionManager(app);
        prefs = app.getSharedPreferences("community_manager_official_" + session.getUserId()
                + "_" + session.getWorkerId(), Context.MODE_PRIVATE);
    }

    public CommunityManagerOfficialReport current() {
        String start = monday();
        String raw = prefs.getString("week:" + start, null);
        if (raw != null) try {
            CommunityManagerOfficialReport existing = GSON.fromJson(raw, CommunityManagerOfficialReport.class);
            if (existing != null && start.equals(existing.weekStart) && existing.days != null
                    && existing.days.size() == 6 && existing.indicators != null) {
                normalizeDailyCounts(existing);
                return existing;
            }
        } catch (RuntimeException ignored) { }
        return fresh(start);
    }

    public void save(CommunityManagerOfficialReport report, boolean confirmed) {
        prefs.edit().putString("week:" + report.weekStart, GSON.toJson(report)).apply();
        if (confirmed) KpiFormSyncManager.enqueue(app, "COMMUNITY_MANAGER", report.weekStart, report);
    }

    public boolean restoreFromServer(JsonObject payload, boolean allowReplace) {
        try {
            CommunityManagerOfficialReport incoming = GSON.fromJson(payload, CommunityManagerOfficialReport.class);
            if (incoming == null || incoming.weekStart == null || incoming.days == null
                    || incoming.days.size() != 6 || incoming.indicators == null) return false;
            normalizeDailyCounts(incoming);
            String key = "week:" + incoming.weekStart;
            if (prefs.contains(key) && !allowReplace) return false;
            prefs.edit().putString(key, GSON.toJson(incoming)).apply();
            return true;
        } catch (RuntimeException invalid) { return false; }
    }

    private static CommunityManagerOfficialReport fresh(String start) {
        CommunityManagerOfficialReport report = new CommunityManagerOfficialReport();
        report.weekStart = start;
        Calendar day = Calendar.getInstance();
        try { day.setTime(new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(start)); }
        catch (Exception ignored) { }
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        for (int i = 0; i < 6; i++) {
            CommunityManagerOfficialReport.Day row = new CommunityManagerOfficialReport.Day();
            row.date = df.format(day.getTime());
            report.days.add(row);
            day.add(Calendar.DATE, 1);
        }
        day.add(Calendar.DATE, -1);
        report.weekEnd = df.format(day.getTime());
        return report;
    }

    private static void normalizeDailyCounts(CommunityManagerOfficialReport report) {
        for (CommunityManagerOfficialReport.Day row : report.days) {
            if (row.counts == null) row.counts = new int[CommunityManagerOfficialReport.ACTIVITIES.length];
            else if (row.counts.length != CommunityManagerOfficialReport.ACTIVITIES.length)
                row.counts = Arrays.copyOf(row.counts, CommunityManagerOfficialReport.ACTIVITIES.length);
        }
    }

    private static String monday() {
        Calendar cal = Calendar.getInstance();
        int delta = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        cal.add(Calendar.DATE, -delta);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }
}
