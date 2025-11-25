# Day 13: Data Store Internals (Part 1)

## 🎯 Learning Goal
Master storage fundamentals, implement custom key-value store with logs and indexes, and understand time series data patterns.

## 📖 Theory (30 min)

### Storage Engine Fundamentals
- **Write-Ahead Log (WAL)**: Sequential writes for durability
- **Index Structures**: Fast data retrieval mechanisms
- **Compaction**: Reclaim space from deleted/updated records
- **Crash Recovery**: Restore consistent state after failures

### Log-Structured Storage
```
Append-Only Log: [Record1][Record2][Record3][Record4]...
                     ↓
Index: Key → Log Position
  "user123" → Position 1024
  "user456" → Position 2048
```

### Time Series Data Patterns
- **High Write Volume**: Millions of data points per second
- **Time-Based Queries**: Range scans by timestamp
- **Compression**: Reduce storage for similar values
- **Retention Policies**: Automatic data expiration

## 💻 Java Implementation (60 min)

### Custom Key-Value Store Implementation

```java
// SimpleKVStore.java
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
        
        // Create data directory
        Files.createDirectories(Paths.get(dataDir));
        
        // Open log file
        this.logFile = new RandomAccessFile(Paths.get(dataDir, "data.log").toFile(), "rw");
        this.currentPosition = logFile.length();
        
        // Rebuild index from log
        rebuildIndex();
    }
    
    public void put(String key, String value) throws IOException {
        lock.writeLock().lock();
        try {
            // Create log entry
            LogEntry entry = new LogEntry(key, value, System.currentTimeMillis());
            byte[] serialized = serializeEntry(entry);
            
            // Write to log
            logFile.seek(currentPosition);
            logFile.writeInt(serialized.length);
            logFile.write(serialized);
            logFile.getFD().sync(); // Force to disk
            
            // Update index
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
            
            // Read from log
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
    
    public void delete(String key) throws IOException {
        lock.writeLock().lock();
        try {
            // Write tombstone record
            LogEntry tombstone = new LogEntry(key, null, System.currentTimeMillis());
            byte[] serialized = serializeEntry(tombstone);
            
            logFile.seek(currentPosition);
            logFile.writeInt(serialized.length);
            logFile.write(serialized);
            logFile.getFD().sync();
            
            // Remove from index
            index.remove(key);
            currentPosition = logFile.getFilePointer();
            
        } finally {
            lock.writeLock().unlock();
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
                    // Regular entry
                    index.put(entry.getKey(), position);
                } else {
                    // Tombstone - remove from index
                    index.remove(entry.getKey());
                }
                
            } catch (EOFException e) {
                break; // End of file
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
}
```

### Time Series Data Store

```java
// TimeSeriesStore.java
@Component
public class TimeSeriesStore {
    
    private final Map<String, NavigableMap<Long, Double>> series;
    private final ScheduledExecutorService compactionExecutor;
    private final Duration retentionPeriod;
    
    public TimeSeriesStore(@Value("${timeseries.retention.days:30}") int retentionDays) {
        this.series = new ConcurrentHashMap<>();
        this.retentionPeriod = Duration.ofDays(retentionDays);
        this.compactionExecutor = Executors.newSingleThreadScheduledExecutor();
        
        // Start background compaction
        startCompaction();
    }
    
    public void addDataPoint(String metric, long timestamp, double value) {
        series.computeIfAbsent(metric, k -> new ConcurrentSkipListMap<>())
              .put(timestamp, value);
    }
    
    public List<DataPoint> getRange(String metric, long startTime, long endTime) {
        NavigableMap<Long, Double> metricData = series.get(metric);
        if (metricData == null) {
            return Collections.emptyList();
        }
        
        return metricData.subMap(startTime, true, endTime, true)
                        .entrySet()
                        .stream()
                        .map(entry -> new DataPoint(entry.getKey(), entry.getValue()))
                        .collect(Collectors.toList());
    }
    
    public double getLatestValue(String metric) {
        NavigableMap<Long, Double> metricData = series.get(metric);
        if (metricData == null || metricData.isEmpty()) {
            return Double.NaN;
        }
        
        return metricData.lastEntry().getValue();
    }
    
    public AggregatedData aggregate(String metric, long startTime, long endTime, 
                                   Duration bucketSize, AggregationType type) {
        List<DataPoint> points = getRange(metric, startTime, endTime);
        
        Map<Long, List<Double>> buckets = points.stream()
            .collect(Collectors.groupingBy(
                point -> (point.getTimestamp() / bucketSize.toMillis()) * bucketSize.toMillis(),
                Collectors.mapping(DataPoint::getValue, Collectors.toList())
            ));
        
        List<AggregatedPoint> aggregated = buckets.entrySet().stream()
            .map(entry -> new AggregatedPoint(
                entry.getKey(),
                aggregateValues(entry.getValue(), type)
            ))
            .sorted(Comparator.comparing(AggregatedPoint::getTimestamp))
            .collect(Collectors.toList());
        
        return new AggregatedData(metric, aggregated, type);
    }
    
    private double aggregateValues(List<Double> values, AggregationType type) {
        return switch (type) {
            case AVG -> values.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
            case SUM -> values.stream().mapToDouble(Double::doubleValue).sum();
            case MIN -> values.stream().mapToDouble(Double::doubleValue).min().orElse(0.0);
            case MAX -> values.stream().mapToDouble(Double::doubleValue).max().orElse(0.0);
            case COUNT -> values.size();
        };
    }
    
    private void startCompaction() {
        compactionExecutor.scheduleAtFixedRate(this::compactOldData, 1, 1, TimeUnit.HOURS);
    }
    
    private void compactOldData() {
        long cutoffTime = System.currentTimeMillis() - retentionPeriod.toMillis();
        
        series.values().forEach(metricData -> {
            // Remove old data points
            metricData.headMap(cutoffTime).clear();
        });
        
        // Remove empty metrics
        series.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }
}
```

