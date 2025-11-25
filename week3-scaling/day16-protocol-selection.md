# Day 16: Protocol Selection for Real Systems

## 🎯 Learning Goal
Master CDN architecture, implement video streaming protocols, and design YouTube-like data delivery systems.

## 📖 Theory (30 min)

### CDN Architecture Layers
```
User Request → Edge Server → Regional Cache → Origin Server
     ↓             ↓              ↓              ↓
   <10ms        <50ms         <200ms        <500ms
```

### Video Streaming Protocols
- **HTTP Live Streaming (HLS)**: Apple's adaptive bitrate streaming
- **DASH**: Dynamic Adaptive Streaming over HTTP
- **WebRTC**: Real-time peer-to-peer communication
- **RTMP**: Real-Time Messaging Protocol for live streaming

### Protocol Selection Matrix
| Use Case | Protocol | Latency | Scalability | Complexity |
|----------|----------|---------|-------------|------------|
| **VOD Streaming** | HLS/DASH | Medium | High | Low |
| **Live Streaming** | RTMP/WebRTC | Low | Medium | High |
| **File Download** | HTTP/2 | High | High | Low |
| **Real-time Chat** | WebSocket | Very Low | Medium | Medium |

## 💻 Java Implementation (60 min)

### CDN Edge Server Implementation

```java
// CDNEdgeServer.java
@RestController
@RequestMapping("/cdn")
public class CDNEdgeServer {
    
    private final Cache<String, byte[]> edgeCache;
    private final RestTemplate originClient;
    private final MeterRegistry meterRegistry;
    
    public CDNEdgeServer(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.edgeCache = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(Duration.ofHours(24))
            .recordStats()
            .build();
        this.originClient = new RestTemplate();
    }
    
    @GetMapping("/content/{contentId}")
    public ResponseEntity<byte[]> getContent(@PathVariable String contentId,
                                           @RequestHeader(value = "Range", required = false) String range) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            // Check edge cache first
            byte[] content = edgeCache.getIfPresent(contentId);
            
            if (content != null) {
                meterRegistry.counter("cdn.cache.hit").increment();
                return handleRangeRequest(content, range);
            }
            
            // Cache miss - fetch from origin
            meterRegistry.counter("cdn.cache.miss").increment();
            content = fetchFromOrigin(contentId);
            
            if (content != null) {
                edgeCache.put(contentId, content);
                return handleRangeRequest(content, range);
            }
            
            return ResponseEntity.notFound().build();
            
        } finally {
            sample.stop(Timer.builder("cdn.request.time")
                .description("CDN request processing time")
                .register(meterRegistry));
        }
    }
    
    private ResponseEntity<byte[]> handleRangeRequest(byte[] content, String range) {
        if (range == null) {
            return ResponseEntity.ok()
                .header("Content-Length", String.valueOf(content.length))
                .header("Accept-Ranges", "bytes")
                .body(content);
        }
        
        // Parse range header: "bytes=start-end"
        String[] rangeParts = range.replace("bytes=", "").split("-");
        int start = Integer.parseInt(rangeParts[0]);
        int end = rangeParts.length > 1 && !rangeParts[1].isEmpty() 
            ? Integer.parseInt(rangeParts[1]) 
            : content.length - 1;
        
        int length = end - start + 1;
        byte[] rangeContent = Arrays.copyOfRange(content, start, end + 1);
        
        return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
            .header("Content-Range", String.format("bytes %d-%d/%d", start, end, content.length))
            .header("Content-Length", String.valueOf(length))
            .body(rangeContent);
    }
    
    private byte[] fetchFromOrigin(String contentId) {
        try {
            String originUrl = "http://origin-server:8080/content/" + contentId;
            return originClient.getForObject(originUrl, byte[].class);
        } catch (Exception e) {
            meterRegistry.counter("cdn.origin.error").increment();
            return null;
        }
    }
}
```

### Video Streaming Service

