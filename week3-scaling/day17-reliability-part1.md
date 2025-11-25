# Day 17: Reliability (Part 1)

## 🎯 Learning Goal
Master timeouts, exponential backoff, and retry strategies to build resilient distributed systems.

## 📖 Theory (30 min)

### Reliability Fundamentals
- **Fault Tolerance**: System continues operating despite failures
- **Graceful Degradation**: Reduced functionality instead of complete failure
- **Circuit Breaker**: Prevent cascading failures
- **Bulkhead**: Isolate failures to prevent system-wide impact

### Timeout Strategies
```
Request → [Timeout: 5s] → Service → [Timeout: 3s] → Database
    ↓                          ↓                      ↓
Fail Fast              Retry Logic            Connection Pool
```

### Exponential Backoff Pattern
```
Attempt 1: Immediate
Attempt 2: 1s delay
Attempt 3: 2s delay  
Attempt 4: 4s delay
Attempt 5: 8s delay (with jitter)
```

### Retry Categories
- **Transient Failures**: Network timeouts, temporary unavailability
- **Permanent Failures**: Authentication errors, malformed requests
- **Throttling**: Rate limiting, quota exceeded

## 💻 Java Implementation (60 min)

### Resilience4j Circuit Breaker Implementation

```java
// PaymentServiceClient.java
@Service
public class PaymentServiceClient {
    
    private final RestTemplate restTemplate;
    private final CircuitBreaker circuitBreaker;
    private final Retry retry;
    private final TimeLimiter timeLimiter;
    private final MeterRegistry meterRegistry;
    
    public PaymentServiceClient(RestTemplate restTemplate, MeterRegistry meterRegistry) {
        this.restTemplate = restTemplate;
        this.meterRegistry = meterRegistry;
        
        // Configure Circuit Breaker
        this.circuitBreaker = CircuitBreaker.ofDefaults("payment-service");
        circuitBreaker.getEventPublisher()
            .onStateTransition(event -> 
                meterRegistry.counter("circuit.breaker.state.transition",
                    "from", event.getStateTransition().getFromState().name(),
                    "to", event.getStateTransition().getToState().name())
                .increment());
        
        // Configure Retry with exponential backoff
        this.retry = Retry.of("payment-service", RetryConfig.custom()
            .maxAttempts(3)
            .waitDuration(Duration.ofMillis(500))
            .intervalFunction(IntervalFunction.ofExponentialBackoff(
                Duration.ofMillis(500), 2.0, Duration.ofSeconds(10)))
            .retryOnException(this::isRetryableException)
            .build());
        
        // Configure Time Limiter
        this.timeLimiter = TimeLimiter.of("payment-service", TimeLimiterConfig.custom()
            .timeoutDuration(Duration.ofSeconds(5))
            .build());
    }
    
    public CompletableFuture<PaymentResult> processPayment(PaymentRequest request) {
        Supplier<CompletableFuture<PaymentResult>> decoratedSupplier = 
            Decorators.ofSupplier(() -> processPaymentInternal(request))
                .withCircuitBreaker(circuitBreaker)
                .withRetry(retry)
                .withTimeLimiter(timeLimiter)
                .decorate();
        
        return decoratedSupplier.get()
            .exceptionally(this::handlePaymentFailure);
    }
    
    private CompletableFuture<PaymentResult> processPaymentInternal(PaymentRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String url = "http://payment-service/api/payments";
                PaymentResult result = restTemplate.postForObject(url, request, PaymentResult.class);
                
                meterRegistry.counter("payment.success").increment();
                return result;
                
            } catch (Exception e) {
                meterRegistry.counter("payment.error", "type", e.getClass().getSimpleName()).increment();
                throw new PaymentException("Payment processing failed", e);
            }
        });
    }
    
    private boolean isRetryableException(Exception ex) {
        return ex instanceof ResourceAccessException ||  // Network timeout
               ex instanceof HttpServerErrorException ||  // 5xx errors
               (ex instanceof HttpClientErrorException && 
                ((HttpClientErrorException) ex).getStatusCode() == HttpStatus.TOO_MANY_REQUESTS);
    }
    
    private PaymentResult handlePaymentFailure(Throwable throwable) {
        if (throwable instanceof CallNotPermittedException) {
            // Circuit breaker is open
            meterRegistry.counter("payment.circuit.breaker.open").increment();
            return PaymentResult.failed("Payment service temporarily unavailable");
        } else if (throwable instanceof TimeoutException) {
            // Request timeout
            meterRegistry.counter("payment.timeout").increment();
            return PaymentResult.failed("Payment processing timeout");
        } else {
            // Other failures
            meterRegistry.counter("payment.failure").increment();
            return PaymentResult.failed("Payment processing failed: " + throwable.getMessage());
        }
    }
}
```

