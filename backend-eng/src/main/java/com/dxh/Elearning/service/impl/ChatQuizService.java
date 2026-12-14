package com.dxh.Elearning.service.impl;

import com.dxh.Elearning.chat.ChatAssistantResult;
import com.dxh.Elearning.chat.ChatQuizEligibilityPolicy;
import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.entity.UserVocabularyQuiz;
import com.dxh.Elearning.repo.UserRepository;
import com.dxh.Elearning.repo.UserVocabularyQuizRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChatQuizService {
    private final ChatQuizEligibilityPolicy eligibilityPolicy;
    private final UserVocabularyQuizRepository quizRepository;
    private final UserRepository userRepository;

    @Transactional
    public boolean saveIfEligible(ChatAssistantResult result, String sourceMessage) {
        if (!eligibilityPolicy.isEligible(result)) {
            return false;
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            log.debug("Skipping chatbot quiz because no authenticated user is available");
            return false;
        }

        User user = userRepository.findByUsername(authentication.getName()).orElse(null);
        if (user == null) {
            log.warn("Skipping chatbot quiz because user '{}' was not found", authentication.getName());
            return false;
        }

        store(result, sourceMessage, user, true);
        return true;
    }

    public UserVocabularyQuiz store(ChatAssistantResult result, String sourceMessage, User user, boolean activate) {
        if (!eligibilityPolicy.isEligible(result)) throw new com.dxh.Elearning.exception.AppException(com.dxh.Elearning.exception.ErrorCode.INVALID_REQUEST);

        ChatAssistantResult.LearningCandidate candidate = result.getLearningCandidate();
        ChatAssistantResult.QuizCandidate quiz = result.getQuiz();
        String normalizedTerm = normalize(candidate.getTerm());
        userRepository.findForAccountUpdate(user.getId()).orElseThrow(() -> new com.dxh.Elearning.exception.AppException(com.dxh.Elearning.exception.ErrorCode.UNAUTHENTICATED));
        UserVocabularyQuiz entity = quizRepository
                .findByUserIdAndNormalizedTerm(user.getId(), normalizedTerm)
                .orElseGet(UserVocabularyQuiz::new);

        if (entity.getId() == null) entity.setActive(activate);
        else if (activate && !entity.isActive()) { entity.setActive(true); entity.setNextReviewAt(java.time.Instant.now()); entity.setReviewVersion(entity.getReviewVersion() + 1); }
        // Re-asking a known word must not replace a learned card or reset its schedule.
        if (entity.getReviewCount() > 0) return entity;

        entity.setUser(user);
        entity.setTerm(candidate.getTerm().trim());
        entity.setNormalizedTerm(normalizedTerm);
        entity.setMeaning(candidate.getMeaning().trim());
        entity.setPronunciation(trimToNull(candidate.getPronunciation()));
        entity.setPartOfSpeech(trimToNull(candidate.getPartOfSpeech()));
        entity.setExample(trimToNull(candidate.getExample()));
        entity.setQuizQuestion(quiz.getQuestion().trim());
        List<String> options = quiz.getOptions();
        entity.setOptionOne(options.get(0).trim());
        entity.setOptionTwo(options.get(1).trim());
        entity.setOptionThree(options.get(2).trim());
        entity.setOptionFour(options.get(3).trim());
        entity.setCorrectAnswer(quiz.getCorrectAnswer().trim());
        entity.setExplanation(trimToNull(quiz.getExplanation()));
        entity.setSourceMessage(trimToNull(sourceMessage));
        entity.setConfidence(result.getConfidence());
        return quizRepository.save(entity);
    }

    static String normalize(String term) {
        return com.dxh.Elearning.notebook.VocabularyNotebook.normalize(term);
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
