package pe.net.ws.kpiweb.features.kpi.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.network.ApiClient;
import pe.net.ws.kpiweb.core.network.ApiResponse;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.kpi.data.KpiMonthlyDataAggregator;
import pe.net.ws.kpiweb.features.kpi.export.KpiPrintManager;
import pe.net.ws.kpiweb.features.kpi.ui.view.KpiZoomableSheetLayout;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Reporte KPI Mensual ("Por Mes") conectado al servidor oficial de SIGD (GET /api/v1/kpi/mensual).
 * - Para cuentas autenticadas lee trabajadores activos, totales semanales confirmados,
 *   evaluaciones aprobadas, puntos acreditados y observaciones persistidas en MySQL.
 * - Distingue explícitamente reportes enviados, evaluaciones aprobadas y puntos acreditados.
 * - Aplica escala oficial SIGD (90/80/60/40), zoom táctil y exportación PDF A4
 *   con formato KPI_Mensual_[Cargo]_[Mes_Anio].pdf.
 */
public class KpiMonthlyReportsFragment extends Fragment {

    private Spinner spnCargo;
    private Spinner spnCollaborator;
    private Spinner spnMonth;
    private View llCargoFilter;
    private View llCollabFilter;
    private FrameLayout flSheetContainer;
    private KpiZoomableSheetLayout zoomLayout;
    private ProgressBar pbLoading;
    private TextView tvSourceBanner;
    private View btnPrintPdf;

    private final List<String> cargoList = new ArrayList<>();
    private final List<WorkerOption> allServerWorkers = new ArrayList<>();
    private final List<WorkerOption> filteredWorkers = new ArrayList<>();
    private final List<MonthOption> monthOptions = new ArrayList<>();

    private String selectedCargo = "";
    private int selectedWorkerId = 0;
    private String selectedCollabName = "";
    private MonthOption selectedMonth;
    private boolean canBrowseTeam = false;
    private boolean bindingSpinners = false;
    private KpiMonthlyDataAggregator.MonthlySummary lastSummary;

    private Call<ApiResponse<JsonObject>> activeCall;

    private static class WorkerOption {
        final int id;
        final String name;
        final String cargo;

        WorkerOption(int id, String name, String cargo) {
            this.id = id;
            this.name = name;
            this.cargo = cargo;
        }

        @NonNull
        @Override
        public String toString() {
            return name;
        }
    }

    private static class MonthOption {
        final int year;
        final int monthZeroBased;
        final String periodKey; // YYYY-MM
        final String label;

        MonthOption(int year, int monthZeroBased, String label) {
            this.year = year;
            this.monthZeroBased = monthZeroBased;
            this.periodKey = String.format(Locale.US, "%04d-%02d", year, monthZeroBased + 1);
            this.label = label;
        }

        @NonNull
        @Override
        public String toString() {
            return label;
        }
    }

    public static KpiMonthlyReportsFragment newInstance() {
        return new KpiMonthlyReportsFragment();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.kpi_fragment_monthly_reports, container, false);

