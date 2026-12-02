package pe.net.ws.kpiweb.features.common;

import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure formatting and state-resolution helpers shared by Admin & Collaborator awarding UI.
 * All methods are deterministic and unit-testable without Android dependencies.
 */
public final class SigdAwardFormatter {
    public static final String EMPTY_COLLAB_MY_AWARDS_TITLE = "Tus próximos reconocimientos comienzan aquí";
    public static final String EMPTY_COLLAB_MY_AWARDS_SUBTITLE = "Los premios que obtengas aparecerán en esta sección";

    private static final String[] MONTHS_ES = {
            "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
            "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
    };

    public static final class EmptyStateCopy {
        public final String title;
        public final String subtitle;
        public final boolean showResetAction;

        public EmptyStateCopy(String title, String subtitle, boolean showResetAction) {
            this.title = title;
            this.subtitle = subtitle;
            this.showResetAction = showResetAction;
        }
    }

    private SigdAwardFormatter() {}

    public static String modalityLabel(@Nullable String code) {
        if (code == null) return "Por canje de puntos";
        switch (code.trim().toUpperCase(Locale.ROOT)) {
            case "RANKING_POSICION": return "Por posición en el ranking";
            case "CUMPLIMIENTO_METAS": return "Por cumplimiento de metas";
            case "RECONOCIMIENTO_DIRECTO": return "Reconocimiento directo";
            case "CANJE_PUNTOS":
            default: return "Por canje de puntos";
        }
    }

    public static String modalityShortLabel(@Nullable String code) {
        if (code == null) return "Canje de puntos";
        switch (code.trim().toUpperCase(Locale.ROOT)) {
            case "RANKING_POSICION": return "Ranking mensual";
            case "CUMPLIMIENTO_METAS": return "Metas KPI";
            case "RECONOCIMIENTO_DIRECTO": return "Reconocimiento directo";
            case "CANJE_PUNTOS":
            default: return "Canje de puntos";
        }
    }

