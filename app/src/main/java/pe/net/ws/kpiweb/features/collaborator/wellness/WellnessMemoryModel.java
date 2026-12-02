package pe.net.ws.kpiweb.features.collaborator.wellness;

import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Modelo estructurado de memoria duradera e historial multi-sesión del Asistente de Bienestar.
 *
 * Separa claramente:
 * 1) Memoria duradera revisable/borrable: nombre preferido, estilo de conversación,
 *    recomendaciones bloqueadas, hechos declarados explícitamente (con soporte de corrección y
 *    borrado lógico para impedir que recuerdos antiguos reaparezcan) y preferencia de consejos.
 * 2) Historial multi-sesión con fecha/hora real, limitado en tamaño y aislado por cuenta.
 *
 * @author Jadiel - Equipo de desarrollo SIGD
 */
public final class WellnessMemoryModel {

    public static final int MAX_SESSIONS = 25;
    public static final int MAX_MESSAGES_PER_SESSION = 120;
    public static final int MAX_TOTAL_MESSAGES = 300;
    public static final int MAX_FACTS = 30;

    public enum ConversationStyle {
        BALANCED,
        LISTEN_FIRST,
        ACTION_ORIENTED
    }

    /** Recuerdo duradero explícitamente declarado por la persona. */
    public static final class MemoryFact {
        public String id;
        public String type;       // STUDY_SCHEDULE, WORK_SCHEDULE, PERSONAL_FACT, GOAL, TOPIC_NOTE
        public String topic;      // estudios, trabajo, sueno, familia, etc.
        public String content;    // redacción breve verificada
        public String sourceText; // frase original breve del usuario
        public long timestampMs;
        public float confidence;  // 0.0..1.0
        public boolean corrected;
        public boolean deleted;   // tombstone: evita resucitar un hecho borrado desde mensajes viejos

        public MemoryFact(String id, String type, String topic, String content, String sourceText,
                          long timestampMs, float confidence, boolean corrected, boolean deleted) {
            this.id = id == null ? "" : id;
            this.type = type == null ? "PERSONAL_FACT" : type;
            this.topic = topic == null ? "" : topic;
            this.content = content == null ? "" : content;
            this.sourceText = sourceText == null ? "" : sourceText;
            this.timestampMs = timestampMs;
            this.confidence = confidence;
            this.corrected = corrected;
            this.deleted = deleted;
        }
    }

    /** Mensaje individual dentro de una sesión guardada. */
    public static final class ChatMessage {
        public final boolean fromUser;
        public final String text;
        public final boolean urgent;
        public final String topicId;
        public final long timestampMs;
        public final boolean hadTip;

        public ChatMessage(boolean fromUser, String text, boolean urgent,
                           @Nullable String topicId, long timestampMs, boolean hadTip) {
            this.fromUser = fromUser;
            this.text = text == null ? "" : text;
            this.urgent = urgent;
            this.topicId = topicId == null ? "" : topicId;
            this.timestampMs = timestampMs;
            this.hadTip = hadTip;
        }
    }

    /** Sesión de conversación con fecha/hora, título y mensajes propios. */
    public static final class ChatSession {
        public String sessionId;
        public long createdAtMs;
        public long updatedAtMs;
        public String title;
        public String lastTopicId;
        public final List<ChatMessage> messages = new ArrayList<>();

        public ChatSession(String sessionId, long createdAtMs, long updatedAtMs,
                           String title, @Nullable String lastTopicId) {
            this.sessionId = sessionId == null || sessionId.isEmpty() ? UUID.randomUUID().toString() : sessionId;
            this.createdAtMs = createdAtMs;
            this.updatedAtMs = updatedAtMs;
            this.title = title == null ? "" : title;
            this.lastTopicId = lastTopicId == null ? "" : lastTopicId;
        }

        public String displayTitle() {
            if (title != null && !title.trim().isEmpty()) return title.trim();
            SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
            return "Conversación del " + fmt.format(new Date(createdAtMs > 0 ? createdAtMs : System.currentTimeMillis()));
        }

