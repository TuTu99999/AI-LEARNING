package com.dxh.Elearning.admin.resources;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import javax.sound.sampled.AudioSystem;
import java.io.*;
import java.nio.file.*;
import java.util.UUID;

@Component
public class LearningAudio {
    private final Path root;
    public LearningAudio(@Value("${LEARNING_AUDIO_DIR:./data/learning-audio}") String directory){root=Path.of(directory).toAbsolutePath().normalize();}
    public String upload(MultipartFile file) {
        try {
            if(file.isEmpty() || file.getSize()>2_000_000) throw bad("Chọn audio WAV dưới 2 MB.");
            byte[] bytes=file.getBytes();
            if(bytes.length<44 || !new String(bytes,0,4,java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF") || !new String(bytes,8,4,java.nio.charset.StandardCharsets.US_ASCII).equals("WAVE")) throw bad("Audio phải là file WAV hợp lệ.");
            try(var stream=AudioSystem.getAudioInputStream(new ByteArrayInputStream(bytes))){
                var format=stream.getFormat();double seconds=stream.getFrameLength()/format.getFrameRate();
                if(seconds<=0 || seconds>60 || !Float.isFinite(format.getFrameRate()))throw bad("Mỗi câu nghe tối đa 60 giây.");
            }
            Files.createDirectories(root);String name=UUID.randomUUID()+".wav";
            Path temp=Files.createTempFile(root,"upload-",".tmp");
            try {Files.write(temp,bytes);Files.move(temp,path(name),StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp);}
            return name;
        } catch(ResponseStatusException error){throw error;}catch(javax.sound.sampled.UnsupportedAudioFileException error){throw bad("Không đọc được file WAV.");}catch(IOException error){throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Chưa lưu được audio.");}
    }
    public boolean exists(String name){return Files.isRegularFile(path(name));}
    public Resource resource(String name){var path=path(name);if(!Files.isRegularFile(path))throw new ResponseStatusException(HttpStatus.NOT_FOUND);return new FileSystemResource(path);}
    private Path path(String name){if(name==null||!name.matches("[a-f0-9-]{36}\\.wav"))throw bad("Tên audio không hợp lệ.");Path result=root.resolve(name).normalize();if(!result.startsWith(root))throw bad("Đường dẫn không hợp lệ.");return result;}
    private static ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
}
