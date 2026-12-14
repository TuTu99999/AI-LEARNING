package com.dxh.Elearning.learning;

import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.entity.UserVocabularyQuiz;
import com.dxh.Elearning.entity.VocabularyReview;
import com.dxh.Elearning.exception.AppException;
import com.dxh.Elearning.exception.ErrorCode;
import com.dxh.Elearning.repo.UserRepository;
import com.dxh.Elearning.repo.UserVocabularyQuizRepository;
import com.dxh.Elearning.repo.VocabularyReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import static com.dxh.Elearning.learning.LearningModels.*;
import static com.dxh.Elearning.learning.ReviewScheduler.*;

@Service @RequiredArgsConstructor
public class ReviewService {
    private static final Duration REVEAL_TTL = Duration.ofMinutes(30);
    private static final ZoneId STUDY_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final UserRepository users;
    private final UserVocabularyQuizRepository cards;
    private final VocabularyReviewRepository history;
    private final Clock clock;

    public User currentUser() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) throw new AppException(ErrorCode.UNAUTHENTICATED);
        return users.findByUsername(auth.getName()).orElseThrow(() -> new AppException(ErrorCode.UNAUTHENTICATED));
    }

    @Transactional(readOnly=true)
    public Summary summary() { return summary(currentUser().getId(), now()); }

    private Summary summary(Long userId, Instant now) {
        var values = cards.findByUserIdAndActiveTrueOrderByNextReviewAtAsc(userId);
        var today = now.atZone(STUDY_ZONE).toLocalDate();
        long reviewedToday = history.countReviewedCards(userId, today.atStartOfDay(STUDY_ZONE).toInstant(), today.plusDays(1).atStartOfDay(STUDY_ZONE).toInstant());
        return new Summary(values.size(), values.stream().filter(card -> due(card, now)).count(),
            values.stream().map(UserVocabularyQuiz::getNextReviewAt).filter(java.util.Objects::nonNull)
                .filter(time -> time.isAfter(now)).min(Instant::compareTo).orElse(null), reviewedToday, now);
    }

    @Transactional(readOnly=true)
    public List<Card> dueCards() {
        Instant now = now();
        return cards.findByUserIdAndActiveTrueOrderByNextReviewAtAsc(currentUser().getId()).stream()
            .filter(card -> due(card, now)).limit(50).map(this::view).toList();
    }

    @Transactional
    public RevealedCard reveal(Long id, RevealRequest request) {
        var card = owned(id);
        Instant now = now();
        checkDue(card, request.reviewVersion(), now);
        var state = state(card);
        writeState(card, state);
        if (card.getRevealToken() == null || card.getRevealedAt() == null || !card.getRevealedAt().plus(REVEAL_TTL).isAfter(now)) {
            card.setRevealToken(UUID.randomUUID().toString());
            card.setRevealedAt(now);
        }
        var ratings = Arrays.stream(Rating.values()).map(rating -> {
            var next = ReviewScheduler.next(state, rating, now);
            return new RatingOption(rating, next.delaySeconds(), next.dueAt());
        }).toList();
        return new RevealedCard(id, card.getReviewVersion(), card.getRevealToken(), card.getMeaning(), card.getExplanation(),
            card.getPronunciation(), card.getPartOfSpeech(), card.getExample(), ratings, card.getRevealedAt().plus(REVEAL_TTL));
    }

    @Transactional
    public ReviewOutcome rate(Long id, RatingRequest request) {
        var card = owned(id);
        Instant now = now();
        checkDue(card, request.reviewVersion(), now);
        if (card.getRevealToken() == null || !card.getRevealToken().equals(request.attemptToken()) ||
            card.getRevealedAt() == null || !card.getRevealedAt().plus(REVEAL_TTL).isAfter(now)) {
            throw new AppException(ErrorCode.REVIEW_CONFLICT);
        }
        var schedule = finish(card, request.rating(), now);
        return new ReviewOutcome(id, request.rating(), schedule.state().phase().name(), schedule.dueAt(),
            schedule.delaySeconds(), card.getReviewVersion(), summary(card.getUser().getId(), now));
    }

    /** Compatibility for existing multiple-choice clients; all schedules use the same engine. */
    @Transactional
    public ReviewResult answer(Long id, ReviewRequest request) {
        var card = owned(id);
        Instant now = now();
        checkDue(card, request.reviewVersion(), now);
        if (!options(card).contains(request.selectedAnswer())) throw new AppException(ErrorCode.INVALID_REQUEST);
        boolean correct = card.getCorrectAnswer().equals(request.selectedAnswer());
        var schedule = finish(card, correct ? Rating.GOOD : Rating.AGAIN, now);
        return new ReviewResult(correct, card.getCorrectAnswer(), card.getMeaning(), card.getExplanation(),
            schedule.dueAt(), schedule.state().intervalDays(), card.getReviewVersion());
    }

    private Schedule finish(UserVocabularyQuiz card, Rating rating, Instant now) {
        var previous = state(card);
        var schedule = ReviewScheduler.next(previous, rating, now);
        var event = new VocabularyReview();
        event.setCard(card); event.setReviewVersion(card.getReviewVersion()); event.setRating(rating.name());
        event.setReviewedAt(now); event.setPreviousState(previous.phase().name()); event.setNextState(schedule.state().phase().name());
        event.setDelaySeconds(schedule.delaySeconds()); event.setEaseBefore(previous.ease()); event.setEaseAfter(schedule.state().ease());
        history.save(event);
        writeState(card, schedule.state());
        card.setCorrectStreak(rating == Rating.AGAIN ? 0 : card.getCorrectStreak()+1);
        card.setNextReviewAt(schedule.dueAt()); card.setLastReviewedAt(now);
        card.setReviewCount(card.getReviewCount()+1); card.setReviewVersion(card.getReviewVersion()+1);
        card.setRevealToken(null); card.setRevealedAt(null);
        return schedule;
    }

    @Transactional
    public Card activate(Long id) {
        var card = owned(id);
        writeState(card, state(card));
        if (!card.isActive()) { card.setActive(true); card.setNextReviewAt(now()); card.setReviewVersion(card.getReviewVersion() + 1); }
        return view(card);
    }

    /** Legacy cards retain their due date and progress; new state is persisted on first mutation. */
    private State state(UserVocabularyQuiz card) {
        if (card.getSrsVersion() == null) {
            boolean reviewed = card.getReviewCount()>0 && card.getIntervalDays()>0;
            return new State(reviewed ? Phase.REVIEW : Phase.LEARNING, 0,
                reviewed ? Math.max(1, card.getCorrectStreak()) : 0, card.getIntervalDays(), 2.5, 0);
        }
        return new State(Phase.valueOf(card.getReviewState()), card.getLearningStep(), card.getReviewRepetitions(),
            card.getIntervalDays(), card.getEaseFactor(), card.getLapses());
    }

    private void writeState(UserVocabularyQuiz card, State state) {
        card.setSrsVersion(ReviewScheduler.VERSION); card.setReviewState(state.phase().name());
        card.setLearningStep(state.step()); card.setReviewRepetitions(state.repetitions()); card.setIntervalDays(state.intervalDays());
        card.setEaseFactor(state.ease()); card.setLapses(state.lapses());
    }
    private UserVocabularyQuiz owned(Long id) { return cards.lockOwned(id, currentUser().getId()).orElseThrow(() -> new AppException(ErrorCode.LEARNING_ITEM_NOT_FOUND)); }
    private void checkDue(UserVocabularyQuiz card, int version, Instant now) {
        if (!card.isActive() || card.getReviewVersion()!=version || !due(card, now)) throw new AppException(ErrorCode.REVIEW_CONFLICT);
    }
    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.SECONDS); }
    private boolean due(UserVocabularyQuiz card, Instant now) { return card.getNextReviewAt()==null || !card.getNextReviewAt().isAfter(now); }
    private List<String> options(UserVocabularyQuiz card) { return List.of(card.getOptionOne(),card.getOptionTwo(),card.getOptionThree(),card.getOptionFour()); }
    private Card view(UserVocabularyQuiz card) {
        return new Card(card.getId(),card.getTerm(),card.getQuizQuestion(),options(card),card.getReviewVersion(),card.getNextReviewAt(),card.getReviewCount(),
            card.getPronunciation(),card.getPartOfSpeech(),card.getExample(),state(card).phase().name(),ReviewScheduler.VERSION);
    }
}
