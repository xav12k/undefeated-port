package com.undefeated.volvisionmods;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/** GLASS PAD: UNDEFEATED's touch buttons, Shadow Xavier's layout. See-through frosted glass with a thin light edge: round A B X Y with
 *  coloured letters, rounded triggers and bumpers in the corners, four round arrows, two sticks, View and Menu at the top. */
final class PadWhole {
    /** the places in the 1088 x 540 design and half the width and height: A B X Y LB RB LT RT L3 R3, the arrows, the sticks */
    static final int CROSS = 10, LEFT = 11, RIGHT = 12, COUNT = 13;
    static final float[][] AT = { { 953, 380, 27, 27 }, { 1005.5f, 328, 27, 27 }, { 900.5f, 328, 27, 27 }, { 953, 275, 27, 27 },
        { 89, 148.5f, 55, 20 }, { 1000, 148, 55, 20 }, { 85, 97.5f, 55, 20 }, { 1000, 96, 55, 20 },
        { 232.5f, 234, 18, 18 }, { 908, 486, 17, 17 }, { 277.5f, 450, 68, 68 }, { 142.5f, 315, 58, 58 }, { 776.75f, 466.5f, 58, 58 } };
    private static final String[] NAME = { "A", "B", "X", "Y", "LB", "RB", "LT", "RT", "L3", "R3" };
    /** the letters of A B X Y: green, red, blue, yellow */
    private static final int[] LETTER = { 0xFF62E07A, 0xFFFF5F5F, 0xFF5AAEFF, 0xFFFFD84D };
    private static final int GLASS_TOP = 0x40FFFFFF, GLASS_LOW = 0x1EFFFFFF, SHADE = 0x38000000, PRESS = 0x5CFFFFFF, EDGE = 0x5AFFFFFF, WORD = 0xF2FFFFFF;

    private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    PadWhole() {
        s.setStyle(Paint.Style.STROKE); s.setStrokeJoin(Paint.Join.ROUND);
        t.setTextAlign(Paint.Align.CENTER); t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    }
    private static Path poly(float... p) { Path a = new Path(); a.moveTo(p[0], p[1]); for (int i = 2; i < p.length; i += 2) a.lineTo(p[i], p[i + 1]); a.close(); return a; }
    private void ring(Canvas cv, float x, float y, float r, int c, float w) { s.setColor(c); s.setStrokeWidth(w); cv.drawCircle(x, y, r, s); }
    /** frosted glass from y0 to y1: a dark base under a light film, brighter while held */
    private void glass(float y0, float y1, boolean down) {
        f.setColor(0xFFFFFFFF);
        f.setShader(new LinearGradient(0, y0, 0, y1, down ? new int[] { 0x70FFFFFF, PRESS } : new int[] { GLASS_TOP, GLASS_LOW }, null, Shader.TileMode.CLAMP));
    }
    private void word(Canvas cv, String n, float x, float y, float size, int c) {
        t.setTextSize(size);
        t.setColor(0x66000000); cv.drawText(n, x + size * 0.04f, y + size * 0.4f, t);
        t.setColor(c); cv.drawText(n, x, y + size * 0.36f, t);
    }

    /** a round glass button without its sign */
    void disc(Canvas cv, float x, float y, float r, int rim, float w, boolean down) {
        f.setColor(SHADE); cv.drawCircle(x, y, r, f);
        glass(y - r, y + r, down); cv.drawCircle(x, y, r, f); f.setShader(null);
        ring(cv, x, y, r - w * 0.5f, down ? 0xB0FFFFFF : rim, w);
    }
    void disc(Canvas cv, float x, float y, float r, boolean down) { disc(cv, x, y, r, EDGE, Math.max(1.5f, r * 0.05f), down); }

    /** button i of A B X Y LB RB LT RT L3 R3; hw, hh: half its width and height */
    void button(Canvas cv, int i, float x, float y, float hw, float hh, boolean down) {
        if (i < 4) { disc(cv, x, y, hw, down); word(cv, NAME[i], x, y, hw * 0.95f, down ? 0xFFFFFFFF : LETTER[i]); return; }
        if (i > 7) { disc(cv, x, y, hw, down); word(cv, NAME[i], x, y, hw * 0.78f, WORD); return; }
        final float q = hh * 0.62f;
        box.set(x - hw, y - hh, x + hw, y + hh);
        f.setColor(SHADE); cv.drawRoundRect(box, q, q, f);
        glass(y - hh, y + hh, down); cv.drawRoundRect(box, q, q, f); f.setShader(null);
        final float w = Math.max(1.5f, hh * 0.07f);
        box.inset(w * 0.5f, w * 0.5f);
        s.setColor(down ? 0xB0FFFFFF : EDGE); s.setStrokeWidth(w); cv.drawRoundRect(box, q, q, s);
        word(cv, NAME[i], x, y, hh * 0.95f, WORD);
    }

    /** the four arrows, each a round button of its own; r: half the size of all four; down: up 1, down 2, left 4, right 8 */
    void cross(Canvas cv, float x, float y, float r, int down) {
        final float k = r / 80f, d = 48 * k, b = 25 * k, a = 9 * k;
        for (int i = 0; i < 4; i++) {
            float dx = i == 3 ? 1 : i == 2 ? -1 : 0, dy = i == 1 ? 1 : i == 0 ? -1 : 0, cx = x + dx * d, cy = y + dy * d;
            boolean on = (down >> i & 1) != 0;
            disc(cv, cx, cy, b, on);
            f.setColor(WORD);
            cv.drawPath(poly(cx + dx * a + dy * 0, cy + dy * a, cx - dx * a * 0.6f + dy * a, cy - dy * a * 0.6f + dx * a, cx - dx * a * 0.6f - dy * a, cy - dy * a * 0.6f - dx * a), f);
        }
    }

    /** the ground of a stick */
    void well(Canvas cv, float x, float y, float r) {
        f.setColor(0xFFFFFFFF);
        f.setShader(new RadialGradient(x, y, r, new int[] { 0x10FFFFFF, 0x18FFFFFF, 0x2AFFFFFF }, new float[] { 0f, 0.7f, 1f }, Shader.TileMode.CLAMP));
        cv.drawCircle(x, y, r, f); f.setShader(null);
        f.setColor(0x24000000); cv.drawCircle(x, y, r, f);
        ring(cv, x, y, r - r * 0.015f, 0x48FFFFFF, Math.max(1.5f, r * 0.03f));
    }
    /** the part of a stick that moves; r: the ground's */
    void knob(Canvas cv, boolean isLeft, float x, float y, float r) {
        final float q = r * 0.42f;
        f.setColor(0x30000000); cv.drawCircle(x, y + r * 0.03f, q * 1.04f, f);
        f.setColor(0xFFFFFFFF); f.setShader(new LinearGradient(0, y - q, 0, y + q, new int[] { 0xB8E6E8EC, 0x9CC4C7CD }, null, Shader.TileMode.CLAMP));
        cv.drawCircle(x, y, q, f); f.setShader(null);
        ring(cv, x, y, q, 0x60FFFFFF, Math.max(1.2f, r * 0.02f));
    }

    /** the small buttons at the top: 0 View, 1 the switch, 2 Menu */
    void top(Canvas cv, int i, float x, float y, float r) {
        if (i == 1) { ring(cv, x, y, r * 0.42f, 0xE6FFFFFF, r * 0.14f); f.setColor(0xFFFFFFFF); cv.drawCircle(x, y, r * 0.15f, f); return; }
        word(cv, i == 0 ? "View" : "Menu", x, y, r * 0.62f, WORD);
    }
}
