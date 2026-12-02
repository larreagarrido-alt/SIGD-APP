package pe.net.ws.kpiweb.features.collaborator.wellness;

import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.SuggestedQuestion;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.AccountMemory;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatMessage;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatSession;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ConversationStyle;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.MemoryFact;

/**
 * Motor conversacional 100% local del Asistente de Bienestar de SIGD.
 *
 * Arquitectura de intención priorizada (antes de clasificar emociones/temas):
 * 1. Seguridad / crisis real (con protección contra falsos positivos por negaciones o citas).
 * 2. Corrección de identidad, presentación y nombre preferido (sin activar temas como "soledad" por "solo Jair").
 * 3. Consultas sobre memoria, historial real (ayer / sesiones previas), corrección y olvido explícito.
 * 4. Preferencias de conversación (solo escuchar vs consejos, exclusiones de ejercicios) y hechos declarados.
 * 5. Corrección de interpretación ("no era eso") y ejercicios guiados activos / propuestas pendientes.
 * 6. Intenciones sociales neutras y consulta de actividades publicadas.
 * 7. Clasificación temática con ritmo conversacional natural (escuchar primero; consejos concretos al pedirlos).
 *
 * Funciona completamente en el teléfono sin APIs externas ni envío de texto íntimo a servidores.
 * No diagnostica ni sustituye atención profesional.
 *
 * @author Jadiel - Equipo de desarrollo SIGD
 */
public final class WellnessConversationEngine {

    /** Proveedor de tiempo inyectable para pruebas deterministas de fechas reales ("ayer"). */
    public interface TimeProvider {
        long nowMs();
    }

    /** Respuesta estructurada para mostrar en la interfaz de chat. */
    public static final class Reply {
        public final String text;
        public final List<SuggestedQuestion> suggestions;
        public final boolean urgent;
        public final boolean activitiesQuery;
        public final String topicId;
        public final boolean showFeedbackActions;
        public final boolean clearHistoryRequested;

        Reply(String text, List<SuggestedQuestion> suggestions, boolean urgent,
              boolean activitiesQuery, @Nullable String topicId,
              boolean showFeedbackActions, boolean clearHistoryRequested) {
            this.text = text;
            this.suggestions = suggestions == null ? Collections.emptyList() : suggestions;
            this.urgent = urgent;
            this.activitiesQuery = activitiesQuery;
            this.topicId = topicId;
            this.showFeedbackActions = showFeedbackActions;
            this.clearHistoryRequested = clearHistoryRequested;
        }
    }

    private enum Flow { NONE, BREATHING, GROUNDING, PRIORITIZE, PROBLEM }

    private static final class Topic {
        final String id;
        final String icon;
        final String[] keys;
        final String[] listenReplies; // Respuestas breves de escucha (1-2 frases + 1 pregunta, sin lista)
        final String[] openings;
        final String[] tips;
        final String[] questions;
        final String[] chips;
        final Flow offer;

        Topic(String id, String icon, String[] keys, String[] listenReplies, String[] openings,
              String[] tips, String[] questions, String[] chips, Flow offer) {
            this.id = id;
            this.icon = icon;
            this.keys = keys;
            this.listenReplies = listenReplies;
            this.openings = openings;
            this.tips = tips;
            this.questions = questions;
            this.chips = chips;
            this.offer = offer;
        }
    }

    private static final class IdentityParse {
        final String name;
        final boolean isCorrection;
        final boolean isShortClarification;
        final String remainder;

        IdentityParse(String name, boolean isCorrection, boolean isShortClarification, String remainder) {
            this.name = name;
            this.isCorrection = isCorrection;
            this.isShortClarification = isShortClarification;
            this.remainder = remainder;
        }
    }

    private static final Map<String, Topic> TOPICS = buildTopics();

    private static final Set<String> NON_NAME_WORDS = new HashSet<>(Arrays.asList(
            "solo", "sola", "solamente", "nomas", "mas", "muy", "bien", "mal", "triste", "feliz",
            "cansado", "cansada", "estresado", "estresada", "ansioso", "ansiosa", "agotado", "agotada",
            "enojado", "enojada", "molesto", "molesta", "nuevo", "nueva", "practicante", "colaborador",
            "administrador", "aqui", "un", "una", "el", "la", "de", "del", "por", "para", "con", "sin",
            "que", "como", "quien", "si", "no", "pero", "porque", "aunque", "donde", "cuando", "hoy",
            "ayer", "tambien", "nada", "algo", "todo", "mucho", "poco", "realmente", "bueno", "buena",
            "malo", "mala", "capaz", "incapaz", "inseguro", "insegura", "timido", "timida", "fuerte",
            "debil", "ocupado", "ocupada", "abrumado", "abrumada", "saturado", "saturada", "jefe",
            "supervisor", "gerente", "compañero", "companero", "persona", "alguien", "nadie"));

    private static final Set<String> STOPWORDS = new HashSet<>(Arrays.asList(
            "que", "como", "para", "pero", "porque", "por", "con", "sin", "una", "uno", "unos", "unas",
            "los", "las", "del", "al", "el", "la", "lo", "le", "les", "me", "mi", "mis", "te", "tu", "tus",
            "se", "si", "no", "yo", "es", "son", "esta", "estoy", "estas", "esto", "eso", "ese", "esa",
            "muy", "mas", "ya", "hay", "tengo", "tiene", "tienes", "hoy", "ayer", "cuando", "donde",
            "todo", "toda", "todos", "nada", "algo", "puedo", "quiero", "hace", "hacer", "siento",
            "sobre", "entre", "desde", "hasta", "cada", "otra", "otro", "tambien", "solo", "bien", "mal",
            "eres", "soy", "fue", "ser", "estar", "sea", "asi", "entonces", "pues", "bueno", "hola"));

    private final Random random;
    private final boolean adminMode;
    private final TimeProvider clock;

    // Memoria duradera e historial multi-sesión de la cuenta activa
    private AccountMemory memory;

    // Estado de corto plazo (hilo actual)
    private String lastTopicId;
    private int lastTipIndex = -1;
    private int topicTurns;
    private Flow flow = Flow.NONE;
    private int flowStep;
    private final List<String> flowNotes = new ArrayList<>();
    private Flow pendingOffer = Flow.NONE;
    private boolean pendingFeelingCheck;
    private boolean crisisMode;
    private int fallbackIndex;
    private String lastOpening = "";
    private String lastAssistantText = "";
    private String openQuestionTopic = "";
    private final Map<String, Set<Integer>> usedTips = new HashMap<>();
    private final Map<String, Integer> questionCursor = new HashMap<>();
    private final Map<String, Integer> listenCursor = new HashMap<>();
    private final Set<String> offeredFlowTopics = new HashSet<>();

    public WellnessConversationEngine() {
        this(new Random(), false, System::currentTimeMillis);
    }

    public WellnessConversationEngine(boolean adminMode) {
        this(new Random(), adminMode, System::currentTimeMillis);
    }

    public WellnessConversationEngine(Random random) {
        this(random, false, System::currentTimeMillis);
    }

    public WellnessConversationEngine(Random random, boolean adminMode) {
        this(random, adminMode, System::currentTimeMillis);
    }

    public WellnessConversationEngine(Random random, boolean adminMode, TimeProvider clock) {
        this.random = random == null ? new Random() : random;
        this.adminMode = adminMode;
        this.clock = clock == null ? System::currentTimeMillis : clock;
        this.memory = new AccountMemory();
    }

    // ---------------------------------------------------------------------
    // Gestión de memoria duradera y sesiones
    // ---------------------------------------------------------------------

    public AccountMemory getAccountMemory() {
        return memory;
    }

    public void attachAccountMemory(@Nullable AccountMemory accountMemory) {
        this.memory = accountMemory == null ? new AccountMemory() : accountMemory;
        syncShortTermFromActiveSession();
    }

    public String exportMemory() {
        return WellnessMemoryModel.toJson(memory);
    }

    public void importMemory(@Nullable String data) {
        if (data == null || data.trim().isEmpty()) {
            this.memory = new AccountMemory();
            syncShortTermFromActiveSession();
            return;
        }
        String trimmed = data.trim();
        if (trimmed.startsWith("{")) {
            this.memory = WellnessMemoryModel.fromJson(trimmed);
            syncShortTermFromActiveSession();
            return;
        }
        // Compatibilidad con formato antiguo tabulado v1
        AccountMemory legacy = new AccountMemory();
        for (String line : trimmed.split("\n")) {
            String[] p = line.split("\t");
            try {
                if (p.length == 2 && "N".equals(p[0])) legacy.preferredName = p[1];
                else if (p.length == 2 && "S".equals(p[0]) && TOPICS.containsKey(p[1])) lastTopicId = p[1];
                else if (p.length == 3 && "T".equals(p[0])) {
                    legacy.tipScores.put(p[1], Math.max(-3, Math.min(6, Integer.parseInt(p[2]))));
                }
            } catch (NumberFormatException ignored) {}
        }
        this.memory = legacy;
    }

    private void syncShortTermFromActiveSession() {
        resetConversationState();
        ChatSession active = memory.findSession(memory.activeSessionId);
        if (active != null && active.lastTopicId != null && TOPICS.containsKey(active.lastTopicId)
                && !memory.isTopicDeleted(active.lastTopicId)) {
            lastTopicId = active.lastTopicId;
        }
    }

    /** Inicia una nueva sesión vacía conservando sesiones anteriores, nombre preferido y preferencias. */
    public ChatSession startNewSession() {
        resetConversationState();
        return memory.startNewSession(clock.nowMs());
    }

    /** Cambia a una sesión guardada existente para continuarla. */
    public boolean openSession(String sessionId) {
        ChatSession found = memory.findSession(sessionId);
        if (found == null) return false;
        memory.activeSessionId = found.sessionId;
        syncShortTermFromActiveSession();
        return true;
    }

    /** Reinicia el estado de corto plazo del hilo actual sin borrar la memoria duradera. */
    public void resetConversationState() {
        lastTopicId = null;
        lastTipIndex = -1;
        topicTurns = 0;
        resetFlow();
        pendingFeelingCheck = false;
        crisisMode = false;
        openQuestionTopic = "";
        usedTips.clear();
        offeredFlowTopics.clear();
    }

    public String getUserName() {
        return memory.preferredName == null ? "" : memory.preferredName;
    }

    @Nullable
    public String getLastTopicId() {
        return lastTopicId;
    }

    public ConversationStyle getConversationStyle() {
        return memory.style;
    }

    public boolean isRecommendationBlocked(String recKey) {
        return memory.blockedRecommendations.contains(recKey);
    }

    // ---------------------------------------------------------------------
    // Saludo y sugerencias
    // ---------------------------------------------------------------------

    public String welcomeMessage(@Nullable String accountDisplayName) {
        String name = !memory.preferredName.isEmpty()
                ? memory.preferredName
                : firstName(accountDisplayName);
        String hello = name.isEmpty() ? "Hola." : "Hola, " + name + ".";
        if (adminMode) {
            return hello + " Soy tu asistente de bienestar organizacional de SIGD.\n"
                    + "Podemos conversar sobre cómo acompañar al equipo, manejar sobrecarga, planificar talleres o revisar tendencias agregadas sin exponer respuestas privadas.\n"
                    + "Funciono de forma local en tu dispositivo. ¿Qué tema te gustaría revisar hoy?";
        }
        return hello + " Soy tu asistente de bienestar de SIGD.\n"
                + "Puedes escribirme con tus propias palabras sobre cómo te sientes, tu trabajo, tus estudios, tu descanso o simplemente conversar.\n"
                + "Tus mensajes se guardan solo en tu teléfono. No sustituyo a un profesional, pero estoy aquí para escucharte.";
    }

    public static List<SuggestedQuestion> starterSuggestions() {
        List<SuggestedQuestion> list = new ArrayList<>();
        list.add(new SuggestedQuestion("workload", "Me siento estresado por el trabajo"));
        list.add(new SuggestedQuestion("time", "¿Cómo organizar mejor mi tiempo?"));
        list.add(new SuggestedQuestion("rest", "Últimamente duermo mal"));
        list.add(new SuggestedQuestion("communication", "Solo quiero hablar un momento"));
        list.add(new SuggestedQuestion("activities", "¿Qué actividades de bienestar tengo disponibles?"));
        return Collections.unmodifiableList(list);
    }

    public static List<SuggestedQuestion> adminStarterSuggestions() {
        List<SuggestedQuestion> list = new ArrayList<>();
        list.add(new SuggestedQuestion("communication", "¿Cómo mejorar la comunicación del equipo?"));
        list.add(new SuggestedQuestion("workload", "¿Cómo acompañar a un colaborador sobrecargado?"));
        list.add(new SuggestedQuestion("activity", "¿Cómo organizar un taller de bienestar participativo?"));
        list.add(new SuggestedQuestion("rest", "¿Qué pausas activas podemos implementar?"));
        list.add(new SuggestedQuestion("trends", "¿Cómo interpretar tendencias de bienestar sin exponer privacidad?"));
        return Collections.unmodifiableList(list);
    }

    public List<SuggestedQuestion> resumeSuggestions() {
        if (pendingOffer != Flow.NONE) return yesNoChips();
        if (lastTopicId != null && TOPICS.containsKey(lastTopicId)) {
            return contextualChips(TOPICS.get(lastTopicId), memory.style == ConversationStyle.LISTEN_FIRST);
        }
        return adminMode ? adminStarterSuggestions() : starterSuggestions();
    }

