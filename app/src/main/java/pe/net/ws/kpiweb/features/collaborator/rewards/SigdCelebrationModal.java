package pe.net.ws.kpiweb.features.collaborator.rewards;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.network.ApiClient;
import pe.net.ws.kpiweb.core.network.ApiResponse;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorProfilePhotoLoader;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper;
import pe.net.ws.kpiweb.features.common.SigdAwardDetailDialog;
import pe.net.ws.kpiweb.features.common.SigdAwardFormatter;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Automatic one-time celebration modal shown to a collaborator upon receiving one or more
 * newly confirmed awards (felicitacion_vista_en IS NULL).
 *
 * - Compacts multiple awards into a single clean celebration (never stacks popups).
 * - Marks displayed awards as seen on server via POST /premios/mis-premios/{id}/felicitacion-vista.
 * - Theme-adaptive for Light & Dark modes, vector icons only (no emojis), respects ANIMATOR_DURATION_SCALE.
 */
public final class SigdCelebrationModal {

    private static final Set<Integer> ACKNOWLEDGED_SESSION_IDS = Collections.synchronizedSet(new HashSet<>());
    private static boolean showingNow = false;

    private SigdCelebrationModal() {}

    /**
     * Convenience entrypoint for Dashboard/Home: queries GET /premios/mis-premios and triggers
     * the celebration modal automatically if unviewed awards exist.
     */
    public static void checkAndShow(Activity activity, @Nullable Runnable onAwardsLoadedOrNull) {
        if (activity == null || activity.isFinishing() || showingNow) return;
        SessionManager session = new SessionManager(activity);
        if (!session.isLoggedIn() || session.getWorkerId() <= 0) return;
        final String token = session.getAccessToken();
        final int workerId = session.getWorkerId();
        ApiClient.getService().getOwnAwards(session.getBearerToken()).enqueue(new Callback<ApiResponse<JsonObject>>() {
            @Override
            public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                if (response.errorBody() != null) response.errorBody().close();
                SessionManager cur = new SessionManager(activity);
                if (activity.isFinishing() || activity.isDestroyed()
                        || cur.getWorkerId() != workerId || !token.equals(cur.getAccessToken())) {
                    return;
                }
                ApiResponse<JsonObject> env = response.body();
                if (!response.isSuccessful() || env == null || !env.isSuccessful() || env.getData() == null) {
                    return;
                }
                JsonObject data = env.getData();
                JsonArray pending = data.has("pendientes_felicitacion") && data.get("pendientes_felicitacion").isJsonArray()
                        ? data.getAsJsonArray("pendientes_felicitacion") : new JsonArray();
                if (pending.size() > 0) {
                    showIfNeeded(
                            activity,
                            pending,
                            cur.getFullName(),
                            cur.getWorkerPhoto(),
                            cur.getBearerToken(),
                            null);
                }
                if (onAwardsLoadedOrNull != null) {
                    onAwardsLoadedOrNull.run();
                }
            }

            @Override
            public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable t) {
                // Silent best-effort check; never interrupts normal dashboard flow.
            }
        });
    }

    public static void showIfNeeded(
            Activity activity,
            @Nullable JsonArray pendingCelebrations,
            String workerFullName,
            String workerPhotoUrl,
            String bearerToken,
            @Nullable Runnable onViewAwards
    ) {
        if (activity == null || activity.isFinishing() || showingNow || pendingCelebrations == null) return;

        List<JsonObject> unseen = new ArrayList<>();
        for (JsonElement el : pendingCelebrations) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            int id = SigdAwardFormatter.num(obj, "id_reconocimiento");
            if (id > 0 && !ACKNOWLEDGED_SESSION_IDS.contains(id)) {
                unseen.add(obj);
            }
        }
        if (unseen.isEmpty()) return;

        showingNow = true;
        for (JsonObject obj : unseen) {
            ACKNOWLEDGED_SESSION_IDS.add(SigdAwardFormatter.num(obj, "id_reconocimiento"));
        }

        int txtPrimary = ContextCompat.getColor(activity, R.color.sigd_award_text_primary);
        int txtSecondary = ContextCompat.getColor(activity, R.color.sigd_award_text_secondary);
        int bgSurface = ContextCompat.getColor(activity, R.color.sigd_award_surface);
        int borderCol = ContextCompat.getColor(activity, R.color.sigd_award_border);
        int violet = ContextCompat.getColor(activity, R.color.sigd_award_violet);
        int gold = ContextCompat.getColor(activity, R.color.sigd_award_gold);
        int goldBright = ContextCompat.getColor(activity, R.color.sigd_award_gold_bright);
        int mint = ContextCompat.getColor(activity, R.color.sigd_award_mint);

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        ScrollView scroll = new ScrollView(activity);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackgroundResource(R.drawable.sigd_bg_celebration_card);
        card.setPadding(dp(activity, 22), dp(activity, 24), dp(activity, 22), dp(activity, 20));
        scroll.addView(card);

        // Sparkle + Trophy header
        LinearLayout topBadgeRow = new LinearLayout(activity);
        topBadgeRow.setOrientation(LinearLayout.HORIZONTAL);
        topBadgeRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView sparkLeft = new ImageView(activity);
        sparkLeft.setImageResource(R.drawable.collab_ic_rec_sparkles);
        ImageViewCompat.setImageTintList(sparkLeft, ColorStateList.valueOf(goldBright));
        topBadgeRow.addView(sparkLeft, new LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20)));

        ImageView trophy = new ImageView(activity);
        trophy.setImageResource(R.drawable.admin_ill_rewards_hero_trophy);
        trophy.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams trophyLp = new LinearLayout.LayoutParams(dp(activity, 76), dp(activity, 76));
        trophyLp.setMarginStart(dp(activity, 12));
        trophyLp.setMarginEnd(dp(activity, 12));
        topBadgeRow.addView(trophy, trophyLp);

        ImageView sparkRight = new ImageView(activity);
        sparkRight.setImageResource(R.drawable.collab_ic_rec_sparkles);
        ImageViewCompat.setImageTintList(sparkRight, ColorStateList.valueOf(violet));
        topBadgeRow.addView(sparkRight, new LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20)));
        card.addView(topBadgeRow);

        // Collaborator real photo / initials badge
        FrameLayout avatarBox = new FrameLayout(activity);
        GradientDrawable avBg = new GradientDrawable();
        avBg.setShape(GradientDrawable.OVAL);
        avBg.setColor(violet);
        avBg.setStroke(dp(activity, 2), goldBright);
        avatarBox.setBackground(avBg);
        avatarBox.setClipToOutline(true);

        ImageView ivPhoto = new ImageView(activity);
        ivPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivPhoto.setVisibility(View.GONE);
        avatarBox.addView(ivPhoto, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView tvInitials = new TextView(activity);
        tvInitials.setText(SigdAwardFormatter.initials(workerFullName));
        tvInitials.setTextColor(Color.WHITE);
        tvInitials.setTextSize(17f);
        tvInitials.setTypeface(null, Typeface.BOLD);
        tvInitials.setGravity(Gravity.CENTER);
        avatarBox.addView(tvInitials, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(activity, 54), dp(activity, 54));
        avLp.topMargin = dp(activity, 10);
        card.addView(avatarBox, avLp);
        if (workerPhotoUrl != null && !workerPhotoUrl.trim().isEmpty()) {
            CollaboratorProfilePhotoLoader.load(activity, ivPhoto, tvInitials, workerPhotoUrl);
        }

        // Personalized headline
        String firstName = extractFirstName(workerFullName);
        TextView tvCongrats = new TextView(activity);
        tvCongrats.setText(firstName.isEmpty() ? "¡Felicitaciones!" : "¡Felicitaciones, " + firstName + "!");
        tvCongrats.setTextColor(txtPrimary);
        tvCongrats.setTextSize(21f);
        tvCongrats.setTypeface(null, Typeface.BOLD);
        tvCongrats.setGravity(Gravity.CENTER);
        tvCongrats.setPadding(0, dp(activity, 12), 0, 0);
        card.addView(tvCongrats);

        TextView tvLead = new TextView(activity);
        tvLead.setText("Tu esfuerzo y dedicación han sido reconocidos. Has obtenido un nuevo premio por tu desempeño");
        tvLead.setTextColor(txtSecondary);
        tvLead.setTextSize(13f);
        tvLead.setGravity(Gravity.CENTER);
        tvLead.setLineSpacing(dp(activity, 2), 1f);
        tvLead.setPadding(0, dp(activity, 6), 0, 0);
        card.addView(tvLead);

        // Award details card (single or compact multi-summary)
        LinearLayout infoBox = new LinearLayout(activity);
        infoBox.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable infoBg = new GradientDrawable();
        infoBg.setShape(GradientDrawable.RECTANGLE);
        infoBg.setCornerRadius(dp(activity, 14));
        infoBg.setColor(bgSurface);
        infoBg.setStroke(dp(activity, 1), borderCol);
        infoBox.setBackground(infoBg);
        infoBox.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoLp.topMargin = dp(activity, 14);

        if (unseen.size() == 1) {
            JsonObject award = unseen.get(0);
            TextView tvPrizeName = new TextView(activity);
            tvPrizeName.setText(SigdAwardFormatter.str(award, "premio_titulo"));
            tvPrizeName.setTextColor(txtPrimary);
            tvPrizeName.setTextSize(15.5f);
            tvPrizeName.setTypeface(null, Typeface.BOLD);
            tvPrizeName.setGravity(Gravity.CENTER);
            infoBox.addView(tvPrizeName);

            String period = SigdAwardFormatter.str(award, "periodo_etiqueta");
            if (period.isEmpty()) period = SigdAwardFormatter.formatPeriodLabel(SigdAwardFormatter.str(award, "periodo_clave"));
            String modality = SigdAwardFormatter.modalityLabel(SigdAwardFormatter.str(award, "modalidad_obtencion"));
            TextView tvMeta = new TextView(activity);
            tvMeta.setText(period.isEmpty() ? modality : modality + " · " + period);
            tvMeta.setTextColor(violet);
            tvMeta.setTextSize(12f);
            tvMeta.setTypeface(null, Typeface.BOLD);
            tvMeta.setGravity(Gravity.CENTER);
            tvMeta.setPadding(0, dp(activity, 4), 0, 0);
            infoBox.addView(tvMeta);

            String reason = SigdAwardFormatter.str(award, "motivo");
            if (!reason.isEmpty()) {
                TextView tvReason = new TextView(activity);
                tvReason.setText(reason);
                tvReason.setTextColor(txtSecondary);
                tvReason.setTextSize(12.5f);
                tvReason.setGravity(Gravity.CENTER);
                tvReason.setPadding(0, dp(activity, 6), 0, 0);
                infoBox.addView(tvReason);
            }

            Integer rank = SigdAwardFormatter.nullableInt(award, "puesto_definitivo");
            Double score = SigdAwardFormatter.dbl(award, "puntaje_definitivo");
            Integer pts = SigdAwardFormatter.nullableInt(award, "puntos_periodo");
            if (rank != null && rank > 0) {
                StringBuilder stats = new StringBuilder("Puesto definitivo #" + rank);
                if (score != null) stats.append(String.format(Locale.US, " · %.1f%%", score));
                if (pts != null && pts > 0) stats.append(" · ").append(pts).append(" pts");
                TextView tvRank = new TextView(activity);
                tvRank.setText(stats.toString());
                tvRank.setTextColor(gold);
                tvRank.setTextSize(12f);
                tvRank.setTypeface(null, Typeface.BOLD);
                tvRank.setGravity(Gravity.CENTER);
                tvRank.setPadding(0, dp(activity, 6), 0, 0);
                infoBox.addView(tvRank);
            } else if (score != null) {
                TextView tvScore = new TextView(activity);
                tvScore.setText(String.format(Locale.US, "Cumplimiento confirmado: %.1f%%", score));
                tvScore.setTextColor(mint);
                tvScore.setTextSize(12f);
                tvScore.setTypeface(null, Typeface.BOLD);
                tvScore.setGravity(Gravity.CENTER);
                tvScore.setPadding(0, dp(activity, 6), 0, 0);
                infoBox.addView(tvScore);
            }
        } else {
            TextView tvMultiHead = new TextView(activity);
            tvMultiHead.setText("Has obtenido " + unseen.size() + " nuevos reconocimientos");
            tvMultiHead.setTextColor(gold);
            tvMultiHead.setTextSize(14f);
            tvMultiHead.setTypeface(null, Typeface.BOLD);
            tvMultiHead.setGravity(Gravity.CENTER);
            infoBox.addView(tvMultiHead);

            int showMax = Math.min(3, unseen.size());
            for (int i = 0; i < showMax; i++) {
                JsonObject a = unseen.get(i);
                String p = SigdAwardFormatter.str(a, "periodo_etiqueta");
                if (p.isEmpty()) p = SigdAwardFormatter.formatPeriodLabel(SigdAwardFormatter.str(a, "periodo_clave"));
                TextView line = new TextView(activity);
                line.setText("• " + SigdAwardFormatter.str(a, "premio_titulo") + (p.isEmpty() ? "" : " (" + p + ")"));
                line.setTextColor(txtPrimary);
                line.setTextSize(12.5f);
                line.setPadding(0, dp(activity, 5), 0, 0);
                infoBox.addView(line);
            }
            if (unseen.size() > showMax) {
                TextView more = new TextView(activity);
                more.setText("+ " + (unseen.size() - showMax) + " reconocimiento(s) más en Mis premios");
                more.setTextColor(txtSecondary);
                more.setTextSize(11.5f);
                more.setPadding(0, dp(activity, 4), 0, 0);
                infoBox.addView(more);
            }
        }
        card.addView(infoBox, infoLp);

        Runnable markAllViewed = () -> markSeenOnServer(bearerToken, unseen);

        // Primary CTA: Ver mi reconocimiento
        TextView btnPrimary = new TextView(activity);
        btnPrimary.setText("Ver mi reconocimiento");
        btnPrimary.setTextColor(Color.WHITE);
        btnPrimary.setTextSize(14f);
        btnPrimary.setTypeface(null, Typeface.BOLD);
        btnPrimary.setGravity(Gravity.CENTER);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setShape(GradientDrawable.RECTANGLE);
        btnBg.setCornerRadius(dp(activity, 13));
        btnBg.setColor(violet);
        btnPrimary.setBackground(btnBg);
        btnPrimary.setPadding(dp(activity, 18), dp(activity, 13), dp(activity, 18), dp(activity, 13));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = dp(activity, 18);
        btnPrimary.setOnClickListener(v -> {
            markAllViewed.run();
            dialog.dismiss();
            if (onViewAwards != null) {
                onViewAwards.run();
            } else if (unseen.size() == 1) {
                SigdAwardDetailDialog.show(activity, unseen.get(0), bearerToken, false, null);
            } else {
                Intent i = new Intent(activity, CollaboratorRewardsActivity.class);
                i.putExtra(CollaboratorRewardsActivity.EXTRA_INITIAL_TAB, CollaboratorRewardsActivity.TAB_MIS_PREMIOS);
                activity.startActivity(i);
            }
        });
        card.addView(btnPrimary, pLp);

        // Discreet close button
        TextView btnClose = new TextView(activity);
        btnClose.setText("Cerrar");
        btnClose.setTextColor(txtSecondary);
        btnClose.setTextSize(13f);
        btnClose.setTypeface(null, Typeface.BOLD);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(dp(activity, 16), dp(activity, 11), dp(activity, 16), dp(activity, 6));
        btnClose.setOnClickListener(v -> {
            markAllViewed.run();
            dialog.dismiss();
        });
        card.addView(btnClose);

        CollaboratorThemeHelper.applyReadableTypeface(card);
        dialog.setContentView(scroll);
        dialog.setOnDismissListener(d -> {
            showingNow = false;
            markAllViewed.run();
        });

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int maxWidth = Math.min(
                    Math.round(activity.getResources().getDisplayMetrics().widthPixels * 0.92f),
                    dp(activity, 420));
            w.setLayout(maxWidth, WindowManager.LayoutParams.WRAP_CONTENT);
        }

        if (animationsEnabled(activity)) {
            card.setAlpha(0f);
            card.setScaleX(0.92f);
            card.setScaleY(0.92f);
            dialog.show();
            card.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        } else {
            dialog.show();
        }
    }

    private static void markSeenOnServer(String bearerToken, List<JsonObject> awards) {
        if (bearerToken == null || bearerToken.trim().isEmpty()) return;
        for (JsonObject award : awards) {
            int id = SigdAwardFormatter.num(award, "id_reconocimiento");
            if (id <= 0) continue;
            ApiClient.getService().markAwardCelebrationViewed(bearerToken, (long) id, new JsonObject())
                    .enqueue(new Callback<ApiResponse<JsonObject>>() {
                        @Override public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                            if (response.errorBody() != null) response.errorBody().close();
                        }
                        @Override public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable t) {}
                    });
        }
    }

    private static String extractFirstName(String fullName) {
        if (fullName == null) return "";
        String trimmed = fullName.trim();
        if (trimmed.isEmpty()) return "";
        int sp = trimmed.indexOf(' ');
        return sp > 0 ? trimmed.substring(0, sp) : trimmed;
    }

    private static boolean animationsEnabled(Activity a) {
        try {
            return Settings.Global.getFloat(a.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }
}
