# Day 30: Capstone Project - Complete System Integration

## 🎯 Learning Goal
Integrate all learned concepts into a comprehensive multi-service platform demonstrating mastery of system design principles.

## 📖 Project Overview (30 min)

### Capstone System: "TechHub Platform"
A complete technology platform combining:
- **Social Media** (posts, feeds, follows)
- **Video Streaming** (content creation, adaptive streaming)
- **Authentication** (OAuth2, MFA, sessions)
- **Fraud Detection** (transaction monitoring)
- **Real-time Chat** (messaging, notifications)
- **Monitoring** (observability, alerting)

### Architecture Overview
```
API Gateway → Load Balancer → Microservices → Databases
     ↓             ↓              ↓            ↓
  Rate Limit   Distribution   Service Mesh   Sharding
  Auth Check   Health Check   Circuit Break  Replication
```

## 💻 Implementation (60 min)

### API Gateway & Service Orchestration

```java
@RestController
@RequestMapping("/api/v1")
public class ApiGatewayController {
    
    private final ServiceRegistry serviceRegistry;
    private final LoadBalancer loadBalancer;
    private final RateLimiter rateLimiter;
    private final AuthenticationService authService;
    
    @PostMapping("/posts")
    public ResponseEntity<?> createPost(@RequestBody CreatePostRequest request,
                                       HttpServletRequest httpRequest) {
        
        // Rate limiting
        String clientId = getClientId(httpRequest);
        if (!rateLimiter.isAllowed(clientId, 100, Duration.ofMinutes(1))) {
            return ResponseEntity.status(429).body("Rate limit exceeded");
        }
        
        // Authentication
        String token = extractToken(httpRequest);
        User user = authService.validateToken(token);
        if (user == null) {
            return ResponseEntity.status(401).body("Unauthorized");
        }
        
        // Service discovery and load balancing
        ServiceInstance socialService = loadBalancer.choose("social-media-service");
        
        try {
            // Forward request with circuit breaker
            return circuitBreaker.executeSupplier(() -> {
                return restTemplate.postForEntity(
                    socialService.getUri() + "/posts",
                    request,
                    Object.class
                );
            });
            
        } catch (Exception e) {
            // Fallback response
            return ResponseEntity.status(503).body("Service temporarily unavailable");
        }
    }
    
    @GetMapping("/feed")
    public ResponseEntity<?> getUserFeed(@RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size,
                                        HttpServletRequest httpRequest) {
        
        String token = extractToken(httpRequest);
        User user = authService.validateToken(token);
        
        // Parallel service calls for feed composition
        CompletableFuture<List<Post>> socialPosts = CompletableFuture.supplyAsync(() ->
            callSocialService("/feed", user.getId(), page, size));
            
        CompletableFuture<List<Video>> recommendedVideos = CompletableFuture.supplyAsync(() ->
            callVideoService("/recommendations", user.getId(), 5));
            
        CompletableFuture<List<Notification>> notifications = CompletableFuture.supplyAsync(() ->
            callNotificationService("/unread", user.getId()));
        
        // Combine results
        try {
            CompletableFuture.allOf(socialPosts, recommendedVideos, notifications).join();
            
            FeedResponse feed = FeedResponse.builder()
                .posts(socialPosts.get())
                .recommendedVideos(recommendedVideos.get())
                .notifications(notifications.get())
                .build();
                
            return ResponseEntity.ok(feed);
            
        } catch (Exception e) {
            return ResponseEntity.status(500).body("Failed to load feed");
        }
    }
}
```

### Cross-Service Event Orchestration

