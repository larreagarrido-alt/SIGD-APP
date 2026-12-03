package pe.net.ws.kpiweb.features.kpi.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.kpi.accountant.data.KpiAccountantStorageManager;
import pe.net.ws.kpiweb.features.kpi.accountant.model.KpiAccountantDayRecord;
import pe.net.ws.kpiweb.features.kpi.accountant.model.KpiAccountantWeekReport;
import pe.net.ws.kpiweb.features.kpi.administrator.data.KpiAdministratorStorageManager;
import pe.net.ws.kpiweb.features.kpi.administrator.model.KpiAdministratorDayRecord;
import pe.net.ws.kpiweb.features.kpi.administrator.model.KpiAdministratorWeekReport;
import pe.net.ws.kpiweb.features.kpi.assistant.data.KpiAdminAssistantStorageManager;
import pe.net.ws.kpiweb.features.kpi.assistant.model.KpiAdminAssistantDayRecord;
import pe.net.ws.kpiweb.features.kpi.assistant.model.KpiAdminAssistantWeekReport;
import pe.net.ws.kpiweb.features.kpi.community.data.KpiCommunityStorageManager;
import pe.net.ws.kpiweb.features.kpi.community.model.KpiCommunityDayRecord;
import pe.net.ws.kpiweb.features.kpi.community.model.KpiCommunityWeekReport;
import pe.net.ws.kpiweb.features.kpi.designer.data.KpiDesignerMemoryRepository;
import pe.net.ws.kpiweb.features.kpi.designer.model.KpiDesignerDayRecord;
import pe.net.ws.kpiweb.features.kpi.designer.model.KpiDesignerWeekReport;
import pe.net.ws.kpiweb.features.kpi.junior.data.KpiJuniorMemoryRepository;
import pe.net.ws.kpiweb.features.kpi.junior.model.KpiJuniorDayRecord;
import pe.net.ws.kpiweb.features.kpi.manager.data.KpiGeneralManagerStorageManager;
import pe.net.ws.kpiweb.features.kpi.manager.model.KpiGeneralManagerDayRecord;
import pe.net.ws.kpiweb.features.kpi.manager.model.KpiGeneralManagerWeekReport;
import pe.net.ws.kpiweb.features.kpi.model.KpiSalesDay;
import pe.net.ws.kpiweb.features.kpi.photographer.data.KpiPhotographerStorageManager;
import pe.net.ws.kpiweb.features.kpi.photographer.model.KpiPhotographerDayRecord;
import pe.net.ws.kpiweb.features.kpi.photographer.model.KpiPhotographerWeekReport;
import pe.net.ws.kpiweb.features.kpi.senior.data.KpiSeniorStorageManager;
import pe.net.ws.kpiweb.features.kpi.senior.model.KpiSeniorDayRecord;
import pe.net.ws.kpiweb.features.kpi.senior.model.KpiSeniorWeekReport;
import pe.net.ws.kpiweb.features.kpi.trafficker.data.KpiTraffickerStorageManager;
import pe.net.ws.kpiweb.features.kpi.trafficker.model.KpiTraffickerDayRecord;
import pe.net.ws.kpiweb.features.kpi.trafficker.model.KpiTraffickerWeekReport;
import pe.net.ws.kpiweb.features.kpi.videographer.data.KpiVideographerStorageManager;
import pe.net.ws.kpiweb.features.kpi.videographer.model.KpiVideographerDayRecord;
import pe.net.ws.kpiweb.features.kpi.videographer.model.KpiVideographerWeekReport;

/**
 * Consolidador mensual de KPIs ("Por Mes").
 * En SIGD-APP prioriza el consolidado oficial calculado en el servidor (GET /api/v1/kpi/mensual)
 * con distinción explícita entre reportes enviados, evaluaciones aprobadas y puntos acreditados.
 * Conserva respaldo local acotado por usuario únicamente como vista previa cuando no hay red.
 *
 * @author Jadiel - Equipo de desarrollo SIGD
 */
public class KpiMonthlyDataAggregator {

    private static final String PREF_SNAPSHOTS = "kpi_monthly_weekly_snapshots_v1";

    public static class RoleMeta {
        public final String area;
        public final String supervisor;
        public final String motto;
        public final String unitLabel;
        public final int defaultWeeklyGoal;

        public RoleMeta(String area, String supervisor, String motto, String unitLabel, int defaultWeeklyGoal) {
            this.area = area;
            this.supervisor = supervisor;
            this.motto = motto;
            this.unitLabel = unitLabel;
            this.defaultWeeklyGoal = defaultWeeklyGoal;
        }
    }

    public static class WeekRow {
        public final int weekIndexInMonth; // 1..5
        public final String mondayKey;     // yyyy-MM-dd
        public final String dateRangeShort; // dd/MM al dd/MM
        public final boolean isCurrentWeek;
        public boolean eligible = true;
        public int eligibleShifts = 0;
        public boolean hasData;
        public int totalRealized;
        public int weeklyGoal;
        public int compliancePct; // 0..100

