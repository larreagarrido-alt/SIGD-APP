package pe.net.ws.kpiweb.features.kpi.export;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.print.pdf.PrintedPdfDocument;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Gestor oficial de impresión y exportación PDF A4 para el SIGD.
 * Expande temporalmente la vista a proporción A4 con márgenes uniformes de 20 pt
 * (PrintAttributes.Margins.NO_MARGINS), centra en ambos ejes y restaura el LayoutParams
 * y geometría originales inmediatamente tras dibujar.
 */
public class KpiPrintManager {

    public static void printView(Activity activity, View viewToPrint, String jobName) {
        if (activity == null || viewToPrint == null) {
            return;
        }

        PrintManager printManager = (PrintManager) activity.getSystemService(Context.PRINT_SERVICE);
        if (printManager == null) {
            Toast.makeText(activity, "El servicio de impresión no está disponible en este dispositivo.", Toast.LENGTH_SHORT).show();
            return;
        }

        final String cleanJobName = (jobName != null && !jobName.trim().isEmpty())
                ? jobName.trim().replace(" ", "_")
                : "Reporte_Semanal_SIGD";

        PrintAttributes.Builder builder = new PrintAttributes.Builder();
        builder.setColorMode(PrintAttributes.COLOR_MODE_COLOR);
        builder.setMediaSize(PrintAttributes.MediaSize.ISO_A4);
        builder.setMinMargins(PrintAttributes.Margins.NO_MARGINS);

        printManager.print(cleanJobName, new PrintDocumentAdapter() {
            private PrintedPdfDocument printedPdfDocument;

            @Override
            public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                                 CancellationSignal cancellationSignal,
                                 LayoutResultCallback callback, Bundle metadata) {
                if (cancellationSignal.isCanceled()) {
                    callback.onLayoutCancelled();
                    return;
                }

                printedPdfDocument = new PrintedPdfDocument(activity, newAttributes);
                PrintDocumentInfo info = new PrintDocumentInfo.Builder(cleanJobName + ".pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(1)
                        .build();

                callback.onLayoutFinished(info, !newAttributes.equals(oldAttributes));
            }

            @Override
            public void onWrite(PageRange[] pages, ParcelFileDescriptor destination,
                                CancellationSignal cancellationSignal,
                                WriteResultCallback callback) {
                if (cancellationSignal.isCanceled()) {
                    callback.onWriteCancelled();
                    if (printedPdfDocument != null) {
                        printedPdfDocument.close();
                        printedPdfDocument = null;
                    }
                    return;
                }

                PdfDocument.Page page = printedPdfDocument.startPage(0);
                Canvas canvas = page.getCanvas();

                // Medidas del papel impreso A4 (en puntos de impresión)
                int pageWidth = page.getInfo().getPageWidth();
                int pageHeight = page.getInfo().getPageHeight();

                // Margen uniforme de 20 pt en los 4 lados para enmarcar el contenido en el centro
                int margin = 20;
                float usableWidth = pageWidth - (margin * 2f);
                float usableHeight = pageHeight - (margin * 2f);
                float targetRatio = usableHeight / usableWidth;

                // Guardar medidas y LayoutParams actuales en pantalla para restaurarlos al terminar
                final ViewGroup.LayoutParams origLayoutParams = viewToPrint.getLayoutParams();
                final int origLeft = viewToPrint.getLeft();
                final int origTop = viewToPrint.getTop();
                final int origRight = viewToPrint.getRight();
                final int origBottom = viewToPrint.getBottom();
                int origWidth = viewToPrint.getWidth();
                int origHeight = viewToPrint.getHeight();

                if (origWidth <= 0 || origHeight <= 0) {
                    viewToPrint.measure(
                            View.MeasureSpec.makeMeasureSpec(Math.round(usableWidth), View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    origWidth = viewToPrint.getMeasuredWidth();
                    origHeight = viewToPrint.getMeasuredHeight();
                }

                // Expandir temporalmente el ancho de la ficha a proporción A4 para que no salga angosta
                int printWidth = origWidth;
                int printHeight = origHeight;
                float currentRatio = (float) printHeight / Math.max(1f, (float) printWidth);
                if (currentRatio > targetRatio * 1.04f) {
                    float factor = (float) Math.sqrt(currentRatio / targetRatio);
                    factor = Math.max(1.05f, Math.min(2.2f, factor));
                    int candidateWidth = Math.round(origWidth * factor);
                    viewToPrint.measure(
                            View.MeasureSpec.makeMeasureSpec(candidateWidth, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    printWidth = viewToPrint.getMeasuredWidth();
                    printHeight = viewToPrint.getMeasuredHeight();

                    // Segundo ajuste fino si aún es más alta que la proporción A4
                    float secondRatio = (float) printHeight / Math.max(1f, (float) printWidth);
                    if (secondRatio > targetRatio * 1.06f && candidateWidth < Math.round(origWidth * 2.2f)) {
                        int refinedWidth = Math.min(Math.round(origWidth * 2.2f),
                                Math.round(printWidth * (float) Math.sqrt(secondRatio / targetRatio)));
                        viewToPrint.measure(
                                View.MeasureSpec.makeMeasureSpec(refinedWidth, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                        printWidth = viewToPrint.getMeasuredWidth();
                        printHeight = viewToPrint.getMeasuredHeight();
                    }
                    viewToPrint.layout(0, 0, printWidth, printHeight);
                }

                // Escalar proporcionalmente dentro del área útil A4 y centrar en ambos ejes
                float scaleX = usableWidth / Math.max(1f, (float) printWidth);
                float scaleY = usableHeight / Math.max(1f, (float) printHeight);
                float scale = Math.min(scaleX, scaleY);

                float drawnWidth = printWidth * scale;
                float drawnHeight = printHeight * scale;
                float offsetX = margin + (usableWidth - drawnWidth) / 2f;
                float offsetY = margin + (usableHeight - drawnHeight) / 2f;

                canvas.drawColor(Color.WHITE);
                canvas.save();
                canvas.translate(offsetX, offsetY);
                canvas.scale(scale, scale);
                viewToPrint.draw(canvas);
                canvas.restore();

                // Restaurar inmediatamente LayoutParams y medidas originales en la pantalla
                if (printWidth != origWidth || printHeight != origHeight) {
                    if (origLayoutParams != null) {
                        viewToPrint.setLayoutParams(origLayoutParams);
                    }
                    if (origRight > origLeft && origBottom > origTop) {
                        viewToPrint.measure(
                                View.MeasureSpec.makeMeasureSpec(origRight - origLeft, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                        viewToPrint.layout(origLeft, origTop, origRight, origBottom);
                    }
                    viewToPrint.requestLayout();
                }

                printedPdfDocument.finishPage(page);

                try {
                    FileOutputStream fos = new FileOutputStream(destination.getFileDescriptor());
                    printedPdfDocument.writeTo(fos);
                    callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                } catch (IOException e) {
                    callback.onWriteFailed(e.toString());
                } finally {
                    if (printedPdfDocument != null) {
                        printedPdfDocument.close();
                        printedPdfDocument = null;
                    }
                }
            }
        }, builder.build());
    }
}
