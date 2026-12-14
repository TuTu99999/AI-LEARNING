package com.dxh.Elearning.admin.resources;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.nio.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class LearningAudioTest {
    @TempDir Path directory;
    byte[] wav(){int samples=16000;var bytes=ByteBuffer.allocate(44+samples*2).order(ByteOrder.LITTLE_ENDIAN);bytes.put("RIFF".getBytes()).putInt(36+samples*2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16).put("data".getBytes()).putInt(samples*2);return bytes.array();}
    @Test void validWavUploadsAndReadsWithoutUsingOriginalFilename() throws Exception{
        var storage=new LearningAudio(directory.toString());String name=storage.upload(new MockMultipartFile("file","../../evil.wav","audio/wav",wav()));
        assertTrue(name.matches("[a-f0-9-]{36}\\.wav"));assertTrue(storage.exists(name));assertEquals(wav().length,storage.resource(name).contentLength());
        assertThrows(ResponseStatusException.class,()->storage.resource("../secret.wav"));
    }
    @Test void nonAudioAndOversizedUploadsAreRejected(){
        var storage=new LearningAudio(directory.toString());
        assertThrows(ResponseStatusException.class,()->storage.upload(new MockMultipartFile("file","x.wav","audio/wav","not audio".getBytes())));
        assertThrows(ResponseStatusException.class,()->storage.upload(new MockMultipartFile("file","x.wav","audio/wav",new byte[2_000_001])));
    }
}
