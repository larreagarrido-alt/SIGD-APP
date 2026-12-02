package pe.net.ws.kpiweb.features.common;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;

import java.util.Locale;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper;
import pe.net.ws.kpiweb.features.collaborator.rewards.RewardImageLoader;
import pe.net.ws.kpiweb.features.collaborator.rewards.RewardImageViewer;

/**
 * Full, theme-adaptive recognition detail modal shared by Collaborator ("Mis premios" / Ranking)
 * and Administrator ("Ganadores" / "Historial").
 *
 * - Keeps prize photos uncropped with full-screen pinch-to-zoom via RewardImageViewer.
 * - Collaborator view is strictly read-only (never alters status).
 * - Never fabricates delivery instructions, locations, or ranking positions for non-ranking awards.
 */
public final class SigdAwardDetailDialog {

    public interface AdminActions {
        void onRegisterDelivery(JsonObject recognition);
    }

    private SigdAwardDetailDialog() {}

    public static void show(
            Activity activity,
            JsonObject award,
            String bearerToken,
            boolean adminMode,
            @Nullable AdminActions adminActions
    ) {
        if (activity == null || activity.isFinishing() || award == null) return;

        int bgMain = ContextCompat.getColor(activity, R.color.sigd_award_bg);
        int bgCard = ContextCompat.getColor(activity, R.color.sigd_award_card);
        int bgSurface = ContextCompat.getColor(activity, R.color.sigd_award_surface);
        int borderCol = ContextCompat.getColor(activity, R.color.sigd_award_border);
        int txtPrimary = ContextCompat.getColor(activity, R.color.sigd_award_text_primary);
        int txtSecondary = ContextCompat.getColor(activity, R.color.sigd_award_text_secondary);
        int violet = ContextCompat.getColor(activity, R.color.sigd_award_violet);
        int lavender = ContextCompat.getColor(activity, R.color.sigd_award_lavender);
        int gold = ContextCompat.getColor(activity, R.color.sigd_award_gold);
        int orange = ContextCompat.getColor(activity, R.color.sigd_award_orange);
        int mint = ContextCompat.getColor(activity, R.color.sigd_award_mint);

        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgMain);
        root.setFitsSystemWindows(true);