        public int userMessageCount() {
            int n = 0;
            for (ChatMessage m : messages) {
                if (m.fromUser) n++;
            }
            return n;
        }
    }

    /** Estado completo persistido para UNA sola cuenta autenticada (collab_<id> o admin_<id>). */
    public static final class AccountMemory {
        public String preferredName = "";
        public ConversationStyle style = ConversationStyle.BALANCED;
        public final Set<String> blockedRecommendations = new HashSet<>();
        public String lastPreferenceAction = ""; // Ej. "blocked:breathing" o "style:LISTEN_FIRST"
        public final Map<String, MemoryFact> facts = new LinkedHashMap<>();
        public final Map<String, Integer> tipScores = new HashMap<>();
        public final Map<String, Map<String, Integer>> learnedAliases = new HashMap<>();
        public final List<ChatSession> sessions = new ArrayList<>();
        public String activeSessionId = "";

        public ChatSession getOrCreateActiveSession(long nowMs) {
            ChatSession found = findSession(activeSessionId);
            if (found != null) return found;
            if (!sessions.isEmpty()) {
                activeSessionId = sessions.get(0).sessionId;
                return sessions.get(0);
            }
            return startNewSession(nowMs);
        }

        public ChatSession startNewSession(long nowMs) {
            // Si la sesión actual ya está vacía (solo bienvenida sin mensajes del usuario), reutilizarla
            ChatSession existing = findSession(activeSessionId);
            if (existing != null && existing.userMessageCount() == 0) {
                existing.updatedAtMs = nowMs;
                return existing;
            }
            ChatSession fresh = new ChatSession(UUID.randomUUID().toString(), nowMs, nowMs, "", "");
            sessions.add(0, fresh);
            activeSessionId = fresh.sessionId;
            trimLimits();
            return fresh;
        }

        @Nullable
        public ChatSession findSession(@Nullable String sessionId) {
            if (sessionId == null || sessionId.isEmpty()) return null;
            for (ChatSession s : sessions) {
                if (sessionId.equals(s.sessionId)) return s;
            }
            return null;
        }

        public boolean deleteSession(@Nullable String sessionId) {
            if (sessionId == null || sessionId.isEmpty()) return false;
            boolean removed = false;
            for (int i = sessions.size() - 1; i >= 0; i--) {
                if (sessionId.equals(sessions.get(i).sessionId)) {
                    sessions.remove(i);
                    removed = true;
                }
            }
            if (sessionId.equals(activeSessionId)) {
                activeSessionId = sessions.isEmpty() ? "" : sessions.get(0).sessionId;
            }
            return removed;
        }

        /** Borra únicamente lo aprendido (nombre, estilo, bloqueos, hechos, puntajes y alias), conservando sesiones. */
        public void clearLearnedOnly() {
            preferredName = "";
            style = ConversationStyle.BALANCED;
            blockedRecommendations.clear();
            lastPreferenceAction = "";
            facts.clear();
            tipScores.clear();
            learnedAliases.clear();
        }

        /** Borra absolutamente todo el historial y la memoria duradera de esta cuenta. */
        public void clearAll() {
            clearLearnedOnly();
            sessions.clear();
            activeSessionId = "";
        }

        public void upsertFact(String id, String type, String topic, String content,
                               String sourceText, long nowMs, boolean isCorrection) {
            MemoryFact existing = facts.get(id);
            boolean corrected = isCorrection || (existing != null && !existing.deleted
                    && !normalize(existing.content).equals(normalize(content)));
            facts.put(id, new MemoryFact(id, type, topic, content, sourceText, nowMs, 1.0f, corrected, false));
            trimFacts();
        }

        /** Marca como borrado (tombstone) todo hecho asociado a un tema o texto para evitar resurrecciones. */
        public List<MemoryFact> forgetFactsMatching(String queryNorm, long nowMs) {
            List<MemoryFact> removed = new ArrayList<>();
            for (MemoryFact f : facts.values()) {
                if (f.deleted) continue;
                String fTopic = normalize(f.topic);
                String fContent = normalize(f.content);
                String fType = normalize(f.type);
                if ((!fTopic.isEmpty() && (queryNorm.contains(fTopic) || fTopic.contains(queryNorm)))
                        || (!fContent.isEmpty() && sharesSignificantWord(queryNorm, fContent))
                        || (!fType.isEmpty() && queryNorm.contains(fType))) {
                    f.deleted = true;
                    f.timestampMs = nowMs;
                    removed.add(f);
                }
            }
            return removed;
        }

