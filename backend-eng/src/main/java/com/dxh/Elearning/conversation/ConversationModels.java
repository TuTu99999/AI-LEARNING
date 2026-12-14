package com.dxh.Elearning.conversation;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;

public final class ConversationModels {
    private ConversationModels() {}
    public record Start(@Pattern(regexp="[a-z0-9-]{1,30}") @NotNull String scenarioId,
                        @Pattern(regexp="EASY|MEDIUM|HARD") @NotNull String level,
                        @Pattern(regexp="[a-fA-F0-9-]{36}") @NotNull String requestId) {}
    public record Request(@Pattern(regexp="[A-Za-z0-9_-]{1,80}") @NotNull String requestId,
                          @Pattern(regexp="TURN|HINT|REPHRASE|COACH|FINISH|RETRY") @NotNull String action,
                          @Size(max=1500) String text, @Size(max=80) String targetId) {}
    public record Event(String id, String action, String text, String reply, String targetId,
                        String fingerprint, Map<String,Object> result, Map<String,Object> timings, Instant time) {}
    public record Session(String id, String scenarioId, String level, String status,
                          List<Event> events, List<Map<String,Object>> objectives,
                          Instant createdAt, Instant updatedAt, boolean processing, int turnCount,
                          com.fasterxml.jackson.databind.JsonNode scenario) {}
}
