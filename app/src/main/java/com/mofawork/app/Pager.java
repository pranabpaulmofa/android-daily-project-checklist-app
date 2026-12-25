package com.mofawork.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * Pages side by side that follow the finger. Only positions change during a slide; nothing is
 * rebuilt, so it stays smooth. Pages from slideCount on can be shown but not slid to.
 */
class Pager extends FrameLayout {
    interface Listener {
        /** The page is about to come into view and must have its content. */
        void prepare(int page);
        /** The user let go and the slide will end on this page. */
        void selected(int page);
        void settled();
    }

    private static final float TURN_AT = 0.3f;
    static final int LONGEST_MS = 200, SHORTEST_MS = 70;

    private final Listener listener;
    private final int slideCount, slop, flingSpeed;
    private int current;
    /** Which page is at the left edge; between two whole numbers while sliding. */
    private float position;
    private boolean undecided, dragging;
    private float startX, startY, anchorX, anchorPosition;
    private VelocityTracker speed;
    private ValueAnimator settle;

    Pager(Context context, int slideCount, Listener listener) {
        super(context);
        this.slideCount = slideCount;
        this.listener = listener;
        ViewConfiguration c = ViewConfiguration.get(context);
        slop = c.getScaledTouchSlop();
        flingSpeed = Math.round(250 * getResources().getDisplayMetrics().density);
    }

    boolean isMoving() { return dragging || settle != null; }

    /** Goes straight to a page. */
    void show(int page) {
        stopSettling();
        dragging = undecided = false;
        current = page;
        moveTo(page);
        rest();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return track(e); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!track(e)) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                drag(e.getX());
                break;
            case MotionEvent.ACTION_UP:
                speed.computeCurrentVelocity(1000);
                release(speed.getXVelocity());
                break;
            case MotionEvent.ACTION_CANCEL:
                settleOn(current, 0);
                break;
            default:
        }
        return true;
    }

    /** A list still coasting claims a touch at once; it has to wait until the direction is clear. */
    @Override public void requestDisallowInterceptTouchEvent(boolean disallow) {
        if (!(disallow && undecided)) super.requestDisallowInterceptTouchEvent(disallow);
    }

    /** Follows the touch; true once it is a sideways slide. A page that scrolls first keeps the touch. */
    private boolean track(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (speed == null) speed = VelocityTracker.obtain();
            else speed.clear();
            startX = e.getX();
            startY = e.getY();
            dragging = false;
            undecided = current < slideCount && getWidth() > 0;
            if (settle != null) {
                if (Math.abs(position - current) > 0.05f) {
                    // Caught in motion: carry on from here at once.
                    stopSettling();
                    dragging = true;
                    undecided = false;
                    anchorX = startX;
                    anchorPosition = position;
                } else {
                    settle.end();
                }
            }
        }
        if (speed != null) speed.addMovement(e);
        if (undecided && action == MotionEvent.ACTION_MOVE) {
            float dx = e.getX() - startX, dy = e.getY() - startY;
            if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                undecided = false;
                dragging = true;
                // Start from where the slop ended, so the page does not jump.
                anchorX = startX + Math.copySign(slop, dx);
                anchorPosition = position;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            } else if (Math.abs(dy) > slop) {
                undecided = false;
            }
        }
        return dragging;
    }

    private void drag(float x) {
        float to = anchorPosition - (x - anchorX) / getWidth();
        to = Math.max(current - 1, Math.min(current + 1, to));
        // Past the first and last page it gives only a little.
        if (to < 0) to /= 5;
        if (to > slideCount - 1) to = slideCount - 1 + (to - slideCount + 1) / 5;
        moveTo(to);
    }

    private void release(float velocity) {
        int to = current;
        if (velocity < -flingSpeed) to = (int) Math.floor(position) + 1;
        else if (velocity > flingSpeed) to = (int) Math.ceil(position) - 1;
        else if (Math.abs(position - current) > TURN_AT) to = position > current ? current + 1 : current - 1;
        to = Math.max(current - 1, Math.min(current + 1, to));
        to = Math.max(0, Math.min(slideCount - 1, to));
        if (to != current) {
            current = to;
            listener.selected(to);
        }
        settleOn(to, velocity);
    }

    private void settleOn(int page, float velocity) {
        dragging = false;
        float distance = Math.abs(page - position) * getWidth();
        if (distance < 1) {
            moveTo(page);
            rest();
            return;
        }
        // Keeps the speed of the finger: a decelerating move starts at twice its average speed.
        float ms = velocity == 0 ? LONGEST_MS : 2000 * distance / Math.abs(velocity);
        settle = ValueAnimator.ofFloat(position, page);
        settle.setDuration((long) Math.max(SHORTEST_MS, Math.min(LONGEST_MS, ms)));
        settle.setInterpolator(new DecelerateInterpolator());
        settle.addUpdateListener(a -> moveTo((float) a.getAnimatedValue()));
        settle.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                settle = null;
                rest();
            }
        });
        settle.start();
    }

    private void stopSettling() {
        if (settle == null) return;
        settle.removeAllListeners();
        settle.cancel();
        settle = null;
    }

    private void moveTo(float to) {
        position = to;
        for (int i = 0; i < getChildCount(); i++) {
            View page = getChildAt(i);
            float offset = i - to;
            boolean inView = Math.abs(offset) < 1 && (i < slideCount || i == current);
            if (inView && page.getVisibility() != VISIBLE) {
                listener.prepare(i);
                page.setVisibility(VISIBLE);
            } else if (!inView && page.getVisibility() == VISIBLE) {
                page.setVisibility(INVISIBLE);
            }
            page.setTranslationX(offset * getWidth());
            // While moving, each page is one ready-made picture for the graphics chip to shift.
            int layer = inView && offset != 0 ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE;
            if (page.getLayerType() != layer && (layer != LAYER_TYPE_NONE || !isMoving())) page.setLayerType(layer, null);
        }
    }

    private void rest() {
        moveTo(position);
        listener.settled();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        moveTo(position);
    }

    @Override protected void onDetachedFromWindow() {
        stopSettling();
        super.onDetachedFromWindow();
    }
}
