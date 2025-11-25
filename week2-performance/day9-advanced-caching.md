# Day 9: Advanced Caching

## 🎯 Learning Goal
Master CDN concepts, implement deduplication caching, and build metadata caching for Netflix-like systems.

## 📖 Theory (30 min)

### Content Delivery Network (CDN)
- **Edge Locations**: Servers close to users (reduce latency)
- **Cache Hierarchy**: Origin → Regional → Edge caches
- **Cache Control**: HTTP headers for cache behavior
- **Invalidation**: Purge content across all edge locations

### Deduplication Cache
- **Purpose**: Store identical content once
- **Hash-based**: Content hash as cache key
- **Storage Savings**: 60-80% reduction for similar content
- **Use Cases**: File uploads, image thumbnails, video segments

### Metadata Cache
- **Hot Data**: Frequently accessed metadata
- **Hierarchical**: User → Video → Episode metadata
- **Precomputation**: Cache expensive aggregations
- **Consistency**: Balance freshness vs performance

## 💻 Java Implementation (60 min)

### CDN Simulation with Spring Boot

```java
// CDNService.java
@Service
public class CDNService {
    
    private final Map<String, Cache<String, byte[]>> edgeCaches;
    private final FileStorageService originStorage;
    
    public CDNService(FileStorageService originStorage) {
        this.originStorage = originStorage;
        this.edgeCaches = Map.of(
            "us-east", createEdgeCache(),
            "us-west", createEdgeCache(),
            "eu-west", createEdgeCache(),
            "ap-south", createEdgeCache()
        );
    }
    
    public byte[] getContent(String contentId, String userRegion) {
        Cache<String, byte[]> edgeCache = edgeCaches.get(userRegion);
        
        // Check edge cache
        byte[] content = edgeCache.getIfPresent(contentId);
        if (content != null) {
            recordCacheHit("edge", userRegion);
            return content;
        }
        
        // Cache miss - fetch from origin
        content = originStorage.getContent(contentId);
        if (content != null) {
            edgeCache.put(contentId, content);
            recordCacheMiss("edge", userRegion);
        }
        
        return content;
    }
    
    public void invalidateContent(String contentId) {
        // Invalidate across all edge locations
        edgeCaches.values().forEach(cache -> cache.invalidate(contentId));
    }
    
    private Cache<String, byte[]> createEdgeCache() {
        return Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(Duration.ofHours(24))
            .recordStats()
            .build();
    }
}
```

### Deduplication Cache for Netflix Thumbnails

```java
// ThumbnailDeduplicationService.java
@Service
public class ThumbnailDeduplicationService {
    
    private final RedisTemplate<String, byte[]> redisTemplate;
    private final MessageDigest sha256;
    
    public ThumbnailDeduplicationService(RedisTemplate<String, byte[]> redisTemplate) {
        this.redisTemplate = redisTemplate;
        try {
            this.sha256 = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
    
    public String storeThumbnail(byte[] thumbnailData) {
        // Calculate content hash
        String contentHash = calculateHash(thumbnailData);
        String cacheKey = "thumbnail:" + contentHash;
        
        // Check if already exists
        if (redisTemplate.hasKey(cacheKey)) {
            recordDeduplication(contentHash);
            return contentHash; // Return existing hash
        }
        
        // Store new thumbnail
        redisTemplate.opsForValue().set(cacheKey, thumbnailData, Duration.ofDays(30));
        recordNewThumbnail(contentHash);
        
        return contentHash;
    }
    
    public byte[] getThumbnail(String contentHash) {
        String cacheKey = "thumbnail:" + contentHash;
        return redisTemplate.opsForValue().get(cacheKey);
    }
    
    private String calculateHash(byte[] data) {
        synchronized (sha256) {
            sha256.reset();
            byte[] hash = sha256.digest(data);
            return Base64.getEncoder().encodeToString(hash);
        }
    }
    
    public DeduplicationStats getStats() {
        // Calculate storage savings
        long totalThumbnails = getTotalThumbnailCount();
        long uniqueThumbnails = getUniqueThumbnailCount();
        double deduplicationRatio = 1.0 - ((double) uniqueThumbnails / totalThumbnails);
        
        return new DeduplicationStats(totalThumbnails, uniqueThumbnails, deduplicationRatio);
    }
}
```

