# Day 14: Data Store Internals (Part 2)

## 🎯 Learning Goal
Master B-trees vs LSM-trees, implement RocksDB-style storage, and choose optimal storage engines for different workloads.

## 📖 Theory (30 min)

### B-Tree vs LSM-Tree Comparison

| Aspect | B-Tree | LSM-Tree |
|--------|--------|----------|
| **Write Performance** | Random I/O (slower) | Sequential I/O (faster) |
| **Read Performance** | Single lookup (faster) | Multiple level search (slower) |
| **Space Amplification** | Low (in-place updates) | High (multiple copies) |
| **Write Amplification** | High (page rewrites) | Lower (append-only) |
| **Use Cases** | OLTP, random reads | Analytics, high write volume |

### LSM-Tree Architecture
```
Memory Table (MemTable)
         ↓ (flush when full)
Level 0: [SSTable1][SSTable2][SSTable3]
         ↓ (compaction)
Level 1: [SSTable4────────────][SSTable5────────────]
         ↓ (compaction)  
Level 2: [SSTable6──────────────────────────────────]
```

### RocksDB Internals
- **MemTable**: In-memory sorted structure (SkipList)
- **SSTable**: Sorted String Table (immutable on disk)
- **Compaction**: Merge and sort SSTables
- **Bloom Filter**: Probabilistic membership test

## 💻 Java Implementation (60 min)

### LSM-Tree Implementation

```java
// LSMTree.java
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
        
        // Initialize levels
        for (int i = 0; i < 7; i++) { // 7 levels max
            levels.add(new CopyOnWriteArrayList<>());
        }
        
        startCompaction();
    }
    
    public void put(String key, String value) throws IOException {
        // Add to memtable
        String oldValue = memTable.put(key, value);
        long sizeChange = calculateSizeChange(key, value, oldValue);
        
        if (memTableSize.addAndGet(sizeChange) > maxMemTableSize) {
            flushMemTable();
        }
    }
    
    public String get(String key) throws IOException {
        // Check memtable first
        String value = memTable.get(key);
        if (value != null) {
            return value;
        }
        
        // Check level 0 tables (newest first)
        for (int i = level0Tables.size() - 1; i >= 0; i--) {
            value = level0Tables.get(i).get(key);
            if (value != null) {
                return value;
            }
        }
        
        // Check other levels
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
    
    public void delete(String key) throws IOException {
        // Add tombstone marker
        put(key, null);
    }
    
    private synchronized void flushMemTable() throws IOException {
        if (memTable.isEmpty()) {
            return;
        }
        
        // Create new SSTable from memtable
        SSTable newTable = SSTable.fromMemTable(memTable);
        level0Tables.add(newTable);
        
        // Clear memtable
        memTable.clear();
        memTableSize.set(0);
        
        // Trigger compaction if level 0 has too many tables
        if (level0Tables.size() > 4) {
            compactionExecutor.submit(this::compactLevel0);
        }
    }
    
    private void compactLevel0() {
        try {
            if (level0Tables.size() <= 4) {
                return;
            }
            
            // Merge all level 0 tables
            List<SSTable> tablesToCompact = new ArrayList<>(level0Tables);
            SSTable compactedTable = SSTable.merge(tablesToCompact);
            
            // Move to level 1
            levels.get(0).add(compactedTable);
            level0Tables.clear();
            
            // Delete old tables
            tablesToCompact.forEach(SSTable::delete);
            
            // Check if level 1 needs compaction
            if (levels.get(0).size() > 10) {
                compactLevel(1);
            }
            
        } catch (IOException e) {
            log.error("Compaction failed", e);
        }
    }
    
    private void compactLevel(int level) throws IOException {
        if (level >= levels.size() || levels.get(level).size() <= 10) {
            return;
        }
        
        List<SSTable> currentLevel = levels.get(level);
        List<SSTable> nextLevel = level + 1 < levels.size() ? levels.get(level + 1) : null;
        
        // Select tables to compact (oldest first)
        List<SSTable> toCompact = currentLevel.subList(0, Math.min(5, currentLevel.size()));
        
        // Find overlapping tables in next level
        if (nextLevel != null) {
            String minKey = toCompact.stream().map(SSTable::getMinKey).min(String::compareTo).orElse("");
            String maxKey = toCompact.stream().map(SSTable::getMaxKey).max(String::compareTo).orElse("");
            
            List<SSTable> overlapping = nextLevel.stream()
                .filter(table -> table.overlaps(minKey, maxKey))
                .collect(Collectors.toList());
            
            toCompact.addAll(overlapping);
        }
        
        // Merge tables
        SSTable merged = SSTable.merge(toCompact);
        
        // Update levels
        currentLevel.removeAll(toCompact);
        if (nextLevel != null) {
            nextLevel.removeAll(toCompact.stream()
                .filter(nextLevel::contains)
                .collect(Collectors.toList()));
            nextLevel.add(merged);
        }
        
        // Delete old tables
        toCompact.forEach(SSTable::delete);
        
        // Recursively compact next level if needed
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
                log.error("Background compaction failed", e);
            }
        }, 30, 30, TimeUnit.SECONDS);
    }
}
```

