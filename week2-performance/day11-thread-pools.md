# Day 11: Thread Pools & Worker Patterns

## 🎯 Learning Goal
Master thread pool configurations, implement producer-consumer patterns, and design worker architectures for Uber-like systems.

## 📖 Theory (30 min)

### Thread Pool Fundamentals
- **Core Pool Size**: Minimum threads always alive
- **Maximum Pool Size**: Maximum threads under load
- **Queue Capacity**: Pending tasks buffer
- **Keep Alive Time**: Idle thread timeout

### Producer-Consumer Pattern
```
Producers → Blocking Queue → Consumers
    ↓           ↓              ↓
  Generate    Buffer        Process
   Work       Tasks         Tasks
```

### Worker Architecture Types
- **Fixed Thread Pool**: Constant number of workers
- **Cached Thread Pool**: Dynamic scaling
- **Scheduled Thread Pool**: Periodic tasks
- **Work Stealing Pool**: Fork-join parallelism

## 💻 Java Implementation (60 min)

### Uber Ride Request Processing

```java
// RideRequestProcessor.java
@Service
public class RideRequestProcessor {
    
    private final ExecutorService rideMatchingPool;
    private final ExecutorService notificationPool;
    private final ExecutorService paymentPool;
    private final BlockingQueue<RideRequest> requestQueue;
    
    public RideRequestProcessor() {
        // Different pools for different workloads
        this.rideMatchingPool = Executors.newFixedThreadPool(20,
            new ThreadFactoryBuilder()
                .setNameFormat("ride-matching-%d")
                .setDaemon(false)
                .build());
        
        this.notificationPool = Executors.newCachedThreadPool(
            new ThreadFactoryBuilder()
                .setNameFormat("notification-%d")
                .setDaemon(true)
                .build());
        
        this.paymentPool = Executors.newFixedThreadPool(10,
            new ThreadFactoryBuilder()
                .setNameFormat("payment-%d")
                .setDaemon(false)
                .build());
        
        this.requestQueue = new LinkedBlockingQueue<>(10000);
        
        // Start worker threads
        startWorkers();
    }
    
    public CompletableFuture<RideResponse> processRideRequest(RideRequest request) {
        // Add to queue for processing
        if (!requestQueue.offer(request)) {
            throw new RideRequestException("System overloaded, please try again");
        }
        
        return CompletableFuture
            .supplyAsync(() -> findNearbyDrivers(request), rideMatchingPool)
            .thenCompose(drivers -> matchDriver(request, drivers))
            .thenCompose(match -> processPayment(match))
            .thenCompose(payment -> sendNotifications(payment))
            .exceptionally(this::handleError);
    }
    
    private void startWorkers() {
        // Start multiple worker threads to process queue
        for (int i = 0; i < 5; i++) {
            rideMatchingPool.submit(this::processRequestQueue);
        }
    }
    
    private void processRequestQueue() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                RideRequest request = requestQueue.take(); // Blocking
                processRideRequestInternal(request);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("Error processing ride request", e);
            }
        }
    }
    
    private List<Driver> findNearbyDrivers(RideRequest request) {
        // Simulate driver search (200ms)
        simulateWork(200);
        return driverService.findNearbyDrivers(request.getLocation(), 5.0);
    }
    
    private CompletableFuture<RideMatch> matchDriver(RideRequest request, List<Driver> drivers) {
        return CompletableFuture.supplyAsync(() -> {
            // Simulate matching algorithm (100ms)
            simulateWork(100);
            return rideMatchingService.findBestMatch(request, drivers);
        }, rideMatchingPool);
    }
    
    private CompletableFuture<PaymentResult> processPayment(RideMatch match) {
        return CompletableFuture.supplyAsync(() -> {
            // Simulate payment processing (300ms)
            simulateWork(300);
            return paymentService.processPayment(match.getPaymentInfo());
        }, paymentPool);
    }
    
    private CompletableFuture<NotificationResult> sendNotifications(PaymentResult payment) {
        return CompletableFuture.supplyAsync(() -> {
            // Send notifications in parallel
            CompletableFuture<Void> riderNotification = CompletableFuture.runAsync(
                () -> notificationService.notifyRider(payment.getRiderId()), notificationPool);
            
            CompletableFuture<Void> driverNotification = CompletableFuture.runAsync(
                () -> notificationService.notifyDriver(payment.getDriverId()), notificationPool);
            
            CompletableFuture.allOf(riderNotification, driverNotification).join();
            return new NotificationResult(true);
        }, notificationPool);
    }
}
```

### Dynamic Thread Pool Scaling

