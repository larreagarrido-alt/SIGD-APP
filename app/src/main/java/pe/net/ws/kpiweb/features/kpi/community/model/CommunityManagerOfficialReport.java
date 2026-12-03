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
            "Reuniones con clientes", "Grabaciones / sesiones fotográficas",
            "Contenidos revisados sin errores", "Publicaciones de contenidos"
    };
    public static final String[] KEYS = {
            "cuentas", "publicaciones", "cronogramas", "copys",
            "guiones", "campanas_ads", "coordinacion", "calidad"
    };
    public static final String[] INDICATORS = {
            "Cuentas gestionadas", "Publicaciones de contenidos",
            "Cronogramas de publicaciones", "Copys elaborados",
            "Guiones elaborados para videos", "Gestión de campañas ADS",
            "Coordinación con clientes", "Supervisión de calidad de contenidos"
    };
    public static final String[] FREQUENCIES = {
            "Semanal", "Semanal", "Semanal", "Semanal",
            "Semanal", "Semanal", "Semanal", "Semanal"
    };
    public static final int[] TARGETS = {12, 20, 3, 20, 20, 4, 3, 6};
    /** Zero means Gerencia has not set a fixed quantity for that activity. */
    public static final int[] WEEKLY_ACTIVITY_GOALS = {12, 20, 20, 3, 0, 4, 3, 0, 6, 20};
    public static final int[] MONTHLY_ACTIVITY_GOALS = {12, 100, 100, 12, 0, 15, 12, 0, 26, 0};
    /** KPI order matches KEYS and the corrected weekly sheet. */
    public static final int[] WEEKLY_INDICATOR_PLANS = TARGETS;
    /** Daily rows follow the latest six-day distribution; zero means no fixed quantity that day. */
    public static final int[][] DAILY_ACTIVITY_GOALS = {
            {2, 5, 5, 1, 0, 0, 0, 0, 1, 5},
            {2, 0, 0, 0, 0, 2, 1, 1, 1, 0},
            {2, 10, 10, 1, 0, 0, 0, 0, 1, 5},
            {2, 0, 0, 0, 0, 0, 1, 1, 1, 0},
            {2, 5, 5, 1, 0, 0, 0, 0, 1, 5},
            {2, 0, 0, 0, 0, 2, 1, 0, 1, 5}
    };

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
        int total = 0;
        for (Day day : days) {
            if (!day.registered || day.counts == null || day.counts.length < ACTIVITIES.length) continue;
            switch (indicatorIndex) {
                case 0: total += day.counts[0]; break;
                case 1: total += day.counts[9]; break;
                case 2: total += day.counts[3]; break;
                case 3: total += day.counts[1]; break;
                case 4: total += day.counts[2]; break;
                case 5: total += day.counts[5]; break;
                case 6: total += day.counts[6]; break;
                case 7: total += day.counts[8]; break;
                default: break;
            }
        }
        return Math.max(0, total);
    }

    public int actualPercentFor(int indicatorIndex) {
        return actualPercentFor(indicatorIndex, TARGETS[indicatorIndex]);
    }

    public int actualPercentFor(int indicatorIndex, int weeklyGoal) {
        return weeklyGoal <= 0 ? 0 : Math.min(100,
                Math.round(completedFor(indicatorIndex) * 100f / weeklyGoal));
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
