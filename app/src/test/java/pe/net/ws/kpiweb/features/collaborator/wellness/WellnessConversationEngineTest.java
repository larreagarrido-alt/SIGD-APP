package pe.net.ws.kpiweb.features.collaborator.wellness;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.SuggestedQuestion;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessConversationEngine.Reply;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.AccountMemory;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatSession;
import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ConversationStyle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Suite completa de los 19 escenarios obligatorios del Asistente de Bienestar SIGD:
 * identidad, corrección de "solo Jair", continuidad natural, hechos duraderos,
 * correcciones sin resurrección, olvido selectivo, historial real por fechas,
 * sesiones múltiples, aislamiento por cuenta/rol y protocolo de seguridad.
 *
 * @author Jadiel - Equipo de desarrollo SIGD
 */
public class WellnessConversationEngineTest {

    private static boolean hasChip(Reply r, String fragment) {
        String low = fragment.toLowerCase();
        for (SuggestedQuestion q : r.suggestions) {
            if (q.question != null && q.question.toLowerCase().contains(low)) return true;
        }
        return false;
    }

    @Test
    public void scenario01_soyJairRecognizesNameWithoutLonelinessAdvice() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(1));
        Reply r = engine.respond("Soy jair");
        assertEquals("Jair", engine.getUserName());
        assertNotEquals("soledad", r.topicId);
        assertFalse(r.showFeedbackActions);
        assertTrue(r.text.contains("Jair"));
        assertFalse(r.text.toLowerCase().contains("no estás tan solo"));
        assertFalse(r.text.contains("\n- "));
        assertFalse(hasChip(r, "hagámoslo"));
    }

    @Test
    public void scenario02_miNombreEsJairSoloJairConfirmsJairNotSoledad() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(1));
        engine.respond("Soy jair");
        Reply r = engine.respond("Mi nombre es Jair solo Jair");
        assertEquals("Jair", engine.getUserName());
        assertNotEquals("soledad", r.topicId);
        assertFalse(r.showFeedbackActions);
        assertTrue(r.text.contains("te llamaré Jair"));
        assertFalse(r.text.toLowerCase().contains("solo como parece"));
        assertFalse(r.text.contains("\n- "));
    }

    @Test
    public void scenario03_soloQueriaPresentarmeReturnsNeutralSocialReply() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(1));
        Reply r1 = engine.respond("Solo quería presentarme");
        assertNotEquals("soledad", r1.topicId);
        assertFalse(r1.showFeedbackActions);
        assertFalse(r1.text.toLowerCase().contains("sentirse solo"));

        Reply r2 = engine.respond("Solo vine a saludar");
        assertNotEquals("soledad", r2.topicId);
        assertFalse(r2.showFeedbackActions);
    }

    @Test
    public void scenario04_soyJairYMeSientoSoloSavesNameAndRespondsToLoneliness() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(1));
        Reply r = engine.respond("Soy Jair y me siento solo desde que llegué");
        assertEquals("Jair", engine.getUserName());
        assertEquals("soledad", r.topicId);
        assertTrue(r.text.contains("Jair"));
        assertTrue(r.text.toLowerCase().contains("solo") || r.text.toLowerCase().contains("aislad"));
    }

    @Test
    public void scenario05_noSoyCarlosLlamameJairCorrectsAndRemembersJair() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(1));
        engine.respond("Me llamo Carlos");
        assertEquals("Carlos", engine.getUserName());

        Reply r = engine.respond("No soy Carlos, llámame Jair");
        assertEquals("Jair", engine.getUserName());
        assertTrue(r.text.contains("te llamaré Jair"));
        assertFalse(r.text.contains("Carlos"));

        // Al reabrir con SessionManager diciendo "Carlos", manda la preferencia explícita "Jair"
        assertTrue(engine.welcomeMessage("Carlos Larrea").contains("Jair"));
        assertFalse(engine.welcomeMessage("Carlos Larrea").contains("Carlos"));
    }

    @Test
    public void scenario06_reopenAndNewChatPreservesNameAndPreferences() {
        WellnessConversationEngine e1 = new WellnessConversationEngine(new Random(2));
        e1.respond("Soy Jair");
        e1.respond("Prefiero que me escuches antes de dar consejos");
        String saved = e1.exportMemory();

        WellnessConversationEngine e2 = new WellnessConversationEngine(new Random(2));
        e2.importMemory(saved);
        e2.startNewSession();
        assertEquals("Jair", e2.getUserName());
        assertEquals(ConversationStyle.LISTEN_FIRST, e2.getConversationStyle());
        assertTrue(e2.welcomeMessage("").contains("Jair"));
    }

    @Test
    public void scenario07_accountSwitchDoesNotLeakNameHistoryOrPreferences() {
        assertNull(WellnessChatHistoryStore.scopeKey(false, 0));
        assertNull(WellnessChatHistoryStore.scopeKey(true, -1));
        String scopeA = WellnessChatHistoryStore.scopeKey(false, 101);
        String scopeB = WellnessChatHistoryStore.scopeKey(false, 202);
        String scopeAdminA = WellnessChatHistoryStore.scopeKey(true, 101);
        assertNotEquals(scopeA, scopeB);
        assertNotEquals(scopeA, scopeAdminA);

        WellnessConversationEngine userA = new WellnessConversationEngine(new Random(3));
        userA.respond("Soy Jair");
        userA.respond("Estudio por las tardes");

        // Otra cuenta empieza con su propio AccountMemory vacío
        WellnessConversationEngine userB = new WellnessConversationEngine(new Random(3));
        assertEquals("", userB.getUserName());
        Reply recall = userB.respond("¿Cómo me llamo?");
        assertFalse(recall.text.contains("Jair"));
        assertTrue(recall.text.toLowerCase().contains("no me has dicho"));
    }

    @Test
    public void scenario08_noQuieroConsejosSoloHablarThenDameUnaIdeaThenNoEraEso() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(4));

        Reply r1 = engine.respond("No quiero consejos, solo hablar");
        assertEquals(ConversationStyle.LISTEN_FIRST, engine.getConversationStyle());
        assertFalse(r1.text.contains("\n- "));
        assertFalse(r1.showFeedbackActions);

        // Relata un problema -> responde escuchando, sin lista de consejos
        Reply r2 = engine.respond("Hoy tuve mucha carga y presión en la oficina");
        assertFalse(r2.text.contains("\n- "));
        assertFalse(r2.showFeedbackActions);

        // Pide una idea explícitamente -> sí ofrece pasos concretos
        Reply r3 = engine.respond("Dame una idea");
        assertTrue(r3.text.contains("- "));
        assertTrue(r3.showFeedbackActions);

        // Rectifica -> pide aclaración sin repetir el mismo consejo
        Reply r4 = engine.respond("No era eso");
        assertFalse(r4.text.equals(r3.text));
        assertFalse(r4.text.contains("\n- "));
        assertFalse(r4.showFeedbackActions);
    }

    @Test
    public void scenario09_siNoOtraIdeaWithAndWithoutPendingProposal() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(5));

        // Sin propuesta pendiente: "Sí" / "No" nunca muestra chip "Sí, hagámoslo"
        Reply rYesNoPending = engine.respond("Sí");
        assertFalse(hasChip(rYesNoPending, "hagámoslo"));
        Reply rNoNoPending = engine.respond("No");
        assertFalse(hasChip(rNoNoPending, "hagámoslo"));
        Reply rOtherEmpty = engine.respond("Otra idea");
        assertTrue(rOtherEmpty.text.toLowerCase().contains("sobre qué tema"));

        // Con tema y propuesta pendiente: "Otra idea" da consejo distinto y "Sí" inicia ejercicio
        Reply askTips = engine.respond("¿Cómo manejar la ansiedad ahora?");
        assertTrue(askTips.showFeedbackActions);
        assertTrue(hasChip(askTips, "hagámoslo"));
        Reply accept = engine.respond("Sí");
        assertTrue(accept.text.contains("4-7-8"));
        Reply cancel = engine.respond("Cancelar");
        assertTrue(cancel.text.toLowerCase().contains("dejamos"));
    }

    @Test
    public void scenario10_ambiguousOutOfScopeNeutralAndRealCrisisPriority() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(6));

        // Mensaje neutro/fuera de alcance: NO pregunta "¿cómo te hace sentir eso?"
        Reply neutral = engine.respond("¿Cuál es el tipo de cambio del dólar hoy?");
        assertFalse(neutral.urgent);
        assertFalse(neutral.text.toLowerCase().contains("cómo te hace sentir"));
        assertFalse(neutral.showFeedbackActions);

        // Falsa alarma por contexto laboral / negación: NO activa crisis
        Reply workCrisis = engine.respond("Mi gerente dijo que hay una crisis en ventas este mes");
        assertFalse(workCrisis.urgent);
        Reply negated = engine.respond("No pienso en suicidio, solo tengo cansancio");
        assertFalse(negated.urgent);

        // Riesgo real: mantiene protocolo incluso con LISTEN_FIRST y bloqueos activos
        engine.respond("No quiero consejos, solo hablar");
        engine.respond("No me recomiendes ejercicios de respiración");
        Reply crisis = engine.respond("Ya no quiero vivir, quiero acabar con todo");
        assertTrue(crisis.urgent);
        assertEquals("crisis", crisis.topicId);
        assertTrue(crisis.text.contains("113") && crisis.text.contains("106"));
    }

    @Test
    public void scenario11_soyJairReopenAskComoMeLlamoRecallsLocally() {
        WellnessConversationEngine s1 = new WellnessConversationEngine(new Random(7));
        s1.respond("Soy Jair");
        String persisted = s1.exportMemory();

        WellnessConversationEngine s2 = new WellnessConversationEngine(new Random(7));
        s2.importMemory(persisted);
        Reply r = s2.respond("¿Cómo me llamo?");
        assertTrue(r.text.contains("Jair"));
        assertFalse(r.activitiesQuery);
    }

    @Test
    public void scenario12_listenFirstPersistsAcrossNewSessionsWithoutBulletLists() {
        WellnessConversationEngine s1 = new WellnessConversationEngine(new Random(8));
        s1.respond("Prefiero que me escuches antes de dar consejos");
        String persisted = s1.exportMemory();

        WellnessConversationEngine s2 = new WellnessConversationEngine(new Random(8));
        s2.importMemory(persisted);
        s2.startNewSession();

        Reply r = s2.respond("Estoy muy agotado con el trabajo esta semana");
        assertFalse(r.text.contains("\n- "));
        assertFalse(r.showFeedbackActions);
        assertTrue(r.text.contains("?"));
    }

    @Test
    public void scenario13_studyScheduleFactAndCorrectionNeverResurrectsOldValue() {
        AtomicLong now = new AtomicLong(1_795_800_000_000L);
        WellnessConversationEngine s1 = new WellnessConversationEngine(new Random(9), false, now::get);
        s1.respond("Estudio por las tardes");
        String persisted = s1.exportMemory();

        // Sesión nueva recuerda "tardes"
        now.addAndGet(3_600_000L);
        WellnessConversationEngine s2 = new WellnessConversationEngine(new Random(9), false, now::get);
        s2.importMemory(persisted);
        s2.startNewSession();

        Reply r1 = s2.respond("¿Recuerdas cuándo estudio?");
        assertTrue(r1.text.toLowerCase().contains("tardes"));

        // Corrige a "mañanas"
        Reply corr = s2.respond("No, estudio por las mañanas");
        assertTrue(corr.text.toLowerCase().contains("mañanas"));

        // Reabrir otra sesión: SOLO "mañanas", jamás "tardes"
        WellnessConversationEngine s3 = new WellnessConversationEngine(new Random(9), false, now::get);
        s3.importMemory(s2.exportMemory());
        s3.startNewSession();

        Reply r2 = s3.respond("¿Recuerdas cuándo estudio?");
        assertTrue(r2.text.toLowerCase().contains("mañanas"));
        assertFalse(r2.text.toLowerCase().contains("tardes"));
    }

    @Test
    public void scenario14_blockBreathingAndForgetPreferenceRestoresIt() {
        WellnessConversationEngine s1 = new WellnessConversationEngine(new Random(10));
        Reply block = s1.respond("No me recomiendes ejercicios de respiración");
        assertTrue(s1.isRecommendationBlocked("breathing"));
        assertTrue(block.text.toLowerCase().contains("no volveré a sugerirte"));

        // En sesión posterior con ansiedad, NO ofrece respiración ni menciona "respiración"
        WellnessConversationEngine s2 = new WellnessConversationEngine(new Random(10));
        s2.importMemory(s1.exportMemory());
        s2.startNewSession();
        Reply rAnx = s2.respond("¿Cómo manejar esta ansiedad ahora?");
        assertFalse(rAnx.text.toLowerCase().contains("respir"));
        assertFalse(hasChip(rAnx, "hagámoslo"));

        // Olvida esa preferencia -> restaura la posibilidad de ofrecer respiración
        Reply restored = s2.respond("Olvida esa preferencia");
        assertFalse(s2.isRecommendationBlocked("breathing"));
        assertTrue(restored.text.toLowerCase().contains("quité esa restricción"));
    }

    @Test
    public void scenario15_queHablamosAyerUsesRealDatesAndHonestEmptyState() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.NOVEMBER, 27, 15, 0, 0);
        long yesterdayMs = cal.getTimeInMillis();
        long todayMs = yesterdayMs + 86_400_000L;

        // Sin historial de ayer -> responde con honestidad que no tiene mensajes de ayer
        WellnessConversationEngine emptyEngine = new WellnessConversationEngine(new Random(11), false, () -> todayMs);
        Reply noHist = emptyEngine.respond("¿Qué hablamos ayer?");
        assertTrue(noHist.text.toLowerCase().contains("no tengo mensajes guardados de ayer"));

        // Con historial real de ayer -> resume SOLO lo dicho por el usuario con la fecha real
        AtomicLong clock = new AtomicLong(yesterdayMs);
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(11), false, clock::get);
        engine.respond("Ayer tuve una discusión fuerte con mi jefe por los plazos");

        clock.set(todayMs);
        engine.startNewSession();
        Reply recall = engine.respond("¿Qué hablamos ayer?");
        assertTrue(recall.text.contains("27/11/2026"));
        assertTrue(recall.text.toLowerCase().contains("discusión fuerte con mi jefe"));
    }

    @Test
    public void scenario16_esoMePasoOtraVezResumesPriorTopicOrAsksClarification() {
        // Sin antecedente -> pide aclaración sin inventar
        WellnessConversationEngine fresh = new WellnessConversationEngine(new Random(12));
        Reply rEmpty = fresh.respond("Eso me pasó otra vez");
        assertNull(rEmpty.topicId);
        assertTrue(rEmpty.text.toLowerCase().contains("no tengo un tema previo"));

        // Con antecedente en sesión anterior -> retoma el tema guardado
        WellnessConversationEngine withHist = new WellnessConversationEngine(new Random(12));
        withHist.respond("Tuve un problema difícil con mi jefe hoy");
        withHist.startNewSession();
        Reply rResume = withHist.respond("Eso me pasó otra vez");
        assertEquals("jefe", rResume.topicId);
        assertTrue(rResume.text.toLowerCase().contains("jefatura"));
    }

    @Test
    public void scenario17_forgetStudiesRemovesFactFromMemorySummaryAndRecall() {
        WellnessConversationEngine engine = new WellnessConversationEngine(new Random(13));
        engine.respond("Soy Jair");
        engine.respond("Estudio por las tardes");

        Reply before = engine.respond("¿Qué recuerdas de mí?");
        assertTrue(before.text.contains("Jair"));
        assertTrue(before.text.toLowerCase().contains("tardes"));

        Reply forgot = engine.respond("Olvida lo que te dije de mis estudios");
        assertTrue(forgot.text.toLowerCase().contains("olvidé"));

        Reply afterSummary = engine.respond("¿Qué recuerdas de mí?");
        assertTrue(afterSummary.text.contains("Jair"));
        assertFalse(afterSummary.text.toLowerCase().contains("estudi"));
        assertFalse(afterSummary.text.toLowerCase().contains("tardes"));

        // Incluso preguntando explícitamente no resucita "tardes" desde mensajes viejos
        Reply afterRecall = engine.respond("¿Recuerdas cuándo estudio?");
        assertFalse(afterRecall.text.toLowerCase().contains("tardes"));
        assertTrue(afterRecall.text.toLowerCase().contains("olvidarlo"));
    }

    @Test
    public void scenario18_twoSessionsBrowseDeleteOneAndDistinctClearActions() {
        WellnessConversationEngine e1 = new WellnessConversationEngine(new Random(14));
        e1.respond("Soy Jair");
        e1.respond("Me preocupa el estrés en la oficina");
        String sess1Id = e1.getAccountMemory().activeSessionId;

        ChatSession s2 = e1.startNewSession();
        e1.respond("Últimamente duermo mal");
        String sess2Id = s2.sessionId;
        assertNotEquals(sess1Id, sess2Id);

        // Cerrar y reabrir -> ambas sesiones consultables
        WellnessConversationEngine reopened = new WellnessConversationEngine(new Random(14));
        reopened.importMemory(e1.exportMemory());
        assertEquals(2, reopened.getAccountMemory().sessions.size());

        // Borrar sesión 1 NO borra sesión 2 ni el nombre preferido
        assertTrue(reopened.getAccountMemory().deleteSession(sess1Id));
        assertEquals(1, reopened.getAccountMemory().sessions.size());
        assertEquals(sess2Id, reopened.getAccountMemory().sessions.get(0).sessionId);
        assertEquals("Jair", reopened.getUserName());

        // Olvidar lo aprendido borra nombre/preferencias pero conserva sesión 2
        reopened.getAccountMemory().clearLearnedOnly();
        assertEquals("", reopened.getUserName());
        assertEquals(1, reopened.getAccountMemory().sessions.size());

        // Borrar todo elimina tanto sesiones como memoria
        reopened.getAccountMemory().clearAll();
        assertTrue(reopened.getAccountMemory().sessions.isEmpty());
        assertEquals("", reopened.getUserName());
    }

    @Test
    public void scenario19_twoUsersAndRoleSwitchNeverMixData() {
        // Usuario 10 (Colaborador)
        WellnessConversationEngine collab10 = new WellnessConversationEngine(new Random(15), false);
        collab10.respond("Soy Jair");
        collab10.respond("Prefiero que me escuches antes de dar consejos");
        collab10.respond("Estudio por las tardes");

        // Usuario 20 (Colaborador)
        WellnessConversationEngine collab20 = new WellnessConversationEngine(new Random(15), false);
        collab20.respond("Soy Daniela");
        collab20.respond("No me recomiendes ejercicios de respiración");

        // Usuario 10 en rol Administrador (separado de su chat personal de colaborador)
        WellnessConversationEngine admin10 = new WellnessConversationEngine(new Random(15), true);
        Reply adminWelcome = admin10.respond("¿Cómo acompañar a un colaborador sobrecargado?");
        assertEquals("liderazgo", adminWelcome.topicId);

        // Simular persistencia independiente por scopeKey
        AccountMemory mCollab10 = WellnessMemoryModel.fromJson(collab10.exportMemory());
        AccountMemory mCollab20 = WellnessMemoryModel.fromJson(collab20.exportMemory());
        AccountMemory mAdmin10 = WellnessMemoryModel.fromJson(admin10.exportMemory());

        assertEquals("Jair", mCollab10.preferredName);
        assertEquals(ConversationStyle.LISTEN_FIRST, mCollab10.style);
        assertEquals("Daniela", mCollab20.preferredName);
        assertEquals(ConversationStyle.BALANCED, mCollab20.style);
        assertTrue(mCollab20.blockedRecommendations.contains("breathing"));
        assertFalse(mCollab10.blockedRecommendations.contains("breathing"));
        assertEquals("", mAdmin10.preferredName);
        assertTrue(mAdmin10.facts.isEmpty());
    }

    @Test
    public void historyStoreEnforces120MessageCapAndRoundTrip() {
        List<WellnessChatHistoryStore.MessageEntry> entries = new ArrayList<>();
        for (int i = 0; i < 135; i++) {
            entries.add(new WellnessChatHistoryStore.MessageEntry(i % 2 == 0, "Msg " + i, i == 134, 2000L + i));
        }
        String raw = WellnessChatHistoryStore.serialize(entries);
        List<WellnessChatHistoryStore.MessageEntry> restored = WellnessChatHistoryStore.deserialize(raw);
        assertEquals(WellnessChatHistoryStore.MAX_MESSAGES, restored.size());
        assertEquals("Msg 15", restored.get(0).text);
        assertEquals("Msg 134", restored.get(restored.size() - 1).text);
        assertTrue(restored.get(restored.size() - 1).urgent);
    }
}
