# Day 8: Caching Fundamentals

## 🎯 Learning Goal
Master caching patterns, cache invalidation strategies, and implement multi-level caching with Redis and Caffeine.

## 📖 Theory (30 min)

### Why Caching Improves Performance
- **Latency Reduction**: Memory access (100ns) vs Database (10ms) = 100x faster
- **Throughput Increase**: Serve more requests with same resources
- **Cost Optimization**: Reduce expensive database queries
- **User Experience**: Sub-second response times

### Cache Patterns

#### 1. Cache-Aside (Lazy Loading)
```
Application → Check Cache → Cache Miss → Query DB → Update Cache → Return Data
```

#### 2. Write-Through
```
Application → Write to Cache → Write to DB → Return Success
```

#### 3. Write-Behind (Write-Back)
```
Application → Write to Cache → Return Success → Async Write to DB
```

#### 4. Refresh-Ahead
```
Cache → Proactively refresh before expiry → Background DB query
```

### Cache Invalidation Strategies
- **TTL (Time To Live)**: Expire after fixed time
- **LRU (Least Recently Used)**: Evict oldest unused items
- **LFU (Least Frequently Used)**: Evict least accessed items
- **Manual Invalidation**: Application-controlled eviction

## 💻 Java Implementation (60 min)

### Multi-Level Cache Architecture

```java
// CacheService.java
@Service
public class CacheService {
    
    private final Cache<String, Object> l1Cache; // Caffeine (local)
    private final RedisTemplate<String, Object> l2Cache; // Redis (distributed)
    private final DatabaseService databaseService;
    
    public CacheService(RedisTemplate<String, Object> redisTemplate, DatabaseService databaseService) {
        this.l2Cache = redisTemplate;
        this.databaseService = databaseService;
        this.l1Cache = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(Duration.ofMinutes(5))
            .recordStats()
            .build();
    }
    
    public <T> T get(String key, Class<T> type) {
        // L1 Cache (local)
        T value = (T) l1Cache.getIfPresent(key);
        if (value != null) {
            recordCacheHit("L1");
            return value;
        }
        
        // L2 Cache (Redis)
        value = (T) l2Cache.opsForValue().get(key);
        if (value != null) {
            l1Cache.put(key, value); // Populate L1
            recordCacheHit("L2");
            return value;
        }
        
        // Database fallback
        value = databaseService.findById(key, type);
        if (value != null) {
            put(key, value, Duration.ofHours(1));
            recordCacheMiss();
        }
        
        return value;
    }
    
    public void put(String key, Object value, Duration ttl) {
        l1Cache.put(key, value);
        l2Cache.opsForValue().set(key, value, ttl);
    }
    
    public void evict(String key) {
        l1Cache.invalidate(key);
        l2Cache.delete(key);
    }
}
```

### Cache-Aside Pattern Implementation

```java
// UserService.java
@Service
public class UserService {
    
    private final UserRepository userRepository;
    private final CacheService cacheService;
    
    public User getUserById(Long userId) {
        String cacheKey = "user:" + userId;
        
        // Try cache first
        User user = cacheService.get(cacheKey, User.class);
        if (user != null) {
            return user;
        }
        
        // Cache miss - query database
        user = userRepository.findById(userId).orElse(null);
        if (user != null) {
            cacheService.put(cacheKey, user, Duration.ofMinutes(30));
        }
        
        return user;
    }
    
    public User updateUser(User user) {
        // Update database
        User updated = userRepository.save(user);
        
        // Invalidate cache
        String cacheKey = "user:" + user.getId();
        cacheService.evict(cacheKey);
        
        return updated;
    }
}
```

### Write-Through Cache Pattern

```java
// ProductService.java
@Service
public class ProductService {
    
    private final ProductRepository productRepository;
    private final RedisTemplate<String, Product> redisTemplate;
    
    public Product createProduct(Product product) {
        // Write to database first
        Product saved = productRepository.save(product);
        
        // Write to cache
        String cacheKey = "product:" + saved.getId();
        redisTemplate.opsForValue().set(cacheKey, saved, Duration.ofHours(2));
        
        return saved;
    }
    
    public Product getProduct(Long productId) {
        String cacheKey = "product:" + productId;
        
        // Check cache
        Product product = redisTemplate.opsForValue().get(cacheKey);
        if (product != null) {
            return product;
        }
        
        // Cache miss
        product = productRepository.findById(productId).orElse(null);
        if (product != null) {
            redisTemplate.opsForValue().set(cacheKey, product, Duration.ofHours(2));
        }
        
        return product;
    }
}
```

## 🎯 Mini Task: Add Cache to URL Shortener

### Current URL Shortener Performance
- Database query per redirect: ~10ms
- Target: <1ms redirect time
- Expected improvement: 10x faster

### Your Implementation

