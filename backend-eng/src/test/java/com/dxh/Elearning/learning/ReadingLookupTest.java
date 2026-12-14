package com.dxh.Elearning.learning;

import com.dxh.Elearning.chat.ChatAssistantResult;
import com.dxh.Elearning.entity.*;
import com.dxh.Elearning.repo.*;
import com.dxh.Elearning.service.impl.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReadingLookupTest {
    @Test void selectedPhraseCanOverlapAPreviouslyLookedUpWord() {
        var stories=mock(StoryRepository.class); var marks=mock(StoryHighlightRepository.class);
        var reviews=mock(ReviewService.class); var chatbot=mock(ChatServiceImpl.class); var quizzes=mock(ChatQuizService.class);
        var transactions=mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var user=new User(); user.setId(1L); when(reviews.currentUser()).thenReturn(user);
        var story=new Story(); story.setId(31L); story.setContent("Rain began here.");
        when(stories.findByIdAndDeletedAtIsNull(31L)).thenReturn(Optional.of(story));
        var previous=new StoryHighlight(); previous.setStartOffset(5); previous.setEndOffset(10);
        when(marks.findByUserIdAndStoryIdOrderByStartOffset(1L,31L)).thenReturn(List.of(previous));
        var result=new ChatAssistantResult(); var candidate=new ChatAssistantResult.LearningCandidate();
        candidate.setTerm("Rain began"); candidate.setMeaning("mưa bắt đầu"); result.setLearningCandidate(candidate); result.setAnswer("Trong câu này...");
        when(chatbot.explainForReading(anyString(),anyString())).thenReturn(result);
        var card=new UserVocabularyQuiz(); card.setId(4L); when(quizzes.store(eq(result),anyString(),eq(user),eq(false))).thenReturn(card);
        when(marks.save(any(StoryHighlight.class))).thenAnswer(invocation->{ StoryHighlight value=invocation.getArgument(0);value.setId(8L);return value; });
        var service=new ReadingLearningService(stories,marks,reviews,chatbot,quizzes,transactions);
        var highlight=service.lookup(new LearningModels.LookupRequest(31L,0,10,"Rain began"));
        assertEquals("Rain began",highlight.selectedText()); assertEquals("mưa bắt đầu",highlight.meaning());
        verify(marks).save(any(StoryHighlight.class)); verify(transactions).commit(any());
    }
}
