package io.github.keygames;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.view.View;

/** Google Dino: весь экран рисует один View — HUD, динозаврик, препятствия, меню и софт-клавиши. */
final class DinoView extends View {
    static final int MENU = 0, PLAY = 1, PAUSE = 2, OVER = 3;
    static final String[] PALETTE_NAMES = {"День", "Ночь", "ЖК", "Цвет Key*"};

    DinoGame game;
    int state = MENU, sel, best;
    String[] items = new String[0], values = new String[0];
    boolean newRecord;

    private final float d, sp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int w, h, m, softH, groundY;
    private int bg, ink, accent, muted, cloud;

    DinoView(Context c) {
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
            bg = 0xFFF7F7F7;
            ink = 0xFF535353;
            accent = 0xFF535353;
            muted = 0xFF9AA0A6;
            cloud = 0xFFDADCE0;
        } else if (index == 1) {
            bg = 0xFF202124;
            ink = 0xFFE8EAED;
            accent = 0xFF8AB4F8;
            muted = 0xFF9AA0A6;
            cloud = 0xFF3C4043;
        } else if (index == 2) {
            bg = 0xFFAEBF8E;
            ink = 0xFF1E2A14;
            accent = ink;
            muted = ThemeColors.withAlpha(ink, 0x70);
            cloud = ThemeColors.withAlpha(ink, 0x18);
        } else {
            double hue = ThemeColors.toLch(ThemeColors.SEEDS[keySeed])[2];
            bg = ThemeColors.tone(hue, 4, 10);
            ink = ThemeColors.tone(hue, 4, 90);
            accent = ThemeColors.tone(hue, 60, 75);
            muted = ThemeColors.tone(hue, 8, 65);
            cloud = ThemeColors.tone(hue, 8, 22);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        m = Math.max(4, Math.round(8 * d));
        softH = Math.round(Math.max(30 * d, 15 * sp * 1.6f));
        groundY = h - softH - Math.round(52 * d);
        if (game != null) {
            game.groundY = groundY;
            if (game.onGround) game.playerY = groundY;
        }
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
        c.drawColor(bg);
        if (game == null) return;
        drawClouds(c);
        drawHud(c);
        rect(c, 0, groundY, w, groundY + Math.max(1, d), muted);
        int offset = (int) (game.distance * 0.6f) % 37;
        for (int x = -offset; x < w; x += 37) {
            rect(c, x, groundY + 7, x + 8, groundY + 8, muted);
            rect(c, x + 18, groundY + 15, x + 24, groundY + 16, muted);
        }
        for (int i = 0; i < game.count; i++) drawObstacle(c, i);
        drawDino(c);
    }

    private static String number(int value) {
        String s = String.valueOf(value);
        StringBuilder out = new StringBuilder();
        for (int i = s.length(); i < 5; i++) out.append('0');
        return out.append(s).toString();
    }

    private void drawHud(Canvas c) {
        text.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        text.setTextSize(14 * sp);
        float y = m + 15 * sp;
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(muted);
        c.drawText("СЧЁТ", m, y, text);
        text.setColor(ink);
        c.drawText(number(game.score), m + 42 * sp, y, text);
        text.setTextAlign(Paint.Align.RIGHT);
        text.setColor(muted);
        c.drawText("HI", w - m - 42 * sp, y, text);
        text.setColor(ink);
        c.drawText(number(best), w - m, y, text);
        text.setTypeface(Typeface.DEFAULT);
    }

    private void drawClouds(Canvas c) {
        int travel = w + 90;
        for (int i = 0; i < 3; i++) {
            int x = (int) (i * 97 - game.distance * 0.12f) % travel;
            if (x < 0) x += travel;
            x -= 45;
            int y = 45 + i * 27;
            rect(c, x, y + 5, x + 30, y + 11, cloud);
            rect(c, x + 7, y, x + 21, y + 10, cloud);
        }
    }

