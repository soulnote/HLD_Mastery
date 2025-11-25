# Day 20: Scaling Data Delivery

## 🎯 Learning Goal
Master partitioning strategies, implement consistent hashing, and design partition strategies for WhatsApp-like chat systems.

## 📖 Theory (30 min)

### Partitioning Strategies

#### Range Partitioning
```
User IDs: 1-1000 → Partition 0
User IDs: 1001-2000 → Partition 1
User IDs: 2001-3000 → Partition 2
```
- **Pros**: Simple, range queries efficient
- **Cons**: Hot spots, uneven distribution

#### Hash Partitioning
```
hash(key) % partition_count = partition_id
hash("user123") % 8 = 3 → Partition 3
```
- **Pros**: Even distribution, no hot spots
- **Cons**: No range queries, resharding complexity

#### Consistent Hashing
```
Hash Ring: [0 ─ Node1 ─ Node2 ─ Node3 ─ 2^32]
Key maps to first node clockwise from hash(key)
```
- **Pros**: Minimal data movement on resize
- **Cons**: Complex implementation, potential imbalance

### Rebalancing Challenges
- **Data Movement**: Minimize transferred data
- **Availability**: Maintain service during rebalancing
- **Consistency**: Ensure data integrity
- **Performance**: Minimize impact on operations

## 💻 Java Implementation (60 min)

### Consistent Hash Ring Implementation

```java
// ConsistentHashRing.java
@Component
public class ConsistentHashRing<T> {
    
    private final TreeMap<Long, T> ring;
    private final int virtualNodes;
    private final MessageDigest md5;
    
    public ConsistentHashRing(int virtualNodes) {
        this.ring = new TreeMap<>();
        this.virtualNodes = virtualNodes;
        try {
            this.md5 = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("MD5 algorithm not available", e);
        }
    }
    
    public synchronized void addNode(T node) {
        for (int i = 0; i < virtualNodes; i++) {
            String virtualNodeKey = node.toString() + ":" + i;
            long hash = hash(virtualNodeKey);
            ring.put(hash, node);
        }
    }
    
    public synchronized void removeNode(T node) {
        for (int i = 0; i < virtualNodes; i++) {
            String virtualNodeKey = node.toString() + ":" + i;
            long hash = hash(virtualNodeKey);
            ring.remove(hash);
        }
    }
    
    public T getNode(String key) {
        if (ring.isEmpty()) {
            return null;
        }
        
        long hash = hash(key);
        
        // Find the first node clockwise from the hash
        Map.Entry<Long, T> entry = ring.ceilingEntry(hash);
        if (entry == null) {
            // Wrap around to the first node
            entry = ring.firstEntry();
        }
        
        return entry.getValue();
    }
    
    public List<T> getNodes(String key, int count) {
        if (ring.isEmpty() || count <= 0) {
            return Collections.emptyList();
        }
        
        Set<T> uniqueNodes = new LinkedHashSet<>();
        long hash = hash(key);
        
        // Get nodes starting from the hash position
        NavigableMap<Long, T> tailMap = ring.tailMap(hash, true);
        for (T node : tailMap.values()) {
            uniqueNodes.add(node);
            if (uniqueNodes.size() >= count) {
                break;
            }
        }
        
        // Wrap around if needed
        if (uniqueNodes.size() < count) {
            for (T node : ring.values()) {
                uniqueNodes.add(node);
                if (uniqueNodes.size() >= count) {
                    break;
                }
            }
        }
        
        return new ArrayList<>(uniqueNodes);
    }
    
    public Map<T, Double> getDistribution(List<String> keys) {
        Map<T, Integer> counts = new HashMap<>();
        
        for (String key : keys) {
            T node = getNode(key);
            counts.merge(node, 1, Integer::sum);
        }
        
        Map<T, Double> distribution = new HashMap<>();
        int totalKeys = keys.size();
        
        counts.forEach((node, count) -> 
            distribution.put(node, (double) count / totalKeys * 100));
        
        return distribution;
    }
    
    private long hash(String key) {
        synchronized (md5) {
            md5.reset();
            byte[] digest = md5.digest(key.getBytes());
            
            // Convert first 8 bytes to long
            long hash = 0;
            for (int i = 0; i < 8; i++) {
                hash = (hash << 8) | (digest[i] & 0xFF);
            }
            
            return hash;
        }
    }
    
    public int size() {
        return ring.size() / virtualNodes;
    }
    
    public Set<T> getAllNodes() {
        return new HashSet<>(ring.values());
    }
}
```

