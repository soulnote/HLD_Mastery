# SDE2 System Design - WEEK 4: Protection & Production Systems (Days 22-30)

## Day 22: Rate Limiting with Distributed Coordination

### 📚 **Curated High-Quality Resources:**
- **Stripe Engineering Blog**: "Rate Limiters and Load Shedders" - Production rate limiting at scale
- **Cloudflare Blog**: "How We Built Rate Limiting Capable of Scaling to Millions of Domains"
- **Redis Documentation**: "Distributed Rate Limiting with Redis" - Implementation patterns
- **Google Cloud Blog**: "Rate Limiting Strategies and Techniques" - Enterprise patterns

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Rate limiting sirf abuse prevention nahi hai - yeh system stability aur fair resource allocation ka tool hai.** Twitter API rate limiting per user hai (300 requests/15 min) but internal services have different limits. **Trade-off**: Strict limits (better protection) vs loose limits (better user experience). Distributed rate limiting adds coordination overhead but prevents gaming across multiple servers.

**Key Trade-offs:**
- **Local vs Distributed**: Accuracy vs performance overhead
- **Sliding window vs Fixed window**: Precision vs memory usage
- **Token bucket vs Leaky bucket**: Burst handling vs smooth rate
- **Synchronous vs Asynchronous**: Immediate feedback vs system throughput

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design rate limiting for Razorpay's payment API:
- 10K merchants using the API
- Different rate limits per merchant tier (Basic: 100/min, Pro: 1000/min, Enterprise: 10000/min)
- Burst allowance: 2x normal rate for 30 seconds
- Global rate limit: 1M requests/minute across all merchants
- 99.9% accuracy in rate limit enforcement
- <5ms latency overhead for rate limit checks
- Handle traffic spikes during festival sales (10x normal load)

**Challenge**: Implement distributed rate limiting that's both accurate and performant.

### ✅ **Solution Sketch & Key Takeaways:**
**Distributed Rate Limiting Architecture:**
```
Rate Limiting Flow:
API Gateway → Rate Limiter Service → Redis Cluster → Backend Services
           ↓
    Rate Limit Headers + 429 Response (if exceeded)

Multi-Level Rate Limiting:
1. Per-Merchant Limits: Individual merchant quotas
2. Global Limits: System-wide protection
3. Burst Limits: Temporary allowance for spikes
4. Circuit Breaker: Fail-open when rate limiter is down
```

**Redis-based Implementation:**
```lua
-- Sliding Window Rate Limiter (Redis Lua Script)
local key = KEYS[1]
local window = tonumber(ARGV[1])  -- Window size in seconds
local limit = tonumber(ARGV[2])   -- Request limit
local current_time = tonumber(ARGV[3])

-- Remove expired entries
redis.call('ZREMRANGEBYSCORE', key, 0, current_time - window)

-- Count current requests
local current_requests = redis.call('ZCARD', key)

if current_requests < limit then
    -- Add current request
    redis.call('ZADD', key, current_time, current_time)
    redis.call('EXPIRE', key, window)
    return {1, limit - current_requests - 1}  -- [allowed, remaining]
else
    return {0, 0}  -- [denied, remaining]
end
```

**Token Bucket for Burst Handling:**
```java
@Component
public class DistributedTokenBucket {
    
    @Autowired
    private RedisTemplate<String, String> redisTemplate;
    
    public boolean tryConsume(String merchantId, int tokens) {
        String script = """
            local key = KEYS[1]
            local capacity = tonumber(ARGV[1])
            local refill_rate = tonumber(ARGV[2])
            local tokens_requested = tonumber(ARGV[3])
            local current_time = tonumber(ARGV[4])
            
            local bucket = redis.call('HMGET', key, 'tokens', 'last_refill')
            local current_tokens = tonumber(bucket[1]) or capacity
            local last_refill = tonumber(bucket[2]) or current_time
            
            -- Calculate tokens to add based on time elapsed
            local time_elapsed = current_time - last_refill
            local tokens_to_add = math.floor(time_elapsed * refill_rate)
            current_tokens = math.min(capacity, current_tokens + tokens_to_add)
            
            if current_tokens >= tokens_requested then
                current_tokens = current_tokens - tokens_requested
                redis.call('HMSET', key, 'tokens', current_tokens, 'last_refill', current_time)
                redis.call('EXPIRE', key, 3600)
                return 1
            else
                redis.call('HMSET', key, 'tokens', current_tokens, 'last_refill', current_time)
                redis.call('EXPIRE', key, 3600)
                return 0
            end
            """;
        
        MerchantTier tier = getMerchantTier(merchantId);
        Long result = redisTemplate.execute(
            RedisScript.of(script, Long.class),
            Collections.singletonList("bucket:" + merchantId),
            String.valueOf(tier.getBurstCapacity()),
            String.valueOf(tier.getRefillRate()),
            String.valueOf(tokens),
            String.valueOf(System.currentTimeMillis() / 1000)
        );
        
        return result != null && result == 1;
    }
}
```

