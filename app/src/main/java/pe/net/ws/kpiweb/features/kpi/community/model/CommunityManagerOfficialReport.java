package pe.net.ws.kpiweb.features.kpi.community.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The new official sheet applies only to cargo 13. Legacy Community forms stay separate. */
public final class CommunityManagerOfficialReport {
    public static final String[] ACTIVITIES = {
            "Cuentas gestionadas", "Copys elaborados", "Guiones de videos",
            "Cronogramas actualizados", "Mensajes atendidos", "Campañas ADS",
            "Reuniones con clientes", "Grabaciones / sesiones fotográficas", "Contenidos revisados sin errores"
    };
    public static final String[] KEYS = {
            "cuentas", "copys_guiones", "cronogramas", "interacciones",
            "campanas_ads", "calidad", "coordinacion", "reportes"
    };
    public static final String[] INDICATORS = {
            "Gestión y administración de cuentas", "Copys y guiones",
            "Cumplimiento de cronogramas", "Atención e interacción",
            "Campañas ADS", "Calidad de contenidos",
            "Coordinación con clientes y producciones", "Reportes y organización"
    };
    public static final String[] FREQUENCIES = {
            "Diario", "Semanal", "Mensual", "Diario",
            "Por campaña", "Diario", "Semanal", "Semanal"
    };
    public static final int[] TARGETS = {100, 95, 100, 90, 95, 100, 95, 100};

    public String weekStart = "";
    public String weekEnd = "";
    public List<Day> days = new ArrayList<>();
    public Map<String, Indicator> indicators = new LinkedHashMap<>();
    public String achievements = "";
    public String difficulties = "";
    public String actionPlan = "";
    public String nextObjectives = "";

    public CommunityManagerOfficialReport() {
        for (String key : KEYS) indicators.put(key, new Indicator());
    }

    /** Numerators come from confirmed daily rows, never a separately typed KPI total. */
    public int completedFor(int indicatorIndex) {
        if (indicatorIndex == 7) return days.size() > 5 && days.get(5).registered
                && !achievements.trim().isEmpty() && !actionPlan.trim().isEmpty() ? 1 : 0;
        int total = 0;
        for (Day day : days) {
            if (!day.registered || day.counts == null || day.counts.length < ACTIVITIES.length) continue;
            switch (indicatorIndex) {
                case 0: total += day.counts[0]; break;
                case 1: total += day.counts[1] + day.counts[2]; break;
                case 2: total += day.counts[3]; break;
                case 3: total += day.counts[4]; break;
                case 4: total += day.counts[5]; break;
                case 5: total += day.counts[8]; break;
                case 6: total += day.counts[6] + day.counts[7]; break;
                default: break;
            }
        }
        return Math.max(0, total);
    }

    public static final class Day {
        public String date = "";
        public boolean registered;
        public int[] counts = new int[ACTIVITIES.length];
        public String observations = "";
    }

    public static final class Indicator {
        public int planned;
        public int completed;
        public String evidence = "";

        public int actualPercent() {
            return planned <= 0 ? 0 : Math.min(100, Math.round(100f * completed / planned));
        }

        public int targetCompliance(int target) {
            return planned <= 0 || target <= 0 ? 0 :
                    Math.min(100, Math.round(100f * actualPercent() / target));
        }
    }
}
