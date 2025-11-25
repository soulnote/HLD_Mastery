# Day 19: Fast Data Delivery

## 🎯 Learning Goal
Master batching strategies, compression techniques, and optimize Kafka throughput for high-performance data delivery.

## 📖 Theory (30 min)

### Batching Benefits
- **Throughput**: Process multiple items together
- **Efficiency**: Reduce per-item overhead
- **Network**: Fewer round trips
- **Disk I/O**: Sequential writes vs random

### Compression Trade-offs
| Algorithm | Compression Ratio | CPU Usage | Speed |
|-----------|------------------|-----------|-------|
| **None** | 1:1 | Very Low | Fastest |
| **Snappy** | 2-3:1 | Low | Fast |
| **LZ4** | 2-3:1 | Low | Very Fast |
| **Gzip** | 3-5:1 | Medium | Medium |
| **Zstd** | 3-6:1 | Medium | Fast |

### Kafka Batching Parameters
- **batch.size**: Bytes to batch before sending
- **linger.ms**: Time to wait for batch to fill
- **compression.type**: Algorithm for batch compression
- **buffer.memory**: Total memory for batching

## 💻 Java Implementation (60 min)

### High-Throughput Kafka Producer

```java
// HighThroughputKafkaProducer.java
@Service
public class HighThroughputKafkaProducer {
    
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final MeterRegistry meterRegistry;
    private final BatchAccumulator batchAccumulator;
    
    public HighThroughputKafkaProducer(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.kafkaTemplate = createOptimizedKafkaTemplate();
        this.batchAccumulator = new BatchAccumulator();
        
        startBatchProcessor();
    }
    
    private KafkaTemplate<String, Object> createOptimizedKafkaTemplate() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        
        // Batching optimization
        props.put(ProducerConfig.BATCH_SIZE_CONFIG, 65536); // 64KB batches
        props.put(ProducerConfig.LINGER_MS_CONFIG, 10); // Wait 10ms for batch
        props.put(ProducerConfig.BUFFER_MEMORY_CONFIG, 67108864); // 64MB buffer
        
        // Compression
        props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "snappy");
        
        // Throughput optimization
        props.put(ProducerConfig.ACKS_CONFIG, "1"); // Leader acknowledgment only
        props.put(ProducerConfig.RETRIES_CONFIG, 3);
        props.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 5);
        
        ProducerFactory<String, Object> factory = new DefaultKafkaProducerFactory<>(props);
        return new KafkaTemplate<>(factory);
    }
    
    public void sendHighThroughput(String topic, String key, Object message) {
        batchAccumulator.add(new BatchMessage(topic, key, message));
    }
    
    public CompletableFuture<List<SendResult<String, Object>>> sendBatch(String topic, 
                                                                        List<BatchMessage> messages) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        List<CompletableFuture<SendResult<String, Object>>> futures = messages.stream()
            .map(msg -> kafkaTemplate.send(msg.getTopic(), msg.getKey(), msg.getMessage()))
            .collect(Collectors.toList());
        
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
            .thenApply(v -> futures.stream()
                .map(CompletableFuture::join)
                .collect(Collectors.toList()))
            .whenComplete((results, throwable) -> {
                sample.stop(Timer.builder("kafka.batch.send.time")
                    .description("Batch send time")
                    .tag("topic", topic)
                    .tag("size", String.valueOf(messages.size()))
                    .register(meterRegistry));
                
                if (throwable == null) {
                    meterRegistry.counter("kafka.batch.success",
                        "topic", topic).increment();
                    meterRegistry.counter("kafka.messages.sent",
                        "topic", topic).increment(messages.size());
                } else {
                    meterRegistry.counter("kafka.batch.error",
                        "topic", topic).increment();
                }
            });
    }
    
    private void startBatchProcessor() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleAtFixedRate(this::processBatches, 0, 5, TimeUnit.MILLISECONDS);
    }
    
    private void processBatches() {
        Map<String, List<BatchMessage>> batches = batchAccumulator.getBatches();
        
        batches.forEach((topic, messages) -> {
            if (!messages.isEmpty()) {
                sendBatch(topic, messages);
            }
        });
    }
}
```

### Batch Accumulator with Smart Batching

