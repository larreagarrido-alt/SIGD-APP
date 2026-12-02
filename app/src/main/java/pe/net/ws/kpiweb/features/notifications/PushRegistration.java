package pe.net.ws.kpiweb.features.notifications;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.gson.JsonObject;
import pe.net.ws.kpiweb.core.network.ApiClient;
import pe.net.ws.kpiweb.core.network.ApiResponse;
import pe.net.ws.kpiweb.core.session.AndroidDeviceStore;
import pe.net.ws.kpiweb.core.session.SessionManager;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Vincula el token FCM a la cuenta autenticada; reintenta al volver a abrir SIGD. */
public final class PushRegistration {
    private static int registeredUser;
    private static String registeredToken = "";
    private static boolean pending;

    private PushRegistration() { }

    public static void ensure(Context context) {
        Context app = context.getApplicationContext();
        SessionManager session = new SessionManager(app);
        if (!session.isLoggedIn() || session.getUserId() <= 0) return;
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(token -> register(app, token))
                .addOnFailureListener(error -> Log.w("SIGD_PUSH", "FCM token unavailable: "
                        + error.getClass().getSimpleName()));
    }

    public static synchronized void register(Context context, String token) {
        Context app = context.getApplicationContext();
        SessionManager session = new SessionManager(app);
        if (!session.isLoggedIn() || session.getUserId() <= 0 || token == null || token.isEmpty()) return;
        int userId = session.getUserId();
        if (pending || (registeredUser == userId && token.equals(registeredToken))) return;
        pending = true;
        JsonObject body = new JsonObject();
        body.addProperty("token", token);
        ApiClient.getService().registerPushToken(session.getBearerToken(),
                new AndroidDeviceStore(app).uid(), body).enqueue(new Callback<ApiResponse<JsonObject>>() {
            @Override public void onResponse(@NonNull Call<ApiResponse<JsonObject>> call,
                                              @NonNull Response<ApiResponse<JsonObject>> response) {
                synchronized (PushRegistration.class) {
                    pending = false;
                    ApiResponse<JsonObject> result = response.body();
                    if (response.isSuccessful() && result != null && result.isSuccessful()
                            && new SessionManager(app).getUserId() == userId) {
                        registeredUser = userId;
                        registeredToken = token;
                    } else {
                        Log.w("SIGD_PUSH", "Token registration HTTP " + response.code());
                    }
                }
            }
            @Override public void onFailure(@NonNull Call<ApiResponse<JsonObject>> call,
                                            @NonNull Throwable error) {
                synchronized (PushRegistration.class) { pending = false; }
                Log.w("SIGD_PUSH", "Token registration unavailable: "
                        + error.getClass().getSimpleName());
            }
        });
    }

    public static synchronized void clear() {
        registeredUser = 0;
        registeredToken = "";
        pending = false;
    }
}
