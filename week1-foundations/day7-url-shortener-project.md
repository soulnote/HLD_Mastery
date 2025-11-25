# Day 7: URL Shortener Project (Weekly Capstone)

## 🎯 Project Goal
Design and implement a complete URL shortener system (like bit.ly) applying all Week 1 concepts.

## 📋 Project Requirements

### Functional Requirements
- [ ] Shorten long URLs to 6-8 character codes
- [ ] Redirect short URLs to original URLs
- [ ] Custom aliases (optional)
- [ ] URL expiration (TTL)
- [ ] Click analytics and statistics
- [ ] User accounts and URL management
- [ ] Bulk URL shortening API

### Non-Functional Requirements
- [ ] **Scale**: 100M URLs shortened per day
- [ ] **Read/Write Ratio**: 100:1 (more redirects than creates)
- [ ] **Latency**: Redirect < 100ms, Create < 500ms
- [ ] **Availability**: 99.9% uptime
- [ ] **Storage**: 5 years retention
- [ ] **Security**: Rate limiting, spam protection

## 🏗️ System Design

### High-Level Architecture
```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│   Client Apps   │    │   Load Balancer │    │   Web Servers   │
│                 │───▶│    (nginx)      │───▶│  (Spring Boot)  │
│ Web, Mobile,API │    │                 │    │                 │
└─────────────────┘    └─────────────────┘    └─────────────────┘
                                                        │
                       ┌─────────────────┐             │
                       │     Cache       │◀────────────┘
                       │    (Redis)      │
                       └─────────────────┘
                                │
                       ┌─────────────────┐
                       │    Database     │
                       │  (PostgreSQL)   │
                       └─────────────────┘
```

### Database Schema
```sql
-- URLs table
CREATE TABLE urls (
    id BIGSERIAL PRIMARY KEY,
    short_code VARCHAR(8) UNIQUE NOT NULL,
    original_url TEXT NOT NULL,
    user_id BIGINT,
    created_at TIMESTAMP DEFAULT NOW(),
    expires_at TIMESTAMP,
    is_active BOOLEAN DEFAULT TRUE,
    click_count BIGINT DEFAULT 0
);

-- Users table  
CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) UNIQUE NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at TIMESTAMP DEFAULT NOW(),
    is_active BOOLEAN DEFAULT TRUE
);

-- Analytics table
CREATE TABLE url_analytics (
    id BIGSERIAL PRIMARY KEY,
    url_id BIGINT REFERENCES urls(id),
    clicked_at TIMESTAMP DEFAULT NOW(),
    ip_address INET,
    user_agent TEXT,
    referer TEXT,
    country VARCHAR(2),
    city VARCHAR(100)
);

-- Indexes for performance
CREATE INDEX idx_urls_short_code ON urls(short_code);
CREATE INDEX idx_urls_user_id ON urls(user_id);
CREATE INDEX idx_analytics_url_id ON url_analytics(url_id);
CREATE INDEX idx_analytics_clicked_at ON url_analytics(clicked_at);
```

## 💻 Implementation (90 min)

### 1. URL Shortening Service

```java
// UrlShortenerService.java
@Service
@Transactional
public class UrlShortenerService {
    
    private final UrlRepository urlRepository;
    private final RedisTemplate<String, String> redisTemplate;
    private final Base62Encoder encoder;
    
    private static final String CACHE_PREFIX = "url:";
    private static final Duration CACHE_TTL = Duration.ofHours(24);
    
    public UrlShortenerService(UrlRepository urlRepository, 
                              RedisTemplate<String, String> redisTemplate) {
        this.urlRepository = urlRepository;
        this.redisTemplate = redisTemplate;
        this.encoder = new Base62Encoder();
    }
    
    public ShortenResponse shortenUrl(ShortenRequest request) {
        // Validate URL
        if (!isValidUrl(request.getOriginalUrl())) {
            throw new InvalidUrlException("Invalid URL format");
        }
        
        // Check if URL already exists for this user
        Optional<Url> existing = urlRepository.findByOriginalUrlAndUserId(
            request.getOriginalUrl(), request.getUserId());
        
        if (existing.isPresent() && existing.get().isActive()) {
            return new ShortenResponse(existing.get().getShortCode(), 
                                     existing.get().getOriginalUrl());
        }
        
        // Generate short code
        String shortCode = request.getCustomAlias() != null ? 
            request.getCustomAlias() : generateShortCode();
        
        // Check if short code is available
        if (urlRepository.existsByShortCode(shortCode)) {
            if (request.getCustomAlias() != null) {
                throw new AliasAlreadyExistsException("Custom alias already exists");
            }
            // Retry with new code
            shortCode = generateShortCode();
        }
        
        // Create URL entity
        Url url = new Url();
        url.setShortCode(shortCode);
        url.setOriginalUrl(request.getOriginalUrl());
        url.setUserId(request.getUserId());
        url.setExpiresAt(request.getExpiresAt());
        
        // Save to database
        url = urlRepository.save(url);
        
        // Cache the mapping
        cacheUrlMapping(shortCode, request.getOriginalUrl());
        
        return new ShortenResponse(shortCode, request.getOriginalUrl());
    }
    
    private String generateShortCode() {
        // Use timestamp + random for uniqueness
        long timestamp = System.currentTimeMillis();
        int random = ThreadLocalRandom.current().nextInt(1000, 9999);
        long combined = timestamp * 10000 + random;
        
        return encoder.encode(combined).substring(0, 6);
    }
    
    private void cacheUrlMapping(String shortCode, String originalUrl) {
        String cacheKey = CACHE_PREFIX + shortCode;
        redisTemplate.opsForValue().set(cacheKey, originalUrl, CACHE_TTL);
    }
    
    private boolean isValidUrl(String url) {
        try {
            new URL(url);
            return url.startsWith("http://") || url.startsWith("https://");
        } catch (MalformedURLException e) {
            return false;
        }
    }
}
```