```java
// AdaptiveThreadPoolExecutor.java
public class AdaptiveThreadPoolExecutor extends ThreadPoolExecutor {
    
    private final MeterRegistry meterRegistry;
    private final AtomicLong completedTasks = new AtomicLong();
    private final AtomicLong rejectedTasks = new AtomicLong();
    
    public AdaptiveThreadPoolExecutor(int corePoolSize, int maximumPoolSize, 
                                     long keepAliveTime, TimeUnit unit,
                                     BlockingQueue<Runnable> workQueue,
                                     MeterRegistry meterRegistry) {
        super(corePoolSize, maximumPoolSize, keepAliveTime, unit, workQueue);
        this.meterRegistry = meterRegistry;
        
        // Register metrics
        registerMetrics();
        
        // Start monitoring thread
        startMonitoring();
    }
    
    @Override
    protected void afterExecute(Runnable r, Throwable t) {
        super.afterExecute(r, t);
        completedTasks.incrementAndGet();
    }
    
    @Override
    public void execute(Runnable command) {
        try {
            super.execute(command);
        } catch (RejectedExecutionException e) {
            rejectedTasks.incrementAndGet();
            throw e;
        }
    }
    
    private void registerMetrics() {
        meterRegistry.gauge("threadpool.active.threads", this, ThreadPoolExecutor::getActiveCount);
        meterRegistry.gauge("threadpool.pool.size", this, ThreadPoolExecutor::getPoolSize);
        meterRegistry.gauge("threadpool.queue.size", this, executor -> executor.getQueue().size());
        meterRegistry.gauge("threadpool.completed.tasks", completedTasks, AtomicLong::get);
        meterRegistry.gauge("threadpool.rejected.tasks", rejectedTasks, AtomicLong::get);
    }
    
    private void startMonitoring() {
        ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor();
        monitor.scheduleAtFixedRate(this::adjustPoolSize, 30, 30, TimeUnit.SECONDS);
    }
    
    private void adjustPoolSize() {
        int queueSize = getQueue().size();
        int activeThreads = getActiveCount();
        int poolSize = getPoolSize();
        
        // Scale up if queue is growing
        if (queueSize > 100 && poolSize < getMaximumPoolSize()) {
            int newSize = Math.min(poolSize + 5, getMaximumPoolSize());
            setMaximumPoolSize(newSize);
            setCorePoolSize(Math.min(newSize, getCorePoolSize() + 2));
            log.info("Scaled up thread pool to {}", newSize);
        }
        
        // Scale down if threads are idle
        if (queueSize < 10 && activeThreads < poolSize * 0.5 && poolSize > getCorePoolSize()) {
            int newSize = Math.max(poolSize - 2, getCorePoolSize());
            setMaximumPoolSize(newSize);
            log.info("Scaled down thread pool to {}", newSize);
        }
    }
}
```

### Work Stealing Pool for Parallel Processing

```java
// ParallelDataProcessor.java
@Service
public class ParallelDataProcessor {
    
    private final ForkJoinPool forkJoinPool;
    
    public ParallelDataProcessor() {
        this.forkJoinPool = new ForkJoinPool(
            Runtime.getRuntime().availableProcessors(),
            ForkJoinPool.defaultForkJoinWorkerThreadFactory,
            null,
            true // Enable work stealing
        );
    }
    
    public List<ProcessedData> processLargeDataset(List<RawData> dataset) {
        return forkJoinPool.submit(() ->
            dataset.parallelStream()
                .map(this::processDataItem)
                .collect(Collectors.toList())
        ).join();
    }
    
    public CompletableFuture<AggregatedResult> processAndAggregate(List<RawData> dataset) {
        return CompletableFuture.supplyAsync(() -> {
            // Split work into chunks
            int chunkSize = Math.max(1, dataset.size() / forkJoinPool.getParallelism());
            
            List<CompletableFuture<PartialResult>> futures = new ArrayList<>();
            
            for (int i = 0; i < dataset.size(); i += chunkSize) {
                int end = Math.min(i + chunkSize, dataset.size());
                List<RawData> chunk = dataset.subList(i, end);
                
                CompletableFuture<PartialResult> future = CompletableFuture.supplyAsync(
                    () -> processChunk(chunk), forkJoinPool);
                futures.add(future);
            }
            
            // Combine results
            return futures.stream()
                .map(CompletableFuture::join)
                .reduce(new AggregatedResult(), this::combineResults);
                
        }, forkJoinPool);
    }
    
    private ProcessedData processDataItem(RawData data) {
        // Simulate CPU-intensive processing
        simulateWork(10);
        return new ProcessedData(data.getId(), data.getValue() * 2);
    }
    
    private PartialResult processChunk(List<RawData> chunk) {
        return chunk.stream()
            .map(this::processDataItem)
            .collect(Collectors.collectingAndThen(
                Collectors.toList(),
                processed -> new PartialResult(processed.size(), 
                    processed.stream().mapToDouble(ProcessedData::getValue).sum())
            ));
    }
}
```

## 🎯 Mini Task: Uber Ride Request Handling

### Scenario
Uber receives 1000 ride requests per second during peak hours:
- Driver matching: 200ms
- Payment processing: 300ms
- Notifications: 100ms
- Success rate target: >99%