**Rate Limiting Headers:**
```java
@RestController
public class PaymentController {
    
    @PostMapping("/payments")
    public ResponseEntity<?> processPayment(@RequestBody PaymentRequest request,
                                          HttpServletResponse response) {
        
        String merchantId = extractMerchantId(request);
        RateLimitResult result = rateLimiter.checkLimit(merchantId);
        
        // Add rate limit headers
        response.setHeader("X-RateLimit-Limit", String.valueOf(result.getLimit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.getRemaining()));
        response.setHeader("X-RateLimit-Reset", String.valueOf(result.getResetTime()));
        
        if (!result.isAllowed()) {
            return ResponseEntity.status(429)
                .header("Retry-After", String.valueOf(result.getRetryAfter()))
                .body("Rate limit exceeded");
        }
        
        return processPaymentInternal(request);
    }
}
```

**Monitoring and Alerting:**
- **Rate Limit Violations**: Alert when >10% requests are rate limited
- **System Load**: Monitor Redis CPU and memory usage
- **Latency Impact**: Track rate limiting overhead
- **Merchant Behavior**: Detect unusual traffic patterns

---

## Day 23: Auto-scaling with Predictive Analytics

### 📚 **Curated High-Quality Resources:**
- **Netflix Tech Blog**: "Predictive CPU Isolation of Containers at Netflix" - ML-based scaling
- **Uber Engineering Blog**: "Autonomous Scaling for Microservices" - Production auto-scaling
- **AWS Blog**: "Predictive Scaling for Amazon EC2 Auto Scaling" - Cloud auto-scaling patterns
- **Google Cloud Blog**: "Autopilot: Workload-optimized Kubernetes" - Container auto-scaling

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Auto-scaling sirf resource optimization nahi hai - yeh cost control aur performance guarantee ka balance hai.** Netflix saves $100M+ annually through predictive scaling. **Trade-off**: Reactive scaling (simple, delayed response) vs Predictive scaling (complex, proactive). Predictive scaling can over-provision during false predictions, wasting resources.

**Key Trade-offs:**
- **Reactive vs Predictive**: Simplicity vs proactive optimization
- **Scale-up speed vs Scale-down caution**: Performance vs cost
- **Metric-based vs ML-based**: Reliability vs sophistication
- **Horizontal vs Vertical**: Granularity vs complexity

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design auto-scaling for Hotstar during IPL matches:
- Normal load: 5M concurrent users
- Match days: 50M concurrent users (10x spike)
- Traffic pattern: Gradual ramp-up 2 hours before match, sharp spike during match highlights
- Cost constraint: Minimize infrastructure cost while maintaining <3 second video startup time
- Geographic distribution: 70% India, 20% Middle East, 10% Other regions
- Match schedule known in advance, but actual viewership varies by team popularity

**Challenge**: Implement predictive scaling that handles both scheduled events and unexpected viral moments.

### ✅ **Solution Sketch & Key Takeaways:**
**Predictive Auto-scaling Architecture:**
```
Scaling Decision Flow:
Historical Data → ML Model → Predicted Load → Scaling Decision → Infrastructure Changes
     ↓              ↓           ↓               ↓                    ↓
Time Series    Feature Eng.  Capacity Req.  Auto Scaler      Kubernetes/ECS
Analytics      (match data,   (instances     (gradual         (pod scaling)
               team pop.)     needed)        scaling)
```