```java
@Service
public class EventOrchestrationService {
    
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ServiceRegistry serviceRegistry;
    
    @EventListener
    public void handleUserRegistration(UserRegisteredEvent event) {
        // Create user profile in social service
        createUserProfile(event.getUser());
        
        // Initialize video preferences
        initializeVideoPreferences(event.getUser());
        
        // Setup fraud monitoring
        setupFraudMonitoring(event.getUser());
        
        // Send welcome notification
        sendWelcomeNotification(event.getUser());
    }
    
    @EventListener
    public void handleVideoUpload(VideoUploadedEvent event) {
        // Start transcoding
        triggerVideoTranscoding(event.getVideoId());
        
        // Create social post about new video
        createVideoPost(event.getUserId(), event.getVideoId());
        
        // Update user activity score
        updateUserActivityScore(event.getUserId(), "video_upload", 50);
        
        // Check for content moderation
        moderateVideoContent(event.getVideoId());
    }
    
    @EventListener
    public void handleSuspiciousActivity(SuspiciousActivityEvent event) {
        // Notify fraud detection service
        kafkaTemplate.send("fraud-alerts", event);
        
        // Temporarily restrict user actions
        restrictUserActions(event.getUserId(), Duration.ofMinutes(15));
        
        // Send security notification
        sendSecurityAlert(event.getUserId(), event.getActivityType());
        
        // Log security event
        logSecurityEvent(event);
    }
    
    private void createUserProfile(User user) {
        ServiceInstance socialService = serviceRegistry.getInstance("social-media-service");
        
        UserProfile profile = UserProfile.builder()
            .userId(user.getId())
            .username(user.getUsername())
            .email(user.getEmail())
            .createdAt(Instant.now())
            .build();
        
        restTemplate.postForEntity(
            socialService.getUri() + "/profiles",
            profile,
            Void.class
        );
    }
}
```

### Distributed Transaction Management

```java
@Service
public class SagaOrchestrator {
    
    private final SagaManager sagaManager;
    private final CompensationService compensationService;
    
    public void processVideoUploadSaga(VideoUploadSagaRequest request) {
        SagaTransaction saga = sagaManager.begin("video-upload-saga");
        
        try {
            // Step 1: Upload video file
            String videoId = uploadVideoFile(request.getFile());
            saga.addCompensation(() -> deleteVideoFile(videoId));
            
            // Step 2: Create video metadata
            Video video = createVideoMetadata(videoId, request.getMetadata());
            saga.addCompensation(() -> deleteVideoMetadata(video.getId()));
            
            // Step 3: Start transcoding
            TranscodingJob job = startTranscoding(video.getId());
            saga.addCompensation(() -> cancelTranscoding(job.getId()));
            
            // Step 4: Create social post
            Post post = createSocialPost(request.getUserId(), video.getId());
            saga.addCompensation(() -> deleteSocialPost(post.getId()));
            
            // Step 5: Update user stats
            updateUserStats(request.getUserId(), "videos_uploaded", 1);
            saga.addCompensation(() -> updateUserStats(request.getUserId(), "videos_uploaded", -1));
            
            // Commit saga
            sagaManager.commit(saga);
            
        } catch (Exception e) {
            // Compensate all completed steps
            sagaManager.compensate(saga);
            throw new SagaExecutionException("Video upload saga failed", e);
        }
    }
    
    @SagaOrchestrationHandler
    public void handlePaymentProcessingSaga(PaymentSagaRequest request) {
        SagaTransaction saga = sagaManager.begin("payment-processing-saga");
        
        try {
            // Step 1: Validate payment method
            validatePaymentMethod(request.getPaymentMethodId());
            
            // Step 2: Check fraud score
            FraudScore score = checkFraudScore(request);
            if (score.getScore() > 0.8) {
                throw new FraudDetectedException("High fraud score: " + score.getScore());
            }
            
            // Step 3: Reserve funds
            String reservationId = reserveFunds(request.getAmount(), request.getPaymentMethodId());
            saga.addCompensation(() -> releaseReservation(reservationId));
            
            // Step 4: Process payment
            Payment payment = processPayment(request, reservationId);
            saga.addCompensation(() -> refundPayment(payment.getId()));
            
            // Step 5: Update user balance
            updateUserBalance(request.getUserId(), request.getAmount());
            saga.addCompensation(() -> updateUserBalance(request.getUserId(), request.getAmount().negate()));
            
            // Step 6: Send confirmation
            sendPaymentConfirmation(request.getUserId(), payment.getId());
            
            sagaManager.commit(saga);
            
        } catch (Exception e) {
            sagaManager.compensate(saga);
            throw new SagaExecutionException("Payment processing saga failed", e);
        }
    }
}
```

