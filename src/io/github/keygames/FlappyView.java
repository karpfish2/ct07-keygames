package io.github.keygames;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.view.View;

/** Flappy Bird: небо, трубы, птица, счёт, меню и софт-клавиши на одном View. */
final class FlappyView extends View {
    static final int MENU = 0, PLAY = 1, PAUSE = 2, OVER = 3;
    static final String[] PALETTE_NAMES = {"День", "Ночь", "ЖК", "Цвет Key*"};

    FlappyGame game;
    int state = MENU, sel, best;
    String[] items = new String[0], values = new String[0];
    boolean newRecord;

    private final float d, sp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int w, h, m, softH, groundY;
    private int sky, ink, accent, pipe, pipeDark, ground, bird, cloud;

    FlappyView(Context c) {
        super(c);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        d = dm.density;
        sp = dm.scaledDensity;
        setPalette(0, 4);
    }

    int groundY() {
        return groundY;
    }

    void setPalette(int index, int keySeed) {
        if (index == 0) {
            sky = 0xFF4EC0CA;
            ink = 0xFFFFFFFF;
            accent = 0xFFFFD54F;
            pipe = 0xFF5DBB63;
            pipeDark = 0xFF2E7D32;
            ground = 0xFFDFD895;
            bird = 0xFFFFD54F;
            cloud = 0x80FFFFFF;
        } else if (index == 1) {
            sky = 0xFF17233B;
            ink = 0xFFE8EAED;
            accent = 0xFF8AB4F8;
            pipe = 0xFF39734A;
            pipeDark = 0xFF1D452B;
            ground = 0xFF3A3F4A;
            bird = 0xFFFFD54F;
            cloud = 0xFF2B3A55;
        } else if (index == 2) {
            sky = 0xFFAEBF8E;
            ink = 0xFF1E2A14;
            accent = ink;
            pipe = ThemeColors.withAlpha(ink, 0x80);
            pipeDark = ink;
            ground = ThemeColors.withAlpha(ink, 0x25);
            bird = ink;
            cloud = ThemeColors.withAlpha(ink, 0x18);
        } else {
            double hue = ThemeColors.toLch(ThemeColors.SEEDS[keySeed])[2];
            sky = ThemeColors.tone(hue, 30, 25);
            ink = ThemeColors.tone(hue, 4, 95);
            accent = ThemeColors.tone(hue, 60, 80);
            pipe = ThemeColors.tone(hue + 60, 35, 45);
            pipeDark = ThemeColors.tone(hue + 60, 35, 25);
            ground = ThemeColors.tone(hue, 12, 35);
            bird = ThemeColors.tone(hue + 40, 70, 75);
            cloud = ThemeColors.tone(hue, 15, 40);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        m = Math.max(4, Math.round(8 * d));
        softH = Math.round(Math.max(30 * d, 15 * sp * 1.6f));
        groundY = h - softH - Math.round(30 * d);
        if (game != null) game.groundY = groundY;
    }

    private void rect(Canvas c, float l, float t, float r, float b, int color) {
        fill.setColor(color);
        c.drawRect(l, t, r, b, fill);
    }

    private void centered(Canvas c, String s, float y, float size, int color) {
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(size);
        text.setColor(color);
        c.drawText(s, w / 2f, y, text);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (w == 0 || h == 0) return;
        if (state == MENU) drawMenu(c);
        else {
            drawGame(c);
            if (state == PAUSE) overlay(c, "ПАУЗА", "OK — дальше", "");
            else if (state == OVER && game != null) {
                overlay(c, "КОНЕЦ ИГРЫ", "Счёт " + game.score,
                        newRecord ? "Новый рекорд!" : "Рекорд " + best);
            }
        }
        drawSoft(c);
    }

    private void drawGame(Canvas c) {
        c.drawColor(sky);
        if (game == null) return;
        drawClouds(c);
        for (int i = 0; i < game.count; i++) drawPipe(c, i);
        drawGround(c);
        drawBird(c);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        centered(c, String.valueOf(game.score), m + 31 * sp + 1, 30 * sp, pipeDark);
        centered(c, String.valueOf(game.score), m + 30 * sp, 30 * sp, ink);
        text.setTypeface(Typeface.DEFAULT);
        if (!game.started && state == PLAY) {
            centered(c, "OK — взлететь", groundY * 0.72f, 17 * sp, ink);
        }
    }

    private void drawClouds(Canvas c) {
        int travel = w + 90;
        for (int i = 0; i < 3; i++) {
            int x = (int) (i * 103 - game.time * 8) % travel;
            if (x < 0) x += travel;
            x -= 45;
            int y = 55 + i * 34;
            rect(c, x, y + 5, x + 32, y + 12, cloud);
            rect(c, x + 8, y, x + 23, y + 11, cloud);
        }
    }

    private void drawPipe(Canvas c, int i) {
        int x = Math.round(game.px[i]);
        int gap = Math.round(game.gapY[i]);
        int capH = 16, capOver = 4;
        // Верхняя и нижняя трубы, затем расширенные наконечники у проёма.
        pipeRect(c, x, 0, FlappyGame.PIPE_W, gap);
        pipeRect(c, x, gap + FlappyGame.GAP, FlappyGame.PIPE_W, groundY - gap - FlappyGame.GAP);
        pipeRect(c, x - capOver, gap - capH, FlappyGame.PIPE_W + 2 * capOver, capH);
        pipeRect(c, x - capOver, gap + FlappyGame.GAP, FlappyGame.PIPE_W + 2 * capOver, capH);
    }

    private void pipeRect(Canvas c, int x, int y, int width, int height) {
        if (height <= 0) return;
        rect(c, x, y, x + width, y + height, pipeDark);
        rect(c, x + 2, y, x + width - 2, y + height, pipe);
        rect(c, x + 5, y, x + 8, y + height, ThemeColors.withAlpha(ink, 0x35));
    }

    private void drawGround(Canvas c) {
        rect(c, 0, groundY, w, h - softH, ground);
        rect(c, 0, groundY, w, groundY + 2, pipeDark);
        int offset = (int) (game.time * game.speed) % 24;
        for (int x = -offset; x < w; x += 24) {
            rect(c, x, groundY + 7, x + 12, groundY + 10, ThemeColors.withAlpha(ink, 0x25));
        }
    }

    private void drawBird(Canvas c) {
        float x = FlappyGame.BIRD_X, y = game.birdY;
        float angle = game.started ? Math.max(-25, Math.min(70, game.vy / 8)) : 0;
        c.save();
        c.rotate(angle, x, y);
        rect.set(x - 11, y - 8, x + 11, y + 8);
        fill.setColor(bird);
        c.drawOval(rect, fill);
        // Крыло машет, пока игра идёт.
        int wing = ((int) (game.time * 10) & 1) == 0 ? -2 : 3;
        rect.set(x - 8, y + wing - 2, x + 2, y + wing + 4);
        fill.setColor(ThemeColors.withAlpha(ink, 0xC0));
        c.drawOval(rect, fill);
        rect(c, x + 5, y - 6, x + 10, y - 1, 0xFFFFFFFF);
        rect(c, x + 7, y - 5, x + 9, y - 3, 0xFF202124);
        rect(c, x + 9, y, x + 16, y + 4, 0xFFFF8F00);
        c.restore();
    }

    private void overlay(Canvas c, String title, String line1, String line2) {
        float left = 14 * d, right = w - 14 * d;
        float height = 88 * sp, top = (h - softH - height) / 2f;
        rect(c, left, top, right, top + height, sky);
        fill.setColor(ink);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(Math.max(1, 1.5f * d));
        rect.set(left, top, right, top + height);
        c.drawRect(rect, fill);
        fill.setStyle(Paint.Style.FILL);
        centered(c, title, top + height * 0.30f, 20 * sp, ink);
        centered(c, line1, top + height * 0.58f, 16 * sp, ink);
        if (!line2.isEmpty()) centered(c, line2, top + height * 0.82f, 14 * sp, accent);
    }

    private void drawMenu(Canvas c) {
        c.drawColor(sky);
        centered(c, "FLAPPY", m + 40 * sp, 36 * sp, ink);
        centered(c, "порхай между труб", m + 59 * sp, 14 * sp, cloud);
        centered(c, "РЕКОРД " + best, m + 80 * sp, 16 * sp, accent);
        int top = Math.round(m + 98 * sp);
        int bottom = h - softH - m;
        int rowH = Math.round(17 * sp * 1.9f);
        if (items.length > 0) rowH = Math.min(rowH, (bottom - top) / items.length);
        int l = m, r = w - m;
        for (int i = 0; i < items.length; i++) {
            int t = top + i * rowH;
            boolean selected = i == sel;
            if (selected) {
                fill.setColor(accent);
                rect.set(l, t, r, t + rowH - 2);
                c.drawRoundRect(rect, 4 * d, 4 * d, fill);
            }
            float base = t + (rowH - 2) / 2f + 16 * sp * 0.36f;
            text.setTextSize(16 * sp);
            text.setColor(selected ? pipeDark : ink);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(items[i], l + 6 * d, base, text);
            if (values[i] != null) {
                text.setTextAlign(Paint.Align.RIGHT);
                text.setTextSize(14 * sp);
                c.drawText(values[i], r - 6 * d, base, text);
            }
        }
    }

    private void drawSoft(Canvas c) {
        String left = "", middle = "", right = "";
        switch (state) {
            case MENU:
                left = game != null && !game.over ? "Игра" : "";
                middle = "Выбор";
                right = "К играм";
                break;
            case PLAY:
                left = "Меню";
                middle = "Взмах";
                right = "Пауза";
                break;
            case PAUSE:
                left = "Меню";
                middle = "Дальше";
                right = "Назад";
                break;
            case OVER:
                left = "Меню";
                middle = "Ещё";
                right = "Назад";
                break;
        }
        int sy = h - softH;
        rect(c, m, sy, w - m, sy + Math.max(1, d), ThemeColors.withAlpha(ink, 0x60));
        text.setTextSize(15 * sp);
        text.setColor(ink);
        float base = sy + (softH + text.getTextSize() * 0.7f) / 2f;
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(left, m, base, text);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(middle, w / 2f, base, text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(right, w - m, base, text);
    }
}
