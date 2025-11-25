package com.hld.mastery.week2.day14;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class LSMTree {
    
    private final ConcurrentSkipListMap<String, String> memTable;
    private final List<SSTable> level0Tables;
    private final List<List<SSTable>> levels;
    private final AtomicLong memTableSize;
    private final long maxMemTableSize;
    private final ScheduledExecutorService compactionExecutor;
    
    public LSMTree(@Value("${lsm.memtable.max.size:64MB}") String maxSize) {
        this.memTable = new ConcurrentSkipListMap<>();
        this.level0Tables = new CopyOnWriteArrayList<>();
        this.levels = new ArrayList<>();
        this.memTableSize = new AtomicLong(0);
        this.maxMemTableSize = parseSize(maxSize);
        this.compactionExecutor = Executors.newSingleThreadScheduledExecutor();
        
        for (int i = 0; i < 7; i++) {
            levels.add(new CopyOnWriteArrayList<>());
        }
        
        startCompaction();
    }
    
    public void put(String key, String value) throws IOException {
        String oldValue = memTable.put(key, value);
        long sizeChange = calculateSizeChange(key, value, oldValue);
        
        if (memTableSize.addAndGet(sizeChange) > maxMemTableSize) {
            flushMemTable();
        }
    }
    
    public String get(String key) throws IOException {
        String value = memTable.get(key);
        if (value != null) {
            return value;
        }
        
        for (int i = level0Tables.size() - 1; i >= 0; i--) {
            value = level0Tables.get(i).get(key);
            if (value != null) {
                return value;
            }
        }
        
        for (List<SSTable> level : levels) {
            for (SSTable table : level) {
                if (table.mightContain(key)) {
                    value = table.get(key);
                    if (value != null) {
                        return value;
                    }
                }
            }
        }
        
        return null;
    }
    
    private synchronized void flushMemTable() throws IOException {
        if (memTable.isEmpty()) {
            return;
        }
        
        SSTable newTable = SSTable.fromMemTable(memTable);
        level0Tables.add(newTable);
        
        memTable.clear();
        memTableSize.set(0);
        
        if (level0Tables.size() > 4) {
            compactionExecutor.submit(this::compactLevel0);
        }
    }
    
    private void compactLevel0() {
        try {
            if (level0Tables.size() <= 4) {
                return;
            }
            
            List<SSTable> tablesToCompact = new ArrayList<>(level0Tables);
            SSTable compactedTable = SSTable.merge(tablesToCompact);
            
            levels.get(0).add(compactedTable);
            level0Tables.clear();
            
            tablesToCompact.forEach(SSTable::delete);
            
            if (levels.get(0).size() > 10) {
                compactLevel(1);
            }
            
        } catch (IOException e) {
            throw new RuntimeException("Compaction failed", e);
        }
    }
    
    private void compactLevel(int level) throws IOException {
        if (level >= levels.size() || levels.get(level).size() <= 10) {
            return;
        }
        
        List<SSTable> currentLevel = levels.get(level);
        List<SSTable> nextLevel = level + 1 < levels.size() ? levels.get(level + 1) : null;
        
        List<SSTable> toCompact = currentLevel.subList(0, Math.min(5, currentLevel.size()));
        
        if (nextLevel != null) {
            String minKey = toCompact.stream().map(SSTable::getMinKey).min(String::compareTo).orElse("");
            String maxKey = toCompact.stream().map(SSTable::getMaxKey).max(String::compareTo).orElse("");
            
            List<SSTable> overlapping = nextLevel.stream()
                .filter(table -> table.overlaps(minKey, maxKey))
                .toList();
            
            toCompact.addAll(overlapping);
        }
        
        SSTable merged = SSTable.merge(toCompact);
        
        currentLevel.removeAll(toCompact);
        if (nextLevel != null) {
            nextLevel.removeAll(toCompact.stream()
                .filter(nextLevel::contains)
                .toList());
            nextLevel.add(merged);
        }
        
        toCompact.forEach(SSTable::delete);
        
        if (nextLevel != null && nextLevel.size() > 10 * Math.pow(10, level)) {
            compactLevel(level + 1);
        }
    }
    
    private void startCompaction() {
        compactionExecutor.scheduleAtFixedRate(() -> {
            try {
                if (level0Tables.size() > 4) {
                    compactLevel0();
                }
            } catch (Exception e) {
                System.err.println("Background compaction failed: " + e.getMessage());
            }
        }, 30, 30, TimeUnit.SECONDS);
    }
    
    private long parseSize(String size) {
        if (size.endsWith("MB")) {
            return Long.parseLong(size.substring(0, size.length() - 2)) * 1024 * 1024;
        }
        return Long.parseLong(size);
    }
    
    private long calculateSizeChange(String key, String value, String oldValue) {
        long newSize = key.length() + (value != null ? value.length() : 0);
        long oldSize = oldValue != null ? key.length() + oldValue.length() : 0;
        return newSize - oldSize;
    }
    
    public long getStorageSize() {
        return level0Tables.stream().mapToLong(SSTable::getSize).sum() +
               levels.stream().flatMap(List::stream).mapToLong(SSTable::getSize).sum();
    }
}