### Your Implementation

Design the optimal thread pool configuration:

```java
// UberThreadPoolConfig.java
@Configuration
public class UberThreadPoolConfig {
    
    @Bean("rideProcessingExecutor")
    public ThreadPoolTaskExecutor rideProcessingExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        
        // TODO: Configure optimal settings
        executor.setCorePoolSize(___);
        executor.setMaxPoolSize(___);
        executor.setQueueCapacity(___);
        executor.setKeepAliveSeconds(___);
        executor.setThreadNamePrefix("ride-processing-");
        
        // TODO: Configure rejection policy
        executor.setRejectedExecutionHandler(___);
        
        executor.initialize();
        return executor;
    }
    
    @Bean("notificationExecutor")  
    public ThreadPoolTaskExecutor notificationExecutor() {
        // TODO: Configure for I/O bound tasks
        return null;
    }
    
    @Bean("paymentExecutor")
    public ThreadPoolTaskExecutor paymentExecutor() {
        // TODO: Configure for critical payment processing
        return null;
    }
}
```

### Performance Analysis

Fill in your thread pool design:

**Ride Processing Pool:**
- Core threads: ___
- Max threads: ___
- Queue capacity: ___
- Keep alive: ___ seconds

**Expected Performance:**
- Throughput: ___ requests/second
- Average latency: ___ ms
- P95 latency: ___ ms
- Memory usage: ___ MB

**Scaling Strategy:**
- Scale up trigger: ___
- Scale down trigger: ___
- Max scale factor: ___x

## 🔧 Performance Lab (30 min)

### Thread Pool Performance Benchmark

```java
// ThreadPoolBenchmark.java
@Component
public class ThreadPoolBenchmark {
    
    public void benchmarkThreadPoolConfigurations() {
        // Test different configurations
        benchmarkFixedThreadPool();
        benchmarkCachedThreadPool();
        benchmarkCustomThreadPool();
        benchmarkForkJoinPool();
    }
    
    private void benchmarkFixedThreadPool() {
        ExecutorService executor = Executors.newFixedThreadPool(10);
        
        long startTime = System.currentTimeMillis();
        List<Future<String>> futures = new ArrayList<>();
        
        // Submit 1000 tasks
        for (int i = 0; i < 1000; i++) {
            futures.add(executor.submit(() -> {
                simulateWork(100); // 100ms work
                return "completed";
            }));
        }
        
        // Wait for completion
        futures.forEach(future -> {
            try {
                future.get();
            } catch (Exception e) {
                log.error("Task failed", e);
            }
        });
        
        long endTime = System.currentTimeMillis();
        System.out.printf("Fixed Thread Pool: %dms%n", endTime - startTime);
        
        executor.shutdown();
    }
    
    private void benchmarkCustomThreadPool() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
            5, 20, 60L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(100),
            new ThreadPoolExecutor.CallerRunsPolicy()
        );
        
        long startTime = System.currentTimeMillis();
        CountDownLatch latch = new CountDownLatch(1000);
        
        for (int i = 0; i < 1000; i++) {
            executor.submit(() -> {
                try {
                    simulateWork(100);
                } finally {
                    latch.countDown();
                }
            });
        }
        
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        long endTime = System.currentTimeMillis();
        System.out.printf("Custom Thread Pool: %dms%n", endTime - startTime);
        System.out.printf("Pool size: %d, Active: %d, Queue: %d%n",
            executor.getPoolSize(), executor.getActiveCount(), executor.getQueue().size());
        
        executor.shutdown();
    }
    
    private void simulateWork(int milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
```

### Your Benchmark Results

**Fixed Thread Pool (10 threads):**
- Total time: ___ms
- Throughput: ___ tasks/second
- Memory usage: ___MB

**Cached Thread Pool:**
- Total time: ___ms
- Peak threads: ___
- Memory usage: ___MB

**Custom Thread Pool:**
- Total time: ___ms
- Pool utilization: ___%
- Queue depth: ___

**Fork Join Pool:**
- Total time: ___ms
- Work stealing events: ___
- CPU utilization: ___%

## 📚 Resources (15 min)
- [Java Concurrency in Practice](https://jcip.net/)
- [ThreadPoolExecutor Documentation](https://docs.oracle.com/javase/8/docs/api/java/util/concurrent/ThreadPoolExecutor.html)
- [Fork/Join Framework Guide](https://docs.oracle.com/javase/tutorial/essential/concurrency/forkjoin.html)

## ✅ Success Criteria
- [ ] Configure optimal thread pools for different workloads
- [ ] Implement producer-consumer pattern with blocking queues
- [ ] Handle thread pool scaling and monitoring
- [ ] Achieve target throughput with minimal resource usage
- [ ] Implement proper error handling and metrics

**Next**: Day 12 - Big Compute Architecture