package io.github.key2048;

import java.util.Arrays;
import java.util.Random;

/** Простые тесты без JUnit: запускаются обычной JVM через scripts/test.sh. */
public final class GameTest {
    private static int checks;

    public static void main(String[] args) {
        testStart();
        testMerges();
        testDirections();
        testMoveAndSpawn();
        testNoOp();
        testUndoAndWin();
        testGameOver();
        testSaveLoad();
        testCorruptSaves();
        testRandomGames();
        System.out.println("OK: " + checks + " проверок");
    }

    private static void testStart() {
        Game g = new Game(new Random(1));
        g.start();
        int count = 0;
        for (int v : g.cells) {
            if (v != 0) {
                count++;
                check(v == 2 || v == 4, "стартовая плитка 2 или 4");
            }
        }
        check(count == 2, "на старте две плитки");
        check(g.canMove(), "новая игра имеет ходы");
        check(!g.canUndo(), "на старте нечего отменять");
    }

    private static void testMerges() {
        Game g = game(
                2, 2, 2, 2,
                4, 4, 8, 0,
                2, 2, 4, 4,
                0, 0, 0, 0);
        check(g.move(Game.LEFT, false), "строки сдвинуты");
        cells(g,
                4, 4, 0, 0,
                8, 8, 0, 0,
                4, 8, 0, 0,
                0, 0, 0, 0);
        check(g.score == 28, "очки за независимые слияния");
        check(g.moves == 1, "счётчик ходов");

        g = game(2, 2, 4, 0);
        g.move(Game.LEFT, false);
        cells(g, 4, 4, 0, 0);
        check(g.score == 4, "новая четвёрка не сливается повторно");

        g = game(4, 4, 4, 0);
        g.move(Game.LEFT, false);
        cells(g, 8, 4, 0, 0);
        check(g.score == 8, "три одинаковые дают 8 и 4");
    }

    private static void testDirections() {
        Game g = game(0, 2, 0, 2);
        g.move(Game.LEFT, false);
        cells(g, 4, 0, 0, 0);

        g = game(0, 2, 0, 2);
        g.move(Game.RIGHT, false);
        cells(g, 0, 0, 0, 4);

        g = game(
                0, 0, 0, 0,
                2, 0, 0, 0,
                0, 0, 0, 0,
                2, 0, 0, 0);
        g.move(Game.UP, false);
        cells(g,
                4, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0);

        g = game(
                0, 0, 0, 0,
                2, 0, 0, 0,
                0, 0, 0, 0,
                2, 0, 0, 0);
        g.move(Game.DOWN, false);
        cells(g,
                0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0,
                4, 0, 0, 0);
    }

    private static void testMoveAndSpawn() {
        Game g = game(0, 2, 0, 2);
        int before = nonEmpty(g.cells);
        check(g.move(Game.LEFT), "обычный ход выполнен");
        check(nonEmpty(g.cells) == before, "две слились в одну и появилась одна");
        check(g.spawnIndex >= 0 && g.cells[g.spawnIndex] != 0, "запомнена новая плитка");
        check(g.motionCount == 2, "анимация обеих исходных плиток");
        check(g.lastGain == 4, "очки последнего хода");
        check(g.canUndo(), "ход можно отменить");
    }

    private static void testNoOp() {
        Game g = game(2, 4, 8, 16);
        String before = g.save();
        check(!g.move(Game.LEFT), "неподвижный ход отклонён");
        check(before.equals(g.save()), "неподвижный ход не меняет позицию и историю");
        check(g.motionCount == 0 && g.spawnIndex == -1, "нет анимации неподвижного хода");
    }