**ML-based Prediction Model:**
```python
# Feature Engineering for Scaling Prediction
def extract_features(timestamp, match_data):
    features = {
        'hour_of_day': timestamp.hour,
        'day_of_week': timestamp.weekday(),
        'time_to_match': (match_data.start_time - timestamp).seconds,
        'team_popularity_score': get_team_popularity(match_data.teams),
        'historical_viewership': get_historical_pattern(match_data.teams),
        'social_media_buzz': get_social_sentiment(match_data.teams),
        'weather_impact': get_weather_score(match_data.location),
        'competing_events': get_competing_events(timestamp)
    }
    return features

# Scaling Prediction Model
class ViewershipPredictor:
    def predict_load(self, features, horizon_minutes=120):
        # Use ensemble of models for robustness
        lstm_prediction = self.lstm_model.predict(features)
        xgboost_prediction = self.xgboost_model.predict(features)
        
        # Weighted ensemble (LSTM for trends, XGBoost for events)
        final_prediction = 0.6 * lstm_prediction + 0.4 * xgboost_prediction
        
        # Add confidence intervals
        confidence = self.calculate_confidence(features)
        
        return {
            'predicted_viewers': final_prediction,
            'confidence': confidence,
            'scale_up_threshold': final_prediction * 1.2,  # 20% buffer
            'scale_down_threshold': final_prediction * 0.8
        }
```

**Kubernetes Auto-scaling Configuration:**
```yaml
# Horizontal Pod Autoscaler with custom metrics
apiVersion: autoscaling/v2
kind: HorizontalPodAutoscaler
metadata:
  name: video-streaming-hpa
spec:
  scaleTargetRef:
    apiVersion: apps/v1
    kind: Deployment
    name: video-streaming
  minReplicas: 50
  maxReplicas: 1000
  metrics:
  - type: Resource
    resource:
      name: cpu
      target:
        type: Utilization
        averageUtilization: 70
  - type: Pods
    pods:
      metric:
        name: concurrent_viewers_per_pod
      target:
        type: AverageValue
        averageValue: "1000"
  behavior:
    scaleUp:
      stabilizationWindowSeconds: 60
      policies:
      - type: Percent
        value: 100
        periodSeconds: 60
    scaleDown:
      stabilizationWindowSeconds: 300
      policies:
      - type: Percent
        value: 10
        periodSeconds: 60
```

**Scaling Controller Implementation:**
```java
@Component
public class PredictiveScalingController {
    
    @Scheduled(fixedRate = 60000) // Every minute
    public void evaluateScaling() {
        for (String region : Arrays.asList("india", "middle-east", "global")) {
            ScalingDecision decision = makeScalingDecision(region);
            
            if (decision.shouldScale()) {
                executeScaling(region, decision);
            }
        }
    }
    
    private ScalingDecision makeScalingDecision(String region) {
        // Get current metrics
        CurrentMetrics current = metricsCollector.getCurrentMetrics(region);
        
        // Get ML prediction
        PredictionResult prediction = mlPredictor.predict(region, Duration.ofHours(2));
        
        // Calculate required capacity
        int currentInstances = kubernetesClient.getCurrentReplicas(region);
        int predictedInstances = calculateRequiredInstances(prediction);
        
        // Apply scaling policies
        ScalingPolicy policy = getScalingPolicy(region);
        int targetInstances = policy.applyConstraints(currentInstances, predictedInstances);
        
        return ScalingDecision.builder()
            .region(region)
            .currentInstances(currentInstances)
            .targetInstances(targetInstances)
            .confidence(prediction.getConfidence())
            .reason(buildScalingReason(current, prediction))
            .build();
    }
}
```

**Cost Optimization Strategies:**
- **Spot Instances**: Use for non-critical workloads (30-70% cost savings)
- **Reserved Capacity**: Pre-purchase capacity for baseline load
- **Multi-AZ Balancing**: Distribute load across cheaper availability zones
- **Scheduled Scaling**: Pre-scale for known events (match schedules)