        public List<MemoryFact> activeFacts() {
            List<MemoryFact> out = new ArrayList<>();
            for (MemoryFact f : facts.values()) {
                if (!f.deleted && !f.content.trim().isEmpty()) out.add(f);
            }
            return out;
        }

        public boolean isTopicDeleted(String topic) {
            String tn = normalize(topic);
            boolean sawAny = false;
            for (MemoryFact f : facts.values()) {
                if (normalize(f.topic).equals(tn)) {
                    sawAny = true;
                    if (!f.deleted) return false;
                }
            }
            return sawAny;
        }

        /** Recupera únicamente mensajes reales del usuario de una fecha calendario específica (ej. ayer). */
        public List<ChatMessage> userMessagesOnCalendarDay(long targetDayMillis) {
            Calendar target = Calendar.getInstance();
            target.setTimeInMillis(targetDayMillis);
            int ty = target.get(Calendar.YEAR);
            int td = target.get(Calendar.DAY_OF_YEAR);

            List<ChatMessage> found = new ArrayList<>();
            Calendar cal = Calendar.getInstance();
            // Orden cronológico antiguo -> reciente
            for (int si = sessions.size() - 1; si >= 0; si--) {
                ChatSession s = sessions.get(si);
                for (ChatMessage m : s.messages) {
                    if (!m.fromUser || m.timestampMs <= 0) continue;
                    cal.setTimeInMillis(m.timestampMs);
                    if (cal.get(Calendar.YEAR) == ty && cal.get(Calendar.DAY_OF_YEAR) == td) {
                        if (!m.topicId.isEmpty() && isTopicDeleted(m.topicId)) continue;
                        found.add(m);
                    }
                }
            }
            return found;
        }

        /** Busca en sesiones anteriores el último mensaje real del usuario sobre un tema concreto (si no fue borrado). */
        @Nullable
        public ChatMessage findLatestUserMessageForTopic(String topicId, @Nullable String excludeCurrentInput) {
            if (topicId == null || topicId.isEmpty() || isTopicDeleted(topicId)) return null;
            String excludeNorm = normalize(excludeCurrentInput);
            for (ChatSession s : sessions) {
                for (int i = s.messages.size() - 1; i >= 0; i--) {
                    ChatMessage m = s.messages.get(i);
                    if (!m.fromUser) continue;
                    if (!topicId.equals(m.topicId)) continue;
                    if (!excludeNorm.isEmpty() && normalize(m.text).equals(excludeNorm)) continue;
                    return m;
                }
            }
            return null;
        }

        /** Devuelve el último tema sustantivo conversado (en esta sesión o sesiones previas), excluyendo temas borrados. */
        @Nullable
        public String findLastSubstantiveTopic(@Nullable String currentSessionId) {
            // Primero buscar en sesión actual
            ChatSession cur = findSession(currentSessionId);
            if (cur != null) {
                String t = lastNonEmptyTopicInSession(cur);
                if (t != null) return t;
            }
            for (ChatSession s : sessions) {
                String t = lastNonEmptyTopicInSession(s);
                if (t != null) return t;
            }
            return null;
        }

        @Nullable
        private String lastNonEmptyTopicInSession(ChatSession s) {
            for (int i = s.messages.size() - 1; i >= 0; i--) {
                ChatMessage m = s.messages.get(i);
                if (m.topicId != null && !m.topicId.isEmpty()
                        && !"activities".equals(m.topicId) && !"crisis".equals(m.topicId)
                        && !isTopicDeleted(m.topicId)) {
                    return m.topicId;
                }
            }
            if (s.lastTopicId != null && !s.lastTopicId.isEmpty()
                    && !"activities".equals(s.lastTopicId) && !"crisis".equals(s.lastTopicId)
                    && !isTopicDeleted(s.lastTopicId)) {
                return s.lastTopicId;
            }
            return null;
        }

