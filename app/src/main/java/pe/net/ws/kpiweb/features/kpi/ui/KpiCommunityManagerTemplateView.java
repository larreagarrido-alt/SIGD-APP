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
    private static final int PURPLE = Color.rgb(94, 16, 185);
    private static final int PALE = Color.rgb(248, 244, 255);
    private static final int BORDER = Color.rgb(213, 196, 242);
    private static final String[] DAYS = {"LUNES", "MARTES", "MIÉRCOLES", "JUEVES", "VIERNES", "SÁBADO"};

    public KpiCommunityManagerTemplateView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setPadding(dp(10), dp(10), dp(10), dp(16));
        setBackgroundColor(Color.WHITE);
        build();
    }

    private void build() {
        LinearLayout hero = block(PURPLE);
        ImageView logo = new ImageView(getContext());
        logo.setImageResource(R.drawable.collab_logo_website_white);
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        logo.setContentDescription("website+ Agencia Creativa");
        hero.addView(logo, new LayoutParams(dp(175), dp(54)));
        text(hero, "CONTENIDOS QUE IMPULSAN MARCAS", 10, Color.rgb(233, 213, 255), true, Gravity.START);
        text(hero, "REPORTE SEMANAL DE PRODUCCIÓN", 17, Color.WHITE, true, Gravity.CENTER);
        text(hero, "COMMUNITY MANAGER", 22, Color.WHITE, true, Gravity.CENTER);

        LinearLayout identity = block(PALE);
        text(identity, "COLABORADOR  __________________________________", 12, INK, true, Gravity.START);
        text(identity, "CARGO  Community Manager     ÁREA  Team Creativo", 12, INK, false, Gravity.START);
        text(identity, "TURNO  Mañana (08:00 a. m. – 01:30 p. m.)", 12, INK, false, Gravity.START);
        text(identity, "RESPONSABLE  Manuel Castillo     JEFE  Gerencia General", 11, INK, false, Gravity.START);
        text(identity, "SEMANA N.º ____    DEL ____ / ____ / 2026    AL ____ / ____ / 2026", 11, INK, true, Gravity.START);

        section("1", "CONTROL DIARIO DE ACTIVIDADES");
        text(this, "Desliza la tabla para ver todas las actividades →", 11, INK, false, Gravity.START);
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
        LinearLayout summary = block(PALE);
        for (String name : CommunityManagerOfficialReport.ACTIVITIES)
            text(summary, name + "     __________", 12, INK, false, Gravity.START);

        section("3", "CUMPLIMIENTO DE KPI SEMANALES");
        text(this, "Resultado y porcentaje se calculan con las cantidades registradas y la meta de cada indicador.",
                11, INK, false, Gravity.START);
        LinearLayout kpis = block(PALE);
        for (int i = 0; i < CommunityManagerOfficialReport.INDICATORS.length; i++) {
            LinearLayout item = new LinearLayout(getContext());
            item.setOrientation(VERTICAL);
            item.setPadding(dp(8), dp(8), dp(8), dp(8));
            if (i % 2 == 0) item.setBackgroundColor(Color.WHITE);
            kpis.addView(item, new LayoutParams(-1, -2));
            text(item, CommunityManagerOfficialReport.INDICATORS[i], 12, INK, true, Gravity.START);
            text(item, "META  ≥ " + CommunityManagerOfficialReport.TARGETS[i] + " %   ·   "
                    + CommunityManagerOfficialReport.FREQUENCIES[i].toUpperCase(),
                    11, PURPLE, true, Gravity.START);
            text(item, "PLANIFICADO ____    REALIZADO ____    RESULTADO ____ %", 11, INK, false, Gravity.START);
        }
        LinearLayout total = block(PURPLE);
        text(total, "CUMPLIMIENTO GENERAL  ____ %", 15, Color.WHITE, true, Gravity.CENTER);
        text(total, "Puntos solo tras la aprobación de Gerencia", 10, Color.WHITE, false, Gravity.CENTER);

        section("4", "LOGROS DE LA SEMANA");
        notes("• ________________________________________________\n• ________________________________________________");
        section("5", "DIFICULTADES / INCIDENCIAS");
        notes("• ________________________________________________\n• ________________________________________________");
        section("6", "PLAN DE ACCIÓN (PRÓXIMA SEMANA)");
        notes("• ________________________________________________\n• ________________________________________________");
        section("", "PRÓXIMOS OBJETIVOS");
        notes("• ________________________________________________\n• ________________________________________________");

        LinearLayout footer = block(PURPLE);
        text(footer, "website+  ·  PLANIFICA  ·  CREA  ·  PUBLICA  ·  INTERACTÚA  ·  ANALIZA  ·  OPTIMIZA",
                11, Color.WHITE, true, Gravity.CENTER);
    }

    private void notes(String value) {
        LinearLayout card = block(PALE);
        text(card, value, 12, INK, false, Gravity.START);
    }

    private void section(String number, String title) {
        LinearLayout bar = block(PURPLE);
        text(bar, (number.isEmpty() ? "" : number + "  ") + title,
                14, Color.WHITE, true, Gravity.START);
    }

    private LinearLayout block(int color) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.setBackground(outline(color));
        LayoutParams params = new LayoutParams(-1, -2);
        params.bottomMargin = dp(9);
        addView(box, params);
        return box;
    }

    private void tableRow(LinearLayout parent, String[] values, int[] widths, boolean header, int row) {
        LinearLayout line = new LinearLayout(getContext());
        line.setOrientation(HORIZONTAL);
        line.setBackgroundColor(header ? PURPLE : row % 2 == 0 ? PALE : Color.WHITE);
        parent.addView(line, new LayoutParams(-2, -2));
        for (int i = 0; i < values.length; i++) {
            TextView cell = text(line, values[i], header ? 10 : 11,
                    header ? Color.WHITE : INK, header || i == 0, Gravity.CENTER);
            cell.setLayoutParams(new LayoutParams(dp(widths[i]), -2));
            cell.setMinHeight(dp(header ? 52 : 40));
            cell.setPadding(dp(4), dp(6), dp(4), dp(6));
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
        if (color != PURPLE) bg.setStroke(dp(1), BORDER);
        return bg;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