### Chat Message Partitioning Strategy

```java
// ChatPartitioningService.java
@Service
public class ChatPartitioningService {
    
    private final ConsistentHashRing<String> chatRing;
    private final MeterRegistry meterRegistry;
    private final Map<String, PartitionMetrics> partitionMetrics;
    
    public ChatPartitioningService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.chatRing = new ConsistentHashRing<>(150); // 150 virtual nodes per physical node
        this.partitionMetrics = new ConcurrentHashMap<>();
        
        // Initialize with chat servers
        initializeChatServers();
    }
    
    private void initializeChatServers() {
        // Add initial chat servers
        for (int i = 1; i <= 8; i++) {
            String serverId = "chat-server-" + i;
            chatRing.addNode(serverId);
            partitionMetrics.put(serverId, new PartitionMetrics());
        }
    }
    
    public String getPartitionForChat(String chatId) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            String partition = chatRing.getNode(chatId);
            
            // Record metrics
            PartitionMetrics metrics = partitionMetrics.get(partition);
            if (metrics != null) {
                metrics.incrementRequestCount();
            }
            
            meterRegistry.counter("chat.partition.request", "partition", partition).increment();
            
            return partition;
            
        } finally {
            sample.stop(Timer.builder("chat.partition.lookup.time")
                .description("Chat partition lookup time")
                .register(meterRegistry));
        }
    }
    
    public List<String> getReplicaPartitions(String chatId, int replicationFactor) {
        return chatRing.getNodes(chatId, replicationFactor);
    }
    
    public void addChatServer(String serverId) {
        chatRing.addNode(serverId);
        partitionMetrics.put(serverId, new PartitionMetrics());
        
        meterRegistry.counter("chat.server.added").increment();
        
        // Trigger rebalancing
        triggerRebalancing(serverId, RebalanceType.ADD);
    }
    
    public void removeChatServer(String serverId) {
        chatRing.removeNode(serverId);
        partitionMetrics.remove(serverId);
        
        meterRegistry.counter("chat.server.removed").increment();
        
        // Trigger rebalancing
        triggerRebalancing(serverId, RebalanceType.REMOVE);
    }
    
    public PartitioningStats getPartitioningStats() {
        // Generate sample chat IDs for distribution analysis
        List<String> sampleChatIds = generateSampleChatIds(10000);
        Map<String, Double> distribution = chatRing.getDistribution(sampleChatIds);
        
        double maxLoad = distribution.values().stream().mapToDouble(Double::doubleValue).max().orElse(0.0);
        double minLoad = distribution.values().stream().mapToDouble(Double::doubleValue).min().orElse(0.0);
        double avgLoad = distribution.values().stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        
        return PartitioningStats.builder()
            .totalPartitions(chatRing.size())
            .distribution(distribution)
            .maxLoad(maxLoad)
            .minLoad(minLoad)
            .avgLoad(avgLoad)
            .loadImbalance((maxLoad - minLoad) / avgLoad)
            .build();
    }
    
    private void triggerRebalancing(String serverId, RebalanceType type) {
        CompletableFuture.runAsync(() -> {
            try {
                performRebalancing(serverId, type);
            } catch (Exception e) {
                meterRegistry.counter("chat.rebalancing.error").increment();
                log.error("Rebalancing failed for server: {}", serverId, e);
            }
        });
    }
    
    private void performRebalancing(String serverId, RebalanceType type) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            // Simulate rebalancing process
            List<String> affectedChats = findAffectedChats(serverId, type);
            
            for (String chatId : affectedChats) {
                String oldPartition = type == RebalanceType.ADD ? 
                    findPreviousPartition(chatId, serverId) : serverId;
                String newPartition = getPartitionForChat(chatId);
                
                if (!oldPartition.equals(newPartition)) {
                    migrateChatData(chatId, oldPartition, newPartition);
                }
            }
            
            meterRegistry.counter("chat.rebalancing.success").increment();
            
        } finally {
            sample.stop(Timer.builder("chat.rebalancing.time")
                .description("Chat rebalancing time")
                .tag("type", type.name())
                .register(meterRegistry));
        }
    }
    
    private List<String> findAffectedChats(String serverId, RebalanceType type) {
        // In a real implementation, this would query the database
        // For simulation, generate affected chat IDs
        List<String> affectedChats = new ArrayList<>();
        
        for (int i = 0; i < 1000; i++) {
            String chatId = "chat_" + UUID.randomUUID().toString();
            if (type == RebalanceType.REMOVE) {
                // Chats that were on the removed server
                if (serverId.equals(getPartitionForChat(chatId))) {
                    affectedChats.add(chatId);
                }
            } else {
                // Chats that might move to the new server
                if (Math.random() < 0.1) { // 10% of chats affected
                    affectedChats.add(chatId);
                }
            }
        }
        
        return affectedChats;
    }
    
    private void migrateChatData(String chatId, String fromPartition, String toPartition) {
        // Simulate data migration
        try {
            Thread.sleep(10); // 10ms per chat migration
            meterRegistry.counter("chat.migration.success",
                "from", fromPartition, "to", toPartition).increment();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            meterRegistry.counter("chat.migration.error").increment();
        }
    }
    
    private List<String> generateSampleChatIds(int count) {
        List<String> chatIds = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            chatIds.add("chat_" + i);
        }
        return chatIds;
    }
    
    private enum RebalanceType {
        ADD, REMOVE
    }
}
```

