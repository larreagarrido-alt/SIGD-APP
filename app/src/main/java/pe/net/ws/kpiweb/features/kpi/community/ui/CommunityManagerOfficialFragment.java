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
        label(daily, "1  CONTROL DIARIO DE ACTIVIDADES", 15, TEXT, true);
        label(daily, DAYS[selectedDay] + "  ·  " + day.date, 13, MUTED, false);
        label(daily, "Registra cantidades reales. La tabla semanal suma automáticamente los seis días.",
                12, MUTED, false);
        for (int i = 0; i < activityInputs.length; i++) {
            activityInputs[i] = number(daily, activityName(i), day.counts[i]);
            activityInputs[i].setEnabled(!day.registered);
        }
        dayObservation = textInput(daily, "Observaciones del día", day.observations, false);
        dayObservation.setEnabled(!day.registered);
        if (day.registered) label(daily, "Jornada confirmada y enviada para revisión", 12,
                Color.rgb(100, 225, 170), true);

        LinearLayout summary = card(body);
        label(summary, "2  RESUMEN SEMANAL", 15, TEXT, true);
        for (int i = 0; i < activityInputs.length; i++) {
            int total = 0;
            for (CommunityManagerOfficialReport.Day record : report.days)
                if (record.counts != null && record.counts.length > i) total += record.counts[i];
            label(summary, activityName(i) + ": " + total, 12, MUTED, false);
        }

        LinearLayout metrics = card(body);
        label(metrics, "3  CUMPLIMIENTO DE KPI SEMANALES", 15, TEXT, true);
        int[] officialGoals = KpiScoreGoalConfig.read(requireContext(), "COMMUNITY_MANAGER");
        label(metrics, "Resultado = realizado ÷ planificado. Cumplimiento = resultado ÷ meta; máximo 100 %. "
                + "El administrador verifica la evidencia antes de otorgar puntos.", 12, MUTED, false);
        boolean weeklyLocked = report.days.get(5).registered;
        for (int i = 0; i < CommunityManagerOfficialReport.KEYS.length; i++) {
            String key = CommunityManagerOfficialReport.KEYS[i];
            CommunityManagerOfficialReport.Indicator indicator = report.indicators.get(key);
            if (indicator == null) {
                indicator = new CommunityManagerOfficialReport.Indicator();
                report.indicators.put(key, indicator);
            }
            label(metrics, indicatorName(i) + "  ·  Meta " + officialGoals[i] + " %", 13, TEXT, true);
            plannedInputs[i] = number(metrics, "Planificado", indicator.planned);
            indicator.completed = report.completedFor(i);
            completedInputs[i] = number(metrics, "Realizado automáticamente", indicator.completed);
            evidenceInputs[i] = textInput(metrics, "Evidencia: enlace, publicación o entrega", indicator.evidence, false);
            resultLabels[i] = label(metrics,
                    indicator.planned > 0 ? "Resultado " + indicator.actualPercent() + " %  ·  Cumplimiento "
                            + indicator.targetCompliance(officialGoals[i]) + " %"
                            : ((i == 2 || i == 4) ? "Sin actividad planificada en este período"
                                    : "Falta cantidad planificada"), 12, MUTED, false);
            plannedInputs[i].setEnabled(!weeklyLocked);
            completedInputs[i].setEnabled(false);
            evidenceInputs[i].setEnabled(!weeklyLocked);
        }
        LinearLayout closing = card(body);
        label(closing, "4  CIERRE DE LA SEMANA", 15, TEXT, true);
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
                if (item.planned == 0 && i != 2 && i != 4) {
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
