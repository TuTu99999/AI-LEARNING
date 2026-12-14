package com.dxh.Elearning.admin.resources;

import com.dxh.Elearning.dictation.DictationRepository;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LearningResourceServiceTest {
    ObjectMapper mapper=new ObjectMapper();LearningResourceRepository rows;DictationRepository attempts;LearningAudio audio;LearningResourceService service;
    @BeforeEach void init(){rows=mock(LearningResourceRepository.class);attempts=mock(DictationRepository.class);audio=mock(LearningAudio.class);service=new LearningResourceService(rows,attempts,mapper,audio);}
    JsonNode lesson() throws Exception{return mapper.readTree(""" 
      {"id":"qa","title":"QA lesson","topic":"Tests","level":"EASY","description":"","sentences":[{"text":"A good day.","translation":"Một ngày đẹp."}]}
      """);}
    LearningResource row(JsonNode content){var row=new LearningResource();row.setId("dictation:qa");row.setResourceId("qa");row.setResourceType("dictation");row.setContent(content.toString());row.setVersion(2L);row.setUpdatedAt(Instant.now());row.setPublished(true);return row;}
    @Test void publishedLessonNeedsRealAudio() throws Exception{
        var error=assertThrows(ResponseStatusException.class,()->service.save("dictation","qa",new LearningResourceService.Write(lesson(),true,0)));
        assertEquals(400,error.getStatusCode().value());verify(rows,never()).saveAndFlush(any());
    }
    @Test void existingAttemptsProtectEnglishTextAndSentenceCount() throws Exception{
        var old=lesson();when(rows.findById("dictation:qa")).thenReturn(Optional.of(row(old)));when(attempts.existsByLessonId("qa")).thenReturn(true);
        var changed=lesson();((com.fasterxml.jackson.databind.node.ObjectNode)changed.get("sentences").get(0)).put("text","Different answer.");
        assertEquals(409,assertThrows(ResponseStatusException.class,()->service.save("dictation","qa",new LearningResourceService.Write(changed,false,2))).getStatusCode().value());
        verify(rows,never()).saveAndFlush(any());
    }
    @Test void staleEditCannotOverwriteResource() throws Exception{
        when(rows.findById("dictation:qa")).thenReturn(Optional.of(row(lesson())));
        assertEquals(409,assertThrows(ResponseStatusException.class,()->service.save("dictation","qa",new LearningResourceService.Write(lesson(),false,1))).getStatusCode().value());
    }
    @Test void archiveHidesFromLearningButKeepsHistoryAndSupportsRestore() throws Exception{
        var row=row(lesson());when(rows.findById("dictation:qa")).thenReturn(Optional.of(row));when(rows.saveAndFlush(any())).thenAnswer(call->call.getArgument(0));
        service.archive("dictation","qa",2,true);assertTrue(row.isArchived());assertFalse(row.isPublished());
        when(rows.findByResourceTypeOrderByResourceId("dictation")).thenReturn(List.of(row));
        assertTrue(service.available("dictation",false).isEmpty());assertEquals(1,service.available("dictation",true).size());
        service.archive("dictation","qa",2,false);assertFalse(row.isArchived());assertFalse(row.isPublished());
        when(attempts.findDistinctLessonIds()).thenReturn(List.of("qa"));
        assertTrue(service.available("dictation",false).isEmpty());
        assertEquals(1,service.available("dictation",true).size());
        assertTrue(service.available("dictation",true).get(0).path("archived").asBoolean());
    }
    @Test void duplicateObjectivesAndUnknownFieldsAreRejected() throws Exception{
        var scenario=mapper.readTree("""
          {"id":"qa","title":"QA","description":"","role":"host","opening":"Hello","objectives":[{"id":"same","label":"One"},{"id":"same","label":"Two"}]}
          """);
        assertThrows(ResponseStatusException.class,()->service.validate("conversation",scenario,false));
        var lesson=lesson();((com.fasterxml.jackson.databind.node.ObjectNode)lesson).put("unexpected","x");
        assertThrows(ResponseStatusException.class,()->service.validate("dictation",lesson,false));
    }
}