### Kafka Partition Strategy for Chat Messages

```java
// ChatMessagePartitioner.java
public class ChatMessagePartitioner implements Partitioner {
    
    private final AtomicInteger counter = new AtomicInteger(0);
    
    @Override
    public int partition(String topic, Object key, byte[] keyBytes, 
                        Object value, byte[] valueBytes, Cluster cluster) {
        
        List<PartitionInfo> partitions = cluster.partitionsForTopic(topic);
        int numPartitions = partitions.size();
        
        if (key == null) {
            // Round-robin for null keys
            return counter.getAndIncrement() % numPartitions;
        }
        
        String keyStr = key.toString();
        
        // Extract chat ID from message key (format: "chatId:messageId")
        String chatId = extractChatId(keyStr);
        
        if (chatId != null) {
            // Partition by chat ID to ensure message ordering per chat
            return Math.abs(chatId.hashCode()) % numPartitions;
        }
        
        // Fallback to default hash partitioning
        return Math.abs(keyStr.hashCode()) % numPartitions;
    }
    
    private String extractChatId(String messageKey) {
        int colonIndex = messageKey.indexOf(':');
        if (colonIndex > 0) {
            return messageKey.substring(0, colonIndex);
        }
        return null;
    }
    
    @Override
    public void close() {
        // No resources to clean up
    }
    
    @Override
    public void configure(Map<String, ?> configs) {
        // No configuration needed
    }
}
```

### Dynamic Partition Rebalancing

