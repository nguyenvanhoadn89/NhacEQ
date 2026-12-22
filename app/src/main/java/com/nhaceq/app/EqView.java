package com.nhaceq.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.nhaceq.app.eq.EqConfig;

import java.util.Locale;

/** Mười cần gạt dọc của EQ, kéo trực tiếp bằng ngón tay. */
public final class EqView extends View {
    interface Listener {
        void onGainsChanged(float[] gains);
    }

    private static final float STEP = 0.5f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int accent;
    private final int muted;
    private final float dp;

    private float[] gains = new float[EqConfig.BANDS];
    private boolean bright = true;
    private int dragging = -1;
    private Listener listener;

    public EqView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        accent = ContextCompat.getColor(context, R.color.accent);
        muted = ContextCompat.getColor(context, R.color.text_secondary);
        track.setColor(ContextCompat.getColor(context, R.color.surface_high));
        track.setStrokeWidth(6 * dp);
        track.setStrokeCap(Paint.Cap.ROUND);
        fill.setStrokeWidth(6 * dp);
        fill.setStrokeCap(Paint.Cap.ROUND);
        grid.setColor(ContextCompat.getColor(context, R.color.surface_high));
        grid.setStrokeWidth(dp);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
    }

    void setListener(Listener value) {
        listener = value;
    }

    void setGains(float[] value, boolean enabled) {
        gains = value;
        bright = enabled;
        invalidate();
    }

    private float top() {
        return 32 * dp;
    }

    private float bottom() {
        return getHeight() - 36 * dp;
    }

    private float yFor(float gain) {
        return top() + (EqConfig.MAX_GAIN - gain) / (2 * EqConfig.MAX_GAIN) * (bottom() - top());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float column = getWidth() / (float) EqConfig.BANDS;
        for (int db = -12; db <= 12; db += 6) {
            canvas.drawLine(0, yFor(db), getWidth(), yFor(db), grid);
        }
        fill.setColor(bright ? accent : muted);
        for (int i = 0; i < EqConfig.BANDS; i++) {
            float x = column * (i + 0.5f);
            float y = yFor(gains[i]);
            canvas.drawLine(x, top(), x, bottom(), track);
            canvas.drawLine(x, yFor(0), x, y, fill);
            canvas.drawCircle(x, y, (i == dragging ? 12 : 9) * dp, fill);
            text.setColor(i == dragging ? accent : muted);
            canvas.drawText(gains[i] == 0 ? "0" : String.format(Locale.ROOT, "%+.1f", gains[i]),
                    x, 14 * dp, text);
            int hz = EqConfig.FREQUENCIES[i];
            canvas.drawText(hz >= 1000 ? hz / 1000 + "k" : String.valueOf(hz),
                    x, getHeight() - 8 * dp, text);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = Math.max(0, Math.min(EqConfig.BANDS - 1,
                        (int) (event.getX() / getWidth() * EqConfig.BANDS)));
                getParent().requestDisallowInterceptTouchEvent(true);
                drag(event.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                drag(event.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void drag(float y) {
        float gain = EqConfig.MAX_GAIN - (y - top()) / (bottom() - top()) * 2 * EqConfig.MAX_GAIN;
        gain = Math.round(gain / STEP) * STEP;
        gain = Math.max(-EqConfig.MAX_GAIN, Math.min(EqConfig.MAX_GAIN, gain));
        if (gain != gains[dragging]) {
            float[] changed = gains.clone();
            changed[dragging] = gain;
            gains = changed;
            if (listener != null) {
                listener.onGainsChanged(changed);
            }
        }
        invalidate();
    }
}