package pe.net.ws.kpiweb.features.kpi.community.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import java.util.Calendar;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.kpi.community.data.CommunityManagerOfficialRepository;
import pe.net.ws.kpiweb.features.kpi.community.model.CommunityManagerOfficialReport;
import pe.net.ws.kpiweb.features.kpi.data.KpiBiometricHelper;
import pe.net.ws.kpiweb.features.kpi.data.KpiScoreGoalConfig;
import pe.net.ws.kpiweb.features.kpi.data.KpiTemplateSync;
import pe.net.ws.kpiweb.features.kpi.data.KpiOfficialTemplateEngine;
import pe.net.ws.kpiweb.features.kpi.ui.KpiServerReportBrowser;

/** Official Community Manager sheet received from management on 03/12/2026. */
public final class CommunityManagerOfficialFragment extends Fragment {
    private static final int BG = Color.rgb(12, 5, 28);
    private static final int CARD = Color.rgb(31, 13, 54);
    private static final int TEXT = Color.WHITE;
    private static final int MUTED = Color.rgb(198, 179, 219);
    private static final int PURPLE = Color.rgb(132, 44, 241);
    private static final String[] DAYS = {"Lun", "Mar", "Mié", "Jue", "Vie", "Sáb"};
    private final EditText[] activityInputs = new EditText[CommunityManagerOfficialReport.ACTIVITIES.length];
    private final EditText[] plannedInputs = new EditText[CommunityManagerOfficialReport.KEYS.length];
    private final EditText[] completedInputs = new EditText[CommunityManagerOfficialReport.KEYS.length];
    private final EditText[] evidenceInputs = new EditText[CommunityManagerOfficialReport.KEYS.length];
    private final TextView[] resultLabels = new TextView[CommunityManagerOfficialReport.KEYS.length];
    private final TextView[] tabs = new TextView[6];
    private CommunityManagerOfficialRepository repository;
    private CommunityManagerOfficialReport report;
    private LinearLayout body;
    private EditText dayObservation, achievements, difficulties, actionPlan, nextObjectives;
    private int selectedDay;

