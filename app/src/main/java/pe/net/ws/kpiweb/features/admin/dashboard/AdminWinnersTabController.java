package pe.net.ws.kpiweb.features.admin.dashboard;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.network.ApiClient;
import pe.net.ws.kpiweb.core.network.ApiResponse;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorProfilePhotoLoader;
import pe.net.ws.kpiweb.features.common.SigdAwardDetailDialog;
import pe.net.ws.kpiweb.features.common.SigdAwardFormatter;
import pe.net.ws.kpiweb.features.common.SigdSelectionSheet;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Controller for "Ganadores del período" and "Historial" tabs inside Centro de gestión -> Premios.
 * Handles period selection, compact filter bottom sheet, direct recognition, and idempotent delivery registration.
 */
final class AdminWinnersTabController {

    interface EvidencePickerHost {
        void launchDeliveryEvidencePicker(EvidenceCallback callback);
    }

    interface EvidenceCallback {
        void onPicked(Uri uri);
    }

    private final AppCompatActivity activity;
    private final EvidencePickerHost evidenceHost;

    private final TextView sectionTitle, sectionSubtitle;
    private final View directBtn, periodSelector;
    private final TextView periodTitle, periodStatus;
    private final TextView countUnique, countPending, countDelivered, totalAwardsNote;
    private final View statUniqueCard, statPendingCard, statDeliveredCard;
    private final EditText searchInput;
    private final View btnFilters, activeFiltersBar, btnResetFilters;
    private final TextView filtersLabel, activeFiltersSummary;
    private final View loadingCard, emptyCard;
    private final ImageView emptyIcon;
    private final TextView emptyTitle, emptySubtitle, emptyAction;
    private final RecyclerView recycler;
    private final AdminWinnerAdapter adapter;

    private boolean historyMode = false;
    private String selectedPeriodKey = "";
    private boolean periodClosed = false;
    private int configuredPrizesCount = 0;

    // Server-backed filters
    private int filterCargoId = 0;
    private int filterAgencyId = 0;
    private int filterWorkerId = 0;
    private int filterPrizeId = 0;
    private String filterModality = "";
    private String filterStatus = "";
    private String filterCargoName = "", filterAgencyName = "", filterWorkerName = "", filterPrizeName = "";

    private final List<JsonObject> loadedItems = new ArrayList<>();
    private final List<JsonObject> availablePeriods = new ArrayList<>();
    private JsonObject filtersCatalog;
    private Call<ApiResponse<JsonObject>> pendingCall;
    private String activeToken = "";
    private int activeUserId = 0;