```java
// BatchAccumulator.java
@Component
public class BatchAccumulator {
    
    private final Map<String, List<BatchMessage>> topicBatches;
    private final Map<String, Long> lastBatchTime;
    private final int maxBatchSize;
    private final Duration maxBatchAge;
    private final ReentrantLock lock;
    
    public BatchAccumulator() {
        this.topicBatches = new ConcurrentHashMap<>();
        this.lastBatchTime = new ConcurrentHashMap<>();
        this.maxBatchSize = 1000;
        this.maxBatchAge = Duration.ofMillis(10);
        this.lock = new ReentrantLock();
    }
    
    public void add(BatchMessage message) {
        lock.lock();
        try {
            String topic = message.getTopic();
            List<BatchMessage> batch = topicBatches.computeIfAbsent(topic, k -> new ArrayList<>());
            
            batch.add(message);
            
            // Update last batch time if this is the first message
            if (batch.size() == 1) {
                lastBatchTime.put(topic, System.currentTimeMillis());
            }
            
        } finally {
            lock.unlock();
        }
    }
    
    public Map<String, List<BatchMessage>> getBatches() {
        Map<String, List<BatchMessage>> readyBatches = new HashMap<>();
        long currentTime = System.currentTimeMillis();
        
        lock.lock();
        try {
            Iterator<Map.Entry<String, List<BatchMessage>>> iterator = 
                topicBatches.entrySet().iterator();
            
            while (iterator.hasNext()) {
                Map.Entry<String, List<BatchMessage>> entry = iterator.next();
                String topic = entry.getKey();
                List<BatchMessage> batch = entry.getValue();
                
                if (shouldFlushBatch(topic, batch, currentTime)) {
                    readyBatches.put(topic, new ArrayList<>(batch));
                    iterator.remove();
                    lastBatchTime.remove(topic);
                }
            }
            
        } finally {
            lock.unlock();
        }
        
        return readyBatches;
    }
    
    private boolean shouldFlushBatch(String topic, List<BatchMessage> batch, long currentTime) {
        if (batch.isEmpty()) {
            return false;
        }
        
        // Flush if batch is full
        if (batch.size() >= maxBatchSize) {
            return true;
        }
        
        // Flush if batch is old
        Long batchStartTime = lastBatchTime.get(topic);
        if (batchStartTime != null && 
            currentTime - batchStartTime >= maxBatchAge.toMillis()) {
            return true;
        }
        
        return false;
    }
}
```

### Compression Benchmark Service

```java
// CompressionBenchmarkService.java
@Service
public class CompressionBenchmarkService {
    
    private final MeterRegistry meterRegistry;
    
    public CompressionBenchmarkService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }
    
    public CompressionResult benchmarkCompression(byte[] data, String algorithm) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            byte[] compressed = compress(data, algorithm);
            byte[] decompressed = decompress(compressed, algorithm);
            
            // Verify data integrity
            if (!Arrays.equals(data, decompressed)) {
                throw new RuntimeException("Compression/decompression failed - data mismatch");
            }
            
            double compressionRatio = (double) data.length / compressed.length;
            
            CompressionResult result = CompressionResult.builder()
                .algorithm(algorithm)
                .originalSize(data.length)
                .compressedSize(compressed.length)
                .compressionRatio(compressionRatio)
                .compressionTime(sample.stop(Timer.builder("compression.time")
                    .tag("algorithm", algorithm)
                    .register(meterRegistry)))
                .build();
            
            meterRegistry.gauge("compression.ratio", Tags.of("algorithm", algorithm), compressionRatio);
            
            return result;
            
        } catch (Exception e) {
            meterRegistry.counter("compression.error", "algorithm", algorithm).increment();
            throw new CompressionException("Compression failed", e);
        }
    }
    
    private byte[] compress(byte[] data, String algorithm) throws IOException {
        return switch (algorithm.toLowerCase()) {
            case "gzip" -> compressGzip(data);
            case "snappy" -> compressSnappy(data);
            case "lz4" -> compressLZ4(data);
            case "zstd" -> compressZstd(data);
            default -> throw new IllegalArgumentException("Unsupported algorithm: " + algorithm);
        };
    }
    
    private byte[] decompress(byte[] data, String algorithm) throws IOException {
        return switch (algorithm.toLowerCase()) {
            case "gzip" -> decompressGzip(data);
            case "snappy" -> decompressSnappy(data);
            case "lz4" -> decompressLZ4(data);
            case "zstd" -> decompressZstd(data);
            default -> throw new IllegalArgumentException("Unsupported algorithm: " + algorithm);
        };
    }
    
    private byte[] compressGzip(byte[] data) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzipOut = new GZIPOutputStream(baos)) {
            gzipOut.write(data);
        }
        return baos.toByteArray();
    }
    
    private byte[] decompressGzip(byte[] data) throws IOException {
        ByteArrayInputStream bais = new ByteArrayInputStream(data);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        
        try (GZIPInputStream gzipIn = new GZIPInputStream(bais)) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = gzipIn.read(buffer)) != -1) {
                baos.write(buffer, 0, len);
            }
        }
        
        return baos.toByteArray();
    }
    
    private byte[] compressSnappy(byte[] data) throws IOException {
        return Snappy.compress(data);
    }
    
    private byte[] decompressSnappy(byte[] data) throws IOException {
        return Snappy.uncompress(data);
    }
}
```