    public static String deliveryStatusLabel(@Nullable String status) {
        if (status == null) return "Pendiente de entrega";
        switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "ENTREGADO": return "Entregado";
            case "ANULADO": return "Anulado";
            case "PENDIENTE_ENTREGA":
            default: return "Pendiente de entrega";
        }
    }

    public static String formatPeriodLabel(@Nullable String periodKey) {
        if (periodKey == null) return "";
        String clean = periodKey.trim();
        if (!clean.matches("\\d{4}-(0[1-9]|1[0-2])")) return clean;
        int month = Integer.parseInt(clean.substring(5, 7));
        return MONTHS_ES[month - 1] + " " + clean.substring(0, 4);
    }

    public static String formatPositionOrdinal(int pos) {
        if (pos == 1) return "1.° puesto";
        if (pos == 2) return "2.° puesto";
        if (pos == 3) return "3.° puesto";
        return pos > 0 ? "Puesto #" + pos : "";
    }

    public static String formatRankingRuleSummary(@Nullable JsonObject rule, @Nullable String periodKey) {
        List<Integer> positions = parsePositions(rule);
        String posLabel;
        if (positions.size() == 1) {
            posLabel = formatPositionOrdinal(positions.get(0));
        } else if (positions.size() == 3 && positions.get(0) == 1 && positions.get(1) == 2 && positions.get(2) == 3) {
            posLabel = "Tres primeros puestos";
        } else if (!positions.isEmpty()) {
            StringBuilder sb = new StringBuilder("Puestos ");
            for (int i = 0; i < positions.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append("#").append(positions.get(i));
            }
            posLabel = sb.toString();
        } else {
            posLabel = "Por posición en ranking";
        }
        String scope = str(rule, "alcance_ranking");
        String scopeLabel = "GRUPO".equalsIgnoreCase(scope) ? " · Ranking del grupo" : " · Ranking general";
        String periodLabel = periodKey != null && !periodKey.trim().isEmpty()
                ? " · " + formatPeriodLabel(periodKey) : "";
        return posLabel + scopeLabel + periodLabel;
    }

    public static String formatGoalsRuleSummary(@Nullable JsonObject rule, @Nullable String periodKey) {
        List<String> parts = new ArrayList<>();
        if (rule != null) {
            if (rule.has("min_porcentaje") && !rule.get("min_porcentaje").isJsonNull()) {
                double pct = rule.get("min_porcentaje").getAsDouble();
                parts.add(String.format(Locale.US, "≥ %.0f%% cumplimiento", pct));
            }
            if (rule.has("min_kpis_aprobados") && !rule.get("min_kpis_aprobados").isJsonNull()) {
                int kpis = rule.get("min_kpis_aprobados").getAsInt();
                parts.add("≥ " + kpis + (kpis == 1 ? " meta aprobada" : " metas aprobadas"));
            }
            if (rule.has("min_puntos_periodo") && !rule.get("min_puntos_periodo").isJsonNull()) {
                int pts = rule.get("min_puntos_periodo").getAsInt();
                parts.add("≥ " + pts + " pts");
            }
        }
        String joined = parts.isEmpty() ? "Cumplimiento de metas KPI" : joinWithDot(parts);
        if (periodKey != null && !periodKey.trim().isEmpty()) {
            return joined + " · " + formatPeriodLabel(periodKey);
        }
        return joined;
    }

    public static String formatPrizeConditionSummary(@Nullable JsonObject prize) {
        if (prize == null) return "";
        String modality = str(prize, "modalidad_obtencion");
        if (modality.isEmpty()) modality = "CANJE_PUNTOS";
        String periodKey = str(prize, "periodo_clave");
        JsonObject rule = extractRuleObject(prize);
        switch (modality.toUpperCase(Locale.ROOT)) {
            case "RANKING_POSICION":
                return formatRankingRuleSummary(rule, periodKey);
            case "CUMPLIMIENTO_METAS":
                return formatGoalsRuleSummary(rule, periodKey);
            case "RECONOCIMIENTO_DIRECTO":
                return "Asignación directa por Administración";
            case "CANJE_PUNTOS":
            default:
                int pts = integer(prize, "puntos_requeridos");
                if (pts > 0) {
                    return "Canje por " + NumberFormat.getIntegerInstance(Locale.US).format(pts) + " pts";
                }
                return "Catálogo de beneficios";
        }
    }

    public static String formatRecipientSummary(@Nullable String destType) {
        if (destType == null) return "General · todo el equipo";
        switch (destType.trim().toUpperCase(Locale.ROOT)) {
            case "CARGOS": return "Por área";
            case "AGENCIAS": return "Por agencia";
            case "PERSONAS": return "Personalizado";
            case "GENERAL":
            default: return "General";
        }
    }

    /**
     * Resolves the exact required empty states from specification Section 26.
     */
    public static EmptyStateCopy resolveAdminWinnersEmptyState(
            boolean periodClosed,
            int configuredPrizesForPeriod,
            boolean hasActiveFilters,
            boolean filteringPendingOnly,
            @Nullable String searchQuery
    ) {
        boolean hasSearch = searchQuery != null && !searchQuery.trim().isEmpty();
        if (filteringPendingOnly && !hasSearch) {
            return new EmptyStateCopy(
                    "Todas las entregas están al día",
                    "No hay premios pendientes de entregar con los criterios seleccionados.",
                    hasActiveFilters
            );
        }
        if (hasActiveFilters || hasSearch) {
            return new EmptyStateCopy(
                    "Sin ganadores para estos filtros",
                    "No encontramos reconocimientos que coincidan con los criterios seleccionados.",
                    true
            );
        }
        if (!periodClosed) {
            return new EmptyStateCopy(
                    "El período aún no ha finalizado",
                    "Los ganadores se determinarán cuando se complete el cierre oficial",
                    false
            );
        }
        if (configuredPrizesForPeriod <= 0) {
            return new EmptyStateCopy(
                    "No hay premios asociados a este período",
                    "Configura premios por ranking o metas para este mes o registra un reconocimiento directo.",
                    false
            );
        }
        return new EmptyStateCopy(
                "No se registraron ganadores en este período",
                "Ningún colaborador cumplió las condiciones configuradas o no hay evaluaciones aprobadas.",
                false
        );
    }

    public static List<Integer> parsePositions(@Nullable JsonObject rule) {
        List<Integer> out = new ArrayList<>();
        if (rule == null || !rule.has("posiciones") || !rule.get("posiciones").isJsonArray()) return out;
        JsonArray arr = rule.getAsJsonArray("posiciones");
        for (JsonElement el : arr) {
            try {
                int p = el.getAsInt();
                if (p > 0 && !out.contains(p)) out.add(p);
            } catch (RuntimeException ignored) {}
        }
        java.util.Collections.sort(out);
        return out;
    }

    public static JsonObject extractRuleObject(@Nullable JsonObject prize) {
        if (prize == null) return new JsonObject();
        if (prize.has("regla_premiacion") && prize.get("regla_premiacion").isJsonObject()) {
            return prize.getAsJsonObject("regla_premiacion");
        }
        if (prize.has("regla_premiacion_json") && !prize.get("regla_premiacion_json").isJsonNull()) {
            try {
                JsonElement parsed = JsonParser.parseString(prize.get("regla_premiacion_json").getAsString());
                if (parsed.isJsonObject()) return parsed.getAsJsonObject();
            } catch (RuntimeException ignored) {}
        }
        return new JsonObject();
    }

    public static String initials(@Nullable String fullName) {
        if (fullName == null || fullName.trim().isEmpty()) return "?";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length >= 2) {
            return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase(Locale.ROOT);
        }
        return parts[0].substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private static String joinWithDot(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    public static String str(@Nullable JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return "";
        try {
            return obj.get(key).getAsString().trim();
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    public static int integer(@Nullable JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return 0;
        try {
            return obj.get(key).getAsInt();
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    public static int num(@Nullable JsonObject obj, String key) {
        return integer(obj, key);
    }

    @Nullable
    public static Integer nullableInt(@Nullable JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return null;
        try {
            return obj.get(key).getAsInt();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Nullable
    public static Double nullableDouble(@Nullable JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return null;
        try {
            return obj.get(key).getAsDouble();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Nullable
    public static Double dbl(@Nullable JsonObject obj, String key) {
        return nullableDouble(obj, key);
    }

    public static String formatDate(@Nullable String raw) {
        if (raw == null) return "";
        String clean = raw.trim();
        if (clean.length() >= 10 && clean.substring(0, 10).matches("\\d{4}-\\d{2}-\\d{2}")) {
            String y = clean.substring(0, 4);
            int m = Integer.parseInt(clean.substring(5, 7));
            String d = clean.substring(8, 10);
            if (m >= 1 && m <= 12) {
                String shortMonth = MONTHS_ES[m - 1].substring(0, 3).toLowerCase(Locale.ROOT);
                return d + " " + shortMonth + " " + y;
            }
            return d + "/" + clean.substring(5, 7) + "/" + y;
        }
        return clean;
    }
}