    AdminWinnersTabController(AppCompatActivity activity, EvidencePickerHost evidenceHost) {
        this.activity = activity;
        this.evidenceHost = evidenceHost;

        sectionTitle = activity.findViewById(R.id.winners_section_title);
        sectionSubtitle = activity.findViewById(R.id.winners_section_subtitle);
        directBtn = activity.findViewById(R.id.winners_btn_direct);
        periodSelector = activity.findViewById(R.id.winners_period_selector);
        periodTitle = activity.findViewById(R.id.winners_period_title);
        periodStatus = activity.findViewById(R.id.winners_period_status);
        countUnique = activity.findViewById(R.id.winners_count_unique);
        countPending = activity.findViewById(R.id.winners_count_pending);
        countDelivered = activity.findViewById(R.id.winners_count_delivered);
        totalAwardsNote = activity.findViewById(R.id.winners_total_awards_note);
        statUniqueCard = activity.findViewById(R.id.winners_stat_unique);
        statPendingCard = activity.findViewById(R.id.winners_stat_pending);
        statDeliveredCard = activity.findViewById(R.id.winners_stat_delivered);
        searchInput = activity.findViewById(R.id.winners_search);
        btnFilters = activity.findViewById(R.id.winners_btn_filters);
        filtersLabel = activity.findViewById(R.id.winners_filters_label);
        activeFiltersBar = activity.findViewById(R.id.winners_active_filters_bar);
        activeFiltersSummary = activity.findViewById(R.id.winners_active_filters_summary);
        btnResetFilters = activity.findViewById(R.id.winners_btn_reset_filters);
        loadingCard = activity.findViewById(R.id.winners_loading);
        emptyCard = activity.findViewById(R.id.winners_empty_card);
        emptyIcon = activity.findViewById(R.id.winners_empty_icon);
        emptyTitle = activity.findViewById(R.id.winners_empty_title);
        emptySubtitle = activity.findViewById(R.id.winners_empty_subtitle);
        emptyAction = activity.findViewById(R.id.winners_empty_action);
        recycler = activity.findViewById(R.id.winners_recycler);

        adapter = new AdminWinnerAdapter(activity, new AdminWinnerAdapter.Listener() {
            @Override
            public void onDetail(JsonObject recognition) {
                SigdAwardDetailDialog.show(activity, recognition, bearer(), true,
                        AdminWinnersTabController.this::openDeliveryDialog);
            }

            @Override
            public void onRegisterDelivery(JsonObject recognition) {
                openDeliveryDialog(recognition);
            }
        });
        recycler.setLayoutManager(new LinearLayoutManager(activity));
        recycler.setItemAnimator(null);
        recycler.setAdapter(adapter);

        periodSelector.setOnClickListener(v -> showPeriodPicker());
        directBtn.setOnClickListener(v -> openDirectRecognitionDialog());
        btnFilters.setOnClickListener(v -> showFilterBottomSheet());
        btnResetFilters.setOnClickListener(v -> resetAllFilters());

        statUniqueCard.setOnClickListener(v -> {
            filterStatus = "";
            updateActiveFiltersUi();
            load();
        });
        statPendingCard.setOnClickListener(v -> {
            filterStatus = "PENDIENTE_ENTREGA".equals(filterStatus) ? "" : "PENDIENTE_ENTREGA";
            updateActiveFiltersUi();
            load();
        });
        statDeliveredCard.setOnClickListener(v -> {
            filterStatus = "ENTREGADO".equals(filterStatus) ? "" : "ENTREGADO";
            updateActiveFiltersUi();
            load();
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderFilteredList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    void setInitialFilters(@Nullable String periodKey, @Nullable String statusFilter) {
        if (periodKey != null && periodKey.matches("\\d{4}-\\d{2}")) {
            selectedPeriodKey = periodKey;
        }
        if (statusFilter != null && !statusFilter.trim().isEmpty()) {
            filterStatus = statusFilter.trim().toUpperCase(Locale.ROOT);
        }
    }

    void switchMode(boolean isHistory) {
        this.historyMode = isHistory;
        if (isHistory) {
            sectionTitle.setText("Historial de reconocimientos");
            sectionSubtitle.setText("Consulta premios asignados y entregas de períodos anteriores");
            directBtn.setVisibility(View.GONE);
            // In history mode default to all periods unless user picks one
            selectedPeriodKey = "";
        } else {
            sectionTitle.setText("Ganadores del período");
            sectionSubtitle.setText("Consulta los reconocimientos obtenidos y gestiona sus entregas");
            directBtn.setVisibility(View.VISIBLE);
        }
        updateActiveFiltersUi();
        load();
    }

    void cancelPending() {
        if (pendingCall != null) {
            pendingCall.cancel();
            pendingCall = null;
        }
    }

    void load() {
        cancelPending();
        SessionManager session = new SessionManager(activity);
        if (!session.isLoggedIn()) {
            showErrorState("Inicia sesión para consultar los reconocimientos.", false);
            return;
        }
        activeToken = session.getAccessToken();
        activeUserId = session.getUserId();

        loadingCard.setVisibility(View.VISIBLE);
        recycler.setVisibility(View.GONE);
        emptyCard.setVisibility(View.GONE);

        Map<String, String> query = new LinkedHashMap<>();
        if (!selectedPeriodKey.isEmpty()) query.put("periodo_clave", selectedPeriodKey);
        if (filterCargoId > 0) query.put("id_cargo", String.valueOf(filterCargoId));
        if (filterAgencyId > 0) query.put("id_agencia", String.valueOf(filterAgencyId));
        if (filterWorkerId > 0) query.put("id_trabajador", String.valueOf(filterWorkerId));
        if (filterPrizeId > 0) query.put("id_premio", String.valueOf(filterPrizeId));
        if (!filterModality.isEmpty()) query.put("modalidad", filterModality);
        if (!filterStatus.isEmpty()) query.put("estado_entrega", filterStatus);

        pendingCall = historyMode
                ? ApiClient.getService().getAdminAwardsHistory(session.getBearerToken(), query)
                : ApiClient.getService().getAdminWinners(session.getBearerToken(), query);

        pendingCall.enqueue(new Callback<ApiResponse<JsonObject>>() {
            @Override
            public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                if (response.errorBody() != null) response.errorBody().close();
                if (call != pendingCall || call.isCanceled() || !sameAccount()) return;
                pendingCall = null;
                loadingCard.setVisibility(View.GONE);

                ApiResponse<JsonObject> env = response.body();
                JsonObject data = env == null ? null : env.getData();
                if (!response.isSuccessful() || env == null || !env.isSuccessful() || data == null) {
                    String msg = response.code() == 403
                            ? "Tu cuenta no tiene permiso premios.administrar."
                            : response.code() == 401
                            ? "Sesión vencida. Vuelve a iniciar sesión."
                            : "No se pudieron cargar los reconocimientos del servidor.";
                    showErrorState(msg, response.code() != 403 && response.code() != 401);
                    return;
                }

                bindServerResponse(data);
            }

            @Override
            public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable error) {
                if (call == pendingCall && !call.isCanceled() && sameAccount()) {
                    pendingCall = null;
                    loadingCard.setVisibility(View.GONE);
                    showErrorState("Sin conexión con el servidor. Verifica tu red e intenta de nuevo.", true);
                }
            }
        });
    }

    private void bindServerResponse(JsonObject data) {
        String returnedPeriod = SigdAwardFormatter.str(data, "periodo_clave");
        if (!historyMode && selectedPeriodKey.isEmpty() && !returnedPeriod.isEmpty()) {
            selectedPeriodKey = returnedPeriod;
        }
        periodClosed = data.has("periodo_cerrado") && !data.get("periodo_cerrado").isJsonNull()
                && data.get("periodo_cerrado").getAsBoolean();
        configuredPrizesCount = SigdAwardFormatter.integer(data, "premios_configurados_periodo");

        String periodLbl = SigdAwardFormatter.str(data, "periodo_etiqueta");
        if (periodLbl.isEmpty()) {
            periodLbl = selectedPeriodKey.isEmpty() ? "Todos los períodos"
                    : SigdAwardFormatter.formatPeriodLabel(selectedPeriodKey);
        }
        periodTitle.setText(periodLbl);
        if (selectedPeriodKey.isEmpty()) {
            periodStatus.setText("Historial completo · toca para filtrar un mes");
            periodStatus.setTextColor(ContextCompat.getColor(activity, R.color.sigd_award_text_secondary));
        } else if (periodClosed) {
            periodStatus.setText("Período finalizado · cierre oficial confirmado");
            periodStatus.setTextColor(ContextCompat.getColor(activity, R.color.sigd_award_mint));
        } else {
            periodStatus.setText("Período en curso · ranking provisional");
            periodStatus.setTextColor(ContextCompat.getColor(activity, R.color.sigd_award_orange));
        }

        availablePeriods.clear();
        if (data.has("periodos") && data.get("periodos").isJsonArray()) {
            for (JsonElement el : data.getAsJsonArray("periodos")) {
                if (el.isJsonObject()) availablePeriods.add(el.getAsJsonObject());
            }
        }
        if (data.has("filtros_catalogo") && data.get("filtros_catalogo").isJsonObject()) {
            filtersCatalog = data.getAsJsonObject("filtros_catalogo");
        }

        JsonObject res = data.has("resumen") && data.get("resumen").isJsonObject()
                ? data.getAsJsonObject("resumen") : new JsonObject();
        int uniqueWinners = SigdAwardFormatter.integer(res, "ganadores_unicos");
        int totalAwards = SigdAwardFormatter.integer(res, "total_premios");
        int pending = SigdAwardFormatter.integer(res, "pendientes_entrega");
        int delivered = SigdAwardFormatter.integer(res, "entregados");

        countUnique.setText(String.valueOf(uniqueWinners));
        countPending.setText(String.valueOf(pending));
        countDelivered.setText(String.valueOf(delivered));
        if (totalAwards > 0 && totalAwards != uniqueWinners) {
            totalAwardsNote.setText(uniqueWinners + (uniqueWinners == 1 ? " trabajador ganador" : " trabajadores ganadores")
                    + " · " + totalAwards + " premios asignados en total");
            totalAwardsNote.setVisibility(View.VISIBLE);
        } else {
            totalAwardsNote.setVisibility(View.GONE);
        }

        loadedItems.clear();
        if (data.has("ganadores") && data.get("ganadores").isJsonArray()) {
            for (JsonElement el : data.getAsJsonArray("ganadores")) {
                if (el.isJsonObject()) loadedItems.add(el.getAsJsonObject());
            }
        }
        updateActiveFiltersUi();
        renderFilteredList();
    }

    private void renderFilteredList() {
        String query = searchInput.getText() == null ? "" : searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<JsonObject> shown = new ArrayList<>();
        for (JsonObject row : loadedItems) {
            if (!query.isEmpty()) {
                String hay = (SigdAwardFormatter.str(row, "nombre_completo") + " "
                        + SigdAwardFormatter.str(row, "codigo_trabajador") + " "
                        + SigdAwardFormatter.str(row, "premio_titulo") + " "
                        + SigdAwardFormatter.str(row, "cargo_nombre")).toLowerCase(Locale.ROOT);
                if (!hay.contains(query)) continue;
            }
            shown.add(row);
        }

        if (shown.isEmpty()) {
            recycler.setVisibility(View.GONE);
            emptyCard.setVisibility(View.VISIBLE);
            boolean hasFilters = activeFilterCount() > 0;
            boolean pendingOnly = "PENDIENTE_ENTREGA".equals(filterStatus);
            SigdAwardFormatter.EmptyStateCopy copy = SigdAwardFormatter.resolveAdminWinnersEmptyState(
                    historyMode || periodClosed,
                    historyMode ? 1 : configuredPrizesCount,
                    hasFilters,
                    pendingOnly,
                    query
            );
            emptyIcon.setImageResource(pendingOnly ? R.drawable.sigd_ic_package_check : R.drawable.admin_ill_ranking_empty_trophy);
            emptyTitle.setText(copy.title);
            emptySubtitle.setText(copy.subtitle);
            if (copy.showResetAction) {
                emptyAction.setText("Restablecer filtros");
                emptyAction.setOnClickListener(v -> resetAllFilters());
                emptyAction.setVisibility(View.VISIBLE);
            } else {
                emptyAction.setVisibility(View.GONE);
            }
            return;
        }

        emptyCard.setVisibility(View.GONE);
        recycler.setVisibility(View.VISIBLE);
        adapter.submit(shown, historyMode);
    }

    private void showErrorState(String msg, boolean retryable) {
        recycler.setVisibility(View.GONE);
        emptyCard.setVisibility(View.VISIBLE);
        emptyIcon.setImageResource(R.drawable.admin_ic_alert_triangle);
        emptyTitle.setText("No se pudieron consultar los reconocimientos");
        emptySubtitle.setText(msg);
        if (retryable) {
            emptyAction.setText("Reintentar");
            emptyAction.setOnClickListener(v -> load());
            emptyAction.setVisibility(View.VISIBLE);
        } else {
            emptyAction.setVisibility(View.GONE);
        }
    }

    private void showPeriodPicker() {
        List<SigdSelectionSheet.Option> options = new ArrayList<>();
        int selectedId = 0;
        int idx = 1;
        if (historyMode) {
            options.add(new SigdSelectionSheet.Option(0, "Todos los períodos",
                    "Consultar historial completo", R.drawable.admin_ic_calendar_range, 0xFFC58CFF, 0));
        }
        Map<Integer, String> idToKey = new LinkedHashMap<>();
        for (JsonObject p : availablePeriods) {
            String key = SigdAwardFormatter.str(p, "periodo_clave");
            if (key.isEmpty()) continue;
            boolean closed = p.has("cerrado") && !p.get("cerrado").isJsonNull() && p.get("cerrado").getAsBoolean();
            String label = SigdAwardFormatter.str(p, "etiqueta");
            if (label.isEmpty()) label = SigdAwardFormatter.formatPeriodLabel(key);
            options.add(new SigdSelectionSheet.Option(idx, label,
                    closed ? "Período finalizado · oficial" : "Período en curso · provisional",
                    R.drawable.admin_ic_calendar_days,
                    closed ? 0xFF57D6A0 : 0xFFFFC66E, 0));
            idToKey.put(idx, key);
            if (key.equals(selectedPeriodKey)) selectedId = idx;
            idx++;
        }
        if (options.isEmpty()) {
            Toast.makeText(activity, "No hay períodos disponibles para seleccionar.", Toast.LENGTH_SHORT).show();
            return;
        }
        SigdSelectionSheet.show(activity, "Seleccionar período",
                "Elige el mes y año a consultar", options, false,
                Collections.singleton(selectedId), chosen -> {
                    if (chosen.isEmpty()) return;
                    int picked = chosen.iterator().next();
                    selectedPeriodKey = picked == 0 ? "" : idToKey.getOrDefault(picked, "");
                    load();
                });
    }

    private void showFilterBottomSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(activity);
        int bgCard = ContextCompat.getColor(activity, R.color.sigd_award_card);
        int bgSurface = ContextCompat.getColor(activity, R.color.sigd_award_surface);
        int border = ContextCompat.getColor(activity, R.color.sigd_award_border);
        int txtPrimary = ContextCompat.getColor(activity, R.color.sigd_award_text_primary);
        int txtSecondary = ContextCompat.getColor(activity, R.color.sigd_award_text_secondary);
        int violet = ContextCompat.getColor(activity, R.color.sigd_award_violet);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(22));
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(bgCard);
        sheetBg.setCornerRadii(new float[]{dp(22), dp(22), dp(22), dp(22), 0, 0, 0, 0});
        root.setBackground(sheetBg);