        public void trimLimits() {
            while (sessions.size() > MAX_SESSIONS) {
                sessions.remove(sessions.size() - 1);
            }
            for (ChatSession s : sessions) {
                while (s.messages.size() > MAX_MESSAGES_PER_SESSION) {
                    s.messages.remove(0);
                }
            }
            int total = 0;
            for (ChatSession s : sessions) total += s.messages.size();
            while (total > MAX_TOTAL_MESSAGES && sessions.size() > 1) {
                ChatSession oldest = sessions.remove(sessions.size() - 1);
                total -= oldest.messages.size();
            }
        }

        private void trimFacts() {
            while (facts.size() > MAX_FACTS) {
                String firstKey = facts.keySet().iterator().next();
                facts.remove(firstKey);
            }
        }
    }

    private WellnessMemoryModel() {}

    public static String toJson(AccountMemory mem) {
        JsonObject root = new JsonObject();
        root.addProperty("v", 2);
        root.addProperty("preferredName", mem.preferredName == null ? "" : mem.preferredName);
        root.addProperty("style", mem.style == null ? ConversationStyle.BALANCED.name() : mem.style.name());
        root.addProperty("lastPreferenceAction", mem.lastPreferenceAction == null ? "" : mem.lastPreferenceAction);
        root.addProperty("activeSessionId", mem.activeSessionId == null ? "" : mem.activeSessionId);

        JsonArray blocked = new JsonArray();
        for (String b : mem.blockedRecommendations) blocked.add(b);
        root.add("blocked", blocked);

        JsonArray factsArr = new JsonArray();
        for (MemoryFact f : mem.facts.values()) {
            JsonObject fo = new JsonObject();
            fo.addProperty("id", f.id);
            fo.addProperty("type", f.type);
            fo.addProperty("topic", f.topic);
            fo.addProperty("content", f.content);
            fo.addProperty("source", f.sourceText);
            fo.addProperty("ts", f.timestampMs);
            fo.addProperty("conf", f.confidence);
            if (f.corrected) fo.addProperty("corr", true);
            if (f.deleted) fo.addProperty("del", true);
            factsArr.add(fo);
        }
        root.add("facts", factsArr);

        JsonObject tipsObj = new JsonObject();
        for (Map.Entry<String, Integer> e : mem.tipScores.entrySet()) {
            tipsObj.addProperty(e.getKey(), e.getValue());
        }
        root.add("tipScores", tipsObj);

        JsonObject aliasesObj = new JsonObject();
        for (Map.Entry<String, Map<String, Integer>> e : mem.learnedAliases.entrySet()) {
            JsonObject inner = new JsonObject();
            for (Map.Entry<String, Integer> t : e.getValue().entrySet()) {
                inner.addProperty(t.getKey(), t.getValue());
            }
            aliasesObj.add(e.getKey(), inner);
        }
        root.add("aliases", aliasesObj);

        JsonArray sessArr = new JsonArray();
        for (ChatSession s : mem.sessions) {
            JsonObject so = new JsonObject();
            so.addProperty("id", s.sessionId);
            so.addProperty("created", s.createdAtMs);
            so.addProperty("updated", s.updatedAtMs);
            so.addProperty("title", s.title);
            so.addProperty("lastTopic", s.lastTopicId);
            JsonArray msgs = new JsonArray();
            for (ChatMessage m : s.messages) {
                JsonObject mo = new JsonObject();
                mo.addProperty("u", m.fromUser);
                mo.addProperty("t", m.text);
                if (m.urgent) mo.addProperty("g", true);
                if (m.topicId != null && !m.topicId.isEmpty()) mo.addProperty("tp", m.topicId);
                mo.addProperty("ts", m.timestampMs);
                if (m.hadTip) mo.addProperty("tip", true);
                msgs.add(mo);
            }
            so.add("msgs", msgs);
            sessArr.add(so);
        }
        root.add("sessions", sessArr);
        return root.toString();
    }

