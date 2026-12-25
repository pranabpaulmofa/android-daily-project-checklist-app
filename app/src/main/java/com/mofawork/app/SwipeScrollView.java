package com.mofawork.app;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ScrollView;

/** Scrolls up and down as usual, and slides sideways to the neighbouring page. */
class SwipeScrollView extends ScrollView {
    interface Pages {
        /** by is 1 for the page on the right, -1 for the left. */
        boolean has(int by);
        void open(int by);
    }

    private enum Drag { UNDECIDED, SIDEWAYS, OTHER }

    private static final int SLIDE_MS = 160;
    private final Pages pages;
    private final int slop, flingSpeed;
    private Drag drag = Drag.OTHER;
    private float startX, startY;
    private boolean sliding;
    private VelocityTracker speed;

    SwipeScrollView(Context context, Pages pages) {
        super(context);
        this.pages = pages;
        ViewConfiguration c = ViewConfiguration.get(context);
        slop = c.getScaledTouchSlop();
        flingSpeed = c.getScaledMinimumFlingVelocity() * 8;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (sliding || decide(e)) return true;
        return super.onInterceptTouchEvent(e);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (sliding) return true;
        boolean was = drag == Drag.SIDEWAYS;
        if (!decide(e)) return super.onTouchEvent(e);
        if (!was) {
            // The scroll view saw the start of this touch, so tell it the touch is no longer its own.
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
        }
        float dx = e.getRawX() - startX;
        int by = dx < 0 ? 1 : -1;
        speed.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                // At the first and last page it gives only a little, to show there is nothing further.
                page().setTranslationX(pages.has(by) ? dx : dx / 5);
                break;
            case MotionEvent.ACTION_UP:
                speed.computeCurrentVelocity(1000);
                float v = speed.getXVelocity();
                boolean far = Math.abs(dx) > getWidth() / 3f && v * dx >= 0;
                boolean quick = Math.abs(v) > flingSpeed && v * dx > 0;
                finish(pages.has(by) && (far || quick) ? by : 0);
                break;
            case MotionEvent.ACTION_CANCEL:
                finish(0);
                break;
            default:
        }
        return true;
    }

    /** Works out whether this touch is a sideways slide. The first clear direction wins. */
    private boolean decide(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            drag = pages.has(1) || pages.has(-1) ? Drag.UNDECIDED : Drag.OTHER;
            startX = e.getRawX();
            startY = e.getRawY();
            if (speed != null) speed.recycle();
            speed = VelocityTracker.obtain();
        } else if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN && drag == Drag.UNDECIDED) {
            drag = Drag.OTHER;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && drag == Drag.UNDECIDED) {
            float dx = Math.abs(e.getRawX() - startX), dy = Math.abs(e.getRawY() - startY);
            if (dx > slop && dx > dy * 1.5f) drag = Drag.SIDEWAYS;
            else if (dy > slop) drag = Drag.OTHER;
        }
        return drag == Drag.SIDEWAYS;
    }

    private View page() { return getChildAt(0); }

    private void finish(int by) {
        drag = Drag.OTHER;
        sliding = true;
        if (by == 0) {
            page().animate().translationX(0).setDuration(SLIDE_MS).withEndAction(() -> sliding = false);
            return;
        }
        page().animate().translationX(-by * getWidth()).setDuration(SLIDE_MS).withEndAction(() -> {
            pages.open(by);
            page().setTranslationX(by * getWidth());
            page().animate().translationX(0).setDuration(SLIDE_MS).withEndAction(() -> sliding = false);
        });
    }

    @Override protected void onDetachedFromWindow() {
        page().animate().cancel();
        page().setTranslationX(0);
        sliding = false;
        super.onDetachedFromWindow();
    }
}