        TextView head = new TextView(activity);
        head.setText("Filtrar reconocimientos");
        head.setTextColor(txtPrimary);
        head.setTextSize(17f);
        head.setTypeface(null, Typeface.BOLD);
        root.addView(head);

        TextView sub = new TextView(activity);
        sub.setText("Aplica criterios reales sobre período, personal, modalidad y entrega");
        sub.setTextColor(txtSecondary);
        sub.setTextSize(12f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        subLp.bottomMargin = dp(12);
        root.addView(sub, subLp);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);

        addFilterOptionRow(rows, "Estado de entrega",
                filterStatus.isEmpty() ? "Todos" : SigdAwardFormatter.deliveryStatusLabel(filterStatus),
                bgSurface, border, txtPrimary, txtSecondary, () -> {
                    sheet.dismiss();
                    pickDeliveryStatusFilter();
                });

        addFilterOptionRow(rows, "Modalidad de obtención",
                filterModality.isEmpty() ? "Todas" : SigdAwardFormatter.modalityLabel(filterModality),
                bgSurface, border, txtPrimary, txtSecondary, () -> {
                    sheet.dismiss();
                    pickModalityFilter();
                });

        addFilterOptionRow(rows, "Área / Cargo",
                filterCargoId == 0 ? "Todas las áreas" : filterCargoName,
                bgSurface, border, txtPrimary, txtSecondary, () -> {
                    sheet.dismiss();
                    pickCatalogFilter("cargos", "Filtrar por área", filterCargoId, (id, name) -> {
                        filterCargoId = id;
                        filterCargoName = name;
                        updateActiveFiltersUi();
                        load();
                    });
                });

