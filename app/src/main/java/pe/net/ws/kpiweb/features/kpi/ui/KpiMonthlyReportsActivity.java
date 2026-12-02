package pe.net.ws.kpiweb.features.kpi.ui;

import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.core.session.SessionManager;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorThemeHelper;

/** Anfitrión autenticado para el apartado "Reportes Mensuales KPI (Por Mes)". *
/** Anfitrión autenticado para el apartado "Reportes Mensuales KPI (Por Mes)". * @author Jadiel - Equipo de desarrollo SIGD
/** Anfitrión autenticado para el apartado "Reportes Mensuales KPI (Por Mes)". */
public final class KpiMonthlyReportsActivity extends AppCompatActivity {
    public static void open(android.content.Context context) {
        if (context == null) return;
        context.startActivity(new android.content.Intent(context, KpiMonthlyReportsActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        CollaboratorThemeHelper.applySavedTheme(this);
        super.onCreate(state);
        SessionManager session = new SessionManager(this);
        if (!session.isLoggedIn() || session.getWorkerId() <= 0) {
            finish();
            return;
        }
        FrameLayout root = new FrameLayout(this);
        root.setId(R.id.main);
        root.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });
        setContentView(root);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        ViewCompat.requestApplyInsets(root);
        if (state == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.main, KpiMonthlyReportsFragment.newInstance())
                    .commit();
        }
    }
}
