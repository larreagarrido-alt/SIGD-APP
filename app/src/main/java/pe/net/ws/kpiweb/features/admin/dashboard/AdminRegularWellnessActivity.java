package pe.net.ws.kpiweb.features.admin.dashboard;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.network.ApiClient;
import pe.net.ws.kpiweb.core.network.ApiResponse;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.common.SigdSelectionSheet;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Shared administrative dashboard for Dani's original weekly and monthly questionnaires.
 * Only aggregate data from the privacy-filtered server endpoint is rendered here.
 */
public final class AdminRegularWellnessActivity extends AppCompatActivity {
    public static final String EXTRA_KIND = "kind";
    private static final Locale ES = new Locale("es", "PE");
    private final Calendar period = Calendar.getInstance(TimeZone.getTimeZone("America/Lima"), ES);
    private String kind, token;
    private int userId, agencyId, cargoId;
    private JsonArray agencies = new JsonArray(), cargos = new JsonArray();
    private Call<ApiResponse<JsonObject>> activeCall;
    private TextView periodTitle, periodRange, agencyValue, cargoValue, status;
    private TextView eligibleValue, completedValue, pendingValue, percentValue, participationDetail;
    private CircularProgressIndicator ring;
    private LinearLayout results, evolution;

    @Override protected void onCreate(@Nullable Bundle state) {
        pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper.applySavedTheme(this);
        super.onCreate(state);
        pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper.setupSystemBars(this);
        kind = "MENSUAL".equals(getIntent().getStringExtra(EXTRA_KIND)) ? "MENSUAL" : "SEMANAL";
        SessionManager session = new SessionManager(this);
        token = session.getBearerToken();
        userId = session.getUserId();
        period.setFirstDayOfWeek(Calendar.MONDAY);
        period.setMinimalDaysInFirstWeek(4);
        buildView();
        refresh();
    }

    private boolean weekly() { return "SEMANAL".equals(kind); }
    private String periodKey() {
        return weekly() ? String.format(Locale.US, "%04d-W%02d", period.getWeekYear(),
                period.get(Calendar.WEEK_OF_YEAR))
                : String.format(Locale.US, "%04d-%02d", period.get(Calendar.YEAR),
                period.get(Calendar.MONTH) + 1);
    }

