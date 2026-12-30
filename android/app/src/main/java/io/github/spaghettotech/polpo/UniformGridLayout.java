package io.github.spaghettotech.polpo;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * Lays its children out in equal cells. Every child is first measured at its
 * natural size; the widest and the tallest child set the cell size, which is
 * then applied to all of them, so the longest label decides the size of every
 * button.
 *
 * <p>In grid mode the cells flow into as many columns as fit in the available
 * width (the grid is centred). In single-column mode every cell sits in one
 * centred column. The cell size is recomputed on every measure pass, so it
 * follows resizes and any change of the children (text, font, theme).</p>
 */
public class UniformGridLayout extends ViewGroup {

    public static final int ALIGN_TOP = 0;
    public static final int ALIGN_CENTER = 1;
    public static final int ALIGN_BOTTOM = 2;

    private boolean singleColumn = false;
    private int horizontalGap = 0;
    private int verticalGap = 0;
    private int verticalAlign = ALIGN_TOP;

    private int cellWidth = 0;
    private int cellHeight = 0;
    private int columns = 1;
    private int rows = 0;

    public UniformGridLayout(Context context) {
        super(context);
    }

    public void setSingleColumn(boolean single) {
        if (singleColumn == single)
            return;
        singleColumn = single;
        requestLayout();
    }

    public void setGaps(int horizontal, int vertical) {
        horizontalGap = Math.max(0, horizontal);
        verticalGap = Math.max(0, vertical);
        requestLayout();
    }

    /** Where the block of cells sits when it is shorter than this view. */
    public void setVerticalAlign(int align) {
        verticalAlign = align;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int padH = getPaddingLeft() + getPaddingRight();
        int padV = getPaddingTop() + getPaddingBottom();
        int available = widthMode == MeasureSpec.UNSPECIFIED ? 0 : Math.max(0, widthSize - padH);

        int unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int maxW = 0;
        int maxH = 0;
        int visible = 0;
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE)
                continue;
            child.measure(unspecified, unspecified);
            maxW = Math.max(maxW, child.getMeasuredWidth());
            maxH = Math.max(maxH, child.getMeasuredHeight());
            visible++;
        }

        cellWidth = maxW;
        if (available > 0 && cellWidth > available)
            cellWidth = available;
        cellHeight = maxH;

        if (visible == 0) {
            columns = 1;
            rows = 0;
        } else if (singleColumn) {
            columns = 1;
            rows = visible;
        } else {
            if (available > 0 && cellWidth > 0)
                columns = Math.max(1, (available + horizontalGap) / (cellWidth + horizontalGap));
            else
                columns = visible;
            columns = Math.min(columns, visible);
            rows = (visible + columns - 1) / columns;
        }

        int exactW = MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY);
        int exactH = MeasureSpec.makeMeasureSpec(cellHeight, MeasureSpec.EXACTLY);
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() != GONE)
                child.measure(exactW, exactH);
        }

        int gridW = columns * cellWidth + Math.max(0, columns - 1) * horizontalGap;
        int gridH = rows * cellHeight + Math.max(0, rows - 1) * verticalGap;
        setMeasuredDimension(resolveSize(gridW + padH, widthMeasureSpec),
                resolveSize(gridH + padV, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        int available = width - getPaddingLeft() - getPaddingRight();
        int gridW = columns * cellWidth + Math.max(0, columns - 1) * horizontalGap;
        int gridH = rows * cellHeight + Math.max(0, rows - 1) * verticalGap;
        int x0 = getPaddingLeft() + Math.max(0, (available - gridW) / 2);
        int spare = height - getPaddingTop() - getPaddingBottom() - gridH;
        int y0 = getPaddingTop();
        if (spare > 0) {
            if (verticalAlign == ALIGN_BOTTOM)
                y0 += spare;
            else if (verticalAlign == ALIGN_CENTER)
                y0 += spare / 2;
        }
        int index = 0;
        int count = getChildCount();
        int visible = 0;
        for (int i = 0; i < count; i++)
            if (getChildAt(i).getVisibility() != GONE)
                visible++;
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE)
                continue;
            int row = index / columns;
            int col = index % columns;
            // A last row that is not full sits in the middle as well.
            int inRow = Math.min(columns, visible - row * columns);
            int shift = (columns - inRow) * (cellWidth + horizontalGap) / 2;
            int left = x0 + shift + col * (cellWidth + horizontalGap);
            int top = y0 + row * (cellHeight + verticalGap);
            child.layout(left, top, left + cellWidth, top + cellHeight);
            index++;
        }
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }
}