### SSTable Implementation

```java
// SSTable.java
public class SSTable {
    
    private final String filePath;
    private final BloomFilter<String> bloomFilter;
    private final Map<String, Long> sparseIndex;
    private final String minKey;
    private final String maxKey;
    private final RandomAccessFile file;
    
    private SSTable(String filePath, BloomFilter<String> bloomFilter, 
                   Map<String, Long> sparseIndex, String minKey, String maxKey) throws IOException {
        this.filePath = filePath;
        this.bloomFilter = bloomFilter;
        this.sparseIndex = sparseIndex;
        this.minKey = minKey;
        this.maxKey = maxKey;
        this.file = new RandomAccessFile(filePath, "r");
    }
    
    public static SSTable fromMemTable(Map<String, String> memTable) throws IOException {
        String filePath = generateFilePath();
        BloomFilter<String> bloomFilter = BloomFilter.create(Funnels.stringFunnel(Charset.defaultCharset()), 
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
                
                // Add to bloom filter
                bloomFilter.put(key);
                
                // Add to sparse index (every 100th entry)
                if (entryCount % 100 == 0) {
                    sparseIndex.put(key, position);
                }
                
                // Write entry
                byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
                byte[] valueBytes = value != null ? value.getBytes(StandardCharsets.UTF_8) : new byte[0];
                
                file.writeInt(keyBytes.length);
                file.write(keyBytes);
                file.writeInt(valueBytes.length);
                file.write(valueBytes);
                file.writeBoolean(value != null); // tombstone marker
                
                position = file.getFilePointer();
                entryCount++;
            }
        }
        
        return new SSTable(filePath, bloomFilter, sparseIndex, minKey, maxKey);
    }
    
    public String get(String key) throws IOException {
        // Check bloom filter first
        if (!bloomFilter.mightContain(key)) {
            return null;
        }
        
        // Find starting position using sparse index
        long startPosition = findStartPosition(key);
        
        // Sequential search from start position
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
                // Key not found (passed it in sorted order)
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
        // Priority queue for merge sort
        PriorityQueue<SSTableIterator> pq = new PriorityQueue<>(
            Comparator.comparing(SSTableIterator::getCurrentKey));
        
        // Initialize iterators
        for (SSTable table : tables) {
            SSTableIterator iterator = table.iterator();
            if (iterator.hasNext()) {
                iterator.next();
                pq.offer(iterator);
            }
        }
        
        String filePath = generateFilePath();
        Map<String, String> mergedData = new TreeMap<>();
        
        // Merge sort
        while (!pq.isEmpty()) {
            SSTableIterator iterator = pq.poll();
            String key = iterator.getCurrentKey();
            String value = iterator.getCurrentValue();
            
            // Keep latest value (last writer wins)
            mergedData.put(key, value);
            
            if (iterator.hasNext()) {
                iterator.next();
                pq.offer(iterator);
            }
        }
        
        return fromMemTable(mergedData);
    }
    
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
}
```

### B-Tree Implementation

