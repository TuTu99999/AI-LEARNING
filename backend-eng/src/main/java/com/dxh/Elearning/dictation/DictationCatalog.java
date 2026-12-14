package com.dxh.Elearning.dictation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.util.List;

@Component
public class DictationCatalog {
    public record Sentence(String text, String translation, String audio) {
        public Sentence(String text,String translation){this(text,translation,null);}
    }
    public record Lesson(String id, String title, String topic, String level, String description, List<Sentence> sentences, boolean archived) {
        public Lesson(String id,String title,String topic,String level,String description,List<Sentence> sentences){this(id,title,topic,level,description,sentences,false);}
    }
    private final ObjectMapper mapper;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.dxh.Elearning.admin.resources.LearningResourceService managed;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.dxh.Elearning.admin.resources.LearningAudio audioFiles;
    private final List<Lesson> lessons;
    public DictationCatalog(ObjectMapper mapper) throws IOException {
        this.mapper=mapper;
        try (var stream = new ClassPathResource("dictation/catalog.json").getInputStream()) {
            lessons = List.copyOf(mapper.readValue(stream, new TypeReference<List<Lesson>>() {}));
        }
    }
    public List<Lesson> all() { return all(false); }
    public List<Lesson> all(boolean archived) { return managed==null?lessons:managed.available("dictation",archived).stream().map(json->mapper.convertValue(json,Lesson.class)).toList(); }
    public Lesson lesson(String id) {
        return all(true).stream().filter(row -> row.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài nghe."));
    }
    public org.springframework.core.io.Resource audio(String id,int index){
        var row=lesson(id);if(index<0||index>=row.sentences().size())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        String name=row.sentences().get(index).audio();
        return name==null||name.isBlank()?new ClassPathResource("dictation/audio/"+id+"/"+index+".wav"):audioFiles.resource(name);
    }
}