### Netflix Metadata Cache

```java
// VideoMetadataService.java
@Service
public class VideoMetadataService {
    
    private final VideoRepository videoRepository;
    private final Cache<String, VideoMetadata> metadataCache;
    private final Cache<String, List<VideoMetadata>> categoryCache;
    
    public VideoMetadataService(VideoRepository videoRepository) {
        this.videoRepository = videoRepository;
        this.metadataCache = Caffeine.newBuilder()
            .maximumSize(50000) // 50K videos
            .expireAfterWrite(Duration.ofHours(6))
            .build();
        
        this.categoryCache = Caffeine.newBuilder()
            .maximumSize(1000) // 1K categories
            .expireAfterWrite(Duration.ofMinutes(30))
            .build();
    }
    
    public VideoMetadata getVideoMetadata(String videoId) {
        return metadataCache.get(videoId, this::loadVideoMetadata);
    }
    
    public List<VideoMetadata> getVideosByCategory(String category) {
        return categoryCache.get(category, this::loadVideosByCategory);
    }
    
    public List<VideoMetadata> getTrendingVideos() {
        String cacheKey = "trending:daily:" + LocalDate.now();
        
        return categoryCache.get(cacheKey, key -> {
            // Expensive aggregation query
            return videoRepository.findTrendingVideos(
                Instant.now().minus(Duration.ofDays(1)),
                PageRequest.of(0, 50)
            );
        });
    }
    
    private VideoMetadata loadVideoMetadata(String videoId) {
        Video video = videoRepository.findById(videoId).orElse(null);
        if (video == null) return null;
        
        return VideoMetadata.builder()
            .id(video.getId())
            .title(video.getTitle())
            .description(video.getDescription())
            .duration(video.getDuration())
            .thumbnailHash(video.getThumbnailHash())
            .viewCount(video.getViewCount())
            .rating(video.getAverageRating())
            .build();
    }
    
    private List<VideoMetadata> loadVideosByCategory(String category) {
        return videoRepository.findByCategory(category, PageRequest.of(0, 100))
            .stream()
            .map(this::convertToMetadata)
            .collect(Collectors.toList());
    }
}
```

## 🎯 Mini Task: Netflix Thumbnail Deduplication

### Scenario
Netflix has 15,000 movies with multiple thumbnail variations:
- 5 thumbnails per movie = 75,000 total thumbnails
- Average thumbnail size: 50KB
- Many thumbnails are similar (different crops of same scene)

### Your Analysis

**Without Deduplication:**
- Total storage: 75,000 × 50KB = ___GB
- Monthly storage cost: $___
- CDN bandwidth cost: $___

**With Deduplication (70% similarity):**
- Unique thumbnails: 75,000 × 30% = ___
- Storage savings: ___GB
- Cost savings: $___/month
- Deduplication ratio: ___%

### Implementation Exercise

