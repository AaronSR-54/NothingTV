package com.aaronsr.nothingtv;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** Contornos en unidades de 100 de alto. Se construyen una vez por cifra. */
final class ClockFaces {
    static final String[] NAMES = {"Matriz", "Serif", "Fluido"};
    private final Path[] serif = new Path[11], fluid = new Path[11];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Cada fila de cinco bits representa los nodos de un trazo.
    private static final int[][] ROWS = {
        {14,17,17,17,14}, {2,6,2,2,7}, {14,17,6,8,31}, {14,17,6,17,14},
        {2,6,10,31,2}, {15,16,14,1,30}, {14,16,30,17,14}, {31,2,4,8,16},
        {14,17,14,17,14}, {14,17,15,1,14}, {14,17,16,17,14} // C
    };

    private static Path fluid(int digit) {
        Path p = new Path();
        Path links = new Path();
        int[] rows = ROWS[digit];
        for (int j=0; j<5; j++) for (int i=0; i<5; i++) {
            int bit = 16 >> i;
            if ((rows[j] & bit) == 0) continue;
            float x = 10 + 20*i, y = 10 + 20*j;
            p.addCircle(x, y, 10, Path.Direction.CW);
            if ((rows[j] & (bit >> 1)) != 0) p.addRect(x,y-10,x+20,y+10,Path.Direction.CW);
            if (j == 4) continue;
            if ((rows[j+1] & bit) != 0) p.addRect(x-10,y,x+10,y+20,Path.Direction.CW);
            for (int direction=-1; direction<=1; direction+=2) {
                int next = direction < 0 ? bit << 1 : bit >> 1;
                if ((rows[j+1] & next) == 0 || (rows[j] & next) != 0 || (rows[j+1] & bit) != 0) continue;
                // Enlaces diagonales con cintura curva entre los extremos circulares.
                float left = direction > 0 ? x : x-20;
                float top = direction > 0 ? y : y+20;
                Path link = new Path();
                link.moveTo(0,10);
                link.cubicTo(8,10,10,12,10,20);
                link.lineTo(20,10);
                link.cubicTo(12,10,10,8,10,0);
                link.close();
                Matrix m = new Matrix();
                m.setScale(1, direction);
                m.postTranslate(left, top);
                link.transform(m);
                links.addPath(link);
            }
        }
        // Unificar los contornos antes de dibujar para que no queden costuras.
        Path result = new Path();
        result.op(p, links, Path.Op.UNION);
        return result;
    }

    private static Path serif(int digit) {
        Path p = new Path();
        if (digit == 1) {
            p.moveTo(0,15); p.lineTo(15,15); p.quadTo(30,15,30,0);
            p.lineTo(36,0); p.lineTo(36,87); p.quadTo(36,94,44,94);
            p.lineTo(57,94); p.lineTo(57,100); p.lineTo(0,100); p.lineTo(0,94);
            p.lineTo(15,94); p.quadTo(22,94,22,87); p.lineTo(22,28);
            p.quadTo(22,21,15,21); p.lineTo(0,21); p.close();
        } else if (digit == 0) {
            p.addOval(0,0,68,100,Path.Direction.CW);
            p.addOval(17,5,51,95,Path.Direction.CCW);
        } else {
            Paint font = new Paint(Paint.ANTI_ALIAS_FLAG);
            font.setTypeface(Typeface.SERIF);
            font.setTextSize(200);
            font.getTextPath(digit == 10 ? "C" : Integer.toString(digit),0,1,0,0,p);
            RectF bounds = new RectF();
            p.computeBounds(bounds,true);
            Matrix m = new Matrix();
            m.setRectToRect(bounds,new RectF(0,0,65,100),Matrix.ScaleToFit.FILL);
            p.transform(m);
        }
        return p;
    }

    private static float advance(char c, boolean joined) {
        if (c == ':') return joined ? 35 : 13;
        if (c == '-') return joined ? 66 : 52;
        if (c == '°') return joined ? 45 : 36;
        return joined ? (c == '1' ? 65 : 105) : (c == '1' ? 66 : 77);
    }

    static float width(String value, int style, float height) {
        float units = 0;
        for (int i=0; i<value.length(); i++) units += advance(value.charAt(i), style == 2);
        return (units - (style == 2 ? 5 : 10)) * height / 100;
    }

