package pe.net.ws.kpiweb.features.account;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * Responsive multi-line container that centers every wrapped row horizontally along the same
 * central axis. Used for profile role/status pills so they stay centered on small screens and
 * with large accessibility font scales without clipping or left-aligning.
 */
public final class CenteredFlowLayout extends ViewGroup {

    static final class RowLayout {
        final int startIndex;
        final int endIndex; // exclusive
        final int width;
        final int height;

        RowLayout(int startIndex, int endIndex, int width, int height) {
            this.startIndex = startIndex;
            this.endIndex = endIndex;
            this.width = width;
            this.height = height;
        }
    }

    private int horizontalGapPx;
    private int verticalGapPx;

    public CenteredFlowLayout(Context context) {
        this(context, null);
    }

    public CenteredFlowLayout(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CenteredFlowLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float density = context.getResources().getDisplayMetrics().density;
        this.horizontalGapPx = Math.round(8f * density);
        this.verticalGapPx = Math.round(8f * density);
    }

    public void setGapsPx(int horizontalGapPx, int verticalGapPx) {
        this.horizontalGapPx = Math.max(0, horizontalGapPx);
        this.verticalGapPx = Math.max(0, verticalGapPx);
        requestLayout();
    }

    /** Pure row-packing helper so centering and wrapping math can be unit-tested cleanly. */
    static List<RowLayout> computeRows(int[] childWidths, int[] childHeights,
                                       int availableWidth, int horizontalGap) {
        List<RowLayout> rows = new ArrayList<>();
        if (childWidths == null || childHeights == null || childWidths.length == 0) {
            return rows;
        }
        int safeAvailable = Math.max(0, availableWidth);
        int safeGap = Math.max(0, horizontalGap);

        int rowStart = 0;
        int rowWidth = 0;
        int rowHeight = 0;
        for (int i = 0; i < childWidths.length; i++) {
            int cw = Math.max(0, childWidths[i]);
            int ch = Math.max(0, childHeights[i]);
            int needed = rowWidth == 0 ? cw : rowWidth + safeGap + cw;
            if (rowWidth > 0 && safeAvailable > 0 && needed > safeAvailable) {
                rows.add(new RowLayout(rowStart, i, rowWidth, rowHeight));
                rowStart = i;
                rowWidth = cw;
                rowHeight = ch;
            } else {
                rowWidth = needed;
                rowHeight = Math.max(rowHeight, ch);
            }
        }
        rows.add(new RowLayout(rowStart, childWidths.length, rowWidth, rowHeight));
        return rows;
    }

    /** Returns the symmetric left coordinate for centering a row inside availableWidth. */
    static int centeredRowStart(int paddingLeft, int availableWidth, int rowWidth) {
        return paddingLeft + Math.max(0, (availableWidth - rowWidth) / 2);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int padLeft = getPaddingLeft();
        int padRight = getPaddingRight();
        int padTop = getPaddingTop();
        int padBottom = getPaddingBottom();

        int availableWidth = widthMode == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE
                : Math.max(0, widthSize - padLeft - padRight);

        int childWidthSpec = widthMode == MeasureSpec.UNSPECIFIED
                ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                : MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST);
        int childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);

        List<View> visible = collectVisibleChildren();
        int count = visible.size();
        int[] widths = new int[count];
        int[] heights = new int[count];
        for (int i = 0; i < count; i++) {
            View child = visible.get(i);
            child.measure(childWidthSpec, childHeightSpec);
            widths[i] = child.getMeasuredWidth();
            heights[i] = child.getMeasuredHeight();
        }

        List<RowLayout> rows = computeRows(widths, heights,
                widthMode == MeasureSpec.UNSPECIFIED ? 0 : availableWidth, horizontalGapPx);

        int maxRowWidth = 0;
        int totalHeight = padTop + padBottom;
        for (int r = 0; r < rows.size(); r++) {
            RowLayout row = rows.get(r);
            maxRowWidth = Math.max(maxRowWidth, row.width);
            totalHeight += row.height;
            if (r > 0) totalHeight += verticalGapPx;
        }

        int desiredWidth = maxRowWidth + padLeft + padRight;
        int resolvedWidth = resolveSize(desiredWidth, widthMeasureSpec);
        int resolvedHeight = resolveSize(totalHeight, heightMeasureSpec);
        setMeasuredDimension(resolvedWidth, resolvedHeight);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int padLeft = getPaddingLeft();
        int padRight = getPaddingRight();
        int availableWidth = Math.max(0, (r - l) - padLeft - padRight);

        List<View> visible = collectVisibleChildren();
        int count = visible.size();
        int[] widths = new int[count];
        int[] heights = new int[count];
        for (int i = 0; i < count; i++) {
            View child = visible.get(i);
            widths[i] = child.getMeasuredWidth();
            heights[i] = child.getMeasuredHeight();
        }

        List<RowLayout> rows = computeRows(widths, heights, availableWidth, horizontalGapPx);
        int top = getPaddingTop();
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            RowLayout row = rows.get(rowIndex);
            int left = centeredRowStart(padLeft, availableWidth, row.width);
            for (int i = row.startIndex; i < row.endIndex; i++) {
                View child = visible.get(i);
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int childTop = top + (row.height - ch) / 2;
                child.layout(left, childTop, left + cw, childTop + ch);
                left += cw + horizontalGapPx;
            }
            top += row.height + verticalGapPx;
        }
    }

    private List<View> collectVisibleChildren() {
        int total = getChildCount();
        List<View> visible = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() != View.GONE) {
                visible.add(child);
            }
        }
        return visible;
    }
}
