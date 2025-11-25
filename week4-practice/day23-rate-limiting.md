# Day 23: Rate Limiting & Traffic Control

## 🎯 Learning Goal
Implement advanced rate limiting algorithms, build traffic shaping systems, and protect services from abuse.

## 📖 Theory (30 min)

### Rate Limiting Algorithms
1. **Token Bucket**: Smooth traffic bursts
2. **Leaky Bucket**: Constant output rate
3. **Fixed Window**: Simple time-based limits
4. **Sliding Window**: More accurate than fixed
5. **Sliding Window Log**: Most accurate, memory intensive

### Rate Limiting Strategies
- **User-based**: Per user limits
- **IP-based**: Per IP address limits
- **API Key-based**: Per application limits
- **Global**: System-wide limits
- **Distributed**: Across multiple servers

## 💻 Java Implementation (60 min)

### Redis-based Distributed Rate Limiter

```java
@Component
public class DistributedRateLimiter {
    
    private final RedisTemplate<String, String> redisTemplate;
    
    public DistributedRateLimiter(RedisTemplate<String, String> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }
    
    public boolean isAllowed(String key, int limit, Duration window) {
        String script = """
            local key = KEYS[1]
            local window = tonumber(ARGV[1])
            local limit = tonumber(ARGV[2])
            local current_time = tonumber(ARGV[3])
            
            -- Remove expired entries
            redis.call('ZREMRANGEBYSCORE', key, 0, current_time - window)
            
            -- Count current requests
            local current_requests = redis.call('ZCARD', key)
            
            if current_requests < limit then
                -- Add current request
                redis.call('ZADD', key, current_time, current_time)
                redis.call('EXPIRE', key, window)
                return 1
            else
                return 0
            end
            """;
        
        Long result = redisTemplate.execute(
            RedisScript.of(script, Long.class),
            Collections.singletonList(key),
            String.valueOf(window.toMillis()),
            String.valueOf(limit),
            String.valueOf(System.currentTimeMillis())
        );
        
        return result != null && result == 1;
    }
}
```

### Token Bucket Implementation

```java
@Component
public class TokenBucketRateLimiter {
    
    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
    
    @PostConstruct
    public void init() {
        // Refill tokens every second
        scheduler.scheduleAtFixedRate(this::refillBuckets, 1, 1, TimeUnit.SECONDS);
    }
    
    public boolean tryConsume(String key, int tokens, int capacity, int refillRate) {
        TokenBucket bucket = buckets.computeIfAbsent(key, 
            k -> new TokenBucket(capacity, refillRate));
        
        return bucket.tryConsume(tokens);
    }
    
    private void refillBuckets() {
        buckets.values().forEach(TokenBucket::refill);
    }
    
    private static class TokenBucket {
        private final int capacity;
        private final int refillRate;
        private volatile int tokens;
        private volatile long lastRefill;
        
        public TokenBucket(int capacity, int refillRate) {
            this.capacity = capacity;
            this.refillRate = refillRate;
            this.tokens = capacity;
            this.lastRefill = System.currentTimeMillis();
        }
        
        public synchronized boolean tryConsume(int tokensToConsume) {
            refill();
            
            if (tokens >= tokensToConsume) {
                tokens -= tokensToConsume;
                return true;
            }
            return false;
        }
        
        public synchronized void refill() {
            long now = System.currentTimeMillis();
            long timePassed = now - lastRefill;
            
            if (timePassed >= 1000) { // 1 second
                int tokensToAdd = (int) (timePassed / 1000) * refillRate;
                tokens = Math.min(capacity, tokens + tokensToAdd);
                lastRefill = now;
            }
        }
    }
}
```

### Rate Limiting Filter

```java
@Component
@Order(1)
public class RateLimitingFilter implements Filter {
    
    private final DistributedRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    
    public RateLimitingFilter(DistributedRateLimiter rateLimiter, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }
    
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) 
            throws IOException, ServletException {
        
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        
        String clientId = getClientId(httpRequest);
        String endpoint = httpRequest.getRequestURI();
        
        RateLimitConfig config = getRateLimitConfig(endpoint);
        String key = String.format("rate_limit:%s:%s", clientId, endpoint);
        
        if (!rateLimiter.isAllowed(key, config.getLimit(), config.getWindow())) {
            sendRateLimitResponse(httpResponse, config);
            return;
        }
        
        chain.doFilter(request, response);
    }
    
    private void sendRateLimitResponse(HttpServletResponse response, RateLimitConfig config) 
            throws IOException {
        response.setStatus(429);
        response.setContentType("application/json");
        
        Map<String, Object> errorResponse = Map.of(
            "error", "Rate limit exceeded",
            "limit", config.getLimit(),
            "window", config.getWindow().toSeconds(),
            "retry_after", config.getWindow().toSeconds()
        );
        
        response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
    }
}
```

## 🎯 Mini-Tasks (30 min)

1. **Implement Sliding Window Counter**: More memory efficient than log
2. **Add Rate Limit Headers**: X-RateLimit-Limit, X-RateLimit-Remaining
3. **Create Admin Override**: Bypass rate limits for admin users
4. **Build Rate Limit Dashboard**: Monitor usage patterns

## 🏆 Success Criteria
- [ ] Handle 10,000+ requests/second with rate limiting
- [ ] Implement 4 different algorithms
- [ ] Add distributed coordination
- [ ] Create monitoring dashboard