### Custom Retry Implementation with Jitter

```java
// RetryableService.java
@Service
public class RetryableService {
    
    private final Random random = new Random();
    private final MeterRegistry meterRegistry;
    
    public RetryableService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }
    
    public <T> T executeWithRetry(String operationName, Supplier<T> operation, RetryPolicy policy) {
        int attempt = 0;
        Exception lastException = null;
        
        while (attempt < policy.getMaxAttempts()) {
            attempt++;
            
            try {
                T result = operation.get();
                
                if (attempt > 1) {
                    meterRegistry.counter("retry.success", 
                        "operation", operationName,
                        "attempt", String.valueOf(attempt)).increment();
                }
                
                return result;
                
            } catch (Exception e) {
                lastException = e;
                
                meterRegistry.counter("retry.attempt",
                    "operation", operationName,
                    "attempt", String.valueOf(attempt),
                    "exception", e.getClass().getSimpleName()).increment();
                
                if (attempt >= policy.getMaxAttempts() || !policy.shouldRetry(e)) {
                    break;
                }
                
                // Calculate delay with exponential backoff and jitter
                long delay = calculateDelay(attempt, policy);
                
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Retry interrupted", ie);
                }
            }
        }
        
        meterRegistry.counter("retry.exhausted", "operation", operationName).increment();
        throw new RetryExhaustedException("Retry attempts exhausted for " + operationName, lastException);
    }
    
    private long calculateDelay(int attempt, RetryPolicy policy) {
        long baseDelay = policy.getBaseDelay().toMillis();
        long exponentialDelay = (long) (baseDelay * Math.pow(policy.getMultiplier(), attempt - 1));
        
        // Cap at maximum delay
        long cappedDelay = Math.min(exponentialDelay, policy.getMaxDelay().toMillis());
        
        // Add jitter to prevent thundering herd
        if (policy.isJitterEnabled()) {
            double jitterFactor = 0.1; // 10% jitter
            long jitter = (long) (cappedDelay * jitterFactor * random.nextDouble());
            cappedDelay += jitter;
        }
        
        return cappedDelay;
    }
    
    public static class RetryPolicy {
        private final int maxAttempts;
        private final Duration baseDelay;
        private final Duration maxDelay;
        private final double multiplier;
        private final boolean jitterEnabled;
        private final Predicate<Exception> retryPredicate;
        
        public RetryPolicy(int maxAttempts, Duration baseDelay, Duration maxDelay, 
                          double multiplier, boolean jitterEnabled, 
                          Predicate<Exception> retryPredicate) {
            this.maxAttempts = maxAttempts;
            this.baseDelay = baseDelay;
            this.maxDelay = maxDelay;
            this.multiplier = multiplier;
            this.jitterEnabled = jitterEnabled;
            this.retryPredicate = retryPredicate;
        }
        
        public boolean shouldRetry(Exception e) {
            return retryPredicate.test(e);
        }
        
        // Getters
        public int getMaxAttempts() { return maxAttempts; }
        public Duration getBaseDelay() { return baseDelay; }
        public Duration getMaxDelay() { return maxDelay; }
        public double getMultiplier() { return multiplier; }
        public boolean isJitterEnabled() { return jitterEnabled; }
    }
}
```