        addFilterOptionRow(rows, "Agencia",
                filterAgencyId == 0 ? "Todas las agencias" : filterAgencyName,
                bgSurface, border, txtPrimary, txtSecondary, () -> {
                    sheet.dismiss();
                    pickCatalogFilter("agencias", "Filtrar por agencia", filterAgencyId, (id, name) -> {
                        filterAgencyId = id;
                        filterAgencyName = name;
                        updateActiveFiltersUi();
                        load();
                    });
                });

        addFilterOptionRow(rows, "Trabajador",
                filterWorkerId == 0 ? "Todos los trabajadores" : filterWorkerName,
                bgSurface, border, txtPrimary, txtSecondary, () -> {
                    sheet.dismiss();
                    pickCatalogFilter("trabajadores", "Filtrar por trabajador", filterWorkerId, (id, name) -> {
                        filterWorkerId = id;
                        filterWorkerName = name;
                        updateActiveFiltersUi();
                        load();
                    });
                });

        addFilterOptionRow(rows, "Premio",
                filterPrizeId == 0 ? "Todos los premios" : filterPrizeName,
                bgSurface, border, txtPrimary, txtSecondary, () -> {
                    sheet.dismiss();
                    pickCatalogFilter("premios", "Filtrar por premio", filterPrizeId, (id, name) -> {
                        filterPrizeId = id;
                        filterPrizeName = name;
                        updateActiveFiltersUi();
                        load();
                    });
                });

        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dp(14);

        TextView btnClear = new TextView(activity);
        btnClear.setText("Restablecer");
        btnClear.setTextColor(txtSecondary);
        btnClear.setTextSize(13f);
        btnClear.setTypeface(null, Typeface.BOLD);
        btnClear.setGravity(Gravity.CENTER);
        btnClear.setBackground(rect(bgSurface, border, dp(12)));
        btnClear.setOnClickListener(v -> {
            sheet.dismiss();
            resetAllFilters();
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        cLp.setMarginEnd(dp(8));
        actions.addView(btnClear, cLp);

        TextView btnDone = new TextView(activity);
        btnDone.setText("Cerrar");
        btnDone.setTextColor(Color.WHITE);
        btnDone.setTextSize(13f);
        btnDone.setTypeface(null, Typeface.BOLD);
        btnDone.setGravity(Gravity.CENTER);
        btnDone.setBackground(rect(violet, 0, dp(12)));
        btnDone.setOnClickListener(v -> sheet.dismiss());
        actions.addView(btnDone, new LinearLayout.LayoutParams(0, dp(44), 1f));
        root.addView(actions, actLp);

        AdminTypography.apply(activity, root);
        sheet.setContentView(root);
        sheet.setOnShowListener(d -> {
            View bs = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bs != null) bs.setBackground(new ColorDrawable(Color.TRANSPARENT));
        });
        sheet.show();
    }

    private void pickDeliveryStatusFilter() {
        List<SigdSelectionSheet.Option> opts = new ArrayList<>();
        opts.add(new SigdSelectionSheet.Option(0, "Todos los estados", "Pendientes y entregados", R.drawable.admin_ic_rewards_layers, 0xFFC58CFF, 0));
        opts.add(new SigdSelectionSheet.Option(1, "Pendiente de entrega", "Premios asignados por entregar", R.drawable.sigd_ic_clock_3, 0xFFF9A05D, 0));
        opts.add(new SigdSelectionSheet.Option(2, "Entregado", "Premios con entrega confirmada", R.drawable.sigd_ic_package_check, 0xFF57D6A0, 0));
        int cur = "PENDIENTE_ENTREGA".equals(filterStatus) ? 1 : ("ENTREGADO".equals(filterStatus) ? 2 : 0);
        SigdSelectionSheet.show(activity, "Estado de entrega", "Filtra por estado real", opts, false,
                Collections.singleton(cur), chosen -> {
                    if (chosen.isEmpty()) return;
                    int idx = chosen.iterator().next();
                    filterStatus = idx == 1 ? "PENDIENTE_ENTREGA" : (idx == 2 ? "ENTREGADO" : "");
                    updateActiveFiltersUi();
                    load();
                });
    }