```java
// NetflixThumbnailBenchmark.java
@Component
public class NetflixThumbnailBenchmark {
    
    private final ThumbnailDeduplicationService deduplicationService;
    
    public void simulateNetflixThumbnails() {
        // Simulate 75,000 thumbnails with 70% duplication
        List<byte[]> thumbnails = generateTestThumbnails(75000, 0.7);
        
        long startTime = System.currentTimeMillis();
        Set<String> uniqueHashes = new HashSet<>();
        
        for (byte[] thumbnail : thumbnails) {
            String hash = deduplicationService.storeThumbnail(thumbnail);
            uniqueHashes.add(hash);
        }
        
        long endTime = System.currentTimeMillis();
        
        DeduplicationStats stats = deduplicationService.getStats();
        
        System.out.printf("Processing time: %dms%n", endTime - startTime);
        System.out.printf("Total thumbnails: %d%n", thumbnails.size());
        System.out.printf("Unique thumbnails: %d%n", uniqueHashes.size());
        System.out.printf("Deduplication ratio: %.1f%%%n", stats.getDeduplicationRatio() * 100);
        System.out.printf("Storage savings: %.1fGB%n", calculateStorageSavings(stats));
    }
    
    private List<byte[]> generateTestThumbnails(int count, double duplicationRate) {
        // Generate base thumbnails
        int uniqueCount = (int) (count * (1 - duplicationRate));
        List<byte[]> baseThumbnails = new ArrayList<>();
        
        for (int i = 0; i < uniqueCount; i++) {
            baseThumbnails.add(generateRandomThumbnail());
        }
        
        // Create duplicates
        List<byte[]> allThumbnails = new ArrayList<>();
        Random random = new Random();
        
        for (int i = 0; i < count; i++) {
            if (i < uniqueCount) {
                allThumbnails.add(baseThumbnails.get(i));
            } else {
                // Add duplicate
                int randomIndex = random.nextInt(uniqueCount);
                allThumbnails.add(baseThumbnails.get(randomIndex));
            }
        }
        
        return allThumbnails;
    }
    
    private byte[] generateRandomThumbnail() {
        byte[] thumbnail = new byte[50 * 1024]; // 50KB
        new Random().nextBytes(thumbnail);
        return thumbnail;
    }
}
```

## 🔧 Performance Lab (30 min)

### CDN Performance Comparison

```java
// CDNBenchmark.java
@Component
public class CDNBenchmark {
    
    public void benchmarkCDNPerformance() {
        // Simulate different scenarios
        benchmarkWithoutCDN();
        benchmarkWithCDN();
        benchmarkCDNInvalidation();
    }
    
    private void benchmarkWithoutCDN() {
        // All requests go to origin server
        long totalLatency = 0;
        int requests = 1000;
        
        for (int i = 0; i < requests; i++) {
            long start = System.nanoTime();
            simulateOriginRequest(); // 100ms average
            totalLatency += System.nanoTime() - start;
        }
        
        double avgLatency = totalLatency / requests / 1_000_000.0; // Convert to ms
        System.out.printf("Without CDN - Avg Latency: %.1fms%n", avgLatency);
    }
    
    private void benchmarkWithCDN() {
        // 90% cache hit rate at edge
        long totalLatency = 0;
        int requests = 1000;
        
        for (int i = 0; i < requests; i++) {
            long start = System.nanoTime();
            
            if (Math.random() < 0.9) {
                simulateEdgeRequest(); // 10ms average
            } else {
                simulateOriginRequest(); // 100ms average
            }
            
            totalLatency += System.nanoTime() - start;
        }
        
        double avgLatency = totalLatency / requests / 1_000_000.0;
        System.out.printf("With CDN - Avg Latency: %.1fms%n", avgLatency);
    }
    
    private void simulateOriginRequest() {
        try {
            Thread.sleep(100); // 100ms origin latency
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    
    private void simulateEdgeRequest() {
        try {
            Thread.sleep(10); // 10ms edge latency
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
```

### Your Performance Results

Fill in your benchmark results:

**CDN Performance:**
- Without CDN latency: ___ms
- With CDN latency: ___ms
- Performance improvement: ___x
- Cache hit rate: ___%

**Deduplication Results:**
- Total thumbnails processed: ___
- Unique thumbnails stored: ___
- Deduplication ratio: ___%
- Storage savings: ___GB
- Processing time: ___ms

## 📚 Resources (15 min)
- [CloudFlare CDN Architecture](https://blog.cloudflare.com/how-cloudflare-works/)
- [Netflix CDN Strategy](https://netflixtechblog.com/serving-100-gbps-from-an-open-connect-appliance-cdb51dda3b99)
- [Content Deduplication Techniques](https://en.wikipedia.org/wiki/Data_deduplication)

## ✅ Success Criteria
- [ ] Understand CDN cache hierarchy
- [ ] Implement content deduplication with 70%+ savings
- [ ] Build metadata caching for hot data
- [ ] Measure CDN performance improvements
- [ ] Calculate storage cost savings

**Next**: Day 10 - Queue Systems (RabbitMQ, Kafka)