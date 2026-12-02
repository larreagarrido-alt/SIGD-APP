package pe.net.ws.kpiweb.features.admin.dashboard;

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
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import pe.net.ws.kpiweb.features.collaborator.wellness.WellnessConversationEngine;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.network.ApiClient;
import pe.net.ws.kpiweb.core.network.ApiResponse;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.AssistantRole;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.BlockType;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.ResponseBlock;
import pe.net.ws.kpiweb.features.admin.dashboard.AdminWellnessAssistantHelper.SuggestedQuestion;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Interfaz conversacional premium del Asistente SIGD (Orientación organizacional — Administrador).
 * Conserva el mecanismo real POST bienestar/admin/asistente, reutiliza el logo oficial transparente
 * SIGD by website y protege estrictamente la privacidad individual.
 */
public final class AdminWellnessAssistantActivity extends AppCompatActivity {

    public static final String EXTRA_INITIAL_QUESTION = "extra_initial_question";

    private final List<Call<ApiResponse<JsonObject>>> activeCalls = new ArrayList<>();
    private WellnessConversationEngine engine;
    private String historyScopeKey;
    private String displayName = "";

    private ScrollView scrollView;
    private LinearLayout messagesContainer;
    private LinearLayout suggestionsList;
    private EditText inputField;
    private View sendBtn;
    private View loadingBubble;