### Timeout Management System

```java
// TimeoutManager.java
@Component
public class TimeoutManager {
    
    private final ScheduledExecutorService timeoutExecutor;
    private final Map<String, TimeoutContext> activeTimeouts;
    
    public TimeoutManager() {
        this.timeoutExecutor = Executors.newScheduledThreadPool(10);
        this.activeTimeouts = new ConcurrentHashMap<>();
    }
    
    public <T> CompletableFuture<T> withTimeout(String operationId, 
                                               CompletableFuture<T> operation, 
                                               Duration timeout) {
        CompletableFuture<T> timeoutFuture = new CompletableFuture<>();
        
        // Schedule timeout
        ScheduledFuture<?> timeoutTask = timeoutExecutor.schedule(() -> {
            if (!timeoutFuture.isDone()) {
                timeoutFuture.completeExceptionally(
                    new TimeoutException("Operation timed out after " + timeout));
            }
            activeTimeouts.remove(operationId);
        }, timeout.toMillis(), TimeUnit.MILLISECONDS);
        
        // Store timeout context
        TimeoutContext context = new TimeoutContext(operationId, timeout, timeoutTask);
        activeTimeouts.put(operationId, context);
        
        // Handle operation completion
        operation.whenComplete((result, throwable) -> {
            timeoutTask.cancel(false);
            activeTimeouts.remove(operationId);
            
            if (throwable != null) {
                timeoutFuture.completeExceptionally(throwable);
            } else {
                timeoutFuture.complete(result);
            }
        });
        
        return timeoutFuture;
    }
    
    public void cancelTimeout(String operationId) {
        TimeoutContext context = activeTimeouts.remove(operationId);
        if (context != null) {
            context.getTimeoutTask().cancel(false);
        }
    }
    
    public Map<String, TimeoutInfo> getActiveTimeouts() {
        return activeTimeouts.entrySet().stream()
            .collect(Collectors.toMap(
                Map.Entry::getKey,
                entry -> new TimeoutInfo(
                    entry.getValue().getOperationId(),
                    entry.getValue().getTimeout(),
                    entry.getValue().getStartTime()
                )
            ));
    }
    
    private static class TimeoutContext {
        private final String operationId;
        private final Duration timeout;
        private final ScheduledFuture<?> timeoutTask;
        private final Instant startTime;
        
        public TimeoutContext(String operationId, Duration timeout, ScheduledFuture<?> timeoutTask) {
            this.operationId = operationId;
            this.timeout = timeout;
            this.timeoutTask = timeoutTask;
            this.startTime = Instant.now();
        }
        
        // Getters
        public String getOperationId() { return operationId; }
        public Duration getTimeout() { return timeout; }
        public ScheduledFuture<?> getTimeoutTask() { return timeoutTask; }
        public Instant getStartTime() { return startTime; }
    }
}
```

### Bulkhead Pattern Implementation

