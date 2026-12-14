package com.dxh.Elearning.conversation;

import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.learning.ReviewService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.dxh.Elearning.conversation.ConversationModels.*;

class ConversationServiceTest {
    @Test void managedScenarioSnapshotIsPinnedForExistingSessions() throws Exception {
        var resources=mock(com.dxh.Elearning.admin.resources.LearningResourceService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service,"resources",resources);
        session.setScenarioSnapshot("{\"id\":\"cafe\",\"role\":\"original role\",\"opening\":\"Original opening\"}");
        when(ai.speech("Original opening")).thenReturn(new byte[]{4});
        assertArrayEquals(new byte[]{4},service.speech("session","opening"));
        service.process("session",new Request("managed","TURN","Coffee",""),null);
        verify(ai).respond(argThat(body->((com.fasterxml.jackson.databind.JsonNode)body.get("scenario_spec")).path("role").asText().equals("original role")));
        verifyNoInteractions(resources);
    }
    ConversationRepository repo; ReviewService users; ConversationAiClient ai; ConversationService service;
    ConversationSession session;
    @BeforeEach void setup() {
        repo=mock(ConversationRepository.class);users=mock(ReviewService.class);ai=mock(ConversationAiClient.class);
        var tx=mock(PlatformTransactionManager.class);when(tx.getTransaction(any())).thenAnswer(call->new SimpleTransactionStatus());
        service=new ConversationService(repo,users,ai,new ObjectMapper().registerModule(new JavaTimeModule()),tx);
        var user=new User();user.setId(42L);when(users.currentUser()).thenReturn(user);
        session=new ConversationSession();session.setId("session");session.setUserId(42L);session.setScenarioId("cafe");session.setLevel("EASY");session.setCreatedAt(Instant.now());session.setUpdatedAt(Instant.now());
        when(repo.findByIdAndUserId("session",42L)).thenReturn(Optional.of(session));when(repo.lockOwned("session",42L)).thenReturn(Optional.of(session));
        when(repo.saveAndFlush(any())).thenAnswer(call->call.getArgument(0));
        when(ai.respond(any())).thenReturn(Map.of("reply","Sure, hot or iced?","objective_updates",List.of(),"timings_ms",Map.of("llm",10)));
    }
    @Test void speechUsesOnlyOwnedBotReplies() {
        service.process("session",new Request("t1","TURN","Coffee",""),null);
        when(ai.speech("Sure, hot or iced?")).thenReturn(new byte[]{1,2});
        assertArrayEquals(new byte[]{1,2},service.speech("session","t1"));
        verify(ai).speech("Sure, hot or iced?");
        assertEquals(404,assertThrows(ResponseStatusException.class,()->service.speech("session","foreign")).getStatusCode().value());
    }
    @Test void speechCannotBeRequestedByAnotherUser() {
        var user=new User();user.setId(7L);when(users.currentUser()).thenReturn(user);
        assertEquals(404,assertThrows(ResponseStatusException.class,()->service.speech("session","opening")).getStatusCode().value());
        verifyNoInteractions(ai);
    }
    @Test void openingVoiceUsesServerCatalog() {
        when(ai.catalog()).thenReturn(Map.of("scenarios",List.of(Map.of("id","cafe","opening","Welcome!"))));
        when(ai.speech("Welcome!")).thenReturn(new byte[]{3});
        assertArrayEquals(new byte[]{3},service.speech("session","opening"));
    }
    @Test void retrySameRequestReturnsSavedTurnWithoutAnotherLlmCall() {
        var request=new Request("t1","TURN","I want coffee","");
        var first=service.process("session",request,null);var second=service.process("session",request,null);
        assertEquals(1,second.events().size());assertEquals(first.events(),second.events());verify(ai,times(1)).respond(any());
    }
    @Test void reusedIdWithDifferentTextIsRejected() {
        service.process("session",new Request("t1","TURN","Coffee", ""),null);
        assertEquals(409,assertThrows(ResponseStatusException.class,()->service.process("session",new Request("t1","TURN","Tea",""),null)).getStatusCode().value());
    }
    @Test void busyLeaseBlocksConcurrentCallBeforeAsrOrLlm() {
        session.setActiveRequest("busy");session.setLeaseUntil(Instant.now().plusSeconds(100));
        assertThrows(ResponseStatusException.class,()->service.process("session",new Request("t1","TURN","Coffee",""),null));verifyNoInteractions(ai);
    }
    @Test void providerErrorReleasesClaimAndPreservesHistory() {
        when(ai.respond(any())).thenThrow(new IllegalStateException("provider"));
        assertThrows(IllegalStateException.class,()->service.process("session",new Request("t1","TURN","Coffee",""),null));
        assertNull(session.getActiveRequest());assertEquals("[]",session.getEvents());
    }
    @Test void differentUserCannotReadSession() {
        var user=new User();user.setId(7L);when(users.currentUser()).thenReturn(user);
        assertEquals(404,assertThrows(ResponseStatusException.class,()->service.get("session")).getStatusCode().value());verifyNoInteractions(ai);
    }
    @Test void audioGetsTranscribedOnceAndSuccessfulRetryIsIdempotent() {
        when(ai.transcribe(any())).thenReturn(Map.of("text","I would like a coffee","timings_ms",Map.of("asr",4)));
        var request=new Request("t1","TURN","",""); byte[] clip={1,2,3};
        service.process("session",request,clip);var value=service.process("session",request,clip);
        assertEquals("I would like a coffee",value.events().get(0).text());verify(ai,times(1)).transcribe(any());
    }
    @Test void silenceDoesNotConsumeTurn() {
        when(ai.transcribe(any())).thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY));
        assertThrows(ResponseStatusException.class,()->service.process("session",new Request("t1","TURN","",""),new byte[]{1}));
        assertEquals("[]",session.getEvents());verify(ai,never()).respond(any());
    }
    @Test void coachCannotReferenceAnotherSessionTurn() {
        assertThrows(ResponseStatusException.class,()->service.process("session",new Request("t1","COACH","","foreign"),null));verifyNoInteractions(ai);
    }
    @Test void finishedSessionAcceptsRetryButNotNewDialogue() {
        service.process("session",new Request("t1","TURN","Coffee",""),null);
        session.setStatus("FINISHED");
        assertThrows(ResponseStatusException.class,()->service.process("session",new Request("t2","TURN","Tea",""),null));
        assertEquals(2,service.process("session",new Request("t3","RETRY","I'd like a coffee","t1"),null).events().size());
    }
    @Test void expiredLeaseCanRecoverAndBlankAudioResultCannotReachLlm() {
        session.setActiveRequest("expired");session.setLeaseUntil(Instant.now().minusSeconds(1));
        when(ai.transcribe(any())).thenReturn(Map.of("text"," "));
        assertThrows(ResponseStatusException.class,()->service.process("session",new Request("t1","TURN","",""),new byte[]{1}));
        assertNull(session.getActiveRequest());verify(ai,never()).respond(any());
    }
}
