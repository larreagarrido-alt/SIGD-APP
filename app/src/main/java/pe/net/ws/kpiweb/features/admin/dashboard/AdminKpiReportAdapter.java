package pe.net.ws.kpiweb.features.admin.dashboard;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.app.Activity;
import android.widget.TextView;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorProfilePhotoLoader;

/** Optimized adapter for displaying KPI reports received for administrative review. */
final class AdminKpiReportAdapter extends RecyclerView.Adapter<AdminKpiReportAdapter.Holder> {
    interface OnReportClickListener {
        void onReportClick(int reportId);
    }

    private final List<JsonObject> items = new ArrayList<>();
    private final OnReportClickListener listener;

    AdminKpiReportAdapter(OnReportClickListener listener) {
        this.listener = listener;
    }

    void submitList(List<JsonObject> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.admin_item_kpi_report, parent, false);
        AdminTypography.apply(parent.getContext(), view);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        JsonObject item = items.get(position);
        int reportId = AdminKpiOfficialFormatter.safeInt(item, "id_detalle");
        int workerId = AdminKpiOfficialFormatter.safeInt(item, "id_trabajador");
        int evals = AdminKpiOfficialFormatter.safeInt(item, "evaluaciones_vinculadas");
        String area = AdminKpiOfficialFormatter.formatFormType(
                AdminKpiOfficialFormatter.safeString(item, "tipo_formulario"));
        String worker = AdminKpiOfficialFormatter.formatWorkerLabel(
                AdminKpiOfficialFormatter.safeString(item, "nombre_completo"), workerId);
        String cargo = AdminKpiOfficialFormatter.safeString(item, "cargo_nombre");
        String workerCode = AdminKpiOfficialFormatter.safeString(item, "codigo_trabajador");
        String date = AdminKpiOfficialFormatter.safeString(item, "fecha_reporte");
        String shift = AdminKpiOfficialFormatter.safeString(item, "turno_reporte");
        String state = AdminKpiOfficialFormatter.safeString(item, "estado_evaluacion");
        String statusKind = AdminKpiOfficialFormatter.reportStatus(item);
        String approvedPercent = AdminKpiOfficialFormatter.safeString(item, "porcentaje_cumplimiento");
        String estimatedPercent = AdminKpiOfficialFormatter.safeString(item, "porcentaje_estimado");
        String evalText = "APPROVED".equals(statusKind) ? "Aprobado"
                : "OBSERVED".equals(statusKind) ? "Revisar observación"
                : evals == 0 ? "Por revisar" : "Por decidir";

