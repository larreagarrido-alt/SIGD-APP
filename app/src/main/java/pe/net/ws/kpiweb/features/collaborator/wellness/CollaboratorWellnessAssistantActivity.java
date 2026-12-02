package pe.net.ws.kpiweb.features.collaborator.wellness;

import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.network.ApiClient;
import pe.net.ws.kpiweb.core.network.ApiResponse;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessActivityHelper;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessActivityHelper.PublicationStatus;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessActivityHelper.VisibilityScope;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.AssistantRole;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.BlockType;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.ResponseBlock;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.SuggestedQuestion;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Asistente de bienestar — Chat conversacional local con aprendizaje en dispositivo para el Colaborador.
 * - Motor conversacional 100% local (33 temas, memoria de diálogo, ejercicios guiados y protocolo de crisis).
 * - Aprende localmente en el teléfono el vocabulario y los consejos más útiles por usuario.
 * - Conserva consultas en vivo a actividades publicadas y soporte Modo Claro / Modo Oscuro.
 *
 * @author Jadiel - Equipo de desarrollo SIGD
 */
public final class CollaboratorWellnessAssistantActivity extends AppCompatActivity {

    private Call<ApiResponse<JsonObject>> pendingActivitiesCall;
    private WellnessConversationEngine engine;
    private String historyScopeKey;
    private String displayName = "";

    private ScrollView scrollView;
    private LinearLayout messagesContainer;
    private LinearLayout suggestionsContainer;
    private TextView suggestionsTitle;
    private EditText inputField;
    private View sendBtn;
    private View loadingBubble;