```java
// VideoStreamingService.java
@Service
public class VideoStreamingService {
    
    private final VideoRepository videoRepository;
    private final CDNService cdnService;
    private final Cache<String, VideoManifest> manifestCache;
    
    public VideoStreamingService(VideoRepository videoRepository, CDNService cdnService) {
        this.videoRepository = videoRepository;
        this.cdnService = cdnService;
        this.manifestCache = Caffeine.newBuilder()
            .maximumSize(1000)
            .expireAfterWrite(Duration.ofMinutes(30))
            .build();
    }
    
    public VideoManifest getHLSManifest(String videoId, String quality) {
        String cacheKey = videoId + ":" + quality;
        
        return manifestCache.get(cacheKey, key -> {
            Video video = videoRepository.findById(videoId)
                .orElseThrow(() -> new VideoNotFoundException("Video not found: " + videoId));
            
            return generateHLSManifest(video, quality);
        });
    }
    
    private VideoManifest generateHLSManifest(Video video, String quality) {
        List<String> segmentUrls = new ArrayList<>();
        
        // Generate segment URLs for different qualities
        Map<String, VideoQuality> qualities = Map.of(
            "360p", new VideoQuality(640, 360, 800_000),
            "720p", new VideoQuality(1280, 720, 2_500_000),
            "1080p", new VideoQuality(1920, 1080, 5_000_000)
        );
        
        VideoQuality selectedQuality = qualities.get(quality);
        if (selectedQuality == null) {
            selectedQuality = qualities.get("720p"); // Default
        }
        
        // Generate 10-second segments
        int segmentDuration = 10;
        int totalSegments = (int) Math.ceil(video.getDurationSeconds() / (double) segmentDuration);
        
        for (int i = 0; i < totalSegments; i++) {
            String segmentUrl = String.format("/cdn/video/%s/segment_%d_%s.ts", 
                video.getId(), i, quality);
            segmentUrls.add(segmentUrl);
        }
        
        return VideoManifest.builder()
            .videoId(video.getId())
            .quality(quality)
            .segmentDuration(segmentDuration)
            .totalDuration(video.getDurationSeconds())
            .segmentUrls(segmentUrls)
            .bitrate(selectedQuality.getBitrate())
            .resolution(selectedQuality.getWidth() + "x" + selectedQuality.getHeight())
            .build();
    }
    
    @GetMapping("/video/{videoId}/manifest.m3u8")
    public ResponseEntity<String> getHLSPlaylist(@PathVariable String videoId,
                                               @RequestParam(defaultValue = "720p") String quality) {
        VideoManifest manifest = getHLSManifest(videoId, quality);
        String playlist = generateM3U8Playlist(manifest);
        
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/vnd.apple.mpegurl"))
            .body(playlist);
    }
    
    private String generateM3U8Playlist(VideoManifest manifest) {
        StringBuilder playlist = new StringBuilder();
        playlist.append("#EXTM3U\n");
        playlist.append("#EXT-X-VERSION:3\n");
        playlist.append("#EXT-X-TARGETDURATION:").append(manifest.getSegmentDuration()).append("\n");
        playlist.append("#EXT-X-MEDIA-SEQUENCE:0\n");
        
        for (String segmentUrl : manifest.getSegmentUrls()) {
            playlist.append("#EXTINF:").append(manifest.getSegmentDuration()).append(".0,\n");
            playlist.append(segmentUrl).append("\n");
        }
        
        playlist.append("#EXT-X-ENDLIST\n");
        return playlist.toString();
    }
}
```

### Adaptive Bitrate Streaming

```java
// AdaptiveBitrateService.java
@Service
public class AdaptiveBitrateService {
    
    private final NetworkQualityMonitor networkMonitor;
    private final VideoStreamingService streamingService;
    
    public AdaptiveBitrateService(NetworkQualityMonitor networkMonitor, 
                                VideoStreamingService streamingService) {
        this.networkMonitor = networkMonitor;
        this.streamingService = streamingService;
    }
    
    public String selectOptimalQuality(String sessionId, String videoId) {
        NetworkQuality networkQuality = networkMonitor.getCurrentQuality(sessionId);
        
        // Quality selection based on network conditions
        if (networkQuality.getBandwidth() > 5_000_000) { // 5 Mbps
            return "1080p";
        } else if (networkQuality.getBandwidth() > 2_000_000) { // 2 Mbps
            return "720p";
        } else {
            return "360p";
        }
    }
    
    @EventListener
    public void handleNetworkQualityChange(NetworkQualityChangeEvent event) {
        String newQuality = selectOptimalQuality(event.getSessionId(), event.getVideoId());
        
        if (!newQuality.equals(event.getCurrentQuality())) {
            // Switch to new quality
            VideoManifest newManifest = streamingService.getHLSManifest(
                event.getVideoId(), newQuality);
            
            // Notify client about quality change
            notifyQualityChange(event.getSessionId(), newManifest);
        }
    }
    
    private void notifyQualityChange(String sessionId, VideoManifest manifest) {
        // Implementation would send WebSocket message to client
        // or update the manifest URL for next segment request
    }
}
```

