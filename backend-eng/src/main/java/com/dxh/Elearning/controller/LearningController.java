package com.dxh.Elearning.controller;

import com.dxh.Elearning.learning.*;
import com.dxh.Elearning.dto.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static com.dxh.Elearning.learning.LearningModels.*;

@RestController @RequestMapping("/learning") @RequiredArgsConstructor
public class LearningController {
    private final ReviewService reviews;
    private final ReadingLearningService reading;
    @GetMapping("/review/summary") public ApiResponse<Summary> summary() { return ok(reviews.summary()); }
    @GetMapping("/review/due") public ApiResponse<List<Card>> due() { return ok(reviews.dueCards()); }
    @PostMapping("/review/{id}") public ApiResponse<ReviewResult> answer(@PathVariable Long id, @RequestBody @Valid ReviewRequest request) { return ok(reviews.answer(id, request)); }
    @PostMapping("/review/{id}/reveal") public ApiResponse<RevealedCard> reveal(@PathVariable Long id, @RequestBody @Valid RevealRequest request) { return ok(reviews.reveal(id, request)); }
    @PostMapping("/review/{id}/rate") public ApiResponse<ReviewOutcome> rate(@PathVariable Long id, @RequestBody @Valid RatingRequest request) { return ok(reviews.rate(id, request)); }
    @PostMapping("/cards/{id}/activate") public ApiResponse<Card> activate(@PathVariable Long id) { return ok(reviews.activate(id)); }
    @GetMapping("/stories/{id}/highlights") public ApiResponse<List<Highlight>> highlights(@PathVariable Long id) { return ok(reading.highlights(id)); }
    @PostMapping("/lookup") public ApiResponse<Highlight> lookup(@RequestBody @Valid LookupRequest request) { return ok(reading.lookup(request)); }
    @DeleteMapping("/highlights/{id}") public ApiResponse<Void> remove(@PathVariable Long id) { reading.remove(id); return ok(null); }
    private <T> ApiResponse<T> ok(T value) { return ApiResponse.<T>builder().code(200).result(value).build(); }
}
