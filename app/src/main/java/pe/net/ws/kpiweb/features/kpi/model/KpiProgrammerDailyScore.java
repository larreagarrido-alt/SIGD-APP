package pe.net.ws.kpiweb.features.kpi.model;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Preview of the official daily numeric goal for delivered programming tasks. */
public final class KpiProgrammerDailyScore {
    private static final String[] TYPES = {"Desarrollo", "Corrección", "Mejora",
            "Maquetación", "Integración / API", "Mantenimiento Web"};

    private KpiProgrammerDailyScore() { }

    public static String requiredType(int dayIndex) {
        return dayIndex >= 0 && dayIndex < TYPES.length ? TYPES[dayIndex] : "Desarrollo";
    }

    public static Result calculate(int dayIndex, int goal, List<KpiActivityItem> activities) {
        if (dayIndex < 0 || dayIndex >= TYPES.length || goal <= 0)
            return new Result("", 0, 0, 0);
        int matching = 0, other = 0;
        if (activities != null) for (KpiActivityItem item : activities) {
            if (item == null || !item.isEntregado()) continue;
            if (isProductionType(item.getTipo())) matching++;
            else other++;
        }
        return new Result("actividades del día", goal, matching, other);
    }

    private static boolean isProductionType(String type) {
        String value = normalize(type);
        for (String allowed : TYPES) if (value.equals(normalize(allowed))) return true;
        return value.startsWith("maquetaci") || value.startsWith("integraci")
                || value.startsWith("api /") || value.startsWith("mantenim");
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value == null ? "" : value.trim().toLowerCase(Locale.ROOT),
                Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    public static final class Result {
        public final String requiredType;
        public final int goal;
        public final int matching;
        public final int other;

        Result(String requiredType, int goal, int matching, int other) {
            this.requiredType = requiredType;
            this.goal = goal;
            this.matching = matching;
            this.other = other;
        }

        public int percent() {
            return goal <= 0 ? 0 : Math.min(100,
                    (int) Math.round(matching * 100.0 / goal));
        }
    }
}
