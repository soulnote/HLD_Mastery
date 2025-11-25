# Day 12: Big Compute Architecture

## 🎯 Learning Goal
Master batch processing, implement MapReduce patterns, and build fraud detection pipelines for large-scale data processing.

## 📖 Theory (30 min)

### Batch Processing Fundamentals
- **Large Dataset Processing**: Process data that doesn't fit in memory
- **Fault Tolerance**: Handle failures gracefully with checkpoints
- **Scalability**: Distribute work across multiple machines
- **Resource Optimization**: Maximize CPU and I/O utilization

### MapReduce Pattern
```
Input Data → Map Phase → Shuffle & Sort → Reduce Phase → Output
     ↓           ↓            ↓             ↓          ↓
  Split into   Transform    Group by      Aggregate   Final
   Chunks      Records       Key         Results    Result
```

### Batch vs Stream Processing
| Batch Processing | Stream Processing |
|------------------|-------------------|
| High latency (minutes/hours) | Low latency (milliseconds) |
| High throughput | Lower throughput |
| Complete data view | Partial data view |
| Complex analytics | Simple transformations |

## 💻 Java Implementation (60 min)

### Spring Batch Fraud Detection Pipeline

```java
// FraudDetectionBatchConfig.java
@Configuration
@EnableBatchProcessing
public class FraudDetectionBatchConfig {
    
    @Bean
    public Job fraudDetectionJob(JobRepository jobRepository, Step processTransactionsStep) {
        return new JobBuilder("fraudDetectionJob", jobRepository)
            .incrementer(new RunIdIncrementer())
            .start(processTransactionsStep)
            .build();
    }
    
    @Bean
    public Step processTransactionsStep(JobRepository jobRepository, 
                                       PlatformTransactionManager transactionManager,
                                       ItemReader<Transaction> reader,
                                       ItemProcessor<Transaction, FraudResult> processor,
                                       ItemWriter<FraudResult> writer) {
        return new StepBuilder("processTransactionsStep", jobRepository)
            .<Transaction, FraudResult>chunk(1000, transactionManager)
            .reader(reader)
            .processor(processor)
            .writer(writer)
            .taskExecutor(taskExecutor())
            .throttleLimit(10) // 10 concurrent threads
            .build();
    }
    
    @Bean
    public TaskExecutor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(10);
        executor.setMaxPoolSize(20);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("fraud-batch-");
        executor.initialize();
        return executor;
    }
}
```

### Transaction Reader for Large Datasets

```java
// TransactionItemReader.java
@Component
public class TransactionItemReader implements ItemReader<Transaction> {
    
    private final JdbcTemplate jdbcTemplate;
    private final AtomicLong currentOffset = new AtomicLong(0);
    private final int batchSize = 1000;
    private List<Transaction> currentBatch = new ArrayList<>();
    private int currentIndex = 0;
    
    public TransactionItemReader(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }
    
    @Override
    public Transaction read() throws Exception {
        if (currentIndex >= currentBatch.size()) {
            loadNextBatch();
            currentIndex = 0;
        }
        
        if (currentBatch.isEmpty()) {
            return null; // End of data
        }
        
        return currentBatch.get(currentIndex++);
    }
    
    private void loadNextBatch() {
        long offset = currentOffset.getAndAdd(batchSize);
        
        String sql = """
            SELECT id, user_id, amount, merchant_id, timestamp, location
            FROM transactions 
            WHERE timestamp >= ? AND timestamp < ?
            ORDER BY timestamp
            LIMIT ? OFFSET ?
            """;
        
        LocalDateTime startTime = LocalDateTime.now().minusDays(1);
        LocalDateTime endTime = LocalDateTime.now();
        
        currentBatch = jdbcTemplate.query(sql, 
            new Object[]{startTime, endTime, batchSize, offset},
            (rs, rowNum) -> Transaction.builder()
                .id(rs.getLong("id"))
                .userId(rs.getLong("user_id"))
                .amount(rs.getBigDecimal("amount"))
                .merchantId(rs.getLong("merchant_id"))
                .timestamp(rs.getTimestamp("timestamp").toLocalDateTime())
                .location(rs.getString("location"))
                .build()
        );
    }
}
```