### 2. URL Redirect Service

```java
// UrlRedirectService.java
@Service
public class UrlRedirectService {
    
    private final UrlRepository urlRepository;
    private final RedisTemplate<String, String> redisTemplate;
    private final AnalyticsService analyticsService;
    
    private static final String CACHE_PREFIX = "url:";
    
    public RedirectResponse getOriginalUrl(String shortCode, HttpServletRequest request) {
        // Try cache first (fast path)
        String cachedUrl = getCachedUrl(shortCode);
        if (cachedUrl != null) {
            // Async analytics tracking
            trackClickAsync(shortCode, request);
            return new RedirectResponse(cachedUrl, true);
        }
        
        // Cache miss - query database
        Optional<Url> urlOpt = urlRepository.findByShortCodeAndIsActiveTrue(shortCode);
        
        if (urlOpt.isEmpty()) {
            throw new UrlNotFoundException("Short URL not found");
        }
        
        Url url = urlOpt.get();
        
        // Check expiration
        if (url.getExpiresAt() != null && url.getExpiresAt().isBefore(Instant.now())) {
            throw new UrlExpiredException("Short URL has expired");
        }
        
        // Update cache
        cacheUrlMapping(shortCode, url.getOriginalUrl());
        
        // Track analytics
        trackClickAsync(shortCode, request);
        
        // Update click count (async)
        updateClickCountAsync(url.getId());
        
        return new RedirectResponse(url.getOriginalUrl(), false);
    }
    
    private String getCachedUrl(String shortCode) {
        String cacheKey = CACHE_PREFIX + shortCode;
        return redisTemplate.opsForValue().get(cacheKey);
    }
    
    @Async
    private void trackClickAsync(String shortCode, HttpServletRequest request) {
        try {
            analyticsService.trackClick(shortCode, request);
        } catch (Exception e) {
            // Don't fail redirect for analytics errors
            log.warn("Failed to track analytics for {}: {}", shortCode, e.getMessage());
        }
    }
    
    @Async
    private void updateClickCountAsync(Long urlId) {
        try {
            urlRepository.incrementClickCount(urlId);
        } catch (Exception e) {
            log.warn("Failed to update click count for URL {}: {}", urlId, e.getMessage());
        }
    }
}
```

### 3. Analytics Service