    public static CommunityManagerOfficialFragment newInstance() { return new CommunityManagerOfficialFragment(); }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup parent, @Nullable Bundle state) {
        repository = new CommunityManagerOfficialRepository(requireContext());
        report = repository.current();
        Calendar now = Calendar.getInstance();
        selectedDay = Math.min(5, (now.get(Calendar.DAY_OF_WEEK) + 5) % 7);
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        body = new LinearLayout(requireContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(20), dp(16), dp(26));
        scroll.addView(body);
        render();
        KpiTemplateSync.get(requireContext()).refresh((ok, message) -> {
            if (ok && isAdded() && getView() == scroll) {
                captureDraft();
                render();
            }
        });
        return scroll;
    }

    private void render() {
        body.removeAllViews();
        SessionManager session = new SessionManager(requireContext());
        label(body, "REPORTE SEMANAL DE PRODUCCIÓN", 13, MUTED, true);
        label(body, "COMMUNITY MANAGER", 25, TEXT, true);
        label(body, session.getFullName(), 15, TEXT, true);
        label(body, "Team Creativo  ·  Mañana 08:00–13:30", 12, MUTED, false);
        label(body, report.weekStart + " al " + report.weekEnd + "  ·  Revisión semanal", 12, MUTED, false);

        HorizontalScrollView strip = new HorizontalScrollView(requireContext());
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(requireContext());
        row.setPadding(0, dp(14), 0, dp(12));
        for (int i = 0; i < 6; i++) {
            final int index = i;
            TextView tab = label(row, DAYS[i] + (report.days.get(i).registered ? " ✓" : ""), 13,
                    TEXT, true);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(14), dp(10), dp(14), dp(10));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) tab.getLayoutParams();
            lp.setMargins(0, 0, dp(7), 0);
            tab.setLayoutParams(lp);
            tab.setBackground(rounded(i == selectedDay ? PURPLE : CARD, 12));
            tab.setOnClickListener(v -> { captureDraft(); selectedDay = index; render(); });
            tabs[i] = tab;
        }
        strip.addView(row);
        body.addView(strip);

        LinearLayout daily = card(body);
        CommunityManagerOfficialReport.Day day = report.days.get(selectedDay);
        label(daily, "01  ACTIVIDADES DE " + DAYS[selectedDay].toUpperCase(), 16, TEXT, true);
        label(daily, day.date + (day.registered ? "  ·  Entregado" : "  ·  Por registrar"),
                12, day.registered ? Color.rgb(100, 225, 170) : MUTED, true);
        LinearLayout goalNote = inset(daily);
        label(goalNote, "METAS DEL CARGO", 11, Color.rgb(190, 139, 255), true);
        label(goalNote, "Hoy: " + dailyGoalLabel(selectedDay),
                13, TEXT, true);
        label(goalNote, "Registra el trabajo de hoy según la distribución aprobada. Los resultados se revisan antes de acreditar puntos.",
                11, MUTED, false);
        groupTitle(daily, "PLAN DEL DÍA");
        activityGroup(daily, day, true);
        TextView extraToggle = label(daily, "＋ Registrar otra actividad del día", 12,
                Color.rgb(190, 139, 255), true);
        extraToggle.setPadding(dp(8), dp(12), dp(8), dp(12));
        LinearLayout extra = new LinearLayout(requireContext());
        extra.setOrientation(LinearLayout.VERTICAL);
        extra.setVisibility(View.GONE);
        daily.addView(extra);
        activityGroup(extra, day, false);
        extraToggle.setOnClickListener(v -> extra.setVisibility(
                extra.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        label(daily, "OBSERVACIONES", 11, Color.rgb(190, 139, 255), true);
        dayObservation = textInput(daily, "Observaciones del día", day.observations, false);
        dayObservation.setEnabled(!day.registered);
        if (day.registered) label(daily, "Jornada confirmada y enviada para revisión", 12,
                Color.rgb(100, 225, 170), true);

        LinearLayout officialQuantities = card(body);
        label(officialQuantities, "02  METAS OFICIALES DEL PERÍODO", 15, TEXT, true);
        label(officialQuantities, "La revisión de esta ficha usa las metas semanales. Las mensuales sirven de referencia y no se dividen automáticamente entre los días.",
                11, MUTED, false);
        int[] targetIndexes = {0, 9, 3, 1, 2, 5, 6, 8};
        for (int i = 0; i < targetIndexes.length; i += 2)
            officialGoalPair(officialQuantities, targetIndexes[i],
                    i + 1 < targetIndexes.length ? targetIndexes[i + 1] : -1);

        LinearLayout summary = card(body);
        label(summary, "03  RESUMEN SEMANAL", 15, TEXT, true);
        label(summary, "Se calcula con las jornadas confirmadas y la distribución de cada día.",
                11, MUTED, false);
        for (int i = 0; i < activityInputs.length; i += 2)
            summaryPair(summary, i, i + 1 < activityInputs.length ? i + 1 : -1);

        LinearLayout metrics = card(body);
        label(metrics, "04  CUMPLIMIENTO DE KPI", 15, TEXT, true);
        int[] officialGoals = KpiScoreGoalConfig.read(requireContext(), "COMMUNITY_MANAGER");
        label(metrics, "Cumplimiento = realizado ÷ meta semanal. Gerencia revisa la evidencia antes de dar puntos.",
                11, MUTED, false);
        boolean weeklyLocked = report.days.get(5).registered;
        for (int i = 0; i < CommunityManagerOfficialReport.KEYS.length; i++) {
            String key = CommunityManagerOfficialReport.KEYS[i];
            CommunityManagerOfficialReport.Indicator indicator = report.indicators.get(key);
            if (indicator == null) {
                indicator = new CommunityManagerOfficialReport.Indicator();
                report.indicators.put(key, indicator);
            }
            int officialPlan = officialGoals[i];
            indicator.planned = officialPlan;
            LinearLayout metric = inset(metrics);
            label(metric, indicatorName(i), 13, TEXT, true);
            label(metric, "META OFICIAL  " + officialGoals[i] + "  ·  "
                    + CommunityManagerOfficialReport.FREQUENCIES[i].toUpperCase(),
                    11, Color.rgb(190, 139, 255), true);
            LinearLayout values = new LinearLayout(requireContext());
            values.setOrientation(LinearLayout.HORIZONTAL);
            metric.addView(values, new LinearLayout.LayoutParams(-1, -2));
            plannedInputs[i] = metricQuantity(values,
                    "Meta semanal", indicator.planned, false);
            indicator.completed = report.completedFor(i);
            completedInputs[i] = metricQuantity(values, "Realizado", indicator.completed, false);
            evidenceInputs[i] = textInput(metric, "Evidencia: enlace, publicación o entrega", indicator.evidence, false);
            resultLabels[i] = label(metric,
                    indicator.planned > 0 ? "Cumplimiento " + report.actualPercentFor(i, officialGoals[i]) + " %"
                            : "Falta cantidad planificada", 12,
                    indicator.planned > 0 ? Color.rgb(100, 225, 170) : MUTED, true);
            plannedInputs[i].setEnabled(false);
            evidenceInputs[i].setEnabled(!weeklyLocked);
        }
        LinearLayout closing = card(body);
        label(closing, "05  CIERRE DE LA SEMANA", 15, TEXT, true);
        achievements = textInput(closing, "Logros", report.achievements, true);
        difficulties = textInput(closing, "Dificultades e incidencias", report.difficulties, true);
        actionPlan = textInput(closing, "Plan de acción de la próxima semana", report.actionPlan, true);
        nextObjectives = textInput(closing, "Próximos objetivos", report.nextObjectives, true);
        for (EditText note : new EditText[]{achievements, difficulties, actionPlan, nextObjectives})
            note.setEnabled(!weeklyLocked);
        Button submit = new Button(requireContext());
        submit.setAllCaps(false);
        submit.setText(day.registered ? "Jornada ya entregada" :
                (selectedDay == 5 ? "Confirmar sábado y cierre semanal" : "Confirmar jornada"));
        submit.setTextColor(TEXT);
        submit.setBackground(rounded(PURPLE, 14));
        submit.setEnabled(!day.registered);
        submit.setOnClickListener(v -> submitDay());
        body.addView(submit);
        if (session.getWorkerId() > 0) {
            Button reports = new Button(requireContext());
            reports.setAllCaps(false);
            reports.setText("Ver mis reportes confirmados");
            reports.setTextColor(TEXT);
            reports.setBackground(rounded(CARD, 14));
            reports.setOnClickListener(v -> KpiServerReportBrowser.show(requireActivity(), session.getWorkerId()));
            body.addView(reports);
        }
    }

    private void captureDraft() {
        if (report == null || report.days == null) return;
        CommunityManagerOfficialReport.Day day = report.days.get(selectedDay);
        if (!day.registered && dayObservation != null) {
            for (int i = 0; i < activityInputs.length; i++) day.counts[i] = numeric(activityInputs[i]);
            day.observations = dayObservation.getText().toString().trim();
        }
        if (!report.days.get(5).registered && achievements != null) {
            for (int i = 0; i < plannedInputs.length; i++) {
                CommunityManagerOfficialReport.Indicator item = report.indicators.get(CommunityManagerOfficialReport.KEYS[i]);
                item.planned = numeric(plannedInputs[i]);
                item.completed = report.completedFor(i);
                item.evidence = evidenceInputs[i].getText().toString().trim();
            }
            report.achievements = achievements.getText().toString().trim();
            report.difficulties = difficulties.getText().toString().trim();
            report.actionPlan = actionPlan.getText().toString().trim();
            report.nextObjectives = nextObjectives.getText().toString().trim();
        }
        repository.save(report, false);
    }

    private void submitDay() {
        captureDraft();
        CommunityManagerOfficialReport.Day day = report.days.get(selectedDay);
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(Calendar.getInstance().getTime());
        if (day.date.compareTo(today) > 0 || day.date.compareTo("2026-12-02") < 0) {
            Toast.makeText(requireContext(), "Esa jornada aún no es exigible", Toast.LENGTH_LONG).show();
            return;
        }
        if (selectedDay == 5) {
            if (report.achievements.isEmpty() || report.actionPlan.isEmpty()) {
                Toast.makeText(requireContext(), "Completa logros y plan de acción para cerrar la semana",
                        Toast.LENGTH_LONG).show();
                return;
            }
            for (int i = 0; i < CommunityManagerOfficialReport.KEYS.length; i++) {
                CommunityManagerOfficialReport.Indicator item = report.indicators.get(CommunityManagerOfficialReport.KEYS[i]);
                if (item.planned == 0) {
                    Toast.makeText(requireContext(), "Indica la cantidad planificada de "
                            + indicatorName(i), Toast.LENGTH_LONG).show();
                    return;
                }
                if ((report.completedFor(i) > 0 || i == 7) && item.evidence.length() < 5) {
                    Toast.makeText(requireContext(), "Añade evidencia para "
                            + indicatorName(i), Toast.LENGTH_LONG).show();
                    return;
                }
            }
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Confirmar KPI de " + DAYS[selectedDay])
                .setMessage("La jornada quedará bloqueada. El porcentaje y los puntos oficiales "
                        + "se confirman al cierre semanal tras la aprobación del administrador.")
                .setNegativeButton("Volver", null)
                .setPositiveButton("Autenticar y enviar", (d, w) -> KpiBiometricHelper.authenticate(
                        this, "Entrega KPI Community Manager", new KpiBiometricHelper.BiometricCallback() {
                            @Override public void onSuccess() {
                                day.registered = true;
                                repository.save(report, true);
                                Toast.makeText(requireContext(), "KPI enviado para revisión", Toast.LENGTH_LONG).show();
                                render();
                            }
                            @Override public void onError(int code, String message) {
                                if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                            }
                            @Override public void onFailed() { }
                        }))
                .show();
    }

    @Override public void onPause() { captureDraft(); super.onPause(); }

    private String activityName(int index) {
        return KpiOfficialTemplateEngine.getInstance(requireContext()).getSemanticField(
                "Community Manager", "cm_activity_" + index,
                CommunityManagerOfficialReport.ACTIVITIES[index]);
    }

    private String indicatorName(int index) {
        return KpiOfficialTemplateEngine.getInstance(requireContext()).getSemanticField(
                "Community Manager", "cm_indicator_" + index,
                CommunityManagerOfficialReport.INDICATORS[index] + " · "
                        + CommunityManagerOfficialReport.FREQUENCIES[index]);
    }

    private int numeric(EditText input) {
        if (input == null) return 0;
        try { return Math.min(100000, Math.max(0, Integer.parseInt(input.getText().toString().trim()))); }
        catch (NumberFormatException ignored) { return 0; }
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(15), dp(15), dp(15), dp(15));
        box.setBackground(rounded(CARD, 17));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(14);
        parent.addView(box, lp);
        return box;
    }

    private LinearLayout inset(LinearLayout parent) {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.setBackground(rounded(Color.rgb(47, 20, 78), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(8);
        parent.addView(box, lp);
        return box;
    }

    private void groupTitle(LinearLayout parent, String title) {
        TextView text = label(parent, title, 11, Color.rgb(190, 139, 255), true);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) text.getLayoutParams();
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(4);
        text.setLayoutParams(lp);
    }

    private void quantityPair(LinearLayout parent, CommunityManagerOfficialReport.Day day,
                              int first, int second) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(8);
        parent.addView(row, rowParams);
        quantityCard(row, day, first);
        if (second >= 0) quantityCard(row, day, second);
        else row.addView(new View(requireContext()), new LinearLayout.LayoutParams(0, 1, 1));
    }

    private void activityGroup(LinearLayout parent, CommunityManagerOfficialReport.Day day,
                               boolean scheduled) {
        java.util.ArrayList<Integer> indexes = new java.util.ArrayList<>();
        for (int i = 0; i < activityInputs.length; i++)
            if (isScheduledToday(i) == scheduled) indexes.add(i);
        for (int i = 0; i < indexes.size(); i += 2)
            quantityPair(parent, day, indexes.get(i),
                    i + 1 < indexes.size() ? indexes.get(i + 1) : -1);
    }

    private boolean isScheduledToday(int activity) {
        return CommunityManagerOfficialReport.DAILY_ACTIVITY_GOALS[selectedDay][activity] > 0
                || (activity == 4 && (selectedDay == 1 || selectedDay == 3));
    }

    private String dailyGoalLabel(int day) {
        String[] names = {"cuentas", "copys", "guiones", "cronogramas", "mensajes",
                "ADS", "coordinaciones", "sesiones", "revisiones", "publicaciones"};
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            int goal = CommunityManagerOfficialReport.DAILY_ACTIVITY_GOALS[day][i];
            if (goal <= 0) continue;
            if (result.length() > 0) result.append(" · ");
            result.append(goal).append(' ').append(names[i]);
        }
        if (day == 1 || day == 3) result.append(" · interactuar con leads");
        return result.toString();
    }

    private void quantityCard(LinearLayout row, CommunityManagerOfficialReport.Day day, int index) {
        LinearLayout tile = new LinearLayout(requireContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(10), dp(9), dp(10), dp(9));
        tile.setBackground(rounded(Color.rgb(43, 17, 74), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = dp(7);
        row.addView(tile, lp);
        label(tile, activityName(index), 12, TEXT, true).setMinHeight(dp(38));
        int target = CommunityManagerOfficialReport.DAILY_ACTIVITY_GOALS[selectedDay][index];
        if (target > 0) label(tile, "META HOY  " + target, 10,
                Color.rgb(190, 139, 255), true);
        else if (isScheduledToday(index)) label(tile, "SEGÚN MENSAJES RECIBIDOS", 10,
                Color.rgb(190, 139, 255), true);
        activityInputs[index] = number(tile, "Cantidad de hoy", day.counts[index]);
        activityInputs[index].setEnabled(!day.registered);
        activityInputs[index].setTextSize(16);
    }

    private void summaryPair(LinearLayout parent, int first, int second) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = dp(8);
        parent.addView(row, rowParams);
        summaryTile(row, first);
        if (second >= 0) summaryTile(row, second);
        else row.addView(new View(requireContext()), new LinearLayout.LayoutParams(0, 1, 1));
    }

    private void officialGoalPair(LinearLayout parent, int first, int second) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        parent.addView(row, lp);
        officialGoalTile(row, first);
        if (second >= 0) officialGoalTile(row, second);
        else row.addView(new View(requireContext()), new LinearLayout.LayoutParams(0, 1, 1));
    }

    private void officialGoalTile(LinearLayout row, int index) {
        LinearLayout tile = new LinearLayout(requireContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(10), dp(9), dp(10), dp(9));
        tile.setBackground(rounded(Color.rgb(43, 17, 74), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = dp(7);
        row.addView(tile, lp);
        label(tile, activityName(index), 11, TEXT, true).setMinHeight(dp(38));
        int[] activityIndexes = {0, 9, 3, 1, 2, 5, 6, 8};
        int weeklyGoal = CommunityManagerOfficialReport.WEEKLY_ACTIVITY_GOALS[index];
        int[] officialGoals = KpiScoreGoalConfig.read(requireContext(), "COMMUNITY_MANAGER");
        for (int i = 0; i < activityIndexes.length; i++)
            if (activityIndexes[i] == index) weeklyGoal = officialGoals[i];
        label(tile, weeklyGoal + " / semana",
                13, Color.rgb(190, 139, 255), true);
        if (CommunityManagerOfficialReport.MONTHLY_ACTIVITY_GOALS[index] > 0)
            label(tile, CommunityManagerOfficialReport.MONTHLY_ACTIVITY_GOALS[index] + " / mes",
                    11, MUTED, false);
    }

    private void summaryTile(LinearLayout row, int index) {
        LinearLayout tile = new LinearLayout(requireContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(10), dp(8), dp(10), dp(8));
        tile.setBackground(rounded(Color.rgb(43, 17, 74), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = dp(7);
        row.addView(tile, lp);
        label(tile, activityName(index), 11, MUTED, false).setMinHeight(dp(36));
        label(tile, Integer.toString(confirmedActivityTotal(index)), 18, TEXT, true);
    }

    private EditText metricQuantity(LinearLayout row, String title, int value, boolean editable) {
        LinearLayout tile = new LinearLayout(requireContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = dp(8);
        row.addView(tile, lp);
        label(tile, title, 11, MUTED, false);
        EditText field = number(tile, title, value);
        field.setTextSize(15);
        field.setEnabled(editable);
        return field;
    }

    private int confirmedActivityTotal(int index) {
        int total = 0;
        for (CommunityManagerOfficialReport.Day day : report.days) {
            if (!day.registered || day.counts == null || day.counts.length <= index) continue;
            total += day.counts[index];
        }
        return total;
    }

    private TextView label(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView text = new TextView(requireContext());
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(null, Typeface.BOLD);
        text.setPadding(0, dp(3), 0, dp(3));
        parent.addView(text);
        return text;
    }

    private EditText number(LinearLayout parent, String label, int value) {
        return input(parent, label, value == 0 ? "" : Integer.toString(value), true, false);
    }

    private EditText textInput(LinearLayout parent, String hint, String value, boolean multiline) {
        return input(parent, hint, value, false, multiline);
    }

    private EditText input(LinearLayout parent, String hint, String value, boolean numeric, boolean multiline) {
        EditText field = new EditText(requireContext());
        field.setText(value == null ? "" : value);
        field.setHint(hint);
        field.setTextColor(TEXT);
        field.setHintTextColor(MUTED);
        field.setTextSize(13);
        field.setPadding(dp(12), dp(9), dp(12), dp(9));
        field.setBackground(rounded(Color.rgb(48, 22, 78), 10));
        field.setInputType(numeric ? InputType.TYPE_CLASS_NUMBER :
                (multiline ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE :
                        InputType.TYPE_CLASS_TEXT));
        if (multiline) field.setMinLines(2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(7);
        lp.bottomMargin = dp(7);
        parent.addView(field, lp);
        return field;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    private int dp(int px) { return Math.round(px * requireContext().getResources().getDisplayMetrics().density); }
}
