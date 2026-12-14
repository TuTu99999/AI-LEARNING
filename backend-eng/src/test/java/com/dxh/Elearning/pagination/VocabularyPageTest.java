package com.dxh.Elearning.pagination;

import com.dxh.Elearning.entity.Vocabulary;
import com.dxh.Elearning.repo.UserRepository;
import com.dxh.Elearning.repo.UserVocabularyQuizRepository;
import com.dxh.Elearning.repo.VocabularyRepository;
import com.dxh.Elearning.service.VocabularyServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class VocabularyPageTest {
    final VocabularyRepository words = mock(VocabularyRepository.class);
    final VocabularyServiceImpl service = new VocabularyServiceImpl(words,
            mock(UserVocabularyQuizRepository.class), mock(UserRepository.class));

    @Test void searchUsesDatabasePageAndLiteralWildcardsWithStableSort() {
        var word = Vocabulary.builder().id(33L).word("save_50%").meaning("tiết kiệm").topic("Demo").build();
        when(words.searchPage(eq("Demo"), anyString(), any())).thenReturn(
                new PageImpl<>(List.of(word), PageRequest.of(1, 12), 13));
        var result = service.getPage("Demo", "  save_50%  ", 2, 12);
        assertEquals(13, result.totalElements());
        assertEquals(2, result.totalPages());
        assertEquals(33L, result.items().get(0).getId());
        var request = ArgumentCaptor.forClass(Pageable.class);
        verify(words).searchPage(eq("Demo"), eq("%save\\_50\\%%"), request.capture());
        assertEquals(1, request.getValue().getPageNumber());
        assertEquals(12, request.getValue().getPageSize());
        assertEquals(Sort.by("id"), request.getValue().getSort());
        verify(words, never()).findAll();
    }

    @Test void invalidRequestsDoNotReadTheDatabase() {
        assertThrows(ResponseStatusException.class, () -> service.getPage("Demo", "", 1, 101));
        verifyNoInteractions(words);
    }
}