### Indexed Storage Engine

```java
// IndexedStorageEngine.java
@Component
public class IndexedStorageEngine {
    
    private final BTreeIndex primaryIndex;
    private final Map<String, BTreeIndex> secondaryIndexes;
    private final BlockStorage blockStorage;
    
    public IndexedStorageEngine() {
        this.primaryIndex = new BTreeIndex(4096); // 4KB pages
        this.secondaryIndexes = new ConcurrentHashMap<>();
        this.blockStorage = new BlockStorage();
    }
    
    public void insert(String key, Record record) throws IOException {
        // Allocate storage block
        long blockId = blockStorage.allocateBlock();
        blockStorage.writeRecord(blockId, record);
        
        // Update primary index
        primaryIndex.insert(key, blockId);
        
        // Update secondary indexes
        record.getIndexedFields().forEach((field, value) -> {
            BTreeIndex secondaryIndex = secondaryIndexes.computeIfAbsent(
                field, k -> new BTreeIndex(4096));
            secondaryIndex.insert(value.toString(), blockId);
        });
    }
    
    public Record get(String key) throws IOException {
        Long blockId = primaryIndex.search(key);
        if (blockId == null) {
            return null;
        }
        
        return blockStorage.readRecord(blockId);
    }
    
    public List<Record> searchByIndex(String field, String value) throws IOException {
        BTreeIndex secondaryIndex = secondaryIndexes.get(field);
        if (secondaryIndex == null) {
            return Collections.emptyList();
        }
        
        List<Long> blockIds = secondaryIndex.searchRange(value, value);
        return blockIds.stream()
                      .map(blockId -> {
                          try {
                              return blockStorage.readRecord(blockId);
                          } catch (IOException e) {
                              throw new RuntimeException(e);
                          }
                      })
                      .collect(Collectors.toList());
    }
    
    public void delete(String key) throws IOException {
        Long blockId = primaryIndex.search(key);
        if (blockId == null) {
            return;
        }
        
        // Read record to get indexed fields
        Record record = blockStorage.readRecord(blockId);
        
        // Remove from primary index
        primaryIndex.delete(key);
        
        // Remove from secondary indexes
        record.getIndexedFields().forEach((field, value) -> {
            BTreeIndex secondaryIndex = secondaryIndexes.get(field);
            if (secondaryIndex != null) {
                secondaryIndex.delete(value.toString());
            }
        });
        
        // Free storage block
        blockStorage.freeBlock(blockId);
    }
}
```

## 🎯 Mini Task: Build KV Store with Log + Index

### Scenario
Build a key-value store for a session management system:
- 1M active sessions
- 10K writes/second
- 50K reads/second
- Session TTL: 30 minutes

### Your Implementation

