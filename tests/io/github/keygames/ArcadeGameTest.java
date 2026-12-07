package io.github.keygames;

import java.util.Random;

/** Простые проверки Dino и Flappy без Android, запускаются через scripts/test.sh. */
public final class ArcadeGameTest {
    private static int checks;

    public static void main(String[] args) {
        dinoJumpAndLanding();
        dinoDuck();
        dinoObstacleCollision();
        flappyFlapAndFall();
        flappyPipeScore();
        flappyPipeCollision();
        System.out.println("OK: " + checks + " проверок Dino/Flappy");
    }

    private static void dinoJumpAndLanding() {
        DinoGame g = new DinoGame(new Random(1));
        g.start();
        check(!g.over && g.score == 0 && g.count == 0, "Dino: чистый старт");
        g.jump();
        check(!g.onGround, "Dino: прыжок отрывает от земли");
        float top = g.playerY;
        for (int i = 0; i < 20; i++) {
            g.update(20);
            top = Math.min(top, g.playerY);
        }
        check(top < g.groundY - 30, "Dino: прыжок набирает высоту");
        for (int i = 0; i < 100 && !g.onGround; i++) g.update(20);
        check(g.onGround && g.playerY == g.groundY, "Dino: приземление");
        check(!g.over, "Dino: первый прыжок без столкновения");
    }

    private static void dinoDuck() {
        DinoGame g = new DinoGame(new Random(6));
        g.start();
        g.setDuck(true);
        check(g.playerHeight() == 24 && g.playerWidth() == 48, "Dino: присед ниже и шире");
        g.jump();
        check(g.onGround, "Dino: из приседа не прыгает");
        g.setDuck(false);
        g.jump();
        check(!g.onGround, "Dino: после приседа прыжок доступен");
        g.setDuck(true);
        check(g.playerHeight() == 40, "Dino: в воздухе силуэт не приседает");
        for (int i = 0; i < 100 && !g.onGround; i++) g.update(20);
        check(g.playerHeight() == 24, "Dino: после приземления снова присед");
    }

    private static void dinoObstacleCollision() {
        DinoGame g = new DinoGame(new Random(2));
        g.start();
        for (int i = 0; i < 500 && !g.over; i++) g.update(20);
        check(g.over, "Dino: без прыжка препятствие сбивает");
        check(g.score > 0, "Dino: счёт растёт с дистанцией");
    }

    private static void flappyFlapAndFall() {
        FlappyGame g = new FlappyGame(new Random(3));
        g.start();
        g.update(100);
        check(!g.started && !g.over, "Flappy: до первого взмаха птица ждёт");
        g.flap();
        float before = g.birdY;
        g.update(20);
        check(g.started && g.birdY < before, "Flappy: взмах подбрасывает птицу");
        for (int i = 0; i < 200 && !g.over; i++) g.update(20);
        check(g.over, "Flappy: без взмахов птица падает на землю");
    }

    private static void flappyPipeScore() {
        FlappyGame g = new FlappyGame(new Random(4));
        g.start();
        g.flap();
        for (int i = 0; i < 500 && g.score == 0 && !g.over; i++) {
            if (g.count > 0) {
                g.birdY = g.gapY[0] + FlappyGame.GAP / 2f;
                g.vy = 0;
            }
            g.update(20);
        }
        check(g.score == 1, "Flappy: пролёт трубы даёт очко");
        check(!g.over, "Flappy: проём не задевает птицу");
    }

    private static void flappyPipeCollision() {
        FlappyGame g = new FlappyGame(new Random(5));
        g.start();
        g.flap();
        g.update(20);
        check(g.count == 1, "Flappy: первая труба создана");
        g.px[0] = FlappyGame.BIRD_X;
        g.birdY = g.gapY[0] - 20;
        g.vy = 0;
        g.update(20);
        check(g.over, "Flappy: столкновение с трубой завершает игру");
    }

    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
}