    private boolean waitingResponse;
    private String token;
    private int userId;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper.applySavedTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.admin_activity_wellness_assistant);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper.setupSystemBars(this);

        View rootView = findViewById(R.id.admin_assistant_root);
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

        scrollView = findViewById(R.id.assistant_scroll);
        messagesContainer = findViewById(R.id.assistant_messages_container);
        suggestionsList = findViewById(R.id.assistant_suggestions_list);
        inputField = findViewById(R.id.assistant_input);
        sendBtn = findViewById(R.id.assistant_btn_send);

        findViewById(R.id.assistant_btn_back).setOnClickListener(v -> finish());
        View btnMenu = findViewById(R.id.admin_assistant_btn_clear);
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

        AdminTypography.apply(this, findViewById(android.R.id.content));

        String initial = getIntent().getStringExtra(EXTRA_INITIAL_QUESTION);
        if (initial != null && !initial.trim().isEmpty()) {
            sendQuestion(initial.trim());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper.setupSystemBars(this);
        if (!sameAccount()) {
            SessionManager s = new SessionManager(this);
            if (!s.isLoggedIn() || s.getUserId() <= 0) {
                finish();
                return;
            }
            bindAuthenticatedAccount();
        }
    }

    private void bindAuthenticatedAccount() {
        SessionManager session = new SessionManager(this);
        token = session.getBearerToken();
        userId = session.getUserId();
        displayName = session.getFullName();
        historyScopeKey = pe.net.ws.kpiweb.features.collaborator.wellness.WellnessChatHistoryStore.scopeKey(true, userId);

        engine = new WellnessConversationEngine(true);
        if (historyScopeKey != null) {
            engine.attachAccountMemory(
                    pe.net.ws.kpiweb.features.collaborator.wellness.WellnessChatHistoryStore.loadAccountMemory(this, historyScopeKey));
        }
        renderActiveSession();
    }

    private void renderActiveSession() {
        messagesContainer.removeAllViews();

        pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatSession active =
                engine.getAccountMemory().getOrCreateActiveSession(System.currentTimeMillis());
        if (!active.messages.isEmpty()) {
            for (pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatMessage entry : active.messages) {
                if (entry.fromUser) {
                    renderUserBubble(entry.text);
                } else {
                    renderAssistantBubble(entry.text, null, entry.urgent, false);
                }
            }
            renderSuggestedQuestions(engine.resumeSuggestions());
            scrollToBottom();
        } else {
            String welcome = engine.welcomeMessage(displayName);
            active.messages.add(new pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatMessage(
                    false, welcome, false, "", System.currentTimeMillis(), false));
            persistAccountMemory();
            renderAssistantBubble(welcome, null, false, false);
            renderSuggestedQuestions(WellnessConversationEngine.adminStarterSuggestions());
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
        List<pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatSession> sessions =
                engine.getAccountMemory().sessions;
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
            pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatSession s = sessions.get(i);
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

    private void showSingleSessionActions(pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.ChatSession chosen) {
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
                    pe.net.ws.kpiweb.features.collaborator.wellness.WellnessChatHistoryStore.deleteAllForAccount(this, historyScopeKey);
                    engine.attachAccountMemory(new pe.net.ws.kpiweb.features.collaborator.wellness.WellnessMemoryModel.AccountMemory());
                    renderActiveSession();
                })
                .show();
    }

    private void renderSuggestedQuestions(List<SuggestedQuestion> items) {
        suggestionsList.removeAllViews();
        for (int i = 0; i < items.size(); i++) {
            SuggestedQuestion item = items.get(i);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackgroundResource(R.drawable.admin_bg_wellness_card);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setPadding(dp(12), dp(10), dp(12), dp(10));

            ImageView icon = new ImageView(this);
            icon.setImageResource(iconForSuggestion(item.id));
            icon.setImageTintList(ColorStateList.valueOf(getColor(R.color.admin_purple_accent)));
            chip.addView(icon, new LinearLayout.LayoutParams(dp(17), dp(17)));

            TextView label = new TextView(this);
            label.setText(item.question);
            label.setTextColor(getColor(R.color.admin_text_primary));
            label.setTextSize(12.5f);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lLp.setMarginStart(dp(10));
            lLp.setMarginEnd(dp(8));
            chip.addView(label, lLp);

            ImageView arrow = new ImageView(this);
            arrow.setImageResource(R.drawable.admin_ic_chevron_right);
            arrow.setImageTintList(ColorStateList.valueOf(getColor(R.color.admin_text_muted)));
            chip.addView(arrow, new LinearLayout.LayoutParams(dp(15), dp(15)));

            chip.setOnClickListener(v -> sendQuestion(item.question));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.topMargin = dp(8);
            suggestionsList.addView(chip, lp);
        }
        AdminTypography.apply(this, suggestionsList);
    }

    @DrawableRes
    private static int iconForSuggestion(String id) {
        if ("communication".equals(id)) return R.drawable.collab_ic_notif_heart_handshake;
        if ("workload".equals(id)) return R.drawable.admin_ic_calendar_heart;
        if ("activity".equals(id)) return R.drawable.collab_ic_notif_clipboard_check;
        if ("rest".equals(id)) return R.drawable.collaborator_ic_clock;
        return R.drawable.admin_ic_chart_line;
    }

    private void sendTypedQuestion() {
        String text = inputField.getText().toString().trim();
        if (text.isEmpty()) {
            inputField.setError("Escribe una consulta");
            return;
        }
        inputField.setText("");
        sendQuestion(text);
    }

    private void sendQuestion(String question) {
        if (waitingResponse) return;
        renderUserBubble(question);

        WellnessConversationEngine.Reply reply = engine.respond(question);
        persistAccountMemory();

        if (reply.clearHistoryRequested) {
            messagesContainer.removeAllViews();
            renderAssistantBubble(reply.text, null, false, false);
            renderSuggestedQuestions(reply.suggestions);
            return;
        }

        waitingResponse = true;
        sendBtn.setEnabled(false);
        sendBtn.setAlpha(0.6f);
        showLoadingBubble();

        scrollView.postDelayed(() -> {
            if (isFinishing()) return;
            hideLoadingBubble();
            waitingResponse = false;
            sendBtn.setEnabled(true);
            sendBtn.setAlpha(1f);
            renderAssistantBubble(reply.text, null, reply.urgent, reply.showFeedbackActions);
            renderSuggestedQuestions(reply.suggestions.isEmpty()
                    ? AdminWellnessAssistantHelper.followUpQuestions(question)
                    : reply.suggestions);
        }, 180L);
    }

    private void handleQuickFeedback(boolean helpful, View feedbackRow) {
        if (waitingResponse) return;
        if (feedbackRow != null) feedbackRow.setVisibility(View.GONE);
        WellnessConversationEngine.Reply reply = engine.recordFeedback(helpful);
        persistAccountMemory();
        renderAssistantBubble(reply.text, null, reply.urgent, reply.showFeedbackActions);
        if (!reply.suggestions.isEmpty()) {
            renderSuggestedQuestions(reply.suggestions);
        }
    }

    private void persistAccountMemory() {
        if (engine != null && historyScopeKey != null) {
            pe.net.ws.kpiweb.features.collaborator.wellness.WellnessChatHistoryStore.saveAccountMemory(
                    this, historyScopeKey, engine.getAccountMemory());
        }
    }

    private void renderUserBubble(String text) {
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
        bg.setColor(0xFF8B30E0);
        bubble.setBackground(bg);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
        bubble.setMaxWidth(dp(280));
        row.addView(bubble);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        messagesContainer.addView(row, lp);
        AdminTypography.apply(this, row);
        scrollToBottom();
    }

    private void renderAssistantBubble(String rawText, @Nullable String serverNotice, boolean includeUrgentNotice, boolean showFeedback) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);

        // Avatar oficial transparente SIGD by website
        ImageView avatar = new ImageView(this);
        avatar.setImageResource(R.drawable.auth_sigd_logo_transparent);
        avatar.setAdjustViewBounds(true);
        avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
        avatar.setContentDescription("Asistente SIGD");
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(28), dp(30));
        avLp.topMargin = dp(2);
        row.addView(avatar, avLp);

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadii(new float[]{
                dp(4), dp(4), dp(16), dp(16), dp(16), dp(16), dp(16), dp(16)
        });
        bg.setColor(getColor(R.color.admin_card_bg));
        bg.setStroke(dp(1), getColor(R.color.admin_border));
        bubble.setBackground(bg);
        bubble.setPadding(dp(13), dp(11), dp(13), dp(11));

        int headingColor = getColor(R.color.admin_purple_accent);
        int textPrimary = getColor(R.color.admin_text_primary);
        int textSecondary = getColor(R.color.admin_text_secondary);

        List<ResponseBlock> blocks = AdminWellnessAssistantHelper.formatStructuredResponse(rawText);
        for (int i = 0; i < blocks.size(); i++) {
            ResponseBlock block = blocks.get(i);
            if (block.type == BlockType.HEADING) {
                TextView h = new TextView(this);
                h.setText(block.text);
                h.setTextColor(headingColor);
                h.setTextSize(13f);
                h.setTypeface(null, Typeface.BOLD);
                LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) hLp.topMargin = dp(8);
                bubble.addView(h, hLp);
            } else if (block.type == BlockType.BULLET) {
                LinearLayout bulletRow = new LinearLayout(this);
                bulletRow.setOrientation(LinearLayout.HORIZONTAL);
                TextView dot = new TextView(this);
                dot.setText("•");
                dot.setTextColor(headingColor);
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

        if (serverNotice != null && !serverNotice.trim().isEmpty()) {
            TextView noticeTv = new TextView(this);
            noticeTv.setText(serverNotice);
            noticeTv.setTextColor(textSecondary);
            noticeTv.setTextSize(11.5f);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nLp.topMargin = dp(8);
            bubble.addView(noticeTv, nLp);
        }

        if (includeUrgentNotice) {
            TextView urgentTv = new TextView(this);
            urgentTv.setText(AdminWellnessAssistantHelper.URGENT_SUPPORT_NOTICE);
            urgentTv.setTextColor(getColor(R.color.admin_status_delivered));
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

            TextView btnUseful = new TextView(this);
            btnUseful.setText("Me sirvió");
            btnUseful.setTextColor(getColor(R.color.admin_status_delivered));
            btnUseful.setTextSize(11.5f);
            btnUseful.setTypeface(null, Typeface.BOLD);
            btnUseful.setBackgroundResource(R.drawable.admin_bg_wellness_stat_card);
            btnUseful.setPadding(dp(11), dp(5), dp(11), dp(5));
            btnUseful.setClickable(true);
            btnUseful.setFocusable(true);
            btnUseful.setOnClickListener(v -> handleQuickFeedback(true, fbRow));
            fbRow.addView(btnUseful);

            TextView btnOther = new TextView(this);
            btnOther.setText("Otra idea");
            btnOther.setTextColor(headingColor);
            btnOther.setTextSize(11.5f);
            btnOther.setTypeface(null, Typeface.BOLD);
            btnOther.setBackgroundResource(R.drawable.admin_bg_wellness_stat_card);
            btnOther.setPadding(dp(11), dp(5), dp(11), dp(5));
            btnOther.setClickable(true);
            btnOther.setFocusable(true);
            btnOther.setOnClickListener(v -> handleQuickFeedback(false, fbRow));
            LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            oLp.setMarginStart(dp(8));
            fbRow.addView(btnOther, oLp);

            bubble.addView(fbRow, fbLp);
        }

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bLp.setMarginStart(dp(8));
        bLp.setMarginEnd(dp(18));
        row.addView(bubble, bLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        messagesContainer.addView(row, lp);
        AdminTypography.apply(this, row);
        scrollToBottom();
    }

    private void showLoadingBubble() {
        hideLoadingBubble();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView avatar = new ImageView(this);
        avatar.setImageResource(R.drawable.auth_sigd_logo_transparent);
        avatar.setAdjustViewBounds(true);
        avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(avatar, new LinearLayout.LayoutParams(dp(28), dp(30)));

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackgroundResource(R.drawable.admin_bg_wellness_stat_card);
        pill.setPadding(dp(12), dp(9), dp(12), dp(9));

        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(ColorStateList.valueOf(getColor(R.color.admin_purple_accent)));
        pill.addView(pb, new LinearLayout.LayoutParams(dp(16), dp(16)));

        TextView lbl = new TextView(this);
        lbl.setText("Consultando orientación…");
        lbl.setTextColor(getColor(R.color.admin_text_secondary));
        lbl.setTextSize(12f);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.setMarginStart(dp(8));
        pill.addView(lbl, tLp);

        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.setMarginStart(dp(8));
        row.addView(pill, pLp);

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(10);
        messagesContainer.addView(row, rLp);
        loadingBubble = row;
        scrollToBottom();
    }

    private void hideLoadingBubble() {
        if (loadingBubble != null) {
            messagesContainer.removeView(loadingBubble);
            loadingBubble = null;
        }
    }

    private void addErrorBubble(String message, String retryQuestion) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.admin_bg_wellness_stat_card);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));

        TextView msg = new TextView(this);
        msg.setText(message);
        msg.setTextColor(getColor(R.color.admin_status_overdue));
        msg.setTextSize(12.5f);
        box.addView(msg);

        TextView retry = new TextView(this);
        retry.setText("Reintentar consulta");
        retry.setTextColor(getColor(R.color.admin_text_primary));
        retry.setTextSize(12f);
        retry.setTypeface(null, Typeface.BOLD);
        retry.setBackgroundResource(R.drawable.admin_bg_wellness_secondary_btn);
        retry.setPadding(dp(12), dp(7), dp(12), dp(7));
        retry.setOnClickListener(v -> sendQuestion(retryQuestion));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = dp(8);
        box.addView(retry, rLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        messagesContainer.addView(box, lp);
        AdminTypography.apply(this, box);
        scrollToBottom();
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
        for (Call<ApiResponse<JsonObject>> c : activeCalls) c.cancel();
        activeCalls.clear();
        super.onStop();
    }

    private static String cleanString(JsonObject o, String key) {
        if (o == null || !o.has(key)) return "";
        JsonElement el = o.get(key);
        if (el == null || el.isJsonNull()) return "";
        String val = el.getAsString().trim();
        return "—".equals(val) ? "" : val;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
