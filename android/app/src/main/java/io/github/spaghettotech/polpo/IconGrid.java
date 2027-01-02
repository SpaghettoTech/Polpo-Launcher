package io.github.spaghettotech.polpo;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * App icons that fill the space they are given: the number of columns and the
 * size of the icons follow the box, every row is centred (the last, shorter one
 * too) and the whole stands in the middle. Nothing is rebuilt while the box is
 * resized. When the icons would become too small it grows, and scrolls.
 *
 * A child is a vertical LinearLayout: the icon, and possibly its name below.
 */
final class IconGrid extends ViewGroup {
    private final float dp;
    private final java.util.function.IntConsumer sized;
    private int max, told;
    private int columns = 1, cellW, cellH;

    /**
     * @param maxIconDp the largest icon wanted, 0 for as large as the box allows
     * @param sized     told the size of the icons in pixels when it has changed
     */
    IconGrid(Context context, int maxIconDp, java.util.function.IntConsumer sized) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        this.sized = sized;
        setMax(maxIconDp);
    }

    void setMax(int dps) {
        max = dps <= 0 ? Integer.MAX_VALUE : Math.round(dps * dp);
        requestLayout();
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        told = 0; // it comes with a small picture
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), n = getChildCount();
        // Inside a ScrollView the mode is unspecified, the size is the viewport.
        int seen = MeasureSpec.getSize(heightSpec);
        int w = Math.max(1, width - getPaddingLeft() - getPaddingRight());
        int h = Math.max(1, seen - getPaddingTop() - getPaddingBottom());
        if (n == 0) {
            setMeasuredDimension(width, seen);
            return;
        }
        int label = 0;
        int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        for (int i = 0; i < n; i++) {
            LinearLayout item = (LinearLayout) getChildAt(i);
            if (item.getChildCount() > 1) {
                View name = item.getChildAt(1);
                name.measure(any, any);
                label = Math.max(label, name.getMeasuredHeight());
            }
        }
        int gap = Math.round(8 * dp), best = fit(n, w, h, label, gap);
        if (label > 0) {
            // Names keep in proportion with large icons.
            float sp = Math.max(9f, Math.min(13f, best / dp / 6f));
            label = 0;
            for (int i = 0; i < n; i++) {
                View name = ((LinearLayout) getChildAt(i)).getChildAt(1);
                if (!(name instanceof TextView))
                    continue;
                if (Math.abs(((TextView) name).getTextSize() - TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                        getResources().getDisplayMetrics())) > 0.5f)
                    ((TextView) name).setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
                name.measure(any, any);
                label = Math.max(label, name.getMeasuredHeight());
            }
            best = fit(n, w, h, label, gap);
        }
        if (label > 0 && best < Math.round(26 * dp) && fit(n, w, h, 0, gap) >= Math.round(18 * dp)) {
            // No room for names in so low a box: the icons alone fit it.
            label = 0;
            best = fit(n, w, h, 0, gap);
        }
        for (int i = 0; i < n; i++) {
            LinearLayout item = (LinearLayout) getChildAt(i);
            if (item.getChildCount() > 1)
                item.getChildAt(1).setVisibility(label > 0 ? VISIBLE : GONE);
        }
        if (best < Math.round(18 * dp)) {
            best = Math.min(Math.round(30 * dp), Math.max(1, w - gap));
            columns = Math.max(1, Math.min(n, w / (best + (label > 0 ? 3 : 1) * gap)));
        }
        place(n, width, seen, w, h, label, gap, best);
    }

    /** The largest icon with which everything fits; sets the columns for it. */
    private int fit(int n, int w, int h, int label, int gap) {
        int best = 0;
        float shape = 0;
        for (int c = 1; c <= n; c++) {
            int rows = (n + c - 1) / c;
            float cw = w / (float) c, ch = h / (float) rows;
            // A name needs some width to say anything.
            // Large icons keep a larger distance.
            int size = Math.min(max, Math.round(Math.min(Math.min(cw - gap, cw * (label > 0 ? 0.8f : 0.86f)),
                    Math.min(ch - label - gap / 3f, (ch - label) * 0.92f))));
            float square = Math.abs(cw - ch) + (c * rows - n) * dp;
            if (size > best || size == best && square < shape) {
                best = size;
                shape = square;
                columns = c;
            }
        }
        return best;
    }

    private void place(int n, int width, int seen, int w, int h, int label, int gap, int best) {
        int rows = (n + columns - 1) / columns;
        cellW = w / columns;
        cellH = Math.max(h / rows, best + label + gap / 3);
        for (int i = 0; i < n; i++) {
            LinearLayout item = (LinearLayout) getChildAt(i);
            LayoutParams lp = item.getChildAt(0).getLayoutParams();
            if (lp.width != best || lp.height != best) {
                lp.width = lp.height = best;
                item.getChildAt(0).setLayoutParams(lp);
            }
            item.measure(MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY));
        }
        if (best != told) {
            told = best;
            if (sized != null)
                post(() -> sized.accept(told));
        }
        setMeasuredDimension(width, Math.max(seen, rows * cellH + getPaddingTop() + getPaddingBottom()));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int n = getChildCount(), rows = (n + columns - 1) / columns;
        int w = r - l - getPaddingLeft() - getPaddingRight(), h = b - t - getPaddingTop() - getPaddingBottom();
        int top = getPaddingTop() + Math.max(0, (h - rows * cellH) / 2);
        for (int i = 0; i < n; i++) {
            int row = i / columns, here = Math.min(columns, n - row * columns);
            int x = getPaddingLeft() + (w - here * cellW) / 2 + (i % columns) * cellW, y = top + row * cellH;
            getChildAt(i).layout(x, y, x + cellW, y + cellH);
        }
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }
}
