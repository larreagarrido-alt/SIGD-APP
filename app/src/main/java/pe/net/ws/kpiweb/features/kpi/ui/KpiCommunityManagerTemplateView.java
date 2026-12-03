package pe.net.ws.kpiweb.features.kpi.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.features.kpi.community.model.CommunityManagerOfficialReport;
import pe.net.ws.kpiweb.features.kpi.data.KpiScoreGoalConfig;

/** Editable, responsive rendition of the six sections of the approved CM sheet. */
public final class KpiCommunityManagerTemplateView extends LinearLayout {
    private static final int INK = Color.rgb(41, 19, 83);
    private static final int PURPLE = Color.rgb(76, 29, 149);
    private static final int NAVY = Color.rgb(46, 42, 114);
    private static final int PALE = Color.rgb(248, 244, 255);
    private static final int BORDER = Color.rgb(213, 196, 242);
    private static final String[] DAYS = {"LUNES", "MARTES", "MIÉRCOLES", "JUEVES", "VIERNES", "SÁBADO"};
    private final TextView[] goalCells = new TextView[CommunityManagerOfficialReport.TARGETS.length];
    private final TextView[] dailyGoalCells = new TextView[10];
    private final TextView[] planGoalCells = new TextView[3];
    private Runnable goalEditorLauncher;

