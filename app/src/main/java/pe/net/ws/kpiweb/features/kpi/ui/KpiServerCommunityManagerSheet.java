package pe.net.ws.kpiweb.features.kpi.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import pe.net.ws.kpiweb.features.kpi.community.model.CommunityManagerOfficialReport;
import pe.net.ws.kpiweb.features.kpi.data.KpiScoreGoalConfig;

/** Admin read-only presentation of the server snapshot, with all official CM fields. */
final class KpiServerCommunityManagerSheet {
    private KpiServerCommunityManagerSheet() { }

    static View create(Activity activity, JsonObject payload, String percent, JsonArray serverGoals) {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(activity, 18), dp(activity, 18), dp(activity, 18), dp(activity, 18));
        root.setBackgroundColor(Color.WHITE);
        LinearLayout header = card(activity, root, Color.rgb(58, 10, 122));
        line(activity, header, "SIGD  ·  REPORTE SEMANAL DE PRODUCCIÓN", 16, Color.WHITE, true);
        line(activity, header, "COMMUNITY MANAGER", 23, Color.WHITE, true);
        line(activity, header, value(payload, "weekStart") + " al " + value(payload, "weekEnd"),
                13, Color.WHITE, false);
        int registeredDays = 0;
        JsonArray submittedDays = array(payload, "days");
        if (submittedDays != null) for (JsonElement row : submittedDays)
            if (row.isJsonObject() && bool(row.getAsJsonObject(), "registered")) registeredDays++;
        line(activity, header, registeredDays + " de 6 jornadas registradas", 12, Color.WHITE, false);
        line(activity, header, percent == null || percent.isEmpty()
                ? "Resultado oficial pendiente de cálculo"
                : "Cumplimiento calculado: " + percent + " %", 14, Color.WHITE, true);
        line(activity, header, "Puntos: pendientes de aprobación del administrador", 12, Color.WHITE, false);

        LinearLayout daily = card(activity, root, Color.rgb(248, 244, 255));
        line(activity, daily, "1  CONTROL DIARIO DE ACTIVIDADES", 15, Color.rgb(52, 14, 108), true);
        JsonArray days = array(payload, "days");
        int[] totals = new int[CommunityManagerOfficialReport.ACTIVITIES.length];
        if (days != null) for (JsonElement element : days) {
            if (!element.isJsonObject()) continue;
            JsonObject day = element.getAsJsonObject();
            String date = value(day, "date");
            boolean registered = bool(day, "registered");
            line(activity, daily, date + (registered ? "  ·  Entregado" : "  ·  Sin entrega"),
                    13, Color.rgb(52, 14, 108), true);
            JsonArray counts = array(day, "counts");
            if (registered && counts != null && counts.size() == totals.length)
                for (int i = 0; i < totals.length; i++) {
                    int count = integer(counts.get(i));
                    totals[i] += count;
                    if (count > 0) line(activity, daily,
                            CommunityManagerOfficialReport.ACTIVITIES[i] + ": " + count,
                            12, Color.rgb(61, 51, 80), false);
                }
            String note = value(day, "observations");
            if (!note.isEmpty()) line(activity, daily, "Observación: " + note,
                    12, Color.rgb(61, 51, 80), false);
        }

        LinearLayout summary = card(activity, root, Color.rgb(248, 244, 255));
        line(activity, summary, "2  RESUMEN SEMANAL", 15, Color.rgb(52, 14, 108), true);
        for (int i = 0; i < totals.length; i++) line(activity, summary,
                CommunityManagerOfficialReport.ACTIVITIES[i] + ": " + totals[i],
                12, Color.rgb(61, 51, 80), false);

