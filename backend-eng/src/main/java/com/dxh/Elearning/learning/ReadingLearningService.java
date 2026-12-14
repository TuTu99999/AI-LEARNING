package com.dxh.Elearning.learning;

import com.dxh.Elearning.entity.*;
import com.dxh.Elearning.exception.*;
import com.dxh.Elearning.repo.*;
import com.dxh.Elearning.service.impl.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import static com.dxh.Elearning.learning.LearningModels.*;

@Service @RequiredArgsConstructor
public class ReadingLearningService {
    private final StoryRepository stories;
    private final StoryHighlightRepository marks;
    private final ReviewService reviews;
    private final ChatServiceImpl chatbot;
    private final ChatQuizService quizzes;
    private final PlatformTransactionManager transactionManager;

    @Transactional(readOnly=true)
    public List<Highlight> highlights(Long storyId) {
        return marks.findByUserIdAndStoryIdOrderByStartOffset(reviews.currentUser().getId(), storyId).stream().map(this::view).toList();
    }

    public Highlight lookup(LookupRequest request) {
        User user = reviews.currentUser();
        Story story = stories.findByIdAndDeletedAtIsNull(request.storyId()).orElseThrow(() -> new AppException(ErrorCode.STORY_NOT_FOUND));
        String content = story.getContent();
        validateSelection(content, request);
        var existing = marks.findByUserIdAndStoryIdOrderByStartOffset(user.getId(), story.getId());
        var duplicate = existing.stream().filter(mark -> mark.getStartOffset()==request.startOffset() && mark.getEndOffset()==request.endOffset()).findFirst();
        if (duplicate.isPresent()) return view(duplicate.get());
        String context = content.substring(Math.max(0, request.startOffset()-180), Math.min(content.length(), request.endOffset()+180));
        var result = chatbot.explainForReading(request.selectedText(), context);
        if (result.getLearningCandidate()==null || !normalize(result.getLearningCandidate().getTerm()).equals(normalize(request.selectedText()))) {
            throw new AppException(ErrorCode.READING_LOOKUP_UNAVAILABLE);
        }
        // No database transaction or row lock is held while waiting for the LLM.
        return new TransactionTemplate(transactionManager).execute(status -> {
            var latest = marks.findByUserIdAndStoryIdOrderByStartOffset(user.getId(), story.getId());
            var same = latest.stream().filter(mark -> mark.getStartOffset()==request.startOffset() && mark.getEndOffset()==request.endOffset()).findFirst();
            if (same.isPresent()) return view(same.get());
            var card = quizzes.store(result, context, user, false);
            var mark = new StoryHighlight();
            mark.setUser(user); mark.setStory(story); mark.setStartOffset(request.startOffset()); mark.setEndOffset(request.endOffset());
            mark.setSelectedText(request.selectedText()); mark.setMeaning(result.getLearningCandidate().getMeaning());
            mark.setExplanation(result.getAnswer()); mark.setCard(card);
            return view(marks.save(mark));
        });
    }

    public static void validateSelection(String content, LookupRequest request) {
        if (request.startOffset()<0 || request.endOffset()<=request.startOffset() || request.endOffset()>content.length()
                || !content.substring(request.startOffset(), request.endOffset()).equals(request.selectedText())
                || !request.selectedText().matches("[A-Za-z][A-Za-z’'\\- ]{0,79}")
                || request.selectedText().trim().split("\\s+").length>5) throw new AppException(ErrorCode.INVALID_REQUEST);
    }
    private static String normalize(String text) { return text == null ? "" : java.text.Normalizer.normalize(text.trim(), java.text.Normalizer.Form.NFKC).toLowerCase(java.util.Locale.ROOT).replace('’', '\''); }
    @Transactional
    public void remove(Long id) { marks.delete(marks.findByIdAndUserId(id, reviews.currentUser().getId()).orElseThrow(() -> new AppException(ErrorCode.LEARNING_ITEM_NOT_FOUND))); }
    private Highlight view(StoryHighlight mark) {
        return new Highlight(mark.getId(), mark.getStory().getId(), mark.getStartOffset(), mark.getEndOffset(), mark.getSelectedText(), mark.getMeaning(), mark.getExplanation(), mark.getCard().getId(), mark.getCard().isActive());
    }
}
