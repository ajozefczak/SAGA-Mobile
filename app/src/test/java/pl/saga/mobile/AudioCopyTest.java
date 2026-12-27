package pl.saga.mobile;
import java.io.*;
import java.nio.file.Files;
import org.junit.*;
import static org.junit.Assert.*;

public class AudioCopyTest {
    @Test public void copyIsLosslessAndDeduplicatedAcrossNames() throws Exception {
        byte[] bytes = new byte[150000];
        new java.util.Random(1).nextBytes(bytes);
        File first=File.createTempFile("first",".part"),second=File.createTempFile("second",".part");
        try {
            String id=AudioCopy.copy(new ByteArrayInputStream(bytes),first);
            assertArrayEquals(bytes,Files.readAllBytes(first.toPath()));
            assertEquals(id,AudioCopy.copy(new ByteArrayInputStream(bytes),second));
            bytes[149999]++;
            assertNotEquals(id,AudioCopy.copy(new ByteArrayInputStream(bytes),second));
            assertThrows(IOException.class,()->AudioCopy.copy(new ByteArrayInputStream(new byte[0]),second));
        } finally {first.delete();second.delete();}
    }
}