### Fraud Detection Processor

```java
// FraudDetectionProcessor.java
@Component
public class FraudDetectionProcessor implements ItemProcessor<Transaction, FraudResult> {
    
    private final FraudRuleEngine ruleEngine;
    private final MLModelService mlModelService;
    private final RedisTemplate<String, Object> redisTemplate;
    
    public FraudDetectionProcessor(FraudRuleEngine ruleEngine, 
                                  MLModelService mlModelService,
                                  RedisTemplate<String, Object> redisTemplate) {
        this.ruleEngine = ruleEngine;
        this.mlModelService = mlModelService;
        this.redisTemplate = redisTemplate;
    }
    
    @Override
    public FraudResult process(Transaction transaction) throws Exception {
        // Apply rule-based checks
        List<RuleViolation> ruleViolations = ruleEngine.checkRules(transaction);
        
        // Get user transaction history from cache
        UserTransactionHistory history = getUserHistory(transaction.getUserId());
        
        // Calculate fraud features
        FraudFeatures features = calculateFeatures(transaction, history);
        
        // ML model prediction
        double fraudScore = mlModelService.predictFraudScore(features);
        
        // Determine final decision
        FraudDecision decision = makeFraudDecision(ruleViolations, fraudScore);
        
        // Update user history cache
        updateUserHistory(transaction);
        
        return FraudResult.builder()
            .transactionId(transaction.getId())
            .fraudScore(fraudScore)
            .decision(decision)
            .ruleViolations(ruleViolations)
            .features(features)
            .processedAt(LocalDateTime.now())
            .build();
    }
    
    private FraudFeatures calculateFeatures(Transaction transaction, UserTransactionHistory history) {
        return FraudFeatures.builder()
            .transactionAmount(transaction.getAmount())
            .avgTransactionAmount(history.getAverageAmount())
            .transactionCount24h(history.getTransactionCount24h())
            .uniqueMerchants24h(history.getUniqueMerchants24h())
            .locationDistance(calculateLocationDistance(transaction, history))
            .timeOfDay(transaction.getTimestamp().getHour())
            .dayOfWeek(transaction.getTimestamp().getDayOfWeek().getValue())
            .build();
    }
    
    private UserTransactionHistory getUserHistory(Long userId) {
        String cacheKey = "user_history:" + userId;
        UserTransactionHistory history = (UserTransactionHistory) redisTemplate.opsForValue().get(cacheKey);
        
        if (history == null) {
            // Load from database if not in cache
            history = loadUserHistoryFromDB(userId);
            redisTemplate.opsForValue().set(cacheKey, history, Duration.ofHours(1));
        }
        
        return history;
    }
}
```

### MapReduce-style Parallel Processing

```java
// ParallelFraudProcessor.java
@Service
public class ParallelFraudProcessor {
    
    private final ForkJoinPool forkJoinPool;
    
    public ParallelFraudProcessor() {
        this.forkJoinPool = new ForkJoinPool(
            Runtime.getRuntime().availableProcessors() * 2
        );
    }
    
    public List<FraudResult> processTransactionsParallel(List<Transaction> transactions) {
        return forkJoinPool.submit(new FraudProcessingTask(transactions, 0, transactions.size())).join();
    }
    
    private class FraudProcessingTask extends RecursiveTask<List<FraudResult>> {
        private final List<Transaction> transactions;
        private final int start;
        private final int end;
        private static final int THRESHOLD = 100; // Process 100 transactions per task
        
        public FraudProcessingTask(List<Transaction> transactions, int start, int end) {
            this.transactions = transactions;
            this.start = start;
            this.end = end;
        }
        
        @Override
        protected List<FraudResult> compute() {
            if (end - start <= THRESHOLD) {
                // Process directly
                return processTransactionsBatch(transactions.subList(start, end));
            } else {
                // Split into subtasks
                int mid = (start + end) / 2;
                
                FraudProcessingTask leftTask = new FraudProcessingTask(transactions, start, mid);
                FraudProcessingTask rightTask = new FraudProcessingTask(transactions, mid, end);
                
                // Fork subtasks
                leftTask.fork();
                List<FraudResult> rightResult = rightTask.compute();
                List<FraudResult> leftResult = leftTask.join();
                
                // Combine results
                List<FraudResult> combined = new ArrayList<>(leftResult);
                combined.addAll(rightResult);
                return combined;
            }
        }
        
        private List<FraudResult> processTransactionsBatch(List<Transaction> batch) {
            return batch.stream()
                .map(this::processSingleTransaction)
                .collect(Collectors.toList());
        }
        
        private FraudResult processSingleTransaction(Transaction transaction) {
            // Simulate fraud detection processing
            simulateWork(10); // 10ms per transaction
            
            double fraudScore = Math.random();
            FraudDecision decision = fraudScore > 0.8 ? FraudDecision.FRAUD : FraudDecision.LEGITIMATE;
            
            return FraudResult.builder()
                .transactionId(transaction.getId())
                .fraudScore(fraudScore)
                .decision(decision)
                .processedAt(LocalDateTime.now())
                .build();
        }
    }
}
```