    private void drawObstacle(Canvas c, int i) {
        int x = Math.round(game.ox[i]), y = Math.round(game.oy[i]);
        if (game.type[i] == 2) {
            // Птица: тело, голова, клюв и машущее крыло.
            rect(c, x + 5, y + 7, x + 24, y + 16, ink);
            rect(c, x + 20, y + 2, x + 28, y + 11, ink);
            rect(c, x + 28, y + 6, x + 31, y + 9, ink);
            if (((int) (game.distance / 12) & 1) == 0) {
                rect(c, x + 8, y, x + 17, y + 9, ink);
            } else {
                rect(c, x + 8, y + 13, x + 17, y + 20, ink);
            }
            rect(c, x + 24, y + 4, x + 26, y + 6, bg);
            return;
        }
        cactus(c, x, groundY, game.oh[i]);
        if (game.type[i] == 1) cactus(c, x + 16, groundY, game.oh[i] - 8);
    }

    private void cactus(Canvas c, int x, int bottom, int height) {
        int top = bottom - height;
        rect(c, x + 4, top, x + 10, bottom, ink);
        rect(c, x, top + 8, x + 4, top + 11, ink);
        rect(c, x, top + 5, x + 3, top + 15, ink);
        rect(c, x + 10, top + 12, x + 14, top + 15, ink);
        rect(c, x + 11, top + 8, x + 14, top + 19, ink);
    }

    private void drawDino(Canvas c) {
        int x = 30;
        float y = game.playerY;
        if (game.duck && game.onGround) {
            rect(c, x + 5, y - 20, x + 36, y - 6, ink);
            rect(c, x + 30, y - 25, x + 47, y - 12, ink);
            rect(c, x + 43, y - 18, x + 50, y - 12, ink);
            rect(c, x - 4, y - 18, x + 8, y - 12, ink);
            rect(c, x + 40, y - 23, x + 43, y - 20, bg);
            rect(c, x + 12, y - 6, x + 18, y, ink);
            rect(c, x + 29, y - 6, x + 35, y - 2, ink);
            return;
        }
        // Голова, морда, тело, хвост и лапа — узнаваемый силуэт Chrome Dino.
        rect(c, x + 18, y - 40, x + 38, y - 25, ink);
        rect(c, x + 33, y - 32, x + 45, y - 24, ink);
        rect(c, x + 8, y - 29, x + 29, y - 10, ink);
        rect(c, x, y - 26, x + 10, y - 20, ink);
        rect(c, x + 3, y - 31, x + 10, y - 24, ink);
        rect(c, x + 25, y - 21, x + 34, y - 18, ink);
        rect(c, x + 31, y - 37, x + 34, y - 34, bg);
        if (!game.onGround) {
            rect(c, x + 12, y - 10, x + 20, y - 4, ink);
            rect(c, x + 23, y - 10, x + 29, y - 6, ink);
        } else if (((int) (game.distance / 10) & 1) == 0) {
            rect(c, x + 11, y - 10, x + 18, y, ink);
            rect(c, x + 24, y - 10, x + 29, y - 4, ink);
        } else {
            rect(c, x + 12, y - 10, x + 17, y - 4, ink);
            rect(c, x + 23, y - 10, x + 30, y, ink);
        }
    }

    private void overlay(Canvas c, String title, String line1, String line2) {
        float left = 14 * d, right = w - 14 * d;
        float height = 88 * sp, top = (h - softH - height) / 2f;
        rect(c, left, top, right, top + height, bg);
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
        c.drawColor(bg);
        centered(c, "DINO", m + 40 * sp, 40 * sp, ink);
        centered(c, "беги, прыгай, пригибайся", m + 59 * sp, 14 * sp, muted);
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
            text.setColor(selected ? bg : ink);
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
                middle = "Прыжок";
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
        rect(c, m, sy, w - m, sy + Math.max(1, d), muted);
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
