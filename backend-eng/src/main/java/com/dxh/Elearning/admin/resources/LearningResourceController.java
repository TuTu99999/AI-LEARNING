package com.dxh.Elearning.admin.resources;

import com.dxh.Elearning.dto.response.ApiResponse;
import com.dxh.Elearning.repo.StoryRepository;
import com.dxh.Elearning.dto.response.StorySummaryResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.*;
import org.springframework.core.io.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;

@RestController @RequestMapping("/admin/learning") @RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class LearningResourceController {
    private final LearningResourceService service;
    private final LearningResourceRepository resources;
    private final LearningAudio audio;
    private final StoryRepository stories;
    @GetMapping("/resources/{type}") public ApiResponse<?> list(@PathVariable String type,@RequestParam(defaultValue="false") boolean archived,@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size){return ok(service.page(type,archived,search,page,size));}
    @PostMapping("/resources/{type}") public ApiResponse<?> create(@PathVariable String type,@Valid @RequestBody LearningResourceService.Write request){
        String id=request.content().path("id").asText();LearningResourceService.type(type);
        if(resources.existsById(type+":"+id))throw new ResponseStatusException(HttpStatus.CONFLICT,"Mã đã tồn tại. Hãy chọn mã khác.");
        return ok(service.save(type,id,request));
    }
    @PutMapping("/resources/{type}/{id}") public ApiResponse<?> save(@PathVariable String type,@PathVariable String id,@Valid @RequestBody LearningResourceService.Write request){return ok(service.save(type,id,request));}
    @DeleteMapping("/resources/{type}/{id}") public ApiResponse<?> remove(@PathVariable String type,@PathVariable String id,@RequestParam long version){return ok(service.archive(type,id,version,true));}
    @PostMapping("/resources/{type}/{id}/restore") public ApiResponse<?> restore(@PathVariable String type,@PathVariable String id,@RequestParam long version){return ok(service.archive(type,id,version,false));}
    @PostMapping(value="/audio",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) public ApiResponse<?> upload(@RequestParam MultipartFile file){return ok(Map.of("audio",audio.upload(file)));}
    @GetMapping("/audio/{name}") public ResponseEntity<Resource> preview(@PathVariable String name){return ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/wav")).body(audio.resource(name));}
    @GetMapping("/stories") public ApiResponse<?> stories(@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size){
        if(page<0||size<1||size>50||search.length()>160)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Phân trang không hợp lệ.");
        return ok(stories.findByDeletedAtIsNullAndTitleContainingIgnoreCase(search,PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"id")))
            .map(row->new StorySummaryResponse(row.getId(),row.getTitle(),row.getTitleVi(),row.getSummary(),row.getImageUrl(),row.getLevel())));
    }
    @ExceptionHandler({org.springframework.dao.OptimisticLockingFailureException.class,org.springframework.dao.DataIntegrityViolationException.class})
    public ResponseEntity<ApiResponse<Void>> conflict(){return ResponseEntity.status(409).body(ApiResponse.<Void>builder().code(409).message("Dữ liệu vừa thay đổi. Hãy tải lại.").build());}
    private static <T> ApiResponse<T> ok(T result){return ApiResponse.<T>builder().code(200).result(result).build();}
}