    public KpiCommunityManagerTemplateView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setPadding(dp(6), dp(6), dp(6), dp(10));
        setBackgroundColor(Color.WHITE);
        build();
    }

    private void build() {
        LinearLayout hero = new LinearLayout(getContext());
        hero.setOrientation(HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams heroParams = new LayoutParams(-1, -2);
        heroParams.bottomMargin = dp(5);
        addView(hero, heroParams);
        ImageView logo = new ImageView(getContext());
        logo.setImageResource(R.drawable.sigd_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("SIGD");
        hero.addView(logo, new LayoutParams(dp(42), dp(42)));
        LinearLayout heading = new LinearLayout(getContext());
        heading.setOrientation(VERTICAL);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(0, -2, 1);
        headingParams.leftMargin = dp(5);
        hero.addView(heading, headingParams);
        text(heading, "REPORTE SEMANAL DE PRODUCCIÓN", 10, NAVY, true, Gravity.CENTER);
        text(heading, "COMMUNITY MANAGER", 13, PURPLE, true, Gravity.CENTER);
        text(heading, "GESTIONA REDES · PUBLICA · INTERACTÚA", 6, NAVY, true, Gravity.CENTER);
        LinearLayout period = new LinearLayout(getContext());
        period.setOrientation(VERTICAL);
        period.setPadding(dp(3), dp(3), dp(3), dp(3));
        period.setBackground(outline(PALE));
        hero.addView(period, new LayoutParams(dp(72), -2));
        text(period, "SEMANA N.º ___", 7, NAVY, true, Gravity.CENTER);
        text(period, "Del __ / __ / __", 6, INK, false, Gravity.CENTER);
        text(period, "al  __ / __ / __", 6, INK, false, Gravity.CENTER);

        LinearLayout identity = block(Color.WHITE);
        text(identity, "Colaborador: ____________________________________", 8, INK, true, Gravity.START);
        text(identity, "Cargo: Community Manager     Área: Team Creativo", 7, INK, false, Gravity.START);
        text(identity, "Turno: Mañana (08:00 a. m. – 01:30 p. m.)", 7, INK, false, Gravity.START);
        text(identity, "Responsable: Manuel Castillo     Jefe: Gerencia General", 7, INK, false, Gravity.START);

        section("1", "CONTROL DIARIO DE ACTIVIDADES");
        int[] goals = KpiScoreGoalConfig.read(getContext(), "COMMUNITY_MANAGER");
        LinearLayout officialPlan = block(PALE);
        text(officialPlan, "PLAN OFICIAL · LUNES A SÁBADO", 9, NAVY, true, Gravity.START);
        text(officialPlan, "Cada jornada: revisar cuentas, mensajes y comentarios; crear y coordinar contenidos; seguir publicaciones y campañas; verificar calidad y registrar el reporte.",
                8, INK, false, Gravity.START);
        planGoalCells[0] = text(officialPlan, "Cada día: 2 cuentas · 1 revisión de calidad", 8, PURPLE, true, Gravity.START);
        planGoalCells[1] = text(officialPlan, "Semana: " + goals[1] + " publicaciones · " + goals[3]
                + " copys · " + goals[4] + " guiones", 8, PURPLE, true, Gravity.START);
        planGoalCells[2] = text(officialPlan, "Semana: " + goals[2] + " cronogramas · "
                + goals[5] + " campañas ADS · " + goals[6] + " coordinaciones", 8, PURPLE, true, Gravity.START);
        LinearLayout quantityPlan = block(Color.WHITE);
        text(quantityPlan, "METAS DE CANTIDAD OFICIALES · SEMANA / MES", 9, NAVY, true, Gravity.START);
        int[] officialActivities = {0, 9, 3, 1, 2, 5, 6, 8};
        for (int i = 0; i < officialActivities.length; i++) {
            int index = officialActivities[i];
            TextView item = text(quantityPlan,
                    CommunityManagerOfficialReport.ACTIVITIES[index] + ": "
                            + goals[i]
                    + " por semana"
                    + (CommunityManagerOfficialReport.MONTHLY_ACTIVITY_GOALS[index] > 0
                    ? " · " + CommunityManagerOfficialReport.MONTHLY_ACTIVITY_GOALS[index] + " por mes"
                    : ""), 7, INK, false, Gravity.START);
            item.setOnClickListener(v -> { if (goalEditorLauncher != null) goalEditorLauncher.run(); });
        }
        // Keep every daily indicator visible on the page, as in the other official sheets.
        LinearLayout dailyTable = new LinearLayout(getContext());
        dailyTable.setOrientation(VERTICAL);
        dailyTable.setBackground(outline(Color.WHITE));
        String[] headers = {"DÍA", "CUENTAS", "COPYS", "GUIONES", "CRONO.", "MENSAJES",
                "ADS", "REUNIONES", "GRABAC.", "REVISIÓN", "PUBLIC.", "OBS."};
        float[] widths = {.9f, .9f, .75f, .75f, 1f, .85f, .7f, .9f, 1f, .85f, .85f, 1.5f};
        tableRow(dailyTable, headers, widths, true, 0);
        String[] dailyGoals = {"SEMANA", goal(goals[0], ""), goal(goals[3], ""),
                goal(goals[4], ""), goal(goals[2], ""), "—",
                goal(goals[5], ""), goal(goals[6], ""), "2", goal(goals[7], ""),
                goal(goals[1], ""), "—"};
        TextView[] dailyMetaRow = tableRow(dailyTable, dailyGoals, widths, false, 1);
        for (int i = 1; i <= 10; i++) dailyGoalCells[i - 1] = dailyMetaRow[i];
        dailyMetaRow[10].setTag("cm_official_fixed_goal");
        for (int i = 0; i < DAYS.length; i++) {
            String[] values = new String[headers.length];
            values[0] = DAYS[i];
            for (int c = 1; c < values.length; c++) values[c] = "—";
            tableRow(dailyTable, values, widths, false, i);
            TextView plan = text(dailyTable, DAYS[i] + " · Meta: " + dailyPlanLabel(i),
                    7, NAVY, true, Gravity.START);
            plan.setPadding(dp(5), dp(3), dp(5), dp(3));
            plan.setBackgroundColor(PALE);
        }
        addView(dailyTable, new LayoutParams(-1, -2));
        text(this, "Las rayas de la tabla son resultados por registrar. D diario · S semanal · M mensual · C por campaña. "
                + "Las cantidades planificadas dependen del trabajo asignado.", 7, INK, false, Gravity.START);

        section("2", "RESUMEN SEMANAL");
        LinearLayout summary = block(Color.WHITE);
        text(summary, "Totales calculados a partir de los seis días registrados", 7, NAVY, true, Gravity.START);
        for (int i = 0; i < CommunityManagerOfficialReport.ACTIVITIES.length; i++) {
            LinearLayout item = new LinearLayout(getContext());
            item.setOrientation(HORIZONTAL);
            summary.addView(item, new LayoutParams(-1, -2));
            TextView name = text(item, CommunityManagerOfficialReport.ACTIVITIES[i], 7, INK, false, Gravity.START);
            name.setTag("cm_activity_" + i);
            name.setLayoutParams(new LayoutParams(0, -2, 1));
            TextView result = text(item, "—", 7, INK, false, Gravity.END);
            result.setLayoutParams(new LayoutParams(dp(24), -2));
        }

        section("3", "CUMPLIMIENTO DE KPI SEMANALES");
        text(this, "Resultado calculado con actividades registradas y meta oficial.",
                7, INK, false, Gravity.START);
        LinearLayout kpis = new LinearLayout(getContext());
        kpis.setOrientation(VERTICAL);
        kpis.setBackground(outline(Color.WHITE));
        float[] kpiWidths = {3.4f, .9f, 1f, 1.2f};
        tableRow(kpis, new String[]{"INDICADOR", "META", "RESULTADO", "% CUMPLIMIENTO"}, kpiWidths, true, 0);
        for (int i = 0; i < CommunityManagerOfficialReport.INDICATORS.length; i++) {
            TextView[] row = tableRow(kpis, new String[]{CommunityManagerOfficialReport.INDICATORS[i]
                    + " · " + CommunityManagerOfficialReport.FREQUENCIES[i], goal(goals[i], ""),
                    "—", "—"}, kpiWidths, false, i);
            row[0].setTag("cm_indicator_" + i);
            goalCells[i] = row[1];
        }
        addView(kpis, new LayoutParams(-1, -2));
        LinearLayout total = block(PALE);
        text(total, "CUMPLIMIENTO GENERAL  ____ %", 9, NAVY, true, Gravity.CENTER);
        text(total, "Puntos después de la aprobación de Gerencia", 7, INK, false, Gravity.CENTER);

        section("4", "LOGROS DE LA SEMANA");
        notes("• ________________________________________________\n• ________________________________________________");
        section("5", "DIFICULTADES / INCIDENCIAS");
        notes("• ________________________________________________\n• ________________________________________________");
        section("6", "PLAN DE ACCIÓN (PRÓXIMA SEMANA)");
        notes("• ________________________________________________\n• ________________________________________________");
        section("", "PRÓXIMOS OBJETIVOS");
        notes("• ________________________________________________\n• ________________________________________________");

        LinearLayout footer = block(NAVY);
        text(footer, "SIGD  ·  PLANIFICA  ·  CREA  ·  PUBLICA  ·  INTERACTÚA  ·  ANALIZA  ·  OPTIMIZA",
                8, Color.WHITE, true, Gravity.CENTER);
    }

    private void notes(String value) {
        LinearLayout card = block(Color.WHITE);
        text(card, value, 7, INK, false, Gravity.START);
    }

    private void section(String number, String title) {
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams params = new LayoutParams(-1, -2);
        params.topMargin = dp(6);
        params.bottomMargin = dp(4);
        addView(bar, params);
        if (!number.isEmpty()) {
            TextView badge = text(bar, number, 9, NAVY, true, Gravity.CENTER);
            GradientDrawable badgeBackground = outline(Color.WHITE);
            badgeBackground.setStroke(dp(1), NAVY);
            badge.setBackground(badgeBackground);
            badge.setLayoutParams(new LayoutParams(dp(16), dp(16)));
            badge.setPadding(0, 0, 0, 0);
        }
        TextView titleView = text(bar, title, 8, Color.WHITE, true, Gravity.CENTER_VERTICAL);
        titleView.setBackgroundColor(PURPLE);
        titleView.setPadding(dp(5), dp(2), dp(5), dp(2));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.leftMargin = dp(6);
        titleView.setLayoutParams(titleParams);
    }

    private LinearLayout block(int color) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setPadding(dp(5), dp(3), dp(5), dp(3));
        box.setBackground(outline(color));
        LayoutParams params = new LayoutParams(-1, -2);
        params.bottomMargin = dp(5);
        addView(box, params);
        return box;
    }

    public void setGoalEditorLauncher(Runnable launcher) {
        goalEditorLauncher = launcher;
        restoreGoalEditorLauncher();
    }

    public void restoreGoalEditorLauncher() {
        if (goalEditorLauncher == null) return;
        View.OnClickListener openGoals = v -> {
            if (goalEditorLauncher != null) goalEditorLauncher.run();
        };
        for (TextView cell : goalCells) {
            if (cell != null) cell.setOnClickListener(openGoals);
        }
        for (int i = 0; i < dailyGoalCells.length; i++) {
            TextView cell = dailyGoalCells[i];
            if (cell != null && !"—".contentEquals(cell.getText())) cell.setOnClickListener(openGoals);
        }
        for (TextView cell : planGoalCells) {
            if (cell != null) cell.setOnClickListener(openGoals);
        }
    }

    private String goal(int value, String period) {
        return value + (period.isEmpty() ? "" : " " + period);
    }

    private String dailyPlanLabel(int day) {
        String[] shortNames = {"cuentas", "copys", "guiones", "cronogramas", "mensajes",
                "ADS", "coordinaciones", "sesión fotográfica", "revisión", "publicaciones"};
        StringBuilder label = new StringBuilder();
        for (int i = 0; i < shortNames.length; i++) {
            int target = CommunityManagerOfficialReport.DAILY_ACTIVITY_GOALS[day][i];
            if (target <= 0) continue;
            if (label.length() > 0) label.append(" · ");
            label.append(target).append(' ').append(shortNames[i]);
        }
        if (day == 1 || day == 3) label.append(" · responder e interactuar con leads");
        return label.toString();
    }

    private TextView[] tableRow(LinearLayout parent, String[] values, float[] widths, boolean header, int row) {
        LinearLayout line = new LinearLayout(getContext());
        line.setOrientation(HORIZONTAL);
        line.setBackgroundColor(header ? NAVY : row % 2 == 0 ? PALE : Color.WHITE);
        parent.addView(line, new LayoutParams(-1, -2));
        TextView[] cells = new TextView[values.length];
        for (int i = 0; i < values.length; i++) {
            TextView cell = text(line, values[i], header ? 6 : (i == 0 ? 5 : 6),
                    header ? Color.WHITE : INK, header || i == 0, Gravity.CENTER);
            cells[i] = cell;
            cell.setLayoutParams(new LayoutParams(0, -2, widths[i]));
            cell.setMinHeight(dp(header ? 22 : 18));
            cell.setIncludeFontPadding(false);
            cell.setPadding(dp(1), 0, dp(1), 0);
            View divider = new View(getContext());
            divider.setBackgroundColor(BORDER);
            line.addView(divider, new LayoutParams(dp(1), -1));
        }
        return cells;
    }

    private TextView text(LinearLayout parent, String value, int size, int color,
                          boolean bold, int gravity) {
        TextView label = new TextView(getContext());
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setGravity(gravity);
        label.setPadding(0, dp(3), 0, dp(3));
        if (bold) label.setTypeface(null, Typeface.BOLD);
        parent.addView(label, new LayoutParams(-1, -2));
        return label;
    }

    private GradientDrawable outline(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(10));
        if (color != PURPLE && color != NAVY) bg.setStroke(dp(1), BORDER);
        return bg;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