```java
// Enhanced UrlRedirectService.java
@Service
public class EnhancedUrlRedirectService {
    
    private final UrlRepository urlRepository;
    private final Cache<String, String> urlCache;
    private final MeterRegistry meterRegistry;
    
    public EnhancedUrlRedirectService(UrlRepository urlRepository, MeterRegistry meterRegistry) {
        this.urlRepository = urlRepository;
        this.meterRegistry = meterRegistry;
        this.urlCache = Caffeine.newBuilder()
            .maximumSize(100000) // 100K URLs
            .expireAfterWrite(Duration.ofHours(1))
            .recordStats()
            .build();
    }
    
    public String getOriginalUrl(String shortCode) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            // Check cache first
            String cachedUrl = urlCache.getIfPresent(shortCode);
            if (cachedUrl != null) {
                meterRegistry.counter("url.cache.hit").increment();
                return cachedUrl;
            }
            
            // Cache miss - query database
            meterRegistry.counter("url.cache.miss").increment();
            Optional<Url> urlOpt = urlRepository.findByShortCode(shortCode);
            
            if (urlOpt.isPresent()) {
                String originalUrl = urlOpt.get().getOriginalUrl();
                urlCache.put(shortCode, originalUrl);
                return originalUrl;
            }
            
            return null;
            
        } finally {
            sample.stop(Timer.builder("url.redirect.time")
                .description("URL redirect response time")
                .register(meterRegistry));
        }
    }
}
```

### Cache Performance Metrics

```java
// CacheMetricsService.java
@Service
public class CacheMetricsService {
    
    private final MeterRegistry meterRegistry;
    
    @EventListener
    @Scheduled(fixedRate = 30000) // Every 30 seconds
    public void recordCacheStats() {
        CacheStats stats = urlCache.stats();
        
        meterRegistry.gauge("cache.hit.rate", stats.hitRate());
        meterRegistry.gauge("cache.miss.rate", stats.missRate());
        meterRegistry.gauge("cache.eviction.count", stats.evictionCount());
        meterRegistry.gauge("cache.size", urlCache.estimatedSize());
    }
}
```

## 🔧 Performance Lab (30 min)

### Benchmark Cache Performance

```java
// CacheBenchmark.java
@Component
public class CacheBenchmark {
    
    public void benchmarkCachePatterns() {
        int iterations = 10000;
        
        // Benchmark no cache
        long noCacheTime = benchmarkNoCache(iterations);
        
        // Benchmark with cache
        long cacheTime = benchmarkWithCache(iterations);
        
        // Benchmark cache patterns
        long cacheAsideTime = benchmarkCacheAside(iterations);
        long writeThroughTime = benchmarkWriteThrough(iterations);
        
        System.out.printf("No Cache: %dms%n", noCacheTime);
        System.out.printf("With Cache: %dms (%.1fx faster)%n", 
            cacheTime, (double) noCacheTime / cacheTime);
        System.out.printf("Cache-Aside: %dms%n", cacheAsideTime);
        System.out.printf("Write-Through: %dms%n", writeThroughTime);
    }
    
    private long benchmarkNoCache(int iterations) {
        long start = System.currentTimeMillis();
        
        for (int i = 0; i < iterations; i++) {
            // Simulate database query (10ms)
            simulateDbQuery();
        }
        
        return System.currentTimeMillis() - start;
    }
    
    private long benchmarkWithCache(int iterations) {
        Cache<String, String> cache = Caffeine.newBuilder()
            .maximumSize(1000)
            .build();
        
        long start = System.currentTimeMillis();
        
        for (int i = 0; i < iterations; i++) {
            String key = "key" + (i % 100); // 90% cache hit rate
            
            String value = cache.getIfPresent(key);
            if (value == null) {
                value = simulateDbQuery();
                cache.put(key, value);
            }
        }
        
        return System.currentTimeMillis() - start;
    }
    
    private String simulateDbQuery() {
        try {
            Thread.sleep(10); // 10ms database query
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return "database_result";
    }
}
```

### Cache Hit Rate Analysis

Fill in your measurements:

**Without Cache:**
- Average response time: ___ms
- Throughput: ___ requests/second
- Database load: ___% CPU

**With Cache (90% hit rate):**
- Average response time: ___ms
- Throughput: ___ requests/second  
- Database load: ___% CPU
- Performance improvement: ___x

**Cache Configuration:**
- Cache size: ___ entries
- TTL: ___ minutes
- Eviction policy: ___
- Memory usage: ___MB

## 📚 Resources (15 min)
- [Redis Caching Patterns](https://redis.io/docs/manual/patterns/)
- [Caffeine Cache Documentation](https://github.com/ben-manes/caffeine)
- [Spring Cache Abstraction](https://docs.spring.io/spring-framework/docs/current/reference/html/integration.html#cache)

## ✅ Success Criteria
- [ ] Understand all 4 cache patterns
- [ ] Implement multi-level caching
- [ ] Measure 10x performance improvement
- [ ] Configure appropriate TTL and eviction
- [ ] Monitor cache hit rates >90%

**Next**: Day 9 - Advanced Caching (CDN, Deduplication)