```java
// AnalyticsService.java
@Service
public class AnalyticsService {
    
    private final UrlAnalyticsRepository analyticsRepository;
    private final GeoLocationService geoLocationService;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    
    public void trackClick(String shortCode, HttpServletRequest request) {
        // Extract request information
        String ipAddress = getClientIpAddress(request);
        String userAgent = request.getHeader("User-Agent");
        String referer = request.getHeader("Referer");
        
        // Get geo location (async)
        GeoLocation location = geoLocationService.getLocation(ipAddress);
        
        // Create analytics event
        ClickEvent event = new ClickEvent();
        event.setShortCode(shortCode);
        event.setIpAddress(ipAddress);
        event.setUserAgent(userAgent);
        event.setReferer(referer);
        event.setCountry(location.getCountry());
        event.setCity(location.getCity());
        event.setTimestamp(Instant.now());
        
        // Send to Kafka for async processing
        kafkaTemplate.send("url-clicks", event);
    }
    
    @KafkaListener(topics = "url-clicks")
    public void processClickEvent(ClickEvent event) {
        try {
            // Get URL ID from short code
            Optional<Url> urlOpt = urlRepository.findByShortCode(event.getShortCode());
            if (urlOpt.isEmpty()) {
                return;
            }
            
            // Save analytics data
            UrlAnalytics analytics = new UrlAnalytics();
            analytics.setUrlId(urlOpt.get().getId());
            analytics.setClickedAt(event.getTimestamp());
            analytics.setIpAddress(event.getIpAddress());
            analytics.setUserAgent(event.getUserAgent());
            analytics.setReferer(event.getReferer());
            analytics.setCountry(event.getCountry());
            analytics.setCity(event.getCity());
            
            analyticsRepository.save(analytics);
            
        } catch (Exception e) {
            log.error("Failed to process click event: {}", event, e);
            // Could implement retry logic or dead letter queue
        }
    }
    
    public AnalyticsResponse getUrlAnalytics(String shortCode, Long userId) {
        // Verify ownership
        Optional<Url> urlOpt = urlRepository.findByShortCodeAndUserId(shortCode, userId);
        if (urlOpt.isEmpty()) {
            throw new UnauthorizedException("URL not found or access denied");
        }
        
        Long urlId = urlOpt.get().getId();
        
        // Get analytics data
        List<UrlAnalytics> analytics = analyticsRepository.findByUrlIdOrderByClickedAtDesc(urlId);
        
        // Aggregate statistics
        Map<String, Long> clicksByCountry = analytics.stream()
            .collect(Collectors.groupingBy(
                UrlAnalytics::getCountry, 
                Collectors.counting()));
        
        Map<String, Long> clicksByDay = analytics.stream()
            .collect(Collectors.groupingBy(
                a -> a.getClickedAt().truncatedTo(ChronoUnit.DAYS).toString(),
                Collectors.counting()));
        
        return new AnalyticsResponse(
            analytics.size(),
            clicksByCountry,
            clicksByDay,
            analytics.stream().limit(100).collect(Collectors.toList())
        );
    }
}
```

### 4. REST Controllers

```java
// UrlController.java
@RestController
@RequestMapping("/api/v1/urls")
@Validated
public class UrlController {
    
    private final UrlShortenerService shortenerService;
    private final UrlRedirectService redirectService;
    private final AnalyticsService analyticsService;
    
    @PostMapping("/shorten")
    public ResponseEntity<ShortenResponse> shortenUrl(
            @Valid @RequestBody ShortenRequest request,
            Authentication auth) {
        
        Long userId = getUserId(auth);
        request.setUserId(userId);
        
        ShortenResponse response = shortenerService.shortenUrl(request);
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/{shortCode}")
    public ResponseEntity<Void> redirectUrl(
            @PathVariable String shortCode,
            HttpServletRequest request) {
        
        RedirectResponse redirect = redirectService.getOriginalUrl(shortCode, request);
        
        return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY)
            .location(URI.create(redirect.getOriginalUrl()))
            .build();
    }
    
    @GetMapping("/{shortCode}/analytics")
    public ResponseEntity<AnalyticsResponse> getAnalytics(
            @PathVariable String shortCode,
            Authentication auth) {
        
        Long userId = getUserId(auth);
        AnalyticsResponse analytics = analyticsService.getUrlAnalytics(shortCode, userId);
        
        return ResponseEntity.ok(analytics);
    }
    
    @GetMapping("/user/{userId}")
    public ResponseEntity<List<UrlResponse>> getUserUrls(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        
        // Verify user can access these URLs
        if (!canAccessUserUrls(userId, auth)) {
            throw new UnauthorizedException("Access denied");
        }
        
        Pageable pageable = PageRequest.of(page, size);
        List<UrlResponse> urls = shortenerService.getUserUrls(userId, pageable);
        
        return ResponseEntity.ok(urls);
    }
}
```

## 🎯 Your Implementation Tasks

### Task 1: Complete the Base62 Encoder
```java
// Base62Encoder.java
public class Base62Encoder {
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int BASE = ALPHABET.length();
    
    public String encode(long number) {
        // TODO: Implement base62 encoding
        // Convert number to base62 string using ALPHABET
    }
    
    public long decode(String encoded) {
        // TODO: Implement base62 decoding  
        // Convert base62 string back to number
    }
}
```