```java
// BulkheadService.java
@Service
public class BulkheadService {
    
    private final Map<String, ExecutorService> isolatedExecutors;
    private final MeterRegistry meterRegistry;
    
    public BulkheadService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.isolatedExecutors = new ConcurrentHashMap<>();
        
        // Create isolated thread pools for different operations
        createBulkhead("payment", 10, 20, 100);
        createBulkhead("notification", 5, 10, 50);
        createBulkhead("analytics", 3, 5, 25);
        createBulkhead("search", 8, 15, 75);
    }
    
    private void createBulkhead(String name, int corePoolSize, int maxPoolSize, int queueCapacity) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
            corePoolSize,
            maxPoolSize,
            60L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(queueCapacity),
            new ThreadFactoryBuilder()
                .setNameFormat(name + "-bulkhead-%d")
                .setDaemon(true)
                .build(),
            new ThreadPoolExecutor.CallerRunsPolicy()
        );
        
        // Register metrics
        registerBulkheadMetrics(name, executor);
        
        isolatedExecutors.put(name, executor);
    }
    
    public <T> CompletableFuture<T> execute(String bulkheadName, Supplier<T> task) {
        ExecutorService executor = isolatedExecutors.get(bulkheadName);
        if (executor == null) {
            throw new IllegalArgumentException("Unknown bulkhead: " + bulkheadName);
        }
        
        return CompletableFuture.supplyAsync(() -> {
            Timer.Sample sample = Timer.start(meterRegistry);
            
            try {
                T result = task.get();
                meterRegistry.counter("bulkhead.success", "name", bulkheadName).increment();
                return result;
                
            } catch (Exception e) {
                meterRegistry.counter("bulkhead.error", 
                    "name", bulkheadName,
                    "exception", e.getClass().getSimpleName()).increment();
                throw e;
                
            } finally {
                sample.stop(Timer.builder("bulkhead.execution.time")
                    .description("Bulkhead execution time")
                    .tag("name", bulkheadName)
                    .register(meterRegistry));
            }
        }, executor);
    }
    
    private void registerBulkheadMetrics(String name, ThreadPoolExecutor executor) {
        meterRegistry.gauge("bulkhead.pool.size", Tags.of("name", name), executor, ThreadPoolExecutor::getPoolSize);
        meterRegistry.gauge("bulkhead.active.threads", Tags.of("name", name), executor, ThreadPoolExecutor::getActiveCount);
        meterRegistry.gauge("bulkhead.queue.size", Tags.of("name", name), executor, e -> e.getQueue().size());
        meterRegistry.gauge("bulkhead.completed.tasks", Tags.of("name", name), executor, ThreadPoolExecutor::getCompletedTaskCount);
    }
    
    public BulkheadStatus getBulkheadStatus(String name) {
        ExecutorService executor = isolatedExecutors.get(name);
        if (executor instanceof ThreadPoolExecutor tpe) {
            return BulkheadStatus.builder()
                .name(name)
                .poolSize(tpe.getPoolSize())
                .activeThreads(tpe.getActiveCount())
                .queueSize(tpe.getQueue().size())
                .completedTasks(tpe.getCompletedTaskCount())
                .isShutdown(tpe.isShutdown())
                .build();
        }
        return null;
    }
}
```

## 🎯 Mini Task: Payment Failure Retry Logic

### Scenario
E-commerce payment system with multiple failure modes:
- Network timeouts (30% of failures)
- Rate limiting (20% of failures)  
- Temporary service unavailability (25% of failures)
- Invalid payment data (25% of failures - permanent)

### Your Implementation

Design retry strategy for different failure types:

```java
// PaymentRetryStrategy.java
@Service
public class PaymentRetryStrategy {
    
    public RetryPolicy getRetryPolicy(PaymentFailureType failureType) {
        return switch (failureType) {
            case NETWORK_TIMEOUT -> {
                // TODO: Configure retry for network timeouts
                // - Max attempts: ?
                // - Base delay: ?
                // - Backoff multiplier: ?
                // - Jitter: enabled/disabled?
                yield null;
            }
            case RATE_LIMITED -> {
                // TODO: Configure retry for rate limiting
                // - Different strategy needed?
                // - Respect Retry-After header?
                yield null;
            }
            case SERVICE_UNAVAILABLE -> {
                // TODO: Configure retry for service unavailability
                // - Circuit breaker integration?
                yield null;
            }
            case INVALID_DATA -> {
                // TODO: Should this be retried?
                yield null;
            }
        };
    }
    
    public boolean shouldUseCircuitBreaker(PaymentFailureType failureType) {
        // TODO: Determine when to use circuit breaker
        return false;
    }
    
    public Duration getTimeoutDuration(PaymentType paymentType) {
        // TODO: Different timeouts for different payment types
        // - Credit card: ?
        // - Bank transfer: ?
        // - Digital wallet: ?
        return Duration.ofSeconds(5);
    }
}
```

### Performance Analysis

Fill in your retry configuration:

**Network Timeout Retries:**
- Max attempts: ___
- Base delay: ___ms
- Backoff multiplier: ___x
- Max delay: ___seconds
- Jitter: ___% 

**Rate Limiting Retries:**
- Strategy: ___
- Respect Retry-After: Yes/No
- Max wait time: ___seconds

**Circuit Breaker Settings:**
- Failure threshold: ___%
- Recovery timeout: ___seconds
- Half-open max calls: ___

## 🔧 Performance Lab (30 min)

### Reliability Pattern Benchmark

```java
// ReliabilityBenchmark.java
@Component
public class ReliabilityBenchmark {
    
    public void benchmarkReliabilityPatterns() {
        benchmarkRetryPerformance();
        benchmarkCircuitBreakerPerformance();
        benchmarkTimeoutPerformance();
        benchmarkBulkheadIsolation();
    }
    
    private void benchmarkRetryPerformance() {
        int totalRequests = 1000;
        double failureRate = 0.3; // 30% failure rate
        
        RetryableService retryService = new RetryableService(meterRegistry);
        RetryableService.RetryPolicy policy = new RetryableService.RetryPolicy(
            3, Duration.ofMillis(100), Duration.ofSeconds(5), 2.0, true,
            e -> e instanceof RuntimeException
        );
        
        long startTime = System.currentTimeMillis();
        int successCount = 0;
        
        for (int i = 0; i < totalRequests; i++) {
            try {
                retryService.executeWithRetry("test-operation", () -> {
                    if (Math.random() < failureRate) {
                        throw new RuntimeException("Simulated failure");
                    }
                    return "success";
                }, policy);
                successCount++;
            } catch (Exception e) {
                // Request failed after retries
            }
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("Retry Performance: %d/%d successful, %dms total time%n",
            successCount, totalRequests, endTime - startTime);
    }
    
    private void benchmarkCircuitBreakerPerformance() {
        CircuitBreaker circuitBreaker = CircuitBreaker.ofDefaults("benchmark");
        int totalRequests = 1000;
        
        long startTime = System.currentTimeMillis();
        int successCount = 0;
        int circuitOpenCount = 0;
        
        for (int i = 0; i < totalRequests; i++) {
            try {
                String result = circuitBreaker.executeSupplier(() -> {
                    // Simulate 50% failure rate initially, then improve
                    if (i < 200 && Math.random() < 0.5) {
                        throw new RuntimeException("Service failure");
                    }
                    return "success";
                });
                successCount++;
            } catch (CallNotPermittedException e) {
                circuitOpenCount++;
            } catch (Exception e) {
                // Service failure
            }
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("Circuit Breaker: %d successful, %d circuit open, %dms total%n",
            successCount, circuitOpenCount, endTime - startTime);
    }
}
```

### Your Benchmark Results

**Retry Performance:**
- Success rate with retries: ___%
- Average attempts per request: ___
- Total time overhead: ___%
- Optimal retry count: ___

**Circuit Breaker Performance:**
- Requests blocked when open: ___
- Recovery time: ___ms
- False positive rate: ___%
- Throughput improvement: ___%

**Timeout Performance:**
- Timeout accuracy: ±___ms
- Resource cleanup time: ___ms
- Memory overhead: ___MB
- CPU overhead: ___%

## 📚 Resources (15 min)
- [Resilience4j Documentation](https://resilience4j.readme.io/)
- [Circuit Breaker Pattern](https://martinfowler.com/bliki/CircuitBreaker.html)
- [Exponential Backoff](https://cloud.google.com/iot/docs/how-tos/exponential-backoff)
- [Bulkhead Pattern](https://docs.microsoft.com/en-us/azure/architecture/patterns/bulkhead)

## ✅ Success Criteria
- [ ] Implement exponential backoff with jitter
- [ ] Configure circuit breaker for different failure modes
- [ ] Build timeout management system
- [ ] Apply bulkhead pattern for resource isolation
- [ ] Handle payment failures with appropriate retry strategies

**Next**: Day 18 - Reliability (Part 2)