    private void pickModalityFilter() {
        String[] codes = {"", "RANKING_POSICION", "CANJE_PUNTOS", "CUMPLIMIENTO_METAS", "RECONOCIMIENTO_DIRECTO"};
        List<SigdSelectionSheet.Option> opts = new ArrayList<>();
        opts.add(new SigdSelectionSheet.Option(0, "Todas las modalidades", "Mostrar todos los reconocimientos", R.drawable.admin_ic_rewards_layers, 0xFFC58CFF, 0));
        opts.add(new SigdSelectionSheet.Option(1, "Por posición en el ranking", "Ganadores del cierre oficial", R.drawable.collaborator_ic_trophy, 0xFFFFC66E, 0));
        opts.add(new SigdSelectionSheet.Option(2, "Por canje de puntos", "Recompensas canjeadas", R.drawable.collab_ic_coins, 0xFF55DFBD, 0));
        opts.add(new SigdSelectionSheet.Option(3, "Por cumplimiento de metas", "Indicadores KPI aprobados", R.drawable.collaborator_ic_star, 0xFF4DD6C7, 0));
        opts.add(new SigdSelectionSheet.Option(4, "Reconocimiento directo", "Asignados por Administración", R.drawable.collab_ic_notif_award, 0xFFD8B4FE, 0));
        int cur = Math.max(0, java.util.Arrays.asList(codes).indexOf(filterModality));
        SigdSelectionSheet.show(activity, "Modalidad de obtención", "Elige una modalidad", opts, false,
                Collections.singleton(cur), chosen -> {
                    if (chosen.isEmpty()) return;
                    filterModality = codes[chosen.iterator().next()];
                    updateActiveFiltersUi();
                    load();
                });
    }

    private interface IdNameSelected {
        void onSelected(int id, String name);
    }