### Task 2: Implement Rate Limiting
```java
// RateLimitingService.java
@Service
public class RateLimitingService {
    
    private final RedisTemplate<String, String> redisTemplate;
    
    public boolean isAllowed(String clientId, int maxRequests, Duration window) {
        // TODO: Implement sliding window rate limiting
        // Use Redis for distributed rate limiting
        // Return true if request is allowed, false if rate limited
    }
}
```

### Task 3: Add Caching Strategy
```java
// CacheConfig.java
@Configuration
@EnableCaching
public class CacheConfig {
    
    @Bean
    public CacheManager cacheManager() {
        // TODO: Configure Redis cache manager
        // Set appropriate TTL for different cache types
        // Configure cache eviction policies
    }
}
```

### Task 4: Performance Testing
```java
// UrlShortenerBenchmark.java
@Component
public class UrlShortenerBenchmark {
    
    public void benchmarkSystem() {
        // TODO: Implement performance tests
        // Test URL shortening throughput
        // Test redirect latency
        // Test under concurrent load
        // Measure cache hit rates
    }
}
```

## 📊 Performance Analysis

### Expected Metrics
Fill in your performance targets:

**Throughput:**
- URL creation: _____ requests/second
- URL redirects: _____ requests/second
- Peak load handling: _____ concurrent users

**Latency:**
- Cache hit redirect: < ___ms
- Cache miss redirect: < ___ms  
- URL creation: < ___ms

**Storage:**
- URLs per day: 100M
- Storage per URL: ~___bytes
- Daily storage growth: ___GB
- 5-year storage requirement: ___TB

**Cache Performance:**
- Cache hit rate: > ___%
- Cache memory usage: ___GB
- Cache eviction rate: < ___%

## 🔧 Deployment Configuration

### Docker Compose Setup
```yaml
# docker-compose.yml
version: '3.8'
services:
  app:
    build: .
    ports:
      - "8080:8080"
    environment:
      - SPRING_PROFILES_ACTIVE=docker
      - DB_HOST=postgres
      - REDIS_HOST=redis
      - KAFKA_BOOTSTRAP_SERVERS=kafka:9092
    depends_on:
      - postgres
      - redis
      - kafka

  postgres:
    image: postgres:15
    environment:
      POSTGRES_DB: urlshortener
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD: secret
    volumes:
      - postgres_data:/var/lib/postgresql/data
      - ./init.sql:/docker-entrypoint-initdb.d/init.sql

  redis:
    image: redis:7-alpine
    command: redis-server --maxmemory 256mb --maxmemory-policy allkeys-lru

  kafka:
    image: confluentinc/cp-kafka:latest
    environment:
      KAFKA_ZOOKEEPER_CONNECT: zookeeper:2181
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://kafka:9092
    depends_on:
      - zookeeper

volumes:
  postgres_data:
```

## ✅ Success Criteria

### Functional Requirements
- [ ] URLs can be shortened and redirected successfully
- [ ] Custom aliases work correctly
- [ ] URL expiration is enforced
- [ ] Analytics data is captured and displayed
- [ ] User authentication and authorization work
- [ ] Rate limiting prevents abuse

### Non-Functional Requirements  
- [ ] System handles 1000+ concurrent requests
- [ ] Redirect latency < 100ms (95th percentile)
- [ ] Cache hit rate > 80%
- [ ] Database queries are optimized
- [ ] System is horizontally scalable
- [ ] Proper error handling and logging

### Code Quality
- [ ] Clean, readable, and well-documented code
- [ ] Comprehensive unit and integration tests
- [ ] Proper exception handling
- [ ] Security best practices implemented
- [ ] Performance monitoring in place

## 📚 Additional Resources
- [System Design: URL Shortener](https://www.educative.io/courses/grokking-the-system-design-interview/m2ygV4E81AR)
- [Bitly Architecture](https://word.bitly.com/post/80814816264/how-does-bitly-work)
- [Base62 Encoding Explained](https://stackoverflow.com/questions/742013/how-to-code-a-url-shortener)

## 🎉 Week 1 Completion

Congratulations! You've completed Week 1 and built a production-ready URL shortener system. You've applied:

- ✅ Requirements analysis and SLA definition
- ✅ Multi-tier deployment architecture  
- ✅ Synchronous and asynchronous communication
- ✅ Multiple network protocols
- ✅ Message queuing and data encoding
- ✅ Caching and performance optimization

**Next Week**: Performance & Data Store Internals - We'll dive deep into caching strategies, queue architectures, and database internals to optimize your system further!