---

## Day 24: Circuit Breakers and Bulkhead Patterns

### 📚 **Curated High-Quality Resources:**
- **Netflix Hystrix Documentation**: "Circuit Breaker Pattern" - Production implementation
- **Microsoft Azure Blog**: "Circuit Breaker Pattern in Microservices" - Enterprise patterns
- **Martin Fowler Blog**: "CircuitBreaker" - Pattern fundamentals and variations
- **Resilience4j Documentation**: "Circuit Breaker" - Modern Java implementation

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Circuit breakers sirf failure handling nahi hain - yeh cascading failure prevention aur system stability ka foundation hain.** 2008 mein Knight Capital ka $440M loss circuit breaker ki absence ki wajah se hua. **Trade-off**: False positives (unnecessary circuit opening) vs False negatives (cascading failures). Circuit breaker sensitivity tuning is critical for production systems.

**Key Trade-offs:**
- **Fail-fast vs Retry**: Resource conservation vs success probability
- **Circuit sensitivity**: False positives vs failure detection speed
- **Bulkhead granularity**: Resource isolation vs utilization efficiency
- **Fallback complexity**: System resilience vs implementation overhead

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design circuit breaker strategy for Amazon's checkout system during Prime Day:
- 100M+ orders expected in 24 hours
- Payment gateway has 99.5% availability (occasional 30-second outages)
- Inventory service becomes slow (>5 seconds) during traffic spikes
- Recommendation service is non-critical but affects conversion rates
- Order placement must complete within 10 seconds
- System should gracefully degrade rather than fail completely

**Challenge**: Implement circuit breakers that prevent cascading failures while maintaining business functionality.

### ✅ **Solution Sketch & Key Takeaways:**
**Circuit Breaker Architecture:**
```
Checkout Flow with Circuit Breakers:
User Request → API Gateway → Checkout Service
                          ├── [CB] Payment Gateway (Critical)
                          ├── [CB] Inventory Service (Critical)
                          ├── [CB] Recommendation Service (Non-critical)
                          └── [CB] Notification Service (Non-critical)

Circuit Breaker States:
- CLOSED: Normal operation, requests pass through
- OPEN: Failing fast, requests immediately rejected
- HALF_OPEN: Testing recovery, limited requests allowed
```

**Circuit Breaker Implementation:**
```java
@Component
public class CheckoutService {
    
    private final CircuitBreaker paymentCircuitBreaker;
    private final CircuitBreaker inventoryCircuitBreaker;
    private final CircuitBreaker recommendationCircuitBreaker;
    
    public CheckoutService() {
        // Critical service - Conservative settings
        this.paymentCircuitBreaker = CircuitBreaker.ofDefaults("payment");
        paymentCircuitBreaker.getCircuitBreakerConfig()
            .failureRateThreshold(30)           // Open at 30% failure rate
            .waitDurationInOpenState(Duration.ofSeconds(60))
            .slidingWindowSize(20)              // Last 20 calls
            .minimumNumberOfCalls(10);          // Need 10 calls before calculation
        
        // Non-critical service - Aggressive settings
        this.recommendationCircuitBreaker = CircuitBreaker.ofDefaults("recommendation");
        recommendationCircuitBreaker.getCircuitBreakerConfig()
            .failureRateThreshold(50)           // More tolerant
            .waitDurationInOpenState(Duration.ofSeconds(30))
            .slidingWindowSize(10);
    }
    
    public CheckoutResult processCheckout(CheckoutRequest request) {
        CheckoutResult result = new CheckoutResult();
        
        // Critical path - Payment processing
        try {
            PaymentResult payment = paymentCircuitBreaker.executeSupplier(() -> 
                paymentService.processPayment(request.getPaymentInfo())
            );
            result.setPayment(payment);
        } catch (CallNotPermittedException e) {
            // Circuit breaker is open - use fallback
            return handlePaymentCircuitOpen(request);
        }
        
        // Critical path - Inventory check
        try {
            InventoryResult inventory = inventoryCircuitBreaker.executeSupplier(() ->
                inventoryService.reserveItems(request.getItems())
            );
            result.setInventory(inventory);
        } catch (CallNotPermittedException e) {
            // Rollback payment and return error
            paymentService.refund(result.getPayment().getTransactionId());
            throw new CheckoutException("Inventory unavailable");
        }
        
        // Non-critical path - Recommendations (with fallback)
        try {
            List<Product> recommendations = recommendationCircuitBreaker.executeSupplier(() ->
                recommendationService.getRecommendations(request.getUserId())
            );
            result.setRecommendations(recommendations);
        } catch (CallNotPermittedException e) {
            // Fallback to cached recommendations
            result.setRecommendations(getCachedRecommendations(request.getUserId()));
        }
        
        return result;
    }
}
```