        public WeekRow(int weekIndexInMonth, String mondayKey, String dateRangeShort,
                       boolean isCurrentWeek, int weeklyGoal) {
            this.weekIndexInMonth = weekIndexInMonth;
            this.mondayKey = mondayKey;
            this.dateRangeShort = dateRangeShort;
            this.isCurrentWeek = isCurrentWeek;
            this.weeklyGoal = weeklyGoal;
        }
    }

    public static class MonthlySummary {
        public final String roleName;
        public final String collaboratorName;
        public final int year;
        public final int monthZeroBased;
        public final String monthTitle;     // Ej. "Noviembre 2026"
        public final String monthShortCode; // Ej. "NOV 2026"
        public final String dateFrom;       // Ej. "01 / 11 / 2026"
        public final String dateTo;         // Ej. "30 / 11 / 2026"
        public final RoleMeta meta;
        public final List<WeekRow> weeks;

        public int totalRealized;
        public int totalMonthlyGoal;
        public int evaluatedWeeksCount;
        public int eligibleWeeksCount;
        public int weeksMetCount;
        public int monthlyAvgPct;    // 0..100
        public int productionPct;    // 0..100
        public int evaluatedWeeksPct;
        public int weeksMetPct;

        // Campos de trazabilidad oficial del servidor (distinguen reporte, aprobación y puntos)
        public boolean fromServer = false;
        public int workerId = 0;
        public String areaOverride = "";
        public String supervisorOverride = "";
        public int submittedReportsCount = 0;
        public int approvedEvaluationsCount = 0;
        public int pendingEvaluationsCount = 0;
        public int observedEvaluationsCount = 0;
        public int creditedPoints = 0;
        public boolean monthClosed = false;
        public boolean excludedFromRanking = false;
        public boolean canEditObservation = true;
        public String serverObservation = "";

        public MonthlySummary(String roleName, String collaboratorName, int year, int monthZeroBased,
                              String monthTitle, String monthShortCode, String dateFrom, String dateTo,
                              RoleMeta meta, List<WeekRow> weeks) {
            this.roleName = roleName;
            this.collaboratorName = collaboratorName;
            this.year = year;
            this.monthZeroBased = monthZeroBased;
            this.monthTitle = monthTitle;
            this.monthShortCode = monthShortCode;
            this.dateFrom = dateFrom;
            this.dateTo = dateTo;
            this.meta = meta;
            this.weeks = weeks;
        }
    }

    private static class LiveWeeklyTotal {
        boolean hasData;
        int totalRealized;
        int weeklyGoal;
        int compliancePct;
    }

    public static String resolveOfficialLevel(int pct) {
        if (pct < 0) return "SIN_DATOS";
        if (pct >= 90) return "EXCELENTE";
        if (pct >= 80) return "MUY_BUENO";
        if (pct >= 60) return "BUENO";
        if (pct >= 40) return "REGULAR";
        return "DEFICIENTE";
    }

