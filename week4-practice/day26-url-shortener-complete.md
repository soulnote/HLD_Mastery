# Day 26: URL Shortener - Complete Production System

## 🎯 Learning Goal
Build a complete, production-ready URL shortener with monitoring, security, and deployment automation.

## 📖 System Overview (30 min)

### Production Requirements
- **Scale**: 100M URLs/day, 10B redirects/day
- **Availability**: 99.99% uptime (4.32 minutes downtime/month)
- **Latency**: <50ms redirect time (P95)
- **Security**: Rate limiting, spam protection, DDoS mitigation
- **Monitoring**: Full observability with metrics, logs, traces

### Architecture Evolution
```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│   CDN/WAF       │    │  Load Balancer  │    │  API Gateway    │
│  (CloudFlare)   │───▶│    (nginx)      │───▶│ (Rate Limiting) │
└─────────────────┘    └─────────────────┘    └─────────────────┘
                                                        │
                       ┌─────────────────┐             │
                       │  App Servers    │◀────────────┘
                       │ (Spring Boot)   │
                       └─────────────────┘
                                │
        ┌──────────────────────────────────────────────────────┐
        │                                                      │
        ▼                      ▼                              ▼
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│     Cache       │    │   Database      │    │   Analytics     │
│ (Redis Cluster) │    │ (PostgreSQL)    │    │    (Kafka)      │
└─────────────────┘    └─────────────────┘    └─────────────────┘
```

## 💻 Production Implementation (90 min)

### Enhanced URL Shortener Service

```java
// ProductionUrlShortenerService.java
@Service
@Transactional
public class ProductionUrlShortenerService {
    
    private final UrlRepository urlRepository;
    private final RedisClusterTemplate redisTemplate;
    private final RateLimitingService rateLimitingService;
    private final SecurityService securityService;
    private final AnalyticsService analyticsService;
    private final MeterRegistry meterRegistry;
    
    private static final String CACHE_PREFIX = "url:";
    private static final Duration CACHE_TTL = Duration.ofDays(7);
    
    public ShortenResponse shortenUrl(ShortenRequest request, String clientIp) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            // Rate limiting
            if (!rateLimitingService.isAllowed(clientIp, 100, Duration.ofHours(1))) {
                meterRegistry.counter("url.shortener.rate_limited").increment();
                throw new RateLimitExceededException("Rate limit exceeded");
            }
            
            // Security validation
            securityService.validateUrl(request.getOriginalUrl());
            securityService.checkSpamPatterns(request.getOriginalUrl(), clientIp);
            
            // Check for existing URL
            String urlHash = calculateUrlHash(request.getOriginalUrl());
            Optional<Url> existing = findExistingUrl(urlHash, request.getUserId());
            
            if (existing.isPresent()) {
                meterRegistry.counter("url.shortener.cache_hit").increment();
                return createResponse(existing.get());
            }
            
            // Generate short code with collision handling
            String shortCode = generateUniqueShortCode();
            
            // Create URL entity with metadata
            Url url = createUrlEntity(request, shortCode, urlHash, clientIp);
            url = urlRepository.save(url);
            
            // Multi-level caching
            cacheUrl(shortCode, url);
            
            // Async analytics
            analyticsService.trackUrlCreation(url, clientIp);
            
            meterRegistry.counter("url.shortener.created").increment();
            return createResponse(url);
            
        } finally {
            sample.stop(Timer.builder("url.shortener.creation.time")
                .description("URL shortening time")
                .register(meterRegistry));
        }
    }
    
    public RedirectResponse redirect(String shortCode, HttpServletRequest request) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            // Multi-level cache lookup
            String originalUrl = getCachedUrl(shortCode);
            
            if (originalUrl != null) {
                meterRegistry.counter("url.redirect.cache_hit").increment();
                trackRedirectAsync(shortCode, request);
                return new RedirectResponse(originalUrl, true);
            }
            
            // Database fallback
            Optional<Url> urlOpt = urlRepository.findByShortCodeAndActiveTrue(shortCode);
            
            if (urlOpt.isEmpty()) {
                meterRegistry.counter("url.redirect.not_found").increment();
                throw new UrlNotFoundException("Short URL not found: " + shortCode);
            }
            
            Url url = urlOpt.get();
            
            // Check expiration
            if (isExpired(url)) {
                meterRegistry.counter("url.redirect.expired").increment();
                throw new UrlExpiredException("Short URL has expired");
            }
            
            // Update cache
            cacheUrl(shortCode, url);
            
            // Async tracking
            trackRedirectAsync(shortCode, request);
            updateClickCountAsync(url.getId());
            
            meterRegistry.counter("url.redirect.success").increment();
            return new RedirectResponse(url.getOriginalUrl(), false);
            
        } finally {
            sample.stop(Timer.builder("url.redirect.time")
                .description("URL redirect time")
                .register(meterRegistry));
        }
    }
    
    private String generateUniqueShortCode() {
        int maxAttempts = 5;
        
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            String shortCode = generateShortCode();
            
            if (!urlRepository.existsByShortCode(shortCode)) {
                return shortCode;
            }
            
            meterRegistry.counter("url.shortener.collision").increment();
        }
        
        throw new ShortCodeGenerationException("Failed to generate unique short code");
    }
    
    private void cacheUrl(String shortCode, Url url) {
        try {
            // L1 Cache (Redis)
            String cacheKey = CACHE_PREFIX + shortCode;
            redisTemplate.opsForValue().set(cacheKey, url.getOriginalUrl(), CACHE_TTL);
            
            // L2 Cache (Application-level)
            localCache.put(shortCode, url.getOriginalUrl());
            
        } catch (Exception e) {
            log.warn("Failed to cache URL: {}", shortCode, e);
            meterRegistry.counter("url.cache.error").increment();
        }
    }
}
```

