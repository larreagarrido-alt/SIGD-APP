package pe.net.ws.kpiweb.features.collaborator.wellness;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.AccountMemory;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatMessage;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatSession;

/**
 * Almacenamiento local protegido y estrictamente separado por cuenta (id_usuario + rol)
 * para el historial multi-sesión y la memoria duradera del Asistente de Bienestar.
 *
 * - Cifra los datos con AES-256-GCM mediante AndroidKeyStore antes de guardarlos en SharedPreferences.
 * - Excluido de Android Auto Backup y transferencia de dispositivos en backup_rules.xml y data_extraction_rules.xml.
 * - Nunca registra contenido en Logcat ni lo envía a ningún servidor.
 *
 * @author Jadiel - Equipo de desarrollo SIGD
 */
public final class WellnessChatHistoryStore {

    public static final int MAX_MESSAGES = 120;
    private static final String PREF_SECURE = "sigd_wellness_secure_v2";
    private static final String PREF_LEGACY_HIST = "sigd_wellness_chat_history_v1";
    private static final String PREF_LEGACY_MEM = "sigd_wellness_chat_mem_v1";
    private static final String KEY_ALIAS = "sigd.wellness.chat.v2";

    public static final class MessageEntry {
        public final boolean fromUser;
        public final String text;
        public final boolean urgent;
        public final long timestampMs;

        public MessageEntry(boolean fromUser, String text, boolean urgent, long timestampMs) {
            this.fromUser = fromUser;
            this.text = text == null ? "" : text;
            this.urgent = urgent;
            this.timestampMs = timestampMs;
        }
    }

    private WellnessChatHistoryStore() {}

    /** Construye la clave de aislamiento estricta por cuenta autenticada y rol. */
    @Nullable
    public static String scopeKey(boolean adminRole, int userId) {
        if (userId <= 0) return null;
        return (adminRole ? "admin_" : "collab_") + userId;
    }

    /** Carga la memoria completa (sesiones + preferencias duraderas) de UNA cuenta autenticada. */
    public static AccountMemory loadAccountMemory(Context context, @Nullable String scopeKey) {
        if (context == null || scopeKey == null || scopeKey.trim().isEmpty()) {
            return new AccountMemory();
        }
        SharedPreferences secure = context.getApplicationContext()
                .getSharedPreferences(PREF_SECURE, Context.MODE_PRIVATE);
        String enc = secure.getString("acct_" + scopeKey, "");
        if (!enc.isEmpty()) {
            String plain = decrypt(enc);
            if (!plain.isEmpty()) {
                return WellnessMemoryModel.fromJson(plain);
            }
        }
        // Migración única y segura desde formato v1 en texto plano (eliminándolo al migrar)
        AccountMemory migrated = migrateLegacyIfPresent(context, scopeKey);
        if (migrated != null) {
            saveAccountMemory(context, scopeKey, migrated);
            return migrated;
        }
        return new AccountMemory();
    }

    /** Guarda de forma cifrada la memoria y sesiones de UNA cuenta autenticada. */
    public static void saveAccountMemory(Context context, @Nullable String scopeKey, AccountMemory memory) {
        if (context == null || scopeKey == null || scopeKey.trim().isEmpty() || memory == null) return;
        memory.trimLimits();
        String json = WellnessMemoryModel.toJson(memory);
        String payload = encrypt(json);
        if (payload.isEmpty()) return;
        SharedPreferences secure = context.getApplicationContext()
                .getSharedPreferences(PREF_SECURE, Context.MODE_PRIVATE);
        secure.edit().putString("acct_" + scopeKey, payload).apply();
    }

    /** Borra por completo sesiones y memoria duradera de UNA sola cuenta autenticada. */
    @android.annotation.SuppressLint("ApplySharedPref")
    public static void deleteAllForAccount(Context context, @Nullable String scopeKey) {
        if (context == null || scopeKey == null || scopeKey.trim().isEmpty()) return;
        Context app = context.getApplicationContext();
        app.getSharedPreferences(PREF_SECURE, Context.MODE_PRIVATE).edit().remove("acct_" + scopeKey).commit();
        app.getSharedPreferences(PREF_LEGACY_HIST, Context.MODE_PRIVATE).edit().remove("hist_" + scopeKey).commit();
        app.getSharedPreferences(PREF_LEGACY_MEM, Context.MODE_PRIVATE).edit().remove(scopeKey).commit();
    }