    /** Resumen legible de la memoria duradera guardada para esta cuenta. */
    public String buildMemorySummary() {
        List<String> lines = new ArrayList<>();
        if (!memory.preferredName.isEmpty()) {
            lines.add("- Cómo prefieres que te llame: " + memory.preferredName + ".");
        }
        if (memory.style == ConversationStyle.LISTEN_FIRST) {
            lines.add("- Estilo preferido: prefieres que te escuche antes de dar consejos.");
        } else if (memory.style == ConversationStyle.ACTION_ORIENTED) {
            lines.add("- Estilo preferido: prefieres ideas prácticas y pasos concretos.");
        }
        if (!memory.blockedRecommendations.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String b : memory.blockedRecommendations) names.add(humanRecommendationLabel(b));
            lines.add("- Recomendaciones que pediste evitar: " + joinComma(names) + ".");
        }
        for (MemoryFact f : memory.activeFacts()) {
            lines.add("- " + f.content + (f.corrected ? " (actualizado)." : "."));
        }
        if (lines.isEmpty()) {
            return "Por ahora no tengo datos personales ni preferencias guardadas sobre ti. "
                    + "Si quieres que recuerde cómo llamarte o cómo prefieres conversar, solo dímelo.";
        }
        StringBuilder sb = new StringBuilder("Esto es lo que recuerdo de ti en esta cuenta:\n");
        for (String l : lines) sb.append(l).append('\n');
        sb.append("Puedes pedirme que corrija u olvide cualquiera de estos datos cuando quieras.");
        return sb.toString().trim();
    }

    // ---------------------------------------------------------------------
    // Retroalimentación explícita (botones Me sirvió / Otra idea)
    // ---------------------------------------------------------------------

    public Reply recordFeedback(boolean helpful) {
        long now = clock.nowMs();
        if (lastTopicId == null || lastTipIndex < 0) {
            Reply r = plainReply("Gracias por avisarme. ¿Sobre qué te gustaría conversar ahora?",
                    adminMode ? adminStarterSuggestions() : starterSuggestions(), false, lastTopicId);
            recordAssistantTurn(r, now);
            return r;
        }
        if (helpful) {
            adjustTipScore(lastTopicId, lastTipIndex, +1);
            Reply r = plainReply(pick(new String[]{
                    "Me alegra que esa idea te haya servido. La priorizaré cuando volvamos a hablar de esto.\n¿Quieres comentar algo más o cambiar de tema?",
                    "Qué bueno. Tendré en cuenta que ese enfoque te funciona.\n¿Cómo te sientes ahora con eso?"
            }), neutralFollowChips(), false, lastTopicId);
            recordAssistantTurn(r, now);
            return r;
        }
        adjustTipScore(lastTopicId, lastTipIndex, -1);
        Topic t = TOPICS.get(lastTopicId);
        if (t != null) {
            Reply r = deliverAdviceForTopic(t,
                    "Gracias por decírmelo. Probemos con otro enfoque distinto:", null);
            recordAssistantTurn(r, now);
            return r;
        }
        Reply r = plainReply("Entendido. ¿Prefieres que solo te escuche o que probemos otra idea?",
                neutralFollowChips(), false, lastTopicId);
        recordAssistantTurn(r, now);
        return r;
    }

    // ---------------------------------------------------------------------
    // Punto de entrada principal con intención priorizada
    // ---------------------------------------------------------------------

    public Reply respond(@Nullable String rawInput) {
        long now = clock.nowMs();
        String input = rawInput == null ? "" : rawInput.trim();
        String norm = normalize(input);
        String padded = pad(norm);
        Set<String> tokens = tokens(norm);

        if (input.isEmpty()) {
            return plainReply("Aquí estoy. Escríbeme cuando quieras.", resumeSuggestions(), false, lastTopicId);
        }

        ChatSession session = memory.getOrCreateActiveSession(now);
        Reply r = processInput(input, norm, padded, tokens, now, session);

        // Registrar turno real en la sesión activa (salvo consulta de actividades que completa la Activity)
        if (!r.activitiesQuery && !r.clearHistoryRequested) {
            String storedTopic = (r.topicId != null && TOPICS.containsKey(r.topicId)) ? r.topicId : "";
            recordUserTurn(session, input, storedTopic, now);
            recordAssistantTurn(r, now);
        }
        return r;
    }

    private Reply processInput(String input, String norm, String padded, Set<String> tokens,
                               long now, ChatSession session) {

        // =================================================================
        // PRIORIDAD 1: SEGURIDAD / CRISIS REAL (nunca desactivable por preferencias)
        // =================================================================
        if (isRealCrisis(norm, padded, tokens)) {
            resetFlow();
            crisisMode = true;
            lastTopicId = "crisis";
            return plainReply(crisisMessage(), crisisChips(), true, "crisis");
        }
        boolean urgentCue = isUrgentNonSelfHarmCue(norm, padded);

        if (crisisMode && "crisis".equals(lastTopicId)) {
            crisisMode = false;
            boolean safe = hasAny(padded, tokens, "a salvo", "estoy bien", "=si", "tranquil", "mejor")
                    && !hasAny(padded, tokens, "no estoy", "no se", "peligro", "no puedo");
            if (!safe && hasAny(padded, tokens, "=no", "no estoy", "no se", "peligro", "=ayuda")) {
                crisisMode = true;
                lastTopicId = "crisis";
                return plainReply("Gracias por decírmelo con sinceridad. Por favor, llama ahora a la Línea 113 (opción 5) "
                        + "o al SAMU 106, o pide a alguien cercano que te acompañe a urgencias.\n"
                        + "¿Hay alguien de confianza a quien puedas llamar en este momento?", crisisChips(), true, "crisis");
            }
            lastTopicId = "tristeza";
            return plainReply("Me alegra que estés a salvo. Gracias por avisarme.\n"
                    + "Si quieres, podemos seguir conversando con calma. También recuerda que la Línea 113 (opción 5) ofrece orientación gratuita en salud mental.\n"
                    + "¿Qué es lo que más te pesa hoy?", listenFollowChips(), false, "tristeza");
        }

        // =================================================================
        // PRIORIDAD 2: IDENTIDAD, PRESENTACIÓN Y NOMBRE PREFERIDO
        // (Resuelve "Soy Jair", "Mi nombre es Jair solo Jair", "No soy Carlos, llámame Jair"
        //  ANTES de cualquier clasificador de emociones/temas.)
        // =================================================================
        IdentityParse identity = parseIdentityIntent(input, norm, padded, tokens);
        if (identity != null) {
            boolean changedExisting = !memory.preferredName.isEmpty()
                    && !memory.preferredName.equalsIgnoreCase(identity.name);
            memory.preferredName = identity.name;
            pendingOffer = Flow.NONE;

            // Si además trae una emoción o tema real en el resto del mensaje (ej. "Soy Jair y me siento solo")
            String rem = identity.remainder.trim();
            if (!rem.isEmpty() && !isIntroFiller(rem)) {
                String remNorm = normalize(rem);
                String remPadded = pad(remNorm);
                Set<String> remTokens = tokens(remNorm);
                List<Topic> remTopics = detectTopTopics(remPadded, remTokens);
                if (!remTopics.isEmpty()) {
                    Topic primary = remTopics.get(0);
                    Topic secondary = remTopics.size() > 1 ? remTopics.get(1) : null;
                    String introPrefix = (identity.isCorrection || changedExisting)
                            ? "Entendido, te llamaré " + identity.name + "."
                            : "Mucho gusto, " + identity.name + ".";
                    Reply topicReply = buildTopicResponse(primary, rem, remNorm, remPadded, remTokens,
                            false, introPrefix, secondary, now);
                    return urgentCue ? withUrgent(topicReply) : topicReply;
                }
            }

            // Presentación o corrección pura: confirmar de forma natural y DETENER clasificación emocional
            String msg;
            if (identity.isCorrection || changedExisting) {
                msg = "Entendido, te llamaré " + identity.name + ". ¿En qué te gustaría que te acompañe hoy?";
            } else if (identity.isShortClarification) {
                msg = "Entendido, te llamaré " + identity.name + ". ¿Cómo prefieres que te acompañe hoy?";
            } else {
                msg = "Mucho gusto, " + identity.name + ". ¿Cómo prefieres que te acompañe hoy?";
            }
            return plainReply(msg, adminMode ? adminStarterSuggestions() : neutralStarterChips(), false, "identity");
        }

        // =================================================================
        // PRIORIDAD 3: CONSULTAS DE MEMORIA, HISTORIAL REAL, OLVIDO Y BORRADO
        // =================================================================

        // 3a. "¿Cómo me llamo?"
        if (isNameRecallQuery(padded)) {
            if (!memory.preferredName.isEmpty()) {
                return plainReply("Me dijiste que prefieres que te llame " + memory.preferredName + ". ¿Quieres cambiarlo?",
                        neutralFollowChips(), false, "identity");
            }
            return plainReply("Todavía no me has dicho cómo prefieres que te llame. Si quieres, dime tu nombre y lo recordaré en esta cuenta.",
                    neutralStarterChips(), false, "identity");
        }

        // 3b. "¿Qué recuerdas de mí?"
        if (isMemorySummaryQuery(padded)) {
            return plainReply(buildMemorySummary(), neutralFollowChips(), false, "memory");
        }

        // 3c. "Borra mi historial"
        if (isClearHistoryCommand(padded)) {
            memory.sessions.clear();
            memory.activeSessionId = "";
            resetConversationState();
            return new Reply("Listo, borré el historial de conversaciones de esta cuenta. "
                    + "Si quieres empezar una nueva charla, aquí estoy.",
                    adminMode ? adminStarterSuggestions() : starterSuggestions(),
                    false, false, "memory", false, true);
        }

        // 3d. "Olvida esa preferencia" / "Olvida lo que te dije de ..." / "Olvida todo lo aprendido"
        Reply forgetReply = handleForgetIntent(input, norm, padded, tokens, now);
        if (forgetReply != null) return forgetReply;

        // 3e. "¿Qué hablamos ayer?" (fechas reales del reloj)
        if (isYesterdayQuery(padded)) {
            return answerYesterdayHistory(now);
        }

        // 3f. "¿Recuerdas cuándo estudio?" / "¿Recuerdas lo que te conté de ...?"
        Reply recallReply = handleSpecificRecallQuery(norm, padded, tokens, input);
        if (recallReply != null) return recallReply;

        // 3g. "Eso me pasó otra vez" / "Volvió a pasar" / "Lo de ayer"
        if (isAnaphoraRepeatQuery(padded, tokens)) {
            return handleRepeatReference(session, now);
        }

        // =================================================================
        // PRIORIDAD 4: PREFERENCIAS DE CONVERSACIÓN, EXCLUSIONES, HECHOS Y CORRECCIONES
        // =================================================================

        // 4a. Corrección de interpretación ("no era eso", "no me entendiste")
        if (isMisunderstandingCorrection(padded, tokens)) {
            pendingOffer = Flow.NONE;
            lastTipIndex = -1;
            return plainReply("Disculpa, lo entendí por otro lado. ¿Me cuentas en una frase a qué te referías o qué tipo de apoyo prefieres ahora?",
                    listenFollowChips(), false, lastTopicId);
        }

        // 4b. Preferencias de estilo ("prefiero que me escuches antes de dar consejos", "no quiero consejos, solo hablar")
        Reply prefReply = handlePreferenceIntent(norm, padded, tokens);
        if (prefReply != null) return prefReply;

        // 4c. Declaración o corrección de hechos útiles ("Estudio por las tardes", "No, estudio por las mañanas")
        Reply factReply = handleFactStatementOrCorrection(input, norm, padded, tokens, now);
        if (factReply != null) return factReply;

        // 4d. Aclaración explícita de vocabulario ("cuando digo X me refiero a Y")
        Reply aliasReply = handleExplicitAliasClarification(norm, padded);
        if (aliasReply != null) return aliasReply;

        // =================================================================
        // PRIORIDAD 5: FLUJO DE EJERCICIO GUIADO ACTIVO Y PROPUESTAS PENDIENTES
        // =================================================================
        if (pendingFeelingCheck) {
            pendingFeelingCheck = false;
            if (hasAny(padded, tokens, "mejor", "tranquil", "relaj", "bien", "calm", "alivi")) {
                return plainReply("Qué bueno leer eso. Puedes repetir ese ejercicio cuando lo necesites.\n¿Quieres seguir conversando sobre lo que te tenía así?",
                        neutralFollowChips(), false, lastTopicId);
            }
            if (!isRecommendationBlocked("grounding")) {
                pendingOffer = Flow.GROUNDING;
                return plainReply("Es normal que un solo ejercicio no alcance. Si quieres, podemos probar una técnica breve de anclaje (5-4-3-2-1). ¿Te gustaría intentarlo?",
                        yesNoChips(), false, lastTopicId);
            }
            return plainReply("Está bien, a veces solo ayuda seguir conversando con calma. ¿Qué es lo que más te pesa ahora?",
                    listenFollowChips(), false, lastTopicId);
        }

        if (flow != Flow.NONE) {
            if (hasAny(padded, tokens, "cancelar", "=salir", "dejemos", "otra cosa", "ya no quiero", "detener", "=parar")) {
                resetFlow();
                return plainReply("Listo, lo dejamos aquí. ¿De qué prefieres hablar ahora?",
                        neutralFollowChips(), false, lastTopicId);
            }
            return continueFlow(input, norm);
        }

        if (pendingOffer != Flow.NONE && tokens.size() <= 7) {
            Flow offer = pendingOffer;
            if (isYes(padded, tokens)) {
                pendingOffer = Flow.NONE;
                return startFlow(offer);
            }
            if (isNo(padded, tokens)) {
                pendingOffer = Flow.NONE;
                return plainReply("Está bien, no hacemos el ejercicio. Podemos seguir conversando a tu ritmo. ¿Qué más te gustaría contarme?",
                        listenFollowChips(), false, lastTopicId);
            }
        }
        pendingOffer = Flow.NONE;

        // Pedidos directos de ejercicios guiados (respetando exclusiones)
        if (hasAny(padded, tokens, "ejercicio de respiracion", "hagamos la respiracion", "quiero respirar")) {
            return startFlow(Flow.BREATHING);
        }
        if (hasAny(padded, tokens, "ejercicio de anclaje", "tecnica 5 4 3", "5-4-3-2-1")) {
            return startFlow(Flow.GROUNDING);
        }
        if (hasAny(padded, tokens, "ordenar mis tareas", "ordenar mis pendientes", "ordenemos mis")) {
            return startFlow(Flow.PRIORITIZE);
        }
        if (hasAny(padded, tokens, "ordenar mis ideas", "pensar paso a paso", "resolver un problema")) {
            return startFlow(Flow.PROBLEM);
        }

        // Retroalimentación escrita en texto
        if (lastTopicId != null && lastTipIndex >= 0 && isHelpful(padded)) {
            return recordFeedbackInternal(true);
        }
        if (lastTopicId != null && lastTipIndex >= 0 && isUnhelpful(padded)) {
            return recordFeedbackInternal(false);
        }

        // Pedido explícito de consejo / otra idea ("Dame una idea", "Otra idea", "Dame un consejo")
        if (isExplicitAdviceRequest(padded, tokens)) {
            String targetTopic = (lastTopicId != null && TOPICS.containsKey(lastTopicId))
                    ? lastTopicId
                    : memory.findLastSubstantiveTopic(session.sessionId);
            if (targetTopic != null && TOPICS.containsKey(targetTopic)) {
                return deliverAdviceForTopic(TOPICS.get(targetTopic), null, null);
            }
            return plainReply("Con gusto te doy una idea práctica. ¿Sobre qué tema te gustaría que la pensemos: trabajo, tiempo, descanso, estudios o algo personal?",
                    adminMode ? adminStarterSuggestions() : starterSuggestions(), false, null);
        }

        // Respuestas cortas "sí" / "no" SIN propuesta pendiente -> coherente, sin chips imposibles
        if (tokens.size() <= 3 && isYes(padded, tokens)) {
            if (lastTopicId != null && TOPICS.containsKey(lastTopicId)) {
                return plainReply("Te escucho. Cuéntame un poco más sobre " + humanTopicLabel(lastTopicId) + ".",
                        contextualChips(TOPICS.get(lastTopicId), true), false, lastTopicId);
            }
            return plainReply("Perfecto, te escucho. ¿Qué te gustaría contarme?",
                    neutralStarterChips(), false, lastTopicId);
        }
        if (tokens.size() <= 3 && isNo(padded, tokens)) {
            return plainReply("De acuerdo, sin problema. Si quieres cambiar de tema o simplemente hablar de otra cosa, dime.",
                    neutralStarterChips(), false, lastTopicId);
        }

        // =================================================================
        // PRIORIDAD 6: CONVERSACIÓN SOCIAL Y NEUTRA (ANTES de temas emocionales)
        // =================================================================
        Reply social = socialReply(padded, tokens);
        if (social != null) return social;

        // =================================================================
        // PRIORIDAD 7: CONSULTA REAL DE ACTIVIDADES PUBLICADAS (Colaborador)
        // =================================================================
        if (!adminMode && isActivitiesQuery(norm)) {
            lastTopicId = "activities";
            return new Reply("", Collections.emptyList(), urgentCue, true, "activities", false, false);
        }

        // =================================================================
        // PRIORIDAD 8: CLASIFICACIÓN TEMÁTICA DE BIENESTAR Y CONTINUIDAD
        // =================================================================
        List<Topic> matched = detectTopTopics(padded, tokens);
        if (!matched.isEmpty()) {
            Topic primary = matched.get(0);
            Topic secondary = matched.size() > 1 ? matched.get(1) : null;
            Reply r = buildTopicResponse(primary, input, norm, padded, tokens,
                    primary.id.equals(lastTopicId), null, secondary, now);
            return urgentCue ? withUrgent(r) : r;
        }

        // Continuación natural dentro del tema actual si el usuario amplió el relato
        if (lastTopicId != null && TOPICS.containsKey(lastTopicId) && topicTurns < 4 && tokens.size() >= 3) {
            Topic current = TOPICS.get(lastTopicId);
            Reply r = buildTopicResponse(current, input, norm, padded, tokens, true,
                    "Gracias por contarme ese detalle.", null, now);
            return urgentCue ? withUrgent(r) : r;
        }

        // Mensaje neutro, ambiguo o fuera de alcance: pregunta sencilla SIN atribuir emociones
        Reply fallback = neutralFallbackReply(input, norm, tokens);
        return urgentCue ? withUrgent(fallback) : fallback;
    }

    // ---------------------------------------------------------------------
    // Detección de identidad y nombre preferido (Prioridad 2)
    // ---------------------------------------------------------------------

    @Nullable
    private IdentityParse parseIdentityIntent(String input, String norm, String padded, Set<String> tokens) {
        // 1. Corrección explícita: "no soy Carlos, llámame Jair" / "no me llamo Carlos, soy Jair"
        Pattern corrPat = Pattern.compile(
                "(?i)(?:no\\s+(?:soy|me\\s+llamo)\\s+[\\p{L}]+\\s*[,;.]?\\s*(?:sino\\s+)?)?(?:ll[aá]mame|dime|prefiero\\s+que\\s+me\\s+(?:llames|digas)|prefiero\\s+ser|soy|me\\s+llamo|mi\\s+nombre\\s+es)\\s+(.+)");
        boolean explicitCorrection = padded.contains(" no soy ") || padded.contains(" no me llamo ")
                || padded.contains(" llamame ") || padded.contains(" dime ") || padded.contains(" prefiero ");

        // 2. Forma corta explícita: "solo Jair", "Jair nomás", "prefiero Jair"
        if (tokens.size() <= 4) {
            Matcher shortSolo = Pattern.compile("(?i)^(?:solo|solamente|prefiero)\\s+([\\p{L}]{2,20})(?:\\s+([\\p{L}]{2,20}))?[.,!¡?¿]*$").matcher(input.trim());
            if (shortSolo.matches()) {
                String cand = buildCleanName(shortSolo.group(1), shortSolo.group(2));
                if (!cand.isEmpty()) return new IdentityParse(cand, false, true, "");
            }
            Matcher nomas = Pattern.compile("(?i)^([\\p{L}]{2,20})(?:\\s+([\\p{L}]{2,20}))?\\s+(?:nom[aá]s|no\\s+m[aá]s)[.,!¡?¿]*$").matcher(input.trim());
            if (nomas.matches()) {
                String cand = buildCleanName(nomas.group(1), nomas.group(2));
                if (!cand.isEmpty()) return new IdentityParse(cand, false, true, "");
            }
        }

        // 3. Patrones principales: "soy Jair", "me llamo Jair", "mi nombre es Jair solo Jair", "solo quiero que me llames Jair"
        String work = input.trim();
        // Quitar prefijo cortés neutro: "hola,", "buenas,", "solo quiero que me llames..."
        work = work.replaceFirst("(?i)^(?:hola|buenas|buenos\\s+d[ií]as|buenas\\s+tardes|buenas\\s+noches)[,\\s!¡.-]+", "");
        work = work.replaceFirst("(?i)^(?:solo\\s+quiero\\s+que\\s+me\\s+(?:llames|digas))\\s+", "llámame ");

        Matcher m = corrPat.matcher(work);
        if (!m.find()) return null;

        String afterTrigger = m.group(1) == null ? "" : m.group(1).trim();
        if (afterTrigger.isEmpty()) return null;

        // Separar si viene una cláusula de emoción o tema después ("y me siento solo", "pero hoy estoy cansado")
        String nameSegment = afterTrigger;
        String remainder = "";
        Matcher splitConj = Pattern.compile("(?i)\\s+(y\\s+|pero\\s+|aunque\\s+|porque\\s+)(.+)").matcher(afterTrigger);
        if (splitConj.find()) {
            nameSegment = afterTrigger.substring(0, splitConj.start()).trim();
            remainder = splitConj.group(2).trim();
        }

        boolean shortClarification = normalize(nameSegment).contains("solo")
                || normalize(nameSegment).contains("nomas")
                || normalize(nameSegment).contains("no mas");

        // Limpiar "Jair solo Jair", "Jair, solo Jair", "Jair nomás"
        String cleanedSegment = nameSegment.replaceAll("(?i)[,;.]?\\s*(?:solo|solamente|nom[aá]s|no\\s+m[aá]s)\\b.*$", "").trim();
        if (cleanedSegment.isEmpty()) {
            cleanedSegment = nameSegment.replaceAll("(?i)^(?:solo|solamente)\\s+", "").trim();
        }

        String[] words = cleanedSegment.replaceAll("[^\\p{L}\\s]", " ").trim().split("\\s+");
        if (words.length == 0 || words[0].isEmpty()) return null;

        String w1 = words[0];
        String w2 = (words.length >= 2 && words[1].length() >= 2 && !NON_NAME_WORDS.contains(normalize(words[1])))
                ? words[1] : null;
        // Evitar duplicado "Jair Jair"
        if (w2 != null && w2.equalsIgnoreCase(w1)) w2 = null;

        String name = buildCleanName(w1, w2);
        if (name.isEmpty()) return null;

        // Si sobran palabras significativas después del nombre (sin conjunción), evaluarlas como resto
        int consumed = w2 != null ? 2 : 1;
        if (remainder.isEmpty() && words.length > consumed) {
            StringBuilder restSb = new StringBuilder();
            for (int i = consumed; i < words.length; i++) {
                String wn = normalize(words[i]);
                if (!wn.equals(normalize(w1)) && !"solo".equals(wn) && !"nomas".equals(wn)) {
                    if (restSb.length() > 0) restSb.append(' ');
                    restSb.append(words[i]);
                }
            }
            remainder = restSb.toString().trim();
        }

        return new IdentityParse(name, explicitCorrection, shortClarification, remainder);
    }

    private static String buildCleanName(@Nullable String w1, @Nullable String w2) {
        if (w1 == null || w1.length() < 2 || w1.length() > 22) return "";
        if (!w1.matches("[\\p{L}]+")) return "";
        if (NON_NAME_WORDS.contains(normalize(w1))) return "";
        String c1 = capitalizeWord(w1);
        if (w2 != null && w2.length() >= 2 && w2.length() <= 22 && w2.matches("[\\p{L}]+")
                && !NON_NAME_WORDS.contains(normalize(w2))) {
            return c1 + " " + capitalizeWord(w2);
        }
        return c1;
    }

    private static String capitalizeWord(String w) {
        if (w.isEmpty()) return "";
        return w.substring(0, 1).toUpperCase(Locale.getDefault()) + w.substring(1).toLowerCase(Locale.getDefault());
    }

    private static boolean isIntroFiller(String text) {
        String n = normalize(text).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        return n.isEmpty() || n.equals("nada mas") || n.equals("mucho gusto")
                || n.equals("solo queria presentarme") || n.equals("solo vine a saludar")
                || n.equals("gracias") || n.equals("hola");
    }

    // ---------------------------------------------------------------------
    // Memoria, historial real, correcciones y olvido (Prioridad 3 y 4)
    // ---------------------------------------------------------------------

    private static boolean isNameRecallQuery(String padded) {
        return containsAny(padded, " como me llamo", " sabes mi nombre", " recuerdas mi nombre",
                " recuerdas como me llamo", " cual es mi nombre", " como te dije que me llamo");
    }

    private static boolean isMemorySummaryQuery(String padded) {
        return containsAny(padded, " que recuerdas de mi", " que sabes de mi",
                " que tienes guardado de mi", " que guardaste de mi", " que aprendiste de mi");
    }

    private static boolean isClearHistoryCommand(String padded) {
        return containsAny(padded, " borra mi historial", " borrar mi historial",
                " elimina mi historial", " eliminar mi historial", " limpia mi historial");
    }

    private static boolean isYesterdayQuery(String padded) {
        return containsAny(padded, " que hablamos ayer", " de que hablamos ayer",
                " que conversamos ayer", " recuerdas lo de ayer", " que te conte ayer", " que te dije ayer");
    }

    private static boolean isAnaphoraRepeatQuery(String padded, Set<String> tokens) {
        return tokens.size() <= 9 && containsAny(padded, " eso me paso otra vez", " me paso otra vez",
                " volvio a pasar", " me volvio a pasar", " otra vez lo mismo", " paso de nuevo", " lo de ayer volvio");
    }

    private static boolean isMisunderstandingCorrection(String padded, Set<String> tokens) {
        return tokens.size() <= 9 && containsAny(padded, " no era eso", " no me entendiste",
                " no hablo de eso", " eso no es lo que dije", " no quise decir eso", " te equivocaste", " nada que ver");
    }

    @Nullable
    private Reply handleForgetIntent(String input, String norm, String padded, Set<String> tokens, long now) {
        if (!containsAny(padded, " olvida ", " olvidar ", " olvidate ", " borra lo ", " elimina lo ", " quita esa preferencia")) {
            return null;
        }
        // 1. Olvidar todo lo aprendido
        if (containsAny(padded, " olvida todo", " borra todo lo aprendido", " olvida lo aprendido")) {
            memory.clearLearnedOnly();
            return plainReply("Listo, olvidé tu nombre preferido, tus preferencias y los datos guardados en esta cuenta. "
                    + "Las conversaciones anteriores siguen disponibles por si quieres revisarlas.",
                    adminMode ? adminStarterSuggestions() : starterSuggestions(), false, "memory");
        }
        // 2. Olvidar una preferencia ("olvida esa preferencia", "ya puedes recomendar respiración")
        if (containsAny(padded, " esa preferencia", " la preferencia", " preferencia de respiracion", " preferencia de escuchar")) {
            if (memory.lastPreferenceAction.startsWith("blocked:")) {
                String rec = memory.lastPreferenceAction.substring("blocked:".length());
                memory.blockedRecommendations.remove(rec);
                memory.lastPreferenceAction = "";
                return plainReply("Listo, quité esa restricción. Si en algún momento corresponde, podré volver a sugerir "
                        + humanRecommendationLabel(rec) + ".", neutralFollowChips(), false, "memory");
            }
            if (memory.lastPreferenceAction.startsWith("style:")) {
                memory.style = ConversationStyle.BALANCED;
                memory.lastPreferenceAction = "";
                return plainReply("Entendido, volví al estilo equilibrado (escuchar y ofrecer ideas cuando aporte valor).",
                        neutralFollowChips(), false, "memory");
            }
            if (!memory.blockedRecommendations.isEmpty()) {
                memory.blockedRecommendations.clear();
                return plainReply("Listo, restauré tus preferencias de recomendaciones.", neutralFollowChips(), false, "memory");
            }
            return plainReply("No tenía una preferencia pendiente por quitar, pero dime cómo prefieres conversar y lo ajusto.",
                    neutralFollowChips(), false, "memory");
        }
        // 3. Olvidar un dato específico ("olvida lo que te dije de mis estudios")
        String target = norm.replaceAll(".*(?:olvida|olvidar|borra|elimina)\\s+(?:lo\\s+que\\s+te\\s+dije\\s+(?:de|sobre)|lo\\s+de|sobre|de|mis?|el|la)\\s*", "").trim();
        if (target.isEmpty()) target = norm;
        List<MemoryFact> removed = memory.forgetFactsMatching(target, now);
        if (target.contains("respir") && memory.blockedRecommendations.remove("breathing")) {
            return plainReply("Listo, quité la restricción sobre ejercicios de respiración.", neutralFollowChips(), false, "memory");
        }
        if (target.contains("nombre") && !memory.preferredName.isEmpty()) {
            memory.preferredName = "";
            return plainReply("Listo, olvidé tu nombre preferido.", neutralFollowChips(), false, "memory");
        }
        if (!removed.isEmpty()) {
            // Si el tema activo era el olvidado, limpiar lastTopicId para no referenciarlo
            for (MemoryFact f : removed) {
                if (f.topic.equals(lastTopicId)) lastTopicId = null;
            }
            return plainReply("Listo, olvidé lo que me habías contado sobre " + target + ". Ya no aparecerá en lo que recuerdo de ti.",
                    neutralFollowChips(), false, "memory");
        }
        return plainReply("No encontré un recuerdo guardado sobre «" + target + "», pero puedes escribir «¿qué recuerdas de mí?» para ver la lista exacta.",
                neutralFollowChips(), false, "memory");
    }

    private Reply answerYesterdayHistory(long nowMs) {
        long yesterdayMs = nowMs - 86_400_000L;
        List<ChatMessage> yesterdayMsgs = memory.userMessagesOnCalendarDay(yesterdayMs);
        if (yesterdayMsgs.isEmpty()) {
            return plainReply("No tengo mensajes guardados de ayer en esta cuenta. Si quieres, cuéntame ahora qué pasó o qué tema te gustaría retomar.",
                    adminMode ? adminStarterSuggestions() : neutralStarterChips(), false, "memory");
        }
        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
        String dateStr = fmt.format(new Date(yesterdayMs));
        StringBuilder sb = new StringBuilder("Ayer (").append(dateStr).append(") me comentaste:\n");
        int shown = 0;
        for (int i = Math.max(0, yesterdayMsgs.size() - 4); i < yesterdayMsgs.size(); i++) {
            ChatMessage m = yesterdayMsgs.get(i);
            String snippet = m.text.length() > 95 ? m.text.substring(0, 92).trim() + "…" : m.text;
            sb.append("- «").append(snippet).append("»\n");
            shown++;
        }
        sb.append(shown > 0 ? "¿Quieres que retomemos alguno de esos temas hoy?" : "");
        return plainReply(sb.toString().trim(), neutralFollowChips(), false, "memory");
    }

    @Nullable
    private Reply handleSpecificRecallQuery(String norm, String padded, Set<String> tokens, String rawInput) {
        boolean asksRecall = containsAny(padded, " recuerdas ", " te acuerdas ", " que te dije ",
                " que te conte ", " cuando estudio", " en que horario estudio", " a que hora estudio");
        if (!asksRecall) return null;

        // 1. Consulta específica de estudios ("¿Recuerdas cuándo estudio?", "¿Recuerdas lo que te conté de mis estudios?")
        if (containsAny(padded, " estudi", " universidad", " clases", " horario")) {
            MemoryFact study = memory.facts.get("study_schedule");
            if (study != null && !study.deleted) {
                return plainReply("Sí, recuerdo que " + lowerFirst(study.content) + ". ¿Sigue siendo así o cambió?",
                        neutralFollowChips(), false, "estudios");
            }
            if (memory.isTopicDeleted("estudios")) {
                return plainReply("No tengo ese dato guardado sobre tus estudios porque me pediste olvidarlo. Si quieres, puedes contármelo de nuevo.",
                        neutralFollowChips(), false, "memory");
            }
            ChatMessage past = memory.findLatestUserMessageForTopic("estudios", rawInput);
            if (past != null) {
                return plainReply("En una conversación anterior me comentaste sobre tus estudios: «" + shorten(past.text, 90) + "». ¿Cómo va eso hoy?",
                        neutralFollowChips(), false, "estudios");
            }
            return plainReply("No tengo registrado cuándo ni qué me contaste sobre tus estudios. Si quieres decírmelo ahora, lo guardo.",
                    neutralFollowChips(), false, "memory");
        }

        // 2. Buscar coincidencia en hechos activos primero (respetando correcciones y borrados)
        for (MemoryFact f : memory.activeFacts()) {
            if (!f.topic.isEmpty() && norm.contains(normalize(f.topic))) {
                return plainReply("Sí, recuerdo que " + lowerFirst(f.content) + ".", neutralFollowChips(), false, f.topic);
            }
        }

        // 3. Buscar tema explícito en sesiones anteriores (respetando tombstones)
        List<Topic> topics = detectTopTopics(padded, tokens);
        if (!topics.isEmpty()) {
            Topic t = topics.get(0);
            if (memory.isTopicDeleted(t.id)) {
                return plainReply("No tengo recuerdos guardados sobre " + humanTopicLabel(t.id) + " porque me pediste olvidarlo.",
                        neutralFollowChips(), false, "memory");
            }
            ChatMessage past = memory.findLatestUserMessageForTopic(t.id, rawInput);
            if (past != null) {
                return plainReply("Recuerdo que me comentaste sobre " + humanTopicLabel(t.id) + ": «" + shorten(past.text, 90) + "». ¿Quieres retomarlo?",
                        contextualChips(t, true), false, t.id);
            }
            return plainReply("No tengo guardado ningún mensaje tuyo sobre " + humanTopicLabel(t.id) + ". Si quieres, cuéntamelo ahora.",
                    neutralFollowChips(), false, "memory");
        }

        return plainReply("No tengo ese recuerdo guardado todavía. Puedes escribir «¿qué recuerdas de mí?» para ver exactamente qué datos conservo.",
                neutralFollowChips(), false, "memory");
    }

    private Reply handleRepeatReference(ChatSession session, long now) {
        String topicId = (lastTopicId != null && TOPICS.containsKey(lastTopicId) && !memory.isTopicDeleted(lastTopicId))
                ? lastTopicId
                : memory.findLastSubstantiveTopic(session.sessionId);
        if (topicId == null || !TOPICS.containsKey(topicId)) {
            return plainReply("¿A qué situación te refieres? No tengo un tema previo guardado para saber qué ocurrió.",
                    neutralStarterChips(), false, null);
        }
        lastTopicId = topicId;
        Topic t = TOPICS.get(topicId);
        ChatMessage prev = memory.findLatestUserMessageForTopic(topicId, null);
        String ref = prev != null
                ? "Entiendo, ¿te refieres otra vez a " + humanTopicLabel(topicId) + " (como cuando me comentaste «" + shorten(prev.text, 65) + "»)?\nCuéntame qué pasó esta vez."
                : "Entiendo, volvamos a " + humanTopicLabel(topicId) + ". ¿Qué ocurrió esta vez?";
        return plainReply(ref, contextualChips(t, true), false, topicId);
    }

    @Nullable
    private Reply handlePreferenceIntent(String norm, String padded, Set<String> tokens) {
        // 1. Excluir un tipo de recomendación ("No me recomiendes ejercicios de respiración")
        if (containsAny(padded, " no me recomiend", " no quiero ejercicios", " no me ofrezcas", " sin ejercicios de", " deja de recomendar")) {
            if (containsAny(padded, " respir")) {
                memory.blockedRecommendations.add("breathing");
                memory.lastPreferenceAction = "blocked:breathing";
                if (pendingOffer == Flow.BREATHING) pendingOffer = Flow.NONE;
                return plainReply("Entendido, no volveré a sugerirte ejercicios de respiración. "
                        + "Si algún día quieres cambiar eso, solo dime «olvida esa preferencia».",
                        neutralFollowChips(), false, lastTopicId);
            }
            if (containsAny(padded, " anclaje", " 5-4-3", " 5 4 3")) {
                memory.blockedRecommendations.add("grounding");
                memory.lastPreferenceAction = "blocked:grounding";
                if (pendingOffer == Flow.GROUNDING) pendingOffer = Flow.NONE;
                return plainReply("Entendido, evitaré sugerir ejercicios de anclaje.",
                        neutralFollowChips(), false, lastTopicId);
            }
            if (containsAny(padded, " prioriz", " lista de tareas", " ordenar tareas")) {
                memory.blockedRecommendations.add("prioritize");
                memory.lastPreferenceAction = "blocked:prioritize";
                if (pendingOffer == Flow.PRIORITIZE) pendingOffer = Flow.NONE;
                return plainReply("Entendido, no te propondré el ejercicio guiado de listas de tareas.",
                        neutralFollowChips(), false, lastTopicId);
            }
        }

        // 2. Preferencia "escúchame antes de dar consejos" / "no quiero consejos, solo hablar"
        if (containsAny(padded, " no quiero consejos", " sin consejos", " solo quiero hablar",
                " solo hablar", " escuchame antes", " escuches antes", " prefiero que me escuches",
                " solo desahogarme", " no me des consejos", " solo escuchame")) {
            memory.style = ConversationStyle.LISTEN_FIRST;
            memory.lastPreferenceAction = "style:LISTEN_FIRST";
            pendingOffer = Flow.NONE;
            return plainReply("Entendido. Te escucho primero, sin darte listas ni consejos automáticos. "
                    + "Si en algún momento quieres una idea práctica, solo pídemela.\n¿Qué te gustaría contarme?",
                    listenFollowChips(), false, lastTopicId);
        }

        // 3. Preferencia "prefiero consejos prácticos"
        if (containsAny(padded, " prefiero consejos", " prefiero ideas practicas", " dame siempre consejos")) {
            memory.style = ConversationStyle.ACTION_ORIENTED;
            memory.lastPreferenceAction = "style:ACTION_ORIENTED";
            return plainReply("Perfecto, recordaré que prefieres pasos prácticos y concretos. ¿Con qué tema empezamos?",
                    adminMode ? adminStarterSuggestions() : starterSuggestions(), false, lastTopicId);
        }

        return null;
    }

    @Nullable
    private Reply handleFactStatementOrCorrection(String input, String norm, String padded,
                                                  Set<String> tokens, long now) {
        // Hecho / corrección de horario de estudio: "Estudio por las tardes", "No, estudio por las mañanas", "Estudio de noche"
        Matcher studyMat = Pattern.compile(
                "(?i)(?:no[,\\s]+|en\\s+realidad[,\\s]+|ahora[,\\s]+)?(?:yo\\s+)?estudi[oo]\\s+(?:por\\s+las?\\s+|en\\s+las?\\s+|de\\s+)(ma[nñ]anas?|tardes?|noches?)")
                .matcher(input);
        if (studyMat.find()) {
            String rawPeriod = normalize(studyMat.group(1));
            String periodLabel = rawPeriod.startsWith("manan") ? "por las mañanas"
                    : (rawPeriod.startsWith("tard") ? "por las tardes" : "por las noches");
            boolean isCorr = padded.startsWith(" no ") || padded.contains(" en realidad ") || padded.contains(" ya no ");
            MemoryFact existing = memory.facts.get("study_schedule");
            boolean updated = isCorr || (existing != null && !existing.deleted);
            memory.upsertFact("study_schedule", "STUDY_SCHEDULE", "estudios",
                    "Estudias " + periodLabel, shorten(input, 90), now, updated);
            lastTopicId = "estudios";
            String replyText = updated
                    ? "Entendido, actualicé ese dato: estudias " + periodLabel + ". ¿Cómo estás llevando ese horario con tu jornada?"
                    : "Anotado: estudias " + periodLabel + ". ¿Cómo te organizas entre el trabajo y tus clases?";
            return plainReply(replyText, contextualChips(TOPICS.get("estudios"), true), false, "estudios");
        }

        // Turno laboral declarado: "Trabajo en el turno mañana/tarde"
        Matcher shiftMat = Pattern.compile(
                "(?i)(?:no[,\\s]+|en\\s+realidad[,\\s]+)?(?:yo\\s+)?trabajo\\s+(?:en\\s+(?:el\\s+)?turno\\s+|por\\s+las?\\s+|en\\s+las?\\s+)(ma[nñ]anas?|tardes?|noches?)")
                .matcher(input);
        if (shiftMat.find()) {
            String rawPeriod = normalize(shiftMat.group(1));
            String periodLabel = rawPeriod.startsWith("manan") ? "en el turno mañana"
                    : (rawPeriod.startsWith("tard") ? "en el turno tarde" : "en turno noche");
            boolean updated = memory.facts.containsKey("work_shift") || padded.startsWith(" no ");
            memory.upsertFact("work_shift", "WORK_SCHEDULE", "trabajo",
                    "Trabajas " + periodLabel, shorten(input, 90), now, updated);
            String replyText = updated
                    ? "Entendido, actualicé tu horario: trabajas " + periodLabel + "."
                    : "Anotado, trabajas " + periodLabel + ". Lo tendré en cuenta para nuestras charlas.";
            return plainReply(replyText, neutralFollowChips(), false, lastTopicId);
        }

        // Petición explícita de recordar un dato: "Recuerda que ..."
        Matcher remMat = Pattern.compile("(?i)^(?:recuerda|anota|guarda)\\s+que\\s+(.+)$").matcher(input.trim());
        if (remMat.find()) {
            String content = remMat.group(1).trim().replaceAll("[.]+$", "");
            if (content.length() >= 4 && content.length() <= 140) {
                List<Topic> rel = detectTopTopics(pad(normalize(content)), tokens(normalize(content)));
                String topic = rel.isEmpty() ? "general" : rel.get(0).id;
                String id = "fact_" + topic + "_" + Math.abs(normalize(content).hashCode() % 1000);
                memory.upsertFact(id, "PERSONAL_FACT", topic,
                        capitalizeFirst(content), shorten(input, 90), now, false);
                return plainReply("Listo, recordaré que " + lowerFirst(content) + ". Puedes pedirme que lo olvide cuando quieras.",
                        neutralFollowChips(), false, lastTopicId);
            }
        }
        return null;
    }

    @Nullable
    private Reply handleExplicitAliasClarification(String norm, String padded) {
        Matcher m = Pattern.compile("cuando\\s+digo\\s+([a-z0-9]+)\\s+(?:me\\s+refiero\\s+a|hablo\\s+de|significa)\\s+([a-z0-9 ]+)")
                .matcher(norm);
        if (!m.find()) return null;
        String alias = m.group(1).trim();
        String targetText = m.group(2).trim();
        if (alias.length() < 4 || STOPWORDS.contains(alias) || NON_NAME_WORDS.contains(alias)) return null;
        List<Topic> matched = detectTopTopics(pad(targetText), tokens(targetText));
        if (matched.isEmpty()) return null;
        String topicId = matched.get(0).id;
        Map<String, Integer> map = memory.learnedAliases.get(alias);
        if (map == null) {
            map = new HashMap<>();
            memory.learnedAliases.put(alias, map);
        }
        map.put(topicId, 2);
        return plainReply("Entendido, recordaré que cuando uses «" + alias + "» te refieres a " + humanTopicLabel(topicId) + ".",
                neutralFollowChips(), false, topicId);
    }

    // ---------------------------------------------------------------------
    // Respuestas por tema con ritmo conversacional natural
    // ---------------------------------------------------------------------

    private Reply buildTopicResponse(Topic topic, String input, String norm, String padded, Set<String> tokens,
                                     boolean continuing, @Nullable String customPrefix,
                                     @Nullable Topic secondary, long now) {
        boolean newTopic = !topic.id.equals(lastTopicId);
        if (newTopic) topicTurns = 0;
        lastTopicId = topic.id;
        topicTurns++;

        boolean userAskedForTips = asksHowOrAdvice(norm, padded);
        boolean shouldListenOnly = memory.style == ConversationStyle.LISTEN_FIRST && !userAskedForTips;
        boolean shouldListenFirst = !adminMode && !userAskedForTips && newTopic && memory.style == ConversationStyle.BALANCED;

        if (shouldListenOnly || shouldListenFirst) {
            lastTipIndex = -1;
            StringBuilder sb = new StringBuilder();
            if (customPrefix != null && !customPrefix.isEmpty()) {
                sb.append(customPrefix).append(' ');
            } else if (!memory.preferredName.isEmpty() && newTopic && random.nextInt(4) == 0) {
                sb.append(memory.preferredName).append(", ");
            }
            String listen = nextListenReply(topic);
            sb.append(customPrefix != null ? listen : (sb.length() > 0 ? lowerFirst(listen) : listen));
            if (secondary != null && !secondary.id.equals(topic.id)) {
                sb.append("\nTambién noté que mencionas ").append(humanTopicLabel(secondary.id))
                        .append("; si quieres lo vemos luego.");
            }
            return plainReply(sb.toString().trim(), contextualChips(topic, true), false, topic.id);
        }

        // Dar 1-2 pasos concretos (porque los pidió, eligió estilo práctico o ya estamos profundizando)
        return deliverAdviceForTopic(topic, customPrefix, secondary);
    }

    private Reply deliverAdviceForTopic(Topic topic, @Nullable String customPrefix, @Nullable Topic secondary) {
        int tipIdx = chooseTip(topic);
        lastTipIndex = tipIdx;

        StringBuilder sb = new StringBuilder();
        if (customPrefix != null && !customPrefix.isEmpty()) {
            sb.append(customPrefix).append('\n');
        } else {
            sb.append(pickOpening(topic.openings)).append('\n');
        }
        sb.append(topic.tips[tipIdx]).append('\n');

        if (secondary != null && !secondary.id.equals(topic.id)) {
            sb.append("También veo relación con ").append(humanTopicLabel(secondary.id))
                    .append("; podemos revisarlo después si te ayuda.\n");
        }

        // Proponer ejercicio guiado SOLO si no está bloqueado, no es modo escuchar y no se ofreció ya
        if (!adminMode && topic.offer != Flow.NONE
                && !isFlowBlocked(topic.offer)
                && memory.style != ConversationStyle.LISTEN_FIRST
                && !offeredFlowTopics.contains(topic.id)) {
            offeredFlowTopics.add(topic.id);
            pendingOffer = topic.offer;
            sb.append(offerText(topic.offer));
            return new Reply(sb.toString().trim(), yesNoChips(), false, false, topic.id, true, false);
        }

        sb.append(nextQuestion(topic));
        return new Reply(sb.toString().trim(), contextualChips(topic, false), false, false, topic.id, true, false);
    }

    private Reply recordFeedbackInternal(boolean helpful) {
        if (helpful) {
            adjustTipScore(lastTopicId, lastTipIndex, +1);
            return plainReply("Me alegra que te sirva. Lo tendré en cuenta para futuras conversaciones. ¿Seguimos con algo más?",
                    neutralFollowChips(), false, lastTopicId);
        }
        adjustTipScore(lastTopicId, lastTipIndex, -1);
        Topic t = TOPICS.get(lastTopicId);
        if (t != null) {
            return deliverAdviceForTopic(t, "Gracias por decírmelo. Probemos otro enfoque:", null);
        }
        return plainReply("Gracias por avisarme. ¿Prefieres que solo te escuche o que probemos otra idea?",
                listenFollowChips(), false, lastTopicId);
    }

    private int chooseTip(Topic topic) {
        Set<Integer> used = usedTips.get(topic.id);
        if (used == null) {
            used = new HashSet<>();
            usedTips.put(topic.id, used);
        }
        List<Integer> allowed = new ArrayList<>();
        for (int i = 0; i < topic.tips.length; i++) {
            if (isRecommendationBlocked("breathing") && normalize(topic.tips[i]).contains("respir")) {
                continue;
            }
            allowed.add(i);
        }
        if (allowed.isEmpty()) {
            for (int i = 0; i < topic.tips.length; i++) allowed.add(i);
        }

        boolean allUsed = true;
        for (int idx : allowed) {
            if (!used.contains(idx)) {
                allUsed = false;
                break;
            }
        }
        if (allUsed) {
            used.clear();
            if (lastTipIndex >= 0 && allowed.size() > 1) used.add(lastTipIndex);
        }

        int best = allowed.get(0);
        int bestScore = Integer.MIN_VALUE;
        for (int idx : allowed) {
            if (used.contains(idx)) continue;
            int score = memory.tipScores.containsKey(topic.id + "#" + idx)
                    ? memory.tipScores.get(topic.id + "#" + idx) : 0;
            if (score > bestScore) {
                bestScore = score;
                best = idx;
            }
        }
        used.add(best);
        return best;
    }

    private void adjustTipScore(String topicId, int idx, int delta) {
        String key = topicId + "#" + idx;
        int cur = memory.tipScores.containsKey(key) ? memory.tipScores.get(key) : 0;
        memory.tipScores.put(key, Math.max(-3, Math.min(6, cur + delta)));
    }

    private String nextQuestion(Topic topic) {
        int c = questionCursor.containsKey(topic.id) ? questionCursor.get(topic.id) : 0;
        questionCursor.put(topic.id, c + 1);
        return topic.questions[c % topic.questions.length];
    }

    private String nextListenReply(Topic topic) {
        int c = listenCursor.containsKey(topic.id) ? listenCursor.get(topic.id) : 0;
        listenCursor.put(topic.id, c + 1);
        return topic.listenReplies[c % topic.listenReplies.length];
    }

    // ---------------------------------------------------------------------
    // Detección temática con desambiguación estricta de "solo"
    // ---------------------------------------------------------------------

    private List<Topic> detectTopTopics(String padded, Set<String> tokens) {
        boolean soloIsAdverb = containsAny(padded, " solo quiero ", " solo queria ", " solo vine ",
                " solo pasaba ", " solo hablar", " solo te ", " solo me ", " solo para ",
                " no solo ", " solo un ", " solo una ", " solo era ", " solo digo ");

        Map<String, Integer> scores = new LinkedHashMap<>();
        for (Topic t : TOPICS.values()) {
            int score = 0;
            for (String key : t.keys) {
                if ("soledad".equals(t.id) && soloIsAdverb && key.contains("solo")) continue;
                if (matches(padded, tokens, key)) score += key.contains(" ") ? 3 : 2;
            }
            if (score > 0) {
                if (adminMode && ("liderazgo".equals(t.id) || "talleres".equals(t.id) || "tendencias".equals(t.id))) {
                    score += 2;
                }
                scores.put(t.id, score);
            }
        }
        for (String tok : tokens) {
            Map<String, Integer> aliases = memory.learnedAliases.get(tok);
            if (aliases == null) continue;
            for (Map.Entry<String, Integer> e : aliases.entrySet()) {
                int add = Math.min(2, e.getValue());
                Integer prev = scores.get(e.getKey());
                scores.put(e.getKey(), (prev == null ? 0 : prev) + add);
            }
        }

        String best = null;
        int bestScore = 0;
        String second = null;
        int secondScore = 0;
        for (Map.Entry<String, Integer> e : scores.entrySet()) {
            int s = e.getValue() + (e.getKey().equals(lastTopicId) ? 1 : 0);
            if (s > bestScore) {
                second = best;
                secondScore = bestScore;
                best = e.getKey();
                bestScore = s;
            } else if (s > secondScore) {
                second = e.getKey();
                secondScore = s;
            }
        }
        List<Topic> out = new ArrayList<>(2);
        if (best != null && TOPICS.containsKey(best)) out.add(TOPICS.get(best));
        if (second != null && secondScore >= 2 && TOPICS.containsKey(second)) out.add(TOPICS.get(second));
        return out;
    }

    // ---------------------------------------------------------------------
    // Conversación social y respuesta neutra honesta (SIN inventar emociones)
    // ---------------------------------------------------------------------

    @Nullable
    private Reply socialReply(String padded, Set<String> tokens) {
        int n = tokens.size();
        if (containsAny(padded, " solo queria presentarme", " solo vine a saludar", " solo pasaba a saludar", " solo saludar")) {
            String name = memory.preferredName.isEmpty() ? "" : ", " + memory.preferredName;
            return plainReply("¡Qué gusto saludarte" + name + "! Aquí estaré cuando quieras conversar sobre algo.",
                    neutralStarterChips(), false, "social");
        }
        if (n <= 5 && hasAny(padded, tokens, "=hola", "=buenas", "buenos dias", "buenas tardes", "buenas noches", "=hey", "=holi", "que tal")) {
            String name = memory.preferredName.isEmpty() ? "" : ", " + memory.preferredName;
            return plainReply(pick(new String[]{
                    "Hola" + name + ". ¿Cómo va tu día?",
                    "¡Hola" + name + "! ¿Sobre qué te gustaría conversar hoy?"
            }), adminMode ? adminStarterSuggestions() : neutralStarterChips(), false, "social");
        }
        if (containsAny(padded, " cambiar de tema", " otro tema", " hablemos de otra cosa")) {
            lastTopicId = null;
            lastTipIndex = -1;
            topicTurns = 0;
            pendingOffer = Flow.NONE;
            return plainReply("Claro, cambiemos de tema. ¿De qué te gustaría hablar ahora?",
                    adminMode ? adminStarterSuggestions() : neutralStarterChips(), false, null);
        }
        if (hasAny(padded, tokens, "como estas", "como te va", "como andas")) {
            return plainReply("Bien, listo para acompañarte. ¿Cómo estás tú hoy?",
                    neutralStarterChips(), false, "social");
        }
        if (hasAny(padded, tokens, "quien eres", "que eres", "como funcionas", "que puedes hacer", "en que me ayudas", "para que sirves")) {
            return plainReply("Soy el asistente de bienestar de SIGD. Funciono de forma local en tu teléfono, sin enviar tus mensajes a internet.\n"
                    + "Puedo escucharte, recordar cómo prefieres que te llame, guardar preferencias de conversación y ofrecer ideas prácticas sobre trabajo, descanso, estudios, estrés o relaciones.\n"
                    + "No soy una IA generativa abierta ni sustituyo a un profesional, pero podemos conversar con calma. ¿Qué te gustaría tratar?",
                    adminMode ? adminStarterSuggestions() : starterSuggestions(), false, "social");
        }
        if (hasAny(padded, tokens, "=gracias", "muchas gracias", "te agradezco")) {
            return plainReply(pick(new String[]{
                    "Con gusto. Aquí estaré cuando quieras seguir conversando.",
                    "De nada. Si necesitas algo más, solo escríbeme."
            }), neutralFollowChips(), false, lastTopicId);
        }
        if (n <= 5 && hasAny(padded, tokens, "=chao", "=adios", "hasta luego", "nos vemos", "hasta manana", "=bye", "me voy")) {
            String name = memory.preferredName.isEmpty() ? "" : ", " + memory.preferredName;
            return plainReply("Hasta pronto" + name + ". Que tengas un buen resto del día.",
                    adminMode ? adminStarterSuggestions() : starterSuggestions(), false, "social");
        }
        return null;
    }

    private Reply neutralFallbackReply(String input, String norm, Set<String> tokens) {
        boolean isQuestion = input.contains("?") || norm.startsWith("que ") || norm.startsWith("como ")
                || norm.startsWith("cual ") || norm.startsWith("cuanto ") || norm.startsWith("donde ");
        String[] variants = isQuestion
                ? new String[]{
                        "No tengo información exacta sobre eso aquí porque funciono de forma local en temas de bienestar y organización. Si se relaciona con algo de tu día a día o tu trabajo, cuéntame un poco más de contexto.",
                        "Ese punto queda fuera de lo que manejo bien de forma local. ¿Me cuentas un poco más qué buscas resolver para ver si puedo ayudarte?"
                }
                : new String[]{
                        "Entendido. ¿Me cuentas un poco más de contexto para saber cómo acompañarte mejor?",
                        "No estoy seguro de haber captado del todo a qué te refieres. ¿Quieres que conversemos sobre algún tema de tu día, trabajo o bienestar?",
                        "Tomo nota. Si hay algo concreto que quieras conversar o pedir una idea, dime con confianza."
                };
        String chosen = variants[fallbackIndex % variants.length];
        fallbackIndex++;
        return plainReply(chosen, adminMode ? adminStarterSuggestions() : neutralStarterChips(), false, lastTopicId);
    }

    // ---------------------------------------------------------------------
    // Ejercicios guiados (respetando exclusiones del usuario)
    // ---------------------------------------------------------------------

    private boolean isFlowBlocked(Flow f) {
        if (f == Flow.BREATHING) return isRecommendationBlocked("breathing");
        if (f == Flow.GROUNDING) return isRecommendationBlocked("grounding");
        if (f == Flow.PRIORITIZE) return isRecommendationBlocked("prioritize");
        if (f == Flow.PROBLEM) return isRecommendationBlocked("problem");
        return false;
    }

    private String offerText(Flow f) {
        switch (f) {
            case BREATHING: return "¿Quieres hacer un ejercicio corto de respiración 4-7-8 ahora? Responde «sí» o «no».";
            case GROUNDING: return "¿Te gustaría probar una técnica rápida de anclaje (5-4-3-2-1)?";
            case PRIORITIZE: return "¿Quieres que ordenemos juntos tus pendientes paso a paso?";
            case PROBLEM: return "¿Quieres que lo analicemos juntos paso a paso?";
            default: return "";
        }
    }

    private Reply startFlow(Flow f) {
        if (isFlowBlocked(f)) {
            return plainReply("Me habías pedido evitar " + humanRecommendationLabel(flowKey(f))
                    + ". Si quieres volver a usarlo, dime «olvida esa preferencia» o probamos otro enfoque.",
                    neutralFollowChips(), false, lastTopicId);
        }
        flow = f;
        flowStep = 0;
        flowNotes.clear();
        switch (f) {
            case BREATHING:
                return plainReply("Respiración 4-7-8 (menos de 2 minutos):\n"
                        + "- Apoya los pies en el suelo y suelta los hombros.\n"
                        + "Cuando estés listo, escríbeme «listo».", flowChips("Listo", "Cancelar"), false, lastTopicId);
            case GROUNDING:
                return plainReply("Técnica 5-4-3-2-1 para volver al presente:\n"
                        + "Primero, mira a tu alrededor y dime 5 cosas que puedas ver.", flowChips("Ya las vi", "Cancelar"), false, lastTopicId);
            case PRIORITIZE:
                return plainReply("Vamos a ordenar tus pendientes.\nEscríbeme las tareas que tienes ahora separadas por comas.",
                        flowChips("Cancelar"), false, lastTopicId);
            case PROBLEM:
                return plainReply("Pensémoslo paso a paso.\nPrimero: en una frase corta, ¿qué está pasando?",
                        flowChips("Cancelar"), false, lastTopicId);
            default:
                resetFlow();
                return plainReply("¿Cómo prefieres que te ayude ahora?", neutralFollowChips(), false, lastTopicId);
        }
    }

    private Reply continueFlow(String input, String norm) {
        flowStep++;
        switch (flow) {
            case BREATHING:
                if (flowStep == 1) {
                    return plainReply("Paso 1:\n- Inhala por la nariz contando hasta 4.\n- Mantén el aire hasta 7.\n- Exhala lento hasta 8.\nCuando termines el primer ciclo, escribe «ya».",
                            flowChips("Ya", "Cancelar"), false, lastTopicId);
                }
                if (flowStep == 2) {
                    return plainReply("Repite el ciclo 3 veces más a tu ritmo. Avísame cuando termines.",
                            flowChips("Terminé", "Cancelar"), false, lastTopicId);
                }
                return finishWithFeelingCheck("Bien hecho.");
            case GROUNDING:
                String[] steps = {
                        "Bien. Ahora identifica 4 cosas que puedas tocar o sentir.",
                        "Muy bien. Ahora 3 sonidos que escuches en este momento.",
                        "Perfecto. Ahora 2 olores que percibas o que te resulten agradables.",
                        "Por último, 1 frase amable que puedas decirte hoy."
                };
                if (flowStep <= steps.length) {
                    return plainReply(steps[flowStep - 1], flowChips("Listo", "Cancelar"), false, lastTopicId);
                }
                return finishWithFeelingCheck("Gracias por darte estos minutos.");
            case PRIORITIZE:
                if (flowStep == 1) {
                    List<String> items = splitItems(input);
                    flowNotes.clear();
                    flowNotes.addAll(items);
                    if (items.isEmpty()) {
                        flowStep = 0;
                        return plainReply("Escríbeme las tareas separadas por comas, por ejemplo: informe, reunión, entrega.",
                                flowChips("Cancelar"), false, lastTopicId);
                    }
                    StringBuilder sb = new StringBuilder("Tienes ").append(items.size())
                            .append(items.size() == 1 ? " tarea:\n" : " tareas:\n");
                    for (String it : items) sb.append("- ").append(it).append('\n');
                    sb.append("¿Cuál vence primero o tiene mayor impacto hoy?");
                    return plainReply(sb.toString().trim(), itemChips(items), false, lastTopicId);
                }
                String first = input.trim();
                int others = Math.max(0, flowNotes.size() - 1);
                resetFlow();
                lastTopicId = "carga";
                return plainReply("Perfecto: «" + first + "» va primero.\n"
                        + "- Dedica un bloque de 45 minutos solo a «" + first + "».\n"
                        + "- Luego toma 5 minutos de pausa breve"
                        + (others > 0 ? " y continúa con las otras " + others + " tareas por orden de entrega.\n" : ".\n")
                        + "¿Te resulta manejable empezar así?", neutralFollowChips(), false, "carga");
            case PROBLEM:
                flowNotes.add(input.trim());
                if (flowStep == 1) {
                    return plainReply("De eso que cuentas, ¿qué parte sí depende de ti?", flowChips("Cancelar"), false, lastTopicId);
                }
                if (flowStep == 2) {
                    return plainReply("¿Cuál sería un primer paso pequeño que podrías dar hoy o mañana?", flowChips("Cancelar"), false, lastTopicId);
                }
                String a = flowNotes.size() > 0 ? flowNotes.get(0) : "";
                String b = flowNotes.size() > 1 ? flowNotes.get(1) : "";
                String c = flowNotes.size() > 2 ? flowNotes.get(2) : "";
                resetFlow();
                return plainReply("Resumen de lo que ordenaste:\n- Situación: " + a + "\n- Depende de ti: " + b
                        + "\n- Primer paso: " + c + "\n¿Cómo ves ese plan?", neutralFollowChips(), false, lastTopicId);
            default:
                resetFlow();
                return neutralFallbackReply(input, norm, tokens(norm));
        }
    }

    private Reply finishWithFeelingCheck(String prefix) {
        resetFlow();
        pendingFeelingCheck = true;
        return plainReply(prefix + " ¿Cómo te sientes ahora: igual, un poco mejor o mucho mejor?",
                flowChips("Un poco mejor", "Mucho mejor", "Igual"), false, lastTopicId);
    }

    private void resetFlow() {
        flow = Flow.NONE;
        flowStep = 0;
        flowNotes.clear();
        pendingOffer = Flow.NONE;
    }

    private static String flowKey(Flow f) {
        switch (f) {
            case BREATHING: return "breathing";
            case GROUNDING: return "grounding";
            case PRIORITIZE: return "prioritize";
            case PROBLEM: return "problem";
            default: return "";
        }
    }

    // ---------------------------------------------------------------------
    // Seguridad / Crisis (Prioridad 1 — precisa y resistente a falsos positivos)
    // ---------------------------------------------------------------------

    private static boolean isRealCrisis(String norm, String padded, Set<String> tokens) {
        // Evitar falsos positivos por negaciones claras ("no pienso en suicidio", "no quiero matarme")
        if (containsAny(padded, " no pienso en suicid", " no quiero morir", " no quiero matarme",
                " no me quiero hacer dano", " sin pensamiento", " crisis en ventas", " crisis economica", " crisis del proyecto")) {
            return false;
        }
        // Evitar citas o menciones de terceros neutras ("dijo la palabra suicidio")
        if (containsAny(padded, " la palabra suicid", " significa suicid")) {
            return false;
        }
        String[] cues = {
                "suicid", "quitarme la vida", "quitarse la vida", "no quiero vivir", "no quiero seguir viviendo",
                "matarme", "hacerme dano", "danarme", "autolesion", "cortarme", "morirme", "mejor muerto",
                "mejor muerta", "acabar con todo", "no vale la pena vivir", "desaparecer para siempre", "quiero morir"
        };
        for (String c : cues) {
            if (norm.contains(c)) return true;
        }
        return false;
    }

    private static boolean isUrgentNonSelfHarmCue(String norm, String padded) {
        if (containsAny(padded, " crisis en ventas", " crisis economica", " crisis del proyecto", " no es una emergencia")) {
            return false;
        }
        return containsAny(padded, " ataque de panico", " crisis de panico", " urgencia emocional", " ayuda urgente");
    }

    private static String crisisMessage() {
        return "Lamento mucho que estés pasando por algo tan duro. Lo que sientes importa y no tienes que enfrentarlo solo.\n"
                + "Por favor, busca apoyo inmediato:\n"
                + "- Línea 113, opción 5: orientación gratuita en salud mental del MINSA (24 horas, Perú).\n"
                + "- SAMU 106 o acude al servicio de emergencia más cercano si sientes riesgo de hacerte daño.\n"
                + "- Comunícate con una persona de confianza para que te acompañe ahora.\n"
                + "Sigo aquí contigo. ¿Estás a salvo en este momento?";
    }

    private static List<SuggestedQuestion> crisisChips() {
        List<SuggestedQuestion> l = new ArrayList<>();
        l.add(new SuggestedQuestion("rest", "Sí, estoy a salvo"));
        l.add(new SuggestedQuestion("communication", "No estoy seguro"));
        return l;
    }

    // ---------------------------------------------------------------------
    // Registro interno de turnos en la sesión activa
    // ---------------------------------------------------------------------

    private void recordUserTurn(ChatSession session, String text, String topicId, long now) {
        session.messages.add(new ChatMessage(true, text, false, topicId, now, false));
        session.updatedAtMs = now;
        if (!topicId.isEmpty()) session.lastTopicId = topicId;
        if (session.title.isEmpty() && !isTrivialGreeting(normalize(text))) {
            session.title = !topicId.isEmpty()
                    ? capitalizeFirst(humanTopicLabel(topicId))
                    : shorten(text, 34);
        }
        memory.trimLimits();
    }

    private void recordAssistantTurn(Reply r, long now) {
        if (r == null || r.text == null || r.text.trim().isEmpty()) return;
        ChatSession session = memory.getOrCreateActiveSession(now);
        String storedTopic = (r.topicId != null && TOPICS.containsKey(r.topicId)) ? r.topicId : "";
        session.messages.add(new ChatMessage(false, r.text, r.urgent, storedTopic, now, r.showFeedbackActions));
        session.updatedAtMs = now;
        if (!storedTopic.isEmpty()) session.lastTopicId = storedTopic;
        lastAssistantText = r.text;
        memory.trimLimits();
    }

    private static boolean isTrivialGreeting(String norm) {
        return norm.equals("hola") || norm.equals("buenas") || norm.startsWith("soy ") || norm.startsWith("me llamo ");
    }

    // ---------------------------------------------------------------------
    // Utilidades
    // ---------------------------------------------------------------------

    private Reply plainReply(String text, List<SuggestedQuestion> chips, boolean urgent, @Nullable String topicId) {
        return new Reply(text, chips, urgent, false, topicId, false, false);
    }

    private static Reply withUrgent(Reply r) {
        return new Reply(r.text, r.suggestions, true, r.activitiesQuery, r.topicId,
                r.showFeedbackActions, r.clearHistoryRequested);
    }

    private String pick(String[] options) {
        return options[random.nextInt(options.length)];
    }

    private String pickOpening(String[] options) {
        String chosen = options[random.nextInt(options.length)];
        if (options.length > 1 && chosen.equals(lastOpening)) {
            chosen = options[(Arrays.asList(options).indexOf(chosen) + 1) % options.length];
        }
        lastOpening = chosen;
        return chosen;
    }

    private static boolean asksHowOrAdvice(String norm, String padded) {
        return containsAny(padded, " como puedo", " como organizar", " como mejorar", " como cuidar",
                " como manejar", " como hacer", " como acompanar", " como interpretar", " como decir",
                " que hacer", " que hago", " que actividades", " que pausas", " que acciones",
                " que me recomiendas", " dame un consejo", " dame una idea", " dame consejos", " ayudame a");
    }

    private static boolean isExplicitAdviceRequest(String padded, Set<String> tokens) {
        return tokens.size() <= 7 && containsAny(padded, " dame una idea", " dame un consejo",
                " otra idea", " otro consejo", " que me recomiendas", " que puedo hacer", " dame opciones", " dame ideas");
    }

    private static boolean isActivitiesQuery(String norm) {
        if (norm.contains("evento") || norm.contains("taller") || norm.contains("charla")) return true;
        return norm.contains("actividades") && (norm.contains("disponib") || norm.contains("bienestar")
                || norm.contains("tengo") || norm.contains("hay") || norm.contains("program"));
    }

    private static boolean isYes(String padded, Set<String> tokens) {
        return hasAny(padded, tokens, "=si", "=sii", "=claro", "=dale", "=ok", "=okay", "=vale", "=listo",
                "de acuerdo", "por favor", "me parece", "=bueno", "=va", "=ya", "hagamoslo", "=porfa", "=sip");
    }

    private static boolean isNo(String padded, Set<String> tokens) {
        return hasAny(padded, tokens, "=no", "=nop", "=nel", "ahora no", "mejor no", "no gracias", "en otro momento", "=paso");
    }

    private static boolean isHelpful(String padded) {
        return containsAny(padded, " me sirvio", " me ayudo", " me sirve ", " buena idea", " me gusto",
                " lo voy a intentar", " lo intentare", " eso hare");
    }

    private static boolean isUnhelpful(String padded) {
        return containsAny(padded, " no me sirve", " no me sirvio", " no ayuda", " no funciona",
                " ya lo intente", " no me ayudo", " no me convence");
    }

    private static boolean matches(String padded, Set<String> tokens, String key) {
        if (key.startsWith("=")) return tokens.contains(key.substring(1));
        return padded.contains(key);
    }

    private static boolean hasAny(String padded, Set<String> tokens, String... keys) {
        for (String k : keys) {
            if (matches(padded, tokens, k)) return true;
        }
        return false;
    }

    private static boolean containsAny(String padded, String... keys) {
        for (String k : keys) {
            if (padded.contains(k)) return true;
        }
        return false;
    }

    private static String pad(String norm) {
        return " " + norm.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim() + " ";
    }

    private static Set<String> tokens(String norm) {
        Set<String> set = new HashSet<>();
        for (String t : norm.replaceAll("[^a-z0-9 ]", " ").split("\\s+")) {
            if (!t.isEmpty()) set.add(t);
        }
        return set;
    }

    static String normalize(@Nullable String raw) {
        if (raw == null) return "";
        return Normalizer.normalize(raw.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
    }

    private static String firstName(@Nullable String display) {
        if (display == null || display.trim().isEmpty()) return "";
        String f = display.trim().split("\\s+")[0];
        return f.isEmpty() ? "" : capitalizeWord(f);
    }

    private static String capitalizeFirst(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toUpperCase(Locale.getDefault()) + s.substring(1);
    }

    private static String lowerFirst(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toLowerCase(Locale.getDefault()) + s.substring(1);
    }

    private static String shorten(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, Math.max(1, max - 1)).trim() + "…";
    }

    private static String joinComma(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    private static List<String> splitItems(String input) {
        List<String> out = new ArrayList<>();
        for (String part : input.split("[,;\\n]|\\s+y\\s+")) {
            String p = part.trim().replaceAll("^[-•*\\d.)\\s]+", "").trim();
            if (p.length() >= 2) out.add(p);
            if (out.size() >= 12) break;
        }
        return out;
    }

    private static String humanRecommendationLabel(String recKey) {
        switch (recKey) {
            case "breathing": return "ejercicios de respiración";
            case "grounding": return "ejercicios de anclaje";
            case "prioritize": return "listas guiadas de tareas";
            case "problem": return "análisis guiado paso a paso";
            default: return recKey;
        }
    }

    private static String humanTopicLabel(String topicId) {
        switch (topicId) {
            case "ansiedad": return "la ansiedad";
            case "estres": return "el estrés";
            case "tristeza": return "tu estado de ánimo";
            case "soledad": return "sentirte solo";
            case "enojo": return "la molestia o frustración";
            case "agotamiento": return "el cansancio acumulado";
            case "sueno": return "tu sueño y descanso";
            case "motivacion": return "tu motivación";
            case "autoestima": return "tu confianza personal";
            case "errores": return "el aprendizaje en el trabajo";
            case "jefe": return "la relación con tu jefatura";
            case "companeros": return "la convivencia con el equipo";
            case "comunicacion": return "la comunicación";
            case "carga": return "la carga de tareas";
            case "tiempo": return "la organización del tiempo";
            case "concentracion": return "la concentración";
            case "pausas": return "las pausas en la jornada";
            case "desconexion": return "desconectarte fuera de horario";
            case "familia": return "tu vida familiar o personal";
            case "economia": return "la tranquilidad económica";
            case "duelo": return "tu proceso de duelo";
            case "salud": return "tu salud física";
            case "habitos": return "tus hábitos diarios";
            case "evaluacion": return "tus metas KPI";
            case "cambios": return "los cambios e incertidumbre";
            case "relajacion": return "técnicas de relajación";
            case "acoso": return "el respeto en el entorno laboral";
            case "estudios": return "tus estudios y trabajo";
            case "entorno": return "tus condiciones de trabajo";
            case "liderazgo": return "acompañamiento del equipo";
            case "talleres": return "actividades de bienestar";
            case "tendencias": return "tendencias agregadas de bienestar";
            default: return "ese tema";
        }
    }

    // ---------------------------------------------------------------------
    // Sugerencias contextuales (sin chips imposibles)
    // ---------------------------------------------------------------------

    private List<SuggestedQuestion> contextualChips(Topic t, boolean listeningMode) {
        List<SuggestedQuestion> l = new ArrayList<>();
        if (listeningMode) {
            l.add(new SuggestedQuestion("time", "Dame una idea"));
            l.add(new SuggestedQuestion("communication", "Solo quiero seguir hablando"));
            l.add(new SuggestedQuestion("communication", "Hablemos de otra cosa"));
            return l;
        }
        for (String c : t.chips) {
            if (isRecommendationBlocked("breathing") && normalize(c).contains("respir")) continue;
            l.add(new SuggestedQuestion(t.icon, c));
        }
        if (l.isEmpty()) return neutralFollowChips();
        return l;
    }

    private static List<SuggestedQuestion> yesNoChips() {
        List<SuggestedQuestion> l = new ArrayList<>();
        l.add(new SuggestedQuestion("rest", "Sí, hagámoslo"));
        l.add(new SuggestedQuestion("communication", "Ahora no"));
        return l;
    }

    private static List<SuggestedQuestion> flowChips(String... labels) {
        List<SuggestedQuestion> l = new ArrayList<>();
        for (String s : labels) l.add(new SuggestedQuestion("rest", s));
        return l;
    }

    private static List<SuggestedQuestion> itemChips(List<String> items) {
        List<SuggestedQuestion> l = new ArrayList<>();
        for (int i = 0; i < Math.min(4, items.size()); i++) l.add(new SuggestedQuestion("time", items.get(i)));
        return l;
    }

    private static List<SuggestedQuestion> neutralStarterChips() {
        List<SuggestedQuestion> l = new ArrayList<>();
        l.add(new SuggestedQuestion("communication", "Solo quiero hablar un momento"));
        l.add(new SuggestedQuestion("time", "¿Cómo organizar mejor mi tiempo?"));
        l.add(new SuggestedQuestion("workload", "Tengo mucha carga hoy"));
        l.add(new SuggestedQuestion("activities", "¿Qué actividades de bienestar tengo disponibles?"));
        return l;
    }

    private static List<SuggestedQuestion> listenFollowChips() {
        List<SuggestedQuestion> l = new ArrayList<>();
        l.add(new SuggestedQuestion("time", "Dame una idea"));
        l.add(new SuggestedQuestion("communication", "Hablemos de otra cosa"));
        return l;
    }

    private static List<SuggestedQuestion> neutralFollowChips() {
        List<SuggestedQuestion> l = new ArrayList<>();
        l.add(new SuggestedQuestion("time", "Dame otra idea"));
        l.add(new SuggestedQuestion("communication", "Hablemos de otra cosa"));
        l.add(new SuggestedQuestion("communication", "¿Qué recuerdas de mí?"));
        return l;
    }

    // ---------------------------------------------------------------------
    // Base de conocimiento (33 temas, respuestas breves de escucha + consejos concretos)
    // ---------------------------------------------------------------------

    private static String[] a(String... v) { return v; }
    private static void add(Map<String, Topic> m, Topic t) { m.put(t.id, t); }

    private static Map<String, Topic> buildTopics() {
        Map<String, Topic> m = new LinkedHashMap<>();

        add(m, new Topic("ansiedad", "rest",
                a("ansiedad", "ansios", "nervios", "preocup", "angusti", "inquiet", "panico", "taquicardia", "me falta el aire", "miedo"),
                a("Siento que estés con esa inquietud. ¿Qué situación concreta te está generando más ansiedad ahora?",
                        "Entiendo lo incómodo que es sentirse así. ¿Desde hace cuánto vienes notando esa ansiedad?"),
                a("Vamos a bajarle intensidad con pasos sencillos:", "Otra idea práctica para la ansiedad:"),
                a("- Enfócate en un solo paso pequeño para los próximos 20 minutos, sin cargar con todo el día.\n- Anotar la preocupación en papel suele reducir la sensación de desborde.",
                        "- Pregúntate qué parte de lo que te preocupa depende realmente de ti hoy.\n- Si la incertidumbre viene de una tarea poco clara, pedir una aclaración concreta alivia bastante.",
                        "- Exhalar más despacio que inhalar (por ejemplo, inhalar en 4 y exhalar en 6) ayuda a calmar la activación física.\n- Tomar agua y alejarte 3 minutos de la pantalla también corta el ciclo."),
                a("¿Prefieres contarme qué disparó esto o probar otra idea?", "¿Esto te ocurre más en el trabajo o fuera de él?"),
                a("Dame otra idea", "Quiero seguir hablando", "Hablemos de otra cosa"),
                Flow.BREATHING));

        add(m, new Topic("estres", "workload",
                a("estres", "estresad", "presion", "agobi", "abrum", "tension", "colaps", "no puedo mas", "saturad"),
                a("Se nota que traes bastante presión encima. ¿Qué es lo que más te está saturando hoy?",
                        "Tiene sentido sentirse así cuando todo se junta. ¿Ese estrés viene más del trabajo o de algo personal?"),
                a("Dos pasos cortos para bajar la presión:", "Otro enfoque útil frente al estrés:"),
                a("- Elige una sola prioridad para los próximos 30 minutos y deja el resto fuera de tu vista.\n- Al terminar ese bloque, haz una pausa breve lejos de la pantalla.",
                        "- Identifica si el bloqueo es por cantidad de tareas o por plazos poco claros.\n- Avisar a tiempo a tu coordinación te evita acumular presión innecesaria.",
                        "- Soltar hombros, tomar agua y hacer tres exhalaciones largas reduce la tensión física acumulada."),
                a("¿Cuál de tus pendientes te quita más tranquilidad ahora?", "¿Te sirve alguno de estos pasos?"),
                a("Tengo demasiadas tareas", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.BREATHING));

        add(m, new Topic("tristeza", "communication",
                a("triste", "tristeza", "deprim", "desanim", "llor", "vacio", "bajonead", "mal animo", "decaid", "sin animo", "me siento mal", "melancol"),
                a("Lamento que te sientas así hoy. ¿Pasó algo puntual o vienes sintiéndolo desde hace días?",
                        "Gracias por contármelo. Está bien no estar al cien siempre; si quieres, cuéntame qué te tiene desanimado."),
                a("Algunas ideas suaves para acompañarte hoy:", "Otra forma amable de cuidar tu ánimo:"),
                a("- No te exijas resolver todo hoy: una acción pequeña (tomar aire, comer a tu hora o escribir a alguien de confianza) ya suma.\n- Evita aislarte por completo aunque cueste.",
                        "- Háblate con la misma paciencia que tendrías con un amigo.\n- Si este bajón dura más de dos semanas o afecta tu rutina diaria, conversar con un psicólogo puede ayudarte mucho."),
                a("¿Tienes a alguien cercano con quien puedas hablar hoy?", "¿Quieres seguir contándome cómo te sientes?"),
                a("Dame otra idea", "Me siento solo", "Hablemos de otra cosa"),
                Flow.PROBLEM));

        add(m, new Topic("soledad", "communication",
                // OJO: NUNCA incluir "=solo" ni "=sola" aislados para evitar falsos positivos como "solo Jair"
                a("me siento solo", "me siento sola", "estoy solo", "estoy sola", "muy solo", "muy sola",
                        "tan solo", "tan sola", "soledad", "aislad", "nadie me", "excluid", "me ignoran",
                        "no tengo amigos", "no encajo", "no tengo con quien hablar", "sin compania", "solo desde que"),
                a("Siento que te estés sintiendo solo. ¿Es algo que notas más en el trabajo o también fuera de él?",
                        "Gracias por compartirlo conmigo; sentirse aislado pesa bastante. ¿Desde cuándo lo sientes así?"),
                a("Ideas concretas para sentirte más acompañado:", "Otro paso pequeño que suele ayudar:"),
                a("- Da un primer paso sencillo: saludar o preguntar algo breve a un compañero durante una pausa.\n- Participar en alguna actividad grupal de bienestar ayuda a romper el hielo sin presión.",
                        "- Retoma contacto con una amistad o familiar con un mensaje corto.\n- Si sientes exclusión intencional en tu área, coméntalo con una jefatura de confianza."),
                a("¿Hay alguien en tu entorno con quien te gustaría acercarte más?", "¿Cómo ha sido tu convivencia esta semana?"),
                a("Tengo problemas con un compañero", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.PROBLEM));

        add(m, new Topic("enojo", "communication",
                a("enoj", "molest", "rabia", "=ira", "frustra", "=harto", "=harta", "furios", "indign", "fastidi", "renegad", "colera"),
                a("Entiendo que estés molesto. ¿Qué fue lo que ocurrió?",
                        "La frustración agota mucho cuando algo se siente injusto. ¿Con qué situación o persona pasó esto?"),
                a("Ideas para manejar esa molestia sin que te perjudique:", "Otra forma de canalizarlo:"),
                a("- Evita responder mensajes en caliente; escribir un borrador y releerlo 10 minutos después ahorra muchos conflictos.\n- Camina un momento para soltar la tensión física.",
                        "- Si decides conversarlo, describe el hecho concreto y qué necesitas que cambie, en lugar de atacar a la persona."),
                a("¿Crees que vale la pena conversarlo en privado o prefieres desahogarte primero?", "¿Qué te gustaría que cambiara de esto?"),
                a("Tengo problemas con mi jefe", "Tengo problemas con un compañero", "Dame otra idea"),
                Flow.BREATHING));

        add(m, new Topic("agotamiento", "rest",
                a("agotad", "cansad", "cansancio", "sin energia", "quemad", "burnout", "exhaust", "fatiga", "rendid", "sin fuerzas", "reventad"),
                a("Se nota que vienes cargando bastante cansancio. ¿Es más agotamiento físico, mental o por falta de sueño?",
                        "Estar agotado es una señal real de que necesitas recargar. ¿Desde cuándo te sientes sin energía?"),
                a("Pasos breves para recuperar energía:", "Otro ajuste útil contra el agotamiento:"),
                a("- Protege tus horas de sueño esta noche e hidrátate bien durante el turno.\n- Haz pausas reales de 5 minutos cada hora sin mirar el celular.",
                        "- Revisa si hay alguna tarea que puedas simplificar o reprogramar con tu coordinación.\n- Desconéctate de mensajes laborales al terminar tu horario."),
                a("¿Cómo has estado durmiendo estas últimas noches?", "¿Qué actividad te está drenando más energía?"),
                a("Últimamente duermo mal", "Tengo demasiadas tareas", "Dame otra idea"),
                Flow.PROBLEM));

        add(m, new Topic("sueno", "rest",
                a("dormir", "duermo", "insomnio", "=sueno", "desvel", "madrug", "no descanso", "me despierto", "pesadilla", "trasnoch"),
                a("Dormir mal se siente en todo el día. ¿Te cuesta conciliar el sueño o te despiertas de madrugada?",
                        "Las noches sin descanso agotan muchísimo. ¿Hay algo puntual que te da vueltas en la cabeza al acostarte?"),
                a("Dos hábitos concretos para descansar mejor:", "Otra idea para las noches de insomnio:"),
                a("- Deja el celular al menos 30 minutos antes de dormir y mantén horarios parecidos al acostarte.\n- Evita cafeína o bebidas energizantes después de las 3 p. m.",
                        "- Si llevas más de 20 minutos dando vueltas, levántate un momento con luz tenue en lugar de forzarte en la cama.\n- Dejar anotados los pendientes de mañana saca preocupaciones de la cabeza."),
                a("¿Sueles revisar el celular justo antes de dormir?", "¿Cómo está tu nivel de estrés durante el día?"),
                a("Me siento cansado", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.BREATHING));

        add(m, new Topic("motivacion", "time",
                a("motivac", "desmotiv", "sin ganas", "no tengo ganas", "aburr", "rutina", "sin sentido", "proposito", "flojera", "desgano"),
                a("Es común pasar por días de poca motivación. ¿Sientes que es rutina en tus tareas o cansancio acumulado?",
                        "Gracias por decirlo con honestidad. ¿Hace cuánto vienes sintiendo ese desgano?"),
                a("Ideas pequeñas para recuperar impulso:", "Otra perspectiva sobre la motivación:"),
                a("- Empieza por una acción de solo 5 minutos; muchas veces las ganas llegan después de empezar.\n- Anota un avance pequeño al final del día para ver progreso real.",
                        "- Si el desgano viene de la rutina, preguntar por un pequeño reto nuevo o aprender una herramienta suele renovar el interés."),
                a("¿Hay alguna parte de tu trabajo o tus estudios que todavía disfrutes?", "¿Cómo vienes de descanso esta semana?"),
                a("Dame otra idea", "Me siento cansado", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("autoestima", "communication",
                a("insegur", "no sirvo", "no soy capaz", "incapaz", "autoestima", "fracas", "inutil", "me comparo", "no valgo", "impostor", "no soy suficiente", "no soy bueno"),
                a("Ser tan exigente contigo mismo cansa y duele. ¿Qué situación reciente te hizo sentir así?",
                        "Gracias por abrirte. ¿En qué momentos notas con más fuerza esa inseguridad?"),
                a("Dos ideas para equilibrar esa autocrítica:", "Otro punto útil:"),
                a("- Escribe 2 cosas concretas que sí sacaste adelante esta semana, sin minimizarlas.\n- Compárate con tu punto de partida, no con los demás.",
                        "- Un tropiezo es un hecho puntual, no define tu capacidad.\n- Pedir retroalimentación concreta suele mostrar una imagen más justa que la que nos imaginamos."),
                a("¿Sientes esa duda más en el trabajo o en lo personal?", "¿Quieres contarme qué pasó?"),
                a("Tengo miedo a equivocarme", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("errores", "time",
                a("error", "equivoc", "aprend", "primer trabajo", "miedo a fallar", "me corrigieron", "regan", "me salio mal", "la regue", "meti la pata"),
                a("Equivocarse incomoda, sobre todo cuando quieres hacerlo bien. ¿Qué fue lo que pasó?",
                        "Es parte normal de aprender, aunque en el momento pese. ¿Cómo lo tomó tu equipo o supervisor?"),
                a("Cómo manejar un error con tranquilidad:", "Para prevenir el mismo tropiezo:"),
                a("- Comunícalo a tiempo y con una propuesta de corrección; eso suele generar confianza.\n- Anota el aprendizaje en una frase corta y sigue adelante.",
                        "- Agrupa tus dudas y consúltalas antes de cerrar una entrega importante; preguntar a tiempo ahorra retrabajos."),
                a("¿Ya pudiste corregirlo o todavía está pendiente?", "¿Qué apoyo te vendría bien ahora?"),
                a("Tengo problemas con mi jefe", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("jefe", "communication",
                a("jefe", "jefa", "supervisor", "gerente", "coordinador", "encargad", "mi superior", "me grito", "me trata mal", "me exige"),
                a("Las tensiones con una jefatura desgastan mucho. ¿Qué ocurrió exactamente?",
                        "Gracias por contarlo. ¿Es un episodio puntual o viene repitiéndose hace tiempo?"),
                a("Ideas prácticas para manejarlo:", "Si la situación implica malos tratos:"),
                a("- Pide una conversación breve en privado y en calma, enfocada en hechos y prioridades concretas.\n- Confirmar acuerdos y plazos por escrito evita malentendidos.",
                        "- Nadie debe gritarte ni humillarte en el trabajo: documenta fechas y hechos, y acude a RR.HH. o a otra jefatura de confianza si se repite."),
                a("¿Sientes confianza para conversarlo directamente con esa persona?", "¿Cómo te está afectando esto en tu semana?"),
                a("¿Cómo decirle que tengo mucho trabajo?", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.PROBLEM));

        add(m, new Topic("companeros", "communication",
                a("companer", "colega", "=equipo", "grupo de trabajo", "chisme", "rumor", "conflicto", "discut", "pelea", "no me llevo"),
                a("Los roces con compañeros hacen más pesado el día. ¿Qué pasó entre ustedes?",
                        "Entiendo lo incómodo que es trabajar en tensión. ¿Han podido conversarlo en privado?"),
                a("Pasos para bajar la tensión:", "Si hay chismes o malos entendidos:"),
                a("- Habla en privado y sin acusar, escuchando primero cómo vio la otra persona lo ocurrido.\n- Acuerden algo concreto sobre cómo coordinar tareas en adelante.",
                        "- No alimentes rumores; si algo te afecta directamente, acláralo con calma o pídele apoyo a tu coordinación."),
                a("¿Buscas resolver la relación o solo acordar cómo trabajar sin roces?", "¿Qué es lo que más te molestó?"),
                a("Dame otra idea", "Tengo problemas con mi jefe", "Hablemos de otra cosa"),
                Flow.PROBLEM));

        add(m, new Topic("comunicacion", "communication",
                a("comunic", "expresar", "decir que no", "asertiv", "hablar con", "pedir ayuda", "explicar mis ideas", "opinion", "me da verguenza hablar", "timid"),
                a("Expresar lo que uno necesita no siempre es fácil. ¿Con quién necesitas tener esa conversación?",
                        "Qué bueno que quieras trabajarlo. ¿Qué es lo que más te cuesta decir ahora?"),
                a("Fórmula sencilla para comunicarte con claridad:", "Para poner límites sin culpa:"),
                a("- Di el hecho concreto, cómo impacta el trabajo y una propuesta clara en pocas frases.\n- Confirma el acuerdo por escrito para evitar confusiones.",
                        "- Si no puedes asumir más tareas, responde con transparencia: «ahora estoy con X; puedo apoyarte en Y momento o revisemos prioridades»."),
                a("¿Quieres que ensayemos en una frase cómo podrías decirlo?", "¿Qué respuesta te preocupa recibir?"),
                a("Dame otra idea", "Tengo problemas con mi jefe", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("carga", "workload",
                a("carga", "sobrecarga", "muchas tareas", "demasiadas tareas", "demasiado trabajo", "mucho trabajo", "no me alcanza", "=plazo", "deadline", "atrasad", "acumul", "pendientes"),
                a("Cuando se juntan tantas tareas es fácil sentirse desbordado. ¿Cuál es el pendiente que más te presiona hoy?",
                        "Se entiende ese agobio. ¿Tu coordinación está al tanto de toda la carga que tienes esta semana?"),
                a("Dos pasos para ordenar la carga:", "Para negociar plazos con claridad:"),
                a("- Anota todos tus pendientes y marca solo las 2 prioridades que realmente vencen hoy.\n- Trabaja en bloques de 45 minutos sin interrupciones.",
                        "- Si ves que no llegas a una entrega, avisa antes con una alternativa realista (entregar por partes o mover prioridad)."),
                a("¿Te gustaría ordenar tus pendientes aquí o conversar primero sobre qué te está bloqueando?", "¿Cuántas tareas urgentes tienes hoy?"),
                a("Ordenar mis pendientes", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.PRIORITIZE));

        add(m, new Topic("tiempo", "time",
                a("tiempo", "organiz", "priorid", "planific", "agenda", "horario", "productiv", "rendir mas", "no me da el dia"),
                a("Organizar el tiempo con realismo quita bastante presión. ¿Qué parte del día se te suele desordenar más?",
                        "Buen punto. ¿Sueles empezar el día con una lista corta o te van cayendo urgencias sobre la marcha?"),
                a("Organización práctica de tu jornada:", "Otra técnica sencilla de tiempo:"),
                a("- Define al empezar el día tus 2 o 3 tareas clave antes de abrir mensajes.\n- Agrupa tareas parecidas en bloques de 40 a 50 minutos y deja un cierre breve para mañana.",
                        "- Usa la regla de 2 minutos (si toma menos, hazlo ya) y silencia notificaciones durante tus bloques de enfoque."),
                a("¿Qué interrupción te quita más tiempo en la jornada?", "¿Quieres que armemos el orden de hoy?"),
                a("Ordenar mis pendientes", "Me distraigo mucho", "Dame otra idea"),
                Flow.PRIORITIZE));

        add(m, new Topic("concentracion", "time",
                a("concentr", "distra", "procrastin", "postergo", "enfoc", "=celular", "redes sociales", "me cuesta empezar", "dejo todo para despues", "me disperso"),
                a("Costar arrancar suele pasar por cansancio o porque la tarea se ve muy grande. ¿Qué tarea estás postergando ahora?",
                        "Con tantas notificaciones es muy fácil dispersarse. ¿Qué es lo que más te distrae hoy?"),
                a("Dos ajustes rápidos para enfocarte:", "Para destrabar la procrastinación:"),
                a("- Deja el celular fuera de tu vista por 25 minutos y mantén abierta solo la pestaña que necesitas.\n- Descansa 5 minutos al terminar el bloque.",
                        "- Divide la tarea en un primer paso mínimo de 5 minutos (abrir el documento y escribir el esquema)."),
                a("¿Cuál es ese primer paso pequeño que podrías dar ahora?", "¿Vienes durmiendo bien estos días?"),
                a("¿Cómo organizar mejor mi tiempo?", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.PRIORITIZE));

        add(m, new Topic("pausas", "rest",
                a("pausa", "descans", "break", "estirar", "=vista", "pantalla", "sentado todo el dia", "receso"),
                a("Cuidar las pausas hace mucha diferencia en cómo terminas el día. ¿Cada cuánto logras levantarte de tu sitio?",
                        "Qué bueno que lo tengas presente. ¿Notas cansancio visual, de espalda o mental al final del turno?"),
                a("Cuidado de tus descansos:", "Pausa activa de 2 minutos:"),
                a("- Haz pausas cortas cada 60 a 90 minutos para estirarte, tomar agua y descansar la vista (regla 20-20-20).\n- Respeta tu hora de almuerzo lejos de la pantalla.",
                        "- Gira hombros hacia atrás 10 veces, inclina suave el cuello a cada lado y camina 2 minutos."),
                a("¿Tienes espacio en tu jornada para tomar esas pausas cortas?", "¿Te molesta alguna zona física en particular?"),
                a("¿Cómo desconectarme después del trabajo?", "Me duele la espalda", "Dame otra idea"),
                Flow.NONE));

        add(m, new Topic("desconexion", "rest",
                a("desconect", "fuera del horario", "fin de semana", "vacacion", "whatsapp del trabajo", "mensajes del trabajo", "llevo trabajo a casa", "pienso en el trabajo", "no paro de pensar"),
                a("Soltar la mente al cerrar el turno cuesta bastante. ¿Te cuesta más dejar de mirar mensajes o dejar de pensar en los pendientes?",
                        "Proteger tu tiempo fuera de horario es clave para descansar. ¿Qué suele interrumpir tu desconexión?"),
                a("Ideas para cerrar mejor la jornada:", "Cuando la mente sigue dando vueltas:"),
                a("- Haz un cierre de 3 minutos anotando lo que harás mañana y silencia chats laborales fuera de horario cuando corresponda.\n- Cambia de actividad al terminar para marcar el corte.",
                        "- Si aparece un pendiente en tu mente por la noche, anótalo en una nota rápida para mañana y suéltalo por hoy."),
                a("¿Qué actividad disfrutas hacer en tu tiempo libre?", "¿Eso te está afectando también el sueño?"),
                a("Últimamente duermo mal", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("familia", "communication",
                a("familia", "pareja", "=hijo", "=hija", "=hijos", "=mama", "=papa", "esposo", "esposa", "enamorad", "novio", "novia", "problemas en casa", "mi casa", "separacion", "divorcio"),
                a("Lo que pasa en casa se siente en todo el día. Si quieres, cuéntame qué está pasando.",
                        "Lamento que haya tensión en lo familiar o personal. ¿Cómo te está afectando esto ahora?"),
                a("Algunas ideas que suelen ayudar:", "Cuidando también tus límites:"),
                a("- Busca un momento tranquilo para hablar desde cómo te sientes, sin reproches rápidos.\n- Pide apoyo a alguien cercano para no cargar todo solo.",
                        "- Si necesitas flexibilidad puntual en el trabajo por un tema familiar, conviene conversarlo a tiempo.\n- Si existe violencia en casa, en Perú la Línea 100 atiende gratis y de forma confidencial."),
                a("¿Pudiste conversar de esto con la persona involucrada?", "¿Cómo te sientes hoy con todo esto?"),
                a("Dame otra idea", "Solo quiero seguir hablando", "Hablemos de otra cosa"),
                Flow.PROBLEM));

        add(m, new Topic("economia", "workload",
                a("dinero", "deuda", "=plata", "sueldo", "=pago", "=pagos", "gasto", "econom", "financ", "prestamo", "no me alcanza la plata", "no llego a fin de mes"),
                a("Las preocupaciones de dinero generan bastante peso mental. ¿Es un imprevisto de este mes o algo que viene acumulándose?",
                        "Entiendo esa preocupación. ¿Qué es lo que más te inquieta resolver primero?"),
                a("Pasos concretos para recuperar claridad:", "Si hay deudas apretando:"),
                a("- Anota tus ingresos y gastos fijos del mes para ver el panorama real en una hoja.\n- Separa lo indispensable de lo que puede pausarse temporalmente.",
                        "- Ordena las deudas por fecha e interés, y consulta opciones de reprogramación antes de entrar en mora."),
                a("¿Ya tienes anotados tus gastos fijos del mes?", "¿Cómo está afectando esto tu descanso?"),
                a("Dame otra idea", "Últimamente duermo mal", "Hablemos de otra cosa"),
                Flow.PROBLEM));

        add(m, new Topic("duelo", "communication",
                a("duelo", "fallec", "murio", "perdi a", "perdida de", "extrano a", "se fue mi", "funeral", "velorio"),
                a("Lo siento muchísimo. Perder a alguien querido duele profundamente; si quieres hablar de esa persona o de cómo te sientes hoy, te escucho.",
                        "Te acompaño en este momento difícil. No hay prisa por estar bien rápido; ¿cómo han sido estos días para ti?"),
                a("Algunas ideas suaves para acompañarte:", "En lo laboral durante un duelo:"),
                a("- Permítete vivir tu proceso a tu ritmo y apóyate en familia o amistades cercanas.\n- Mantén solo rutinas básicas (comer, hidratarte, descansar).",
                        "- Comentar a tu coordinación lo que estás pasando permite ajustar expectativas.\n- Si el dolor te abruma durante mucho tiempo, un acompañamiento psicológico en duelo ayuda mucho."),
                a("¿Tienes personas cerca que te estén acompañando estos días?", "¿Quieres contarme un poco más?"),
                a("Solo quiero seguir hablando", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("salud", "rest",
                a("dolor", "espalda", "cuello", "cabeza", "postura", "=salud", "enferm", "=cuerpo", "=ojos", "migrana", "contractura", "me duele"),
                a("Qué incómodo estar con malestar físico. ¿Desde cuándo tienes esa molestia?",
                        "El cuerpo avisa cuando algo necesita atención. ¿Pasas muchas horas sentado o frente a pantallas?"),
                a("Ajustes básicos de ergonomía y alivio:", "Cuándo consultar a un médico:"),
                a("- Ajusta la pantalla a la altura de tus ojos, apoya bien espalda y pies, y estira cuello y hombros cada hora.\n- Hidrátate bien; la deshidratación agrava los dolores de cabeza.",
                        "- Si el dolor es intenso, persistente o viene con otros síntomas, lo más seguro es pasar consulta médica."),
                a("¿La molestia empeora al final del turno?", "¿Sueles hacer pausas cortas para estirarte?"),
                a("¿Qué pausas activas puedo hacer?", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("habitos", "rest",
                a("aliment", "=comer", "comida", "=agua", "hidrat", "hacer ejercicio", "=deporte", "=caminar", "gimnasio", "habito", "vida sana", "saludable", "actividad fisica"),
                a("Mejorar hábitos diarios da resultados reales. ¿Qué hábito te gustaría empezar a cuidar primero?",
                        "Buena iniciativa. ¿Qué es lo que más te cuesta mantener durante la semana?"),
                a("Cómo construir un hábito sin abandonarlo:", "Cambios pequeños de alto impacto:"),
                a("- Empieza en versión mínima (10 minutos de caminata o una botella de agua en tu escritorio) y súbelo poco a poco.\n- Conéctalo a una rutina que ya haces cada día.",
                        "- Respetar tus horarios de comida e hidratación estabiliza energía y concentración durante la tarde."),
                a("¿En qué momento del día te resulta más realista incluirlo?", "¿Cómo vienes con el sueño?"),
                a("Dame otra idea", "Últimamente duermo mal", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("evaluacion", "time",
                a("=kpi", "evaluac", "ranking", "puntaje", "=meta", "=metas", "=nota", "rendimiento", "desempeno", "calificacion", "mis puntos"),
                a("Las metas y evaluaciones pueden generar presión. ¿Hay algún indicador o resultado reciente que te preocupe?",
                        "Entiendo. ¿Sientes que la meta es alta o que falta claridad sobre cómo se mide?"),
                a("Cómo llevar tus metas con menos presión:", "Si un resultado no fue el esperado:"),
                a("- Divide la meta semanal en avances diarios pequeños y regístralos al cierre de cada día.\n- Si algún criterio no está claro, consúltalo a tiempo con tu supervisor.",
                        "- Toma el resultado como información para ajustar un solo punto concreto la próxima semana, no como un juicio personal."),
                a("¿Qué indicador te está costando más cumplir?", "¿Quieres organizar tus prioridades de hoy?"),
                a("Ordenar mis pendientes", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("cambios", "time",
                a("cambio", "incertidumbre", "no se que pasara", "nuevo cargo", "renunci", "despid", "contrato", "futuro", "mudanza", "inestabil"),
                a("La incertidumbre agota bastante. ¿Qué cambio estás viviendo o te preocupa ahora?",
                        "Es muy humano inquietarse cuando el panorama no está claro. ¿Qué parte de esto te pesa más?"),
                a("Ideas frente a la incertidumbre:", "Si estás evaluando una decisión importante:"),
                a("- Separa lo que sí puedes controlar hoy de lo que todavía no se define.\n- Apóyate en hechos concretos, no en rumores.",
                        "- Anota pros y contras en frío y evita tomar decisiones grandes en medio de mucho cansancio o molestia."),
                a("¿Qué parte de esta situación sí depende de ti hoy?", "¿Quieres que lo ordenemos paso a paso?"),
                a("Resolver un problema paso a paso", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.PROBLEM));

        add(m, new Topic("logro", "time",
                a("feliz", "=contento", "=contenta", "logre", "alegr", "orgullos", "me fue bien", "=gane", "me ascendieron", "me felicitaron", "buen dia"),
                a("¡Qué buena noticia! ¿Qué fue lo que lograste o qué salió tan bien hoy?",
                        "Me alegra mucho leerte así. ¿Qué fue lo que más disfrutaste de ese momento?"),
                a("Para disfrutar y sostener esa energía:", "Un buen hábito tras un logro:"),
                a("- Reconoce qué hiciste bien para lograrlo y compártelo con alguien que aprecies.",
                        "- Anota ese avance; en días pesados te recuerda lo que sí has conseguido."),
                a("¿Con quién te gustaría celebrarlo o compartirlo?", "¿Hay alguna nueva meta que te ilusione ahora?"),
                a("Hablemos de otra cosa", "Gracias"),
                Flow.NONE));

        add(m, new Topic("relajacion", "rest",
                a("respir", "relaj", "calmar", "calmarme", "meditar", "meditacion", "tranquiliz", "necesito paz", "bajar revoluciones"),
                a("Darte unos minutos para bajar revoluciones siempre ayuda. ¿Prefieres un ejercicio guiado corto o ideas rápidas para relajarte?",
                        "Buena decisión tomarte una pausa. ¿Qué te tiene tenso en este momento?"),
                a("Ideas rápidas para bajar revoluciones:", "Otra pausa breve de 3 minutos:"),
                a("- Suelta mandíbula, frente y hombros de forma consciente mientras escuchas una canción tranquila.",
                        "- Cierra los ojos 2 minutos, apoya la espalda y deja que los pensamientos pasen sin seguirlos.",
                        "- La respiración 4-7-8 (inhalar en 4, sostener 7, exhalar en 8) ayuda a relajar el cuerpo rápido."),
                a("¿Cómo te sientes ahora del 1 al 10?", "¿Quieres probar un ejercicio breve?"),
                a("Ejercicio de anclaje", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.BREATHING));

        add(m, new Topic("acoso", "communication",
                a("acoso", "hostig", "bullying", "maltrato", "humill", "discrimin", "falta de respeto", "me faltan el respeto", "burla", "intimid"),
                a("Lamento mucho que estés viviendo eso; mereces respeto siempre y no es tu culpa. ¿Esto ocurrió una vez o viene repitiéndose?",
                        "Lo que cuentas es serio. ¿Tienes a alguien de confianza en la empresa con quien puedas comentarlo?"),
                a("Pasos concretos para protegerte:", "Canales de respaldo:"),
                a("- Registra fechas, horas, hechos exactos, mensajes y posibles testigos.\n- Prioriza comunicarte por canales escritos cuando sea posible y repórtalo por el canal interno seguro.",
                        "- Recuerda que tienes derecho a un entorno libre de maltrato. En Perú también puedes orientarte en SUNAFIL o en la Línea 100 ante violencia o acoso."),
                a("¿Necesitas pensar cómo documentarlo o a quién acudir primero?", "¿Cómo te sientes ahora mismo?"),
                a("Dame otra idea", "Solo quiero seguir hablando", "Hablemos de otra cosa"),
                Flow.PROBLEM));

        add(m, new Topic("estudios", "time",
                a("universidad", "estudi", "examen", "parcial", "tesis", "clases", "instituto", "ciclo", "carrera", "practicas y estudios", "estudiar y trabajar"),
                a("Combinar estudios con trabajo o prácticas exige bastante. ¿Qué te está costando más esta semana: el horario o el cansancio?",
                        "Es un ritmo exigente. ¿Estás en semana de exámenes o entregas importantes?"),
                a("Ideas para equilibrar estudios y trabajo:", "Para no quemarte durante el ciclo:"),
                a("- Usa bloques cortos de 25 a 30 minutos para repasar en lugar de esperar tardes enteras libres.\n- Avisa con anticipación a tu coordinación cuando tengas semana de exámenes.",
                        "- Protege tus horas de sueño antes de evaluaciones y reserva al menos medio día libre a la semana."),
                a("¿En qué horario te rinde mejor estudiar?", "¿Quieres que ordenemos tus entregas de esta semana?"),
                a("Ordenar mis pendientes", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.PRIORITIZE));

        add(m, new Topic("entorno", "workload",
                a("teletrabajo", "remoto", "oficina", "espacio de trabajo", "ruido", "silla", "computadora", "internet lento", "herramienta", "condiciones de trabajo", "clima laboral"),
                a("El espacio y las herramientas influyen mucho en el bienestar diario. ¿Qué aspecto de tu entorno te está incomodando más?",
                        "Trabajar con incomodidades desgasta sin que uno se dé cuenta. ¿Estás en presencial, remoto o híbrido?"),
                a("Ajustes rápidos para tu espacio:", "Cuando falta una herramienta:"),
                a("- Mantén despejada el área directa del escritorio, cuida la luz y separa físicamente tu zona de trabajo del lugar de descanso si estás en casa.",
                        "- Describe el bloqueo concreto y cómo afecta tus entregas para solicitar apoyo al área correspondiente."),
                a("¿Ya pudiste reportar esa necesidad?", "¿Esto también te genera malestar físico?"),
                a("Me duele la espalda", "Dame otra idea", "Hablemos de otra cosa"),
                Flow.NONE));

        add(m, new Topic("liderazgo", "communication",
                a("acompanar", "liderazgo", "mi equipo", "colaborador sobrecargado", "equipo sobrecargado", "motivar al equipo", "clima del equipo", "feedback al equipo", "gestionar equipo", "apoyar al equipo"),
                a("Acompañar al equipo cuidando su privacidad y claridad operativa es clave. ¿Qué señal principal estás viendo en tu equipo?",
                        "Buena pregunta de gestión. ¿Se trata de carga laboral alta, tensión de comunicación o desmotivación?"),
                a("Cómo acompañar a un colaborador sobrecargado:", "Prácticas saludables de liderazgo:"),
                a("- Revisa prioridades 1 a 1 en privado y define juntos qué puede posponerse o redistribuirse.\n- Pregunta qué obstáculo le está quitando más tiempo esta semana, sin exponerlo frente al grupo.",
                        "- Reconoce avances concretos además de dar correcciones y respeta los horarios de descanso fuera de jornada."),
                a("¿Prefieres ideas para una reunión 1 a 1 o una acción grupal?", "¿Qué área necesita más apoyo ahora?"),
                a("¿Cómo organizar un taller de bienestar participativo?", "Dame otra idea", "¿Cómo interpretar tendencias de bienestar sin exponer privacidad?"),
                Flow.NONE));

        add(m, new Topic("talleres", "activity",
                a("organizar una actividad", "organizar un taller", "planificar una actividad", "taller de bienestar", "dinamica grupal", "actividad de bienestar", "implementar pausas", "charla de bienestar"),
                a("Las actividades breves y voluntarias dentro del horario laboral suelen tener mucha mejor acogida. ¿Qué objetivo principal buscas con la próxima actividad?",
                        "Excelente iniciativa. ¿La planean presencial, virtual o híbrida?"),
                a("Estructura práctica para una actividad de bienestar:", "Ideas cortas con buena participación:"),
                a("- Define un tema concreto (pausas activas, ergonomía u organización) y una duración realista de 20 a 45 minutos dentro de la jornada.\n- Comunica fecha y beneficio con 48 horas de anticipación.",
                        "- Pausas activas de 10 minutos dos veces por semana o micro-espacios voluntarios para detectar trabas operativas."),
                a("¿Qué horario le resulta menos disruptivo al equipo?", "¿Quieres ideas para comunicar la convocatoria?"),
                a("¿Cómo mejorar la comunicación del equipo?", "Dame otra idea", "¿Cómo acompañar a un colaborador sobrecargado?"),
                Flow.NONE));

        add(m, new Topic("tendencias", "trends",
                a("tendencia", "tendencias", "indicadores de bienestar", "participacion agregada", "privacidad", "anonimato", "interpretar", "metricas de bienestar"),
                a("Leer tendencias agregadas ayuda a actuar de forma preventiva sin invadir la privacidad individual. ¿Qué indicador o período estás revisando?",
                        "Muy buen criterio respetar el anonimato. ¿Qué patrón te llamó la atención?"),
                a("Claves para interpretar tendencias de bienestar:", "Cómo pasar de tendencias a mejoras:"),
                a("- Compara la evolución entre meses en vez de sacar conclusiones de un solo punto.\n- Recuerda que la participación refleja uso del canal, no un diagnóstico clínico; respeta siempre el mínimo de anonimato.",
                        "- Diseña una acción colectiva para el eje con mayor oportunidad y comunica al equipo qué cambió gracias a su participación."),
                a("¿Qué dimensión organizacional quieren fortalecer este mes?", "¿Prefieres ideas de comunicación o una actividad preventiva?"),
                a("¿Cómo organizar un taller de bienestar participativo?", "Dame otra idea", "¿Cómo acompañar a un colaborador sobrecargado?"),
                Flow.NONE));

        return Collections.unmodifiableMap(m);
    }
}