    private final Path wave = new Path();

    private Path numeral(int n, boolean joined) {
        Path[] cache = joined ? fluid : serif;
        if (cache[n] == null) cache[n] = joined ? fluid(n) : serif(n);
        return cache[n];
    }

    private void drawNumeral(Canvas c, char digit, boolean joined, float dy) {
        if (digit == ' ') return;
        c.save();
        // Ancho fijo solo en la hora para que el 1 no desplace las demás cifras.
        c.translate(digit == '1' ? (joined ? -20 : 5) : 0, dy);
        c.drawPath(numeral(digit-'0', joined), paint);
        c.restore();
    }

    private void roll(Canvas c, char old, char next, float t) {
        c.save();
        c.clipRect(-1, -1, 69, 101);
        drawNumeral(c, old, false, -112*t);
        drawNumeral(c, next, false, 112*(1-t));
        c.restore();
    }

    private void flow(Canvas c, char old, char next, float t) {
        // Máscaras complementarias: los trazos comunes nunca se desplazan.
        float y = 142*t - 21;
        float bend = 32 * (float)Math.sin(Math.PI * t);
        wave.rewind();
        wave.moveTo(-2, -2);
        wave.lineTo(102, -2);
        wave.lineTo(102, y);
        wave.cubicTo(80, y-bend, 62, y+bend, 45, y);
        wave.cubicTo(26, y-bend, 12, y+bend, -2, y);
        wave.close();
        c.save();
        c.clipOutPath(wave);
        drawNumeral(c, old, true, 0);
        c.restore();
        c.save();
        // El solape compensa el antialias de los dos recortes sobre trazos comunes.
        wave.offset(0, 1.2f);
        c.clipPath(wave);
        drawNumeral(c, next, true, 0);
        c.restore();
    }

    private void colon(Canvas c, float x, boolean joined) {
        float cx = x + (joined ? 15 : 2);
        float radius = joined ? 10 : 3;
        c.drawCircle(cx, joined ? 30 : 35, radius, paint);
        c.drawCircle(cx, joined ? 70 : 65, radius, paint);
    }

    float drawTime(Canvas canvas, String time, String old, float progress, int style,
                   float left, float baseline, float height, int color) {
        boolean joined = style == 2;
        paint.setColor(color);
        float x = 0;
        canvas.save();
        canvas.translate(left, baseline-height);
        canvas.scale(height/100, height/100);
        int slots = 5;
        for (int i=0; i<slots; i++) {
            int index = i + time.length() - slots;
            int previous = old == null ? -1 : i + old.length() - slots;
            char next = index < 0 ? ' ' : time.charAt(index);
            char before = previous < 0 ? ' ' : old.charAt(previous);
            if (next == ':') {
                colon(canvas, x, joined);
                x += advance(':', joined);
                continue;
            }
            canvas.save();
            canvas.translate(x, 0);
            if (progress < 1 && before != next) {
                float t = progress * progress * (3 - 2*progress);
                if (joined) flow(canvas, before, next, t);
                else roll(canvas, before, next, t);
            } else drawNumeral(canvas, next, joined, 0);
            canvas.restore();
            x += joined ? 105 : 77;
        }
        canvas.restore();
        return left+x*height/100;
    }

    float draw(Canvas canvas, String time, int style, float left, float baseline, float height, int color) {
        boolean joined = style == 2;
        paint.setColor(color);
        float x = 0;
        canvas.save();
        canvas.translate(left, baseline-height);
        canvas.scale(height/100, height/100);
        for (int i=0; i<time.length(); i++) {
            char c = time.charAt(i);
            float step = advance(c, joined);
            if (c == ':') {
                colon(canvas, x, joined);
            } else if (c == '-') {
                float r = joined ? 10 : 4;
                canvas.drawRoundRect(x,50-r,x+step-9,50+r,r,r,paint);
            } else if (c == '°') {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(joined ? 9 : 5);
                canvas.drawCircle(x+step*.4f, 16, 12, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                int n = c == 'C' ? 10 : c-'0';
                canvas.save();
                canvas.translate(x - (joined && n==1 ? 40 : 0),0);
                canvas.drawPath(numeral(n, joined),paint);
                canvas.restore();
            }
            x += step;
        }
        canvas.restore();
        return left+x*height/100;
    }
}
