package io.github.keygames;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.KeyEvent;

/**
 * Сборник игр для кнопочного CT07: после запуска показывает пять карточек.
 * Стрелки — выбор, OK/зелёная/левая софт — играть, 1/2/3/4/5 — сразу открыть игру,
 * правая софт/BACK — выйти. Каждая игра остаётся отдельной Activity в этом же APK;
 * её «К играм» просто завершает Activity и возвращает сюда.
 */
public final class GamesActivity extends Activity {
    private static final String[] GAME_CLASSES = {
            "io.github.key2048.Game2048Activity",
            "io.github.keyblocks.BlocksActivity",
            "io.github.keysnake.SnakeActivity",
            "io.github.keygames.DinoActivity",
            "io.github.keygames.FlappyActivity",
    };
    private static final int NONE = Integer.MIN_VALUE, EXIT = -1;

    private final Handler handler = new Handler();
    private GamesView view;
    private SharedPreferences prefs;
    private int sel, pending = NONE;

    private final ContentObserver mouseObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean self) {
            MouseMode.removeSelf(GamesActivity.this);
        }
    };

    private final ContentObserver accentObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean self) {
            applyTheme();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        MouseMode.removeSelf(this);
        super.onCreate(b);
        prefs = getSharedPreferences("games", MODE_PRIVATE);
        sel = clamp(prefs.getInt("sel", 0), 0, GAME_CLASSES.length - 1);
        view = new GamesView(this);
        view.setFocusable(false); // все клавиши обрабатывает Activity, а не системный поиск фокуса
        view.sel = sel;
        setContentView(view);
        refreshRecords();
    }

    @Override
    protected void onResume() {
        super.onResume();
        MouseMode.removeSelf(this);
        getContentResolver().registerContentObserver(MouseMode.URI, false, mouseObserver);
        getContentResolver().registerContentObserver(
                Settings.Global.getUriFor("keyapps_accent"), false, accentObserver);
        applyTheme();
        refreshRecords();
    }

    @Override
    protected void onPause() {
        pending = NONE;
        prefs.edit().putInt("sel", sel).apply();
        getContentResolver().unregisterContentObserver(mouseObserver);
        getContentResolver().unregisterContentObserver(accentObserver);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void applyTheme() {
        view.setSeed(ThemeColors.defaultSeed(this, 4));
    }

    /** Рекорды читаются из prefs игр; у блоков и змейки они отдельные для каждого уровня. */
    private void refreshRecords() {
        int[] r = view.records;
        r[0] = Math.max(0, getSharedPreferences("game2048", MODE_PRIVATE).getInt("best", 0));
        r[1] = bestAcrossLevels(getSharedPreferences("blocks", MODE_PRIVATE));
        r[2] = bestAcrossLevels(getSharedPreferences("snake", MODE_PRIVATE));
        r[3] = Math.max(0, getSharedPreferences("dino", MODE_PRIVATE).getInt("best", 0));
        r[4] = Math.max(0, getSharedPreferences("flappy", MODE_PRIVATE).getInt("best", 0));
        view.invalidate();
    }

    private static int bestAcrossLevels(SharedPreferences p) {
        int best = 0;
        for (int lv = 1; lv <= 9; lv++) best = Math.max(best, p.getInt("best" + lv, 0));
        return best;
    }

    private void openGame(int index) {
        if (index < 0 || index >= GAME_CLASSES.length) return;
        sel = index;
        view.sel = sel;
        prefs.edit().putInt("sel", sel).apply();
        Intent intent = new Intent();
        intent.setClassName(this, GAME_CLASSES[index]);
        startActivity(intent);
    }

    private int actionForKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_CALL:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
                return sel;
            case KeyEvent.KEYCODE_1:
            case KeyEvent.KEYCODE_2:
            case KeyEvent.KEYCODE_3:
            case KeyEvent.KEYCODE_4:
            case KeyEvent.KEYCODE_5:
                return code - KeyEvent.KEYCODE_1;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
                return EXIT;
            default:
                return NONE;
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                sel = (sel - 1 + GAME_CLASSES.length) % GAME_CLASSES.length;
                view.sel = sel;
                view.invalidate();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                sel = (sel + 1) % GAME_CLASSES.length;
                view.sel = sel;
                view.invalidate();
                return true;
        }
        int action = actionForKey(code);
        if (action != NONE) {
            // Запускаем на отпускании: keyup не должен уйти уже открытой игре.
            if (event.getRepeatCount() == 0) pending = action;
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_POUND:
                return true;
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return true;
        return super.onKeyDown(code, event);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent event) {
        int action = actionForKey(code);
        if (action != NONE) {
            if (pending != NONE && !event.isCanceled()) {
                int run = pending;
                pending = NONE;
                if (run == EXIT) finish();
                else openGame(run);
            }
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_POUND:
                return true;
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return true;
        return super.onKeyUp(code, event);
    }
}