    private void buildView() {
        LinearLayout screen = column();
        screen.setBackgroundColor(getColor(R.color.admin_bg_main));
        screen.setFitsSystemWindows(true);
        setContentView(screen);

        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(10), dp(16), dp(10));
        header.setBackgroundResource(R.drawable.admin_bg_header_gradient);
        ImageView back = icon(R.drawable.admin_ic_chevron_left, getColor(R.color.admin_text_primary));
        back.setBackgroundResource(R.drawable.admin_bg_circle_icon_button);
        back.setPadding(dp(11), dp(11), dp(11), dp(11));
        back.setContentDescription("Volver");
        header.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(v -> finish());
        LinearLayout heading = column();
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, -2, 1);
        hp.leftMargin = dp(12);
        header.addView(heading, hp);
        heading.addView(text("Evaluación " + (weekly() ? "semanal" : "mensual"), 19, true,
                getColor(R.color.admin_text_primary)));
        heading.addView(text("Seguimiento del bienestar del equipo", 11.5f, false,
                getColor(R.color.admin_text_secondary)));
        ImageView refresh = icon(R.drawable.admin_ic_refresh, getColor(R.color.admin_purple_accent));
        refresh.setBackgroundResource(R.drawable.admin_bg_circle_icon_button);
        refresh.setPadding(dp(10), dp(10), dp(10), dp(10));
        refresh.setContentDescription("Actualizar datos");
        header.addView(refresh, new LinearLayout.LayoutParams(dp(40), dp(40)));
        refresh.setOnClickListener(v -> refresh());
        screen.addView(header);

        NestedScrollView scroll = new NestedScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = column();
        content.setPadding(dp(16), dp(16), dp(16), dp(28));
        scroll.addView(content);
        buildPeriod(content);
        buildFilters(content);
        status = text("", 12, false, getColor(R.color.admin_text_secondary));
        status.setPadding(dp(12), dp(10), dp(12), dp(10));
        status.setBackground(cardBg());
        LinearLayout.LayoutParams sp = marginTop(10);
        content.addView(status, sp);
        status.setOnClickListener(v -> refresh());
        buildSummary(content);
        buildParticipation(content);
        sectionTitle(content, "RESULTADOS DEL PERÍODO", R.drawable.admin_ic_chart_pie);
        results = sectionCard(content);
        sectionTitle(content, weekly() ? "EVOLUCIÓN SEMANAL" : "EVOLUCIÓN MENSUAL",
                R.drawable.admin_ic_chart_line);
        evolution = sectionCard(content);
        buildPrivacy(content);
        AdminTypography.apply(this, screen);
    }

    private void buildPeriod(LinearLayout parent) {
        LinearLayout card = column();
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(cardBg());
        parent.addView(card);
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(line);
        ImageView previous = icon(R.drawable.admin_ic_chevron_left, getColor(R.color.admin_purple_accent));
        previous.setPadding(dp(9), dp(9), dp(9), dp(9));
        previous.setContentDescription(weekly() ? "Semana anterior" : "Mes anterior");
        line.addView(previous, new LinearLayout.LayoutParams(dp(38), dp(38)));
        previous.setOnClickListener(v -> shift(-1));
        LinearLayout selected = column();
        selected.setGravity(Gravity.CENTER);
        line.addView(selected, new LinearLayout.LayoutParams(0, -2, 1));
        periodTitle = text("", 15, true, getColor(R.color.admin_text_primary));
        periodTitle.setGravity(Gravity.CENTER);
        selected.addView(periodTitle);
        periodRange = text("", 11, false, getColor(R.color.admin_text_secondary));
        periodRange.setGravity(Gravity.CENTER);
        selected.addView(periodRange);
        selected.setOnClickListener(v -> showPeriodPicker());
        selected.setContentDescription("Elegir período");
        ImageView next = icon(R.drawable.admin_ic_chevron_right, getColor(R.color.admin_purple_accent));
        next.setPadding(dp(9), dp(9), dp(9), dp(9));
        next.setContentDescription(weekly() ? "Semana siguiente" : "Mes siguiente");
        line.addView(next, new LinearLayout.LayoutParams(dp(38), dp(38)));
        next.setOnClickListener(v -> shift(1));
        LinearLayout shortcuts = row();
        shortcuts.setGravity(Gravity.CENTER);
        card.addView(shortcuts);
        TextView choose = action("▦  Elegir " + (weekly() ? "semana" : "mes"));
        shortcuts.addView(choose);
        choose.setOnClickListener(v -> showPeriodPicker());
        TextView current = action(weekly() ? "Semana actual" : "Mes actual");
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.leftMargin = dp(15);
        shortcuts.addView(current, cp);
        current.setOnClickListener(v -> {
            period.setTimeInMillis(Calendar.getInstance(TimeZone.getTimeZone("America/Lima")).getTimeInMillis());
            refresh();
        });
        updatePeriodLabel();
    }

    private void buildFilters(LinearLayout parent) {
        LinearLayout filters = row();
        filters.setBaselineAligned(false);
        LinearLayout.LayoutParams fp = marginTop(10);
        parent.addView(filters, fp);
        agencyValue = filter(filters, "AGENCIA", "Todas", R.drawable.admin_ic_building,
                getColor(R.color.admin_purple_accent), true);
        cargoValue = filter(filters, "CARGO", "Todos", R.drawable.kpi_ic_briefcase,
                0xFF55D5E0, false);
        agencyValue.getRootView();
        LinearLayout reset = row();
        reset.setGravity(Gravity.END);
        parent.addView(reset);
        TextView clear = action("Restablecer filtros");
        reset.addView(clear);
        clear.setOnClickListener(v -> {
            agencyId = 0; cargoId = 0;
            agencyValue.setText("Todas"); cargoValue.setText("Todos");
            refresh();
        });
    }

    private TextView filter(LinearLayout parent, String name, String value, int iconRes,
                            int accent, boolean agency) {
        LinearLayout box = row();
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(9), dp(10), dp(9), dp(10));
        box.setBackground(cardBg());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(60), 1);
        if (!agency) bp.leftMargin = dp(8);
        parent.addView(box, bp);
        ImageView image = icon(iconRes, accent);
        box.addView(image, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout labels = column();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.leftMargin = dp(7);
        box.addView(labels, lp);
        labels.addView(text(name, 10, true, getColor(R.color.admin_text_secondary)));
        TextView choice = text(value, 12, true, getColor(R.color.admin_text_primary));
        choice.setSingleLine(true);
        choice.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(choice);
        ImageView arrow = icon(R.drawable.admin_ic_chevron_down,
                getColor(R.color.admin_text_secondary));
        box.addView(arrow, new LinearLayout.LayoutParams(dp(14), dp(14)));
        box.setContentDescription("Filtrar por " + name.toLowerCase(ES));
        box.setOnClickListener(v -> { if (agency) selectAgency(); else selectCargo(); });
        return choice;
    }

    private void buildSummary(LinearLayout parent) {
        sectionTitle(parent, "RESUMEN DE PARTICIPACIÓN", R.drawable.admin_ic_users_round);
        LinearLayout row = row();
        row.setBaselineAligned(false);
        parent.addView(row);
        eligibleValue = stat(row, "Elegibles", R.drawable.admin_ic_users_round,
                0xFFC58CFF, true);
        completedValue = stat(row, "Completadas", R.drawable.collab_ic_notif_clipboard_check,
                0xFF57D6A0, false);
        pendingValue = stat(row, "Pendientes", R.drawable.collaborator_ic_clock,
                0xFFFFC66E, false);
    }

    private TextView stat(LinearLayout parent, String title, int iconRes, int accent, boolean first) {
        LinearLayout card = column();
        card.setPadding(dp(10), dp(10), dp(8), dp(9));
        card.setBackground(cardBg());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(96), 1);
        if (!first) lp.leftMargin = dp(7);
        parent.addView(card, lp);
        ImageView icon = icon(iconRes, accent);
        card.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView value = text("—", 23, true, getColor(R.color.admin_text_primary));
        LinearLayout.LayoutParams vp = marginTop(4);
        card.addView(value, vp);
        card.addView(text(title, 10.5f, false, getColor(R.color.admin_text_secondary)));
        return value;
    }

    private void buildParticipation(LinearLayout parent) {
        LinearLayout card = column();
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(cardBg());
        LinearLayout.LayoutParams cp = marginTop(10);
        parent.addView(card, cp);
        card.addView(text("Participación del equipo", 15, true,
                getColor(R.color.admin_text_primary)));
        LinearLayout body = row();
        body.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bp = marginTop(10);
        card.addView(body, bp);
        FrameLayout donut = new FrameLayout(this);
        body.addView(donut, new LinearLayout.LayoutParams(dp(98), dp(98)));
        ring = new CircularProgressIndicator(this);
        ring.setIndicatorSize(dp(94));
        ring.setTrackThickness(dp(7));
        ring.setIndicatorColor(getColor(R.color.admin_purple_primary));
        ring.setTrackColor(getColor(R.color.admin_border));
        ring.setMax(100);
        donut.addView(ring, new FrameLayout.LayoutParams(dp(98), dp(98), Gravity.CENTER));
        percentValue = text("—", 19, true, getColor(R.color.admin_purple_accent));
        percentValue.setGravity(Gravity.CENTER);
        donut.addView(percentValue, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        participationDetail = text("Completadas / elegibles · Cuestionario de bienestar",
                12, false, getColor(R.color.admin_text_secondary));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(0, -2, 1);
        dp.leftMargin = dp(16);
        body.addView(participationDetail, dp);
        card.addView(text("La participación no es una puntuación de salud mental.",
                11, false, getColor(R.color.admin_text_secondary)), marginTop(9));
    }

    private void buildPrivacy(LinearLayout parent) {
        LinearLayout card = row();
        card.setGravity(Gravity.TOP);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(cardBg());
        LinearLayout.LayoutParams cp = marginTop(18);
        parent.addView(card, cp);
        card.addView(icon(R.drawable.admin_ic_shield_check, 0xFF57D6A0),
                new LinearLayout.LayoutParams(dp(23), dp(23)));
        LinearLayout words = column();
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -2, 1);
        wp.leftMargin = dp(11);
        card.addView(words, wp);
        words.addView(text("Privacidad protegida", 14, true,
                getColor(R.color.admin_text_primary)));
        words.addView(text("Los resultados se presentan de forma agregada. La participación no representa una puntuación de salud mental y las respuestas personales permanecen protegidas.",
                11.5f, false, getColor(R.color.admin_text_secondary)), marginTop(4));
    }

    private void selectAgency() {
        List<SigdSelectionSheet.Option> items = new ArrayList<>();
        items.add(new SigdSelectionSheet.Option(0, "Todas las agencias", "Sin filtro",
                R.drawable.admin_ic_building, 0xFFC58CFF, 0));
        for (JsonElement element : agencies) {
            if (!element.isJsonObject()) continue;
            JsonObject row = element.getAsJsonObject();
            int id = integer(row, "id_agencia", 0);
            if (id > 0) items.add(new SigdSelectionSheet.Option(id, value(row, "nombre"),
                    "Agencia", R.drawable.admin_ic_building, 0xFFC58CFF, 0));
        }
        SigdSelectionSheet.show(this, "Seleccionar agencia", "Agencias registradas en Asistencias",
                items, false, Collections.singleton(agencyId), ids -> {
                    if (ids.isEmpty()) return;
                    agencyId = ids.iterator().next();
                    agencyValue.setText(agencyId == 0 ? "Todas" : name(agencies, "id_agencia", agencyId));
                    refresh();
                });
    }

    private void selectCargo() {
        List<SigdSelectionSheet.Option> items = new ArrayList<>();
        items.add(new SigdSelectionSheet.Option(0, "Todos los cargos", "Sin filtro",
                R.drawable.kpi_ic_briefcase, 0xFF55D5E0, 0));
        for (JsonElement element : cargos) {
            if (!element.isJsonObject()) continue;
            JsonObject row = element.getAsJsonObject();
            int id = integer(row, "id_cargo", 0);
            if (id > 0) items.add(new SigdSelectionSheet.Option(id, value(row, "nombre"),
                    "Cargo", R.drawable.kpi_ic_briefcase, 0xFF55D5E0, 0));
        }
        SigdSelectionSheet.show(this, "Seleccionar cargo", "Cargos registrados en Asistencias",
                items, false, Collections.singleton(cargoId), ids -> {
                    if (ids.isEmpty()) return;
                    cargoId = ids.iterator().next();
                    cargoValue.setText(cargoId == 0 ? "Todos" : name(cargos, "id_cargo", cargoId));
                    refresh();
                });
    }

    private String name(JsonArray rows, String idKey, int id) {
        for (JsonElement element : rows) if (element.isJsonObject()) {
            JsonObject row = element.getAsJsonObject();
            if (integer(row, idKey, 0) == id) return value(row, "nombre");
        }
        return "Seleccionado";
    }

    private void shift(int amount) {
        period.add(weekly() ? Calendar.WEEK_OF_YEAR : Calendar.MONTH, amount);
        refresh();
    }

    private void updatePeriodLabel() {
        String key = periodKey();
        periodTitle.setText(weekly() ? "Semana " + key.substring(6) :
                AdminWellnessHelper.formatMonthDisplay(key));
        periodRange.setText(weekly() ? weekRange(period) : "Toca para elegir mes y año");
    }

    private String weekRange(Calendar calendar) {
        Calendar monday = (Calendar) calendar.clone();
        monday.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
        Calendar sunday = (Calendar) monday.clone();
        sunday.add(Calendar.DAY_OF_MONTH, 6);
        SimpleDateFormat day = new SimpleDateFormat("d", ES);
        SimpleDateFormat month = new SimpleDateFormat("MMMM", ES);
        SimpleDateFormat full = new SimpleDateFormat("d 'de' MMMM 'de' yyyy", ES);
        if (monday.get(Calendar.YEAR) == sunday.get(Calendar.YEAR)
                && monday.get(Calendar.MONTH) == sunday.get(Calendar.MONTH))
            return day.format(monday.getTime()) + "–" + full.format(sunday.getTime());
        return full.format(monday.getTime()) + " – " + full.format(sunday.getTime());
    }

    private void showPeriodPicker() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        LinearLayout root = column();
        root.setPadding(dp(18), dp(16), dp(18), dp(18));
        root.setBackground(cardBg());
        LinearLayout year = row();
        year.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(year);
        TextView prev = action("‹");
        year.addView(prev, new LinearLayout.LayoutParams(dp(42), dp(44)));
        final int[] selectedYear = {weekly() ? period.getWeekYear() : period.get(Calendar.YEAR)};
        TextView yearLabel = text("", 18, true, getColor(R.color.admin_text_primary));
        yearLabel.setGravity(Gravity.CENTER);
        year.addView(yearLabel, new LinearLayout.LayoutParams(0, -2, 1));
        TextView next = action("›");
        year.addView(next, new LinearLayout.LayoutParams(dp(42), dp(44)));
        TextView title = text(weekly() ? "Seleccionar semana" : "Seleccionar mes",
                14, true, getColor(R.color.admin_text_secondary));
        title.setGravity(Gravity.CENTER);
        root.addView(title, marginTop(5));
        NestedScrollView scroll = new NestedScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = column();
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, dp(390)));
        Runnable render = () -> {
            list.removeAllViews();
            yearLabel.setText(String.valueOf(selectedYear[0]));
            Calendar cursor = (Calendar) period.clone();
            if (weekly()) {
                Calendar dec28 = (Calendar) period.clone();
                dec28.set(selectedYear[0], Calendar.DECEMBER, 28);
                int weeks = dec28.get(Calendar.WEEK_OF_YEAR);
                for (int w = 1; w <= weeks; w++) {
                    cursor.setWeekDate(selectedYear[0], w, Calendar.MONDAY);
                    Calendar chosen = (Calendar) cursor.clone();
                    addPeriodOption(list, "Semana " + w, weekRange(chosen),
                            periodKey().equals(String.format(Locale.US, "%04d-W%02d", selectedYear[0], w)),
                            () -> { period.setTimeInMillis(chosen.getTimeInMillis()); dialog.dismiss(); refresh(); });
                }
            } else {
                for (int m = 0; m < 12; m++) {
                    cursor.set(selectedYear[0], m, 1);
                    Calendar chosen = (Calendar) cursor.clone();
                    String key = String.format(Locale.US, "%04d-%02d", selectedYear[0], m + 1);
                    addPeriodOption(list, AdminWellnessHelper.formatMonthDisplay(key), "",
                            periodKey().equals(key),
                            () -> { period.setTimeInMillis(chosen.getTimeInMillis()); dialog.dismiss(); refresh(); });
                }
            }
        };
        prev.setOnClickListener(v -> { selectedYear[0]--; render.run(); });
        next.setOnClickListener(v -> { selectedYear[0]++; render.run(); });
        render.run();
        TextView cancel = action("Cancelar");
        cancel.setGravity(Gravity.CENTER);
        root.addView(cancel, marginTop(8));
        cancel.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(root);
        dialog.setOnShowListener(v -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setDraggable(false);
            }
        });
        dialog.show();
    }

    private void addPeriodOption(LinearLayout list, String title, String detail, boolean selected,
                                 Runnable action) {
        LinearLayout row = column();
        row.setPadding(dp(13), dp(9), dp(13), dp(9));
        row.setBackground(shape(selected ? getColor(R.color.admin_surface_tertiary)
                : getColor(R.color.admin_card_bg), getColor(selected
                ? R.color.admin_purple_primary : R.color.admin_border), 12));
        list.addView(row, marginTop(6));
        row.addView(text(title, 13, true, getColor(R.color.admin_text_primary)));
        if (!detail.isEmpty()) row.addView(text(detail, 11, false,
                getColor(R.color.admin_text_secondary)));
        row.setOnClickListener(v -> action.run());
    }

    private void refresh() {
        if (activeCall != null) activeCall.cancel();
        final String key = periodKey();
        updatePeriodLabel();
        status.setVisibility(View.VISIBLE);
        status.setText("Consultando " + (weekly() ? "la semana" : "el mes") + "…");
        eligibleValue.setText("…"); completedValue.setText("…"); pendingValue.setText("…");
        percentValue.setText("—");
        ring.setProgressCompat(0, false);
        participationDetail.setText("Esperando datos del servidor");
        results.removeAllViews(); evolution.removeAllViews();
        empty(results, R.drawable.admin_ic_chart_pie, "Cargando resultados", "Consultando datos autorizados.");
        empty(evolution, R.drawable.admin_ic_chart_line, "Cargando evolución", "Consultando períodos anteriores.");
        activeCall = ApiClient.getService().getAdminWellnessParticipation(
                token, kind, key, agencyId, cargoId);
        activeCall.enqueue(new Callback<ApiResponse<JsonObject>>() {
            @Override public void onResponse(Call<ApiResponse<JsonObject>> call,
                                             Response<ApiResponse<JsonObject>> response) {
                if (!sameSession() || call != activeCall) return;
                ApiResponse<JsonObject> body = response.body();
                if (!response.isSuccessful() || body == null || !body.isSuccessful()
                        || body.getData() == null) {
                    showError(response.code() == 403 ? "Información restringida para esta cuenta."
                            : "No se pudo cargar el período (HTTP " + response.code() + "). Toca para reintentar.");
                    if (response.errorBody() != null) response.errorBody().close();
                    return;
                }
                JsonObject data = body.getData();
                if (!kind.equals(value(data, "tipo")) || !key.equals(value(data, "periodo"))) {
                    showError("El servidor devolvió otro período. Toca para reintentar.");
                    return;
                }
                agencies = array(data, "agencias");
                cargos = array(data, "cargos");
                render(data);
            }
            @Override public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable error) {
                if (sameSession() && call == activeCall && !call.isCanceled())
                    showError("Sin conexión. Toca para reintentar.");
            }
        });
    }

    private void showError(String message) {
        status.setText(message);
        eligibleValue.setText("—"); completedValue.setText("—"); pendingValue.setText("—");
        participationDetail.setText("Datos no disponibles");
        results.removeAllViews(); evolution.removeAllViews();
        empty(results, R.drawable.admin_ic_info_circle, "No se pudieron cargar los resultados", message);
        empty(evolution, R.drawable.admin_ic_chart_line, "Sin datos disponibles", "Vuelve a intentar la consulta.");
    }

    private void render(JsonObject data) {
        boolean configured = bool(data, "cuestionario_activo");
        int eligible = integer(data, "participantes_elegibles", -1);
        int completed = integer(data, "evaluaciones_completadas", -1);
        int pending = integer(data, "evaluaciones_pendientes", -1);
        Double percentage = decimal(data, "participacion_porcentaje");
        boolean restricted = configured && eligible < 0;
        status.setText(!configured ? "No hay cuestionario activo para este período."
                : restricted ? "Grupo pequeño: la participación está protegida."
                : "Datos agregados del servidor · " + (weekly() ? "Semana " + periodKey().substring(6)
                : AdminWellnessHelper.formatMonthDisplay(periodKey())));
        eligibleValue.setText(eligible < 0 ? "—" : String.valueOf(eligible));
        completedValue.setText(completed < 0 ? "—" : String.valueOf(completed));
        pendingValue.setText(pending < 0 ? "—" : String.valueOf(pending));
        if (percentage == null || eligible <= 0) {
            percentValue.setText("—");
            ring.setProgressCompat(0, false);
            participationDetail.setText(restricted ? "Oculto para proteger a grupos pequeños"
                    : "Sin denominador válido");
        } else {
            percentValue.setText(String.format(ES, "%.1f%%", percentage));
            ring.setProgressCompat((int)Math.round(Math.max(0, Math.min(100, percentage))), false);
            participationDetail.setText(completed + " completadas · " + pending
                    + " pendientes · " + eligible + " elegibles");
        }
        renderResults(data, configured, restricted, completed);
        renderTrend(data, configured, restricted);
    }

    private void renderResults(JsonObject data, boolean configured, boolean restricted, int completed) {
        results.removeAllViews();
        JsonArray questions = array(data, "resultados_preguntas");
        if (!configured) {
            empty(results, R.drawable.admin_ic_calendar_heart, "Cuestionario no disponible",
                    "No existe una evaluación activa para este período.");
            return;
        }
        if (restricted || bool(data, "resultados_restringidos")) {
            empty(results, R.drawable.admin_ic_shield_check, "Resultados protegidos",
                    "Las respuestas no se muestran hasta reunir un grupo suficiente sin opciones identificables.");
            return;
        }
        if (completed == 0 || questions.size() == 0) {
            empty(results, R.drawable.admin_ic_chart_pie, "Aún no hay evaluaciones completadas",
                    "Los resultados estarán disponibles cuando se registren suficientes respuestas autorizadas.");
            return;
        }
        results.addView(text("Distribución de respuestas del cuestionario · Sin diagnósticos",
                11, false, getColor(R.color.admin_text_secondary)));
        int index = 0;
        int[] colors = {0xFFC58CFF, 0xFF57D6A0, 0xFF55D5E0, 0xFFFFC66E, 0xFFFF819D};
        for (JsonElement element : questions) {
            if (!element.isJsonObject()) continue;
            JsonObject question = element.getAsJsonObject();
            LinearLayout card = column();
            card.setPadding(dp(11), dp(11), dp(11), dp(11));
            card.setBackground(cardBg());
            results.addView(card, marginTop(10));
            card.addView(text(value(question, "pregunta"), 13, true,
                    getColor(R.color.admin_text_primary)));
            card.addView(text(integer(question, "total_respuestas", 0) + " respuestas agrupadas",
                    10.5f, false, getColor(R.color.admin_text_secondary)), marginTop(3));
            for (JsonElement answer : array(question, "opciones")) {
                if (!answer.isJsonObject()) continue;
                JsonObject option = answer.getAsJsonObject();
                Double pct = decimal(option, "porcentaje");
                if (pct == null) continue;
                metricBar(card, value(option, "opcion"), pct, colors[index++ % colors.length]);
            }
        }
    }

    private void renderTrend(JsonObject data, boolean configured, boolean restricted) {
        evolution.removeAllViews();
        JsonArray history = array(data, "tendencia_participacion");
        int comparable = 0, answered = 0;
        for (JsonElement element : history) if (element.isJsonObject()) {
            JsonObject row = element.getAsJsonObject();
            if (decimal(row, "participacion_porcentaje") != null) comparable++;
            answered += Math.max(0, integer(row, "evaluaciones_completadas", 0));
        }
        if (!configured || restricted || comparable < 2 || answered == 0) {
            empty(evolution, restricted ? R.drawable.admin_ic_shield_check : R.drawable.admin_ic_chart_line,
                    restricted ? "Evolución protegida" : "Aún no hay datos comparables",
                    restricted ? "El grupo filtrado es demasiado pequeño para mostrar tendencias."
                            : "Se mostrarán períodos del mismo cuestionario cuando existan participaciones comparables.");
            return;
        }
        evolution.addView(text("Participación del personal actualmente elegible · Toca una barra",
                11, false, getColor(R.color.admin_text_secondary)));
        TextView detail = text("", 11.5f, true, getColor(R.color.admin_purple_accent));
        detail.setVisibility(View.GONE);
        evolution.addView(detail, marginTop(6));
        LinearLayout bars = row();
        bars.setGravity(Gravity.BOTTOM);
        evolution.addView(bars, marginTop(12));
        for (JsonElement element : history) {
            if (!element.isJsonObject()) continue;
            JsonObject row = element.getAsJsonObject();
            String key = value(row, "periodo");
            Double pct = decimal(row, "participacion_porcentaje");
            LinearLayout col = column();
            col.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(125), 1);
            lp.leftMargin = dp(2); lp.rightMargin = dp(2);
            bars.addView(col, lp);
            col.addView(text(pct == null ? "—" : Math.round(pct) + "%", 10, true,
                    getColor(pct == null ? R.color.admin_text_muted : R.color.admin_purple_accent)));
            View bar = new View(this);
            bar.setBackground(shape(getColor(pct == null ? R.color.admin_border
                    : R.color.admin_purple_primary), 0, 6));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(23),
                    pct == null ? dp(6) : Math.max(dp(7), dp((int)Math.round(pct * 0.73))));
            bp.topMargin = dp(5);
            col.addView(bar, bp);
            String shortLabel = weekly() ? key.substring(Math.max(0, key.length() - 3))
                    : AdminWellnessHelper.formatMonthShort(key).split(" ")[0];
            TextView label = text(shortLabel, 10, false, getColor(R.color.admin_text_secondary));
            label.setGravity(Gravity.CENTER);
            col.addView(label, marginTop(5));
            col.setOnClickListener(v -> {
                detail.setVisibility(View.VISIBLE);
                detail.setText((weekly() ? "Semana " + key.substring(Math.max(0, key.length() - 2))
                        : AdminWellnessHelper.formatMonthDisplay(key)) + " · "
                        + (pct == null ? "Sin datos visibles" : String.format(ES, "%.1f%% de participación", pct)));
            });
        }
    }

    private void metricBar(LinearLayout parent, String label, double pct, int color) {
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(top, marginTop(8));
        top.addView(text(label, 11.5f, false, getColor(R.color.admin_text_primary)),
                new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(text(String.format(ES, "%.1f%%", pct), 11, true, color));
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress((int)Math.round(Math.max(0, Math.min(100, pct))));
        progress.setProgressTintList(ColorStateList.valueOf(color));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(getColor(R.color.admin_border)));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, dp(6));
        pp.topMargin = dp(4);
        parent.addView(progress, pp);
    }

    private void empty(LinearLayout parent, int iconRes, String title, String detail) {
        parent.setGravity(Gravity.CENTER_HORIZONTAL);
        parent.addView(icon(iconRes, getColor(R.color.admin_purple_accent)),
                new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView heading = text(title, 13, true, getColor(R.color.admin_text_primary));
        heading.setGravity(Gravity.CENTER);
        parent.addView(heading, marginTop(9));
        TextView body = text(detail, 11.5f, false, getColor(R.color.admin_text_secondary));
        body.setGravity(Gravity.CENTER);
        parent.addView(body, marginTop(5));
    }

    private boolean sameSession() {
        SessionManager current = new SessionManager(this);
        return !isFinishing() && current.isLoggedIn() && current.getUserId() == userId
                && token.equals(current.getBearerToken());
    }
    @Override protected void onDestroy() {
        if (activeCall != null) activeCall.cancel();
        super.onDestroy();
    }
    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }
    private static String value(JsonObject o, String key) {
        try { return o.get(key).getAsString(); } catch (Exception ignored) { return ""; }
    }
    private static int integer(JsonObject o, String key, int fallback) {
        try { return o.get(key).isJsonNull() ? fallback : o.get(key).getAsInt(); }
        catch (Exception ignored) { return fallback; }
    }
    private static Double decimal(JsonObject o, String key) {
        try { return o.get(key).isJsonNull() ? null : o.get(key).getAsDouble(); }
        catch (Exception ignored) { return null; }
    }
    private static boolean bool(JsonObject o, String key) {
        try { return o.get(key).getAsBoolean(); } catch (Exception ignored) { return false; }
    }
    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v;
    }
    private LinearLayout row() {
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.HORIZONTAL); return v;
    }
    private TextView text(String value, float size, boolean bold, int color) {
        TextView v = new TextView(this);
        v.setText(value); v.setTextSize(size); v.setTextColor(color);
        if (bold) v.setTypeface(null, Typeface.BOLD);
        v.setLineSpacing(dp(2), 1f);
        return v;
    }
    private ImageView icon(int drawable, int color) {
        ImageView v = new ImageView(this); v.setImageResource(drawable);
        v.setImageTintList(ColorStateList.valueOf(color)); return v;
    }
    private TextView action(String label) {
        TextView v = text(label, 11.5f, true, getColor(R.color.admin_purple_accent));
        v.setGravity(Gravity.CENTER); v.setPadding(dp(5), dp(9), dp(5), dp(9)); return v;
    }
    private void sectionTitle(LinearLayout parent, String label, int iconRes) {
        LinearLayout row = row(); row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, marginTop(18));
        row.addView(icon(iconRes, getColor(R.color.admin_purple_accent)),
                new LinearLayout.LayoutParams(dp(17), dp(17)));
        TextView title = text(label, 11.5f, true, getColor(R.color.admin_purple_accent));
        title.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(7); row.addView(title, lp);
    }
    private LinearLayout sectionCard(LinearLayout parent) {
        LinearLayout card = column();
        card.setPadding(dp(14), dp(16), dp(14), dp(16));
        card.setBackground(cardBg());
        parent.addView(card, marginTop(9));
        return card;
    }
    private GradientDrawable cardBg() {
        return shape(getColor(R.color.admin_card_bg), getColor(R.color.admin_border), 16);
    }
    private GradientDrawable shape(int fill, int border, int radius) {
        GradientDrawable v = new GradientDrawable();
        v.setColor(fill); v.setCornerRadius(dp(radius));
        if (border != 0) v.setStroke(dp(1), border);
        return v;
    }
    private LinearLayout.LayoutParams marginTop(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(top); return lp;
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