```java
// DynamicPartitionRebalancer.java
@Service
public class DynamicPartitionRebalancer {
    
    private final ChatPartitioningService partitioningService;
    private final MeterRegistry meterRegistry;
    private final ScheduledExecutorService scheduler;
    
    public DynamicPartitionRebalancer(ChatPartitioningService partitioningService,
                                    MeterRegistry meterRegistry) {
        this.partitioningService = partitioningService;
        this.meterRegistry = meterRegistry;
        this.scheduler = Executors.newSingleThreadScheduledExecutor();
        
        startMonitoring();
    }
    
    private void startMonitoring() {
        scheduler.scheduleAtFixedRate(this::checkAndRebalance, 30, 30, TimeUnit.SECONDS);
    }
    
    private void checkAndRebalance() {
        try {
            PartitioningStats stats = partitioningService.getPartitioningStats();
            
            // Record metrics
            meterRegistry.gauge("partition.load.max", stats.getMaxLoad());
            meterRegistry.gauge("partition.load.min", stats.getMinLoad());
            meterRegistry.gauge("partition.load.imbalance", stats.getLoadImbalance());
            
            // Check if rebalancing is needed
            if (shouldRebalance(stats)) {
                triggerRebalancing(stats);
            }
            
        } catch (Exception e) {
            meterRegistry.counter("partition.monitoring.error").increment();
            log.error("Partition monitoring failed", e);
        }
    }
    
    private boolean shouldRebalance(PartitioningStats stats) {
        // Rebalance if load imbalance exceeds threshold
        double imbalanceThreshold = 0.3; // 30% imbalance
        
        if (stats.getLoadImbalance() > imbalanceThreshold) {
            return true;
        }
        
        // Rebalance if any partition is overloaded
        double overloadThreshold = 25.0; // 25% of total load
        
        return stats.getDistribution().values().stream()
            .anyMatch(load -> load > overloadThreshold);
    }
    
    private void triggerRebalancing(PartitioningStats stats) {
        meterRegistry.counter("partition.rebalancing.triggered").increment();
        
        CompletableFuture.runAsync(() -> {
            try {
                performLoadBalancing(stats);
            } catch (Exception e) {
                meterRegistry.counter("partition.rebalancing.failed").increment();
                log.error("Load balancing failed", e);
            }
        });
    }
    
    private void performLoadBalancing(PartitioningStats stats) {
        // Find overloaded and underloaded partitions
        Map<String, Double> distribution = stats.getDistribution();
        double avgLoad = stats.getAvgLoad();
        
        List<String> overloadedPartitions = distribution.entrySet().stream()
            .filter(entry -> entry.getValue() > avgLoad * 1.2) // 20% above average
            .map(Map.Entry::getKey)
            .collect(Collectors.toList());
        
        List<String> underloadedPartitions = distribution.entrySet().stream()
            .filter(entry -> entry.getValue() < avgLoad * 0.8) // 20% below average
            .map(Map.Entry::getKey)
            .collect(Collectors.toList());
        
        // Add new servers if all partitions are overloaded
        if (overloadedPartitions.size() > stats.getTotalPartitions() * 0.8) {
            addNewChatServer();
        }
        
        // Remove servers if many partitions are underloaded
        if (underloadedPartitions.size() > stats.getTotalPartitions() * 0.5 && 
            stats.getTotalPartitions() > 3) {
            removeUnderloadedServer(underloadedPartitions);
        }
    }
    
    private void addNewChatServer() {
        String newServerId = "chat-server-" + System.currentTimeMillis();
        partitioningService.addChatServer(newServerId);
        
        meterRegistry.counter("partition.server.auto.added").increment();
        log.info("Added new chat server: {}", newServerId);
    }
    
    private void removeUnderloadedServer(List<String> underloadedPartitions) {
        if (!underloadedPartitions.isEmpty()) {
            String serverToRemove = underloadedPartitions.get(0);
            partitioningService.removeChatServer(serverToRemove);
            
            meterRegistry.counter("partition.server.auto.removed").increment();
            log.info("Removed underloaded chat server: {}", serverToRemove);
        }
    }
}
```

## 🎯 Mini Task: WhatsApp Chat Partitioning

### Scenario
WhatsApp-like chat system with:
- 2 billion users
- 100 billion messages per day
- 500 million active chats
- Global distribution across 50 data centers

### Your Partitioning Strategy

Design optimal partitioning approach:

```java
// WhatsAppPartitioningStrategy.java
@Service
public class WhatsAppPartitioningStrategy {
    
    public PartitionConfig designChatPartitioning() {
        // TODO: Design partitioning strategy
        // Consider:
        // 1. Chat ID vs User ID partitioning
        // 2. Geographic partitioning
        // 3. Group chat vs 1:1 chat handling
        // 4. Message ordering requirements
        // 5. Replication strategy
        
        return PartitionConfig.builder()
            .partitioningKey("___") // chat_id, user_id, or composite?
            .partitionCount(___) // How many partitions?
            .replicationFactor(___) // How many replicas?
            .partitioningAlgorithm("___") // hash, range, or consistent hash?
            .build();
    }
    
    public RebalancingStrategy designRebalancing() {
        // TODO: Design rebalancing strategy
        // Consider:
        // 1. When to trigger rebalancing?
        // 2. How to minimize data movement?
        // 3. How to maintain availability?
        // 4. How to handle hot chats?
        
        return null;
    }
}
```

### Analysis Questions