        // Header bar
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 12));

        LinearLayout titleStack = new LinearLayout(activity);
        titleStack.setOrientation(LinearLayout.VERTICAL);
        TextView tvHead = new TextView(activity);
        tvHead.setText("Detalle del reconocimiento");
        tvHead.setTextColor(txtPrimary);
        tvHead.setTextSize(18f);
        tvHead.setTypeface(null, Typeface.BOLD);
        titleStack.addView(tvHead);

        String periodLabel = SigdAwardFormatter.str(award, "periodo_etiqueta");
        if (periodLabel.isEmpty()) {
            periodLabel = SigdAwardFormatter.formatPeriodLabel(SigdAwardFormatter.str(award, "periodo_clave"));
        }
        TextView tvSub = new TextView(activity);
        tvSub.setText(periodLabel.isEmpty() ? "Reconocimiento oficial SIGD" : "Período · " + periodLabel);
        tvSub.setTextColor(txtSecondary);
        tvSub.setTextSize(12f);
        titleStack.addView(tvSub);
        header.addView(titleStack, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout closeBtn = new FrameLayout(activity);
        closeBtn.setBackgroundResource(R.drawable.collab_bg_circle_button);
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeBtn.setContentDescription("Cerrar detalle");
        ImageView closeIc = new ImageView(activity);
        closeIc.setImageResource(R.drawable.admin_ic_close);
        closeIc.setColorFilter(txtPrimary);
        FrameLayout.LayoutParams closeIcLp = new FrameLayout.LayoutParams(dp(activity, 16), dp(activity, 16), Gravity.CENTER);
        closeBtn.addView(closeIc, closeIcLp);
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        header.addView(closeBtn, new LinearLayout.LayoutParams(dp(activity, 38), dp(activity, 38)));
        root.addView(header);

        View divider = new View(activity);
        divider.setBackgroundColor(borderCol);
        root.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 1)));

        // Scrollable content
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 1. Uncropped Prize Photo with Pinch-to-Zoom tap
        String imageUrl = SigdAwardFormatter.str(award, "premio_imagen_url");
        if (!imageUrl.isEmpty()) {
            FrameLayout imgCard = new FrameLayout(activity);
            imgCard.setBackground(roundedRect(bgSurface, borderCol, dp(activity, 18), dp(activity, 1)));
            imgCard.setClipToOutline(true);
            imgCard.setPadding(dp(activity, 8), dp(activity, 8), dp(activity, 8), dp(activity, 8));

            ImageView ivPhoto = new ImageView(activity);
            ivPhoto.setAdjustViewBounds(true);
            ivPhoto.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ivPhoto.setMaxHeight(dp(activity, 260));
            ivPhoto.setContentDescription("Fotografía completa del premio. Toca para ampliar con zoom");
            RewardImageLoader.load(activity, ivPhoto, null, imageUrl, bearerToken, 1600);
            imgCard.addView(ivPhoto, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView zoomHint = new TextView(activity);
            zoomHint.setText("Tocar para ampliar");
            zoomHint.setTextColor(Color.WHITE);
            zoomHint.setTextSize(10.5f);
            zoomHint.setTypeface(null, Typeface.BOLD);
            zoomHint.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));
            zoomHint.setBackground(roundedRect(0xBB1C0F2E, 0, dp(activity, 99), 0));
            FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
            hintLp.setMargins(dp(activity, 10), dp(activity, 10), dp(activity, 10), dp(activity, 10));
            imgCard.addView(zoomHint, hintLp);

            imgCard.setClickable(true);
            imgCard.setFocusable(true);
            imgCard.setOnClickListener(v -> RewardImageViewer.show(activity, imageUrl, bearerToken, ivPhoto.getDrawable()));
            LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            imgLp.bottomMargin = dp(activity, 14);
            body.addView(imgCard, imgLp);
        }

        // 2. Main Prize Title + Status + Modality Card
        LinearLayout mainCard = cardBox(activity, bgCard, borderCol);
        String prizeTitle = SigdAwardFormatter.str(award, "premio_titulo");
        String status = SigdAwardFormatter.str(award, "estado_entrega");
        boolean delivered = "ENTREGADO".equalsIgnoreCase(status);
        String modality = SigdAwardFormatter.str(award, "modalidad_obtencion");

        LinearLayout pillsRow = new LinearLayout(activity);
        pillsRow.setOrientation(LinearLayout.HORIZONTAL);
        pillsRow.setGravity(Gravity.CENTER_VERTICAL);
        pillsRow.addView(makePill(activity, SigdAwardFormatter.deliveryStatusLabel(status),
                delivered ? mint : orange, delivered ? ContextCompat.getColor(activity, R.color.sigd_award_mint_bg)
                        : ContextCompat.getColor(activity, R.color.sigd_award_orange_bg)));
        View sp = new View(activity);
        pillsRow.addView(sp, new LinearLayout.LayoutParams(dp(activity, 8), 1));
        pillsRow.addView(makePill(activity, SigdAwardFormatter.modalityShortLabel(modality),
                lavender, ContextCompat.getColor(activity, R.color.sigd_award_lavender_bg)));
        mainCard.addView(pillsRow);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(prizeTitle.isEmpty() ? "Reconocimiento SIGD" : prizeTitle);
        tvTitle.setTextColor(txtPrimary);
        tvTitle.setTextSize(19f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = dp(activity, 10);
        mainCard.addView(tvTitle, tLp);

        String desc = SigdAwardFormatter.str(award, "premio_descripcion");
        if (!desc.isEmpty()) {
            TextView tvDesc = new TextView(activity);
            tvDesc.setText(desc);
            tvDesc.setTextColor(txtSecondary);
            tvDesc.setTextSize(13.5f);
            tvDesc.setLineSpacing(dp(activity, 2), 1f);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.topMargin = dp(activity, 6);
            mainCard.addView(tvDesc, dLp);
        }
        body.addView(mainCard);

        // 3. Official Recognition Metadata Card
        LinearLayout infoCard = cardBox(activity, bgCard, borderCol);
        addSectionTitle(activity, infoCard, "Información del reconocimiento", txtPrimary);

        String workerName = SigdAwardFormatter.str(award, "nombre_completo");
        if (!workerName.isEmpty()) {
            String realCode = SigdAwardFormatter.str(award, "codigo_trabajador");
            String who = realCode.isEmpty() ? workerName : workerName + " · " + realCode;
            addInfoRow(activity, infoCard, "Ganador", who, txtPrimary, txtSecondary);
        }
        String cargo = SigdAwardFormatter.str(award, "cargo_nombre");
        String agency = SigdAwardFormatter.str(award, "agencia_nombre");
        if (!cargo.isEmpty() || !agency.isEmpty()) {
            String org = cargo.isEmpty() ? agency : (agency.isEmpty() ? cargo : cargo + " · " + agency);
            addInfoRow(activity, infoCard, "Área / Agencia", org, txtPrimary, txtSecondary);
        }
        String reason = SigdAwardFormatter.str(award, "motivo");
        if (!reason.isEmpty()) {
            addInfoRow(activity, infoCard, "Motivo", reason, txtPrimary, txtSecondary);
        }
        addInfoRow(activity, infoCard, "Modalidad", SigdAwardFormatter.modalityLabel(modality), txtPrimary, txtSecondary);
        if (!periodLabel.isEmpty()) {
            addInfoRow(activity, infoCard, "Período", periodLabel, txtPrimary, txtSecondary);
        }
        Integer pos = SigdAwardFormatter.nullableInt(award, "puesto_definitivo");
        if (pos != null && pos > 0 && "RANKING_POSICION".equalsIgnoreCase(modality)) {
            addInfoRow(activity, infoCard, "Posición definitiva", SigdAwardFormatter.formatPositionOrdinal(pos), gold, txtSecondary);
        }
        Double score = SigdAwardFormatter.nullableDouble(award, "puntaje_definitivo");
        Integer pts = SigdAwardFormatter.nullableInt(award, "puntos_periodo");
        if (score != null) {
            String scoreTxt = String.format(Locale.US, "%.1f%% cumplimiento", score);
            if (pts != null && pts > 0) scoreTxt += " · " + pts + " pts";
            addInfoRow(activity, infoCard, "Puntuación definitiva", scoreTxt, mint, txtSecondary);
        }
        String assignedAt = SigdAwardFormatter.str(award, "asignado_en");
        if (!assignedAt.isEmpty()) {
            addInfoRow(activity, infoCard, "Fecha de asignación", assignedAt, txtPrimary, txtSecondary);
        }
        if (adminMode) {
            String assignedBy = SigdAwardFormatter.str(award, "asignado_por_nombre");
            if (!assignedBy.isEmpty()) {
                addInfoRow(activity, infoCard, "Autorizado por", assignedBy, txtPrimary, txtSecondary);
            }
        }
        String notes = SigdAwardFormatter.str(award, "observaciones");
        if (!notes.isEmpty()) {
            addInfoRow(activity, infoCard, "Observaciones", notes, txtPrimary, txtSecondary);
        }
        body.addView(infoCard);

        // 4. Delivery Status & Instructions Card (NEVER fabricates instructions!)
        LinearLayout deliveryCard = cardBox(activity, bgCard, borderCol);
        addSectionTitle(activity, deliveryCard, "Estado de entrega", txtPrimary);
        addInfoRow(activity, deliveryCard, "Estado actual", SigdAwardFormatter.deliveryStatusLabel(status),
                delivered ? mint : orange, txtSecondary);

        String deliveredAt = SigdAwardFormatter.str(award, "entregado_en");
        if (!deliveredAt.isEmpty()) {
            addInfoRow(activity, deliveryCard, "Fecha de entrega", deliveredAt, txtPrimary, txtSecondary);
        }
        if (adminMode) {
            String deliveredBy = SigdAwardFormatter.str(award, "entregado_por_nombre");
            if (!deliveredBy.isEmpty()) {
                addInfoRow(activity, deliveryCard, "Responsable de entrega", deliveredBy, txtPrimary, txtSecondary);
            }
        }
        String deliveryNotes = SigdAwardFormatter.str(award, "observaciones_entrega");
        if (!deliveryNotes.isEmpty()) {
            addInfoRow(activity, deliveryCard, "Notas de entrega", deliveryNotes, txtPrimary, txtSecondary);
        }
        String instructions = SigdAwardFormatter.str(award, "indicaciones_entrega");
        if (!instructions.isEmpty()) {
            addInfoRow(activity, deliveryCard, "Indicaciones para recibir el premio", instructions, txtPrimary, txtSecondary);
        }

        // Optional delivery evidence photo (with zoom)
        String evidenceUrl = SigdAwardFormatter.str(award, "evidencia_url");
        if (!evidenceUrl.isEmpty()) {
            TextView evLbl = new TextView(activity);
            evLbl.setText("Evidencia fotográfica de entrega");
            evLbl.setTextColor(txtSecondary);
            evLbl.setTextSize(12f);
            evLbl.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eLp.topMargin = dp(activity, 12);
            deliveryCard.addView(evLbl, eLp);

            ImageView evIv = new ImageView(activity);
            evIv.setAdjustViewBounds(true);
            evIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            evIv.setMaxHeight(dp(activity, 200));
            evIv.setBackground(roundedRect(bgSurface, borderCol, dp(activity, 12), dp(activity, 1)));
            evIv.setPadding(dp(activity, 6), dp(activity, 6), dp(activity, 6), dp(activity, 6));
            RewardImageLoader.load(activity, evIv, null, evidenceUrl, bearerToken, 1200);
            evIv.setClickable(true);
            evIv.setOnClickListener(v -> RewardImageViewer.show(activity, evidenceUrl, bearerToken, evIv.getDrawable()));
            LinearLayout.LayoutParams evImgLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            evImgLp.topMargin = dp(activity, 6);
            deliveryCard.addView(evIv, evImgLp);
        }
        body.addView(deliveryCard);

        // Footer actions (Admin only can register delivery when pending)
        if (adminMode && !delivered && !"ANULADO".equalsIgnoreCase(status) && adminActions != null) {
            LinearLayout footer = new LinearLayout(activity);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 14));
            footer.setBackgroundColor(bgCard);

            TextView btnDeliver = new TextView(activity);
            btnDeliver.setText("Registrar entrega");
            btnDeliver.setTextColor(Color.WHITE);
            btnDeliver.setTextSize(14f);
            btnDeliver.setTypeface(null, Typeface.BOLD);
            btnDeliver.setGravity(Gravity.CENTER);
            btnDeliver.setBackground(roundedRect(violet, 0, dp(activity, 14), 0));
            btnDeliver.setClickable(true);
            btnDeliver.setFocusable(true);
            btnDeliver.setOnClickListener(v -> {
                dialog.dismiss();
                adminActions.onRegisterDelivery(award);
            });
            footer.addView(btnDeliver, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 48)));
            root.addView(footer);
        }

        CollaboratorThemeHelper.applyReadableTypeface(root);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(bgMain);
            w.setNavigationBarColor(bgCard);
        }
        dialog.show();
    }

    private static LinearLayout cardBox(Activity act, int bg, int border) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(roundedRect(bg, border, dp(act, 16), dp(act, 1)));
        box.setPadding(dp(act, 15), dp(act, 14), dp(act, 15), dp(act, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(act, 12);
        box.setLayoutParams(lp);
        return box;
    }

    private static void addSectionTitle(Activity act, LinearLayout parent, String title, int color) {
        TextView tv = new TextView(act);
        tv.setText(title);
        tv.setTextColor(color);
        tv.setTextSize(14.5f);
        tv.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(act, 6);
        parent.addView(tv, lp);
    }

    private static void addInfoRow(Activity act, LinearLayout parent, String label, String value, int valueColor, int labelColor) {
        TextView lbl = new TextView(act);
        lbl.setText(label);
        lbl.setTextColor(labelColor);
        lbl.setTextSize(11.5f);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.topMargin = dp(act, 8);
        parent.addView(lbl, lp1);

        TextView val = new TextView(act);
        val.setText(value);
        val.setTextColor(valueColor);
        val.setTextSize(13.5f);
        val.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = dp(act, 2);
        parent.addView(val, lp2);
    }

    private static TextView makePill(Activity act, String label, int textColor, int bgColor) {
        TextView tv = new TextView(act);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTextSize(11f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(act, 10), dp(act, 4), dp(act, 10), dp(act, 4));
        tv.setBackground(roundedRect(bgColor, (textColor & 0x00FFFFFF) | 0x55000000, dp(act, 99), dp(act, 1)));
        return tv;
    }

    private static GradientDrawable roundedRect(int fill, int stroke, int radius, int strokeW) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radius);
        d.setColor(fill);
        if (strokeW > 0 && stroke != 0) d.setStroke(strokeW, stroke);
        return d;
    }

    private static int dp(Activity act, int v) {
        return Math.round(v * act.getResources().getDisplayMetrics().density);
    }
}
