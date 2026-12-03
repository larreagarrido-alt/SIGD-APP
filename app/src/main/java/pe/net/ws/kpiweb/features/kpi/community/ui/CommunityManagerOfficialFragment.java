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
        LinearLayout hero = card(body);
        hero.setBackground(heroBackground());
        label(hero, "SIGD  /  REPORTE DE PRODUCCIÓN", 11, Color.rgb(229, 207, 255), true);
        label(hero, "Community Manager", 24, TEXT, true);
        label(hero, report.weekStart + "  →  " + report.weekEnd, 13, TEXT, true);
        label(hero, session.getFullName() + "  ·  Turno mañana", 12,
                Color.rgb(230, 215, 248), false);
        int deliveredDays = 0;
        for (CommunityManagerOfficialReport.Day row : report.days) if (row.registered) deliveredDays++;
        label(hero, deliveredDays + " de 6 jornadas registradas  ·  Revisión semanal", 12,
                Color.rgb(219, 255, 235), true);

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
        sectionHeader(daily, "01", "Registro del " + DAYS[selectedDay],
                day.date + (day.registered ? "  ·  Entregado" : "  ·  Pendiente"));
        label(daily, "Completa las actividades de este día. Los totales semanales se calculan con las jornadas enviadas.",
                12, MUTED, false);
        groupTitle(daily, "ACTIVIDADES PREVISTAS");
        activityGroup(daily, day, true);
        TextView extraToggle = label(daily, "＋ Otras actividades realizadas", 12,
                Color.rgb(190, 139, 255), true);
        extraToggle.setPadding(dp(8), dp(12), dp(8), dp(12));
        LinearLayout extra = new LinearLayout(requireContext());
        extra.setOrientation(LinearLayout.VERTICAL);
        boolean hasExtra = false;
        for (int i = 0; i < day.counts.length; i++)
            if (!isScheduledToday(i) && day.counts[i] > 0) hasExtra = true;
        extra.setVisibility(hasExtra ? View.VISIBLE : View.GONE);
        daily.addView(extra);
        activityGroup(extra, day, false);
        extraToggle.setOnClickListener(v -> extra.setVisibility(
                extra.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        groupTitle(daily, "OBSERVACIONES DEL DÍA");
        dayObservation = textInput(daily, "Observaciones, entregables o enlaces del día", day.observations, true);
        dayObservation.setEnabled(!day.registered);
        if (day.registered) label(daily, "Jornada confirmada y enviada para revisión", 12,
                Color.rgb(100, 225, 170), true);

        LinearLayout summary = card(body);
        sectionHeader(summary, "02", "Resumen semanal", "Solo jornadas confirmadas");
        label(summary, "Las cifras se suman automáticamente; aún no son puntos.",
                11, MUTED, false);
        for (int i = 0; i < activityInputs.length; i += 2)
            summaryPair(summary, i, i + 1 < activityInputs.length ? i + 1 : -1);
        monthlyReference(summary);

        LinearLayout metrics = card(body);
        sectionHeader(metrics, "03", "Cumplimiento de KPI semanales", "Metas de la ficha oficial");
        int[] officialGoals = KpiScoreGoalConfig.read(requireContext(), "COMMUNITY_MANAGER");
        label(metrics, "Avance provisional: suma jornadas confirmadas y compara con la meta semanal. Las ausencias autorizadas se ajustan al evaluar.",
                11, MUTED, false);
        weeklyKpiTable(metrics, officialGoals);
        label(metrics, "CUMPLIMIENTO GENERAL  ·  Pendiente de revisión de Gerencia", 12,
                Color.rgb(211, 170, 255), true);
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
            indicator.completed = report.completedFor(i);
        }
        LinearLayout closing = card(body);
        sectionHeader(closing, "04", "Logros de la semana", "Resultados destacados");
        achievements = textInput(closing, "Logros", report.achievements, true);
        LinearLayout difficultiesSection = card(body);
        sectionHeader(difficultiesSection, "05", "Dificultades e incidencias", "Situaciones que afectaron el trabajo");
        difficulties = textInput(difficultiesSection, "Dificultades e incidencias", report.difficulties, true);
        LinearLayout planSection = card(body);
        sectionHeader(planSection, "06", "Plan de acción", "Próxima semana");
        actionPlan = textInput(planSection, "Plan de acción de la próxima semana", report.actionPlan, true);
        nextObjectives = textInput(planSection, "Próximos objetivos", report.nextObjectives, true);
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
            int[] goals = KpiScoreGoalConfig.read(requireContext(), "COMMUNITY_MANAGER");
            for (int i = 0; i < CommunityManagerOfficialReport.KEYS.length; i++) {
                CommunityManagerOfficialReport.Indicator item = report.indicators.get(CommunityManagerOfficialReport.KEYS[i]);
                if (item == null) {
                    item = new CommunityManagerOfficialReport.Indicator();
                    report.indicators.put(CommunityManagerOfficialReport.KEYS[i], item);
                }
                item.planned = goals[i];
                item.completed = report.completedFor(i);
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

    private GradientDrawable heroBackground() {
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(115, 30, 212), Color.rgb(55, 16, 117), Color.rgb(29, 12, 57)});
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), Color.rgb(179, 105, 255));
        return bg;
    }

    private void sectionHeader(LinearLayout parent, String number, String title, String subtitle) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = dp(12);
        parent.addView(row, rowLp);
        TextView badge = label(row, number, 12, TEXT, true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(0, 0, 0, 0);
        badge.setBackground(rounded(PURPLE, 11));
        badge.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
        LinearLayout caption = new LinearLayout(requireContext());
        caption.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams captionLp = new LinearLayout.LayoutParams(0, -2, 1);
        captionLp.leftMargin = dp(10);
        row.addView(caption, captionLp);
        label(caption, title, 16, TEXT, true);
        label(caption, subtitle, 11, MUTED, false);
    }

    private void progress(LinearLayout parent, int completed, int goal) {
        LinearLayout rail = new LinearLayout(requireContext());
        rail.setOrientation(LinearLayout.HORIZONTAL);
        rail.setBackground(rounded(Color.rgb(70, 41, 98), 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(6));
        lp.topMargin = dp(7);
        lp.bottomMargin = dp(5);
        parent.addView(rail, lp);
        float ratio = goal <= 0 ? 0 : Math.min(1f, Math.max(0f, completed / (float) goal));
        if (ratio > 0) {
            View fill = new View(requireContext());
            fill.setBackground(rounded(Color.rgb(178, 107, 255), 4));
            rail.addView(fill, new LinearLayout.LayoutParams(0, -1, ratio));
        }
        rail.addView(new View(requireContext()),
                new LinearLayout.LayoutParams(0, -1, Math.max(.001f, 1f - ratio)));
    }

    private void groupTitle(LinearLayout parent, String title) {
        TextView text = label(parent, title, 11, Color.rgb(190, 139, 255), true);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) text.getLayoutParams();
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(4);
        text.setLayoutParams(lp);
    }

    private void activityGroup(LinearLayout parent, CommunityManagerOfficialReport.Day day,
                               boolean scheduled) {
        for (int i = 0; i < activityInputs.length; i++)
            if (isScheduledToday(i) == scheduled) activityRow(parent, day, i);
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

    private void activityRow(LinearLayout parent, CommunityManagerOfficialReport.Day day, int index) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(10), dp(10));
        row.setBackground(rounded(Color.rgb(43, 17, 74), 13));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = dp(7);
        parent.addView(row, rowLp);
        LinearLayout description = new LinearLayout(requireContext());
        description.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, -2, 1);
        textLp.rightMargin = dp(8);
        row.addView(description, textLp);
        label(description, activityName(index), 13, TEXT, true);
        int target = CommunityManagerOfficialReport.DAILY_ACTIVITY_GOALS[selectedDay][index];
        if (target > 0) label(description, "Meta de hoy  ·  " + target, 11,
                Color.rgb(190, 139, 255), true);
        else if (isScheduledToday(index)) label(description, "Según mensajes recibidos", 11,
                Color.rgb(190, 139, 255), true);
        else label(description, "Actividad adicional", 11, MUTED, false);
        activityInputs[index] = number(row, "0", day.counts[index]);
        LinearLayout.LayoutParams fieldLp = (LinearLayout.LayoutParams) activityInputs[index].getLayoutParams();
        fieldLp.width = dp(74);
        fieldLp.height = dp(46);
        fieldLp.topMargin = 0;
        fieldLp.bottomMargin = 0;
        activityInputs[index].setLayoutParams(fieldLp);
        activityInputs[index].setGravity(Gravity.CENTER);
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

    private void monthlyReference(LinearLayout parent) {
        TextView toggle = label(parent, "Ver metas mensuales de referencia  ⌄", 12,
                Color.rgb(190, 139, 255), true);
        toggle.setPadding(dp(6), dp(12), dp(6), dp(8));
        LinearLayout details = new LinearLayout(requireContext());
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(12), dp(8), dp(12), dp(8));
        details.setBackground(rounded(Color.rgb(43, 17, 74), 12));
        details.setVisibility(View.GONE);
        parent.addView(details, new LinearLayout.LayoutParams(-1, -2));
        int[] activities = {0, 3, 1, 2, 5, 8, 6};
        for (int index : activities) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            details.addView(row, new LinearLayout.LayoutParams(-1, -2));
            TextView name = label(row, activityName(index), 12, MUTED, false);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            label(row, Integer.toString(CommunityManagerOfficialReport.MONTHLY_ACTIVITY_GOALS[index]),
                    13, TEXT, true);
        }
        toggle.setOnClickListener(v -> {
            boolean open = details.getVisibility() == View.VISIBLE;
            details.setVisibility(open ? View.GONE : View.VISIBLE);
            toggle.setText(open ? "Ver metas mensuales de referencia  ⌄" :
                    "Ocultar metas mensuales  ⌃");
        });
    }

    private void weeklyKpiTable(LinearLayout parent, int[] goals) {
        LinearLayout table = new LinearLayout(requireContext());
        table.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(12);
        parent.addView(table, lp);
        String[] headers = {"INDICADOR", "META", "HECHO", "%"};
        LinearLayout header = tableRow(table, Color.rgb(104, 25, 188));
        for (int i = 0; i < headers.length; i++)
            tableCell(header, headers[i], i, true, TEXT);
        for (int i = 0; i < CommunityManagerOfficialReport.INDICATORS.length; i++) {
            int goal = goals[i];
            int completed = report.completedFor(i);
            int percent = goal <= 0 ? 0 : Math.min(100, Math.round(100f * completed / goal));
            LinearLayout row = tableRow(table, i % 2 == 0 ? Color.rgb(43, 17, 74) :
                    Color.rgb(35, 13, 62));
            tableCell(row, CommunityManagerOfficialReport.INDICATORS[i], 0, false, TEXT);
            tableCell(row, Integer.toString(goal), 1, false, MUTED);
            tableCell(row, Integer.toString(completed), 2, false, TEXT);
            tableCell(row, percent + "%", 3, false,
                    percent >= 100 ? Color.rgb(111, 232, 172) : Color.rgb(218, 179, 255));
        }
    }

    private LinearLayout tableRow(LinearLayout parent, int background) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(5), dp(4), dp(5), dp(4));
        row.setBackground(rounded(background, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(2);
        parent.addView(row, lp);
        return row;
    }

    private void tableCell(LinearLayout row, String value, int column, boolean header, int color) {
        TextView cell = new TextView(requireContext());
        cell.setText(value);
        cell.setTextColor(color);
        cell.setTextSize(header ? 9 : (column == 0 ? 11 : 12));
        cell.setTypeface(null, header || column > 0 ? Typeface.BOLD : Typeface.NORMAL);
        cell.setGravity(column == 0 ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
        cell.setPadding(dp(3), dp(7), dp(3), dp(7));
        row.addView(cell, new LinearLayout.LayoutParams(0, -2, column == 0 ? 2.7f : 0.8f));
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