### System Health & Monitoring Dashboard

```java
@RestController
@RequestMapping("/api/system")
public class SystemHealthController {
    
    private final List<HealthIndicator> healthIndicators;
    private final MetricsCollector metricsCollector;
    private final AlertManager alertManager;
    
    @GetMapping("/health")
    public ResponseEntity<SystemHealthResponse> getSystemHealth() {
        Map<String, ServiceHealth> serviceHealthMap = new HashMap<>();
        
        // Check all services
        for (String serviceName : getRegisteredServices()) {
            ServiceHealth health = checkServiceHealth(serviceName);
            serviceHealthMap.put(serviceName, health);
        }
        
        // Calculate overall system health
        SystemStatus overallStatus = calculateOverallStatus(serviceHealthMap.values());
        
        SystemHealthResponse response = SystemHealthResponse.builder()
            .overallStatus(overallStatus)
            .services(serviceHealthMap)
            .timestamp(Instant.now())
            .build();
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/metrics/dashboard")
    public ResponseEntity<SystemMetrics> getSystemMetrics() {
        SystemMetrics metrics = SystemMetrics.builder()
            .totalRequests(metricsCollector.getTotalRequests())
            .averageResponseTime(metricsCollector.getAverageResponseTime())
            .errorRate(metricsCollector.getErrorRate())
            .activeUsers(metricsCollector.getActiveUsers())
            .systemLoad(metricsCollector.getSystemLoad())
            .memoryUsage(metricsCollector.getMemoryUsage())
            .diskUsage(metricsCollector.getDiskUsage())
            .networkThroughput(metricsCollector.getNetworkThroughput())
            .build();
        
        return ResponseEntity.ok(metrics);
    }
    
    @PostMapping("/alerts/test")
    public ResponseEntity<Void> testAlertSystem(@RequestBody TestAlertRequest request) {
        Alert testAlert = Alert.builder()
            .type(AlertType.TEST)
            .severity(request.getSeverity())
            .message("Test alert: " + request.getMessage())
            .service("system-test")
            .timestamp(Instant.now())
            .build();
        
        alertManager.sendAlert(testAlert);
        
        return ResponseEntity.ok().build();
    }
}
```

### Performance Optimization Engine

```java
@Service
public class PerformanceOptimizationService {
    
    private final MetricsAnalyzer metricsAnalyzer;
    private final AutoScaler autoScaler;
    private final CacheManager cacheManager;
    
    @Scheduled(fixedRate = 60000) // Every minute
    public void optimizePerformance() {
        // Analyze current performance metrics
        PerformanceAnalysis analysis = metricsAnalyzer.analyzeCurrentPerformance();
        
        // Auto-scaling decisions
        if (analysis.getCpuUtilization() > 80) {
            autoScaler.scaleUp("api-gateway", 2);
        } else if (analysis.getCpuUtilization() < 20) {
            autoScaler.scaleDown("api-gateway", 1);
        }
        
        // Cache optimization
        optimizeCacheStrategy(analysis);
        
        // Database connection pool tuning
        optimizeConnectionPools(analysis);
        
        // Circuit breaker threshold adjustment
        adjustCircuitBreakerThresholds(analysis);
    }
    
    private void optimizeCacheStrategy(PerformanceAnalysis analysis) {
        // Identify frequently accessed data
        List<String> hotKeys = analysis.getHotCacheKeys();
        
        // Increase TTL for hot keys
        for (String key : hotKeys) {
            cacheManager.extendTTL(key, Duration.ofHours(2));
        }
        
        // Identify cold data for eviction
        List<String> coldKeys = analysis.getColdCacheKeys();
        for (String key : coldKeys) {
            cacheManager.evict(key);
        }
        
        // Preload predicted hot data
        List<String> predictedHotKeys = analysis.getPredictedHotKeys();
        for (String key : predictedHotKeys) {
            cacheManager.preload(key);
        }
    }
}
```

## 🎯 Integration Tasks (30 min)