    public static RoleMeta getRoleMeta(String roleName) {
        String r = roleName != null ? roleName.trim().toLowerCase(Locale.ROOT) : "";
        if (r.contains("gerente")) {
            return new RoleMeta("GERENCIA GENERAL", "DIRECTORIO / PRESIDENCIA",
                    ">>> DIRIGE • DECIDE • SUPERVISA • ESTRATEGIA • RESULTADOS", "entregables de gestión", 15);
        }
        if (r.contains("asistente")) {
            return new RoleMeta("ADMINISTRACIÓN GENERAL", "ADMINISTRADOR / GERENCIA",
                    ">>> ORGANIZA • GESTIONA • REGISTRA • COORDINA • REPORTA", "actividades administrativas", 72);
        }
        if (r.contains("administrador")) {
            return new RoleMeta("ADMINISTRACIÓN GENERAL", "GERENCIA GENERAL",
                    ">>> PLANIFICA • SUPERVISA • GESTIONA • CONTROLA • REPORTA", "actividades de gestión", 22);
        }
        if (r.contains("contador")) {
            return new RoleMeta("CONTABILIDAD Y FINANZAS", "GERENCIA GENERAL",
                    ">>> REGISTRA • CONCILIA • CONTROLA • DECLARA • REPORTA", "operaciones contables", 118);
        }
        if (r.contains("fotógrafo") || r.contains("fotografo")) {
            return new RoleMeta("PRODUCCIÓN AUDIOVISUAL", "JEFE DE DISEÑO / GERENCIA",
                    ">>> CAPTURA • PRODUCE • EDITA • ENTREGA • CALIDAD", "entregables fotográficos", 17);
        }
        if (r.contains("videógrafo") || r.contains("videografo")) {
            return new RoleMeta("PRODUCCIÓN AUDIOVISUAL", "JEFE DE DISEÑO / GERENCIA",
                    ">>> GRABA • EDITA • PRODUCE • EXPORTA • ENTREGA", "videos producidos", 10);
        }
        if (r.contains("trafficker")) {
            return new RoleMeta("MARKETING DIGITAL", "GERENCIA / ADMINISTRACIÓN",
                    ">>> SEGMENTA • LANZA • OPTIMIZA • ANALIZA • ESCALA", "acciones de campaña", 11);
        }
        if (r.contains("community")) {
            return new RoleMeta("TEAM CREATIVO", "GERENCIA GENERAL",
                    ">>> GESTIONA • CONECTA • CREA • ANALIZA • OPTIMIZA", "% de cumplimiento", 100);
        }
        if (r.contains("senior")) {
            return new RoleMeta("DISEÑO Y PRODUCCIÓN AUDIOVISUAL", "GERENCIA GENERAL",
                    ">>> LIDERA • DISEÑA • PRODUCE • SUPERVISA • ENTREGA", "piezas creativas (D+V+F)", 24);
        }
        if (r.contains("junior") && (r.contains("diseñador") || r.contains("disenador"))) {
            return new RoleMeta("DISEÑO GRÁFICO", "DISEÑADOR GRÁFICO SENIOR",
                    ">>> APOYA • DISEÑA • APRENDE • CUMPLE • MEJORA", "piezas de diseño", 12);
        }
        if (r.contains("diseñador") || r.contains("disenador")) {
            return new RoleMeta("DISEÑO GRÁFICO", "DISEÑADOR GRÁFICO SENIOR",
                    ">>> CREA • DISEÑA • EDITA • PRODUCE • ENTREGA", "piezas creativas (D+V+F)", 25);
        }
        if (r.contains("ventas") || r.contains("asesor")) {
            return new RoleMeta("ÁREA COMERCIAL Y VENTAS", "GERENCIA COMERCIAL",
                    ">>> PROSPECTA • VISITA • COTIZA • CIERRA • FIDELIZA", "gestiones comerciales", 258);
        }
        if (r.contains("programador")) {
            return new RoleMeta("TECNOLOGÍA Y DESARROLLO", "GERENCIA / JEFATURA TI",
                    ">>> DESARROLLA • PRUEBA • DESPLIEGA • MANTENIMIENTO • SOPORTE", "tareas técnicas", 9);
        }
        return new RoleMeta("OPERACIONES SIGD", "GERENCIA GENERAL",
                ">>> PLANIFICA • EJECUTA • CONTROLA • ENTREGA • REPORTA", "entregables semanales", 15);
    }

    /**
     * Genera la lista pura de semanas reales (4 o 5) para cualquier mes/año calendario.
     * Cada semana (Lunes–Sábado) pertenece al mes donde cae su jueves (criterio ISO).
     */
    public static List<WeekRow> buildCalendarWeeksForMonth(int year, int monthZeroBased, int defaultWeeklyGoal) {
        Calendar firstDay = Calendar.getInstance();
        firstDay.set(Calendar.YEAR, year);
        firstDay.set(Calendar.MONTH, monthZeroBased);
        firstDay.set(Calendar.DAY_OF_MONTH, 1);
        firstDay.set(Calendar.HOUR_OF_DAY, 0);
        firstDay.set(Calendar.MINUTE, 0);
        firstDay.set(Calendar.SECOND, 0);
        firstDay.set(Calendar.MILLISECOND, 0);

        Calendar todayMonday = getMondayOf(Calendar.getInstance());
        SimpleDateFormat keyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String currentMondayKey = keyFmt.format(todayMonday.getTime());
        SimpleDateFormat shortRangeFmt = new SimpleDateFormat("dd/MM", Locale.US);

        List<WeekRow> weeks = new ArrayList<>();
        Calendar cursorMonday = getMondayOf(firstDay);
        int weekIdx = 1;
        while (weekIdx <= 5) {
            Calendar thursday = (Calendar) cursorMonday.clone();
            thursday.add(Calendar.DAY_OF_MONTH, 3);
            int thYear = thursday.get(Calendar.YEAR);
            int thMonth = thursday.get(Calendar.MONTH);
            if (thYear > year || (thYear == year && thMonth > monthZeroBased)) {
                break;
            }
            if (thYear == year && thMonth == monthZeroBased) {
                Calendar saturday = (Calendar) cursorMonday.clone();
                saturday.add(Calendar.DAY_OF_MONTH, 5);
                String mKey = keyFmt.format(cursorMonday.getTime());
                String rangeLabel = shortRangeFmt.format(cursorMonday.getTime())
                        + " al " + shortRangeFmt.format(saturday.getTime());
                boolean isCurr = mKey.equals(currentMondayKey);
                weeks.add(new WeekRow(weekIdx++, mKey, rangeLabel, isCurr, defaultWeeklyGoal));
            }
            cursorMonday.add(Calendar.DAY_OF_MONTH, 7);
        }
        return weeks;
    }