**Bulkhead Pattern Implementation:**
```java
@Configuration
public class BulkheadConfiguration {
    
    // Separate thread pools for different service types
    @Bean("paymentThreadPool")
    public Executor paymentThreadPool() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(20);
        executor.setMaxPoolSize(50);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("payment-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        return executor;
    }
    
    @Bean("recommendationThreadPool")
    public Executor recommendationThreadPool() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("recommendation-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardPolicy());
        return executor;
    }
}

@Service
public class IsolatedServiceCaller {
    
    @Async("paymentThreadPool")
    public CompletableFuture<PaymentResult> callPaymentService(PaymentRequest request) {
        return CompletableFuture.completedFuture(paymentService.process(request));
    }
    
    @Async("recommendationThreadPool")
    public CompletableFuture<List<Product>> callRecommendationService(String userId) {
        return CompletableFuture.completedFuture(recommendationService.getRecommendations(userId));
    }
}
```

**Fallback Strategies:**
```java
public class FallbackStrategies {
    
    // Payment fallback - Try alternative payment processor
    public PaymentResult paymentFallback(PaymentRequest request) {
        try {
            return backupPaymentProcessor.process(request);
        } catch (Exception e) {
            // Last resort - queue for later processing
            paymentQueue.enqueue(request);
            return PaymentResult.queued(request.getOrderId());
        }
    }
    
    // Inventory fallback - Use cached inventory with warning
    public InventoryResult inventoryFallback(List<Item> items) {
        InventoryResult result = cachedInventoryService.checkAvailability(items);
        result.setWarning("Inventory data may be stale");
        return result;
    }
    
    // Recommendation fallback - Popular items or user history
    public List<Product> recommendationFallback(String userId) {
        List<Product> userHistory = userHistoryService.getRecentPurchases(userId);
        if (!userHistory.isEmpty()) {
            return relatedProductService.findRelated(userHistory);
        }
        return popularProductService.getTrending();
    }
}
```

**Monitoring and Alerting:**
```java
@EventListener
public void handleCircuitBreakerEvent(CircuitBreakerOnStateTransitionEvent event) {
    String serviceName = event.getCircuitBreakerName();
    CircuitBreaker.State newState = event.getStateTransition().getToState();
    
    switch (newState) {
        case OPEN:
            alertService.sendAlert(AlertLevel.HIGH, 
                "Circuit breaker OPEN for service: " + serviceName);
            metricsService.incrementCounter("circuit_breaker.open", serviceName);
            break;
            
        case HALF_OPEN:
            alertService.sendAlert(AlertLevel.MEDIUM,
                "Circuit breaker testing recovery for service: " + serviceName);
            break;
            
        case CLOSED:
            alertService.sendAlert(AlertLevel.INFO,
                "Circuit breaker CLOSED for service: " + serviceName);
            metricsService.incrementCounter("circuit_breaker.recovered", serviceName);
            break;
    }
}
```

---

## Day 25: Complete System Design - E-commerce Platform

### 📚 **Curated High-Quality Resources:**
- **Amazon Architecture Blog**: "Amazon's Distributed Computing Manifesto" - Large-scale e-commerce patterns
- **eBay Tech Blog**: "eBay's Distributed Architecture" - Marketplace scaling strategies
- **Shopify Engineering Blog**: "Scaling Shopify to Handle Flash Sales" - E-commerce under load
- **Alibaba Tech Blog**: "Double 11 Architecture" - Handling world's largest shopping event

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**E-commerce platform sirf shopping cart nahi hai - yeh inventory consistency, payment reliability, aur fraud prevention ka complex ecosystem hai.** Amazon Prime Day pe 250M items sell hote hain 48 hours mein. **Trade-off**: Inventory consistency (strong) vs availability (eventual). Most platforms choose eventual consistency with compensation mechanisms.