### WebRTC Live Streaming

```java
// WebRTCStreamingService.java
@Service
public class WebRTCStreamingService {
    
    private final Map<String, StreamSession> activeSessions;
    private final SignalingService signalingService;
    
    public WebRTCStreamingService(SignalingService signalingService) {
        this.signalingService = signalingService;
        this.activeSessions = new ConcurrentHashMap<>();
    }
    
    public StreamSession createStream(String streamerId, StreamConfig config) {
        StreamSession session = StreamSession.builder()
            .streamId(UUID.randomUUID().toString())
            .streamerId(streamerId)
            .config(config)
            .createdAt(Instant.now())
            .viewers(new ConcurrentHashMap<>())
            .build();
        
        activeSessions.put(session.getStreamId(), session);
        
        // Setup WebRTC peer connection for streamer
        setupStreamerConnection(session);
        
        return session;
    }
    
    public void joinStream(String streamId, String viewerId) {
        StreamSession session = activeSessions.get(streamId);
        if (session == null) {
            throw new StreamNotFoundException("Stream not found: " + streamId);
        }
        
        // Create viewer peer connection
        ViewerConnection viewer = createViewerConnection(viewerId, session);
        session.getViewers().put(viewerId, viewer);
        
        // Send offer to viewer
        signalingService.sendOffer(viewerId, viewer.getOffer());
    }
    
    public void handleAnswer(String streamId, String viewerId, String answer) {
        StreamSession session = activeSessions.get(streamId);
        if (session != null) {
            ViewerConnection viewer = session.getViewers().get(viewerId);
            if (viewer != null) {
                viewer.setAnswer(answer);
                // Complete WebRTC handshake
                completeConnection(viewer);
            }
        }
    }
    
    public void handleICECandidate(String streamId, String peerId, String candidate) {
        StreamSession session = activeSessions.get(streamId);
        if (session != null) {
            // Forward ICE candidate to appropriate peer
            if (peerId.equals(session.getStreamerId())) {
                // Forward to streamer
                signalingService.forwardICECandidate(session.getStreamerId(), candidate);
            } else {
                // Forward to viewer
                ViewerConnection viewer = session.getViewers().get(peerId);
                if (viewer != null) {
                    signalingService.forwardICECandidate(peerId, candidate);
                }
            }
        }
    }
    
    private void setupStreamerConnection(StreamSession session) {
        // WebRTC setup for streamer (would use native WebRTC library)
        // This is a simplified representation
    }
    
    private ViewerConnection createViewerConnection(String viewerId, StreamSession session) {
        // Create WebRTC peer connection for viewer
        return ViewerConnection.builder()
            .viewerId(viewerId)
            .streamId(session.getStreamId())
            .connectedAt(Instant.now())
            .build();
    }
    
    private void completeConnection(ViewerConnection viewer) {
        // Complete WebRTC connection setup
        viewer.setConnected(true);
    }
}
```

## 🎯 Mini Task: YouTube-like Data Delivery

### Scenario
Design video delivery system for YouTube-scale platform:
- 2 billion hours watched daily
- 500 hours uploaded per minute
- Global audience with varying network conditions
- Multiple device types (mobile, desktop, TV)

### Your Protocol Selection

For each component, choose optimal protocol and justify:

#### Video On Demand (VOD)
- **Protocol Choice**: ___________
- **Justification**: ___________
- **Segment Duration**: ___________
- **Quality Levels**: ___________

#### Live Streaming
- **Protocol Choice**: ___________
- **Justification**: ___________
- **Latency Target**: ___________
- **Scalability Approach**: ___________

