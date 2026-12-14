package com.dxh.Elearning.learning;

import java.time.Instant;

/**
 * SM-2-based review intervals plus short learning/relearning steps; not FSRS.
 * Core ease formula: https://super-memory.com/english/ol/sm2.htm
 * Learning and four-button flow: https://docs.ankiweb.net/manual/studying
 */
public final class ReviewScheduler {
    public static final String VERSION = "sm2-learning-v1";
    private static final int MAX_DAYS = 365;
    private ReviewScheduler() {}

    public enum Phase { LEARNING, REVIEW, RELEARNING }
    public enum Rating {
        AGAIN(1), HARD(3), GOOD(4), EASY(5);
        private final int quality;
        Rating(int quality) { this.quality = quality; }
    }
    public record State(Phase phase, int step, int repetitions, int intervalDays, double ease, int lapses) {}
    public record Schedule(State state, Instant dueAt, long delaySeconds) {}

    public static Schedule next(State old, Rating rating, Instant now) {
        if (old == null || rating == null || now == null) throw new IllegalArgumentException("Schedule inputs are required");
        if (old.phase() != Phase.REVIEW) return learn(old, rating, now);

        double ease = updateEase(old.ease(), rating.quality);
        if (rating == Rating.AGAIN) {
            return schedule(new State(Phase.RELEARNING, 0, 0, 0, ease, old.lapses()+1), 60, now);
        }
        int previous = Math.max(1, old.intervalDays());
        int hard = bounded(Math.max(previous+1, (int) Math.ceil(previous*1.2)));
        int good = bounded(Math.max(hard+1, old.repetitions()<2 ? 6 : (int) Math.ceil(previous*old.ease())));
        int easy = bounded(Math.max(good+1, (int) Math.ceil(good*1.3)));
        int days = switch (rating) { case HARD -> hard; case GOOD -> good; case EASY -> easy; default -> throw new IllegalStateException(); };
        return schedule(new State(Phase.REVIEW, 0, old.repetitions()+1, days, ease, old.lapses()), days*86400L, now);
    }

    private static Schedule learn(State old, Rating rating, Instant now) {
        if (rating == Rating.EASY || rating == Rating.GOOD && old.step() >= 1) {
            int days = rating == Rating.EASY ? 4 : 1;
            return schedule(new State(Phase.REVIEW, 0, 1, days, old.ease(), old.lapses()), days*86400L, now);
        }
        int step = rating == Rating.AGAIN ? 0 : rating == Rating.GOOD ? 1 : old.step();
        long seconds = switch (rating) {
            case AGAIN -> 60;
            case HARD -> old.step() == 0 ? 300 : 600;
            case GOOD -> 600;
            default -> throw new IllegalStateException();
        };
        return schedule(new State(old.phase(), step, 0, 0, old.ease(), old.lapses()), seconds, now);
    }

    private static double updateEase(double ease, int quality) {
        int missed = 5-quality;
        return Math.round(Math.max(1.3, Math.min(3.5, ease+0.1-missed*(0.08+missed*0.02)))*1000)/1000.0;
    }
    private static int bounded(int days) { return Math.min(MAX_DAYS, Math.max(1, days)); }
    private static Schedule schedule(State state, long seconds, Instant now) { return new Schedule(state, now.plusSeconds(seconds), seconds); }
}
