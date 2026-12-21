package br.eder.envios;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Grade 3x3 para gravar o desenho de desbloqueio (pontos numerados de 0 a 8). */
public class PatternView extends View {
    public interface Done { void on(int[] seq); }

    Done done;
    private final List<Integer> seq = new ArrayList<>();
    private final float[] cx = new float[9], cy = new float[9];
    private float cell, fx, fy;
    private boolean drawing;
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG), on = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PatternView(Context c) {
        super(c);
        dot.setColor(Color.parseColor("#C9B8A6"));
        on.setColor(Color.parseColor("#E8772E"));
        line.setColor(Color.parseColor("#E8772E"));
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        cell = Math.min(w, h) / 3f;
        float ox = (w - cell * 3) / 2f, oy = (h - cell * 3) / 2f;
        for (int i = 0; i < 9; i++) {
            cx[i] = ox + cell * (i % 3 + 0.5f);
            cy[i] = oy + cell * (i / 3 + 0.5f);
        }
        line.setStrokeWidth(cell * 0.08f);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, w);
    }

    @Override
    protected void onDraw(Canvas c) {
        for (int i = 1; i < seq.size(); i++) c.drawLine(cx[seq.get(i - 1)], cy[seq.get(i - 1)], cx[seq.get(i)], cy[seq.get(i)], line);
        if (drawing && !seq.isEmpty()) c.drawLine(cx[seq.get(seq.size() - 1)], cy[seq.get(seq.size() - 1)], fx, fy, line);
        for (int i = 0; i < 9; i++) c.drawCircle(cx[i], cy[i], cell * (seq.contains(i) ? 0.14f : 0.09f), seq.contains(i) ? on : dot);
    }

    private void hit(float x, float y) {
        for (int i = 0; i < 9; i++) {
            float dx = x - cx[i], dy = y - cy[i];
            if (dx * dx + dy * dy < cell * cell * 0.09f && !seq.contains(i)) seq.add(i);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        fx = e.getX();
        fy = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                seq.clear();
                drawing = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                hit(fx, fy);
                break;
            case MotionEvent.ACTION_MOVE:
                hit(fx, fy);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                drawing = false;
                int[] out = new int[seq.size()];
                for (int i = 0; i < out.length; i++) out[i] = seq.get(i);
                if (done != null) done.on(out);
                break;
        }
        invalidate();
        return true;
    }

    void clear() { seq.clear(); invalidate(); }
}