```java
// SessionStore.java
@Service
public class SessionStore {
    
    private final SimpleKVStore kvStore;
    private final ScheduledExecutorService cleanupExecutor;
    
    public SessionStore(SimpleKVStore kvStore) {
        this.kvStore = kvStore;
        this.cleanupExecutor = Executors.newSingleThreadScheduledExecutor();
        startCleanup();
    }
    
    public void createSession(String sessionId, SessionData data) {
        // TODO: Implement session creation with TTL
        // 1. Serialize session data
        // 2. Store in KV store with timestamp
        // 3. Add to expiration index
    }
    
    public SessionData getSession(String sessionId) {
        // TODO: Implement session retrieval
        // 1. Get from KV store
        // 2. Check if expired
        // 3. Return data or null
        return null;
    }
    
    public void updateSession(String sessionId, SessionData data) {
        // TODO: Implement session update
        // 1. Check if session exists
        // 2. Update data and timestamp
        // 3. Update expiration index
    }
    
    public void deleteSession(String sessionId) {
        // TODO: Implement session deletion
        // 1. Remove from KV store
        // 2. Remove from expiration index
    }
    
    private void startCleanup() {
        cleanupExecutor.scheduleAtFixedRate(this::cleanupExpiredSessions, 
                                          1, 1, TimeUnit.MINUTES);
    }
    
    private void cleanupExpiredSessions() {
        // TODO: Implement cleanup of expired sessions
        // 1. Scan expiration index
        // 2. Remove expired sessions
        // 3. Update metrics
    }
}
```

### Performance Analysis

Fill in your storage design:

**Storage Configuration:**
- Log file size: ___MB
- Index type: ___
- Compaction frequency: ___
- Block size: ___bytes

**Performance Targets:**
- Write throughput: ___ ops/second
- Read latency: P95 < ___ms
- Storage efficiency: ___%
- Memory usage: ___MB

## 🔧 Performance Lab (30 min)

### Storage Engine Benchmark

```java
// StorageBenchmark.java
@Component
public class StorageBenchmark {
    
    public void benchmarkStorageEngines() {
        benchmarkKVStore();
        benchmarkTimeSeriesStore();
        benchmarkIndexedStorage();
    }
    
    private void benchmarkKVStore() {
        SimpleKVStore store = new SimpleKVStore("./benchmark-data");
        int operations = 100000;
        
        // Write benchmark
        long writeStart = System.currentTimeMillis();
        for (int i = 0; i < operations; i++) {
            try {
                store.put("key" + i, "value" + i + "_" + System.currentTimeMillis());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        long writeTime = System.currentTimeMillis() - writeStart;
        
        // Read benchmark
        long readStart = System.currentTimeMillis();
        for (int i = 0; i < operations; i++) {
            try {
                store.get("key" + i);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        long readTime = System.currentTimeMillis() - readStart;
        
        System.out.printf("KV Store - Write: %.1f ops/sec, Read: %.1f ops/sec%n",
            operations / (writeTime / 1000.0),
            operations / (readTime / 1000.0));
    }
    
    private void benchmarkTimeSeriesStore() {
        TimeSeriesStore store = new TimeSeriesStore(30);
        int dataPoints = 1000000;
        
        long start = System.currentTimeMillis();
        long baseTime = System.currentTimeMillis();
        
        // Insert time series data
        for (int i = 0; i < dataPoints; i++) {
            store.addDataPoint("cpu.usage", baseTime + i * 1000, Math.random() * 100);
        }
        
        long insertTime = System.currentTimeMillis() - start;
        
        // Query range
        start = System.currentTimeMillis();
        List<DataPoint> results = store.getRange("cpu.usage", 
                                                baseTime, 
                                                baseTime + 3600000); // 1 hour
        long queryTime = System.currentTimeMillis() - start;
        
        System.out.printf("Time Series - Insert: %.1f points/sec, Query: %dms (%d points)%n",
            dataPoints / (insertTime / 1000.0),
            queryTime,
            results.size());
    }
}
```

### Your Benchmark Results

**KV Store Performance:**
- Write throughput: ___ ops/second
- Read throughput: ___ ops/second
- Storage overhead: ___%
- Index size: ___MB

**Time Series Performance:**
- Insert rate: ___ points/second
- Query latency: ___ms
- Compression ratio: ___:1
- Memory usage: ___MB

## 📚 Resources (15 min)
- [Log-Structured Storage](https://en.wikipedia.org/wiki/Log-structured_file_system)
- [Time Series Database Concepts](https://docs.influxdata.com/influxdb/v2.0/reference/key-concepts/)
- [Storage Engine Design](https://www.databass.dev/)

## ✅ Success Criteria
- [ ] Implement custom KV store with WAL and index
- [ ] Build time series storage with compression
- [ ] Create indexed storage engine
- [ ] Achieve target performance benchmarks
- [ ] Understand storage trade-offs and optimizations

**Next**: Day 14 - Data Store Internals (Part 2)