### Production Security Service

```java
// SecurityService.java
@Service
public class SecurityService {
    
    private final Set<String> maliciousDomains;
    private final Pattern suspiciousPatterns;
    private final RedisTemplate<String, String> redisTemplate;
    
    public SecurityService() {
        this.maliciousDomains = loadMaliciousDomains();
        this.suspiciousPatterns = Pattern.compile(
            ".*(phishing|malware|virus|hack|exploit).*", 
            Pattern.CASE_INSENSITIVE
        );
    }
    
    public void validateUrl(String url) {
        // Basic URL validation
        if (!isValidUrl(url)) {
            throw new InvalidUrlException("Invalid URL format");
        }
        
        // Check against malicious domains
        String domain = extractDomain(url);
        if (maliciousDomains.contains(domain.toLowerCase())) {
            throw new SecurityException("Malicious domain detected: " + domain);
        }
        
        // Pattern-based detection
        if (suspiciousPatterns.matcher(url).matches()) {
            throw new SecurityException("Suspicious URL pattern detected");
        }
        
        // Length validation
        if (url.length() > 2048) {
            throw new InvalidUrlException("URL too long");
        }
    }
    
    public void checkSpamPatterns(String url, String clientIp) {
        String key = "spam_check:" + clientIp;
        
        // Check submission rate
        String count = redisTemplate.opsForValue().get(key);
        int submissions = count != null ? Integer.parseInt(count) : 0;
        
        if (submissions > 50) { // 50 URLs per hour
            throw new SpamDetectedException("Spam detected from IP: " + clientIp);
        }
        
        // Increment counter
        redisTemplate.opsForValue().set(key, String.valueOf(submissions + 1), Duration.ofHours(1));
        
        // Check for duplicate URLs from same IP
        String urlKey = "url_ip:" + calculateHash(url + clientIp);
        if (redisTemplate.hasKey(urlKey)) {
            throw new DuplicateSubmissionException("Duplicate URL submission");
        }
        
        redisTemplate.opsForValue().set(urlKey, "1", Duration.ofMinutes(10));
    }
}
```

### Rate Limiting Service

```java
// RateLimitingService.java
@Service
public class RateLimitingService {
    
    private final RedisTemplate<String, String> redisTemplate;
    private final MeterRegistry meterRegistry;
    
    public boolean isAllowed(String clientId, int maxRequests, Duration window) {
        String key = "rate_limit:" + clientId;
        String windowKey = key + ":" + getCurrentWindow(window);
        
        try {
            // Sliding window counter
            String currentCount = redisTemplate.opsForValue().get(windowKey);
            int requests = currentCount != null ? Integer.parseInt(currentCount) : 0;
            
            if (requests >= maxRequests) {
                meterRegistry.counter("rate_limit.exceeded", "client", clientId).increment();
                return false;
            }
            
            // Increment counter
            redisTemplate.opsForValue().increment(windowKey);
            redisTemplate.expire(windowKey, window);
            
            meterRegistry.counter("rate_limit.allowed", "client", clientId).increment();
            return true;
            
        } catch (Exception e) {
            log.error("Rate limiting error for client: {}", clientId, e);
            // Fail open - allow request if rate limiting fails
            return true;
        }
    }
    
    public RateLimitInfo getRateLimitInfo(String clientId, Duration window) {
        String windowKey = "rate_limit:" + clientId + ":" + getCurrentWindow(window);
        String currentCount = redisTemplate.opsForValue().get(windowKey);
        int requests = currentCount != null ? Integer.parseInt(currentCount) : 0;
        
        Long ttl = redisTemplate.getExpire(windowKey, TimeUnit.SECONDS);
        
        return RateLimitInfo.builder()
            .requestsUsed(requests)
            .windowResetTime(Instant.now().plusSeconds(ttl != null ? ttl : 0))
            .build();
    }
    
    private long getCurrentWindow(Duration window) {
        return Instant.now().getEpochSecond() / window.getSeconds();
    }
}
```