**Partitioning Key Selection:**
- Chat ID partitioning: Pros ___, Cons ___
- User ID partitioning: Pros ___, Cons ___
- Composite key: Pros ___, Cons ___
- Your choice: ___ because ___

**Partition Count Calculation:**
- Messages per partition per day: ___
- Storage per partition: ___GB
- Processing capacity per partition: ___ messages/second
- Optimal partition count: ___

**Rebalancing Strategy:**
- Trigger conditions: ___
- Data movement minimization: ___
- Availability maintenance: ___
- Hot partition handling: ___

## 🔧 Performance Lab (30 min)

### Partitioning Performance Benchmark

```java
// PartitioningBenchmark.java
@Component
public class PartitioningBenchmark {
    
    public void benchmarkPartitioningStrategies() {
        benchmarkHashPartitioning();
        benchmarkConsistentHashing();
        benchmarkRangePartitioning();
    }
    
    private void benchmarkHashPartitioning() {
        int partitionCount = 16;
        List<String> keys = generateTestKeys(100000);
        
        long startTime = System.nanoTime();
        
        Map<Integer, Integer> distribution = new HashMap<>();
        for (String key : keys) {
            int partition = Math.abs(key.hashCode()) % partitionCount;
            distribution.merge(partition, 1, Integer::sum);
        }
        
        long endTime = System.nanoTime();
        
        double avgTime = (endTime - startTime) / (double) keys.size();
        double maxLoad = distribution.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        double minLoad = distribution.values().stream().mapToInt(Integer::intValue).min().orElse(0);
        double imbalance = (maxLoad - minLoad) / (keys.size() / (double) partitionCount);
        
        System.out.printf("Hash Partitioning: %.1f ns/key, %.1f%% imbalance%n", 
            avgTime, imbalance * 100);
    }
    
    private void benchmarkConsistentHashing() {
        ConsistentHashRing<String> ring = new ConsistentHashRing<>(150);
        
        // Add nodes
        for (int i = 0; i < 16; i++) {
            ring.addNode("node-" + i);
        }
        
        List<String> keys = generateTestKeys(100000);
        
        long startTime = System.nanoTime();
        
        Map<String, Integer> distribution = new HashMap<>();
        for (String key : keys) {
            String node = ring.getNode(key);
            distribution.merge(node, 1, Integer::sum);
        }
        
        long endTime = System.nanoTime();
        
        double avgTime = (endTime - startTime) / (double) keys.size();
        double maxLoad = distribution.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        double minLoad = distribution.values().stream().mapToInt(Integer::intValue).min().orElse(0);
        double imbalance = (maxLoad - minLoad) / (keys.size() / (double) ring.size());
        
        System.out.printf("Consistent Hashing: %.1f ns/key, %.1f%% imbalance%n", 
            avgTime, imbalance * 100);
    }
    
    private List<String> generateTestKeys(int count) {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            keys.add("chat_" + i + "_" + UUID.randomUUID().toString().substring(0, 8));
        }
        return keys;
    }
}
```

### Your Performance Results

**Hash Partitioning:**
- Lookup time: ___ns per key
- Load imbalance: ___%
- Rebalancing cost: ___% data movement
- Memory overhead: ___MB

**Consistent Hashing:**
- Lookup time: ___ns per key
- Load imbalance: ___%
- Rebalancing cost: ___% data movement
- Memory overhead: ___MB

**Range Partitioning:**
- Lookup time: ___ns per key
- Hot spot probability: ___%
- Range query efficiency: ___x faster
- Rebalancing complexity: ___

## 📚 Resources (15 min)
- [Consistent Hashing](https://en.wikipedia.org/wiki/Consistent_hashing)
- [Kafka Partitioning](https://kafka.apache.org/documentation/#intro_concepts_and_terms)
- [Cassandra Partitioning](https://cassandra.apache.org/doc/latest/architecture/dynamo.html)

## ✅ Success Criteria
- [ ] Implement consistent hash ring with virtual nodes
- [ ] Design chat message partitioning strategy
- [ ] Build dynamic rebalancing system
- [ ] Achieve <5% load imbalance across partitions
- [ ] Minimize data movement during rebalancing

**Next**: Day 21 - Realtime Chat System Project