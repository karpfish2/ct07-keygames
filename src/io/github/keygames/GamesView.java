package io.github.keygames;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.view.View;

/** Весь экран выбора рисует один View: заголовок, три карточки и подписи софт-клавиш. */
final class GamesView extends View {
    private static final String[] TITLES = {"2048", "Блоки", "Змейка"};
    private static final String[] DESCRIPTIONS = {"соедини плитки", "тетрис 10×20", "ретро-ЖК"};

    int sel;
    final int[] records = new int[3];

    private final float d, sp;
    private final Drawable[] icons;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private ThemeColors colors;
    private int seed = -1;
    private int w, h, m, softH, top, cardH, gap;

    GamesView(Context c) {
        super(c);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        d = dm.density;
        sp = dm.scaledDensity;
        icons = new Drawable[]{
                c.getResources().getDrawable(R.drawable.ic_2048),
                c.getResources().getDrawable(R.drawable.ic_blocks),
                c.getResources().getDrawable(R.drawable.ic_snake),
        };
        setSeed(4);
    }

    void setSeed(int value) {
        if (seed == value && colors != null) return;
        seed = value;
        colors = ThemeColors.from(value, true);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        m = Math.max(4, Math.round(8 * d));
        softH = Math.round(Math.max(30 * d, 15 * sp * 1.6f));
        int headerH = Math.round(58 * d);
        gap = Math.max(3, Math.round(8 * d));
        top = headerH + m;
        int bottom = h - softH - m;
        cardH = Math.max(Math.round(52 * d), (bottom - top - 2 * gap) / TITLES.length);
    }

    private void roundRect(Canvas c, float l, float t, float r, float b, float radius, int color) {
        fill.setColor(color);
        rect.set(l, t, r, b);
        c.drawRoundRect(rect, radius, radius, fill);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (w == 0 || h == 0 || colors == null) return;
        c.drawColor(colors.surface);
        drawHeader(c);
        for (int i = 0; i < TITLES.length; i++) drawCard(c, i);
        drawSoft(c);
    }

    private void drawHeader(Canvas c) {
        text.setTextAlign(Paint.Align.LEFT);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(28 * sp);
        text.setColor(colors.primary);
        c.drawText("ИГРЫ", m, m + 25 * sp, text);
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(14 * sp);
        text.setColor(colors.onSurfaceVariant);
        c.drawText("CT07 · выбери игру", m, m + 43 * sp, text);
    }

    private void drawCard(Canvas c, int i) {
        int pad = Math.max(4, Math.round(8 * d));
        int t = top + i * (cardH + gap);
        int l = m, r = w - m;
        boolean selected = i == sel;
        roundRect(c, l, t, r, t + cardH, 8 * d,
                selected ? colors.primaryContainer : colors.surfaceContainerHigh);

        int iconSize = Math.min(Math.round(52 * d), cardH - 2 * pad);
        int iconLeft = l + pad;
        int iconTop = t + (cardH - iconSize) / 2;
        icons[i].setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize);
        icons[i].draw(c);

        int titleColor = selected ? colors.onPrimaryContainer : colors.onSurface;
        int subColor = selected ? colors.onPrimaryContainer : colors.onSurfaceVariant;
        float tx = iconLeft + iconSize + pad;
        text.setTextAlign(Paint.Align.LEFT);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(19 * sp);
        text.setColor(titleColor);
        c.drawText(TITLES[i], tx, t + cardH * 0.40f, text);
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(14 * sp);
        text.setColor(subColor);
        c.drawText(DESCRIPTIONS[i], tx, t + cardH * 0.68f, text);

        float recordX = r - pad - 30 * d;
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(11 * sp);
        text.setColor(subColor);
        c.drawText("РЕКОРД", recordX, t + cardH * 0.36f, text);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextSize(20 * sp);
        text.setColor(colors.primary);
        c.drawText(records[i] > 0 ? String.valueOf(records[i]) : "—",
                recordX, t + cardH * 0.72f, text);
        text.setTypeface(Typeface.DEFAULT);
    }

    private void drawSoft(Canvas c) {
        int sy = h - softH;
        fill.setColor(colors.outlineVariant);
        c.drawRect(m, sy, w - m, sy + Math.max(1, d), fill);
        text.setTextSize(15 * sp);
        text.setColor(colors.onSurfaceVariant);
        float base = sy + (softH + text.getTextSize() * 0.7f) / 2f;
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText("1–3", m, base, text);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText("OK — играть", w / 2f, base, text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText("Выход", w - m, base, text);
    }
}
