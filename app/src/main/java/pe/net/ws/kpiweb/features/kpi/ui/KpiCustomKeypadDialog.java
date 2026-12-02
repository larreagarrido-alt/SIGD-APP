package pe.net.ws.kpiweb.features.kpi.ui;

import android.content.Context;
import android.text.InputType;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.appcompat.app.AlertDialog;

/**
 * Diálogo nativo de entrada que utiliza directamente el teclado genérico del sistema Android
 * (numérico o de texto según el tipo de campo).
 */
public class KpiCustomKeypadDialog {

    public interface OnNumberConfirmedListener {
        void onConfirmed(int value);
    }

    public interface OnTextConfirmedListener {
        void onConfirmed(String text);
    }

    public static void showNumeric(Context context,
                                   String title,
                                   String subtitle,
                                   int currentValue,
                                   int goalHint,
                                   OnNumberConfirmedListener listener) {
        String initial = currentValue > 0 ? String.valueOf(currentValue) : "";
        String msg = subtitle != null ? subtitle : "";
        if (goalHint > 0) {
            msg = msg.isEmpty() ? ("Meta sugerida: " + goalHint) : (msg + "\nMeta sugerida: " + goalHint);
        }
        showNativeDialog(context, title, msg, initial, true, valueStr -> {
            int parsed = 0;
            try {
                String digits = valueStr.replaceAll("[^0-9]", "");
                if (!digits.isEmpty()) parsed = Integer.parseInt(digits);
            } catch (Exception ignored) {
            }
            if (listener != null) {
                listener.onConfirmed(Math.max(0, parsed));
            }
        });
    }

    public static void showText(Context context,
                                String title,
                                String subtitle,
                                String currentText,
                                OnTextConfirmedListener listener) {
        showNativeDialog(context, title, subtitle, currentText != null ? currentText : "", false, valueStr -> {
            if (listener != null) {
                listener.onConfirmed(valueStr != null ? valueStr.trim() : "");
            }
        });
    }

    private static void showNativeDialog(Context context,
                                         String title,
                                         String subtitle,
                                         String initialValue,
                                         boolean numericOnly,
                                         OnTextConfirmedListener listener) {
        float density = context.getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padV = Math.round(8 * density);

        EditText et = new EditText(context);
        et.setText(initialValue);
        if (numericOnly) {
            et.setInputType(InputType.TYPE_CLASS_NUMBER);
            et.setHint("0");
        } else {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            et.setHint("Escribe aquí...");
            et.setMinLines(2);
        }
        et.setSelection(et.getText().length());

        FrameLayout container = new FrameLayout(context);
        container.setPadding(padH, padV, padH, padV);
        container.addView(et, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(title != null && !title.isEmpty() ? title : (numericOnly ? "Ingresar cantidad" : "Ingresar texto"))
                .setView(container)
                .setPositiveButton("Aceptar", (d, w) -> {
                    if (listener != null) {
                        listener.onConfirmed(et.getText().toString());
                    }
                })
                .setNegativeButton("Cancelar", null);

        if (subtitle != null && !subtitle.trim().isEmpty()) {
            builder.setMessage(subtitle.trim());
        }

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
        et.requestFocus();
    }
}
