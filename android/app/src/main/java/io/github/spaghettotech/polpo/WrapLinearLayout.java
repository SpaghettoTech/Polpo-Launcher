package io.github.spaghettotech.polpo;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;

/**
 * Horizontal chip container used by the horizontal sidebar.
 *
 * <p>When wrapping is enabled the children flow into as many rows as needed
 * inside the available width; when it is disabled they stay on a single row
 * and let the surrounding HorizontalScrollView scroll. The natural width of a
 * child is always measured, so a chip never stretches to fill a row.</p>
 */
public class WrapLinearLayout extends LinearLayout {

    private boolean wrapEnabled = true;
    private int wrapWidth = 0;
    /** Maximum number of rows; 0 means unlimited. Extra chips stay on the
     *  last row and are reached by scrolling the surrounding scroll view. */
    private int maxRows = 0;

    private int[] childX = new int[0];
    private int[] childY = new int[0];

    public WrapLinearLayout(Context context) {
        super(context);
        init();
    }

    public WrapLinearLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public WrapLinearLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setOrientation(HORIZONTAL);
        setWillNotDraw(true);
    }

    /** Enables multi-row flow. Disabled keeps the old single scrolling row. */
    public void setWrapEnabled(boolean enabled) {
        if (wrapEnabled == enabled)
            return;
        wrapEnabled = enabled;
        requestLayout();
    }

    /** Viewport width this container may use when wrapping. */
    public void setWrapWidth(int widthPx) {
        int width = Math.max(0, widthPx);
        if (wrapWidth == width)
            return;
        wrapWidth = width;
        requestLayout();
    }

    /** Caps the flow at {@code rows}; 0 removes the cap. */
    public void setMaxRows(int rows) {
        int value = Math.max(0, rows);
        if (maxRows == value)
            return;
        maxRows = value;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int paddingLeft = getPaddingLeft();
        int paddingRight = getPaddingRight();
        int paddingTop = getPaddingTop();
        int paddingBottom = getPaddingBottom();

        int available;
        if (wrapEnabled) {
            available = wrapWidth > 0 ? wrapWidth : widthSize;
            if (available <= 0)
                available = widthSize;
        } else {
            available = 0;
        }
        int contentWidth = Math.max(0, available - paddingLeft - paddingRight);

        int count = getChildCount();
        if (childX.length < count) {
            childX = new int[count];
            childY = new int[count];
        }

        int x = 0;
        int y = 0;
        int row = 0;
        int rowHeight = 0;
        int maxWidth = 0;
        int totalHeight = 0;

        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == View.GONE) {
                childX[i] = 0;
                childY[i] = 0;
                continue;
            }
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            int horizontal = lp.leftMargin + lp.rightMargin;
            int vertical = lp.topMargin + lp.bottomMargin;

            child.measure(
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

            int childWidth = child.getMeasuredWidth() + horizontal;
            int childHeight = child.getMeasuredHeight() + vertical;

            if (wrapEnabled && contentWidth > 0 && x > 0
                    && x + childWidth > contentWidth
                    && (maxRows <= 0 || row + 1 < maxRows)) {
                x = 0;
                y += rowHeight;
                rowHeight = 0;
                row++;
            }

            childX[i] = x;
            childY[i] = y;
            x += childWidth;
            if (x > maxWidth)
                maxWidth = x;
            if (childHeight > rowHeight)
                rowHeight = childHeight;
        }

        totalHeight = y + rowHeight;
        int naturalWidth = maxWidth + paddingLeft + paddingRight;
        int desiredWidth;
        if (wrapEnabled && available > 0) {
            // When the row cap pushes the remaining chips past the viewport,
            // let the scroll view see the real width instead of clipping them
            // at the right edge.
            desiredWidth = Math.max(available, naturalWidth);
        } else {
            desiredWidth = naturalWidth;
        }
        int desiredHeight = totalHeight + paddingTop + paddingBottom;

        setMeasuredDimension(
                resolveSize(desiredWidth, widthMeasureSpec),
                resolveSize(desiredHeight, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int paddingLeft = getPaddingLeft();
        int paddingTop = getPaddingTop();
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == View.GONE)
                continue;
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            int left = paddingLeft + childX[i] + lp.leftMargin;
            int top = paddingTop + childY[i] + lp.topMargin;
            child.layout(left, top, left + child.getMeasuredWidth(),
                    top + child.getMeasuredHeight());
        }
    }
}
