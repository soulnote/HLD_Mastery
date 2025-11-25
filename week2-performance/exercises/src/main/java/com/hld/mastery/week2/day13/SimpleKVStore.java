package com.hld.mastery.week2.day13;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

@Component
public class SimpleKVStore {
    
    private final String dataDir;
    private final RandomAccessFile logFile;
    private final Map<String, Long> index;
    private final ReentrantReadWriteLock lock;
    private long currentPosition;
    
    public SimpleKVStore(@Value("${kvstore.data.dir:./data}") String dataDir) throws IOException {
        this.dataDir = dataDir;
        this.index = new ConcurrentHashMap<>();
        this.lock = new ReentrantReadWriteLock();
        
        Files.createDirectories(Paths.get(dataDir));
        this.logFile = new RandomAccessFile(Paths.get(dataDir, "data.log").toFile(), "rw");
        this.currentPosition = logFile.length();
        
        rebuildIndex();
    }
    
    public void put(String key, String value) throws IOException {
        lock.writeLock().lock();
        try {
            LogEntry entry = new LogEntry(key, value, System.currentTimeMillis());
            byte[] serialized = serializeEntry(entry);
            
            logFile.seek(currentPosition);
            logFile.writeInt(serialized.length);
            logFile.write(serialized);
            logFile.getFD().sync();
            
            index.put(key, currentPosition);
            currentPosition = logFile.getFilePointer();
            
        } finally {
            lock.writeLock().unlock();
        }
    }
    
    public String get(String key) throws IOException {
        lock.readLock().lock();
        try {
            Long position = index.get(key);
            if (position == null) {
                return null;
            }
            
            logFile.seek(position);
            int length = logFile.readInt();
            byte[] data = new byte[length];
            logFile.readFully(data);
            
            LogEntry entry = deserializeEntry(data);
            return entry.getValue();
            
        } finally {
            lock.readLock().unlock();
        }
    }
    
    private void rebuildIndex() throws IOException {
        logFile.seek(0);
        
        while (logFile.getFilePointer() < logFile.length()) {
            long position = logFile.getFilePointer();
            
            try {
                int length = logFile.readInt();
                byte[] data = new byte[length];
                logFile.readFully(data);
                
                LogEntry entry = deserializeEntry(data);
                
                if (entry.getValue() != null) {
                    index.put(entry.getKey(), position);
                } else {
                    index.remove(entry.getKey());
                }
                
            } catch (EOFException e) {
                break;
            }
        }
        
        currentPosition = logFile.getFilePointer();
    }
    
    private byte[] serializeEntry(LogEntry entry) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        
        dos.writeUTF(entry.getKey());
        dos.writeBoolean(entry.getValue() != null);
        if (entry.getValue() != null) {
            dos.writeUTF(entry.getValue());
        }
        dos.writeLong(entry.getTimestamp());
        
        return baos.toByteArray();
    }
    
    private LogEntry deserializeEntry(byte[] data) throws IOException {
        ByteArrayInputStream bais = new ByteArrayInputStream(data);
        DataInputStream dis = new DataInputStream(bais);
        
        String key = dis.readUTF();
        boolean hasValue = dis.readBoolean();
        String value = hasValue ? dis.readUTF() : null;
        long timestamp = dis.readLong();
        
        return new LogEntry(key, value, timestamp);
    }
    
    public static class LogEntry {
        private final String key;
        private final String value;
        private final long timestamp;
        
        public LogEntry(String key, String value, long timestamp) {
            this.key = key;
            this.value = value;
            this.timestamp = timestamp;
        }
        
        public String getKey() { return key; }
        public String getValue() { return value; }
        public long getTimestamp() { return timestamp; }
    }
}