package io.github.key2048;

import java.util.ArrayList;
import java.util.Random;

/**
 * Правила 2048 без Android и отрисовки. Плитки хранятся построчно, слева направо.
 * Один ход сливает каждую исходную плитку не более одного раза и добавляет 2 или 4.
 * Последние десять позиций доступны для отмены; вместе с позицией сохраняется и история.
 */
final class Game {
    static final int SIZE = 4, CELLS = SIZE * SIZE;
    static final int LEFT = 0, RIGHT = 1, UP = 2, DOWN = 3;
    static final int GOAL = 2048;
    static final int MAX_UNDO = 10;

    final int[] cells = new int[CELLS];
    int score, moves;
    boolean won;

    private final Random random;
    private final ArrayList<State> history = new ArrayList<State>();

    /** Данные последнего хода для анимации: каждая старая плитка движется в свою клетку. */
    final int[] motionFrom = new int[CELLS];
    final int[] motionTo = new int[CELLS];
    final int[] motionValue = new int[CELLS];
    int motionCount;
    int mergedMask, spawnIndex = -1, lastGain;

    Game() {
        this(new Random());
    }

    Game(Random random) {
        this.random = random;
    }

    private static final class State {
        final int[] cells;
        final int score, moves;
        final boolean won;

        State(int[] cells, int score, int moves, boolean won) {
            this.cells = cells.clone();
            this.score = score;
            this.moves = moves;
            this.won = won;
        }
    }

    void start() {
        for (int i = 0; i < CELLS; i++) cells[i] = 0;
        score = moves = 0;
        won = false;
        history.clear();
        clearMotion();
        spawn();
        spawn();
    }

    int at(int row, int col) {
        return cells[row * SIZE + col];
    }

    int maxTile() {
        int max = 0;
        for (int v : cells) max = Math.max(max, v);
        return max;
    }

    boolean canUndo() {
        return !history.isEmpty();
    }

    boolean canMove() {
        for (int i = 0; i < CELLS; i++) {
            if (cells[i] == 0) return true;
            int row = i / SIZE, col = i % SIZE;
            if (col + 1 < SIZE && cells[i] == cells[i + 1]) return true;
            if (row + 1 < SIZE && cells[i] == cells[i + SIZE]) return true;
        }
        return false;
    }

    boolean undo() {
        if (history.isEmpty()) return false;
        State s = history.remove(history.size() - 1);
        System.arraycopy(s.cells, 0, cells, 0, CELLS);
        score = s.score;
        moves = s.moves;
        won = s.won;
        clearMotion();
        return true;
    }

    private void clearMotion() {
        motionCount = 0;
        mergedMask = 0;
        spawnIndex = -1;
        lastGain = 0;
    }

    /** Добавляет плитку в случайную пустую клетку: 90% двойки, 10% четвёрки. */
    private int spawn() {
        int empty = 0;
        for (int v : cells) if (v == 0) empty++;
        if (empty == 0) return -1;
        int pick = random.nextInt(empty);
        for (int i = 0; i < CELLS; i++) {
            if (cells[i] != 0 || pick-- != 0) continue;
            cells[i] = random.nextInt(10) == 0 ? 4 : 2;
            spawnIndex = i;
            return i;
        }
        return -1;
    }

    /** Индекс клетки line, step в направлении хода; step 0 — край, к которому движутся плитки. */
    private static int position(int dir, int line, int step) {
        switch (dir) {
            case LEFT: return line * SIZE + step;
            case RIGHT: return line * SIZE + (SIZE - 1 - step);
            case UP: return step * SIZE + line;
            case DOWN: return (SIZE - 1 - step) * SIZE + line;
            default: throw new IllegalArgumentException("direction " + dir);
        }
    }

    boolean move(int dir) {
        return move(dir, true);
    }