#### Video Upload
- **Protocol Choice**: ___________
- **Justification**: ___________
- **Chunk Size**: ___________
- **Resume Strategy**: ___________

#### Thumbnail Delivery
- **Protocol Choice**: ___________
- **Justification**: ___________
- **Cache Strategy**: ___________
- **Optimization**: ___________

### Performance Analysis

Calculate delivery requirements:

**Global CDN Design:**
- Edge locations: ___
- Regional caches: ___
- Origin servers: ___
- Total bandwidth: ___Tbps

**Protocol Optimization:**
- HLS segment size: ___seconds
- DASH adaptation frequency: ___seconds
- WebRTC bitrate range: ___kbps to ___Mbps
- HTTP/2 multiplexing factor: ___

## 🔧 Performance Lab (30 min)

### Protocol Performance Comparison

```java
// ProtocolBenchmark.java
@Component
public class ProtocolBenchmark {
    
    public void benchmarkVideoDelivery() {
        benchmarkHLSDelivery();
        benchmarkDASHDelivery();
        benchmarkWebRTCDelivery();
        benchmarkHTTPDownload();
    }
    
    private void benchmarkHLSDelivery() {
        int segmentCount = 100; // 10-minute video with 6-second segments
        int concurrentUsers = 1000;
        
        long startTime = System.currentTimeMillis();
        
        // Simulate HLS segment requests
        ExecutorService executor = Executors.newFixedThreadPool(50);
        CountDownLatch latch = new CountDownLatch(concurrentUsers * segmentCount);
        
        for (int user = 0; user < concurrentUsers; user++) {
            executor.submit(() -> {
                for (int segment = 0; segment < segmentCount; segment++) {
                    try {
                        simulateSegmentRequest(segment);
                        Thread.sleep(6000); // 6-second segments
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    } finally {
                        latch.countDown();
                    }
                }
            });
        }
        
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("HLS Delivery: %d users, %dms total time%n", 
            concurrentUsers, endTime - startTime);
        
        executor.shutdown();
    }
    
    private void benchmarkWebRTCDelivery() {
        int concurrentStreams = 100;
        int viewersPerStream = 1000;
        
        long startTime = System.currentTimeMillis();
        
        // Simulate WebRTC connections
        for (int stream = 0; stream < concurrentStreams; stream++) {
            for (int viewer = 0; viewer < viewersPerStream; viewer++) {
                simulateWebRTCConnection();
            }
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("WebRTC: %d streams, %d viewers each, %dms setup time%n",
            concurrentStreams, viewersPerStream, endTime - startTime);
    }
    
    private void simulateSegmentRequest(int segmentId) {
        // Simulate network request for video segment
        try {
            Thread.sleep(50 + (int)(Math.random() * 100)); // 50-150ms latency
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    
    private void simulateWebRTCConnection() {
        // Simulate WebRTC connection setup
        try {
            Thread.sleep(200 + (int)(Math.random() * 300)); // 200-500ms setup
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
```

### Your Performance Results

**HLS Performance:**
- Concurrent users supported: ___
- Average segment latency: ___ms
- Bandwidth per user: ___Mbps
- CDN cache hit rate: ___%

**DASH Performance:**
- Adaptation frequency: ___seconds
- Quality switch latency: ___ms
- Bandwidth efficiency: ___%
- Buffer health: ___seconds

**WebRTC Performance:**
- Connection setup time: ___ms
- End-to-end latency: ___ms
- Concurrent streams: ___
- CPU usage per stream: ___%

## 📚 Resources (15 min)
- [HLS Specification](https://tools.ietf.org/html/rfc8216)
- [DASH Standard](https://dashif.org/docs/)
- [WebRTC Documentation](https://webrtc.org/getting-started/)
- [CDN Architecture Patterns](https://www.cloudflare.com/learning/cdn/)

## ✅ Success Criteria
- [ ] Understand video streaming protocol trade-offs
- [ ] Implement HLS adaptive bitrate streaming
- [ ] Build CDN edge server with caching
- [ ] Design WebRTC live streaming system
- [ ] Optimize for global video delivery at scale

**Next**: Day 17 - Reliability (Part 1)