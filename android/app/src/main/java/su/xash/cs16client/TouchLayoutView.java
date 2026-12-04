package su.xash.cs16client;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws a touch profile on a canvas shaped like the game screen and lets you
 * drag / resize the buttons. Coordinates are the engine's: x and y in 0..1.
 */
final class TouchLayoutView extends View {
    interface Listener {
        void onSelect(TouchProfile.Button b);

        void onEdited(TouchProfile.Button b);
    }

    private static final float MIN_SIZE = 0.02f;
    private static final int NONE = 0;
    private static final int MOVE = 1;
    private static final int RESIZE = 2;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint();
    private final RectF rect = new RectF();

    private List<TouchProfile.Button> buttons = new ArrayList<>();
    private TouchProfile.Button selected;
    private float ratio = 9f / 16f;
    private int grid = 0;
    private Listener listener;

    private int mode = NONE;
    private float downX, downY;
    private float startX1, startY1, startX2, startY2;

    TouchLayoutView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f * d);
        text.setColor(0xFFFFFFFF);
        text.setTextSize(11 * d);
        text.setTextAlign(Paint.Align.CENTER);
        gridPaint.setColor(0x22FFFFFF);
        gridPaint.setStrokeWidth(1f);
        setBackgroundColor(0xFF0B0C0F);
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setData(List<TouchProfile.Button> list, float ratio, int grid) {
        this.buttons = list;
        this.ratio = Math.max(0.25f, ratio);
        this.grid = Math.max(0, grid);
        if (selected != null && !list.contains(selected)) {
            selected = null;
        }
        requestLayout();
        invalidate();
    }

    void setSelected(TouchProfile.Button b) {
        selected = b;
        invalidate();
    }

    TouchProfile.Button getSelected() {
        return selected;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int hMax = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE : MeasureSpec.getSize(heightSpec);
        int h = Math.round(w * ratio);
        if (h > hMax) {
            h = hMax;
            w = Math.round(h / ratio);
        }
        setMeasuredDimension(w, h);
    }

    private float snapX(float v) {
        return grid > 0 ? Math.round(v * grid) / (float) grid : v;
    }

    private float snapY(float v) {
        if (grid <= 0) {
            return v;
        }
        float step = 1f / (grid * ratio);
        return Math.round(v / step) * step;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (grid > 0) {
            for (int i = 1; i < grid; i++) {
                float x = w * i / (float) grid;
                canvas.drawLine(x, 0, x, h, gridPaint);
            }
            float step = h / (grid * ratio);
            for (float y = step; y < h; y += step) {
                canvas.drawLine(0, y, w, y, gridPaint);
            }
        }
        for (TouchProfile.Button b : buttons) {
            rect.set(b.x1 * w, b.y1 * h, b.x2 * w, b.y2 * h);
            boolean hidden = (b.flags & TouchProfile.FL_HIDE) != 0;
            int alpha = hidden ? 30 : Math.max(50, Math.min(150, b.a / 2));
            fill.setColor((alpha << 24) | (clamp(b.r) << 16) | (clamp(b.g) << 8) | clamp(b.b));
            canvas.drawRect(rect, fill);
            boolean sel = b == selected;
            stroke.setColor(sel ? UiKit.ACCENT : (hidden ? 0x55FFFFFF : 0xAAFFFFFF));
            canvas.drawRect(rect, stroke);
            canvas.save();
            canvas.clipRect(rect);
            canvas.drawText(b.name, rect.centerX(), rect.centerY() + text.getTextSize() / 3f, text);
            canvas.restore();
        }
        if (selected != null) {
            rect.set(selected.x1 * w, selected.y1 * h, selected.x2 * w, selected.y2 * h);
            float hs = handleSize() / 2f;
            fill.setColor(UiKit.ACCENT);
            canvas.drawRect(rect.right - hs, rect.bottom - hs, rect.right + hs, rect.bottom + hs, fill);
        }
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private float handleSize() {
        return 22 * getResources().getDisplayMetrics().density;
    }

    private TouchProfile.Button hit(float nx, float ny) {
        for (int i = buttons.size() - 1; i >= 0; i--) {
            TouchProfile.Button b = buttons.get(i);
            if (nx >= b.x1 && nx <= b.x2 && ny >= b.y1 && ny <= b.y2) {
                return b;
            }
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int w = Math.max(1, getWidth());
        int h = Math.max(1, getHeight());
        float nx = e.getX() / w;
        float ny = e.getY() / h;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                mode = NONE;
                if (selected != null && (selected.flags & TouchProfile.FL_NOEDIT) == 0) {
                    float hs = handleSize();
                    if (Math.abs(e.getX() - selected.x2 * w) <= hs
                            && Math.abs(e.getY() - selected.y2 * h) <= hs) {
                        mode = RESIZE;
                    }
                }
                if (mode == NONE) {
                    TouchProfile.Button b = hit(nx, ny);
                    if (b != selected) {
                        selected = b;
                        if (listener != null) {
                            listener.onSelect(b);
                        }
                    }
                    if (b != null && (b.flags & TouchProfile.FL_NOEDIT) == 0) {
                        mode = MOVE;
                    }
                }
                if (selected != null) {
                    downX = nx;
                    downY = ny;
                    startX1 = selected.x1;
                    startY1 = selected.y1;
                    startX2 = selected.x2;
                    startY2 = selected.y2;
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (selected == null || mode == NONE) {
                    return true;
                }
                float dx = nx - downX;
                float dy = ny - downY;
                if (mode == MOVE) {
                    float bw = startX2 - startX1;
                    float bh = startY2 - startY1;
                    float x1 = Math.max(0f, Math.min(1f - bw, snapX(startX1 + dx)));
                    float y1 = Math.max(0f, Math.min(1f - bh, snapY(startY1 + dy)));
                    selected.x1 = x1;
                    selected.y1 = y1;
                    selected.x2 = x1 + bw;
                    selected.y2 = y1 + bh;
                } else {
                    selected.x2 = Math.max(selected.x1 + MIN_SIZE, Math.min(1f, snapX(startX2 + dx)));
                    selected.y2 = Math.max(selected.y1 + MIN_SIZE, Math.min(1f, snapY(startY2 + dy)));
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (selected != null && mode != NONE && listener != null) {
                    listener.onEdited(selected);
                }
                mode = NONE;
                return true;
            }
            default:
                return true;
        }
    }
}