### Batch Job Monitoring and Metrics

```java
// BatchJobMetrics.java
@Component
public class BatchJobMetrics implements JobExecutionListener, StepExecutionListener {
    
    private final MeterRegistry meterRegistry;
    private Timer.Sample jobTimer;
    
    public BatchJobMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }
    
    @Override
    public void beforeJob(JobExecution jobExecution) {
        jobTimer = Timer.start(meterRegistry);
        meterRegistry.counter("batch.job.started", "job", jobExecution.getJobInstance().getJobName()).increment();
    }
    
    @Override
    public void afterJob(JobExecution jobExecution) {
        jobTimer.stop(Timer.builder("batch.job.duration")
            .description("Batch job execution time")
            .tag("job", jobExecution.getJobInstance().getJobName())
            .tag("status", jobExecution.getStatus().toString())
            .register(meterRegistry));
        
        // Record job metrics
        meterRegistry.counter("batch.job.completed", 
            "job", jobExecution.getJobInstance().getJobName(),
            "status", jobExecution.getStatus().toString()).increment();
        
        // Record processing statistics
        jobExecution.getStepExecutions().forEach(stepExecution -> {
            meterRegistry.gauge("batch.step.read.count", stepExecution.getReadCount());
            meterRegistry.gauge("batch.step.write.count", stepExecution.getWriteCount());
            meterRegistry.gauge("batch.step.skip.count", stepExecution.getSkipCount());
        });
    }
    
    @Override
    public void beforeStep(StepExecution stepExecution) {
        meterRegistry.counter("batch.step.started", "step", stepExecution.getStepName()).increment();
    }
    
    @Override
    public ExitStatus afterStep(StepExecution stepExecution) {
        meterRegistry.counter("batch.step.completed",
            "step", stepExecution.getStepName(),
            "status", stepExecution.getStatus().toString()).increment();
        
        return null;
    }
}
```

## 🎯 Mini Task: Fraud Detection Pipeline

### Scenario
Process 10 million transactions daily for fraud detection:
- Transaction volume: 10M/day = 115 transactions/second
- Processing time per transaction: 50ms
- Fraud detection accuracy: >95%
- Processing window: 4 hours (batch processing)

### Your Implementation

Design the batch processing pipeline:

```java
// FraudBatchProcessor.java
@Service
public class FraudBatchProcessor {
    
    public BatchProcessingResult processDailyTransactions(LocalDate date) {
        // TODO: Implement batch processing pipeline
        // 1. Read transactions from database in chunks
        // 2. Apply fraud detection rules and ML models
        // 3. Write results to fraud alerts table
        // 4. Generate daily fraud report
        // 5. Update user risk scores
        
        return null;
    }
    
    public void optimizeProcessingPerformance() {
        // TODO: Implement performance optimizations
        // 1. Parallel processing with optimal thread count
        // 2. Database connection pooling
        // 3. Batch size optimization
        // 4. Memory management for large datasets
        // 5. Checkpoint and restart capability
    }
}
```

### Performance Analysis

Fill in your batch processing design:

**Processing Configuration:**
- Batch size: ___ transactions
- Thread pool size: ___
- Chunk size: ___
- Memory allocation: ___GB