### Adaptive Batching Strategy

```java
// AdaptiveBatchingService.java
@Service
public class AdaptiveBatchingService {
    
    private final Map<String, BatchingMetrics> topicMetrics;
    private final MeterRegistry meterRegistry;
    
    public AdaptiveBatchingService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.topicMetrics = new ConcurrentHashMap<>();
    }
    
    public BatchingConfig getOptimalBatchingConfig(String topic) {
        BatchingMetrics metrics = topicMetrics.computeIfAbsent(topic, 
            k -> new BatchingMetrics());
        
        // Analyze recent performance
        double avgThroughput = metrics.getAverageThroughput();
        double avgLatency = metrics.getAverageLatency();
        double errorRate = metrics.getErrorRate();
        
        // Adjust batch size based on performance
        int optimalBatchSize = calculateOptimalBatchSize(avgThroughput, avgLatency, errorRate);
        
        // Adjust linger time based on latency requirements
        int optimalLingerMs = calculateOptimalLingerTime(avgLatency, errorRate);
        
        // Choose compression based on data characteristics
        String optimalCompression = chooseOptimalCompression(topic, metrics);
        
        BatchingConfig config = BatchingConfig.builder()
            .batchSize(optimalBatchSize)
            .lingerMs(optimalLingerMs)
            .compressionType(optimalCompression)
            .bufferMemory(calculateBufferMemory(optimalBatchSize))
            .build();
        
        meterRegistry.gauge("batching.optimal.batch.size", Tags.of("topic", topic), optimalBatchSize);
        meterRegistry.gauge("batching.optimal.linger.ms", Tags.of("topic", topic), optimalLingerMs);
        
        return config;
    }
    
    public void recordBatchMetrics(String topic, int batchSize, long latencyMs, 
                                  boolean success, double compressionRatio) {
        BatchingMetrics metrics = topicMetrics.get(topic);
        if (metrics != null) {
            metrics.recordBatch(batchSize, latencyMs, success, compressionRatio);
        }
    }
    
    private int calculateOptimalBatchSize(double throughput, double latency, double errorRate) {
        int baseBatchSize = 1000;
        
        // Increase batch size for high throughput scenarios
        if (throughput > 10000) {
            baseBatchSize *= 2;
        }
        
        // Decrease batch size if latency is high
        if (latency > 100) {
            baseBatchSize /= 2;
        }
        
        // Decrease batch size if error rate is high
        if (errorRate > 0.05) {
            baseBatchSize = (int) (baseBatchSize * 0.8);
        }
        
        return Math.max(100, Math.min(baseBatchSize, 10000));
    }
    
    private int calculateOptimalLingerTime(double latency, double errorRate) {
        int baseLingerMs = 10;
        
        // Reduce linger time for low latency requirements
        if (latency < 50) {
            baseLingerMs = 5;
        }
        
        // Increase linger time for better batching if errors are low
        if (errorRate < 0.01) {
            baseLingerMs = 20;
        }
        
        return Math.max(1, Math.min(baseLingerMs, 100));
    }
    
    private String chooseOptimalCompression(String topic, BatchingMetrics metrics) {
        double avgCompressionRatio = metrics.getAverageCompressionRatio();
        double avgThroughput = metrics.getAverageThroughput();
        
        // High throughput with good compression - use snappy
        if (avgThroughput > 5000 && avgCompressionRatio > 2.0) {
            return "snappy";
        }
        
        // Low throughput but need good compression - use gzip
        if (avgThroughput < 1000 && avgCompressionRatio > 3.0) {
            return "gzip";
        }
        
        // Default to LZ4 for balanced performance
        return "lz4";
    }
    
    private long calculateBufferMemory(int batchSize) {
        // Allocate buffer memory based on batch size
        return Math.max(33554432L, batchSize * 100L); // Min 32MB
    }
}
```

## 🎯 Mini Task: Optimize Kafka Throughput

### Scenario
High-frequency trading system generating 1M market data updates per second:
- Message size: 200 bytes average
- Latency requirement: P99 < 10ms
- Throughput requirement: >1M messages/second
- Data loss tolerance: <0.001%

### Your Optimization Strategy

Configure optimal Kafka settings:

```java
// TradingDataProducerConfig.java
@Configuration
public class TradingDataProducerConfig {
    
    @Bean
    public ProducerFactory<String, MarketData> tradingProducerFactory() {
        Map<String, Object> props = new HashMap<>();
        
        // TODO: Configure for maximum throughput
        props.put(ProducerConfig.BATCH_SIZE_CONFIG, ___); // bytes
        props.put(ProducerConfig.LINGER_MS_CONFIG, ___); // milliseconds
        props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "___"); // algorithm
        props.put(ProducerConfig.BUFFER_MEMORY_CONFIG, ___); // bytes
        props.put(ProducerConfig.ACKS_CONFIG, "___"); // reliability level
        
        return new DefaultKafkaProducerFactory<>(props);
    }
}
```

### Performance Analysis

Calculate optimal settings:

**Batching Configuration:**
- Batch size: ___KB (balance latency vs throughput)
- Linger time: ___ms (wait for batch to fill)
- Buffer memory: ___MB (total producer buffer)

**Compression Analysis:**
- Algorithm choice: ___
- Expected compression ratio: ___:1
- CPU overhead: ___% 
- Network savings: ___MB/second

**Throughput Calculation:**
- Messages per batch: ___
- Batches per second: ___
- Network bandwidth: ___Mbps
- Producer threads: ___

## 🔧 Performance Lab (30 min)

### Batching and Compression Benchmark

```java
// DataDeliveryBenchmark.java
@Component
public class DataDeliveryBenchmark {
    
    public void benchmarkDataDelivery() {
        benchmarkBatchSizes();
        benchmarkCompressionAlgorithms();
        benchmarkLingerTimes();
    }
    
    private void benchmarkBatchSizes() {
        int[] batchSizes = {100, 500, 1000, 5000, 10000};
        int messageCount = 100000;
        
        for (int batchSize : batchSizes) {
            long startTime = System.currentTimeMillis();
            
            // Simulate batched sending
            int batches = messageCount / batchSize;
            for (int i = 0; i < batches; i++) {
                simulateBatchSend(batchSize);
            }
            
            long endTime = System.currentTimeMillis();
            double throughput = messageCount / ((endTime - startTime) / 1000.0);
            
            System.out.printf("Batch Size %d: %.1f messages/sec%n", batchSize, throughput);
        }
    }
    
    private void benchmarkCompressionAlgorithms() {
        String[] algorithms = {"none", "snappy", "lz4", "gzip", "zstd"};
        byte[] testData = generateTestData(1024 * 1024); // 1MB test data
        
        for (String algorithm : algorithms) {
            if ("none".equals(algorithm)) {
                System.out.printf("No Compression: 1.0x ratio, 0ms time%n");
                continue;
            }
            
            long startTime = System.nanoTime();
            CompressionResult result = compressionService.benchmarkCompression(testData, algorithm);
            long endTime = System.nanoTime();
            
            System.out.printf("%s: %.1fx ratio, %.1fms time%n",
                algorithm.toUpperCase(),
                result.getCompressionRatio(),
                (endTime - startTime) / 1_000_000.0);
        }
    }
    
    private void simulateBatchSend(int batchSize) {
        // Simulate network latency and processing time
        try {
            Thread.sleep(1 + batchSize / 1000); // 1ms base + size factor
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    
    private byte[] generateTestData(int size) {
        // Generate realistic market data
        StringBuilder sb = new StringBuilder();
        Random random = new Random();
        
        while (sb.length() < size) {
            sb.append(String.format("SYMBOL_%d,%.2f,%d,%d%n",
                random.nextInt(1000),
                random.nextDouble() * 1000,
                System.currentTimeMillis(),
                random.nextInt(10000)));
        }
        
        return sb.toString().getBytes();
    }
}
```

### Your Performance Results

**Batch Size Analysis:**
- Optimal batch size: ___
- Throughput at optimal size: ___ messages/second
- Latency impact: ___ms increase
- Memory usage: ___MB

**Compression Comparison:**
- Best algorithm for throughput: ___
- Best algorithm for compression: ___
- CPU overhead ranking: ___
- Network savings: ___%

**Overall Optimization:**
- Baseline throughput: ___ messages/second
- Optimized throughput: ___ messages/second
- Performance improvement: ___x
- Resource efficiency gain: ___%

## 📚 Resources (15 min)
- [Kafka Performance Tuning](https://kafka.apache.org/documentation/#producerconfigs)
- [Compression Algorithms Comparison](https://github.com/lz4/lz4)
- [Batching Best Practices](https://www.confluent.io/blog/configure-kafka-to-minimize-latency/)

## ✅ Success Criteria
- [ ] Implement smart batching with adaptive sizing
- [ ] Compare compression algorithms for different data types
- [ ] Optimize Kafka producer for maximum throughput
- [ ] Achieve >1M messages/second with <10ms latency
- [ ] Balance throughput, latency, and resource usage

**Next**: Day 20 - Scaling Data Delivery