### Comprehensive Monitoring

```java
// MonitoringService.java
@Service
public class MonitoringService {
    
    private final MeterRegistry meterRegistry;
    private final Tracer tracer;
    
    @EventListener
    public void handleUrlCreated(UrlCreatedEvent event) {
        // Custom metrics
        meterRegistry.counter("business.urls.created",
            "user_type", event.getUserType(),
            "source", event.getSource()).increment();
        
        meterRegistry.gauge("business.urls.total", urlRepository.count());
    }
    
    @EventListener
    public void handleUrlRedirect(UrlRedirectEvent event) {
        meterRegistry.counter("business.redirects.total",
            "cache_hit", String.valueOf(event.isCacheHit())).increment();
        
        meterRegistry.timer("business.redirect.latency",
            "cache_hit", String.valueOf(event.isCacheHit()))
            .record(event.getLatency(), TimeUnit.MILLISECONDS);
    }
    
    @Scheduled(fixedRate = 60000) // Every minute
    public void recordSystemMetrics() {
        // Database connection pool
        HikariDataSource dataSource = (HikariDataSource) this.dataSource;
        meterRegistry.gauge("db.connections.active", dataSource.getHikariPoolMXBean().getActiveConnections());
        meterRegistry.gauge("db.connections.idle", dataSource.getHikariPoolMXBean().getIdleConnections());
        
        // Redis connection pool
        JedisPool jedisPool = (JedisPool) redisTemplate.getConnectionFactory();
        meterRegistry.gauge("redis.connections.active", jedisPool.getNumActive());
        meterRegistry.gauge("redis.connections.idle", jedisPool.getNumIdle());
        
        // JVM metrics
        MemoryMXBean memoryBean = ManagementFactory.getMemoryMXBean();
        MemoryUsage heapUsage = memoryBean.getHeapMemoryUsage();
        meterRegistry.gauge("jvm.memory.heap.used", heapUsage.getUsed());
        meterRegistry.gauge("jvm.memory.heap.max", heapUsage.getMax());
    }
}
```

## 🎯 Production Deployment (60 min)

### Docker Production Configuration

```dockerfile
# Dockerfile.prod
FROM openjdk:17-jre-slim

# Security: Create non-root user
RUN groupadd -r appuser && useradd -r -g appuser appuser

# Install security updates
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Copy application
COPY target/url-shortener-*.jar app.jar
RUN chown appuser:appuser app.jar

# Switch to non-root user
USER appuser

# Health check
HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --retries=3 \
  CMD curl -f http://localhost:8080/actuator/health || exit 1

# JVM optimizations for production
ENV JAVA_OPTS="-Xms2g -Xmx4g -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -XX:+HeapDumpOnOutOfMemoryError"

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
```

### Kubernetes Deployment