    private boolean busy;
    private boolean lastSenderWasAssistant;
    private String token;
    private int userId;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        CollaboratorThemeHelper.applySavedTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.collaborator_activity_wellness_assistant);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        CollaboratorThemeHelper.setupSystemBars(this);

        View rootView = findViewById(R.id.collab_assistant_root);
        if (rootView != null) {
            ViewCompat.setOnApplyWindowInsetsListener(rootView, (view, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
                if (ime.bottom > 0 && scrollView != null) {
                    scrollToBottom();
                }
                return WindowInsetsCompat.CONSUMED;
            });
            ViewCompat.requestApplyInsets(rootView);
        }

        scrollView = findViewById(R.id.collab_assistant_scroll);
        messagesContainer = findViewById(R.id.collab_assistant_messages);
        suggestionsContainer = findViewById(R.id.collab_assistant_suggestions);
        suggestionsTitle = findViewById(R.id.collab_assistant_suggestions_title);
        inputField = findViewById(R.id.collab_assistant_input);
        sendBtn = findViewById(R.id.collab_assistant_btn_send);

        findViewById(R.id.collab_assistant_btn_back).setOnClickListener(v -> finish());
        View btnMenu = findViewById(R.id.collab_assistant_btn_clear);
        if (btnMenu != null) btnMenu.setOnClickListener(v -> showChatOptionsDialog());
        sendBtn.setOnClickListener(v -> sendTypedQuestion());
        inputField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTypedQuestion();
                return true;
            }
            return false;
        });

        bindAuthenticatedAccount();
        CollaboratorThemeHelper.applyReadableTypeface(findViewById(android.R.id.content));
    }

    private void bindAuthenticatedAccount() {
        SessionManager session = new SessionManager(this);
        token = session.getBearerToken();
        userId = session.getUserId();
        displayName = session.getFullName();
        historyScopeKey = WellnessChatHistoryStore.scopeKey(false, userId);

        engine = new WellnessConversationEngine(false);
        if (historyScopeKey != null) {
            engine.attachAccountMemory(WellnessChatHistoryStore.loadAccountMemory(this, historyScopeKey));
        }
        renderActiveSession();
    }

    private void renderActiveSession() {
        messagesContainer.removeAllViews();
        lastSenderWasAssistant = false;

        WellnessMemoryModel.ChatSession active = engine.getAccountMemory()
                .getOrCreateActiveSession(System.currentTimeMillis());
        if (!active.messages.isEmpty()) {
            for (WellnessMemoryModel.ChatMessage entry : active.messages) {
                if (entry.fromUser) {
                    renderUserBubble(entry.text);
                } else {
                    renderAssistantBubble(entry.text, entry.urgent, false);
                }
            }
            renderSuggestedQuestions(engine.resumeSuggestions());
            scrollToBottom();
        } else {
            String welcome = engine.welcomeMessage(displayName);
            active.messages.add(new WellnessMemoryModel.ChatMessage(
                    false, welcome, false, "", System.currentTimeMillis(), false));
            persistAccountMemory();
            renderAssistantBubble(welcome, false, false);
            renderSuggestedQuestions(WellnessConversationEngine.starterSuggestions());
        }
    }

    private void showChatOptionsDialog() {
        int sessionCount = engine.getAccountMemory().sessions.size();
        String[] options = {
                "Nueva conversación",
                "Conversaciones anteriores (" + sessionCount + ")",
                "Ver qué recuerda de mí",
                "Olvidar lo aprendido",
                "Borrar todo el historial y memoria"
        };
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Opciones del chat")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        engine.startNewSession();
                        persistAccountMemory();
                        renderActiveSession();
                    } else if (which == 1) {
                        showSessionsHistoryDialog();
                    } else if (which == 2) {
                        new androidx.appcompat.app.AlertDialog.Builder(this)
                                .setTitle("Qué recuerda de ti")
                                .setMessage(engine.buildMemorySummary())
                                .setPositiveButton("Entendido", null)
                                .show();
                    } else if (which == 3) {
                        confirmForgetLearnedOnly();
                    } else if (which == 4) {
                        confirmDeleteAllHistoryAndMemory();
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void showSessionsHistoryDialog() {
        List<WellnessMemoryModel.ChatSession> sessions = engine.getAccountMemory().sessions;
        if (sessions.isEmpty()) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Conversaciones anteriores")
                    .setMessage("Aún no tienes conversaciones guardadas en esta cuenta.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault());
        String[] labels = new String[sessions.size()];
        String activeId = engine.getAccountMemory().activeSessionId;
        for (int i = 0; i < sessions.size(); i++) {
            WellnessMemoryModel.ChatSession s = sessions.get(i);
            String mark = s.sessionId.equals(activeId) ? " [Actual]" : "";
            labels[i] = s.displayTitle() + " · " + fmt.format(new java.util.Date(s.updatedAtMs))
                    + " (" + s.userMessageCount() + " msg)" + mark;
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Conversaciones guardadas")
                .setItems(labels, (d, index) -> showSingleSessionActions(sessions.get(index)))
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void showSingleSessionActions(WellnessMemoryModel.ChatSession chosen) {
        String[] actions = {"Continuar esta conversación", "Borrar esta conversación"};
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(chosen.displayTitle())
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        engine.openSession(chosen.sessionId);
                        persistAccountMemory();
                        renderActiveSession();
                    } else {
                        new androidx.appcompat.app.AlertDialog.Builder(this)
                                .setTitle("Borrar conversación")
                                .setMessage("¿Eliminar únicamente «" + chosen.displayTitle() + "»? Las demás conversaciones y tus preferencias se conservarán.")
                                .setNegativeButton("Cancelar", null)
                                .setPositiveButton("Borrar", (d2, w2) -> {
                                    engine.getAccountMemory().deleteSession(chosen.sessionId);
                                    persistAccountMemory();
                                    renderActiveSession();
                                })
                                .show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void confirmForgetLearnedOnly() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Olvidar lo aprendido")
                .setMessage("Se borrarán tu nombre preferido, estilo de conversación, exclusiones y datos recordados en esta cuenta. Las conversaciones guardadas permanecerán intactas.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Olvidar", (d, w) -> {
                    engine.getAccountMemory().clearLearnedOnly();
                    engine.resetConversationState();
                    persistAccountMemory();
                    renderSuggestedQuestions(engine.resumeSuggestions());
                })
                .show();
    }

    private void confirmDeleteAllHistoryAndMemory() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Borrar todo")
                .setMessage("Se eliminarán todas tus conversaciones guardadas y toda la memoria aprendida de esta cuenta en este teléfono. Esta acción no se puede deshacer.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Borrar todo", (d, w) -> {
                    WellnessChatHistoryStore.deleteAllForAccount(this, historyScopeKey);
                    engine.attachAccountMemory(new WellnessMemoryModel.AccountMemory());
                    renderActiveSession();
                })
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        CollaboratorThemeHelper.setupSystemBars(this);
        if (!sameAccount()) {
            SessionManager s = new SessionManager(this);
            if (!s.isLoggedIn() || s.getUserId() <= 0) {
                finish();
                return;
            }
            bindAuthenticatedAccount();
        }
    }

    private void renderSuggestedQuestions(List<SuggestedQuestion> questions) {
        suggestionsContainer.removeAllViews();
        if (suggestionsTitle != null) {
            suggestionsTitle.setVisibility(questions == null || questions.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (questions == null || questions.isEmpty()) return;
        int textPrimary = ContextCompat.getColor(this, R.color.collab_text_primary);
        int accentIcon = ContextCompat.getColor(this, R.color.collab_purple_primary);
        int chevronTint = ContextCompat.getColor(this, R.color.collab_text_muted);

        for (int i = 0; i < questions.size(); i++) {
            SuggestedQuestion item = questions.get(i);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackgroundResource(R.drawable.admin_bg_wellness_card);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setPadding(dp(12), dp(11), dp(12), dp(11));

            ImageView icon = new ImageView(this);
            icon.setImageResource(iconForQuestion(item.id));
            icon.setImageTintList(ColorStateList.valueOf(accentIcon));
            chip.addView(icon, new LinearLayout.LayoutParams(dp(17), dp(17)));

            TextView lbl = new TextView(this);
            lbl.setText(item.question);
            lbl.setTextColor(textPrimary);
            lbl.setTextSize(12.5f);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lLp.setMarginStart(dp(10));
            lLp.setMarginEnd(dp(8));
            chip.addView(lbl, lLp);

            ImageView arrow = new ImageView(this);
            arrow.setImageResource(R.drawable.admin_ic_chevron_right);
            arrow.setImageTintList(ColorStateList.valueOf(chevronTint));
            chip.addView(arrow, new LinearLayout.LayoutParams(dp(15), dp(15)));

            chip.setOnClickListener(v -> handleQuestion(item.question));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.topMargin = dp(8);
            suggestionsContainer.addView(chip, lp);
        }
        CollaboratorThemeHelper.applyReadableTypeface(suggestionsContainer);
    }

    @DrawableRes
    private static int iconForQuestion(String id) {
        if ("time".equals(id)) return R.drawable.collaborator_ic_clock;
        if ("workload".equals(id)) return R.drawable.collab_ic_notif_clipboard_check;
        if ("communication".equals(id)) return R.drawable.collab_ic_notif_heart_handshake;
        if ("rest".equals(id)) return R.drawable.collab_ic_heart_pulse;
        return R.drawable.admin_ic_calendar_heart;
    }

    private void sendTypedQuestion() {
        String text = inputField.getText().toString().trim();
        if (text.isEmpty()) {
            inputField.setError("Escribe una consulta");
            return;
        }
        inputField.setText("");
        handleQuestion(text);
    }

    private void handleQuestion(String question) {
        if (busy) return;
        renderUserBubble(question);

        WellnessConversationEngine.Reply reply = engine.respond(question);
        if (reply.clearHistoryRequested) {
            persistAccountMemory();
            messagesContainer.removeAllViews();
            lastSenderWasAssistant = false;
            renderAssistantBubble(reply.text, false, false);
            renderSuggestedQuestions(reply.suggestions);
            return;
        }

        if (reply.activitiesQuery) {
            WellnessMemoryModel.ChatSession active = engine.getAccountMemory()
                    .getOrCreateActiveSession(System.currentTimeMillis());
            active.messages.add(new WellnessMemoryModel.ChatMessage(
                    true, question, false, "activities", System.currentTimeMillis(), false));
            persistAccountMemory();
            renderSuggestedQuestions(CollaboratorWellnessAssistantHelper.followUpQuestions(question));
            queryAuthorizedActivities(reply.urgent);
            return;
        }

        persistAccountMemory();
        setBusy(true);
        showLoadingBubble("Escribiendo respuesta…");
        scrollView.postDelayed(() -> {
            if (isFinishing()) return;
            hideLoadingBubble();
            setBusy(false);
            renderAssistantBubble(reply.text, reply.urgent, reply.showFeedbackActions);
            renderSuggestedQuestions(reply.suggestions);
        }, 180L);
    }

    private void handleQuickFeedback(boolean helpful, View feedbackRow) {
        if (busy) return;
        if (feedbackRow != null) feedbackRow.setVisibility(View.GONE);
        WellnessConversationEngine.Reply reply = engine.recordFeedback(helpful);
        persistAccountMemory();
        renderAssistantBubble(reply.text, reply.urgent, reply.showFeedbackActions);
        renderSuggestedQuestions(reply.suggestions);
    }

    private void persistAccountMemory() {
        if (engine != null && historyScopeKey != null) {
            WellnessChatHistoryStore.saveAccountMemory(this, historyScopeKey, engine.getAccountMemory());
        }
    }

    private void queryAuthorizedActivities(boolean urgent) {
        setBusy(true);
        showLoadingBubble("Consultando actividades publicadas…");
        if (pendingActivitiesCall != null) pendingActivitiesCall.cancel();
        pendingActivitiesCall = ApiClient.getService().getOwnWellnessActivities(token);
        pendingActivitiesCall.enqueue(new Callback<ApiResponse<JsonObject>>() {
            @Override
            public void onResponse(Call<ApiResponse<JsonObject>> call, Response<ApiResponse<JsonObject>> response) {
                pendingActivitiesCall = null;
                hideLoadingBubble();
                setBusy(false);
                if (!sameAccount() || isFinishing()) return;

                ApiResponse<JsonObject> body = response.body();
                if (response.isSuccessful() && body != null && body.isSuccessful() && body.getData() != null) {
                    JsonObject data = body.getData();
                    JsonArray rows = data.has("actividades") && data.get("actividades").isJsonArray()
                            ? data.getAsJsonArray("actividades")
                            : (data.has("planes") && data.get("planes").isJsonArray()
                            ? data.getAsJsonArray("planes") : new JsonArray());
                    List<String> lines = new ArrayList<>();
                    for (JsonElement el : rows) {
                        if (!el.isJsonObject()) continue;
                        JsonObject item = el.getAsJsonObject();
                        boolean pubFlag = item.has("publicada") && !item.get("publicada").isJsonNull()
                                && item.get("publicada").getAsBoolean();
                        PublicationStatus pub = AdminWellnessActivityHelper.normalizePublicationStatus(
                                cleanString(item, "estado_publicacion"), pubFlag);
                        VisibilityScope vis = AdminWellnessActivityHelper.normalizeVisibilityScope(
                                cleanString(item, "visibilidad"));
                        if (!CollaboratorWellnessAssistantHelper.isActivityVisibleForCollaborator(
                                pub, vis, cleanString(item, "estado"))) {
                            continue;
                        }
                        String schedule = AdminWellnessActivityHelper.formatScheduleDisplay(
                                cleanString(item, "fecha_programada"),
                                cleanString(item, "hora_inicio"),
                                cleanString(item, "hora_fin"));
                        lines.add("- " + cleanString(item, "nombre") + " (" + schedule + ")");
                    }
                    if (lines.isEmpty()) {
                        addAssistantMessage(
                                "Actividades disponibles:\nPor el momento no tienes actividades ni eventos publicados para tu cuenta.",
                                urgent);
                    } else {
                        StringBuilder sb = new StringBuilder("Actividades publicadas para ti:\n");
                        for (String l : lines) sb.append(l).append("\n");
                        sb.append("Puedes ver todos los detalles en la sección Actividades y eventos.");
                        addAssistantMessage(sb.toString().trim(), urgent);
                    }
                } else {
                    String msg = response.code() == 404
                            ? "Actividades disponibles:\nEl servidor aún no habilita el listado de actividades publicadas (GET bienestar/actividades). No se muestran eventos ficticios."
                            : "No se pudo consultar tus actividades publicadas (HTTP " + response.code() + ").";
                    addAssistantMessage(msg, urgent);
                }
                if (response.errorBody() != null) response.errorBody().close();
            }

            @Override
            public void onFailure(Call<ApiResponse<JsonObject>> call, Throwable error) {
                pendingActivitiesCall = null;
                hideLoadingBubble();
                setBusy(false);
                if (sameAccount() && !isFinishing()) {
                    addAssistantMessage("No pude consultar tus actividades publicadas porque no hay conexión con el servidor. Igual podemos seguir conversando aquí sin internet.", urgent);
                }
            }
        });
    }

    private void renderUserBubble(String text) {
        lastSenderWasAssistant = false;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);

        TextView bubble = new TextView(this);
        bubble.setText(text);
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(13.5f);
        bubble.setLineSpacing(dp(2), 1f);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadii(new float[]{
                dp(16), dp(16), dp(16), dp(16), dp(4), dp(4), dp(16), dp(16)
        });
        bg.setColor(ContextCompat.getColor(this, R.color.collab_purple_primary));
        bubble.setBackground(bg);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
        bubble.setMaxWidth(dp(280));
        row.addView(bubble);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        messagesContainer.addView(row, lp);
        CollaboratorThemeHelper.applyReadableTypeface(row);
        scrollToBottom();
    }

    private void addAssistantMessage(String rawText, boolean includeUrgentNotice) {
        WellnessMemoryModel.ChatSession active = engine.getAccountMemory()
                .getOrCreateActiveSession(System.currentTimeMillis());
        active.messages.add(new WellnessMemoryModel.ChatMessage(
                false, rawText, includeUrgentNotice, "activities", System.currentTimeMillis(), false));
        persistAccountMemory();
        renderAssistantBubble(rawText, includeUrgentNotice, false);
    }

    private void renderAssistantBubble(String rawText, boolean includeUrgentNotice, boolean showFeedback) {
        int cardBg = ContextCompat.getColor(this, R.color.collab_bg_surface);
        int cardStroke = ContextCompat.getColor(this, R.color.collab_border);
        int textPrimary = ContextCompat.getColor(this, R.color.collab_text_primary);
        int headingColor = ContextCompat.getColor(this, R.color.collab_purple_accent);
        int bulletColor = ContextCompat.getColor(this, R.color.collab_status_completed);

        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);

        // Logo oficial original de Website (sin W genérica y sin repetir en mensajes consecutivos)
        if (!lastSenderWasAssistant) {
            LinearLayout brandRow = new LinearLayout(this);
            brandRow.setOrientation(LinearLayout.HORIZONTAL);
            brandRow.setGravity(Gravity.CENTER_VERTICAL);

            ImageView avatar = new ImageView(this);
            avatar.setImageResource(R.drawable.collab_img_website_logo);
            avatar.setAdjustViewBounds(true);
            avatar.setScaleType(ImageView.ScaleType.FIT_START);
            avatar.setContentDescription("Website");
            brandRow.addView(avatar, new LinearLayout.LayoutParams(dp(72), dp(22)));

            LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            brLp.bottomMargin = dp(5);
            brLp.setMarginStart(dp(2));
            group.addView(brandRow, brLp);
        }
        lastSenderWasAssistant = true;

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadii(new float[]{
                dp(4), dp(4), dp(16), dp(16), dp(16), dp(16), dp(16), dp(16)
        });
        bg.setColor(cardBg);
        bg.setStroke(dp(1), cardStroke);
        bubble.setBackground(bg);
        bubble.setPadding(dp(14), dp(12), dp(14), dp(12));

        List<ResponseBlock> blocks = AdminWellnessAssistantHelper.formatStructuredResponse(rawText);
        for (int i = 0; i < blocks.size(); i++) {
            ResponseBlock block = blocks.get(i);
            if (block.type == BlockType.HEADING) {
                TextView h = new TextView(this);
                h.setText(block.text);
                h.setTextColor(headingColor);
                h.setTextSize(13f);
                h.setTypeface(CollaboratorThemeHelper.readableTypeface(Typeface.BOLD));
                LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) hLp.topMargin = dp(8);
                bubble.addView(h, hLp);
            } else if (block.type == BlockType.BULLET) {
                LinearLayout bulletRow = new LinearLayout(this);
                bulletRow.setOrientation(LinearLayout.HORIZONTAL);
                TextView dot = new TextView(this);
                dot.setText("•");
                dot.setTextColor(bulletColor);
                dot.setTextSize(14f);
                dot.setTypeface(null, Typeface.BOLD);
                bulletRow.addView(dot);

                TextView body = new TextView(this);
                body.setText(block.text);
                body.setTextColor(textPrimary);
                body.setTextSize(13f);
                body.setLineSpacing(dp(2), 1f);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                bLp.setMarginStart(dp(7));
                bulletRow.addView(body, bLp);

                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.topMargin = dp(4);
                bubble.addView(bulletRow, rLp);
            } else {
                TextView p = new TextView(this);
                p.setText(block.text);
                p.setTextColor(textPrimary);
                p.setTextSize(13f);
                p.setLineSpacing(dp(2), 1f);
                LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) pLp.topMargin = dp(6);
                bubble.addView(p, pLp);
            }
        }

        if (includeUrgentNotice) {
            TextView urgentTv = new TextView(this);
            urgentTv.setText(AdminWellnessAssistantHelper.URGENT_SUPPORT_NOTICE);
            urgentTv.setTextColor(bulletColor);
            urgentTv.setTextSize(11.5f);
            urgentTv.setBackgroundResource(R.drawable.admin_bg_wellness_stat_card);
            urgentTv.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            uLp.topMargin = dp(8);
            bubble.addView(urgentTv, uLp);
        }

        if (showFeedback) {
            LinearLayout fbRow = new LinearLayout(this);
            fbRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fbLp.topMargin = dp(10);

            TextView btnUseful = buildFeedbackChip("Me sirvió", ContextCompat.getColor(this, R.color.collab_status_completed));
            btnUseful.setOnClickListener(v -> handleQuickFeedback(true, fbRow));
            fbRow.addView(btnUseful);

            TextView btnOther = buildFeedbackChip("Otra idea", headingColor);
            LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            oLp.setMarginStart(dp(8));
            btnOther.setOnClickListener(v -> handleQuickFeedback(false, fbRow));
            fbRow.addView(btnOther, oLp);

            bubble.addView(fbRow, fbLp);
        }

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.setMarginEnd(dp(18));
        group.addView(bubble, bLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        messagesContainer.addView(group, lp);
        CollaboratorThemeHelper.applyReadableTypeface(group);
        scrollToBottom();
    }

    private void showLoadingBubble(String labelText) {
        hideLoadingBubble();
        int secondaryText = ContextCompat.getColor(this, R.color.collab_text_secondary);
        int accentColor = ContextCompat.getColor(this, R.color.collab_purple_primary);

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackgroundResource(R.drawable.admin_bg_wellness_stat_card);
        pill.setPadding(dp(12), dp(9), dp(12), dp(9));

        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(ColorStateList.valueOf(accentColor));
        pill.addView(pb, new LinearLayout.LayoutParams(dp(16), dp(16)));

        TextView lbl = new TextView(this);
        lbl.setText(labelText);
        lbl.setTextColor(secondaryText);
        lbl.setTextSize(12f);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.setMarginStart(dp(8));
        pill.addView(lbl, tLp);

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(10);
        messagesContainer.addView(pill, rLp);
        loadingBubble = pill;
        scrollToBottom();
    }

    private void hideLoadingBubble() {
        if (loadingBubble != null) {
            messagesContainer.removeView(loadingBubble);
            loadingBubble = null;
        }
    }

    private void setBusy(boolean value) {
        busy = value;
        sendBtn.setEnabled(!value);
        sendBtn.setAlpha(value ? 0.6f : 1f);
    }

    private void scrollToBottom() {
        scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
    }

    private boolean sameAccount() {
        SessionManager s = new SessionManager(this);
        return s.isLoggedIn() && s.getUserId() == userId && token.equals(s.getBearerToken());
    }

    @Override
    protected void onStop() {
        if (pendingActivitiesCall != null) {
            pendingActivitiesCall.cancel();
            pendingActivitiesCall = null;
        }
        super.onStop();
    }

    private static String cleanString(JsonObject o, String key) {
        if (o == null || !o.has(key)) return "";
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) return "";
        String val = e.getAsString().trim();
        return "—".equals(val) ? "" : val;
    }

    private TextView buildFeedbackChip(String label, int textColor) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTextSize(11.5f);
        tv.setTypeface(CollaboratorThemeHelper.readableTypeface(Typeface.BOLD));
        tv.setBackgroundResource(R.drawable.admin_bg_wellness_stat_card);
        tv.setPadding(dp(11), dp(5), dp(11), dp(5));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