        holder.title.setText(worker);
        holder.subtitle.setText(cargo.isEmpty() ? "Cargo no disponible" : cargo);
        holder.code.setText(workerCode);
        holder.code.setVisibility(workerCode.isEmpty() ? View.GONE : View.VISIBLE);
        holder.initials.setText(initials(worker));
        if (holder.itemView.getContext() instanceof Activity) {
            CollaboratorProfilePhotoLoader.load((Activity) holder.itemView.getContext(),
                    holder.photo, holder.initials,
                    AdminKpiOfficialFormatter.safeString(item, "foto_perfil"), workerId);
        }
        String shortShift = shift.toLowerCase(java.util.Locale.ROOT).contains("tarde") ? " · Tarde"
                : shift.toLowerCase(java.util.Locale.ROOT).contains("mañana")
                || shift.toLowerCase(java.util.Locale.ROOT).contains("manana") ? " · Mañana" : "";
        holder.meta.setText(area + " · Ficha #" + reportId
                + (date.isEmpty() ? "" : " · " + AdminKpiOfficialFormatter.displayDate(date))
                + shortShift);
        holder.evals.setText(evalText);
        boolean approved = "APPROVED".equals(statusKind);
        boolean observed = "OBSERVED".equals(statusKind);
        holder.evals.setBackgroundResource(approved
                ? R.drawable.admin_bg_kpi_badge_approved
                : observed ? R.drawable.admin_bg_kpi_badge_pending
                : evals > 0 ? R.drawable.admin_bg_ranking_mini_chip
                : R.drawable.admin_bg_kpi_eval_pill_neutral);
        holder.evals.setTextColor(holder.itemView.getContext().getColor(approved
                ? R.color.admin_status_delivered
                : observed ? R.color.admin_status_pending
                : evals > 0 ? R.color.admin_purple_accent : R.color.admin_text_secondary));
        holder.evals.setCompoundDrawablesWithIntrinsicBounds(approved
                ? R.drawable.admin_ic_check : R.drawable.admin_ic_info_circle, 0, 0, 0);
        holder.evals.setCompoundDrawablePadding(4);
        android.graphics.drawable.Drawable statusIcon = holder.evals.getCompoundDrawables()[0];
        if (statusIcon != null) statusIcon.setTint(holder.evals.getCurrentTextColor());
        if (!approvedPercent.isEmpty() && approved) {
            holder.score.setText("Resultado confirmado: " + approvedPercent + " % · "
                    + AdminKpiOfficialFormatter.safeString(item, "puntos_otorgados") + " puntos");
        } else if (!estimatedPercent.isEmpty()) {
            String explanation="";
            if (item.has("detalle_calculo") && item.get("detalle_calculo").isJsonObject()) {
                JsonObject detail=item.getAsJsonObject("detalle_calculo");
                explanation=" · " + AdminKpiOfficialFormatter.safeString(detail,"entregadas_tipo")
                        + " de " + AdminKpiOfficialFormatter.safeString(detail,"meta_tareas")
                        + " tareas válidas del día";
            }
            holder.score.setText("Cálculo preliminar: " + estimatedPercent + " %" + explanation
                    + ". Requiere validación del administrador.");
        } else {
            holder.score.setText("Abre la ficha para calcular su meta oficial y revisar la evidencia.");
        }
        holder.actionLabel.setText(approved ? "Ver ficha aprobada"
                : observed ? "Ver ficha y observación" : "Revisar ficha y decidir");

        boolean hasAction = listener != null && reportId > 0;
        holder.actionRow.setVisibility(hasAction ? View.VISIBLE : View.GONE);
        holder.itemView.setClickable(hasAction);
        holder.itemView.setFocusable(hasAction);
        holder.itemView.setContentDescription(
                worker + (workerCode.isEmpty() ? "" : ", " + workerCode) + ", " + area
                        + ", ficha número " + reportId + ", " + evalText
                        + (hasAction ? ". Abrir ficha" : ""));
        holder.itemView.setOnClickListener(hasAction ? v -> listener.onReportClick(reportId) : null);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static String initials(String name) {
        String[] parts=name.trim().split("\\s+");
        if (parts.length==0 || parts[0].isEmpty()) return "?";
        return parts[0].substring(0,1).toUpperCase(java.util.Locale.ROOT)
                + (parts.length>1 ? parts[parts.length-1].substring(0,1).toUpperCase(java.util.Locale.ROOT) : "");
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView subtitle;
        final TextView evals;
        final TextView initials;
        final TextView meta;
        final TextView score;
        final TextView code;
        final TextView actionLabel;
        final ImageView photo;
        final View actionRow;

        Holder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.kpi_report_title);
            subtitle = itemView.findViewById(R.id.kpi_report_subtitle);
            evals = itemView.findViewById(R.id.kpi_report_evals);
            initials = itemView.findViewById(R.id.kpi_report_initials);
            photo = itemView.findViewById(R.id.kpi_report_photo);
            meta = itemView.findViewById(R.id.kpi_report_meta);
            score = itemView.findViewById(R.id.kpi_report_score);
            code = itemView.findViewById(R.id.kpi_report_code);
            actionLabel = itemView.findViewById(R.id.kpi_report_action_label);
            actionRow = itemView.findViewById(R.id.kpi_report_action_row);
        }
    }
}