```yaml
# k8s-deployment.yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: url-shortener
  labels:
    app: url-shortener
spec:
  replicas: 5
  strategy:
    type: RollingUpdate
    rollingUpdate:
      maxSurge: 2
      maxUnavailable: 1
  selector:
    matchLabels:
      app: url-shortener
  template:
    metadata:
      labels:
        app: url-shortener
    spec:
      containers:
      - name: url-shortener
        image: url-shortener:latest
        ports:
        - containerPort: 8080
        env:
        - name: SPRING_PROFILES_ACTIVE
          value: "prod"
        - name: DB_HOST
          valueFrom:
            secretKeyRef:
              name: db-secret
              key: host
        resources:
          requests:
            memory: "2Gi"
            cpu: "1000m"
          limits:
            memory: "4Gi"
            cpu: "2000m"
        livenessProbe:
          httpGet:
            path: /actuator/health
            port: 8080
          initialDelaySeconds: 60
          periodSeconds: 30
        readinessProbe:
          httpGet:
            path: /actuator/health/readiness
            port: 8080
          initialDelaySeconds: 30
          periodSeconds: 10

---
apiVersion: v1
kind: Service
metadata:
  name: url-shortener-service
spec:
  selector:
    app: url-shortener
  ports:
  - port: 80
    targetPort: 8080
  type: LoadBalancer

---
apiVersion: autoscaling/v2
kind: HorizontalPodAutoscaler
metadata:
  name: url-shortener-hpa
spec:
  scaleTargetRef:
    apiVersion: apps/v1
    kind: Deployment
    name: url-shortener
  minReplicas: 5
  maxReplicas: 50
  metrics:
  - type: Resource
    resource:
      name: cpu
      target:
        type: Utilization
        averageUtilization: 70
  - type: Resource
    resource:
      name: memory
      target:
        type: Utilization
        averageUtilization: 80
```

### Production Configuration

```yaml
# application-prod.yml
spring:
  datasource:
    url: jdbc:postgresql://${DB_HOST}:5432/${DB_NAME}
    username: ${DB_USER}
    password: ${DB_PASSWORD}
    hikari:
      maximum-pool-size: 50
      minimum-idle: 10
      connection-timeout: 30000
      idle-timeout: 600000
      max-lifetime: 1800000
      leak-detection-threshold: 60000

  redis:
    cluster:
      nodes: ${REDIS_CLUSTER_NODES}
    timeout: 2000ms
    lettuce:
      pool:
        max-active: 20
        max-idle: 10
        min-idle: 5

  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS}
    producer:
      acks: all
      retries: 3
      batch-size: 32768
      linger-ms: 10
      compression-type: snappy

logging:
  level:
    com.urlshortener: INFO
    org.springframework.web: WARN
  pattern:
    console: "%d{yyyy-MM-dd HH:mm:ss} [%thread] %-5level [%X{traceId},%X{spanId}] %logger{36} - %msg%n"

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus
  endpoint:
    health:
      show-details: when-authorized
  metrics:
    export:
      prometheus:
        enabled: true
    distribution:
      percentiles:
        http.server.requests: 0.5, 0.95, 0.99
        url.redirect.time: 0.5, 0.95, 0.99

# Custom application properties
app:
  rate-limiting:
    default-limit: 1000
    premium-limit: 10000
  security:
    malicious-domains-file: classpath:malicious-domains.txt
  cache:
    ttl: 7d
    max-size: 1000000
```

## 🔧 Performance Testing (30 min)

### Load Testing with JMeter

```java
// LoadTestController.java
@RestController
@RequestMapping("/load-test")
public class LoadTestController {
    
    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("OK");
    }
    
    @PostMapping("/urls/batch")
    public ResponseEntity<List<ShortenResponse>> createBatchUrls(
            @RequestBody List<ShortenRequest> requests) {
        
        List<ShortenResponse> responses = requests.parallelStream()
            .map(urlShortenerService::shortenUrl)
            .collect(Collectors.toList());
        
        return ResponseEntity.ok(responses);
    }
}
```

### Performance Benchmarks

Target performance metrics:
- **Throughput**: 10,000 requests/second
- **Latency**: P95 < 50ms, P99 < 100ms
- **Availability**: 99.99% uptime
- **Error Rate**: < 0.01%

## 📊 Monitoring Dashboard

### Grafana Dashboard Configuration

Key metrics to monitor:
- Request rate and latency percentiles
- Error rates by endpoint
- Database connection pool utilization
- Redis cache hit rates
- JVM memory and GC metrics
- Business metrics (URLs created, redirects)

## ✅ Success Criteria

### Functional Requirements
- [ ] Handle 100M URL creations per day
- [ ] Serve 10B redirects per day
- [ ] Maintain <50ms P95 redirect latency
- [ ] Implement comprehensive security measures
- [ ] Provide real-time analytics

### Non-Functional Requirements
- [ ] 99.99% availability with proper monitoring
- [ ] Horizontal scaling with Kubernetes
- [ ] Complete observability (metrics, logs, traces)
- [ ] Security hardening and rate limiting
- [ ] Automated deployment pipeline

### Production Readiness
- [ ] Docker containerization
- [ ] Kubernetes deployment manifests
- [ ] Comprehensive monitoring and alerting
- [ ] Load testing and performance validation
- [ ] Security scanning and compliance

**Next**: Day 27 - Fraud Detection System