        LinearLayout indicators = card(activity, root, Color.rgb(248, 244, 255));
        line(activity, indicators, "3  CUMPLIMIENTO DE KPI SEMANALES", 15, Color.rgb(52, 14, 108), true);
        int[] officialGoals = KpiScoreGoalConfig.read(activity, "COMMUNITY_MANAGER");
        if (serverGoals != null && serverGoals.size() == officialGoals.length)
            for (int i = 0; i < officialGoals.length; i++)
                try {
                    int goal = serverGoals.get(i).getAsInt();
                    if (goal > 0 && goal <= 100000) officialGoals[i] = goal;
                } catch (RuntimeException ignored) { }
        int[] numerator = {totals[0], totals[9], totals[3], totals[1],
                totals[2], totals[5], totals[6], totals[8]};
        tableRow(activity, indicators, new String[]{"INDICADOR", "META", "HECHO", "%"}, true);
        for (int i = 0; i < CommunityManagerOfficialReport.KEYS.length; i++) {
            int planned = officialGoals[i];
            int compliance = Math.min(100, Math.round(numerator[i] * 100f / planned));
            tableRow(activity, indicators, new String[]{CommunityManagerOfficialReport.INDICATORS[i],
                    Integer.toString(planned), Integer.toString(numerator[i]), compliance + "%"}, false);
        }

        LinearLayout closing = card(activity, root, Color.rgb(248, 244, 255));
        line(activity, closing, "4  CIERRE Y PRÓXIMOS OBJETIVOS", 15, Color.rgb(52, 14, 108), true);
        line(activity, closing, "Logros: " + value(payload, "achievements"), 12, Color.rgb(61, 51, 80), false);
        line(activity, closing, "Dificultades: " + value(payload, "difficulties"), 12, Color.rgb(61, 51, 80), false);
        line(activity, closing, "Plan de acción: " + value(payload, "actionPlan"), 12, Color.rgb(61, 51, 80), false);
        line(activity, closing, "Próximos objetivos: " + value(payload, "nextObjectives"),
                12, Color.rgb(61, 51, 80), false);
        return root;
    }

    private static LinearLayout card(Activity activity, LinearLayout parent, int color) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 14), dp(activity, 14), dp(activity, 14), dp(activity, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(activity, 12));
        box.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(activity, 12);
        parent.addView(box, lp);
        return box;
    }

    private static void tableRow(Activity activity, LinearLayout parent, String[] values, boolean header) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 4), dp(activity, 5), dp(activity, 4), dp(activity, 5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(header ? Color.rgb(96, 25, 177) : Color.rgb(239, 230, 251));
        bg.setCornerRadius(dp(activity, 5));
        row.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(activity, 2);
        parent.addView(row, lp);
        for (int i = 0; i < values.length; i++) {
            TextView cell = new TextView(activity);
            cell.setText(values[i]);
            cell.setTextColor(header ? Color.WHITE : Color.rgb(52, 14, 108));
            cell.setTextSize(header ? 9 : (i == 0 ? 11 : 12));
            cell.setTypeface(null, header || i > 0 ? Typeface.BOLD : Typeface.NORMAL);
            cell.setGravity(i == 0 ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
            cell.setPadding(dp(activity, 3), dp(activity, 5), dp(activity, 3), dp(activity, 5));
            row.addView(cell, new LinearLayout.LayoutParams(0, -2, i == 0 ? 2.7f : 0.8f));
        }
    }

    private static void line(Activity activity, LinearLayout parent, String text, int size, int color, boolean bold) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(null, Typeface.BOLD);
        label.setPadding(0, dp(activity, 3), 0, dp(activity, 3));
        parent.addView(label);
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static JsonObject object(JsonObject row, String key) {
        return row != null && row.has(key) && row.get(key).isJsonObject() ? row.getAsJsonObject(key) : null;
    }

    private static JsonArray array(JsonObject row, String key) {
        return row != null && row.has(key) && row.get(key).isJsonArray() ? row.getAsJsonArray(key) : null;
    }

    private static String value(JsonObject row, String key) {
        try { return row != null && row.has(key) && !row.get(key).isJsonNull()
                ? row.get(key).getAsString() : ""; }
        catch (RuntimeException ignored) { return ""; }
    }

    private static int integer(JsonObject row, String key) {
        return row == null || !row.has(key) ? 0 : integer(row.get(key));
    }

    private static int integer(JsonElement element) {
        try { return Math.max(0, element.getAsInt()); } catch (RuntimeException ignored) { return 0; }
    }

    private static boolean bool(JsonObject row, String key) {
        try { return row != null && row.has(key) && row.get(key).getAsBoolean(); }
        catch (RuntimeException ignored) { return false; }
    }
}