    private void pickCatalogFilter(String catalogField, String title, int currentId, IdNameSelected cb) {
        List<SigdSelectionSheet.Option> opts = new ArrayList<>();
        opts.add(new SigdSelectionSheet.Option(0, "Todos", "Sin filtro específico", R.drawable.admin_ic_rewards_layers, 0xFFC58CFF, 0));
        Map<Integer, String> names = new LinkedHashMap<>();
        if (filtersCatalog != null && filtersCatalog.has(catalogField) && filtersCatalog.get(catalogField).isJsonArray()) {
            for (JsonElement el : filtersCatalog.getAsJsonArray(catalogField)) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                int id = SigdAwardFormatter.integer(o, "id");
                String name = SigdAwardFormatter.str(o, "nombre");
                String sub = "trabajadores".equals(catalogField)
                        ? SigdAwardFormatter.str(o, "cargo") + " · " + SigdAwardFormatter.str(o, "agencia")
                        : ("premios".equals(catalogField) ? SigdAwardFormatter.modalityShortLabel(SigdAwardFormatter.str(o, "modalidad_obtencion")) : "");
                opts.add(new SigdSelectionSheet.Option(id, name, sub,
                        "trabajadores".equals(catalogField) ? R.drawable.admin_ic_user_add
                                : ("agencias".equals(catalogField) ? R.drawable.admin_ic_building : R.drawable.collab_ic_gift),
                        0xFFD8B4FE, "trabajadores".equals(catalogField) ? id : 0));
                names.put(id, name);
            }
        }
        SigdSelectionSheet.show(activity, title, "Busca y selecciona una opción", opts, false,
                Collections.singleton(currentId), chosen -> {
                    if (chosen.isEmpty()) return;
                    int picked = chosen.iterator().next();
                    cb.onSelected(picked, picked == 0 ? "" : names.getOrDefault(picked, ""));
                });
    }

    private int activeFilterCount() {
        int c = 0;
        if (filterCargoId > 0) c++;
        if (filterAgencyId > 0) c++;
        if (filterWorkerId > 0) c++;
        if (filterPrizeId > 0) c++;
        if (!filterModality.isEmpty()) c++;
        if (!filterStatus.isEmpty()) c++;
        return c;
    }

    private void updateActiveFiltersUi() {
        int count = activeFilterCount();
        filtersLabel.setText(count > 0 ? "Filtros (" + count + ")" : "Filtros");
        if (count == 0) {
            activeFiltersBar.setVisibility(View.GONE);
            return;
        }
        List<String> parts = new ArrayList<>();
        if (!filterStatus.isEmpty()) parts.add(SigdAwardFormatter.deliveryStatusLabel(filterStatus));
        if (!filterModality.isEmpty()) parts.add(SigdAwardFormatter.modalityShortLabel(filterModality));
        if (filterCargoId > 0) parts.add(filterCargoName);
        if (filterAgencyId > 0) parts.add(filterAgencyName);
        if (filterWorkerId > 0) parts.add(filterWorkerName);
        if (filterPrizeId > 0) parts.add(filterPrizeName);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(parts.get(i));
        }
        activeFiltersSummary.setText(sb.toString());
        activeFiltersBar.setVisibility(View.VISIBLE);
    }

    private void resetAllFilters() {
        filterCargoId = 0;
        filterAgencyId = 0;
        filterWorkerId = 0;
        filterPrizeId = 0;
        filterModality = "";
        filterStatus = "";
        filterCargoName = "";
        filterAgencyName = "";
        filterWorkerName = "";
        filterPrizeName = "";
        searchInput.setText("");
        updateActiveFiltersUi();
        load();
    }

    /** Modalidad 4: Reconocimiento directo por administrador autorizado. */
    private void openDirectRecognitionDialog() {
        if (filtersCatalog == null) {
            Toast.makeText(activity, "Cargando catálogo de trabajadores y premios…", Toast.LENGTH_SHORT).show();
            load();
            return;
        }
        int bgMain = ContextCompat.getColor(activity, R.color.sigd_award_bg);
        int bgCard = ContextCompat.getColor(activity, R.color.sigd_award_card);
        int border = ContextCompat.getColor(activity, R.color.sigd_award_border);
        int txtPrimary = ContextCompat.getColor(activity, R.color.sigd_award_text_primary);
        int txtSecondary = ContextCompat.getColor(activity, R.color.sigd_award_text_secondary);
        int violet = ContextCompat.getColor(activity, R.color.sigd_award_violet);

        final int[] chosenWorker = {0};
        final int[] chosenPrize = {0};
        final String[] chosenDate = {new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date())};

        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgMain);
        root.setFitsSystemWindows(true);

        // Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(12));
        TextView head = new TextView(activity);
        head.setText("Reconocimiento directo");
        head.setTextColor(txtPrimary);
        head.setTextSize(18f);
        head.setTypeface(null, Typeface.BOLD);
        header.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = new TextView(activity);
        close.setText("Cerrar");
        close.setTextColor(txtSecondary);
        close.setTextSize(13f);
        close.setTypeface(null, Typeface.BOLD);
        close.setPadding(dp(10), dp(6), dp(6), dp(6));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close);
        root.addView(header);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(10), dp(16), dp(24));
        scroll.addView(form);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView note = new TextView(activity);
        note.setText("Asigna un reconocimiento directamente a un colaborador sin alterar el ranking ni sus puntos.");
        note.setTextColor(txtSecondary);
        note.setTextSize(12.5f);
        form.addView(note);

        TextView workerField = makeSelectField("Seleccionar trabajador *", bgCard, border, txtPrimary);
        workerField.setOnClickListener(v -> pickCatalogFilter("trabajadores", "Trabajador a reconocer", chosenWorker[0], (id, name) -> {
            if (id <= 0) return;
            chosenWorker[0] = id;
            workerField.setText(name);
        }));
        form.addView(makeLabel("Trabajador *", txtSecondary));
        form.addView(workerField);

        TextView prizeField = makeSelectField("Seleccionar premio *", bgCard, border, txtPrimary);
        prizeField.setOnClickListener(v -> pickCatalogFilter("premios", "Premio a asignar", chosenPrize[0], (id, name) -> {
            if (id <= 0) return;
            chosenPrize[0] = id;
            prizeField.setText(name);
        }));
        form.addView(makeLabel("Premio *", txtSecondary));
        form.addView(prizeField);

        EditText reasonInput = makeInputField("Motivo del reconocimiento *", 3, bgCard, border, txtPrimary, txtSecondary);
        form.addView(makeLabel("Motivo del reconocimiento *", txtSecondary));
        form.addView(reasonInput);

        TextView dateField = makeSelectField(chosenDate[0], bgCard, border, txtPrimary);
        dateField.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            new DatePickerDialog(activity, R.style.Theme_KPIWeb_DatePicker, (dpv, y, m, d) -> {
                chosenDate[0] = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
                dateField.setText(chosenDate[0]);
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        });
        form.addView(makeLabel("Fecha", txtSecondary));
        form.addView(dateField);

        EditText obsInput = makeInputField("Observaciones opcionales", 2, bgCard, border, txtPrimary, txtSecondary);
        form.addView(makeLabel("Observaciones (opcional)", txtSecondary));
        form.addView(obsInput);

        CheckBox privateCb = new CheckBox(activity);
        privateCb.setText("Reconocimiento privado (no visible públicamente en el ranking)");
        privateCb.setTextColor(txtSecondary);
        privateCb.setTextSize(12.5f);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = dp(10);
        form.addView(privateCb, cbLp);

        TextView submitBtn = new TextView(activity);
        submitBtn.setText("Confirmar reconocimiento");
        submitBtn.setTextColor(Color.WHITE);
        submitBtn.setTextSize(14f);
        submitBtn.setTypeface(null, Typeface.BOLD);
        submitBtn.setGravity(Gravity.CENTER);
        submitBtn.setBackground(rect(violet, 0, dp(14)));
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        btnLp.setMargins(dp(16), dp(10), dp(16), dp(14));
        root.addView(submitBtn, btnLp);

        final String requestUuid = UUID.randomUUID().toString();
        submitBtn.setOnClickListener(v -> {
            String reason = reasonInput.getText().toString().trim();
            if (chosenWorker[0] <= 0) {
                Toast.makeText(activity, "Selecciona el trabajador.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (chosenPrize[0] <= 0) {
                Toast.makeText(activity, "Selecciona el premio.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (reason.length() < 5) {
                Toast.makeText(activity, "Ingresa un motivo claro (mínimo 5 caracteres).", Toast.LENGTH_SHORT).show();
                return;
            }
            submitBtn.setEnabled(false);
            submitBtn.setText("Registrando…");
            JsonObject body = new JsonObject();
            body.addProperty("id_trabajador", chosenWorker[0]);
            body.addProperty("id_premio", chosenPrize[0]);
            body.addProperty("motivo", reason);
            body.addProperty("fecha", chosenDate[0]);
            body.addProperty("observaciones", obsInput.getText().toString().trim());
            body.addProperty("es_privado", privateCb.isChecked());
            body.addProperty("solicitud_id", requestUuid);

            ApiClient.getService().createDirectRecognition(bearer(), body).enqueue(new Callback<ApiResponse<JsonObject>>() {
                @Override
                public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                    if (response.errorBody() != null) response.errorBody().close();
                    if (activity.isFinishing()) return;
                    submitBtn.setEnabled(true);
                    submitBtn.setText("Confirmar reconocimiento");
                    ApiResponse<JsonObject> env = response.body();
                    if (response.isSuccessful() && env != null && env.isSuccessful()) {
                        dialog.dismiss();
                        Toast.makeText(activity, "Reconocimiento asignado y notificado al colaborador.", Toast.LENGTH_LONG).show();
                        load();
                    } else {
                        String msg = env != null && env.getMessage() != null ? env.getMessage()
                                : "No se pudo registrar el reconocimiento (HTTP " + response.code() + ").";
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                    }
                }

                @Override
                public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable error) {
                    if (activity.isFinishing()) return;
                    submitBtn.setEnabled(true);
                    submitBtn.setText("Confirmar reconocimiento");
                    Toast.makeText(activity, "Sin conexión con el servidor.", Toast.LENGTH_LONG).show();
                }
            });
        });

        AdminTypography.apply(activity, root);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setStatusBarColor(bgMain);
        }
        dialog.show();
    }

    /** Modal moderno de Registro de entrega con resumen de confirmación y fotografía opcional. */
    private void openDeliveryDialog(JsonObject award) {
        long recId = award.has("id_reconocimiento") ? award.get("id_reconocimiento").getAsLong() : 0L;
        if (recId <= 0) return;

        int bgMain = ContextCompat.getColor(activity, R.color.sigd_award_bg);
        int bgCard = ContextCompat.getColor(activity, R.color.sigd_award_card);
        int border = ContextCompat.getColor(activity, R.color.sigd_award_border);
        int txtPrimary = ContextCompat.getColor(activity, R.color.sigd_award_text_primary);
        int txtSecondary = ContextCompat.getColor(activity, R.color.sigd_award_text_secondary);
        int mint = ContextCompat.getColor(activity, R.color.sigd_award_mint);

        SessionManager session = new SessionManager(activity);
        String adminName = session.getFullName().isEmpty() ? session.getUsername() : session.getFullName();
        String winnerName = SigdAwardFormatter.str(award, "nombre_completo");
        String prizeTitle = SigdAwardFormatter.str(award, "premio_titulo");
        String assignedAt = SigdAwardFormatter.str(award, "asignado_en");
        int workerId = SigdAwardFormatter.num(award, "id_trabajador");
        String photoUrl = SigdAwardFormatter.str(award, "foto_perfil");

        final String[] deliveryDate = {new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date())};
        final Uri[] chosenEvidence = {null};

        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgMain);
        root.setFitsSystemWindows(true);

        // Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(12));
        TextView head = new TextView(activity);
        head.setText("Registrar entrega del premio");
        head.setTextColor(txtPrimary);
        head.setTextSize(18f);
        head.setTypeface(null, Typeface.BOLD);
        header.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = new TextView(activity);
        close.setText("Cancelar");
        close.setTextColor(txtSecondary);
        close.setTextSize(13f);
        close.setTypeface(null, Typeface.BOLD);
        close.setPadding(dp(8), dp(6), dp(6), dp(6));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close);
        root.addView(header);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(10), dp(16), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Winner summary card with real photo
        LinearLayout whoCard = new LinearLayout(activity);
        whoCard.setOrientation(LinearLayout.HORIZONTAL);
        whoCard.setGravity(Gravity.CENTER_VERTICAL);
        whoCard.setBackground(rect(bgCard, border, dp(16)));
        whoCard.setPadding(dp(14), dp(12), dp(14), dp(12));

        FrameLayout avatarWrap = new FrameLayout(activity);
        avatarWrap.setBackgroundResource(R.drawable.admin_bg_avatar_purple);
        avatarWrap.setClipToOutline(true);
        ImageView photoIv = new ImageView(activity);
        photoIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photoIv.setVisibility(View.GONE);
        TextView initialsTv = new TextView(activity);
        initialsTv.setText(SigdAwardFormatter.initials(winnerName));
        initialsTv.setTextColor(Color.WHITE);
        initialsTv.setTextSize(15f);
        initialsTv.setTypeface(null, Typeface.BOLD);
        initialsTv.setGravity(Gravity.CENTER);
        avatarWrap.addView(photoIv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        avatarWrap.addView(initialsTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        CollaboratorProfilePhotoLoader.load(activity, photoIv, initialsTv, photoUrl, workerId);
        whoCard.addView(avatarWrap, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout infoCol = new LinearLayout(activity);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        icLp.setMarginStart(dp(12));
        TextView tvW = new TextView(activity);
        tvW.setText(winnerName);
        tvW.setTextColor(txtPrimary);
        tvW.setTextSize(15f);
        tvW.setTypeface(null, Typeface.BOLD);
        infoCol.addView(tvW);

        TextView tvP = new TextView(activity);
        tvP.setText(prizeTitle);
        tvP.setTextColor(ContextCompat.getColor(activity, R.color.sigd_award_gold));
        tvP.setTextSize(13f);
        tvP.setTypeface(null, Typeface.BOLD);
        infoCol.addView(tvP);

        TextView tvA = new TextView(activity);
        tvA.setText("Asignado: " + (assignedAt.isEmpty() ? "—" : assignedAt) + "\nResponsable: " + adminName);
        tvA.setTextColor(txtSecondary);
        tvA.setTextSize(11.5f);
        infoCol.addView(tvA);
        whoCard.addView(infoCol, icLp);
        body.addView(whoCard);

        body.addView(makeLabel("Fecha de entrega", txtSecondary));
        TextView dateField = makeSelectField(deliveryDate[0], bgCard, border, txtPrimary);
        dateField.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            new DatePickerDialog(activity, R.style.Theme_KPIWeb_DatePicker, (dpv, y, m, d) -> {
                deliveryDate[0] = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
                dateField.setText(deliveryDate[0]);
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        });
        body.addView(dateField);

        body.addView(makeLabel("Observaciones de entrega (opcional)", txtSecondary));
        EditText obsInput = makeInputField("Ej. Entregado personalmente en oficina principal", 3, bgCard, border, txtPrimary, txtSecondary);
        body.addView(obsInput);

        body.addView(makeLabel("Evidencia fotográfica (opcional)", txtSecondary));
        TextView evidenceBtn = makeSelectField("Adjuntar fotografía opcional (JPG, PNG o WebP)", bgCard, border, ContextCompat.getColor(activity, R.color.sigd_award_lavender));
        evidenceBtn.setOnClickListener(v -> evidenceHost.launchDeliveryEvidencePicker(uri -> {
            chosenEvidence[0] = uri;
            evidenceBtn.setText("Fotografía seleccionada · lista para adjuntar");
        }));
        body.addView(evidenceBtn);

        TextView saveBtn = new TextView(activity);
        saveBtn.setText("Continuar a confirmación");
        saveBtn.setTextColor(Color.WHITE);
        saveBtn.setTextSize(14f);
        saveBtn.setTypeface(null, Typeface.BOLD);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setBackground(rect(mint, 0, dp(14)));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        sLp.setMargins(dp(16), dp(10), dp(16), dp(14));
        root.addView(saveBtn, sLp);

        saveBtn.setOnClickListener(v -> {
            String notes = obsInput.getText().toString().trim();
            String summaryMsg = "Ganador: " + winnerName
                    + "\nPremio: " + prizeTitle
                    + "\nFecha de entrega: " + deliveryDate[0]
                    + "\nResponsable: " + adminName
                    + (notes.isEmpty() ? "" : "\nObservaciones: " + notes)
                    + (chosenEvidence[0] != null ? "\nEvidencia: Fotografía adjunta" : "")
                    + "\n\nEsta acción actualizará el estado a Entregado y notificará al colaborador.";
            AlertDialog confirm = new AlertDialog.Builder(activity)
                    .setTitle("Confirmar registro de entrega")
                    .setMessage(summaryMsg)
                    .setPositiveButton("Confirmar entrega", (d, which) -> {
                        saveBtn.setEnabled(false);
                        saveBtn.setText("Guardando entrega…");
                        submitDelivery(recId, deliveryDate[0], notes, chosenEvidence[0], dialog, saveBtn);
                    })
                    .setNegativeButton("Revisar", null)
                    .create();
            confirm.setOnShowListener(d -> {
                if (confirm.getWindow() != null) confirm.getWindow().setBackgroundDrawableResource(R.color.admin_bg_drawer);
                TextView t = confirm.findViewById(androidx.appcompat.R.id.alertTitle);
                if (t != null) t.setTextColor(txtPrimary);
                TextView m = confirm.findViewById(android.R.id.message);
                if (m != null) m.setTextColor(txtSecondary);
                if (confirm.getButton(AlertDialog.BUTTON_POSITIVE) != null) {
                    confirm.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(mint);
                }
            });
            confirm.show();
        });

        AdminTypography.apply(activity, root);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setStatusBarColor(bgMain);
        }
        dialog.show();
    }

    private void submitDelivery(long recId, String dateIso, String notes, @Nullable Uri evidenceUri,
                                Dialog dialog, TextView saveBtn) {
        JsonObject body = new JsonObject();
        body.addProperty("fecha_entrega", dateIso);
        body.addProperty("observaciones_entrega", notes);

        ApiClient.getService().registerAwardDelivery(bearer(), recId, body)
                .enqueue(new Callback<ApiResponse<JsonObject>>() {
                    @Override
                    public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                        if (response.errorBody() != null) response.errorBody().close();
                        if (activity.isFinishing()) return;
                        ApiResponse<JsonObject> env = response.body();
                        if (!response.isSuccessful() || env == null || !env.isSuccessful()) {
                            saveBtn.setEnabled(true);
                            saveBtn.setText("Continuar a confirmación");
                            String msg = env != null && env.getMessage() != null ? env.getMessage()
                                    : (response.code() == 409 ? "Esta entrega ya fue registrada anteriormente."
                                    : "No se pudo registrar la entrega (HTTP " + response.code() + ").");
                            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (evidenceUri != null) {
                            uploadEvidenceAndFinish(recId, evidenceUri, dialog);
                        } else {
                            dialog.dismiss();
                            Toast.makeText(activity, "Entrega registrada y notificada al colaborador.", Toast.LENGTH_LONG).show();
                            load();
                        }
                    }

                    @Override
                    public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable error) {
                        if (activity.isFinishing()) return;
                        saveBtn.setEnabled(true);
                        saveBtn.setText("Continuar a confirmación");
                        Toast.makeText(activity, "Sin conexión con el servidor.", Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void uploadEvidenceAndFinish(long recId, Uri uri, Dialog dialog) {
        try (InputStream in = activity.getContentResolver().openInputStream(uri);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) throw new IllegalStateException();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > 5242880) throw new IllegalArgumentException();
                out.write(buf, 0, n);
            }
            String mime = activity.getContentResolver().getType(uri);
            if (mime == null) mime = "image/jpeg";
            MultipartBody.Part part = MultipartBody.Part.createFormData(
                    "evidencia", "evidencia.jpg", RequestBody.create(MediaType.parse(mime), out.toByteArray()));
            ApiClient.getService().uploadDeliveryEvidence(bearer(), recId, part)
                    .enqueue(new Callback<ApiResponse<JsonObject>>() {
                        @Override
                        public void onResponse(Call<ApiResponse<JsonObject>> c, Response<ApiResponse<JsonObject>> r) {
                            if (r.errorBody() != null) r.errorBody().close();
                            if (activity.isFinishing()) return;
                            dialog.dismiss();
                            Toast.makeText(activity, r.isSuccessful()
                                    ? "Entrega y evidencia registradas correctamente."
                                    : "Entrega registrada, pero la evidencia no pudo subirse.", Toast.LENGTH_LONG).show();
                            load();
                        }

                        @Override
                        public void onFailure(Call<ApiResponse<JsonObject>> c, Throwable t) {
                            if (activity.isFinishing()) return;
                            dialog.dismiss();
                            Toast.makeText(activity, "Entrega registrada; evidencia pendiente por conexión.", Toast.LENGTH_LONG).show();
                            load();
                        }
                    });
        } catch (Exception e) {
            dialog.dismiss();
            Toast.makeText(activity, "Entrega registrada; no se pudo leer la imagen de evidencia.", Toast.LENGTH_LONG).show();
            load();
        }
    }

    private void addFilterOptionRow(LinearLayout parent, String label, String value,
                                    int bg, int border, int txtPrimary, int txtSecondary, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(rect(bg, border, dp(12)));
        row.setPadding(dp(12), dp(11), dp(12), dp(11));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onClick.run());

        LinearLayout stack = new LinearLayout(activity);
        stack.setOrientation(LinearLayout.VERTICAL);
        TextView l = new TextView(activity);
        l.setText(label);
        l.setTextColor(txtSecondary);
        l.setTextSize(11f);
        stack.addView(l);

        TextView val = new TextView(activity);
        val.setText(value);
        val.setTextColor(txtPrimary);
        val.setTextSize(13.5f);
        val.setTypeface(null, Typeface.BOLD);
        stack.addView(val);
        row.addView(stack, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chev = new ImageView(activity);
        chev.setImageResource(R.drawable.admin_ic_chevron_right);
        chev.setColorFilter(txtSecondary);
        row.addView(chev, new LinearLayout.LayoutParams(dp(16), dp(16)));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        parent.addView(row, lp);
    }

    private TextView makeLabel(String text, int color) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(12f);
        tv.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(5);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView makeSelectField(String text, int bg, int border, int color) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(13.5f);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setPadding(dp(12), dp(12), dp(12), dp(12));
        tv.setBackground(rect(bg, border, dp(12)));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private EditText makeInputField(String hint, int minLines, int bg, int border, int txtPrimary, int txtHint) {
        EditText et = new EditText(activity);
        et.setHint(hint);
        et.setTextColor(txtPrimary);
        et.setHintTextColor(txtHint);
        et.setTextSize(13.5f);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setMinLines(minLines);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        et.setBackground(rect(bg, border, dp(12)));
        return et;
    }

    private GradientDrawable rect(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radius);
        d.setColor(fill);
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private boolean sameAccount() {
        SessionManager s = new SessionManager(activity);
        return !activity.isFinishing() && !activity.isDestroyed() && s.isLoggedIn()
                && s.getUserId() == activeUserId && activeToken.equals(s.getAccessToken());
    }

    private String bearer() {
        return new SessionManager(activity).getBearerToken();
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
