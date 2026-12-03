package pe.net.ws.kpiweb.features.kpi.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.features.kpi.community.model.CommunityManagerOfficialReport;

/** Editable, responsive rendition of the six sections of the approved CM sheet. */
public final class KpiCommunityManagerTemplateView extends LinearLayout {
    private static final int INK = Color.rgb(41, 19, 83);
    private static final int PURPLE = Color.rgb(76, 29, 149);
    private static final int NAVY = Color.rgb(46, 42, 114);
    private static final int PALE = Color.rgb(248, 244, 255);
    private static final int BORDER = Color.rgb(213, 196, 242);
    private static final String[] DAYS = {"LUNES", "MARTES", "MIÉRCOLES", "JUEVES", "VIERNES", "SÁBADO"};

    public KpiCommunityManagerTemplateView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setPadding(dp(6), dp(8), dp(6), dp(14));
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
        hero.addView(logo, new LayoutParams(dp(48), dp(48)));
        LinearLayout heading = new LinearLayout(getContext());
        heading.setOrientation(VERTICAL);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(0, -2, 1);
        headingParams.leftMargin = dp(5);
        hero.addView(heading, headingParams);
        text(heading, "REPORTE SEMANAL DE PRODUCCIÓN", 11, NAVY, true, Gravity.CENTER);
        text(heading, "COMMUNITY MANAGER", 15, PURPLE, true, Gravity.CENTER);
        text(heading, "GESTIONA REDES · PUBLICA · INTERACTÚA", 7, NAVY, true, Gravity.CENTER);
        LinearLayout period = new LinearLayout(getContext());
        period.setOrientation(VERTICAL);
        period.setPadding(dp(3), dp(3), dp(3), dp(3));
        period.setBackground(outline(PALE));
        hero.addView(period, new LayoutParams(dp(76), -2));
        text(period, "SEMANA N.º ___", 8, NAVY, true, Gravity.CENTER);
        text(period, "Del __ / __ / __", 7, INK, false, Gravity.CENTER);
        text(period, "al  __ / __ / __", 7, INK, false, Gravity.CENTER);

        LinearLayout identity = block(Color.WHITE);
        text(identity, "Colaborador: ____________________________________", 10, INK, true, Gravity.START);
        text(identity, "Cargo: Community Manager     Área: Team Creativo", 9, INK, false, Gravity.START);
        text(identity, "Turno: Mañana (08:00 a. m. – 01:30 p. m.)", 9, INK, false, Gravity.START);
        text(identity, "Responsable: Manuel Castillo     Jefe: Gerencia General", 9, INK, false, Gravity.START);

        section("1", "CONTROL DIARIO DE ACTIVIDADES");
        text(this, "Desliza para consultar las columnas de cada día →", 9, INK, false, Gravity.START);
        HorizontalScrollView dailyScroll = new HorizontalScrollView(getContext());
        dailyScroll.setHorizontalScrollBarEnabled(true);
        LinearLayout dailyTable = new LinearLayout(getContext());
        dailyTable.setOrientation(VERTICAL);
        dailyTable.setBackground(outline(Color.WHITE));
        String[] headers = {"DÍA", "CUENTAS", "COPYS", "GUIONES", "CRONOGRAMA", "MENSAJES",
                "ADS", "REUNIONES", "GRABACIONES", "REVISIÓN", "OBSERVACIONES"};
        int[] widths = {95, 84, 74, 76, 105, 86, 74, 90, 105, 90, 180};
        tableRow(dailyTable, headers, widths, true, 0);
        for (int i = 0; i < DAYS.length; i++) {
            String[] values = new String[headers.length];
            values[0] = DAYS[i];
            for (int c = 1; c < values.length; c++) values[c] = "________";
            tableRow(dailyTable, values, widths, false, i);
        }
        dailyScroll.addView(dailyTable);
        addView(dailyScroll, new LayoutParams(-1, -2));

        section("2", "RESUMEN SEMANAL");
        LinearLayout summary = block(Color.WHITE);
        for (String name : CommunityManagerOfficialReport.ACTIVITIES)
            text(summary, name + "   __________", 10, INK, false, Gravity.START);

        section("3", "CUMPLIMIENTO DE KPI SEMANALES");
        text(this, "El resultado se calcula con las cantidades registradas y la meta oficial.",
                9, INK, false, Gravity.START);
        HorizontalScrollView kpiScroll = new HorizontalScrollView(getContext());
        LinearLayout kpis = new LinearLayout(getContext());
        kpis.setOrientation(VERTICAL);
        kpis.setBackground(outline(Color.WHITE));
        int[] kpiWidths = {270, 75, 75, 90};
        tableRow(kpis, new String[]{"INDICADOR", "META", "RESULTADO", "% CUMPLIMIENTO"}, kpiWidths, true, 0);
        for (int i = 0; i < CommunityManagerOfficialReport.INDICATORS.length; i++) {
            String target = (CommunityManagerOfficialReport.TARGETS[i] == 100 ? "" : "≥ ")
                    + CommunityManagerOfficialReport.TARGETS[i] + "%";
            tableRow(kpis, new String[]{CommunityManagerOfficialReport.INDICATORS[i], target,
                    "____", "____ %"}, kpiWidths, false, i);
        }
        kpiScroll.addView(kpis);
        addView(kpiScroll, new LayoutParams(-1, -2));
        LinearLayout total = block(PALE);
        text(total, "CUMPLIMIENTO GENERAL  ____ %", 12, NAVY, true, Gravity.CENTER);
        text(total, "Puntos después de la aprobación de Gerencia", 9, INK, false, Gravity.CENTER);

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
                10, Color.WHITE, true, Gravity.CENTER);
    }

    private void notes(String value) {
        LinearLayout card = block(Color.WHITE);
        text(card, value, 10, INK, false, Gravity.START);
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
            TextView badge = text(bar, number, 10, Color.WHITE, true, Gravity.CENTER);
            badge.setBackground(outline(NAVY));
            badge.setLayoutParams(new LayoutParams(dp(22), dp(22)));
        }
        TextView titleView = text(bar, title, 11, NAVY, true, Gravity.START);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.leftMargin = dp(6);
        titleView.setLayoutParams(titleParams);
    }

    private LinearLayout block(int color) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setPadding(dp(7), dp(5), dp(7), dp(5));
        box.setBackground(outline(color));
        LayoutParams params = new LayoutParams(-1, -2);
        params.bottomMargin = dp(5);
        addView(box, params);
        return box;
    }

    private void tableRow(LinearLayout parent, String[] values, int[] widths, boolean header, int row) {
        LinearLayout line = new LinearLayout(getContext());
        line.setOrientation(HORIZONTAL);
        line.setBackgroundColor(header ? NAVY : row % 2 == 0 ? PALE : Color.WHITE);
        parent.addView(line, new LayoutParams(-2, -2));
        for (int i = 0; i < values.length; i++) {
            TextView cell = text(line, values[i], header ? 9 : 9,
                    header ? Color.WHITE : INK, header || i == 0, Gravity.CENTER);
            cell.setLayoutParams(new LayoutParams(dp(widths[i]), -2));
            cell.setMinHeight(dp(header ? 38 : 28));
            cell.setPadding(dp(3), dp(4), dp(3), dp(4));
            View divider = new View(getContext());
            divider.setBackgroundColor(BORDER);
            line.addView(divider, new LayoutParams(dp(1), -1));
        }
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
