package com.dxh.Elearning.dictation;

import com.dxh.Elearning.learning.ReviewService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;

@Service @RequiredArgsConstructor
public class DictationService {
    public record Snapshot(@NotBlank @Pattern(regexp="[a-z0-9-]{1,80}") String lessonId,
                           @NotNull @Size(max=20) List<@NotNull @Size(max=1000) String> answers,
                           @NotNull @Size(max=20) List<@NotNull Boolean> checked,
                           @NotNull @Size(max=20) List<@Size(max=1000) String> firstAnswers,
                           @NotNull @Size(max=20) List<@NotNull Boolean> assisted,
                           @Min(0) @Max(19) int index, @Min(1) long revision) {}
    public record Saved(String id, Snapshot state, Instant updatedAt, int firstAccuracy, int currentAccuracy, boolean completed) {}
    private final DictationRepository sessions;
    private final DictationCatalog catalog;
    private final ReviewService users;
    private final ObjectMapper mapper;

    @Transactional(readOnly=true)
    public List<Saved> list() {
        return sessions.findByUserIdOrderByUpdatedAtDesc(users.currentUser().getId(), PageRequest.of(0, 50)).stream().map(this::view).toList();
    }
    @Transactional
    public Saved save(String id, @Valid Snapshot state) {
        if (id == null || !id.matches("[A-Za-z0-9-]{1,80}")) throw bad("Mã lượt học không hợp lệ.");
        int size = catalog.lesson(state.lessonId()).sentences().size();
        if (state.answers().size() != size || state.checked().size() != size || state.firstAnswers().size() != size
                || state.assisted().size() != size || state.index() >= size) throw bad("Dữ liệu bài nghe không hợp lệ.");
        Long owner = users.currentUser().getId();
        var row = sessions.findByUserIdAndClientId(owner, id).orElseGet(DictationSession::new);
        if(row.getId()==null && catalog.lesson(state.lessonId()).archived()) throw bad("Bài nghe đã ngừng mở lượt mới.");
        String payload = encode(state);
        if (row.getId() != null) {
            if (!row.getLessonId().equals(state.lessonId())) throw bad("Không thể đổi bài trong cùng lượt học.");
            if (state.revision() < row.getRevision() || (state.revision() == row.getRevision() && !row.getPayload().equals(payload)))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt học đã cập nhật trên thiết bị khác. Hãy tải lại.");
            if (state.revision() == row.getRevision()) return view(row);
        }
        row.setUserId(owner); row.setClientId(id); row.setLessonId(state.lessonId()); row.setPayload(payload);
        row.setRevision(state.revision()); row.setUpdatedAt(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        return view(sessions.saveAndFlush(row));
    }
    private Saved view(DictationSession row) {
        try {
            Snapshot state = mapper.readValue(row.getPayload(), Snapshot.class);
            var sentences = catalog.lesson(row.getLessonId()).sentences();
            int current = 0, first = 0;
            for (int i = 0; i < sentences.size(); i++) {
                first += DictationGrader.grade(sentences.get(i).text(), state.firstAnswers().get(i)).accuracy();
                if (state.checked().get(i)) current += DictationGrader.grade(sentences.get(i).text(), state.answers().get(i)).accuracy();
            }
            return new Saved(row.getClientId(), state, row.getUpdatedAt(), Math.round((float) first / sentences.size()),
                    Math.round((float) current / sentences.size()), state.checked().stream().allMatch(Boolean.TRUE::equals));
        } catch (JsonProcessingException error) { throw new IllegalStateException("Cannot read dictation progress", error); }
    }
    private String encode(Snapshot state) {
        try { return mapper.writeValueAsString(state); }
        catch (JsonProcessingException error) { throw bad("Không đọc được tiến độ."); }
    }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