    /** Convierte la respuesta oficial de GET /api/v1/kpi/mensual en un MonthlySummary listo para renderizar. */
    public static MonthlySummary fromServerJson(JsonObject data) {
        if (data == null) return null;
        JsonObject worker = data.has("trabajador") && data.get("trabajador").isJsonObject()
                ? data.getAsJsonObject("trabajador") : new JsonObject();
        JsonObject resumen = data.has("resumen") && data.get("resumen").isJsonObject()
                ? data.getAsJsonObject("resumen") : new JsonObject();
        JsonObject estado = data.has("estado_oficial") && data.get("estado_oficial").isJsonObject()
                ? data.getAsJsonObject("estado_oficial") : new JsonObject();

        String periodo = str(data, "periodo_clave", "");
        int year = 2026;
        int monthZero = 0;
        if (periodo.matches("\\d{4}-\\d{2}")) {
            year = Integer.parseInt(periodo.substring(0, 4));
            monthZero = Integer.parseInt(periodo.substring(5, 7)) - 1;
        }
        String roleName = str(worker, "cargo_nombre", "Colaborador");
        String collabName = str(worker, "nombre_completo", "Colaborador");
        RoleMeta meta = getRoleMeta(roleName);

        List<WeekRow> weeks = new ArrayList<>();
        JsonArray arr = data.has("semanas") && data.get("semanas").isJsonArray()
                ? data.getAsJsonArray("semanas") : new JsonArray();
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject w = el.getAsJsonObject();
            WeekRow row = new WeekRow(
                    num(w, "semana_indice", weeks.size() + 1),
                    str(w, "lunes", ""),
                    str(w, "rango_corto", ""),
                    bool(w, "es_semana_actual", false),
                    num(w, "meta_semanal", meta.defaultWeeklyGoal)
            );
            row.eligible = bool(w, "exigible", true);
            row.eligibleShifts = num(w, "turnos_exigibles", 0);
            row.hasData = bool(w, "tiene_datos", false);
            row.totalRealized = num(w, "realizado", 0);
            row.compliancePct = clampPct((int) Math.round(dbl(w, "porcentaje", 0.0)));
            weeks.add(row);
        }

        MonthlySummary summary = new MonthlySummary(
                roleName,
                collabName,
                year,
                monthZero,
                str(data, "mes_titulo", periodo),
                str(data, "mes_codigo", periodo),
                str(data, "desde", ""),
                str(data, "hasta", ""),
                meta,
                weeks
        );
        summary.fromServer = true;
        summary.workerId = num(worker, "id_trabajador", 0);
        summary.areaOverride = str(worker, "agencia_nombre", "");
        summary.supervisorOverride = str(worker, "supervisor_nombre", "");
        summary.excludedFromRanking = bool(worker, "excluido_ranking", false);

        summary.totalRealized = num(resumen, "total_realizado", 0);
        summary.totalMonthlyGoal = num(resumen, "meta_mensual", 0);
        summary.evaluatedWeeksCount = num(resumen, "semanas_evaluadas", 0);
        summary.eligibleWeeksCount = num(resumen, "semanas_exigibles", weeks.size());
        summary.weeksMetCount = num(resumen, "semanas_en_meta", 0);
        summary.monthlyAvgPct = clampPct((int) Math.round(dbl(resumen, "porcentaje_mensual", 0.0)));
        summary.productionPct = clampPct((int) Math.round(dbl(resumen, "porcentaje_produccion", 0.0)));
        summary.evaluatedWeeksPct = clampPct((int) Math.round(dbl(resumen, "porcentaje_semanas_evaluadas", 0.0)));
        summary.weeksMetPct = clampPct((int) Math.round(dbl(resumen, "porcentaje_semanas_en_meta", 0.0)));

        summary.submittedReportsCount = num(estado, "reportes_enviados", 0);
        summary.approvedEvaluationsCount = num(estado, "evaluaciones_aprobadas", 0);
        summary.pendingEvaluationsCount = num(estado, "evaluaciones_pendientes", 0);
        summary.observedEvaluationsCount = num(estado, "evaluaciones_observadas", 0);
        summary.creditedPoints = num(estado, "puntos_acreditados", 0);
        summary.monthClosed = bool(estado, "mes_cerrado", false);

