package pe.net.ws.kpiweb.features.admin.dashboard;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorProfilePhotoLoader;
import pe.net.ws.kpiweb.features.common.SigdAwardFormatter;

/** Adapter for Admin Winners & History recognition cards. */
final class AdminWinnerAdapter extends RecyclerView.Adapter<AdminWinnerAdapter.Holder> {

    interface Listener {
        void onDetail(JsonObject recognition);
        void onRegisterDelivery(JsonObject recognition);
    }

    private final Activity activity;
    private final Listener listener;
    private final List<JsonObject> items = new ArrayList<>();
    private boolean historyMode = false;

    AdminWinnerAdapter(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
    }

    void submit(List<JsonObject> rows, boolean isHistory) {
        items.clear();
        if (rows != null) items.addAll(rows);
        this.historyMode = isHistory;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.admin_item_winner_card, parent, false);
        AdminTypography.apply(parent.getContext(), view);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Context ctx = h.itemView.getContext();
        JsonObject row = items.get(position);

        String name = SigdAwardFormatter.str(row, "nombre_completo");
        String cargo = SigdAwardFormatter.str(row, "cargo_nombre");
        String agency = SigdAwardFormatter.str(row, "agencia_nombre");
        String realCode = SigdAwardFormatter.str(row, "codigo_trabajador");
        int workerId = SigdAwardFormatter.num(row, "id_trabajador");
        String photo = SigdAwardFormatter.str(row, "foto_perfil");
        String modality = SigdAwardFormatter.str(row, "modalidad_obtencion");
        String periodLabel = SigdAwardFormatter.str(row, "periodo_etiqueta");
        if (periodLabel.isEmpty()) {
            periodLabel = SigdAwardFormatter.formatPeriodLabel(SigdAwardFormatter.str(row, "periodo_clave"));
        }
        String prizeTitle = SigdAwardFormatter.str(row, "premio_titulo");
        String status = SigdAwardFormatter.str(row, "estado_entrega");
        Integer rankPos = SigdAwardFormatter.nullableInt(row, "puesto_definitivo");
        Double score = SigdAwardFormatter.nullableDouble(row, "puntaje_definitivo");
        Integer pts = SigdAwardFormatter.nullableInt(row, "puntos_periodo");

