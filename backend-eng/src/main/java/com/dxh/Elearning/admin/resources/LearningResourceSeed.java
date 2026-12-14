package com.dxh.Elearning.admin.resources;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;

@Component @RequiredArgsConstructor
public class LearningResourceSeed implements ApplicationRunner {
    private final LearningResourceRepository repository;
    private final ObjectMapper mapper;
    @Override @Transactional public void run(ApplicationArguments args) throws Exception {
        for(String type:new String[]{"dictation","conversation"})try(var input=new ClassPathResource(type+"/catalog.json").getInputStream()){
            for(var json:mapper.readTree(input)) {
                String id=type+":"+json.get("id").asText();
                if(repository.existsById(id))continue;
                var row=new LearningResource();row.setId(id);row.setResourceType(type);row.setResourceId(json.get("id").asText());
                row.setContent(json.toString());row.setSearchText(LearningResourceService.searchText(json));row.setPublished(true);row.setUpdatedAt(Instant.now());repository.save(row);
            }
        }
        for(var row:repository.findAllBySearchTextIsNull())row.setSearchText(LearningResourceService.searchText(mapper.readTree(row.getContent())));
    }
}