    public static AccountMemory fromJson(@Nullable String raw) {
        AccountMemory mem = new AccountMemory();
        if (raw == null || raw.trim().isEmpty()) return mem;
        try {
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) return mem;
            JsonObject root = parsed.getAsJsonObject();

            mem.preferredName = str(root, "preferredName");
            String styleName = str(root, "style");
            try {
                if (!styleName.isEmpty()) mem.style = ConversationStyle.valueOf(styleName);
            } catch (IllegalArgumentException ignored) {
                mem.style = ConversationStyle.BALANCED;
            }
            mem.lastPreferenceAction = str(root, "lastPreferenceAction");
            mem.activeSessionId = str(root, "activeSessionId");

            if (root.has("blocked") && root.get("blocked").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("blocked")) {
                    if (el.isJsonPrimitive()) mem.blockedRecommendations.add(el.getAsString());
                }
            }

            if (root.has("facts") && root.get("facts").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("facts")) {
                    if (!el.isJsonObject()) continue;
                    JsonObject fo = el.getAsJsonObject();
                    String id = str(fo, "id");
                    if (id.isEmpty()) continue;
                    mem.facts.put(id, new MemoryFact(
                            id,
                            str(fo, "type"),
                            str(fo, "topic"),
                            str(fo, "content"),
                            str(fo, "source"),
                            lng(fo, "ts"),
                            fo.has("conf") ? fo.get("conf").getAsFloat() : 1.0f,
                            bool(fo, "corr"),
                            bool(fo, "del")));
                }
            }

            if (root.has("tipScores") && root.get("tipScores").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("tipScores").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) {
                        mem.tipScores.put(e.getKey(), Math.max(-3, Math.min(6, e.getValue().getAsInt())));
                    }
                }
            }

            if (root.has("aliases") && root.get("aliases").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("aliases").entrySet()) {
                    if (!e.getValue().isJsonObject()) continue;
                    Map<String, Integer> inner = new HashMap<>();
                    for (Map.Entry<String, JsonElement> t : e.getValue().getAsJsonObject().entrySet()) {
                        if (t.getValue().isJsonPrimitive()) {
                            inner.put(t.getKey(), Math.max(1, Math.min(2, t.getValue().getAsInt())));
                        }
                    }
                    if (!inner.isEmpty()) mem.learnedAliases.put(e.getKey(), inner);
                }
            }

            if (root.has("sessions") && root.get("sessions").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("sessions")) {
                    if (!el.isJsonObject()) continue;
                    JsonObject so = el.getAsJsonObject();
                    ChatSession s = new ChatSession(
                            str(so, "id"),
                            lng(so, "created"),
                            lng(so, "updated"),
                            str(so, "title"),
                            str(so, "lastTopic"));
                    if (so.has("msgs") && so.get("msgs").isJsonArray()) {
                        for (JsonElement mel : so.getAsJsonArray("msgs")) {
                            if (!mel.isJsonObject()) continue;
                            JsonObject mo = mel.getAsJsonObject();
                            String text = str(mo, "t");
                            if (text.trim().isEmpty()) continue;
                            s.messages.add(new ChatMessage(
                                    bool(mo, "u"), text, bool(mo, "g"),
                                    str(mo, "tp"), lng(mo, "ts"), bool(mo, "tip")));
                        }
                    }
                    mem.sessions.add(s);
                }
            }
            mem.trimLimits();
        } catch (Exception ignored) {
            return new AccountMemory();
        }
        return mem;
    }

    private static boolean sharesSignificantWord(String a, String b) {
        String[] parts = a.replaceAll("[^a-z0-9 ]", " ").split("\\s+");
        for (String w : parts) {
            if (w.length() >= 4 && b.contains(w)) return true;
        }
        return false;
    }

    static String normalize(@Nullable String raw) {
        if (raw == null) return "";
        return Normalizer.normalize(raw.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static long lng(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsLong() : 0L;
    }

    private static boolean bool(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() && o.get(k).getAsBoolean();
    }
}