        h.name.setText(name.isEmpty() ? "Colaborador" : name);
        String meta = cargo.isEmpty() ? agency : (agency.isEmpty() ? cargo : cargo + " · " + agency);
        h.meta.setText(meta);
        h.meta.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);

        // Real worker code ONLY when available; NEVER internal IDs!
        if (!realCode.isEmpty()) {
            h.code.setText("Código: " + realCode);
            h.code.setVisibility(View.VISIBLE);
        } else {
            h.code.setVisibility(View.GONE);
        }

        h.initials.setText(SigdAwardFormatter.initials(name));
        CollaboratorProfilePhotoLoader.load(activity, h.photo, h.initials, photo, workerId);

        // Badge styling: gold/silver/bronze ONLY for ranking awards; violet/teal for others
        boolean isRankingAward = "RANKING_POSICION".equalsIgnoreCase(modality) && rankPos != null && rankPos > 0;
        int accentColor;
        int badgeBgColor;
        if (isRankingAward && rankPos == 1) {
            accentColor = ContextCompat.getColor(ctx, R.color.sigd_award_gold);
            badgeBgColor = ContextCompat.getColor(ctx, R.color.sigd_award_gold_bg);
            h.badgeIcon.setImageResource(R.drawable.sigd_ic_crown);
            h.badgeText.setText("#1");
        } else if (isRankingAward && rankPos == 2) {
            accentColor = ContextCompat.getColor(ctx, R.color.sigd_award_silver);
            badgeBgColor = ContextCompat.getColor(ctx, R.color.sigd_award_silver_bg);
            h.badgeIcon.setImageResource(R.drawable.admin_ic_medal);
            h.badgeText.setText("#2");
        } else if (isRankingAward && rankPos == 3) {
            accentColor = ContextCompat.getColor(ctx, R.color.sigd_award_bronze);
            badgeBgColor = ContextCompat.getColor(ctx, R.color.sigd_award_bronze_bg);
            h.badgeIcon.setImageResource(R.drawable.admin_ic_medal);
            h.badgeText.setText("#3");
        } else if (isRankingAward) {
            accentColor = ContextCompat.getColor(ctx, R.color.sigd_award_lavender);
            badgeBgColor = ContextCompat.getColor(ctx, R.color.sigd_award_lavender_bg);
            h.badgeIcon.setImageResource(R.drawable.admin_ic_medal);
            h.badgeText.setText("#" + rankPos);
        } else if ("CUMPLIMIENTO_METAS".equalsIgnoreCase(modality)) {
            accentColor = ContextCompat.getColor(ctx, R.color.sigd_award_teal);
            badgeBgColor = ContextCompat.getColor(ctx, R.color.sigd_award_teal_bg);
            h.badgeIcon.setImageResource(R.drawable.collaborator_ic_star);
            h.badgeText.setText("Meta");
        } else {
            accentColor = ContextCompat.getColor(ctx, R.color.sigd_award_lavender);
            badgeBgColor = ContextCompat.getColor(ctx, R.color.sigd_award_lavender_bg);
            h.badgeIcon.setImageResource(R.drawable.collab_ic_notif_award);
            h.badgeText.setText("CANJE_PUNTOS".equalsIgnoreCase(modality) ? "Canje" : "Directo");
        }
        h.badgeIcon.setColorFilter(accentColor);
        h.badgeText.setTextColor(accentColor);
        h.badgeBox.setBackground(pillDrawable(ctx, badgeBgColor, accentColor, 12f));

        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(Math.max(2, Math.round(1.5f * ctx.getResources().getDisplayMetrics().density)), accentColor);
        h.avatarRing.setBackground(ring);

        h.prizeTitle.setText(prizeTitle.isEmpty() ? "Reconocimiento" : prizeTitle);

        if (score != null) {
            String scoreTxt = String.format(Locale.US, "Resultado definitivo: %.1f%%", score);
            if (pts != null && pts > 0) scoreTxt += " · " + pts + " pts";
            h.scoreLine.setText(scoreTxt);
            h.scoreLine.setVisibility(View.VISIBLE);
        } else {
            h.scoreLine.setVisibility(View.GONE);
        }

        h.modalityPeriod.setText(SigdAwardFormatter.modalityShortLabel(modality)
                + (periodLabel.isEmpty() ? "" : " · " + periodLabel));

        if (historyMode) {
            String assignedAt = SigdAwardFormatter.str(row, "asignado_en");
            String deliveredAt = SigdAwardFormatter.str(row, "entregado_en");
            String resp = SigdAwardFormatter.str(row, "entregado_por_nombre");
            StringBuilder dm = new StringBuilder();
            if (!assignedAt.isEmpty()) dm.append("Asignado: ").append(assignedAt.substring(0, Math.min(10, assignedAt.length())));
            if (!deliveredAt.isEmpty()) {
                if (dm.length() > 0) dm.append(" · ");
                dm.append("Entregado: ").append(deliveredAt.substring(0, Math.min(10, deliveredAt.length())));
            }
            if (!resp.isEmpty()) {
                if (dm.length() > 0) dm.append(" · ");
                dm.append("Por: ").append(resp);
            }
            h.deliveryMeta.setText(dm.toString());
            h.deliveryMeta.setVisibility(dm.length() > 0 ? View.VISIBLE : View.GONE);
        } else {
            h.deliveryMeta.setVisibility(View.GONE);
        }

        boolean delivered = "ENTREGADO".equalsIgnoreCase(status);
        boolean pending = "PENDIENTE_ENTREGA".equalsIgnoreCase(status);
        int statusColor = delivered
                ? ContextCompat.getColor(ctx, R.color.sigd_award_mint)
                : (pending ? ContextCompat.getColor(ctx, R.color.sigd_award_orange)
                : ContextCompat.getColor(ctx, R.color.sigd_award_coral));
        int statusBg = delivered
                ? ContextCompat.getColor(ctx, R.color.sigd_award_mint_bg)
                : (pending ? ContextCompat.getColor(ctx, R.color.sigd_award_orange_bg)
                : ContextCompat.getColor(ctx, R.color.sigd_award_coral_bg));
        h.statusPill.setText(SigdAwardFormatter.deliveryStatusLabel(status));
        h.statusPill.setTextColor(statusColor);
        h.statusPill.setBackground(pillDrawable(ctx, statusBg, statusColor, 99f));

        h.btnDetail.setOnClickListener(v -> listener.onDetail(row));
        if (pending) {
            h.btnDeliver.setVisibility(View.VISIBLE);
            h.btnDeliver.setOnClickListener(v -> listener.onRegisterDelivery(row));
        } else {
            h.btnDeliver.setVisibility(View.GONE);
            h.btnDeliver.setOnClickListener(null);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static GradientDrawable pillDrawable(Context ctx, int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        float density = ctx.getResources().getDisplayMetrics().density;
        d.setCornerRadius(radiusDp * density);
        d.setColor(fill);
        d.setStroke(Math.max(1, Math.round(density)), Color.argb(95, Color.red(stroke), Color.green(stroke), Color.blue(stroke)));
        return d;
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final View avatarRing;
        final ImageView photo;
        final TextView initials;
        final TextView name;
        final TextView meta;
        final TextView code;
        final View badgeBox;
        final ImageView badgeIcon;
        final TextView badgeText;
        final TextView prizeTitle;
        final TextView scoreLine;
        final TextView modalityPeriod;
        final TextView deliveryMeta;
        final TextView statusPill;
        final TextView btnDetail;
        final TextView btnDeliver;

        Holder(@NonNull View v) {
            super(v);
            avatarRing = v.findViewById(R.id.winner_avatar_ring);
            photo = v.findViewById(R.id.winner_photo);
            initials = v.findViewById(R.id.winner_initials);
            name = v.findViewById(R.id.winner_name);
            meta = v.findViewById(R.id.winner_meta);
            code = v.findViewById(R.id.winner_code);
            badgeBox = v.findViewById(R.id.winner_badge_box);
            badgeIcon = v.findViewById(R.id.winner_badge_icon);
            badgeText = v.findViewById(R.id.winner_badge_text);
            prizeTitle = v.findViewById(R.id.winner_prize_title);
            scoreLine = v.findViewById(R.id.winner_score_line);
            modalityPeriod = v.findViewById(R.id.winner_modality_period);
            deliveryMeta = v.findViewById(R.id.winner_delivery_meta);
            statusPill = v.findViewById(R.id.winner_status_pill);
            btnDetail = v.findViewById(R.id.winner_btn_detail);
            btnDeliver = v.findViewById(R.id.winner_btn_deliver);
        }
    }
}