### 1. Service Mesh Configuration
```yaml
# istio-config.yaml
apiVersion: networking.istio.io/v1alpha3
kind: VirtualService
metadata:
  name: techhub-routing
spec:
  http:
  - match:
    - uri:
        prefix: "/api/auth"
    route:
    - destination:
        host: auth-service
        subset: v1
  - match:
    - uri:
        prefix: "/api/social"
    route:
    - destination:
        host: social-service
        subset: v1
  - match:
    - uri:
        prefix: "/api/video"
    route:
    - destination:
        host: video-service
        subset: v1
```

### 2. Distributed Tracing Setup
```java
@Configuration
public class TracingConfiguration {
    
    @Bean
    public Sender sender() {
        return OkHttpSender.create("http://jaeger:14268/api/traces");
    }
    
    @Bean
    public AsyncReporter<Span> spanReporter() {
        return AsyncReporter.create(sender());
    }
    
    @Bean
    public Tracing tracing() {
        return Tracing.newBuilder()
            .localServiceName("techhub-platform")
            .spanReporter(spanReporter())
            .sampler(Sampler.create(1.0f))
            .build();
    }
}
```

### 3. Global Error Handling
```java
@ControllerAdvice
public class GlobalExceptionHandler {
    
    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleServiceUnavailable(ServiceUnavailableException e) {
        return ResponseEntity.status(503)
            .body(ErrorResponse.builder()
                .error("SERVICE_UNAVAILABLE")
                .message("Service temporarily unavailable")
                .timestamp(Instant.now())
                .build());
    }
    
    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ErrorResponse> handleRateLimit(RateLimitExceededException e) {
        return ResponseEntity.status(429)
            .header("Retry-After", "60")
            .body(ErrorResponse.builder()
                .error("RATE_LIMIT_EXCEEDED")
                .message("Too many requests")
                .timestamp(Instant.now())
                .build());
    }
}
```

### 4. Comprehensive Testing Strategy
```java
@SpringBootTest
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:h2:mem:testdb",
    "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
class TechHubIntegrationTest {
    
    @Test
    void testCompleteUserJourney() {
        // 1. User registration
        UserRegistrationResponse registration = registerUser("testuser", "test@example.com");
        
        // 2. Email verification
        verifyEmail(registration.getUserId(), "verification-code");
        
        // 3. Login with MFA
        LoginResponse login = loginWithMFA("testuser", "password", "123456");
        
        // 4. Create social post
        PostResponse post = createPost(login.getToken(), "Hello World!");
        
        // 5. Upload video
        VideoUploadResponse video = uploadVideo(login.getToken(), videoFile);
        
        // 6. Make payment
        PaymentResponse payment = processPayment(login.getToken(), 9.99);
        
        // 7. Verify all services updated correctly
        assertUserProfileExists(registration.getUserId());
        assertPostExists(post.getPostId());
        assertVideoProcessing(video.getVideoId());
        assertPaymentProcessed(payment.getPaymentId());
    }
}
```

## 🏆 Final Success Criteria

### Performance Metrics
- [ ] **Throughput**: Handle 100K+ requests per second
- [ ] **Latency**: P95 response time <200ms
- [ ] **Availability**: 99.99% uptime
- [ ] **Scalability**: Auto-scale from 10 to 1000 instances

### System Capabilities
- [ ] **Multi-tenancy**: Support 1M+ users
- [ ] **Global Distribution**: Deploy across 5+ regions
- [ ] **Data Consistency**: Eventual consistency <1 second
- [ ] **Security**: Zero security vulnerabilities

### Operational Excellence
- [ ] **Monitoring**: 360° observability
- [ ] **Alerting**: <30 second incident detection
- [ ] **Recovery**: <5 minute MTTR
- [ ] **Deployment**: Zero-downtime deployments

## 🎓 Graduation Certificate

**Congratulations!** 🎉

You have successfully completed the **30-Day HLD Mastery Program** and built a production-ready distributed system demonstrating:

✅ **System Design Mastery**
✅ **Microservices Architecture**
✅ **Distributed Systems Patterns**
✅ **Performance Optimization**
✅ **Security Implementation**
✅ **Operational Excellence**

**You are now ready for FAANG system design interviews!** 🚀