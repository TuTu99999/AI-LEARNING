package com.dxh.Elearning.notebook;

import com.dxh.Elearning.learning.ReviewService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;

@Service @RequiredArgsConstructor
public class NotebookService {
    private final NotebookRepository repository;
    private final ReviewService users;
    private final VocabularyNotebook vocabulary;

    public record Upload(@NotBlank @Pattern(regexp="[A-Za-z0-9:_-]{1,80}") String id,
                         @NotBlank @Pattern(regexp="NOTE|HIGHLIGHT|VOCABULARY") String type,
                         @NotBlank @Size(max=200) String title,
                         @NotBlank @Size(max=30000) String content,
                         @PositiveOrZero long version) {}
    public record Item(String id, String type, String title, String content, Instant time, long version, boolean deleted) {}

    @Transactional
    public List<Item> download() {
        return download(false);
    }

    @Transactional
    public List<Item> download(boolean includeDeleted) {
        var user = users.currentUser();
        var existing = repository.findByUserIdOrderByTimeDesc(user.getId());
        // Migrate old account copies once. New vocabulary lives only in review cards.
        for (var item : existing) if (item.getType().equals("VOCABULARY") && !item.isDeleted()) {
            vocabulary.save(user, item.getContent()); repository.delete(item);
        }
        var result = new java.util.ArrayList<Item>();
        existing.stream().filter(item -> !item.getType().equals("VOCABULARY"))
            .filter(item -> includeDeleted || !item.isDeleted()).map(NotebookService::view).forEach(result::add);
        result.addAll(vocabulary.list(user.getId(), includeDeleted));
        return result;
    }

    @Transactional
    public Item save(Upload request) {
        NotebookContentValidator.validate(request.type(), request.content());
        if (request.type().equals("VOCABULARY")) return vocabulary.save(users.currentUser(), request.content());
        Long owner = users.currentUser().getId();
        var item = repository.findByUserIdAndClientId(owner, request.id()).orElse(null);
        if (item == null) {
            if (request.version() != 0) throw conflict();
            item = new NotebookItem();
            item.setUserId(owner);
            item.setClientId(request.id());
        } else if (!item.isDeleted() && item.getType().equals(request.type()) && item.getTitle().equals(request.title()) && item.getContent().equals(request.content())) {
            // A lost HTTP response can be retried safely, including from another device.
            return view(item);
        } else if (request.version() != item.getVersion() + 1) throw conflict();
        item.setType(request.type());
        item.setTitle(request.title());
        item.setContent(request.content());
        item.setDeleted(false);
        // The current MySQL-compatible driver persists whole seconds. Return that same precision.
        item.setTime(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        return view(repository.saveAndFlush(item));
    }

    /** Keep only a small deletion marker so old devices cannot upload a stale copy again. */
    @Transactional
    public Item delete(String clientId) {
        if (clientId == null || !clientId.matches("[A-Za-z0-9:_-]{1,80}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid notebook id");
        }
        Long owner = users.currentUser().getId();
        if (clientId.startsWith(VocabularyNotebook.PREFIX)) return vocabulary.delete(owner, clientId);
        var item = repository.findByUserIdAndClientId(owner, clientId).orElse(null);
        if (item != null && item.isDeleted()) return view(item);
        if (item == null) {
            item = new NotebookItem();
            item.setUserId(owner);
            item.setClientId(clientId);
            item.setType("NOTE");
        }
        item.setDeleted(true);
        item.setTitle("");
        item.setContent("");
        item.setTime(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        return view(repository.saveAndFlush(item));
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Notebook changed on another device; download before saving");
    }
    static Item view(NotebookItem item) {
        return new Item(item.getClientId(), item.getType(), item.getTitle(), item.getContent(), item.getTime(), item.getVersion() + 1, item.isDeleted());
    }
}