    /** Вариант без случайной плитки нужен deterministic-тестам правил. */
    boolean move(int dir, boolean addRandom) {
        if (dir < LEFT || dir > DOWN || !canMove()) return false;
        int[] old = cells.clone();
        int oldScore = score, oldMoves = moves;
        boolean oldWon = won;
        clearMotion();

        int[] src = new int[SIZE];
        for (int line = 0; line < SIZE; line++) {
            int count = 0;
            for (int step = 0; step < SIZE; step++) {
                int p = position(dir, line, step);
                if (old[p] != 0) src[count++] = p;
            }
            int read = 0, write = 0;
            while (read < count) {
                int from = src[read];
                int value = old[from];
                int to = position(dir, line, write++);
                boolean merge = read + 1 < count && value == old[src[read + 1]];
                addMotion(from, to, value);
                if (merge) {
                    int second = src[++read];
                    addMotion(second, to, value);
                    value *= 2;
                    score += value;
                    lastGain += value;
                    mergedMask |= 1 << to;
                    won |= value >= GOAL;
                }
                cells[to] = value;
                read++;
            }
            while (write < SIZE) cells[position(dir, line, write++)] = 0;
        }

        boolean changed = false;
        for (int i = 0; i < CELLS; i++) {
            if (cells[i] != old[i]) { changed = true; break; }
        }
        if (!changed) {
            System.arraycopy(old, 0, cells, 0, CELLS);
            score = oldScore;
            moves = oldMoves;
            won = oldWon;
            clearMotion();
            return false;
        }

        // История сохраняет позицию именно до хода, а не после добавления случайной плитки.
        history.add(new State(old, oldScore, oldMoves, oldWon));
        if (history.size() > MAX_UNDO) history.remove(0);
        moves++;
        if (addRandom) spawn();
        return true;
    }

    private void addMotion(int from, int to, int value) {
        motionFrom[motionCount] = from;
        motionTo[motionCount] = to;
        motionValue[motionCount] = value;
        motionCount++;
    }

    // ---------------- сохранение ----------------

    String save() {
        StringBuilder sb = new StringBuilder(320);
        sb.append("1,").append(score).append(',').append(moves).append(',').append(won ? 1 : 0);
        appendCells(sb, cells);
        sb.append(',').append(history.size());
        for (State s : history) {
            sb.append(',').append(s.score).append(',').append(s.moves).append(',').append(s.won ? 1 : 0);
            appendCells(sb, s.cells);
        }
        return sb.toString();
    }

    private static void appendCells(StringBuilder sb, int[] values) {
        for (int v : values) sb.append(',').append(v);
    }

    static Game load(String saved) {
        if (saved == null || saved.isEmpty()) return null;
        try {
            String[] p = saved.split(",");
            Cursor c = new Cursor(p);
            if (c.nextInt() != 1) return null;
            Game g = new Game();
            g.score = c.nonNegative();
            g.moves = c.nonNegative();
            g.won = c.flag();
            c.readCells(g.cells);
            int count = c.nextInt();
            if (count < 0 || count > MAX_UNDO) return null;
            for (int i = 0; i < count; i++) {
                int score = c.nonNegative(), moves = c.nonNegative();
                boolean won = c.flag();
                int[] cells = new int[CELLS];
                c.readCells(cells);
                g.history.add(new State(cells, score, moves, won));
            }
            if (!c.atEnd()) return null;
            g.clearMotion();
            return g;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static final class Cursor {
        final String[] parts;
        int pos;

        Cursor(String[] parts) {
            this.parts = parts;
        }

        int nextInt() {
            if (pos >= parts.length) throw new IllegalArgumentException();
            return Integer.parseInt(parts[pos++]);
        }

        int nonNegative() {
            int v = nextInt();
            if (v < 0) throw new IllegalArgumentException();
            return v;
        }

        boolean flag() {
            int v = nextInt();
            if (v != 0 && v != 1) throw new IllegalArgumentException();
            return v == 1;
        }

        void readCells(int[] out) {
            for (int i = 0; i < CELLS; i++) {
                int v = nextInt();
                if (v != 0 && (v < 2 || v > (1 << 30) || (v & (v - 1)) != 0)) {
                    throw new IllegalArgumentException();
                }
                out[i] = v;
            }
        }

        boolean atEnd() {
            return pos == parts.length;
        }
    }
}