    private static void testUndoAndWin() {
        Game g = game(1024, 1024, 0, 0);
        int[] before = g.cells.clone();
        check(g.move(Game.LEFT), "выигрышный ход");
        check(g.won && g.maxTile() == 2048, "2048 зафиксирована");
        check(g.score == 2048, "очки за 2048");
        check(g.undo(), "отмена выигрышного хода");
        check(Arrays.equals(before, g.cells), "отмена вернула точную позицию");
        check(!g.won && g.score == 0 && g.moves == 0, "отмена вернула флаги и счёт");

        g = game(2, 2, 0, 0);
        g.move(Game.LEFT);
        g.move(Game.UP);
        check(g.canUndo(), "второй ход сохранён");
        int moves = g.moves;
        g.undo();
        check(g.moves == moves - 1, "отмена уменьшает номер хода");
    }

    private static void testGameOver() {
        Game g = game(
                2, 4, 2, 4,
                4, 2, 4, 2,
                2, 4, 2, 4,
                4, 2, 4, 2);
        check(!g.canMove(), "заполненное поле без пар — проигрыш");
        check(!g.move(Game.LEFT), "после проигрыша ход не выполняется");

        g = game(
                2, 2, 4, 8,
                4, 8, 16, 32,
                8, 16, 32, 64,
                16, 32, 64, 128);
        check(g.canMove(), "полное поле с парой ещё играется");
        check(g.move(Game.LEFT), "слияние на полном поле освобождает клетку");
    }

    private static void testSaveLoad() {
        Game g = new Game(new Random(42));
        g.start();
        g.move(Game.LEFT);
        g.move(Game.UP);
        String saved = g.save();
        Game loaded = Game.load(saved);
        check(loaded != null, "позиция загружена");
        check(saved.equals(loaded.save()), "сохранены поле, счёт и история");
        check(loaded.canUndo() == g.canUndo(), "сохранена доступность отмены");
        check(loaded.undo() && g.undo(), "отмена после загрузки");
        check(Arrays.equals(loaded.cells, g.cells), "одинаковая отмена после загрузки");
    }

    private static void testCorruptSaves() {
        check(Game.load(null) == null, "null отклонён");
        check(Game.load("") == null, "пустая строка отклонена");
        check(Game.load("1,0,0,0,3,0,0,0") == null, "не степень двойки отклонена");
        check(Game.load("2,0,0,0") == null, "неизвестная версия отклонена");
        Game g = new Game(new Random(2));
        g.start();
        check(Game.load(g.save() + ",99") == null, "лишние поля отклонены");
    }

    private static void testRandomGames() {
        Random random = new Random(2048);
        for (int n = 0; n < 20; n++) {
            Game g = new Game(random);
            g.start();
            for (int step = 0; step < 200 && g.canMove(); step++) {
                int oldMoves = g.moves, oldScore = g.score;
                boolean moved = g.move(random.nextInt(4));
                if (moved) {
                    check(g.moves == oldMoves + 1, "случайный ход увеличивает счётчик");
                    check(g.score >= oldScore, "очки не уменьшаются после хода");
                } else {
                    check(g.moves == oldMoves && g.score == oldScore, "пустой ход ничего не меняет");
                }
                for (int v : g.cells) {
                    check(v == 0 || (v >= 2 && (v & (v - 1)) == 0), "плитка остаётся степенью двойки");
                }
                if (step % 31 == 0) {
                    Game loaded = Game.load(g.save());
                    check(loaded != null, "случайная позиция сохраняется");
                    g = loaded;
                }
                if (step % 47 == 0 && g.canUndo()) {
                    int moves = g.moves;
                    check(g.undo() && g.moves == moves - 1, "отмена в случайной игре");
                }
            }
        }
    }

    private static Game game(int... values) {
        Game g = new Game(new Random(0));
        System.arraycopy(values, 0, g.cells, 0, values.length);
        return g;
    }

    private static int nonEmpty(int[] cells) {
        int n = 0;
        for (int v : cells) if (v != 0) n++;
        return n;
    }

    private static void cells(Game g, int... expected) {
        for (int i = 0; i < expected.length; i++) {
            check(g.cells[i] == expected[i], "клетка " + i + ": " + g.cells[i] + " != " + expected[i]);
        }
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
