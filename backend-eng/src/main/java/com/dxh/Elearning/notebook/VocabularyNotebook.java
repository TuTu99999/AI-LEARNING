package com.dxh.Elearning.notebook;

import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.entity.UserVocabularyQuiz;
import com.dxh.Elearning.repo.UserVocabularyQuizRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.text.Normalizer;
import java.util.*;

/** The notebook is a view of saved review cards, not a second vocabulary database. */
@Service @RequiredArgsConstructor
public class VocabularyNotebook {
    private final UserVocabularyQuizRepository cards;
    private final ObjectMapper json;
    private final com.dxh.Elearning.repo.UserRepository users;
    public static final String PREFIX = "vocab-card:";

    public List<NotebookService.Item> list(Long owner, boolean includeDeleted) {
        return cards.findByUserIdOrderByUpdatedAtDesc(owner).stream()
            .filter(card -> includeDeleted || card.isActive()).map(this::view).toList();
    }

    public NotebookService.Item save(User user, String content) {
        NotebookContentValidator.validate("VOCABULARY", content);
        try {
            var value = json.readTree(content);
            String term = value.path("term").asText().trim();
            String meaning = value.path("meaning").asText().trim();
            if (term.isBlank() || term.length() > 80 || meaning.isBlank()) throw new IllegalArgumentException();
            String normalized = normalize(term);
            // Serialize saves for a single account, including a first insert of the same term.
            users.findForAccountUpdate(user.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
            var card = cards.findByUserIdAndNormalizedTerm(user.getId(), normalized).orElse(null);
            if (card == null) {
                card = new UserVocabularyQuiz(); card.setUser(user); card.setTerm(term); card.setNormalizedTerm(normalized);
                card.setMeaning(meaning); card.setExample(value.path("example").asText());
                card.setExplanation(value.path("explanation").asText());
                card.setQuizQuestion("Nghĩa của “" + term + "” là gì?");
                // Recall review uses meaning/reveal. Legacy answer fields remain valid for old clients.
                card.setOptionOne(meaning); card.setOptionTwo("Không nhớ"); card.setOptionThree("Cần gợi ý"); card.setOptionFour("Bỏ qua");
                card.setCorrectAnswer(meaning); card.setConfidence(1.0);
            }
            if (!card.isActive()) { card.setReviewVersion(card.getReviewVersion() + 1); card.setNextReviewAt(Instant.now()); }
            card.setActive(true);
            // Saving again never overwrites the learned meaning or resets review progress.
            return view(cards.saveAndFlush(card));
        } catch (ResponseStatusException error) { throw error; }
        catch (Exception error) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid saved vocabulary"); }
    }

    public NotebookService.Item delete(Long owner, String id) {
        long cardId;
        try { cardId = Long.parseLong(id.substring(PREFIX.length())); }
        catch (RuntimeException error) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid vocabulary id"); }
        var card = cards.lockOwned(cardId, owner).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (card.isActive()) {
            card.setActive(false); card.setReviewVersion(card.getReviewVersion() + 1);
            card.setRevealToken(null); card.setRevealedAt(null); cards.saveAndFlush(card);
        }
        return view(card);
    }

    private NotebookService.Item view(UserVocabularyQuiz card) {
        try {
            String content = json.writeValueAsString(Map.of("schemaVersion", 1, "term", card.getTerm(),
                "meaning", card.getMeaning(), "example", Objects.toString(card.getExample(), ""),
                "explanation", Objects.toString(card.getExplanation(), "")));
            Instant time = card.getUpdatedAt() == null ? Instant.now() : card.getUpdatedAt().toInstant(ZoneOffset.UTC);
            return new NotebookService.Item(PREFIX + card.getId(), "VOCABULARY", card.isActive() ? card.getTerm() : "",
                card.isActive() ? content : "", time, card.getReviewVersion() + 1L, !card.isActive());
        } catch (Exception error) { throw new IllegalStateException("Cannot display saved vocabulary", error); }
    }
    public static String normalize(String term) {
        return Normalizer.normalize(term.trim(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("\\s+", " ");
    }
}
