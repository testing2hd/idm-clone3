package com.linkrouter.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Lays children out left to right and wraps to a new line when a row is full (used for the folder chips). */
final class FlowLayout extends ViewGroup {
    private final int gapX, gapY;

    FlowLayout(Context c, int gapXpx, int gapYpx) {
        super(c);
        gapX = gapXpx;
        gapY = gapYpx;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int maxW = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, rowH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            v.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
            if (x > 0 && x + w > maxW) { y += rowH + gapY; x = 0; rowH = 0; }
            x += w + gapX;
            rowH = Math.max(rowH, h);
        }
        int total = y + rowH + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(MeasureSpec.getSize(wSpec), wSpec), resolveSize(total, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int maxW = r - l - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, rowH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
            if (x > 0 && x + w > maxW) { y += rowH + gapY; x = 0; rowH = 0; }
            int left = getPaddingLeft() + x, top = getPaddingTop() + y;
            v.layout(left, top, left + w, top + h);
            x += w + gapX;
            rowH = Math.max(rowH, h);
        }
    }
}