```java
// BTreeNode.java
public class BTreeNode {
    
    private final int degree;
    private final List<String> keys;
    private final List<Long> values;
    private final List<BTreeNode> children;
    private boolean isLeaf;
    
    public BTreeNode(int degree, boolean isLeaf) {
        this.degree = degree;
        this.isLeaf = isLeaf;
        this.keys = new ArrayList<>();
        this.values = new ArrayList<>();
        this.children = isLeaf ? null : new ArrayList<>();
    }
    
    public void insert(String key, Long value) {
        int i = findInsertPosition(key);
        
        if (isLeaf) {
            // Insert in leaf node
            keys.add(i, key);
            values.add(i, value);
        } else {
            // Insert in child
            if (children.get(i).isFull()) {
                splitChild(i);
                if (key.compareTo(keys.get(i)) > 0) {
                    i++;
                }
            }
            children.get(i).insert(key, value);
        }
    }
    
    public Long search(String key) {
        int i = 0;
        while (i < keys.size() && key.compareTo(keys.get(i)) > 0) {
            i++;
        }
        
        if (i < keys.size() && key.equals(keys.get(i))) {
            return values.get(i);
        }
        
        if (isLeaf) {
            return null;
        }
        
        return children.get(i).search(key);
    }
    
    private void splitChild(int index) {
        BTreeNode fullChild = children.get(index);
        BTreeNode newChild = new BTreeNode(degree, fullChild.isLeaf);
        
        int mid = degree - 1;
        
        // Move half the keys to new child
        newChild.keys.addAll(fullChild.keys.subList(mid + 1, fullChild.keys.size()));
        newChild.values.addAll(fullChild.values.subList(mid + 1, fullChild.values.size()));
        
        if (!fullChild.isLeaf) {
            newChild.children.addAll(fullChild.children.subList(mid + 1, fullChild.children.size()));
        }
        
        // Promote middle key to parent
        keys.add(index, fullChild.keys.get(mid));
        values.add(index, fullChild.values.get(mid));
        children.add(index + 1, newChild);
        
        // Truncate original child
        fullChild.keys = new ArrayList<>(fullChild.keys.subList(0, mid));
        fullChild.values = new ArrayList<>(fullChild.values.subList(0, mid));
        if (!fullChild.isLeaf) {
            fullChild.children = new ArrayList<>(fullChild.children.subList(0, mid + 1));
        }
    }
    
    public boolean isFull() {
        return keys.size() == 2 * degree - 1;
    }
    
    private int findInsertPosition(String key) {
        int i = 0;
        while (i < keys.size() && key.compareTo(keys.get(i)) > 0) {
            i++;
        }
        return i;
    }
}
```

## 🎯 Mini Task: Choose Storage Engine for Different Workloads

### Workload Analysis

For each scenario, choose **B-Tree** or **LSM-Tree** and justify:

#### Scenario 1: Banking Transaction System
- **Characteristics**: High consistency, random reads/writes, ACID transactions
- **Read Pattern**: Random access by account ID
- **Write Pattern**: Frequent balance updates
- **Your Choice**: ___________
- **Justification**: ___________

#### Scenario 2: IoT Sensor Data Platform  
- **Characteristics**: High write volume, time-series data, batch analytics
- **Read Pattern**: Range queries by time
- **Write Pattern**: Continuous sensor data ingestion
- **Your Choice**: ___________
- **Justification**: ___________

#### Scenario 3: Social Media Feed Storage
- **Characteristics**: Write-heavy, eventual consistency acceptable
- **Read Pattern**: Recent posts by user
- **Write Pattern**: Continuous post creation
- **Your Choice**: ___________
- **Justification**: ___________

#### Scenario 4: E-commerce Product Catalog
- **Characteristics**: Read-heavy, complex queries, frequent updates
- **Read Pattern**: Search by category, price range
- **Write Pattern**: Product updates, inventory changes
- **Your Choice**: ___________
- **Justification**: ___________

## 🔧 Performance Lab (30 min)

### Storage Engine Comparison