        View btnBack = root.findViewById(R.id.btnMonthlyBack);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        }
        View btnRefresh = root.findViewById(R.id.btnMonthlyRefresh);
        if (btnRefresh != null) {
            btnRefresh.setOnClickListener(v -> loadFromServerOrPreview());
        }

        spnCargo = root.findViewById(R.id.spnMonthlyCargo);
        spnCollaborator = root.findViewById(R.id.spnMonthlyCollaborator);
        spnMonth = root.findViewById(R.id.spnMonthlyPeriod);
        llCargoFilter = root.findViewById(R.id.llMonthlyCargoFilter);
        llCollabFilter = root.findViewById(R.id.llMonthlyCollabFilter);
        flSheetContainer = root.findViewById(R.id.flMonthlySheetContainer);
        zoomLayout = root.findViewById(R.id.zoomMonthlySheetLayout);
        pbLoading = root.findViewById(R.id.pbMonthlyLoading);
        tvSourceBanner = root.findViewById(R.id.tvMonthlySourceBanner);
        btnPrintPdf = root.findViewById(R.id.btnMonthlyPrintPdf);

        TextView zoomOut = root.findViewById(R.id.btnMonthlyZoomOut);
        TextView zoomPct = root.findViewById(R.id.tvMonthlyZoomPercent);
        TextView zoomIn = root.findViewById(R.id.btnMonthlyZoomIn);
        if (zoomLayout != null && zoomOut != null && zoomPct != null && zoomIn != null) {
            zoomLayout.setOnZoomChangeListener((scale, pct) -> zoomPct.setText(pct + "%"));
            zoomOut.setOnClickListener(v -> zoomLayout.zoomOut());
            zoomIn.setOnClickListener(v -> zoomLayout.zoomIn());
            zoomPct.setOnClickListener(v -> zoomLayout.resetZoom());
        }

        SessionManager session = new SessionManager(requireContext());
        selectedWorkerId = session.getWorkerId();
        selectedCargo = session.getCargoName() != null && !session.getCargoName().trim().isEmpty()
                ? session.getCargoName().trim() : "Administrador";
        selectedCollabName = session.getFullName() != null && !session.getFullName().trim().isEmpty()
                ? session.getFullName().trim() : session.getUsername();

        setupMonthOptions();
        setupMonthSpinner();

        if (btnPrintPdf != null) {
            btnPrintPdf.setOnClickListener(v -> exportCurrentMonthlyPdf());
        }

        loadFromServerOrPreview();
        return root;
    }

    @Override
    public void onStop() {
        if (activeCall != null) {
            activeCall.cancel();
            activeCall = null;
        }
        super.onStop();
    }

    private void setupMonthOptions() {
        monthOptions.clear();
        Locale es = new Locale("es", "ES");
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.DAY_OF_MONTH, 1);

        SimpleDateFormat fmt = new SimpleDateFormat("MMMM yyyy", es);
        for (int i = 0; i < 12; i++) {
            int y = cal.get(Calendar.YEAR);
            int m = cal.get(Calendar.MONTH);
            String raw = fmt.format(cal.getTime());
            String cap = raw.isEmpty() ? "" : raw.substring(0, 1).toUpperCase(es) + raw.substring(1);
            monthOptions.add(new MonthOption(y, m, cap));
            cal.add(Calendar.MONTH, -1);
        }
        selectedMonth = monthOptions.get(0);
    }

    private void setupMonthSpinner() {
        List<String> labels = new ArrayList<>();
        for (MonthOption opt : monthOptions) labels.add(opt.label);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                R.layout.kpi_item_spinner_hub_selected, labels);
        adapter.setDropDownViewResource(R.layout.kpi_item_spinner_hub_dropdown);
        spnMonth.setAdapter(adapter);
        spnMonth.setSelection(0);

        spnMonth.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                MonthOption chosen = monthOptions.get(position);
                if (selectedMonth == null || !chosen.periodKey.equals(selectedMonth.periodKey)) {
                    selectedMonth = chosen;
                    loadFromServerOrPreview();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void loadFromServerOrPreview() {
        if (getContext() == null || selectedMonth == null) return;
        SessionManager session = new SessionManager(requireContext());
        if (!session.isLoggedIn() || session.getWorkerId() <= 0) {
            renderLocalPreview("Vista previa local (sin sesión oficial activa)");
            return;
        }

        if (activeCall != null) activeCall.cancel();
        if (pbLoading != null) pbLoading.setVisibility(View.VISIBLE);
        if (tvSourceBanner != null) {
            tvSourceBanner.setText("Consultando consolidado mensual oficial en el servidor...");
        }

        final int expectedUser = session.getUserId();
        final String expectedToken = session.getAccessToken();
        Integer reqWorker = selectedWorkerId > 0 ? selectedWorkerId : null;

        activeCall = ApiClient.getService().getMonthlyKpiReport(
                session.getBearerToken(),
                selectedMonth.periodKey,
                reqWorker
        );
        activeCall.enqueue(new Callback<ApiResponse<JsonObject>>() {
            @Override
            public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                if (response.errorBody() != null) response.errorBody().close();
                if (!isAdded() || call != activeCall || call.isCanceled()) return;
                activeCall = null;
                if (pbLoading != null) pbLoading.setVisibility(View.GONE);

                SessionManager cur = new SessionManager(requireContext());
                if (!cur.isLoggedIn() || cur.getUserId() != expectedUser || !expectedToken.equals(cur.getAccessToken())) {
                    return;
                }

                ApiResponse<JsonObject> env = response.body();
                JsonObject data = env != null ? env.getData() : null;
                if (response.isSuccessful() && env != null && env.isSuccessful() && data != null) {
                    bindServerFilters(data);
                    KpiMonthlyDataAggregator.MonthlySummary summary = KpiMonthlyDataAggregator.fromServerJson(data);
                    if (summary != null) {
                        lastSummary = summary;
                        renderMonthlySheet(summary);
                        return;
                    }
                }
                renderLocalPreview("Servidor mensual no disponible (HTTP " + response.code() + ") · mostrando vista previa local");
            }

            @Override
            public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable t) {
                if (!isAdded() || call != activeCall || call.isCanceled()) return;
                activeCall = null;
                if (pbLoading != null) pbLoading.setVisibility(View.GONE);
                renderLocalPreview("Sin conexión con el servidor · mostrando vista previa local (no sustituye evaluación oficial)");
            }
        });
    }

    private void bindServerFilters(JsonObject data) {
        canBrowseTeam = data.has("puede_filtrar_equipo") && data.get("puede_filtrar_equipo").getAsBoolean();
        allServerWorkers.clear();
        Set<String> cargos = new LinkedHashSet<>();

        JsonArray list = data.has("trabajadores_disponibles") && data.get("trabajadores_disponibles").isJsonArray()
                ? data.getAsJsonArray("trabajadores_disponibles") : new JsonArray();
        for (JsonElement el : list) {
            if (!el.isJsonObject()) continue;
            JsonObject w = el.getAsJsonObject();
            int id = w.has("id_trabajador") && !w.get("id_trabajador").isJsonNull() ? w.get("id_trabajador").getAsInt() : 0;
            String name = w.has("nombre_completo") && !w.get("nombre_completo").isJsonNull() ? w.get("nombre_completo").getAsString().trim() : "";
            String cargo = w.has("cargo_nombre") && !w.get("cargo_nombre").isJsonNull() ? w.get("cargo_nombre").getAsString().trim() : "Colaborador";
            if (id > 0 && !name.isEmpty()) {
                allServerWorkers.add(new WorkerOption(id, name, cargo));
                cargos.add(cargo);
            }
        }

        if (data.has("trabajador") && data.get("trabajador").isJsonObject()) {
            JsonObject tw = data.getAsJsonObject("trabajador");
            if (tw.has("id_trabajador")) selectedWorkerId = tw.get("id_trabajador").getAsInt();
            if (tw.has("cargo_nombre")) selectedCargo = tw.get("cargo_nombre").getAsString();
            if (tw.has("nombre_completo")) selectedCollabName = tw.get("nombre_completo").getAsString();
        }

        if (llCargoFilter != null) llCargoFilter.setVisibility(canBrowseTeam ? View.VISIBLE : View.GONE);
        if (llCollabFilter != null) llCollabFilter.setVisibility(canBrowseTeam ? View.VISIBLE : View.GONE);
        if (!canBrowseTeam) return;

        bindingSpinners = true;
        cargoList.clear();
        cargoList.add("Todos los cargos");
        cargoList.addAll(cargos);

        ArrayAdapter<String> cargoAdapter = new ArrayAdapter<>(requireContext(),
                R.layout.kpi_item_spinner_hub_selected, cargoList);
        cargoAdapter.setDropDownViewResource(R.layout.kpi_item_spinner_hub_dropdown);
        spnCargo.setAdapter(cargoAdapter);

        int cPos = cargoList.indexOf(selectedCargo);
        spnCargo.setSelection(cPos >= 0 ? cPos : 0, false);

        rebuildFilteredWorkersSpinner();
        bindingSpinners = false;

        spnCargo.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (bindingSpinners) return;
                selectedCargo = cargoList.get(position);
                bindingSpinners = true;
                rebuildFilteredWorkersSpinner();
                bindingSpinners = false;
                if (!filteredWorkers.isEmpty()) {
                    WorkerOption first = filteredWorkers.get(0);
                    selectedWorkerId = first.id;
                    selectedCollabName = first.name;
                    loadFromServerOrPreview();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        spnCollaborator.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (bindingSpinners || position < 0 || position >= filteredWorkers.size()) return;
                WorkerOption chosen = filteredWorkers.get(position);
                if (chosen.id != selectedWorkerId) {
                    selectedWorkerId = chosen.id;
                    selectedCollabName = chosen.name;
                    loadFromServerOrPreview();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void rebuildFilteredWorkersSpinner() {
        filteredWorkers.clear();
        boolean allCargos = selectedCargo == null || selectedCargo.isEmpty() || "Todos los cargos".equals(selectedCargo);
        for (WorkerOption w : allServerWorkers) {
            if (allCargos || w.cargo.equalsIgnoreCase(selectedCargo)) {
                filteredWorkers.add(w);
            }
        }
        ArrayAdapter<WorkerOption> adapter = new ArrayAdapter<>(requireContext(),
                R.layout.kpi_item_spinner_hub_selected, filteredWorkers);
        adapter.setDropDownViewResource(R.layout.kpi_item_spinner_hub_dropdown);
        spnCollaborator.setAdapter(adapter);

        int selPos = 0;
        for (int i = 0; i < filteredWorkers.size(); i++) {
            if (filteredWorkers.get(i).id == selectedWorkerId) {
                selPos = i;
                break;
            }
        }
        if (!filteredWorkers.isEmpty()) {
            spnCollaborator.setSelection(selPos, false);
        }
    }

    private void renderLocalPreview(String bannerMessage) {
        if (tvSourceBanner != null) tvSourceBanner.setText(bannerMessage);
        KpiMonthlyDataAggregator.MonthlySummary local = KpiMonthlyDataAggregator.buildMonthlySummary(
                requireContext(), selectedCargo, selectedCollabName,
                selectedMonth.year, selectedMonth.monthZeroBased
        );
        SessionManager session = new SessionManager(requireContext());
        if (session.isLoggedIn() && session.getSupervisorName() != null && !session.getSupervisorName().trim().isEmpty()) {
            local.supervisorOverride = session.getSupervisorName().trim();
        }
        if (session.isLoggedIn() && session.getAgenciaName() != null && !session.getAgenciaName().trim().isEmpty()) {
            local.areaOverride = session.getAgenciaName().trim();
        }
        local.serverObservation = KpiMonthlyDataAggregator.getMonthlyObservations(
                requireContext(), selectedCargo, selectedCollabName,
                selectedMonth.year, selectedMonth.monthZeroBased
        );
        lastSummary = local;
        renderMonthlySheet(local);
    }

    private void renderMonthlySheet(KpiMonthlyDataAggregator.MonthlySummary summary) {
        if (getContext() == null || flSheetContainer == null || summary == null) return;

        if (tvSourceBanner != null && summary.fromServer) {
            String closeState = summary.monthClosed ? "Mes cerrado oficialmente" : "Mes en curso";
            String rankNote = summary.excludedFromRanking ? " · Gerencia excluida del ranking" : "";
            tvSourceBanner.setText("Confirmado por servidor · " + closeState + rankNote);
        }

        flSheetContainer.removeAllViews();
        View sheet = LayoutInflater.from(requireContext())
                .inflate(R.layout.kpi_view_official_monthly_sheet, flSheetContainer, false);

        Locale es = new Locale("es", "ES");
        String displayArea = !summary.areaOverride.isEmpty() ? summary.areaOverride : summary.meta.area;
        String displaySupervisor = !summary.supervisorOverride.isEmpty() ? summary.supervisorOverride : summary.meta.supervisor;

        // Cabecera oficial adaptable al cargo
        setText(sheet, R.id.tvMonHeaderRole, summary.roleName.toUpperCase(es));
        setText(sheet, R.id.tvMonHeaderMotto, summary.meta.motto);
        setText(sheet, R.id.tvMonPeriodCode, summary.monthShortCode);
        setText(sheet, R.id.tvMonDateFrom, "Del:  " + summary.dateFrom);
        setText(sheet, R.id.tvMonDateTo, "al:   " + summary.dateTo);

        // Datos Generales
        setText(sheet, R.id.tvMonCollabName, "Colaborador:  " + summary.collaboratorName);
        setText(sheet, R.id.tvMonCollabRole, "Cargo:  " + summary.roleName.toUpperCase(es));
        setText(sheet, R.id.tvMonMonthLabel, "Mes evaluado:  " + summary.monthTitle);
        setText(sheet, R.id.tvMonCollabArea, "Área:  " + displayArea.toUpperCase(es));
        setText(sheet, R.id.tvMonCollabSupervisor, "Responsable de evaluación:  " + displaySupervisor.toUpperCase(es));
        setText(sheet, R.id.tvMonWeeksCountInfo, "Cobertura:  " + summary.weeks.size() + " semanas calendario");

        // Franja de estado oficial (distingue fuente, reportes enviados, aprobaciones y puntos acreditados)
        setText(sheet, R.id.tvMonOfficialSource, summary.fromServer
                ? (summary.monthClosed ? "Oficial · Cerrado" : "Oficial · Servidor")
                : "Vista previa local");
        setText(sheet, R.id.tvMonOfficialReportsCount, "Enviados: " + summary.submittedReportsCount);
        setText(sheet, R.id.tvMonOfficialApprovedCount, "Aprobados: " + summary.approvedEvaluationsCount);
        setText(sheet, R.id.tvMonOfficialPointsCount, "Puntos: " + summary.creditedPoints + " pts");

        // Sección 1: Semanas 1..4/5
        int[] rowIds = {R.id.rowMonWeek0, R.id.rowMonWeek1, R.id.rowMonWeek2, R.id.rowMonWeek3, R.id.rowMonWeek4};
        int[] nameIds = {R.id.tvMonW0Name, R.id.tvMonW1Name, R.id.tvMonW2Name, R.id.tvMonW3Name, R.id.tvMonW4Name};
        int[] rangeIds = {R.id.tvMonW0Range, R.id.tvMonW1Range, R.id.tvMonW2Range, R.id.tvMonW3Range, R.id.tvMonW4Range};
        int[] realIds = {R.id.tvMonW0Real, R.id.tvMonW1Real, R.id.tvMonW2Real, R.id.tvMonW3Real, R.id.tvMonW4Real};
        int[] goalIds = {R.id.tvMonW0Goal, R.id.tvMonW1Goal, R.id.tvMonW2Goal, R.id.tvMonW3Goal, R.id.tvMonW4Goal};
        int[] pctIds = {R.id.tvMonW0Pct, R.id.tvMonW1Pct, R.id.tvMonW2Pct, R.id.tvMonW3Pct, R.id.tvMonW4Pct};

        for (int i = 0; i < rowIds.length; i++) {
            View rowView = sheet.findViewById(rowIds[i]);
            if (i < summary.weeks.size()) {
                if (rowView != null) rowView.setVisibility(View.VISIBLE);
                KpiMonthlyDataAggregator.WeekRow w = summary.weeks.get(i);
                setText(sheet, nameIds[i], "Semana " + w.weekIndexInMonth);
                setText(sheet, rangeIds[i], w.dateRangeShort);
                setText(sheet, realIds[i], w.hasData ? String.valueOf(w.totalRealized) : "");
                setText(sheet, goalIds[i], w.eligible ? ("≥ " + w.weeklyGoal) : "No exigible");

                TextView tvPct = sheet.findViewById(pctIds[i]);
                if (tvPct != null) {
                    if (w.hasData) {
                        tvPct.setText(w.compliancePct + "%");
                        tvPct.setTextColor(resolvePctColor(w.compliancePct));
                    } else {
                        tvPct.setText("—");
                        tvPct.setTextColor(Color.parseColor("#94A3B8"));
                    }
                }
            } else if (rowView != null) {
                rowView.setVisibility(View.GONE);
            }
        }

        // Total Mensual
        setText(sheet, R.id.tvMonTotalMonthLabel, summary.monthTitle);
        setText(sheet, R.id.tvMonTotalReal, summary.evaluatedWeeksCount > 0 ? String.valueOf(summary.totalRealized) : "0");
        setText(sheet, R.id.tvMonTotalGoal, "≥ " + summary.totalMonthlyGoal);
        TextView tvTotalPct = sheet.findViewById(R.id.tvMonTotalPct);
        if (tvTotalPct != null) {
            tvTotalPct.setText(summary.evaluatedWeeksCount > 0 ? (summary.monthlyAvgPct + "%") : "—");
            tvTotalPct.setTextColor(summary.evaluatedWeeksCount > 0
                    ? resolvePctColor(summary.monthlyAvgPct) : Color.parseColor("#94A3B8"));
        }

        // Sección 2: Resumen de Productividad General
        int denomWeeks = summary.eligibleWeeksCount > 0 ? summary.eligibleWeeksCount : Math.max(1, summary.weeks.size());
        setText(sheet, R.id.tvMonSumUnitLabel, "Producción acumulada (" + summary.meta.unitLabel + ")");
        setText(sheet, R.id.tvMonSumProdReal, String.valueOf(summary.totalRealized));
        setText(sheet, R.id.tvMonSumProdGoal, "≥ " + summary.totalMonthlyGoal);
        setText(sheet, R.id.tvMonSumProdPct, summary.productionPct + "%");

        setText(sheet, R.id.tvMonSumEvalReal, summary.evaluatedWeeksCount + " / " + denomWeeks);
        setText(sheet, R.id.tvMonSumEvalGoal, denomWeeks + " sem.");
        setText(sheet, R.id.tvMonSumEvalPct, summary.evaluatedWeeksPct + "%");

        setText(sheet, R.id.tvMonSumMetReal, summary.weeksMetCount + " / " + denomWeeks);
        setText(sheet, R.id.tvMonSumMetGoal, denomWeeks + " sem.");
        setText(sheet, R.id.tvMonSumMetPct, summary.weeksMetPct + "%");

        setText(sheet, R.id.tvMonSumAvgReal, summary.monthlyAvgPct + "%");
        setText(sheet, R.id.tvMonSumAvgPct, summary.monthlyAvgPct + "%");

        // Sección 3: Nivel de Desempeño Mensual (Escala oficial SIGD: 90/80/60/40)
        applyLevelHighlight(sheet, summary.evaluatedWeeksCount > 0 ? summary.monthlyAvgPct : -1);

        // Sección 4: Observaciones Generales del Mes
        final String savedObs = summary.serverObservation != null ? summary.serverObservation : "";
        TextView tvObs = sheet.findViewById(R.id.tvMonGeneralObservations);
        if (tvObs != null) {
            tvObs.setText(savedObs);
        }
        View boxObs = sheet.findViewById(R.id.boxMonObservations);
        if (boxObs != null) {
            if (summary.canEditObservation) {
                boxObs.setOnClickListener(v -> showObservationsDialog(savedObs, summary));
            } else {
                boxObs.setOnClickListener(null);
            }
        }

        // Firmas reales (usuario y supervisor BD)
        setText(sheet, R.id.tvMonSignCollabName, summary.collaboratorName);
        setText(sheet, R.id.tvMonSignSupervisorName, displaySupervisor);

        flSheetContainer.addView(sheet);
    }

    private void showObservationsDialog(String currentText, KpiMonthlyDataAggregator.MonthlySummary summary) {
        if (getContext() == null || selectedMonth == null) return;
        EditText et = new EditText(requireContext());
        et.setMinLines(3);
        et.setHint("Escribe las observaciones generales del mes...");
        et.setText(currentText);
        et.setPadding(36, 24, 36, 24);

        new AlertDialog.Builder(requireContext())
                .setTitle("Observaciones Generales (" + selectedMonth.label + ")")
                .setView(et)
                .setPositiveButton("Guardar", (d, w) -> {
                    String newText = et.getText() != null ? et.getText().toString().trim() : "";
                    persistObservation(newText, summary);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void persistObservation(String newText, KpiMonthlyDataAggregator.MonthlySummary summary) {
        SessionManager session = new SessionManager(requireContext());
        if (!session.isLoggedIn() || !summary.fromServer) {
            KpiMonthlyDataAggregator.saveMonthlyObservations(
                    requireContext(), summary.roleName, summary.collaboratorName,
                    selectedMonth.year, selectedMonth.monthZeroBased, newText
            );
            summary.serverObservation = newText;
            renderMonthlySheet(summary);
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("id_trabajador", summary.workerId > 0 ? summary.workerId : session.getWorkerId());
        body.addProperty("periodo_clave", selectedMonth.periodKey);
        body.addProperty("observacion", newText);

        ApiClient.getService().saveMonthlyKpiObservation(session.getBearerToken(), body)
                .enqueue(new Callback<ApiResponse<JsonObject>>() {
                    @Override
                    public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                        if (response.errorBody() != null) response.errorBody().close();
                        if (!isAdded()) return;
                        if (response.isSuccessful() && response.body() != null && response.body().isSuccessful()) {
                            summary.serverObservation = newText;
                            renderMonthlySheet(summary);
                            Toast.makeText(requireContext(), "Observación mensual guardada en el servidor.", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(requireContext(), "No se pudo guardar en el servidor (HTTP " + response.code() + ").", Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable t) {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), "Sin conexión para guardar la observación mensual.", Toast.LENGTH_LONG).show();
                        }
                    }
                });
    }

    private void exportCurrentMonthlyPdf() {
        if (flSheetContainer == null || flSheetContainer.getChildCount() == 0 || selectedMonth == null) {
            Toast.makeText(requireContext(), "No hay ficha mensual cargada para exportar.", Toast.LENGTH_SHORT).show();
            return;
        }
        View sheetView = flSheetContainer.getChildAt(0);
        String cargoForName = lastSummary != null ? lastSummary.roleName : selectedCargo;
        String jobName = buildMonthlyPdfFileName(cargoForName, selectedMonth.label);
        KpiPrintManager.printView(requireActivity(), sheetView, jobName);
    }

    public static String buildMonthlyPdfFileName(String cargo, String monthLabel) {
        String cleanRole = cargo != null ? cargo.replaceAll("[^\\p{L}0-9 ]", "").trim().replaceAll("\\s+", "_") : "KPI";
        if (cleanRole.isEmpty()) cleanRole = "KPI";
        String cleanMonth = monthLabel != null ? monthLabel.replaceAll("[^\\p{L}0-9 ]", "").trim().replaceAll("\\s+", "_") : "Mes";
        if (cleanMonth.isEmpty()) cleanMonth = "Mes";
        return "KPI_Mensual_" + cleanRole + "_" + cleanMonth;
    }

    private void applyLevelHighlight(View sheet, int pct) {
        int[] ids = {
                R.id.rowMonLevelExcelente,
                R.id.rowMonLevelMuyBueno,
                R.id.rowMonLevelBueno,
                R.id.rowMonLevelRegular,
                R.id.rowMonLevelDeficiente
        };
        for (int id : ids) {
            View row = sheet.findViewById(id);
            if (row != null) row.setBackgroundColor(Color.TRANSPARENT);
        }
        if (pct < 0) return;

        int targetId;
        int highlightColor;
        if (pct >= 90) {
            targetId = R.id.rowMonLevelExcelente;
            highlightColor = Color.parseColor("#DCFCE7");
        } else if (pct >= 80) {
            targetId = R.id.rowMonLevelMuyBueno;
            highlightColor = Color.parseColor("#DBEAFE");
        } else if (pct >= 60) {
            targetId = R.id.rowMonLevelBueno;
            highlightColor = Color.parseColor("#FEF3C7");
        } else if (pct >= 40) {
            targetId = R.id.rowMonLevelRegular;
            highlightColor = Color.parseColor("#FFEDD5");
        } else {
            targetId = R.id.rowMonLevelDeficiente;
            highlightColor = Color.parseColor("#FEE2E2");
        }
        View match = sheet.findViewById(targetId);
        if (match != null) match.setBackgroundColor(highlightColor);
    }

    private int resolvePctColor(int pct) {
        if (pct >= 80) return Color.parseColor("#15803D");
        if (pct >= 60) return Color.parseColor("#D97706");
        return Color.parseColor("#DC2626");
    }

    private void setText(View root, int id, String text) {
        TextView tv = root.findViewById(id);
        if (tv != null) tv.setText(text != null ? text : "");
    }
}
