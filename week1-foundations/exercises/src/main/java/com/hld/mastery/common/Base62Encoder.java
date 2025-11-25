package com.hld.mastery.common;

public class Base62Encoder {
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int BASE = ALPHABET.length();
    
    public String encode(long number) {
        if (number == 0) {
            return String.valueOf(ALPHABET.charAt(0));
        }
        
        StringBuilder encoded = new StringBuilder();
        while (number > 0) {
            encoded.append(ALPHABET.charAt((int) (number % BASE)));
            number /= BASE;
        }
        
        return encoded.reverse().toString();
    }
    
    public long decode(String encoded) {
        long decoded = 0;
        for (int i = 0; i < encoded.length(); i++) {
            decoded = decoded * BASE + ALPHABET.indexOf(encoded.charAt(i));
        }
        return decoded;
    }
}