**Performance Targets:**
- Processing rate: ___ transactions/second
- Total processing time: ___ hours
- Memory usage: < ___GB
- CPU utilization: ___%

**Fault Tolerance:**
- Checkpoint frequency: every ___ records
- Retry attempts: ___
- Error threshold: ___%

## 🔧 Performance Lab (30 min)

### Batch Processing Benchmark

```java
// BatchProcessingBenchmark.java
@Component
public class BatchProcessingBenchmark {
    
    public void benchmarkBatchProcessing() {
        // Test different configurations
        benchmarkSequentialProcessing();
        benchmarkParallelProcessing();
        benchmarkOptimizedBatching();
    }
    
    private void benchmarkSequentialProcessing() {
        List<Transaction> transactions = generateTestTransactions(10000);
        
        long startTime = System.currentTimeMillis();
        
        List<FraudResult> results = transactions.stream()
            .map(this::processTransaction)
            .collect(Collectors.toList());
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("Sequential Processing: %dms, Rate: %.1f tx/sec%n",
            endTime - startTime,
            transactions.size() / ((endTime - startTime) / 1000.0));
    }
    
    private void benchmarkParallelProcessing() {
        List<Transaction> transactions = generateTestTransactions(10000);
        
        long startTime = System.currentTimeMillis();
        
        List<FraudResult> results = transactions.parallelStream()
            .map(this::processTransaction)
            .collect(Collectors.toList());
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("Parallel Processing: %dms, Rate: %.1f tx/sec%n",
            endTime - startTime,
            transactions.size() / ((endTime - startTime) / 1000.0));
    }
    
    private void benchmarkOptimizedBatching() {
        List<Transaction> transactions = generateTestTransactions(10000);
        int batchSize = 1000;
        
        long startTime = System.currentTimeMillis();
        
        List<FraudResult> allResults = new ArrayList<>();
        
        for (int i = 0; i < transactions.size(); i += batchSize) {
            int end = Math.min(i + batchSize, transactions.size());
            List<Transaction> batch = transactions.subList(i, end);
            
            List<FraudResult> batchResults = processBatch(batch);
            allResults.addAll(batchResults);
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("Optimized Batching: %dms, Rate: %.1f tx/sec%n",
            endTime - startTime,
            transactions.size() / ((endTime - startTime) / 1000.0));
    }
    
    private FraudResult processTransaction(Transaction transaction) {
        // Simulate fraud detection processing
        simulateWork(50); // 50ms processing time
        
        return FraudResult.builder()
            .transactionId(transaction.getId())
            .fraudScore(Math.random())
            .decision(Math.random() > 0.95 ? FraudDecision.FRAUD : FraudDecision.LEGITIMATE)
            .build();
    }
    
    private List<FraudResult> processBatch(List<Transaction> batch) {
        return batch.parallelStream()
            .map(this::processTransaction)
            .collect(Collectors.toList());
    }
}
```

### Your Benchmark Results

**Sequential Processing:**
- Processing time: ___ms
- Throughput: ___ transactions/second
- CPU utilization: ___%
- Memory usage: ___MB

**Parallel Processing:**
- Processing time: ___ms
- Throughput: ___ transactions/second
- Speedup factor: ___x
- Thread utilization: ___%

**Optimized Batching:**
- Processing time: ___ms
- Throughput: ___ transactions/second
- Optimal batch size: ___
- Memory efficiency: ___%

## 📚 Resources (15 min)
- [Spring Batch Documentation](https://docs.spring.io/spring-batch/docs/current/reference/html/)
- [MapReduce Programming Model](https://research.google/pubs/pub62/)
- [Fraud Detection Techniques](https://www.sciencedirect.com/topics/computer-science/fraud-detection)

## ✅ Success Criteria
- [ ] Implement Spring Batch job for large dataset processing
- [ ] Apply MapReduce pattern with Fork/Join framework
- [ ] Process 10M+ records efficiently
- [ ] Implement fault tolerance with checkpoints
- [ ] Monitor batch job performance and metrics

**Next**: Day 13 - Data Store Internals (Part 1)