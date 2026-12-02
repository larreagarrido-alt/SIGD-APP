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

    public static Result calculate(int dayIndex, int[] goals, List<KpiActivityItem> activities) {
        int goal = goals != null && dayIndex >= 0 && dayIndex < goals.length ? goals[dayIndex] : 0;
        if (dayIndex < 0 || dayIndex >= TYPES.length || goal <= 0)
            return new Result("", 0, 0, 0, 0, 0);
        int matching = 0, other = 0, undocumented = 0;
        int[] counts = new int[TYPES.length];
        if (activities != null) for (KpiActivityItem item : activities) {
            if (item == null || !item.isEntregado()) continue;
            int category = categoryIndex(item.getTipo());
            if (category < 0) other++;
            else if (!isDocumented(item)) undocumented++;
            else { matching++; counts[category]++; }
        }
        double categorySum = 0;
        int activeCategories = 0, cappedUnits = 0;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] == 0) continue;
            int categoryGoal = goals != null && i < goals.length ? goals[i] : 0;
            if (categoryGoal <= 0) continue;
            categorySum += Math.min(100.0, counts[i] * 100.0 / categoryGoal);
            cappedUnits += Math.min(counts[i], categoryGoal);
            activeCategories++;
        }
        int percent = activeCategories == 0 ? 0 : (int) Math.round(Math.min(100.0,
                Math.min(categorySum / activeCategories,
                        Math.min(matching, cappedUnits) * 100.0 / goal)));
        return new Result("actividades del día", goal, matching, other, undocumented, percent);
    }

    private static boolean isDocumented(KpiActivityItem item) {
        if (item.getProyecto() == null || item.getProyecto().trim().length() < 3
                || item.getDescripcion() == null || item.getDescripcion().trim().length() < 12) return false;
        int start = minutes(item.getHoraInicio()), end = minutes(item.getHoraFin());
        return start >= 0 && end > start;
    }

    private static int minutes(String raw) {
        if (raw == null) return -1;
        String value = raw.trim().toLowerCase(Locale.ROOT);
        java.util.regex.Matcher twelve = java.util.regex.Pattern
                .compile("(0?[1-9]|1[0-2]):([0-5]\\d)\\s*(am|pm)").matcher(value);
        if (twelve.matches()) {
            int hour = Integer.parseInt(twelve.group(1)) % 12;
            if ("pm".equals(twelve.group(3))) hour += 12;
            return hour * 60 + Integer.parseInt(twelve.group(2));
        }
        if (!value.matches("([01]\\d|2[0-3]):[0-5]\\d")) return -1;
        return Integer.parseInt(value.substring(0, 2)) * 60 + Integer.parseInt(value.substring(3));
    }

    private static int categoryIndex(String type) {
        String value = normalize(type);
        for (int i = 0; i < TYPES.length; i++) if (value.equals(normalize(TYPES[i]))) return i;
        if (value.startsWith("maquetaci")) return 3;
        if (value.startsWith("integraci") || value.startsWith("api /")) return 4;
        if (value.startsWith("mantenim")) return 5;
        return -1;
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
        public final int undocumented;
        private final int scorePercent;

        Result(String requiredType, int goal, int matching, int other, int undocumented, int scorePercent) {
            this.requiredType = requiredType;
            this.goal = goal;
            this.matching = matching;
            this.other = other;
            this.undocumented = undocumented;
            this.scorePercent = scorePercent;
        }

        public int percent() {
            return scorePercent;
        }
    }
}
