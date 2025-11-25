package com.hld.mastery.common;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Base62EncoderTest {
    
    private final Base62Encoder encoder = new Base62Encoder();
    
    @Test
    void testEncodeDecodeRoundTrip() {
        long[] testNumbers = {0, 1, 62, 3844, 238328, 14776336};
        
        for (long number : testNumbers) {
            String encoded = encoder.encode(number);
            long decoded = encoder.decode(encoded);
            assertEquals(number, decoded);
        }
    }
    
    @Test
    void testEncodedLength() {
        String encoded = encoder.encode(System.currentTimeMillis());
        assertTrue(encoded.length() >= 6);
        assertTrue(encoded.length() <= 8);
    }
    
    @Test
    void testUniqueEncoding() {
        String encoded1 = encoder.encode(12345);
        String encoded2 = encoder.encode(12346);
        assertNotEquals(encoded1, encoded2);
    }
}