    @Nullable
    private static AccountMemory migrateLegacyIfPresent(Context context, String scopeKey) {
        Context app = context.getApplicationContext();
        SharedPreferences oldHist = app.getSharedPreferences(PREF_LEGACY_HIST, Context.MODE_PRIVATE);
        SharedPreferences oldMem = app.getSharedPreferences(PREF_LEGACY_MEM, Context.MODE_PRIVATE);
        String rawHist = oldHist.getString("hist_" + scopeKey, "");
        String rawMem = oldMem.getString(scopeKey, "");
        if (rawHist.isEmpty() && rawMem.isEmpty()) return null;

        AccountMemory mem = new AccountMemory();
        if (!rawMem.isEmpty()) {
            for (String line : rawMem.split("\n")) {
                String[] p = line.split("\t");
                if (p.length == 2 && "N".equals(p[0])) mem.preferredName = p[1];
                else if (p.length == 3 && "T".equals(p[0])) {
                    try { mem.tipScores.put(p[1], Integer.parseInt(p[2])); } catch (NumberFormatException ignored) {}
                }
            }
        }
        List<MessageEntry> legacyMsgs = deserialize(rawHist);
        if (!legacyMsgs.isEmpty()) {
            long firstTs = legacyMsgs.get(0).timestampMs > 0 ? legacyMsgs.get(0).timestampMs : System.currentTimeMillis();
            long lastTs = legacyMsgs.get(legacyMsgs.size() - 1).timestampMs > 0
                    ? legacyMsgs.get(legacyMsgs.size() - 1).timestampMs : firstTs;
            ChatSession s = new ChatSession("legacy_" + firstTs, firstTs, lastTs, "", "");
            for (MessageEntry e : legacyMsgs) {
                s.messages.add(new ChatMessage(e.fromUser, e.text, e.urgent, "", e.timestampMs, false));
            }
            mem.sessions.add(s);
            mem.activeSessionId = s.sessionId;
        }
        oldHist.edit().remove("hist_" + scopeKey).apply();
        oldMem.edit().remove(scopeKey).apply();
        return mem;
    }

    private static String encrypt(String plaintext) {
        try {
            SecretKey key = getOrCreateKey();
            if (key == null) return "";
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            byte[] cipherBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] packed = new byte[iv.length + cipherBytes.length];
            System.arraycopy(iv, 0, packed, 0, iv.length);
            System.arraycopy(cipherBytes, 0, packed, iv.length, cipherBytes.length);
            return "v2:" + Base64.encodeToString(packed, Base64.NO_WRAP);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String decrypt(String stored) {
        try {
            if (stored == null || !stored.startsWith("v2:")) return "";
            byte[] packed = Base64.decode(stored.substring(3), Base64.NO_WRAP);
            if (packed.length < 29) return "";
            SecretKey key = getOrCreateKey();
            if (key == null) return "";
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, packed, 0, 12));
            return new String(cipher.doFinal(packed, 12, packed.length - 12), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return "";
        }
    }

    @Nullable
    private static SecretKey getOrCreateKey() {
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (!store.containsAlias(KEY_ALIAS)) {
                KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build());
                generator.generateKey();
            }
            return (SecretKey) store.getKey(KEY_ALIAS, null);
        } catch (Exception ignored) {
            return null;
        }
    }

    // ---------------------------------------------------------------------
    // Compatibilidad de utilidades JSON de historial simple (pruebas unitarias)
    // ---------------------------------------------------------------------

    public static List<MessageEntry> load(Context context, String scopeKey) {
        AccountMemory mem = loadAccountMemory(context, scopeKey);
        List<MessageEntry> out = new ArrayList<>();
        ChatSession active = mem.findSession(mem.activeSessionId);
        if (active == null && !mem.sessions.isEmpty()) active = mem.sessions.get(0);
        if (active != null) {
            for (ChatMessage m : active.messages) {
                out.add(new MessageEntry(m.fromUser, m.text, m.urgent, m.timestampMs));
            }
        }
        return out;
    }

    public static void clear(Context context, String scopeKey) {
        AccountMemory mem = loadAccountMemory(context, scopeKey);
        mem.deleteSession(mem.activeSessionId);
        saveAccountMemory(context, scopeKey, mem);
    }

    public static String serialize(@Nullable List<MessageEntry> entries) {
        JsonArray arr = new JsonArray();
        if (entries != null && !entries.isEmpty()) {
            int start = Math.max(0, entries.size() - MAX_MESSAGES);
            for (int i = start; i < entries.size(); i++) {
                MessageEntry e = entries.get(i);
                if (e == null || e.text.trim().isEmpty()) continue;
                JsonObject obj = new JsonObject();
                obj.addProperty("u", e.fromUser);
                obj.addProperty("t", e.text);
                if (e.urgent) obj.addProperty("g", true);
                obj.addProperty("ts", e.timestampMs);
                arr.add(obj);
            }
        }
        return arr.toString();
    }

    public static List<MessageEntry> deserialize(@Nullable String rawJson) {
        List<MessageEntry> out = new ArrayList<>();
        if (rawJson == null || rawJson.trim().isEmpty()) return out;
        try {
            JsonElement parsed = JsonParser.parseString(rawJson);
            if (!parsed.isJsonArray()) return out;
            JsonArray arr = parsed.getAsJsonArray();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String text = obj.has("t") && !obj.get("t").isJsonNull() ? obj.get("t").getAsString() : "";
                if (text.trim().isEmpty()) continue;
                boolean fromUser = obj.has("u") && !obj.get("u").isJsonNull() && obj.get("u").getAsBoolean();
                boolean urgent = obj.has("g") && !obj.get("g").isJsonNull() && obj.get("g").getAsBoolean();
                long ts = obj.has("ts") && !obj.get("ts").isJsonNull() ? obj.get("ts").getAsLong() : 0L;
                out.add(new MessageEntry(fromUser, text, urgent, ts));
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        return out;
    }
}