```java
// StorageEngineComparison.java
@Component
public class StorageEngineComparison {
    
    public void compareStorageEngines() {
        int recordCount = 100000;
        
        // Test B-Tree
        BTreePerformance btreePerf = benchmarkBTree(recordCount);
        
        // Test LSM-Tree
        LSMTreePerformance lsmPerf = benchmarkLSMTree(recordCount);
        
        // Compare results
        printComparison(btreePerf, lsmPerf);
    }
    
    private BTreePerformance benchmarkBTree(int recordCount) {
        BTreeIndex btree = new BTreeIndex(100); // degree 100
        
        // Write benchmark
        long writeStart = System.currentTimeMillis();
        for (int i = 0; i < recordCount; i++) {
            btree.insert("key" + String.format("%08d", i), (long) i);
        }
        long writeTime = System.currentTimeMillis() - writeStart;
        
        // Random read benchmark
        long readStart = System.currentTimeMillis();
        Random random = new Random(42);
        for (int i = 0; i < recordCount / 10; i++) {
            int randomKey = random.nextInt(recordCount);
            btree.search("key" + String.format("%08d", randomKey));
        }
        long readTime = System.currentTimeMillis() - readStart;
        
        return new BTreePerformance(writeTime, readTime, btree.getStorageSize());
    }
    
    private LSMTreePerformance benchmarkLSMTree(int recordCount) {
        LSMTree lsmTree = new LSMTree("64MB");
        
        // Write benchmark
        long writeStart = System.currentTimeMillis();
        for (int i = 0; i < recordCount; i++) {
            try {
                lsmTree.put("key" + String.format("%08d", i), "value" + i);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        long writeTime = System.currentTimeMillis() - writeStart;
        
        // Random read benchmark
        long readStart = System.currentTimeMillis();
        Random random = new Random(42);
        for (int i = 0; i < recordCount / 10; i++) {
            int randomKey = random.nextInt(recordCount);
            try {
                lsmTree.get("key" + String.format("%08d", randomKey));
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        long readTime = System.currentTimeMillis() - readStart;
        
        return new LSMTreePerformance(writeTime, readTime, lsmTree.getStorageSize());
    }
    
    private void printComparison(BTreePerformance btree, LSMTreePerformance lsm) {
        System.out.println("Storage Engine Performance Comparison:");
        System.out.printf("B-Tree    - Write: %.1f ops/sec, Read: %.1f ops/sec, Size: %d MB%n",
            100000.0 / (btree.writeTime / 1000.0),
            10000.0 / (btree.readTime / 1000.0),
            btree.storageSize / (1024 * 1024));
        
        System.out.printf("LSM-Tree  - Write: %.1f ops/sec, Read: %.1f ops/sec, Size: %d MB%n",
            100000.0 / (lsm.writeTime / 1000.0),
            10000.0 / (lsm.readTime / 1000.0),
            lsm.storageSize / (1024 * 1024));
        
        System.out.printf("Write Speedup: %.1fx, Read Speedup: %.1fx%n",
            (double) btree.writeTime / lsm.writeTime,
            (double) lsm.readTime / btree.readTime);
    }
}
```

### Your Performance Results

**B-Tree Performance:**
- Write throughput: ___ ops/second
- Read latency: ___ms (P95)
- Storage size: ___MB
- Memory usage: ___MB

**LSM-Tree Performance:**
- Write throughput: ___ ops/second
- Read latency: ___ms (P95)  
- Storage size: ___MB
- Compaction overhead: ___%

**Optimal Choice Matrix:**
| Workload Type | Read Heavy | Write Heavy | Mixed |
|---------------|------------|-------------|-------|
| **OLTP** | B-Tree | LSM-Tree | B-Tree |
| **Analytics** | LSM-Tree | LSM-Tree | LSM-Tree |
| **Time Series** | LSM-Tree | LSM-Tree | LSM-Tree |

## 📚 Resources (15 min)
- [RocksDB Architecture](https://github.com/facebook/rocksdb/wiki/RocksDB-Overview)
- [LSM-Tree Paper](https://www.cs.umb.edu/~poneil/lsmtree.pdf)
- [B-Tree vs LSM-Tree](https://tikv.org/deep-dive/key-value-engine/b-tree-vs-lsm/)

## ✅ Success Criteria
- [ ] Understand B-Tree vs LSM-Tree trade-offs
- [ ] Implement LSM-Tree with compaction
- [ ] Build SSTable with bloom filters
- [ ] Choose optimal storage for different workloads
- [ ] Measure and compare performance characteristics

**Next**: Week 3 - Communication & Scaling