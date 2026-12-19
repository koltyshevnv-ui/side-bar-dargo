package ru.dargo.sidebar.toggle;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/**
 * Корневой контейнер оверлей-панели: перехватывает горизонтальный свайп,
 * даже если касание началось на кнопке, и передаёт его в Listener сервиса.
 */
public class SwipeFrameLayout extends FrameLayout {

    public interface Listener {
        boolean canStartSwipe(float rawX, float rawY);

        void onSwipeStart(float rawX, float rawY);

        void onSwipeMove(float rawX, float rawY);

        void onSwipeEnd(float rawX, float rawY, boolean cancelled);
    }

    private Listener listener;
    private int touchSlop;
    private float downX;
    private float downY;
    private boolean dragging = false;

    public SwipeFrameLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (listener == null) {
            return false;
        }
        float rawX = ev.getRawX();
        float rawY = ev.getRawY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = rawX;
                downY = rawY;
                dragging = false;
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (dragging) {
                    return true;
                }
                if (!listener.canStartSwipe(downX, downY)) {
                    return false;
                }
                float dx = rawX - downX;
                float dy = rawY - downY;
                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true;
                    listener.onSwipeStart(downX, downY);
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (listener == null) {
            return super.onTouchEvent(ev);
        }
        float rawX = ev.getRawX();
        float rawY = ev.getRawY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = rawX;
                downY = rawY;
                dragging = false;
                return listener.canStartSwipe(rawX, rawY);
            case MotionEvent.ACTION_MOVE:
                if (!dragging) {
                    if (!listener.canStartSwipe(downX, downY)) {
                        return true;
                    }
                    float dx = rawX - downX;
                    float dy = rawY - downY;
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                        dragging = true;
                        listener.onSwipeStart(downX, downY);
                    } else {
                        return true;
                    }
                }
                listener.onSwipeMove(rawX, rawY);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    listener.onSwipeEnd(rawX, rawY,
                            ev.getActionMasked() == MotionEvent.ACTION_CANCEL);
                } else {
                    listener.onSwipeEnd(rawX, rawY, true);
                }
                return true;
        }
        return true;
    }
}