        summary.serverObservation = str(data, "observacion_mensual", "");
        summary.canEditObservation = bool(data, "puede_editar_observacion", false);
        return summary;
    }

    /** Vista previa local acotada por usuario (solo respaldo cuando el servidor no responde). */
    public static MonthlySummary buildMonthlySummary(Context context, String roleName,
                                                     String collaboratorName, int year, int monthZeroBased) {
        try {
            KpiOfficialTemplateEngine.getInstance(context).syncTemplateToRoleForms(context, roleName);
        } catch (Exception ignored) {
        }
        Locale esLocale = new Locale("es", "ES");
        RoleMeta meta = getRoleMeta(roleName);

        Calendar firstDay = Calendar.getInstance();
        firstDay.set(Calendar.YEAR, year);
        firstDay.set(Calendar.MONTH, monthZeroBased);
        firstDay.set(Calendar.DAY_OF_MONTH, 1);
        firstDay.set(Calendar.HOUR_OF_DAY, 0);
        firstDay.set(Calendar.MINUTE, 0);
        firstDay.set(Calendar.SECOND, 0);
        firstDay.set(Calendar.MILLISECOND, 0);

        int maxDay = firstDay.getActualMaximum(Calendar.DAY_OF_MONTH);
        Calendar lastDay = (Calendar) firstDay.clone();
        lastDay.set(Calendar.DAY_OF_MONTH, maxDay);

        String rawMonthName = new SimpleDateFormat("MMMM", esLocale).format(firstDay.getTime());
        String capMonthName = rawMonthName.isEmpty() ? "" :
                rawMonthName.substring(0, 1).toUpperCase(esLocale) + rawMonthName.substring(1);
        String monthTitle = capMonthName + " " + year;
        String monthShort = new SimpleDateFormat("MMM", esLocale).format(firstDay.getTime())
                .replace(".", "").toUpperCase(esLocale) + " " + year;

        SimpleDateFormat spacedFmt = new SimpleDateFormat("dd / MM / yyyy", Locale.getDefault());
        String dateFrom = spacedFmt.format(firstDay.getTime());
        String dateTo = spacedFmt.format(lastDay.getTime());

        List<WeekRow> weeks = buildCalendarWeeksForMonth(year, monthZeroBased, meta.defaultWeeklyGoal);

        SharedPreferences prefs = scopedPrefs(context);
        LiveWeeklyTotal liveTotal = extractCurrentWeekTotal(context, roleName, meta);

        for (WeekRow row : weeks) {
            String snapPrefix = buildSnapshotKey(roleName, collaboratorName, row.mondayKey);
            if (row.isCurrentWeek) {
                row.weeklyGoal = liveTotal.weeklyGoal > 0 ? liveTotal.weeklyGoal : meta.defaultWeeklyGoal;
                row.hasData = liveTotal.hasData;
                row.totalRealized = liveTotal.hasData ? liveTotal.totalRealized : 0;
                row.compliancePct = liveTotal.hasData ? clampPct(liveTotal.compliancePct) : 0;
                if (row.hasData) {
                    prefs.edit()
                            .putBoolean(snapPrefix + "_has", true)
                            .putInt(snapPrefix + "_real", row.totalRealized)
                            .putInt(snapPrefix + "_goal", row.weeklyGoal)
                            .putInt(snapPrefix + "_pct", row.compliancePct)
                            .apply();
                }
            } else if (prefs.getBoolean(snapPrefix + "_has", false)) {
                row.hasData = true;
                row.totalRealized = Math.max(0, prefs.getInt(snapPrefix + "_real", 0));
                row.weeklyGoal = Math.max(1, prefs.getInt(snapPrefix + "_goal", meta.defaultWeeklyGoal));
                row.compliancePct = clampPct(prefs.getInt(snapPrefix + "_pct", 0));
            } else {
                row.hasData = false;
                row.totalRealized = 0;
                row.weeklyGoal = liveTotal.weeklyGoal > 0 ? liveTotal.weeklyGoal : meta.defaultWeeklyGoal;
                row.compliancePct = 0;
            }
        }

        MonthlySummary summary = new MonthlySummary(
                roleName, collaboratorName, year, monthZeroBased,
                monthTitle, monthShort, dateFrom, dateTo, meta, weeks
        );
        summary.fromServer = false;

        int sumReal = 0, sumGoal = 0, sumPct = 0, evalCount = 0, metCount = 0;
        for (WeekRow row : weeks) {
            sumGoal += row.weeklyGoal;
            if (row.hasData) {
                sumReal += row.totalRealized;
                sumPct += clampPct(row.compliancePct);
                evalCount++;
                if (row.compliancePct >= 80) {
                    metCount++;
                }
            }
        }

        int totalWeeks = Math.max(1, weeks.size());
        summary.totalRealized = sumReal;
        summary.totalMonthlyGoal = sumGoal;
        summary.evaluatedWeeksCount = evalCount;
        summary.eligibleWeeksCount = totalWeeks;
        summary.weeksMetCount = metCount;
        summary.monthlyAvgPct = evalCount > 0 ? clampPct(Math.round(sumPct / (float) totalWeeks)) : 0;
        summary.productionPct = (sumGoal > 0 && evalCount > 0)
                ? clampPct(Math.round((sumReal * 100f) / sumGoal)) : 0;
        summary.evaluatedWeeksPct = clampPct(Math.round((evalCount * 100f) / totalWeeks));
        summary.weeksMetPct = clampPct(Math.round((metCount * 100f) / totalWeeks));

        return summary;
    }

    public static String getMonthlyObservations(Context context, String roleName,
                                                String collaboratorName, int year, int monthZeroBased) {
        return scopedPrefs(context).getString(buildObsKey(roleName, collaboratorName, year, monthZeroBased), "");
    }

    public static void saveMonthlyObservations(Context context, String roleName,
                                               String collaboratorName, int year, int monthZeroBased, String text) {
        scopedPrefs(context).edit()
                .putString(buildObsKey(roleName, collaboratorName, year, monthZeroBased),
                        text != null ? text.trim() : "")
                .apply();
    }

    private static SharedPreferences scopedPrefs(Context context) {
        int userId = 0;
        try {
            userId = new SessionManager(context).getUserId();
        } catch (Exception ignored) {}
        return context.getApplicationContext()
                .getSharedPreferences(PREF_SNAPSHOTS + "_user_" + userId, Context.MODE_PRIVATE);
    }

    private static LiveWeeklyTotal extractCurrentWeekTotal(Context context, String roleName, RoleMeta meta) {
        LiveWeeklyTotal res = new LiveWeeklyTotal();
        res.weeklyGoal = meta.defaultWeeklyGoal;
        String r = roleName != null ? roleName.trim().toLowerCase(Locale.ROOT) : "";

        try {
            // The official Community Manager sheet is calculated by the server. The previous
            // local Community form used different indicators and must never stand in for it.
            if (r.equals("community manager")) return res;
            if (r.contains("gerente")) {
                KpiGeneralManagerWeekReport w = KpiGeneralManagerStorageManager.getInstance(context).getCurrentWeek();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiGeneralManagerDayRecord d : w.getDays()) {
                        int g = parseFirstPositiveInt(d.getDailyGoalText(), 2);
                        goalSum += g;
                        if (d.isRegistered()) {
                            reg++;
                            realSum += d.getPriorityCount();
                            pctSum += clampPct(d.getOwnCompliancePct());
                        }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("asistente")) {
                KpiAdminAssistantWeekReport w = KpiAdminAssistantStorageManager.getInstance(context).getCurrentWeek();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiAdminAssistantDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getDailyExpectedTotal());
                        if (d.isRegistered()) { reg++; realSum += d.getTotalActivities(); pctSum += clampPct(d.getCompliancePercentage()); }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("administrador")) {
                KpiAdministratorWeekReport w = KpiAdministratorStorageManager.getInstance(context).getCurrentWeek();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiAdministratorDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getDailyExpectedTotal());
                        if (d.isRegistered()) { reg++; realSum += d.getTotalActivities(); pctSum += clampPct(d.getCompliancePercentage()); }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("contador")) {
                KpiAccountantWeekReport w = KpiAccountantStorageManager.getInstance(context).getCurrentWeek();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiAccountantDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getDailyExpectedTotal());
                        if (d.isRegistered()) { reg++; realSum += d.getTotalActivities(); pctSum += clampPct(d.getCompliancePercentage()); }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("fotógrafo") || r.contains("fotografo")) {
                KpiPhotographerWeekReport w = KpiPhotographerStorageManager.getInstance(context).getCurrentWeek();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiPhotographerDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getDailyExpectedTotal());
                        if (d.isRegistered()) { reg++; realSum += d.getTotalActivities(); pctSum += clampPct(d.getCompliancePercentage()); }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("videógrafo") || r.contains("videografo")) {
                KpiVideographerWeekReport w = KpiVideographerStorageManager.getInstance(context).getCurrentWeek();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiVideographerDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getDailyExpectedTotal());
                        if (d.isRegistered()) { reg++; realSum += d.getTotalActivities(); pctSum += clampPct(d.getCompliancePercentage()); }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("trafficker")) {
                KpiTraffickerWeekReport w = KpiTraffickerStorageManager.getInstance(context).getCurrentWeek();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiTraffickerDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getDailyExpectedTotal());
                        if (d.isRegistered()) { reg++; realSum += d.getTotalActivities(); pctSum += clampPct(d.getCompliancePercentage()); }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("community")) {
                KpiCommunityWeekReport w = KpiCommunityStorageManager.getInstance(context).getCurrentWeekReport();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiCommunityDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getDailyExpectedTotal());
                        if (d.isRegistered()) { reg++; realSum += d.getTotalActivities(); pctSum += clampPct(d.getCompliancePercentage()); }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("senior")) {
                KpiSeniorWeekReport w = KpiSeniorStorageManager.getInstance(context).getCurrentWeek();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiSeniorDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getDailyGoal());
                        if (d.isRegistered()) { reg++; realSum += d.getTotalProduction(); pctSum += clampPct(d.getDailyCompliancePercentage()); }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("junior") && (r.contains("diseñador") || r.contains("disenador"))) {
                KpiJuniorMemoryRepository repo = KpiJuniorMemoryRepository.getInstance(context);
                KpiAttendanceRepository attRepo = KpiAttendanceRepository.getInstance(context);
                Calendar mon = getMondayOf(Calendar.getInstance());
                SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
                int realSum = 0, goalSum = 0, pctSum = 0, attendedDays = 0, regDays = 0;
                for (int i = 0; i < 6; i++) {
                    Calendar c = (Calendar) mon.clone();
                    c.add(Calendar.DAY_OF_MONTH, i);
                    String dStr = fmt.format(c.getTime());
                    KpiAttendanceRepository.AttendanceDay att = attRepo.getDayAttendance(i);
                    boolean mAtt = att != null && att.morningAttended && !att.onApprovedLeave;
                    boolean aAtt = att != null && att.afternoonAttended && !att.onApprovedLeave;
                    if (!mAtt && !aAtt) continue;
                    attendedDays++;
                    int expectedShifts = (mAtt ? 1 : 0) + (aAtt ? 1 : 0);
                    int dayPctSum = 0;
                    boolean daySubmitted = false;
                    if (mAtt) {
                        KpiJuniorDayRecord mRec = repo.getShiftRecord(dStr, "MANANA");
                        if (mRec != null) {
                            mRec.recalculateMetrics();
                            realSum += mRec.getDeliveredPieces();
                            goalSum += Math.max(1, mRec.getTargetPieces());
                            dayPctSum += clampPct(mRec.getGoalCompliancePercentage());
                            daySubmitted = true;
                        } else {
                            goalSum += 3;
                        }
                    }
                    if (aAtt) {
                        KpiJuniorDayRecord aRec = repo.getShiftRecord(dStr, "TARDE");
                        if (aRec != null) {
                            aRec.recalculateMetrics();
                            realSum += aRec.getDeliveredPieces();
                            goalSum += Math.max(1, aRec.getTargetPieces());
                            dayPctSum += clampPct(aRec.getGoalCompliancePercentage());
                            daySubmitted = true;
                        } else {
                            goalSum += 3;
                        }
                    }
                    if (daySubmitted) regDays++;
                    pctSum += clampPct(Math.round(dayPctSum / (float) Math.max(1, expectedShifts)));
                }
                int denom = attendedDays > 0 ? attendedDays : Math.max(1, regDays);
                res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                res.hasData = regDays > 0;
                res.totalRealized = realSum;
                res.compliancePct = regDays > 0 ? clampPct(Math.round(pctSum / (float) denom)) : 0;
                return res;
            }
            if (r.contains("programador")) {
                SharedPreferences progPrefs = context.getApplicationContext().getSharedPreferences(
                        pe.net.ws.kpiweb.features.kpi.ui.KpiFormFragment.PREF_PROGRAMMER_WEEK, Context.MODE_PRIVATE);
                KpiAttendanceRepository attRepo = KpiAttendanceRepository.getInstance(context);
                int realSum = 0, goalSum = 0, pctSum = 0, attendedDays = 0, regDays = 0;
                for (int dIdx = 0; dIdx < 6; dIdx++) {
                    KpiAttendanceRepository.AttendanceDay att = attRepo.getDayAttendance(dIdx);
                    boolean mAtt = att != null && att.morningAttended && !att.onApprovedLeave;
                    boolean aAtt = att != null && att.afternoonAttended && !att.onApprovedLeave;
                    if (!mAtt && !aAtt) continue;
                    attendedDays++;
                    int expectedShifts = (mAtt ? 1 : 0) + (aAtt ? 1 : 0);
                    int dayPctSum = 0;
                    boolean daySubmitted = false;
                    if (mAtt) {
                        String mJson = progPrefs.getString("day_" + dIdx + "_shift_0_json", progPrefs.getString("day_" + dIdx + "_json", null));
                        boolean mSent = progPrefs.getBoolean("day_" + dIdx + "_shift_0_sent", progPrefs.getBoolean("day_" + dIdx + "_sent", false));
                        int[] mRes = parseProgrammerShiftJson(mJson, mSent);
                        goalSum += 2;
                        if (mRes[0] == 1) { realSum += mRes[1]; dayPctSum += clampPct(mRes[2]); daySubmitted = true; }
                    }
                    if (aAtt) {
                        String aJson = progPrefs.getString("day_" + dIdx + "_shift_1_json", null);
                        boolean aSent = progPrefs.getBoolean("day_" + dIdx + "_shift_1_sent", false);
                        int[] aRes = parseProgrammerShiftJson(aJson, aSent);
                        goalSum += 2;
                        if (aRes[0] == 1) { realSum += aRes[1]; dayPctSum += clampPct(aRes[2]); daySubmitted = true; }
                    }
                    if (daySubmitted) regDays++;
                    pctSum += clampPct(Math.round(dayPctSum / (float) Math.max(1, expectedShifts)));
                }
                int denom = attendedDays > 0 ? attendedDays : Math.max(1, regDays);
                res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                res.hasData = regDays > 0;
                res.totalRealized = realSum;
                res.compliancePct = regDays > 0 ? clampPct(Math.round(pctSum / (float) denom)) : 0;
                return res;
            }
            if (r.contains("diseñador") || r.contains("disenador")) {
                KpiDesignerWeekReport w = KpiDesignerMemoryRepository.getInstance(context).getCurrentWeekReport();
                if (w != null && w.getDays() != null) {
                    int goalSum = 0, realSum = 0, pctSum = 0, reg = 0;
                    for (KpiDesignerDayRecord d : w.getDays()) {
                        goalSum += Math.max(1, d.getTotalGoal());
                        if (d.isBiometricVerified() || d.getTotalCompleted() > 0) {
                            reg++;
                            realSum += d.getTotalCompleted();
                            pctSum += clampPct(d.getCompliancePercentage());
                        }
                    }
                    res.weeklyGoal = goalSum > 0 ? goalSum : meta.defaultWeeklyGoal;
                    res.hasData = reg > 0;
                    res.totalRealized = realSum;
                    res.compliancePct = reg > 0 ? clampPct(Math.round(pctSum / 6f)) : 0;
                }
                return res;
            }
            if (r.contains("ventas") || r.contains("asesor")) {
                KpiSalesWeekManager mgr = KpiSalesWeekManager.getInstance(context);
                int saved = mgr.getSavedDaysCount();
                int totalGoal = KpiSalesWeekManager.GOAL_LLAMADAS + KpiSalesWeekManager.GOAL_VISITAS
                        + KpiSalesWeekManager.GOAL_COTIZACIONES + KpiSalesWeekManager.GOAL_SEGUIMIENTO
                        + KpiSalesWeekManager.GOAL_PROSPECTOS + KpiSalesWeekManager.GOAL_CLIENTES;
                int totalReal = 0;
                for (KpiSalesDay d : mgr.getDays()) {
                    totalReal += d.getLlamadas() + d.getVisitas() + d.getCotizaciones()
                            + d.getSeguimiento() + d.getProspectos() + d.getClientes();
                }
                res.weeklyGoal = totalGoal;
                res.hasData = saved > 0 || totalReal > 0;
                res.totalRealized = totalReal;
                res.compliancePct = (res.hasData && totalGoal > 0)
                        ? clampPct(Math.round((totalReal * 100f) / totalGoal)) : 0;
                return res;
            }
        } catch (Exception ignored) {
        }
        return res;
    }

    private static int[] parseProgrammerShiftJson(String json, boolean sent) {
        if (json == null && !sent) return new int[]{0, 0, 0};
        int comp = 0, asig = 0, savedPct = -1;
        if (json != null) {
            try {
                org.json.JSONObject obj = new org.json.JSONObject(json);
                org.json.JSONArray acts = obj.optJSONArray("acts");
                asig = acts != null ? acts.length() : 0;
                if (acts != null) {
                    for (int k = 0; k < acts.length(); k++) {
                        String st = acts.getJSONObject(k).optString("estado", "");
                        if (st.contains("Complet") || st.contains("Entreg") || st.contains("100%")) comp++;
                    }
                }
                if (obj.has("cumplimientoMeta")) savedPct = clampPct(obj.optInt("cumplimientoMeta", 0));
            } catch (Exception ignored) {}
        }
        int pct = savedPct >= 0 ? savedPct
                : (asig > 0 ? clampPct(Math.round((comp * 100f) / asig)) : (sent ? 100 : 0));
        return new int[]{1, comp, pct};
    }

    private static int parseFirstPositiveInt(String text, int fallback) {
        if (text == null) return fallback;
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isDigit(c)) digits.append(c);
            else if (digits.length() > 0) break;
        }
        if (digits.length() > 0) {
            try {
                int v = Integer.parseInt(digits.toString());
                if (v > 0) return v;
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private static Calendar getMondayOf(Calendar ref) {
        Calendar c = (Calendar) ref.clone();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        int dow = c.get(Calendar.DAY_OF_WEEK);
        int diff = (dow == Calendar.SUNDAY) ? 6 : (dow - Calendar.MONDAY);
        c.add(Calendar.DAY_OF_MONTH, -diff);
        return c;
    }

    private static String buildSnapshotKey(String roleName, String collabName, String mondayKey) {
        String r = (roleName != null ? roleName : "").replaceAll("[^a-zA-Z0-9]", "_").toLowerCase(Locale.ROOT);
        String c = (collabName != null ? collabName : "").replaceAll("[^a-zA-Z0-9]", "_").toLowerCase(Locale.ROOT);
        return "snap_" + r + "_" + c + "_" + mondayKey;
    }

    private static String buildObsKey(String roleName, String collabName, int year, int monthZero) {
        String r = (roleName != null ? roleName : "").replaceAll("[^a-zA-Z0-9]", "_").toLowerCase(Locale.ROOT);
        String c = (collabName != null ? collabName : "").replaceAll("[^a-zA-Z0-9]", "_").toLowerCase(Locale.ROOT);
        return "obs_" + r + "_" + c + "_" + year + "_" + monthZero;
    }

    private static int clampPct(int pct) {
        return Math.max(0, Math.min(100, pct));
    }

    private static String str(JsonObject o, String k, String def) {
        return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
    }

    private static int num(JsonObject o, String k, int def) {
        try { return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsInt() : def; }
        catch (Exception e) { return def; }
    }

    private static double dbl(JsonObject o, String k, double def) {
        try { return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsDouble() : def; }
        catch (Exception e) { return def; }
    }

    private static boolean bool(JsonObject o, String k, boolean def) {
        try { return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsBoolean() : def; }
        catch (Exception e) { return def; }
    }
}
