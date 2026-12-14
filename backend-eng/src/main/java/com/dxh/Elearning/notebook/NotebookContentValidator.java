package com.dxh.Elearning.notebook;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.Set;

/** Typed JSON keeps client imports safe and deliberately excludes review schedules. */
final class NotebookContentValidator {
    private static final ObjectMapper JSON = new ObjectMapper();
    private NotebookContentValidator() {}
    static void validate(String type, String content) {
        try {
            JsonNode root = JSON.readTree(content);
            if (!root.isObject() || root.path("schemaVersion").asInt() != 1) throw new IllegalArgumentException();
            Set<String> allowed = switch (type) {
                case "NOTE" -> Set.of("schemaVersion", "text");
                case "VOCABULARY" -> Set.of("schemaVersion", "term", "meaning", "example", "explanation");
                case "HIGHLIGHT" -> Set.of("schemaVersion", "storyId", "storyTitle", "ranges");
                default -> throw new IllegalArgumentException();
            };
            root.fieldNames().forEachRemaining(field -> { if (!allowed.contains(field)) throw new IllegalArgumentException(); });
            switch (type) {
                case "NOTE" -> text(root, "text", 25000);
                case "VOCABULARY" -> { text(root, "term", 200); text(root, "meaning", 5000); text(root, "example", 5000); text(root, "explanation", 15000); }
                case "HIGHLIGHT" -> {
                    if (!root.path("storyId").canConvertToLong() || root.path("storyId").asLong() <= 0) throw new IllegalArgumentException();
                    text(root, "storyTitle", 200);
                    if (!root.path("ranges").isArray() || root.path("ranges").size() > 500) throw new IllegalArgumentException();
                    for (JsonNode range : root.path("ranges")) {
                        if (!range.path("start").isInt() || !range.path("end").isInt() || range.path("start").asInt() < 0 || range.path("end").asInt() <= range.path("start").asInt()) throw new IllegalArgumentException();
                        text(range, "selectedText", 20000);
                        if (range.path("selectedText").asText().length() != range.path("end").asInt() - range.path("start").asInt()) throw new IllegalArgumentException();
                    }
                }
                default -> throw new IllegalArgumentException();
            }
        } catch (Exception error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid notebook content");
        }
    }
    private static void text(JsonNode root, String field, int limit) {
        if (!root.path(field).isTextual() || root.path(field).asText().length() > limit) throw new IllegalArgumentException();
    }
}
