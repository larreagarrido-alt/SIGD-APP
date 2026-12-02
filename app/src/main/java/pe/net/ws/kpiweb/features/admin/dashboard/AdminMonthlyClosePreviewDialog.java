package pe.net.ws.kpiweb.features.admin.dashboard;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.network.ApiClient;
import pe.net.ws.kpiweb.core.network.ApiResponse;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.common.SigdAwardFormatter;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Dry-run monthly closing preview & authorized tie-resolution dialog.
 *
 * - Calls GET /ranking/cierres/vista-previa (zero writes, zero notifications).
 * - Displays evaluations status, calculated ranking, period prizes, candidate winners,
 *   blockers, and interactive documented tie resolution controls when ties exceed available slots.
 * - Executes POST /ranking/cierres only after explicit confirmation with all conflicts resolved.
 */
public final class AdminMonthlyClosePreviewDialog {

    private static final class TieResolutionState {
        final int prizeId;
        final int maxSlots;
        final Set<Integer> selectedWorkerIds = new LinkedHashSet<>();
        String justification = "";

        TieResolutionState(int prizeId, int maxSlots) {
            this.prizeId = prizeId;
            this.maxSlots = Math.max(1, maxSlots);
        }

        boolean isComplete() {
            return !selectedWorkerIds.isEmpty()
                    && selectedWorkerIds.size() <= maxSlots
                    && justification.trim().length() >= 10;
        }
    }

    private AdminMonthlyClosePreviewDialog() {}

    public static void show(Activity activity, String periodKey, @Nullable Runnable onClosedSuccess) {
        if (activity == null || activity.isFinishing()) return;
        SessionManager session = new SessionManager(activity);
        if (!session.isLoggedIn()) {
            Toast.makeText(activity, "Sesión requerida para previsualizar el cierre.", Toast.LENGTH_SHORT).show();
            return;
        }
        String cleanPeriod = periodKey == null ? "" : periodKey.trim();
        if (!cleanPeriod.matches("^20\\d{2}-(0[1-9]|1[0-2])$")) {
            Toast.makeText(activity, "Ingresa un período válido en formato YYYY-MM.", Toast.LENGTH_SHORT).show();
            return;
        }

        int bgMain = ContextCompat.getColor(activity, R.color.sigd_award_bg);
        int bgCard = ContextCompat.getColor(activity, R.color.sigd_award_card);
        int bgSurface = ContextCompat.getColor(activity, R.color.sigd_award_surface);
        int borderCol = ContextCompat.getColor(activity, R.color.sigd_award_border);
        int txtPrimary = ContextCompat.getColor(activity, R.color.sigd_award_text_primary);
        int txtSecondary = ContextCompat.getColor(activity, R.color.sigd_award_text_secondary);
        int violet = ContextCompat.getColor(activity, R.color.sigd_award_violet);
        int gold = ContextCompat.getColor(activity, R.color.sigd_award_gold);
        int mint = ContextCompat.getColor(activity, R.color.sigd_award_mint);
        int orange = ContextCompat.getColor(activity, R.color.sigd_award_orange);
        int coral = ContextCompat.getColor(activity, R.color.sigd_award_coral);

        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgMain);
        root.setFitsSystemWindows(true);

        // Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 12));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(activity);
        tvTitle.setText("Vista previa de cierre mensual");
        tvTitle.setTextColor(txtPrimary);
        tvTitle.setTextSize(17.5f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText(SigdAwardFormatter.formatPeriodLabel(cleanPeriod) + " · " + cleanPeriod);
        tvSub.setTextColor(txtSecondary);
        tvSub.setTextSize(12.5f);
        titleCol.addView(tvSub);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnCloseX = new TextView(activity);
        btnCloseX.setText("Cerrar");
        btnCloseX.setTextColor(violet);
        btnCloseX.setTextSize(13f);
        btnCloseX.setTypeface(null, Typeface.BOLD);
        btnCloseX.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));
        btnCloseX.setOnClickListener(v -> dialog.dismiss());
        header.addView(btnCloseX);
        root.addView(header);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 16), dp(activity, 4), dp(activity, 16), dp(activity, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Footer buttons
        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 14));
        footer.setBackgroundColor(bgCard);

        TextView btnCancel = new TextView(activity);
        btnCancel.setText("Cancelar");
        btnCancel.setTextColor(txtPrimary);
        btnCancel.setTextSize(13.5f);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setGravity(Gravity.CENTER);
        btnCancel.setBackground(roundBox(bgSurface, borderCol, dp(activity, 12), dp(activity, 1)));
        btnCancel.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12));
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cancelLp.setMarginEnd(dp(activity, 8));
        footer.addView(btnCancel, cancelLp);

        TextView btnConfirm = new TextView(activity);
        btnConfirm.setText("Confirmar cierre oficial");
        btnConfirm.setTextColor(Color.WHITE);
        btnConfirm.setTextSize(13.5f);
        btnConfirm.setTypeface(null, Typeface.BOLD);
        btnConfirm.setGravity(Gravity.CENTER);
        btnConfirm.setBackground(roundBox(violet, violet, dp(activity, 12), 0));
        btnConfirm.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12));
        btnConfirm.setEnabled(false);
        btnConfirm.setAlpha(0.45f);
        LinearLayout.LayoutParams confirmLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        footer.addView(btnConfirm, confirmLp);
        root.addView(footer);

        // Loading view
        LinearLayout loadingBox = new LinearLayout(activity);
        loadingBox.setOrientation(LinearLayout.VERTICAL);
        loadingBox.setGravity(Gravity.CENTER);
        loadingBox.setPadding(dp(activity, 20), dp(activity, 40), dp(activity, 20), dp(activity, 40));
        ProgressBar pb = new ProgressBar(activity);
        pb.setIndeterminate(true);
        pb.setIndeterminateTintList(ColorStateList.valueOf(violet));
        loadingBox.addView(pb);
        TextView tvLoad = new TextView(activity);
        tvLoad.setText("Calculando vista previa sin modificar datos ni enviar notificaciones…");
        tvLoad.setTextColor(txtSecondary);
        tvLoad.setTextSize(13f);
        tvLoad.setGravity(Gravity.CENTER);
        tvLoad.setPadding(0, dp(activity, 12), 0, 0);
        loadingBox.addView(tvLoad);
        body.addView(loadingBox);

        AdminTypography.apply(activity, root);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setStatusBarColor(bgMain);
            w.setNavigationBarColor(bgCard);
        }

        final Call<ApiResponse<JsonObject>>[] activeCalls = new Call[2];
        dialog.setOnDismissListener(d -> {
            if (activeCalls[0] != null) activeCalls[0].cancel();
            if (activeCalls[1] != null) activeCalls[1].cancel();
        });
        dialog.show();

        final Map<Integer, TieResolutionState> tieStates = new LinkedHashMap<>();
        final boolean[] hardBlockFlag = new boolean[]{true};
        final boolean[] submitting = new boolean[]{false};

        Runnable refreshConfirmState = () -> {
            if (submitting[0]) {
                btnConfirm.setEnabled(false);
                btnConfirm.setAlpha(0.55f);
                return;
            }
            boolean ready = !hardBlockFlag[0];
            if (ready) {
                for (TieResolutionState st : tieStates.values()) {
                    if (!st.isComplete()) {
                        ready = false;
                        break;
                    }
                }
            }
            btnConfirm.setEnabled(ready);
            btnConfirm.setAlpha(ready ? 1f : 0.45f);
        };

        activeCalls[0] = ApiClient.getService().getRankingClosePreview(session.getBearerToken(), cleanPeriod);
        activeCalls[0].enqueue(new Callback<ApiResponse<JsonObject>>() {
            @Override
            public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                if (response.errorBody() != null) response.errorBody().close();
                if (call.isCanceled() || activity.isFinishing() || !dialog.isShowing()) return;
                body.removeAllViews();

                ApiResponse<JsonObject> env = response.body();
                if (!response.isSuccessful() || env == null || !env.isSuccessful() || env.getData() == null) {
                    String errMsg = env != null && env.getMessage() != null && !env.getMessage().isEmpty()
                            ? env.getMessage()
                            : (response.code() == 403
                            ? "No tienes permiso para previsualizar o cerrar el ranking mensual."
                            : "No se pudo consultar la vista previa del cierre mensual (HTTP " + response.code() + ").");
                    body.addView(buildAlertCard(activity, "No disponible", errMsg, coral, bgCard, borderCol, txtPrimary, txtSecondary));
                    AdminTypography.apply(activity, body);
                    return;
                }

                JsonObject data = env.getData();
                JsonObject evals = obj(data, "evaluaciones");
                JsonArray ranking = arr(data, "ranking_calculado");
                JsonArray prizes = arr(data, "premios_configurados");
                JsonArray candidates = arr(data, "posibles_ganadores");
                JsonArray blockers = arr(data, "bloqueos");

                // 1. Notice banner (read-only guarantee)
                body.addView(buildAlertCard(
                        activity,
                        "Simulación previa segura",
                        "Esta vista previa no guarda cambios ni envía notificaciones. El ranking y los premios solo quedarán oficiales al confirmar el cierre.",
                        violet, bgCard, borderCol, txtPrimary, txtSecondary));

                // 2. Evaluations summary card
                LinearLayout evalCard = card(activity, bgCard, borderCol);
                evalCard.addView(sectionHeading(activity, "Resumen de evaluaciones", txtPrimary));
                LinearLayout metricsRow = new LinearLayout(activity);
                metricsRow.setOrientation(LinearLayout.HORIZONTAL);
                metricsRow.setPadding(0, dp(activity, 10), 0, 0);
                metricsRow.addView(miniStat(activity, String.valueOf(num(evals, "trabajadores_evaluados")), "Evaluados", txtPrimary, txtSecondary, bgSurface));
                metricsRow.addView(miniStat(activity, String.valueOf(num(evals, "evaluaciones_aprobadas")), "Aprobadas", mint, txtSecondary, bgSurface));
                metricsRow.addView(miniStat(activity, String.valueOf(num(evals, "evaluaciones_pendientes")), "Pendientes", orange, txtSecondary, bgSurface));
                metricsRow.addView(miniStat(activity, String.valueOf(num(evals, "reportes_sin_revisar")), "Sin revisar", coral, txtSecondary, bgSurface));
                evalCard.addView(metricsRow);
                body.addView(evalCard, cardLp(activity));

                // 3. Separate non-tie blockers from CONFLICTO_EMPATE conflicts
                List<JsonObject> hardBlockers = new ArrayList<>();
                List<JsonObject> tieConflicts = new ArrayList<>();
                for (JsonElement el : blockers) {
                    if (!el.isJsonObject()) continue;
                    JsonObject b = el.getAsJsonObject();
                    if ("CONFLICTO_EMPATE".equalsIgnoreCase(str(b, "tipo"))) {
                        tieConflicts.add(b);
                    } else {
                        hardBlockers.add(b);
                    }
                }
                hardBlockFlag[0] = !hardBlockers.isEmpty();

                if (!hardBlockers.isEmpty()) {
                    LinearLayout blkCard = card(activity, bgCard, coral);
                    blkCard.addView(sectionHeading(activity, "Requisitos pendientes antes de cerrar", coral));
                    for (JsonObject b : hardBlockers) {
                        TextView tv = new TextView(activity);
                        tv.setText("• " + str(b, "mensaje"));
                        tv.setTextColor(txtPrimary);
                        tv.setTextSize(12.5f);
                        tv.setPadding(0, dp(activity, 5), 0, 0);
                        blkCard.addView(tv);
                    }
                    body.addView(blkCard, cardLp(activity));
                }

                // 4. Interactive Tie Conflicts Resolution
                tieStates.clear();
                if (!tieConflicts.isEmpty()) {
                    LinearLayout tieWrap = card(activity, bgCard, orange);
                    tieWrap.addView(sectionHeading(activity, "Empates que requieren resolución autorizada", orange));
                    TextView tieInfo = new TextView(activity);
                    tieInfo.setText("El sistema nunca desempata automáticamente por ID o nombre. Selecciona a los ganadores correspondientes y documenta el motivo (mínimo 10 caracteres).");
                    tieInfo.setTextColor(txtSecondary);
                    tieInfo.setTextSize(12f);
                    tieInfo.setPadding(0, dp(activity, 4), 0, dp(activity, 8));
                    tieWrap.addView(tieInfo);

                    for (JsonObject tc : tieConflicts) {
                        int prizeId = num(tc, "id_premio");
                        int maxSlots = Math.max(1, num(tc, "cupos_restantes"));
                        TieResolutionState state = new TieResolutionState(prizeId, maxSlots);
                        tieStates.put(prizeId, state);

                        LinearLayout box = new LinearLayout(activity);
                        box.setOrientation(LinearLayout.VERTICAL);
                        box.setBackground(roundBox(bgSurface, borderCol, dp(activity, 12), dp(activity, 1)));
                        box.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));

                        TextView tvPrize = new TextView(activity);
                        tvPrize.setText(str(tc, "premio_titulo") + " · " + maxSlots + (maxSlots == 1 ? " cupo disponible" : " cupos disponibles"));
                        tvPrize.setTextColor(txtPrimary);
                        tvPrize.setTextSize(13.5f);
                        tvPrize.setTypeface(null, Typeface.BOLD);
                        box.addView(tvPrize);

                        TextView tvMsg = new TextView(activity);
                        tvMsg.setText(str(tc, "mensaje"));
                        tvMsg.setTextColor(txtSecondary);
                        tvMsg.setTextSize(12f);
                        tvMsg.setPadding(0, dp(activity, 3), 0, dp(activity, 6));
                        box.addView(tvMsg);

                        JsonArray tiedList = arr(tc, "candidatos_empatados");
                        for (JsonElement ce : tiedList) {
                            if (!ce.isJsonObject()) continue;
                            JsonObject cand = ce.getAsJsonObject();
                            int wid = num(cand, "id_trabajador");
                            String wName = str(cand, "nombre_completo");
                            String wCode = str(cand, "codigo_trabajador");
                            String line = wName
                                    + (wCode.isEmpty() ? "" : " (" + wCode + ")")
                                    + " · " + String.format(Locale.US, "%.1f%%", dbl(cand, "porcentaje_cumplimiento"))
                                    + " · " + num(cand, "puntos_kpi_periodo") + " pts";

                            CheckBox cb = new CheckBox(activity);
                            cb.setText(line);
                            cb.setTextColor(txtPrimary);
                            cb.setTextSize(12.5f);
                            cb.setButtonTintList(ColorStateList.valueOf(violet));
                            cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                                if (isChecked) {
                                    if (state.selectedWorkerIds.size() >= state.maxSlots) {
                                        cb.setChecked(false);
                                        Toast.makeText(activity,
                                                "Solo puedes elegir hasta " + state.maxSlots + " ganador(es) para este empate.",
                                                Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    state.selectedWorkerIds.add(wid);
                                } else {
                                    state.selectedWorkerIds.remove(wid);
                                }
                                refreshConfirmState.run();
                            });
                            box.addView(cb);
                        }

                        EditText etJust = new EditText(activity);
                        etJust.setHint("Justificación documentada del desempate (mín. 10 caracteres)");
                        etJust.setTextColor(txtPrimary);
                        etJust.setHintTextColor(txtSecondary);
                        etJust.setTextSize(12.5f);
                        etJust.setMinLines(2);
                        etJust.setGravity(Gravity.TOP | Gravity.START);
                        etJust.setBackground(roundBox(bgCard, borderCol, dp(activity, 10), dp(activity, 1)));
                        etJust.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));
                        etJust.addTextChangedListener(new TextWatcher() {
                            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                                state.justification = s == null ? "" : s.toString();
                                refreshConfirmState.run();
                            }
                            @Override public void afterTextChanged(Editable s) {}
                        });
                        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        etLp.topMargin = dp(activity, 8);
                        box.addView(etJust, etLp);

                        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        boxLp.topMargin = dp(activity, 8);
                        tieWrap.addView(box, boxLp);
                    }
                    body.addView(tieWrap, cardLp(activity));
                }

                // 5. Ranking preview
                LinearLayout rankCard = card(activity, bgCard, borderCol);
                rankCard.addView(sectionHeading(activity, "Ranking calculado (" + ranking.size() + ")", txtPrimary));
                if (ranking.size() == 0) {
                    TextView empty = new TextView(activity);
                    empty.setText("No hay colaboradores elegibles evaluados en este período.");
                    empty.setTextColor(txtSecondary);
                    empty.setTextSize(12.5f);
                    empty.setPadding(0, dp(activity, 6), 0, 0);
                    rankCard.addView(empty);
                } else {
                    int maxPreview = Math.min(10, ranking.size());
                    for (int i = 0; i < maxPreview; i++) {
                        JsonObject r = ranking.get(i).getAsJsonObject();
                        LinearLayout row = new LinearLayout(activity);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(0, dp(activity, 7), 0, dp(activity, 7));

                        TextView pos = new TextView(activity);
                        int p = num(r, "puesto");
                        pos.setText("#" + p);
                        pos.setTextColor(p == 1 ? gold : violet);
                        pos.setTextSize(13f);
                        pos.setTypeface(null, Typeface.BOLD);
                        pos.setMinWidth(dp(activity, 32));
                        row.addView(pos);

                        LinearLayout info = new LinearLayout(activity);
                        info.setOrientation(LinearLayout.VERTICAL);
                        TextView nm = new TextView(activity);
                        nm.setText(str(r, "nombre_completo"));
                        nm.setTextColor(txtPrimary);
                        nm.setTextSize(13f);
                        nm.setTypeface(null, Typeface.BOLD);
                        info.addView(nm);

                        String sub = str(r, "cargo_nombre");
                        String code = str(r, "codigo_trabajador");
                        if (!code.isEmpty()) sub = sub.isEmpty() ? code : sub + " · " + code;
                        if (!sub.isEmpty()) {
                            TextView tvS = new TextView(activity);
                            tvS.setText(sub);
                            tvS.setTextColor(txtSecondary);
                            tvS.setTextSize(11.5f);
                            info.addView(tvS);
                        }
                        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        TextView score = new TextView(activity);
                        score.setText(String.format(Locale.US, "%.1f%% · %d pts",
                                dbl(r, "porcentaje_cumplimiento"), num(r, "puntos_kpi_periodo")));
                        score.setTextColor(mint);
                        score.setTextSize(12f);
                        score.setTypeface(null, Typeface.BOLD);
                        row.addView(score);
                        rankCard.addView(row);
                    }
                    if (ranking.size() > maxPreview) {
                        TextView more = new TextView(activity);
                        more.setText("+ " + (ranking.size() - maxPreview) + " participante(s) adicionales.");
                        more.setTextColor(txtSecondary);
                        more.setTextSize(11.5f);
                        more.setPadding(0, dp(activity, 4), 0, 0);
                        rankCard.addView(more);
                    }
                }
                body.addView(rankCard, cardLp(activity));

                // 6. Configured prizes & candidate winners
                LinearLayout awardsCard = card(activity, bgCard, borderCol);
                awardsCard.addView(sectionHeading(activity, "Premios del período (" + prizes.size() + ") y posibles ganadores (" + candidates.size() + ")", txtPrimary));
                if (candidates.size() == 0) {
                    TextView empty = new TextView(activity);
                    empty.setText(prizes.size() == 0
                            ? "No hay premios configurados automáticamente para este período. El cierre solo oficializará el ranking."
                            : "Aún no hay ganadores listos sin conflicto para los premios de este período.");
                    empty.setTextColor(txtSecondary);
                    empty.setTextSize(12.5f);
                    empty.setPadding(0, dp(activity, 6), 0, 0);
                    awardsCard.addView(empty);
                } else {
                    for (JsonElement ce : candidates) {
                        if (!ce.isJsonObject()) continue;
                        JsonObject c = ce.getAsJsonObject();
                        LinearLayout item = new LinearLayout(activity);
                        item.setOrientation(LinearLayout.VERTICAL);
                        item.setBackground(roundBox(bgSurface, borderCol, dp(activity, 10), dp(activity, 1)));
                        item.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));

                        TextView t1 = new TextView(activity);
                        t1.setText(str(c, "premio_titulo") + " → " + str(c, "nombre_completo"));
                        t1.setTextColor(txtPrimary);
                        t1.setTextSize(13f);
                        t1.setTypeface(null, Typeface.BOLD);
                        item.addView(t1);

                        TextView t2 = new TextView(activity);
                        t2.setText(SigdAwardFormatter.modalityLabel(str(c, "modalidad_obtencion"))
                                + " · " + str(c, "motivo"));
                        t2.setTextColor(txtSecondary);
                        t2.setTextSize(11.5f);
                        t2.setPadding(0, dp(activity, 2), 0, 0);
                        item.addView(t2);

                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lp.topMargin = dp(activity, 7);
                        awardsCard.addView(item, lp);
                    }
                }
                body.addView(awardsCard, cardLp(activity));

                refreshConfirmState.run();
                AdminTypography.apply(activity, body);
            }

            @Override
            public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable t) {
                if (call.isCanceled() || activity.isFinishing() || !dialog.isShowing()) return;
                body.removeAllViews();
                body.addView(buildAlertCard(activity, "Sin conexión",
                        "No se pudo conectar con el servidor para calcular la vista previa.",
                        coral, bgCard, borderCol, txtPrimary, txtSecondary));
                AdminTypography.apply(activity, body);
            }
        });

        btnConfirm.setOnClickListener(v -> {
            if (submitting[0] || !btnConfirm.isEnabled()) return;
            submitting[0] = true;
            btnConfirm.setText("Ejecutando cierre oficial…");
            btnCancel.setEnabled(false);
            refreshConfirmState.run();

            JsonObject payload = new JsonObject();
            payload.addProperty("periodo_clave", cleanPeriod);
            if (!tieStates.isEmpty()) {
                JsonArray resArr = new JsonArray();
                for (TieResolutionState st : tieStates.values()) {
                    JsonObject item = new JsonObject();
                    item.addProperty("id_premio", st.prizeId);
                    item.addProperty("justificacion", st.justification.trim());
                    JsonArray ids = new JsonArray();
                    for (Integer wid : st.selectedWorkerIds) ids.add(wid);
                    item.add("ganadores_elegidos", ids);
                    resArr.add(item);
                }
                payload.add("resoluciones_empate", resArr);
            }

            activeCalls[1] = ApiClient.getService().closeRankingMonth(session.getBearerToken(), payload);
            activeCalls[1].enqueue(new Callback<ApiResponse<JsonObject>>() {
                @Override
                public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                    if (response.errorBody() != null) response.errorBody().close();
                    if (call.isCanceled() || activity.isFinishing() || !dialog.isShowing()) return;
                    submitting[0] = false;
                    ApiResponse<JsonObject> env = response.body();
                    if (response.isSuccessful() && env != null && env.isSuccessful() && env.getData() != null) {
                        JsonObject res = env.getData();
                        body.removeAllViews();
                        footer.removeAllViews();

                        LinearLayout okCard = card(activity, bgCard, mint);
                        ImageView iv = new ImageView(activity);
                        iv.setImageResource(R.drawable.collaborator_ic_trophy);
                        ImageViewCompat.setImageTintList(iv, ColorStateList.valueOf(gold));
                        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 44));
                        ivLp.gravity = Gravity.CENTER_HORIZONTAL;
                        okCard.addView(iv, ivLp);

                        TextView okTitle = new TextView(activity);
                        okTitle.setText("Cierre mensual oficial completado");
                        okTitle.setTextColor(txtPrimary);
                        okTitle.setTextSize(17f);
                        okTitle.setTypeface(null, Typeface.BOLD);
                        okTitle.setGravity(Gravity.CENTER);
                        okTitle.setPadding(0, dp(activity, 10), 0, 0);
                        okCard.addView(okTitle);

                        int participants = num(res, "participantes");
                        int winners = num(res, "ganadores_unicos");
                        int awards = num(res, "reconocimientos_registrados");
                        int pendingDel = num(res, "pendientes_entrega");
                        TextView okDesc = new TextView(activity);
                        okDesc.setText(String.format(Locale.getDefault(),
                                "Período %s cerrado con %d participante(s), %d ganador(es) único(s), %d reconocimiento(s) registrado(s) y %d pendiente(s) de entrega.",
                                SigdAwardFormatter.formatPeriodLabel(cleanPeriod),
                                participants, winners, awards, pendingDel));
                        okDesc.setTextColor(txtSecondary);
                        okDesc.setTextSize(13f);
                        okDesc.setGravity(Gravity.CENTER);
                        okDesc.setPadding(0, dp(activity, 8), 0, dp(activity, 6));
                        okCard.addView(okDesc);
                        body.addView(okCard, cardLp(activity));

                        TextView btnDone = new TextView(activity);
                        btnDone.setText("Listo");
                        btnDone.setTextColor(txtPrimary);
                        btnDone.setTextSize(13.5f);
                        btnDone.setTypeface(null, Typeface.BOLD);
                        btnDone.setGravity(Gravity.CENTER);
                        btnDone.setBackground(roundBox(bgSurface, borderCol, dp(activity, 12), dp(activity, 1)));
                        btnDone.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));
                        btnDone.setOnClickListener(v2 -> {
                            dialog.dismiss();
                            if (onClosedSuccess != null) onClosedSuccess.run();
                        });
                        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                        dLp.setMarginEnd(dp(activity, 8));
                        footer.addView(btnDone, dLp);

                        TextView btnViewWinners = new TextView(activity);
                        btnViewWinners.setText("Ver ganadores");
                        btnViewWinners.setTextColor(Color.WHITE);
                        btnViewWinners.setTextSize(13.5f);
                        btnViewWinners.setTypeface(null, Typeface.BOLD);
                        btnViewWinners.setGravity(Gravity.CENTER);
                        btnViewWinners.setBackground(roundBox(violet, violet, dp(activity, 12), 0));
                        btnViewWinners.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));
                        btnViewWinners.setOnClickListener(v2 -> {
                            dialog.dismiss();
                            if (onClosedSuccess != null) onClosedSuccess.run();
                            Intent i = new Intent(activity, AdminRewardsActivity.class);
                            i.putExtra(AdminRewardsActivity.EXTRA_INITIAL_TAB, AdminRewardsActivity.TAB_WINNERS);
                            i.putExtra(AdminRewardsActivity.EXTRA_PERIOD_KEY, cleanPeriod);
                            activity.startActivity(i);
                        });
                        footer.addView(btnViewWinners, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));

                        AdminTypography.apply(activity, root);
                    } else {
                        btnCancel.setEnabled(true);
                        btnConfirm.setText("Confirmar cierre oficial");
                        refreshConfirmState.run();
                        String msg = env != null && env.getMessage() != null && !env.getMessage().isEmpty()
                                ? env.getMessage()
                                : "No se completó el cierre mensual (HTTP " + response.code() + ").";
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                    }
                }

                @Override
                public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable t) {
                    if (call.isCanceled() || activity.isFinishing() || !dialog.isShowing()) return;
                    submitting[0] = false;
                    btnCancel.setEnabled(true);
                    btnConfirm.setText("Confirmar cierre oficial");
                    refreshConfirmState.run();
                    Toast.makeText(activity, "Sin conexión. Verifica el estado antes de reintentar.", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private static LinearLayout card(Activity a, int bg, int stroke) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(roundBox(bg, stroke, dp(a, 16), dp(a, 1)));
        l.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        return l;
    }

    private static LinearLayout.LayoutParams cardLp(Activity a) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(a, 12);
        return lp;
    }

    private static LinearLayout buildAlertCard(Activity a, String title, String msg, int accent,
                                               int bgCard, int borderCol, int txtPrimary, int txtSecondary) {
        LinearLayout l = card(a, bgCard, accent);
        TextView t1 = new TextView(a);
        t1.setText(title);
        t1.setTextColor(accent);
        t1.setTextSize(13.5f);
        t1.setTypeface(null, Typeface.BOLD);
        l.addView(t1);
        TextView t2 = new TextView(a);
        t2.setText(msg);
        t2.setTextColor(txtSecondary);
        t2.setTextSize(12.5f);
        t2.setPadding(0, dp(a, 4), 0, 0);
        l.addView(t2);
        return l;
    }

    private static TextView sectionHeading(Activity a, String text, int color) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(14f);
        t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private static LinearLayout miniStat(Activity a, String val, String label, int valColor, int lblColor, int bg) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(roundBox(bg, Color.TRANSPARENT, dp(a, 10), 0));
        box.setPadding(dp(a, 6), dp(a, 8), dp(a, 6), dp(a, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginEnd(dp(a, 5));
        box.setLayoutParams(lp);

        TextView v = new TextView(a);
        v.setText(val);
        v.setTextColor(valColor);
        v.setTextSize(16f);
        v.setTypeface(null, Typeface.BOLD);
        box.addView(v);

        TextView l = new TextView(a);
        l.setText(label);
        l.setTextColor(lblColor);
        l.setTextSize(10.5f);
        l.setSingleLine(true);
        box.addView(l);
        return box;
    }

    private static GradientDrawable roundBox(int fill, int stroke, int radius, int strokeW) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radius);
        d.setColor(fill);
        if (strokeW > 0) d.setStroke(strokeW, stroke);
        return d;
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private static String str(JsonObject o, String k) {
        return SigdAwardFormatter.str(o, k);
    }

    private static int num(JsonObject o, String k) {
        return SigdAwardFormatter.num(o, k);
    }

    private static double dbl(JsonObject o, String k) {
        Double v = SigdAwardFormatter.dbl(o, k);
        return v == null ? 0.0 : v;
    }

    private static JsonObject obj(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : new JsonObject();
    }

    private static JsonArray arr(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
    }
}
