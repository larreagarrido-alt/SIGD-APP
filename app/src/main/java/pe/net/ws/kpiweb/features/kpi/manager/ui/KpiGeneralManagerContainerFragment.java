package pe.net.ws.kpiweb.features.kpi.manager.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import java.util.List;
import java.util.Locale;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.features.kpi.admin.data.KpiCustomRepository;
import pe.net.ws.kpiweb.features.kpi.auth.KpiDefaultSessionManager;
import pe.net.ws.kpiweb.features.kpi.data.KpiBiometricHelper;
import pe.net.ws.kpiweb.features.kpi.manager.data.KpiGeneralManagerStorageManager;
import pe.net.ws.kpiweb.features.kpi.manager.model.KpiGeneralManagerDayRecord;
import pe.net.ws.kpiweb.features.kpi.manager.model.KpiGeneralManagerWeekReport;
import pe.net.ws.kpiweb.features.kpi.notification.KpiSoundHelper;
import pe.net.ws.kpiweb.features.kpi.ui.KpiCustomKeypadDialog;
import pe.net.ws.kpiweb.features.kpi.ui.KpiPandaSuccessDialog;
import pe.net.ws.kpiweb.features.kpi.ui.KpiReportsHubFragment;
import pe.net.ws.kpiweb.features.kpi.ui.KpiRoleSelectorFragment;

/**
 * Módulo Ejecutivo del GERENTE GENERAL (👔 Colaborador / Conectado al Rol ADMIN).
 * Implementa el flujo estándar de Colaboradores (Lunes a Sábado, 1 jornada diaria):
 * - Bloque 1: Control Diario de Gestión (Propia)
 * - Bloque 2: Supervisión de las Áreas de la Empresa
 * - Rutina de Gestión (08:00 a.m. – 01:30 p.m.)
 * - Cierre Semanal (Resumen, Logros, Dificultades y Plan de Mejora)
 * - Validación biométrica con huella, bloqueo en modo solo lectura (0.45f) y sincronización
 *   instantánea con la hoja oficial del Centro de Reportes Semanales (SIGD).
 */
public class KpiGeneralManagerContainerFragment extends Fragment {

    private static final String[] SHORT_LABELS = {"LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB"};

    private KpiGeneralManagerStorageManager storageManager;
    private int selectedDayIndex = 0;
    private KpiGeneralManagerDayRecord activeDay;

    private ScrollView formScroll;
    private final TextView[] dayPills = new TextView[6];
    private TextView tvActiveDayTitle;
    private TextView tvReadOnlyDayNotice;

    private LinearLayout block1Card;
    private LinearLayout block2Card;
    private LinearLayout blockSummaryCard;

    // Bloque 1: Control diario de gestión (propia)
    private TextView tvB1IndicatorBadge;
    private TextView tvB1GoalBadge;
    private TextView tvB1TrackingVal;
    private TextView tvB1OwnPctVal;
    private TextView tvB1OwnObsVal;

    // Bloque 2: Supervisión de las áreas de la empresa
    private TextView tvB2SupervisedAreaVal;
    private TextView tvB2AreaPctVal;
    private TextView tvB2AreaObsVal;
    private TextView tvB2AreaActionsVal;

    // Bloque Resumen y Cierre Semanal (Secciones 3, 5, 6 y 7)
    private TextView tvWeeklyIndicatorsVal;
    private TextView tvWeeklyIssuesVal;
    private TextView tvAchievementsVal;
    private TextView tvDifficultiesVal;
    private TextView tvImprovementPlanVal;

    private TextView btnSubmitManagerDay;
    private LinearLayout routineRowsContainer;

