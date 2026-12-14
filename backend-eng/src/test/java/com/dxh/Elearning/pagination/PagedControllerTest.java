package com.dxh.Elearning.pagination;

import com.dxh.Elearning.controller.RAGExampleController;
import com.dxh.Elearning.controller.UserExamController;
import com.dxh.Elearning.controller.VocabularyController;
import com.dxh.Elearning.dto.response.PagedResult;
import com.dxh.Elearning.service.AwsS3Service;
import com.dxh.Elearning.service.interfac.RAGExampleService;
import com.dxh.Elearning.service.interfac.UserExamService;
import com.dxh.Elearning.service.interfac.VocabularyService;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PagedControllerTest {
    @Test void vocabularyPageUsesTheWebSuccessEnvelope() {
        var service = mock(VocabularyService.class);
        when(service.getPage("Demo", "", 1, 20)).thenReturn(PagedResult.slice(List.of(), 1, 20));
        var response = new VocabularyController(service, mock(AwsS3Service.class)).getPage("Demo", "", 1, 20);
        assertEquals(200, response.getCode());
        assertEquals(0, response.getResult().totalElements());
    }

    @Test void submissionPageUsesTheWebSuccessEnvelope() {
        var service = mock(UserExamService.class);
        when(service.getPage("", 1, 20)).thenReturn(PagedResult.slice(List.of(), 1, 20));
        assertEquals(200, new UserExamController(service).getPage("", 1, 20).getCode());
    }

    @Test void ragPageUsesTheWebSuccessEnvelope() {
        var service = mock(RAGExampleService.class);
        when(service.getAllExamples(null, null, null)).thenReturn(List.of());
        var response = new RAGExampleController(service).getPage(null, null, null, 1, 20);
        assertEquals(200, response.getCode());
        assertEquals(0, response.getResult().totalElements());
    }
}