**Key Trade-offs:**
- **Inventory consistency**: Strong consistency vs high availability
- **Payment processing**: Synchronous (immediate feedback) vs asynchronous (better performance)
- **Search relevance**: Real-time updates vs search performance
- **Recommendation accuracy**: Personalization vs response time

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design complete e-commerce platform for Flipkart Big Billion Days:
- 150M registered users, 50M daily active users during sale
- 100M products across 80 categories
- 10M orders expected in 24 hours (peak: 50K orders/minute)
- Flash sales with limited inventory (1000 items, 1M users competing)
- Real-time inventory updates across warehouses
- Payment success rate >99.5%
- Search results in <200ms, product pages in <500ms
- Fraud detection for high-value transactions

**Challenge**: Handle flash sale inventory consistency while maintaining overall system performance.

### ✅ **Solution Sketch & Key Takeaways:**
**E-commerce System Architecture:**
```
Frontend Layer:
Mobile Apps / Web → CDN → API Gateway → Load Balancer

Service Layer:
├── User Service (Authentication, Profiles)
├── Product Catalog Service (Search, Browse)
├── Inventory Service (Stock Management)
├── Cart Service (Shopping Cart)
├── Order Service (Order Processing)
├── Payment Service (Payment Processing)
├── Notification Service (Alerts, Updates)
└── Recommendation Service (ML-based suggestions)

Data Layer:
├── User DB (PostgreSQL - ACID for user data)
├── Product DB (Elasticsearch - Fast search)
├── Inventory DB (Redis + PostgreSQL - Real-time + persistent)
├── Order DB (PostgreSQL - Transactional integrity)
└── Analytics DB (ClickHouse - Time-series data)
```

**Flash Sale Inventory Management:**
```java
@Service
public class FlashSaleInventoryService {
    
    @Autowired
    private RedisTemplate<String, String> redisTemplate;
    
    @Autowired
    private InventoryRepository inventoryRepository;
    
    // Pre-load flash sale inventory to Redis
    @EventListener
    public void handleFlashSaleStart(FlashSaleStartEvent event) {
        for (FlashSaleItem item : event.getItems()) {
            String key = "flash_inventory:" + item.getProductId();
            redisTemplate.opsForValue().set(key, String.valueOf(item.getQuantity()));
        }
    }
    
    // Atomic inventory reservation using Redis
    public boolean reserveInventory(String productId, int quantity) {
        String script = """
            local key = KEYS[1]
            local requested = tonumber(ARGV[1])
            local current = tonumber(redis.call('GET', key) or 0)
            
            if current >= requested then
                redis.call('DECRBY', key, requested)
                return 1
            else
                return 0
            end
            """;
        
        Long result = redisTemplate.execute(
            RedisScript.of(script, Long.class),
            Collections.singletonList("flash_inventory:" + productId),
            String.valueOf(quantity)
        );
        
        return result != null && result == 1;
    }
    
    // Async inventory reconciliation
    @Async
    public void reconcileInventory(String productId) {
        String redisKey = "flash_inventory:" + productId;
        String redisValue = redisTemplate.opsForValue().get(redisKey);
        
        if (redisValue != null) {
            int redisQuantity = Integer.parseInt(redisValue);
            inventoryRepository.updateQuantity(productId, redisQuantity);
        }
    }
}
```