    public static KpiGeneralManagerContainerFragment newInstance() {
        return new KpiGeneralManagerContainerFragment();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        KpiDefaultSessionManager.getInstance().setActiveRoleAndMode("Gerente General", false);
        storageManager = KpiGeneralManagerStorageManager.getInstance(requireContext());

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.kpi_light_bg));
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(buildHeader());

        FrameLayout content = new FrameLayout(requireContext());
        content.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        formScroll = buildFormContent();
        content.addView(formScroll);
        root.addView(content);

        pe.net.ws.kpiweb.features.kpi.data.KpiOfficialTemplateEngine.getInstance(requireContext())
                .syncTemplateToRoleForms(requireContext(), "Gerente General");
        pe.net.ws.kpiweb.features.kpi.data.KpiOfficialTemplateEngine.getInstance(requireContext())
                .applyTemplateToFormView(requireContext(), "Gerente General", root);
        loadDayByIndex(storageManager.getTodayDayIndex());
        return root;
    }

    private void scrollFormToTop() {
        if (formScroll != null) {
            formScroll.post(() -> formScroll.smoothScrollTo(0, 0));
        }
    }

    private void jumpToNextPendingManagerDay() {
        int nextIdx = storageManager.getNextUnlockedDayIndexAfter(selectedDayIndex);
        KpiGeneralManagerWeekReport week = storageManager.getCurrentWeek();
        if (nextIdx != -1 && week != null && nextIdx < week.getDays().size()) {
            loadDayByIndex(nextIdx);
            scrollFormToTop();
            Toast.makeText(getContext(),
                    "➔ Cargando " + week.getDays().get(nextIdx).getDayName() + " (pendiente de llenar)",
                    Toast.LENGTH_SHORT).show();
        } else {
            scrollFormToTop();
            Toast.makeText(getContext(),
                    "✓ Todos los días de la semana ya fueron enviados",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(requireContext());
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundResource(R.drawable.kpi_bg_header_elegant);
        header.setPadding(dp(16), dp(16), dp(16), dp(14));

        LinearLayout topRow = new LinearLayout(requireContext());
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView btnBack = new ImageView(requireContext());
        btnBack.setImageResource(R.drawable.kpi_ic_arrow_back_bold);
        btnBack.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btnBack.setPadding(dp(9), dp(9), dp(9), dp(9));
        btnBack.setBackgroundResource(R.drawable.kpi_bg_translucent_pill);
        btnBack.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        btnBack.setOnClickListener(v -> navigateBack());
        if (!(requireActivity() instanceof pe.net.ws.kpiweb.features.collaborator.kpi.CollaboratorKpiIntegrationActivity)) topRow.addView(btnBack);

        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = dp(10);
        col.setLayoutParams(colLp);

        TextView tvSub = new TextView(requireContext());
        String displayName = resolveActiveManagerName().toUpperCase(Locale.getDefault());
        tvSub.setText("COLABORADOR: " + displayName + " · GERENTE GENERAL (ADMIN)");
        tvSub.setTextColor(Color.WHITE);
        tvSub.setTextSize(10.5f);
        tvSub.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(tvSub);

        TextView tvTitle = new TextView(requireContext());
        tvTitle.setText("Control Diario de Gestión + Supervisión");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(16.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(tvTitle);

        topRow.addView(col);

        TextView btnGoToReport = new TextView(requireContext());
        btnGoToReport.setText("Reporte");
        btnGoToReport.setCompoundDrawablesWithIntrinsicBounds(R.drawable.kpi_ic_report_bar, 0, 0, 0);
        btnGoToReport.setCompoundDrawablePadding(dp(6));
        btnGoToReport.setTextSize(12f);
        btnGoToReport.setTypeface(Typeface.DEFAULT_BOLD);
        btnGoToReport.setTextColor(Color.WHITE);
        btnGoToReport.setGravity(Gravity.CENTER_VERTICAL);
        btnGoToReport.setBackgroundResource(R.drawable.kpi_bg_translucent_pill);
        btnGoToReport.setPadding(dp(12), dp(8), dp(14), dp(8));
        btnGoToReport.setOnClickListener(v -> openReportsHub());
        topRow.addView(btnGoToReport);

        header.addView(topRow);
        return header;
    }

    private String resolveActiveManagerName() {
        pe.net.ws.kpiweb.features.kpi.data.KpiCollaboratorsRepository repo =
                pe.net.ws.kpiweb.features.kpi.data.KpiCollaboratorsRepository.getInstance(requireContext());
        repo.syncWithSession();
        List<pe.net.ws.kpiweb.features.kpi.model.KpiCollaboratorProfile> list =
                repo.getCollaboratorsForRole("Gerente General");
        if (list != null && !list.isEmpty()) {
            String n = list.get(0).getName();
            if (n != null && !n.trim().isEmpty()) {
                return n.trim();
            }
        }
        String authName = KpiDefaultSessionManager.getInstance().getAuthenticatedUserName();
        if (authName != null && !authName.trim().isEmpty() && !authName.equals("Colaborador WebSite+")) {
            return authName.trim();
        }
        return "Colaborador (Gerente General)";
    }

    private void openReportsHub() {
        if (getActivity() != null) {
            String collabName = resolveActiveManagerName();
            getActivity().getSupportFragmentManager().beginTransaction()
                    .replace(R.id.main, KpiReportsHubFragment.newInstanceExclusive("Gerente General", collabName))
                    .addToBackStack(null)
                    .commit();
        }
    }

    private ScrollView buildFormContent() {
        ScrollView sv = new ScrollView(requireContext());
        sv.setFillViewport(true);

        LinearLayout body = new LinearLayout(requireContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(28));

        // 1. Selector de Días (Lunes a Sábado)
        LinearLayout dayCard = createCard();
        tvActiveDayTitle = new TextView(requireContext());
        tvActiveDayTitle.setTextSize(14f);
        tvActiveDayTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvActiveDayTitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_primary));
        dayCard.addView(tvActiveDayTitle);

        LinearLayout weekRow = new LinearLayout(requireContext());
        weekRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.topMargin = dp(10);
        weekRow.setLayoutParams(wLp);

        for (int i = 0; i < 6; i++) {
            final int idx = i;
            TextView pill = new TextView(requireContext());
            pill.setText(SHORT_LABELS[i]);
            pill.setGravity(Gravity.CENTER);
            pill.setTextSize(12f);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
            if (i < 5) pLp.rightMargin = dp(4);
            pill.setLayoutParams(pLp);
            pill.setOnClickListener(v -> {
                if (idx == selectedDayIndex && activeDay != null && activeDay.isLocked()) {
                    jumpToNextPendingManagerDay();
                } else {
                    loadDayByIndex(idx);
                    scrollFormToTop();
                }
            });
            dayPills[i] = pill;
            weekRow.addView(pill);
        }
        dayCard.addView(weekRow);

        tvReadOnlyDayNotice = new TextView(requireContext());
        tvReadOnlyDayNotice.setTextSize(12f);
        tvReadOnlyDayNotice.setTypeface(Typeface.DEFAULT_BOLD);
        tvReadOnlyDayNotice.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_success_text));
        tvReadOnlyDayNotice.setBackgroundResource(R.drawable.kpi_senior_bg_pill_green);
        tvReadOnlyDayNotice.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams roLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        roLp.topMargin = dp(10);
        tvReadOnlyDayNotice.setLayoutParams(roLp);
        tvReadOnlyDayNotice.setVisibility(View.GONE);
        tvReadOnlyDayNotice.setOnClickListener(v -> jumpToNextPendingManagerDay());
        dayCard.addView(tvReadOnlyDayNotice);

        body.addView(dayCard);

        // 2. BLOQUE 1 · CONTROL DIARIO DE GESTIÓN (PROPIA)
        block1Card = createCard();
        block1Card.addView(createTitle("1 · CONTROL DIARIO DE GESTIÓN (PROPIA)"));

        // Ficha informativa del indicador y meta del día
        LinearLayout goalBanner = new LinearLayout(requireContext());
        goalBanner.setOrientation(LinearLayout.VERTICAL);
        goalBanner.setBackgroundResource(R.drawable.kpi_bg_card_elegant_accent);
        goalBanner.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gbLp.topMargin = dp(8);
        goalBanner.setLayoutParams(gbLp);

        tvB1IndicatorBadge = new TextView(requireContext());
        tvB1IndicatorBadge.setTextSize(13.5f);
        tvB1IndicatorBadge.setTypeface(Typeface.DEFAULT_BOLD);
        tvB1IndicatorBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_primary));
        goalBanner.addView(tvB1IndicatorBadge);

        tvB1GoalBadge = new TextView(requireContext());
        tvB1GoalBadge.setTextSize(12f);
        tvB1GoalBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_secondary));
        LinearLayout.LayoutParams goalSubLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        goalSubLp.topMargin = dp(2);
        tvB1GoalBadge.setLayoutParams(goalSubLp);
        goalBanner.addView(tvB1GoalBadge);
        block1Card.addView(goalBanner);

        tvB1OwnPctVal = addNumericRow(
                block1Card,
                "Cantidad Realizada Hoy",
                "",
                0,
                val -> {
                    if (activeDay != null) {
                        activeDay.setPriorityCount(val);
                        activeDay.setTrackingPerformed(String.valueOf(val));
                        int goal = extractGoalNumber(activeDay.getDailyGoalText(), 3);
                        int autoPct = goal <= 0 ? 100 : Math.min(100, Math.round((val * 100f) / goal));
                        activeDay.setOwnCompliancePct(autoPct);
                        storageManager.saveToPrefs();
                    }
                }
        );

        tvB1OwnObsVal = addLabeledTextBox(
                block1Card,
                "Observaciones de Gestión Propia",
                "Ej. Revisión y alineación de metas...",
                "Observaciones (Gestión Propia)",
                text -> {
                    if (activeDay != null) {
                        activeDay.setOwnObservations(text);
                        storageManager.saveToPrefs();
                    }
                }
        );

        body.addView(block1Card);

        // 3. BLOQUE 2 · SUPERVISIÓN DE LAS ÁREAS DE LA EMPRESA
        block2Card = createCard();
        block2Card.addView(createTitle("2 · SUPERVISIÓN DE LAS ÁREAS DE LA EMPRESA"));

        // Selector múltiple de cargos/áreas supervisadas (sin escritura manual)
        TextView lblAreas = new TextView(requireContext());
        lblAreas.setText("Áreas / Cargos Supervisados Hoy (Toca para seleccionar)");
        lblAreas.setTextSize(11.5f);
        lblAreas.setTypeface(Typeface.DEFAULT_BOLD);
        lblAreas.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_secondary));
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = dp(8);
        lblAreas.setLayoutParams(lblLp);
        block2Card.addView(lblAreas);

        tvB2SupervisedAreaVal = new TextView(requireContext());
        tvB2SupervisedAreaVal.setHint("Toca aquí para marcar los cargos supervisados hoy...");
        tvB2SupervisedAreaVal.setTextSize(12.5f);
        tvB2SupervisedAreaVal.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_primary));
        tvB2SupervisedAreaVal.setHintTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_gray_light));
        tvB2SupervisedAreaVal.setBackgroundResource(R.drawable.kpi_designer_bg_day_unselected);
        tvB2SupervisedAreaVal.setPadding(dp(12), dp(10), dp(12), dp(10));
        tvB2SupervisedAreaVal.setMinimumHeight(dp(46));
        LinearLayout.LayoutParams areaBoxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        areaBoxLp.topMargin = dp(4);
        tvB2SupervisedAreaVal.setLayoutParams(areaBoxLp);
        tvB2SupervisedAreaVal.setOnClickListener(v -> {
            if (activeDay != null && activeDay.isLocked()) {
                jumpToNextPendingManagerDay();
                return;
            }
            showSupervisedAreasPicker();
        });
        block2Card.addView(tvB2SupervisedAreaVal);

        tvB2AreaPctVal = new TextView(requireContext());
        tvB2AreaPctVal.setTextSize(12f);
        tvB2AreaPctVal.setTypeface(Typeface.DEFAULT_BOLD);
        tvB2AreaPctVal.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_primary));
        tvB2AreaPctVal.setPadding(dp(4), dp(8), dp(4), dp(4));
        block2Card.addView(tvB2AreaPctVal);

        tvB2AreaActionsVal = addLabeledTextBox(
                block2Card,
                "Acciones Realizadas / Decisiones",
                "Ej. Ajuste de contenidos / Revisión y validación...",
                "Acciones Realizadas",
                text -> {
                    if (activeDay != null) {
                        activeDay.setAreaActions(text);
                        storageManager.saveToPrefs();
                    }
                }
        );

        tvB2AreaObsVal = addLabeledTextBox(
                block2Card,
                "Principales Observaciones del Área",
                "Ej. Avance de campañas / Cumplimiento de cronograma...",
                "Principales Observaciones",
                text -> {
                    if (activeDay != null) {
                        activeDay.setAreaObservations(text);
                        storageManager.saveToPrefs();
                    }
                }
        );

        body.addView(block2Card);

        // 4. (La rutina/horario ahora vive exclusivamente en el Módulo de Horarios)

        // 5. CIERRE SEMANAL DE GERENCIA (Secciones 4, 5 y 6 · Solo Sábado)
        blockSummaryCard = createCard();
        blockSummaryCard.addView(createTitle("4, 5 Y 6 · CIERRE SEMANAL DE GERENCIA (SÁBADO)"));

        KpiGeneralManagerWeekReport currentWeek = storageManager.getCurrentWeek();

        tvAchievementsVal = addLabeledTextBox(
                blockSummaryCard,
                "4 · Logros de la Semana",
                "Ej. Cumplimiento de metas, avance de campañas, coordinación entre áreas...",
                "Logros de la Semana",
                text -> {
                    KpiGeneralManagerWeekReport w = storageManager.getCurrentWeek();
                    if (w != null) {
                        w.setAchievements(text);
                        storageManager.saveToPrefs();
                    }
                }
        );
        if (currentWeek != null) {
            tvAchievementsVal.setText(currentWeek.getAchievements());
        }

        tvDifficultiesVal = addLabeledTextBox(
                blockSummaryCard,
                "5 · Dificultades / Incidencias",
                "Ej. Retrasos detectados, ajustes de presupuesto o incidencias en áreas...",
                "Dificultades / Incidencias",
                text -> {
                    KpiGeneralManagerWeekReport w = storageManager.getCurrentWeek();
                    if (w != null) {
                        w.setDifficulties(text);
                        storageManager.saveToPrefs();
                    }
                }
        );
        if (currentWeek != null) {
            tvDifficultiesVal.setText(currentWeek.getDifficulties());
        }

        tvImprovementPlanVal = addLabeledTextBox(
                blockSummaryCard,
                "6 · Plan de Mejora (Próxima Semana)",
                "Ej. Acciones concretas de mejora y seguimiento para la próxima semana...",
                "Plan de Mejora",
                text -> {
                    KpiGeneralManagerWeekReport w = storageManager.getCurrentWeek();
                    if (w != null) {
                        w.setImprovementPlan(text);
                        storageManager.saveToPrefs();
                    }
                }
        );
        if (currentWeek != null) {
            tvImprovementPlanVal.setText(currentWeek.getImprovementPlan());
        }

        body.addView(blockSummaryCard);

        btnSubmitManagerDay = new TextView(requireContext());
        btnSubmitManagerDay.setText("Enviar KPI del Día");
        btnSubmitManagerDay.setGravity(Gravity.CENTER);
        btnSubmitManagerDay.setTextSize(14f);
        btnSubmitManagerDay.setTypeface(Typeface.DEFAULT_BOLD);
        btnSubmitManagerDay.setTextColor(Color.WHITE);
        btnSubmitManagerDay.setBackgroundResource(R.drawable.kpi_bg_btn_elegant);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        fLp.topMargin = dp(8);
        fLp.bottomMargin = dp(12);
        btnSubmitManagerDay.setLayoutParams(fLp);
        btnSubmitManagerDay.setOnClickListener(v -> {
            if (activeDay != null && activeDay.isLocked()) {
                jumpToNextPendingManagerDay();
            } else {
                submitManagerDay();
            }
        });
        body.addView(btnSubmitManagerDay);
        sv.addView(body);
        return sv;
    }

    private View buildRoutineCard() {
        LinearLayout card = createCard();
        card.addView(createTitle("RUTINA DE GESTIÓN · SINCRONIZADA CON HORARIO OFICIAL"));
        routineRowsContainer = new LinearLayout(requireContext());
        routineRowsContainer.setOrientation(LinearLayout.VERTICAL);
        card.addView(routineRowsContainer);
        refreshRoutineFromSchedule(selectedDayIndex);
        return card;
    }

    private void refreshRoutineFromSchedule(int dayIndex) {
        if (routineRowsContainer == null || getContext() == null) return;
        routineRowsContainer.removeAllViews();
        pe.net.ws.kpiweb.features.schedule.model.ScheduleProfile sch =
                pe.net.ws.kpiweb.features.schedule.data.ScheduleRepository
                        .getInstance(requireContext())
                        .findByRoleName("Gerente General");
        if (sch != null && sch.slots != null && !sch.slots.isEmpty()) {
            for (pe.net.ws.kpiweb.features.schedule.model.Slot slot : sch.slots) {
                String act = slot.itemFor(dayIndex);
                if (act == null || act.trim().isEmpty()) continue;
                addRoutineRow(slot.label, act);
            }
        }
        if (routineRowsContainer.getChildCount() == 0) {
            addRoutineRow("08:00 - 13:30", "Gestión directiva según horario oficial de Gerencia");
        }
    }

    private void addRoutineRow(String hour, String activity) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.kpi_designer_bg_day_unselected);
        row.setPadding(dp(10), dp(7), dp(10), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        row.setLayoutParams(lp);

        TextView tvHour = new TextView(requireContext());
        tvHour.setText(hour);
        tvHour.setTextSize(11.5f);
        tvHour.setTypeface(Typeface.DEFAULT_BOLD);
        tvHour.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_primary));
        tvHour.setLayoutParams(new LinearLayout.LayoutParams(dp(96), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(tvHour);

        TextView tvAct = new TextView(requireContext());
        tvAct.setText(activity);
        tvAct.setTextSize(12f);
        tvAct.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_primary));
        tvAct.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvAct);

        routineRowsContainer.addView(row);
    }

    private interface IntConsumer {
        void accept(int val);
    }

    private interface StrConsumer {
        void accept(String val);
    }

    private TextView addNumericRow(LinearLayout parent, String title, String sub, int metaHint, IntConsumer onChange) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.kpi_designer_bg_day_unselected);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);

        LinearLayout textCol = new LinearLayout(requireContext());
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(requireContext());
        tvT.setText(title);
        tvT.setTextSize(13f);
        tvT.setTypeface(Typeface.DEFAULT_BOLD);
        tvT.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_primary));
        textCol.addView(tvT);

        TextView tvS = new TextView(requireContext());
        tvS.setText(sub);
        tvS.setTextSize(11f);
        tvS.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_secondary));
        if (sub == null || sub.trim().isEmpty()) {
            tvS.setVisibility(View.GONE);
        }
        textCol.addView(tvS);
        row.addView(textCol);

        TextView box = new TextView(requireContext());
        box.setText(String.valueOf(metaHint));
        box.setGravity(Gravity.CENTER);
        box.setTextSize(16f);
        box.setTypeface(Typeface.DEFAULT_BOLD);
        box.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_primary));
        box.setBackgroundResource(R.drawable.kpi_senior_bg_input);
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(68), dp(46)));

        View.OnClickListener openPad = v -> {
            if (activeDay != null && activeDay.isLocked()) {
                jumpToNextPendingManagerDay();
                return;
            }
            int curr = 0;
            try { curr = Integer.parseInt(box.getText().toString().trim()); } catch (Exception ignored) {}
            KpiCustomKeypadDialog.showNumeric(requireContext(), title, sub, curr, metaHint, value -> {
                box.setText(String.valueOf(value));
                onChange.accept(value);
            });
        };
        box.setOnClickListener(openPad);
        row.setOnClickListener(openPad);

        row.addView(box);
        parent.addView(row);
        return box;
    }

    private TextView addLabeledTextBox(LinearLayout parent, String label, String hint, String dialogTitle, StrConsumer onChange) {
        TextView tvLabel = new TextView(requireContext());
        tvLabel.setText(label);
        tvLabel.setTextSize(12f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        tvLabel.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_primary));
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = dp(10);
        tvLabel.setLayoutParams(lblLp);
        parent.addView(tvLabel);

        TextView box = new TextView(requireContext());
        box.setHint(hint);
        box.setTextSize(12.5f);
        box.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_primary));
        box.setHintTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_gray_light));
        box.setBackgroundResource(R.drawable.kpi_junior_bg_input);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.setMinimumHeight(dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        box.setLayoutParams(lp);
        box.setOnClickListener(v -> {
            if (activeDay != null && activeDay.isLocked()) {
                jumpToNextPendingManagerDay();
                return;
            }
            KpiCustomKeypadDialog.showText(
                    requireContext(), dialogTitle, "Ingresa el detalle de gestión",
                    box.getText().toString(), text -> {
                        box.setText(text);
                        onChange.accept(text);
                    });
        });
        parent.addView(box);
        return box;
    }

    private void loadDayByIndex(int index) {
        KpiGeneralManagerWeekReport week = storageManager.getCurrentWeek();
        if (week == null || week.getDays().isEmpty()) return;

        int safeIdx = Math.max(0, Math.min(index, week.getDays().size() - 1));
        selectedDayIndex = safeIdx;
        activeDay = week.getDays().get(safeIdx);
        boolean locked = activeDay.isLocked();

        for (int i = 0; i < 6 && i < week.getDays().size(); i++) {
            boolean sel = (i == safeIdx);
            boolean dayDone = week.getDays().get(i).isLocked();
            dayPills[i].setText(dayDone ? SHORT_LABELS[i] + " ✓" : SHORT_LABELS[i]);
            if (sel) {
                dayPills[i].setBackgroundResource(R.drawable.kpi_bg_btn_elegant);
                dayPills[i].setTextColor(Color.WHITE);
                dayPills[i].setAlpha(1.0f);
            } else if (dayDone) {
                dayPills[i].setBackgroundResource(R.drawable.kpi_designer_bg_day_completed);
                dayPills[i].setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_success_text));
                dayPills[i].setAlpha(0.55f);
            } else {
                dayPills[i].setBackgroundResource(R.drawable.kpi_designer_bg_day_unselected);
                dayPills[i].setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_text_primary));
                dayPills[i].setAlpha(1.0f);
            }
        }

        tvActiveDayTitle.setText(activeDay.getDayName() + " · " + activeDay.getDate() + " (" + week.getWeekId() + ")");

        // Sincronizar indicador y meta en vivo desde el Editor Maestro de KPIs (si fue editado)
        pe.net.ws.kpiweb.features.kpi.data.KpiOfficialTemplateEngine tplEngine =
                pe.net.ws.kpiweb.features.kpi.data.KpiOfficialTemplateEngine.getInstance(requireContext());
        String liveAct = tplEngine.getSemanticField(
                "Gerente General", "day_activity_" + safeIdx, KpiGeneralManagerStorageManager.DEFAULT_INDICATORS[safeIdx]);
        String liveGoal = tplEngine.getSemanticField(
                "Gerente General", "day_goal_label_" + safeIdx, KpiGeneralManagerStorageManager.DEFAULT_GOALS[safeIdx]);
        if (liveAct != null && !liveAct.trim().isEmpty()) {
            activeDay.setMainIndicator(liveAct.trim());
        }
        if (liveGoal != null && !liveGoal.trim().isEmpty()) {
            activeDay.setDailyGoalText(liveGoal.trim());
        }

        tvB1IndicatorBadge.setText("Indicador Principal: " + activeDay.getMainIndicator());
        tvB1GoalBadge.setText("Meta del Día: " + activeDay.getDailyGoalText());

        tvB1OwnPctVal.setText(String.valueOf(activeDay.getPriorityCount()));
        tvB1OwnObsVal.setText(activeDay.getOwnObservations());

        tvB2SupervisedAreaVal.setText(activeDay.getSupervisedArea());
        updateAreaSupervisionSummaryBadge();
        tvB2AreaObsVal.setText(activeDay.getAreaObservations());
        tvB2AreaActionsVal.setText(activeDay.getAreaActions());

        // Observaciones diarias disponibles todos los días (opcionales); Cierre Semanal (4, 5 y 6) solo Sábado
        tvB1OwnObsVal.setVisibility(View.VISIBLE);
        tvB2AreaActionsVal.setVisibility(View.VISIBLE);
        tvB2AreaObsVal.setVisibility(View.VISIBLE);
        if (blockSummaryCard != null) {
            blockSummaryCard.setVisibility(safeIdx == 5 ? View.VISIBLE : View.GONE);
        }

        tvAchievementsVal.setText(week.getAchievements());
        tvDifficultiesVal.setText(week.getDifficulties());
        tvImprovementPlanVal.setText(week.getImprovementPlan());

        float contentAlpha = locked ? 0.45f : 1.0f;
        block1Card.setAlpha(contentAlpha);
        block2Card.setAlpha(contentAlpha);

        if (locked) {
            int nextIdx = storageManager.getNextUnlockedDayIndexAfter(safeIdx);
            tvReadOnlyDayNotice.setVisibility(View.VISIBLE);
            if (nextIdx != -1) {
                String nextName = week.getDays().get(nextIdx).getDayName();
                tvReadOnlyDayNotice.setText("✓ " + activeDay.getDayName() + " ya enviado (Solo lectura). Toca aquí para avanzar a " + nextName + ".");
                btnSubmitManagerDay.setEnabled(true);
                btnSubmitManagerDay.setAlpha(1.0f);
                btnSubmitManagerDay.setText("Ir al siguiente día pendiente (" + nextName + ")");
            } else {
                tvReadOnlyDayNotice.setText("✓ Semana completa enviada y sellada (Solo visualización).");
                btnSubmitManagerDay.setEnabled(false);
                btnSubmitManagerDay.setAlpha(0.55f);
                btnSubmitManagerDay.setText("KPI Semanal Completo (Solo lectura)");
            }
        } else {
            tvReadOnlyDayNotice.setVisibility(View.GONE);
            btnSubmitManagerDay.setEnabled(true);
            btnSubmitManagerDay.setAlpha(1.0f);
            btnSubmitManagerDay.setText(safeIdx == 5
                    ? "Enviar KPI Semanal (Sábado)"
                    : "Enviar KPI de " + activeDay.getDayName());
        }
    }

    private void showSupervisedAreasPicker() {
        if (activeDay == null || getContext() == null) return;
        java.util.List<pe.net.ws.kpiweb.features.schedule.model.ScheduleProfile> profiles =
                pe.net.ws.kpiweb.features.schedule.data.ScheduleRepository.getInstance(requireContext()).getAll();
        java.util.List<String> roleOptions = new java.util.ArrayList<>();
        for (pe.net.ws.kpiweb.features.schedule.model.ScheduleProfile p : profiles) {
            if (p != null && p.roleName != null && !p.roleName.equalsIgnoreCase("Gerente General")) {
                roleOptions.add(p.roleName);
            }
        }
        if (roleOptions.isEmpty()) return;

        final String[] items = roleOptions.toArray(new String[0]);
        final boolean[] checked = new boolean[items.length];
        String currentAreas = activeDay.getSupervisedArea();
        if (currentAreas != null && !currentAreas.trim().isEmpty()) {
            for (int i = 0; i < items.length; i++) {
                checked[i] = currentAreas.toLowerCase(java.util.Locale.ROOT)
                        .contains(items[i].toLowerCase(java.util.Locale.ROOT));
            }
        }

        final boolean[] allCheckedInitial = {true};
        for (boolean b : checked) {
            if (!b) {
                allCheckedInitial[0] = false;
                break;
            }
        }

        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(selectedDayIndex == 5
                        ? "Reunión de Sábado: Selecciona todas o una por una"
                        : "Selecciona las áreas / cargos supervisados hoy")
                .setMultiChoiceItems(items, checked, (d, which, isChecked) -> {
                    checked[which] = isChecked;
                    if (d instanceof androidx.appcompat.app.AlertDialog) {
                        android.widget.Button neutralBtn = ((androidx.appcompat.app.AlertDialog) d)
                                .getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL);
                        if (neutralBtn != null) {
                            boolean allNow = true;
                            for (boolean b : checked) {
                                if (!b) { allNow = false; break; }
                            }
                            neutralBtn.setText(allNow ? "Desmarcar todas" : "Marcar todas");
                        }
                    }
                })
                .setNeutralButton(allCheckedInitial[0] ? "Desmarcar todas" : "Marcar todas", null)
                .setPositiveButton("Aplicar", (d, which) -> {
                    StringBuilder sb = new StringBuilder();
                    int count = 0;
                    for (int i = 0; i < items.length; i++) {
                        if (checked[i]) {
                            if (count > 0) sb.append(", ");
                            sb.append(items[i]);
                            count++;
                        }
                    }
                    activeDay.setSupervisedArea(sb.toString());
                    int autoPct = Math.min(100, Math.round((count * 100f) / 3f));
                    activeDay.setAreaCompliancePct(autoPct);
                    storageManager.saveToPrefs();
                    tvB2SupervisedAreaVal.setText(activeDay.getSupervisedArea());
                    updateAreaSupervisionSummaryBadge();
                })
                .setNegativeButton("Cancelar", null)
                .create();

        dialog.setOnShowListener(d -> {
            android.widget.Button neutralBtn = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL);
            if (neutralBtn != null) {
                neutralBtn.setOnClickListener(v -> {
                    boolean allNow = true;
                    for (boolean b : checked) {
                        if (!b) { allNow = false; break; }
                    }
                    boolean targetState = !allNow;
                    android.widget.ListView lv = dialog.getListView();
                    for (int i = 0; i < items.length; i++) {
                        checked[i] = targetState;
                        if (lv != null) {
                            lv.setItemChecked(i, targetState);
                        }
                    }
                    neutralBtn.setText(targetState ? "Desmarcar todas" : "Marcar todas");
                });
            }
        });
        dialog.show();
    }

    private void updateAreaSupervisionSummaryBadge() {
        if (activeDay == null || tvB2AreaPctVal == null) return;
        String areas = activeDay.getSupervisedArea();
        int count = 0;
        if (areas != null && !areas.trim().isEmpty()) {
            for (String part : areas.split(",")) {
                if (!part.trim().isEmpty()) count++;
            }
        }
        int pct = activeDay.getAreaCompliancePct();
        tvB2AreaPctVal.setText("Cargos supervisados hoy: " + count);
    }

    private int extractGoalNumber(String goalText, int fallback) {
        if (goalText == null) return fallback;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)").matcher(goalText);
        if (m.find()) {
            try {
                int parsed = Integer.parseInt(m.group(1));
                if (parsed > 0 && parsed <= 50) return parsed;
            } catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    private void saveActiveDayLocked() {
        if (activeDay == null) return;
        int defaultGoal = extractGoalNumber(KpiGeneralManagerStorageManager.DEFAULT_GOALS[selectedDayIndex], 3);
        int liveGoal = extractGoalNumber(activeDay.getDailyGoalText(), defaultGoal);
        int count = activeDay.getPriorityCount();
        int autoPct = liveGoal <= 0 ? 100 : Math.min(100, Math.round((count * 100f) / liveGoal));
        activeDay.setOwnCompliancePct(autoPct);
        activeDay.setTrackingPerformed(String.valueOf(count));

        storageManager.saveDayRecord(activeDay);

        if (getContext() != null) {
            KpiCustomRepository.getInstance(requireContext()).saveRoleDailyEvaluation(
                    "Gerente General",
                    activeDay.getDate(),
                    "KPI-GG-DIRECCION",
                    activeDay.getMainIndicator() + " · Supervisión: " + activeDay.getSupervisedArea(),
                    activeDay.getOwnCompliancePct(),
                    100,
                    (activeDay.getOwnCompliancePct() + activeDay.getAreaCompliancePct()) / 2.0,
                    false,
                    activeDay.getOwnObservations()
            );
        }
    }

    private void submitManagerDay() {
        if (activeDay == null) return;
        String dayName = activeDay.getDayName();
        KpiBiometricHelper.authenticate(this, "Enviar KPI de " + dayName + " · Gerente General", new KpiBiometricHelper.BiometricCallback() {
            @Override
            public void onSuccess() {
                onManagerDayBiometricConfirmed();
            }

            @Override
            public void onError(int errorCode, String errorMessage) {
                if (errorCode == -1) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Confirmar Envío · Gerente General")
                            .setMessage("¿Confirmas el envío de Gestión y Supervisión de " + dayName + "?")
                            .setNegativeButton("Cancelar", null)
                            .setPositiveButton("Confirmar", (d, w) -> onManagerDayBiometricConfirmed())
                            .show();
                } else {
                    Toast.makeText(getContext(), "Verificación biométrica cancelada", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailed() {
                Toast.makeText(getContext(), "Biometría no reconocida", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void onManagerDayBiometricConfirmed() {
        final int justSentIdx = selectedDayIndex;
        final String sentDayName = activeDay != null ? activeDay.getDayName() : "Día";
        final int pct = activeDay != null
                ? Math.round((activeDay.getOwnCompliancePct() + activeDay.getAreaCompliancePct()) / 2f)
                : 100;

        saveActiveDayLocked();

        boolean allComplete = storageManager.areAllCurrentWeekDaysLocked();
        boolean isWeeklySaturdayOrComplete = (justSentIdx == 5 || allComplete);
        int nextIdx = storageManager.getNextUnlockedDayIndexAfter(justSentIdx);
        KpiGeneralManagerWeekReport week = storageManager.getCurrentWeek();

        if (isWeeklySaturdayOrComplete) {
            KpiSoundHelper.playCollaboratorWeekendSuccess(requireContext());
            loadDayByIndex(justSentIdx);
            scrollFormToTop();
            KpiPandaSuccessDialog.show(requireContext(), "Gerente General", false,
                    allComplete ? "KPI Semanal Completo" : sentDayName,
                    pct, Math.max(10, pct), () -> {
                        if (nextIdx != -1) {
                            loadDayByIndex(nextIdx);
                            scrollFormToTop();
                        }
                    });
        } else if (nextIdx != -1 && week != null && nextIdx < week.getDays().size()) {
            String nextName = week.getDays().get(nextIdx).getDayName();
            loadDayByIndex(nextIdx);
            scrollFormToTop();
            Toast.makeText(getContext(),
                    "✓ " + sentDayName + " enviado · Ahora en " + nextName,
                    Toast.LENGTH_SHORT).show();
        } else {
            KpiSoundHelper.playDailySuccess(requireContext());
            loadDayByIndex(justSentIdx);
            scrollFormToTop();
        }
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.kpi_bg_card_white);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView createTitle(String text) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.kpi_primary));
        return tv;
    }

    private void navigateBack() {
        if (getActivity() == null) return;
        if (getActivity().getSupportFragmentManager().getBackStackEntryCount() > 0) {
            getActivity().getSupportFragmentManager().popBackStack();
        } else {
            getActivity().getSupportFragmentManager().beginTransaction()
                    .replace(R.id.main, KpiRoleSelectorFragment.newInstance())
                    .commit();
        }
    }

    private int dp(int val) {
        return Math.round(val * requireContext().getResources().getDisplayMetrics().density);
    }
}
