package com.hld.mastery.week2.day14;

import com.google.common.hash.BloomFilter;
import com.google.common.hash.Funnels;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class SSTable {
    
    private final String filePath;
    private final BloomFilter<String> bloomFilter;
    private final Map<String, Long> sparseIndex;
    private final String minKey;
    private final String maxKey;
    private final RandomAccessFile file;
    private final long size;
    
    private SSTable(String filePath, BloomFilter<String> bloomFilter, 
                   Map<String, Long> sparseIndex, String minKey, String maxKey) throws IOException {
        this.filePath = filePath;
        this.bloomFilter = bloomFilter;
        this.sparseIndex = sparseIndex;
        this.minKey = minKey;
        this.maxKey = maxKey;
        this.file = new RandomAccessFile(filePath, "r");
        this.size = file.length();
    }
    
    public static SSTable fromMemTable(Map<String, String> memTable) throws IOException {
        String filePath = generateFilePath();
        BloomFilter<String> bloomFilter = BloomFilter.create(
            Funnels.stringFunnel(StandardCharsets.UTF_8), 
            memTable.size(), 0.01);
        Map<String, Long> sparseIndex = new HashMap<>();
        
        try (RandomAccessFile file = new RandomAccessFile(filePath, "rw")) {
            long position = 0;
            String minKey = null;
            String maxKey = null;
            int entryCount = 0;
            
            for (Map.Entry<String, String> entry : memTable.entrySet()) {
                String key = entry.getKey();
                String value = entry.getValue();
                
                if (minKey == null) minKey = key;
                maxKey = key;
                
                bloomFilter.put(key);
                
                if (entryCount % 100 == 0) {
                    sparseIndex.put(key, position);
                }
                
                byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
                byte[] valueBytes = value != null ? value.getBytes(StandardCharsets.UTF_8) : new byte[0];
                
                file.writeInt(keyBytes.length);
                file.write(keyBytes);
                file.writeInt(valueBytes.length);
                file.write(valueBytes);
                file.writeBoolean(value != null);
                
                position = file.getFilePointer();
                entryCount++;
            }
        }
        
        return new SSTable(filePath, bloomFilter, sparseIndex, minKey, maxKey);
    }
    
    public String get(String key) throws IOException {
        if (!bloomFilter.mightContain(key)) {
            return null;
        }
        
        long startPosition = findStartPosition(key);
        file.seek(startPosition);
        
        while (file.getFilePointer() < file.length()) {
            int keyLength = file.readInt();
            byte[] keyBytes = new byte[keyLength];
            file.readFully(keyBytes);
            String currentKey = new String(keyBytes, StandardCharsets.UTF_8);
            
            int valueLength = file.readInt();
            byte[] valueBytes = new byte[valueLength];
            file.readFully(valueBytes);
            boolean isActive = file.readBoolean();
            
            int comparison = currentKey.compareTo(key);
            
            if (comparison == 0) {
                return isActive ? new String(valueBytes, StandardCharsets.UTF_8) : null;
            } else if (comparison > 0) {
                return null;
            }
        }
        
        return null;
    }
    
    public boolean mightContain(String key) {
        return key.compareTo(minKey) >= 0 && 
               key.compareTo(maxKey) <= 0 && 
               bloomFilter.mightContain(key);
    }
    
    public boolean overlaps(String minKey, String maxKey) {
        return !(this.maxKey.compareTo(minKey) < 0 || this.minKey.compareTo(maxKey) > 0);
    }
    
    public static SSTable merge(List<SSTable> tables) throws IOException {
        Map<String, String> mergedData = new TreeMap<>();
        
        for (SSTable table : tables) {
            SSTableIterator iterator = table.iterator();
            while (iterator.hasNext()) {
                iterator.next();
                mergedData.put(iterator.getCurrentKey(), iterator.getCurrentValue());
            }
        }
        
        return fromMemTable(mergedData);
    }
    
    public SSTableIterator iterator() throws IOException {
        return new SSTableIterator(this);
    }
    
    public void delete() {
        try {
            file.close();
            new File(filePath).delete();
        } catch (IOException e) {
            System.err.println("Failed to delete SSTable: " + e.getMessage());
        }
    }
    
    public String getMinKey() { return minKey; }
    public String getMaxKey() { return maxKey; }
    public long getSize() { return size; }
    
    private long findStartPosition(String key) {
        String bestKey = null;
        long bestPosition = 0;
        
        for (Map.Entry<String, Long> entry : sparseIndex.entrySet()) {
            if (entry.getKey().compareTo(key) <= 0) {
                if (bestKey == null || entry.getKey().compareTo(bestKey) > 0) {
                    bestKey = entry.getKey();
                    bestPosition = entry.getValue();
                }
            }
        }
        
        return bestPosition;
    }
    
    private static String generateFilePath() {
        return "sstable_" + System.currentTimeMillis() + "_" + 
               Thread.currentThread().getId() + ".sst";
    }
    
    public static class SSTableIterator {
        private final SSTable table;
        private String currentKey;
        private String currentValue;
        private boolean hasNext = true;
        
        public SSTableIterator(SSTable table) throws IOException {
            this.table = table;
            table.file.seek(0);
        }
        
        public boolean hasNext() {
            return hasNext && table.file.getFilePointer() < table.size;
        }
        
        public void next() throws IOException {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            
            try {
                int keyLength = table.file.readInt();
                byte[] keyBytes = new byte[keyLength];
                table.file.readFully(keyBytes);
                currentKey = new String(keyBytes, StandardCharsets.UTF_8);
                
                int valueLength = table.file.readInt();
                byte[] valueBytes = new byte[valueLength];
                table.file.readFully(valueBytes);
                boolean isActive = table.file.readBoolean();
                
                currentValue = isActive ? new String(valueBytes, StandardCharsets.UTF_8) : null;
                
            } catch (EOFException e) {
                hasNext = false;
            }
        }
        
        public String getCurrentKey() { return currentKey; }
        public String getCurrentValue() { return currentValue; }
    }
}