**Order Processing with Saga Pattern:**
```java
@Component
public class OrderProcessingSaga {
    
    public void processOrder(OrderRequest request) {
        SagaTransaction saga = sagaManager.begin("order-processing");
        
        try {
            // Step 1: Validate user and cart
            User user = userService.validateUser(request.getUserId());
            saga.addCompensation(() -> userService.unlockUser(user.getId()));
            
            // Step 2: Reserve inventory
            InventoryReservation reservation = inventoryService.reserve(request.getItems());
            saga.addCompensation(() -> inventoryService.release(reservation.getId()));
            
            // Step 3: Process payment
            PaymentResult payment = paymentService.charge(request.getPaymentInfo());
            saga.addCompensation(() -> paymentService.refund(payment.getTransactionId()));
            
            // Step 4: Create order
            Order order = orderService.create(request, reservation, payment);
            saga.addCompensation(() -> orderService.cancel(order.getId()));
            
            // Step 5: Send notifications
            notificationService.sendOrderConfirmation(order);
            
            // Commit saga
            sagaManager.commit(saga);
            
        } catch (Exception e) {
            // Compensate all completed steps
            sagaManager.compensate(saga);
            throw new OrderProcessingException("Order processing failed", e);
        }
    }
}
```

**Search and Recommendation System:**
```java
@Service
public class ProductSearchService {
    
    @Autowired
    private ElasticsearchClient elasticsearchClient;
    
    @Autowired
    private RecommendationService recommendationService;
    
    public SearchResult search(SearchQuery query) {
        // Build Elasticsearch query with filters, sorting, and aggregations
        SearchRequest request = SearchRequest.of(s -> s
            .index("products")
            .query(q -> q
                .bool(b -> b
                    .must(m -> m.multiMatch(mm -> mm
                        .query(query.getText())
                        .fields("title^3", "description", "brand^2", "category")
                    ))
                    .filter(f -> f.range(r -> r
                        .field("price")
                        .gte(JsonData.of(query.getMinPrice()))
                        .lte(JsonData.of(query.getMaxPrice()))
                    ))
                    .filter(f -> f.terms(t -> t
                        .field("category")
                        .terms(TermsQueryField.of(tf -> tf.value(
                            query.getCategories().stream()
                                .map(FieldValue::of)
                                .collect(Collectors.toList())
                        )))
                    ))
                )
            )
            .sort(so -> so.field(f -> f.field("popularity_score").order(SortOrder.Desc)))
            .size(query.getLimit())
            .from(query.getOffset())
        );
        
        SearchResponse<Product> response = elasticsearchClient.search(request, Product.class);
        
        // Enhance results with personalized recommendations
        List<Product> products = response.hits().hits().stream()
            .map(hit -> hit.source())
            .collect(Collectors.toList());
        
        if (query.getUserId() != null) {
            List<Product> recommendations = recommendationService
                .getPersonalizedRecommendations(query.getUserId(), products);
            products = mergeWithRecommendations(products, recommendations);
        }
        
        return SearchResult.builder()
            .products(products)
            .totalCount(response.hits().total().value())
            .facets(extractFacets(response.aggregations()))
            .build();
    }
}
```

**Performance Optimizations:**
- **Database Sharding**: Shard orders by user_id, products by category
- **Caching Strategy**: Multi-level caching (CDN, Redis, Application)
- **Read Replicas**: Separate read/write databases for better performance
- **Async Processing**: Use message queues for non-critical operations

---

## Days 26-30: Advanced System Design Patterns

### Day 26: Microservices Communication Patterns

**Focus**: Service mesh, API versioning, distributed tracing
**Exercise**: Design inter-service communication for Netflix-scale streaming platform

### Day 27: Data Consistency Patterns

**Focus**: Eventual consistency, CQRS, Event sourcing
**Exercise**: Design data consistency for banking system with multiple services

### Day 28: Security and Compliance

**Focus**: OAuth2, JWT, data encryption, audit logging
**Exercise**: Design security architecture for healthcare platform (HIPAA compliance)

### Day 29: Monitoring and Observability

**Focus**: Metrics, logging, tracing, alerting
**Exercise**: Design complete observability stack for microservices platform

### Day 30: System Design Interview Practice

**Focus**: Mock interviews, common patterns, trade-off discussions
**Exercise**: Complete system design for social media platform (Instagram/Twitter scale)

**Interviewer looks for:**
- Comprehensive understanding of system components and their interactions
- Proper handling of scale, consistency, and availability trade-offs
- Real-world experience with production systems and their challenges
- Ability to make informed architectural decisions based on requirements