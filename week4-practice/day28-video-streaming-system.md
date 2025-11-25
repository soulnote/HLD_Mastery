# Day 28: Complete Video Streaming System

## 🎯 Learning Goal
Build a Netflix-like video streaming platform with adaptive bitrate, CDN integration, and real-time analytics.

## 📖 Theory (30 min)

### Video Streaming Architecture
```
Upload → Transcode → Store → CDN → Adaptive Streaming → Analytics
   ↓        ↓        ↓      ↓           ↓              ↓
 Raw     Multiple   Object  Edge     Client Player   Metrics
Video   Qualities  Storage Cache    Adaptation      Collection
```

### Streaming Protocols
1. **HLS (HTTP Live Streaming)**: Apple standard, widely supported
2. **DASH (Dynamic Adaptive Streaming)**: MPEG standard
3. **WebRTC**: Real-time communication
4. **RTMP**: Real-time messaging protocol

## 💻 Java Implementation (60 min)

### Video Upload & Processing Service

```java
@RestController
@RequestMapping("/api/videos")
public class VideoUploadController {
    
    private final VideoProcessingService processingService;
    private final StorageService storageService;
    private final TranscodingService transcodingService;
    
    @PostMapping("/upload")
    public ResponseEntity<VideoUploadResponse> uploadVideo(
            @RequestParam("file") MultipartFile file,
            @RequestParam("title") String title,
            @RequestParam("description") String description) {
        
        try {
            // Validate file
            validateVideoFile(file);
            
            // Create video metadata
            Video video = Video.builder()
                .title(title)
                .description(description)
                .originalFilename(file.getOriginalFilename())
                .fileSize(file.getSize())
                .status(VideoStatus.UPLOADING)
                .uploadedAt(Instant.now())
                .build();
            
            video = videoRepository.save(video);
            
            // Upload to storage
            String storageKey = storageService.upload(file, video.getId());
            video.setStorageKey(storageKey);
            videoRepository.save(video);
            
            // Start async transcoding
            transcodingService.startTranscoding(video.getId());
            
            return ResponseEntity.ok(VideoUploadResponse.builder()
                .videoId(video.getId())
                .status("uploaded")
                .message("Video uploaded successfully. Transcoding in progress.")
                .build());
                
        } catch (Exception e) {
            return ResponseEntity.badRequest()
                .body(VideoUploadResponse.builder()
                    .status("error")
                    .message(e.getMessage())
                    .build());
        }
    }
    
    @GetMapping("/{videoId}/status")
    public ResponseEntity<VideoStatusResponse> getVideoStatus(@PathVariable Long videoId) {
        Video video = videoRepository.findById(videoId)
            .orElseThrow(() -> new VideoNotFoundException(videoId));
        
        TranscodingJob job = transcodingService.getJob(videoId);
        
        return ResponseEntity.ok(VideoStatusResponse.builder()
            .videoId(videoId)
            .status(video.getStatus())
            .progress(job != null ? job.getProgress() : 0)
            .availableQualities(video.getAvailableQualities())
            .build());
    }
}
```

### Video Transcoding Service

```java
@Service
public class VideoTranscodingService {
    
    private final FFmpegExecutor ffmpegExecutor;
    private final StorageService storageService;
    private final TranscodingJobRepository jobRepository;
    
    @Async
    public void startTranscoding(Long videoId) {
        try {
            Video video = videoRepository.findById(videoId)
                .orElseThrow(() -> new VideoNotFoundException(videoId));
            
            // Create transcoding job
            TranscodingJob job = TranscodingJob.builder()
                .videoId(videoId)
                .status(TranscodingStatus.IN_PROGRESS)
                .startedAt(Instant.now())
                .progress(0)
                .build();
            
            jobRepository.save(job);
            
            // Download original video
            File originalFile = storageService.download(video.getStorageKey());
            
            // Get video metadata
            VideoMetadata metadata = extractMetadata(originalFile);
            
            // Transcode to multiple qualities
            List<VideoQuality> qualities = determineQualities(metadata);
            
            for (int i = 0; i < qualities.size(); i++) {
                VideoQuality quality = qualities.get(i);
                
                // Transcode to specific quality
                File transcodedFile = transcodeVideo(originalFile, quality);
                
                // Generate HLS segments
                HLSPlaylist playlist = generateHLSSegments(transcodedFile, quality);
                
                // Upload segments to storage
                uploadHLSSegments(playlist, videoId, quality);
                
                // Update progress
                int progress = (int) ((i + 1.0) / qualities.size() * 100);
                updateJobProgress(job.getId(), progress);
            }
            
            // Generate master playlist
            generateMasterPlaylist(videoId, qualities);
            
            // Update video status
            video.setStatus(VideoStatus.READY);
            video.setAvailableQualities(qualities);
            videoRepository.save(video);
            
            // Complete job
            job.setStatus(TranscodingStatus.COMPLETED);
            job.setCompletedAt(Instant.now());
            jobRepository.save(job);
            
        } catch (Exception e) {
            handleTranscodingError(videoId, e);
        }
    }
    
    private File transcodeVideo(File input, VideoQuality quality) {
        String outputPath = "/tmp/transcoded_" + UUID.randomUUID() + ".mp4";
        
        FFmpegBuilder builder = new FFmpegBuilder()
            .setInput(input.getAbsolutePath())
            .overrideOutputFiles(true)
            .addOutput(outputPath)
            .setVideoCodec("libx264")
            .setVideoResolution(quality.getWidth(), quality.getHeight())
            .setVideoBitRate(quality.getBitrate())
            .setVideoFrameRate(30)
            .setAudioCodec("aac")
            .setAudioBitRate(128_000)
            .setAudioChannels(2)
            .setAudioSampleRate(44_100)
            .done();
        
        FFmpegExecutor executor = new FFmpegExecutor(ffmpeg, ffprobe);
        executor.createJob(builder).run();
        
        return new File(outputPath);
    }
    
    private HLSPlaylist generateHLSSegments(File video, VideoQuality quality) {
        String segmentDir = "/tmp/segments_" + UUID.randomUUID();
        new File(segmentDir).mkdirs();
        
        String playlistPath = segmentDir + "/playlist.m3u8";
        String segmentPattern = segmentDir + "/segment_%03d.ts";
        
        FFmpegBuilder builder = new FFmpegBuilder()
            .setInput(video.getAbsolutePath())
            .addOutput(playlistPath)
            .setFormat("hls")
            .addExtraArgs("-hls_time", "10") // 10-second segments
            .addExtraArgs("-hls_list_size", "0")
            .addExtraArgs("-hls_segment_filename", segmentPattern)
            .done();
        
        FFmpegExecutor executor = new FFmpegExecutor(ffmpeg, ffprobe);
        executor.createJob(builder).run();
        
        return HLSPlaylist.builder()
            .playlistPath(playlistPath)
            .segmentDir(segmentDir)
            .quality(quality)
            .build();
    }
}
```

### Adaptive Streaming Service

```java
@RestController
@RequestMapping("/api/streaming")
public class StreamingController {
    
    private final VideoService videoService;
    private final CDNService cdnService;
    private final AnalyticsService analyticsService;
    
    @GetMapping("/{videoId}/master.m3u8")
    public ResponseEntity<String> getMasterPlaylist(@PathVariable Long videoId,
                                                   HttpServletRequest request) {
        
        Video video = videoService.findById(videoId);
        
        if (video.getStatus() != VideoStatus.READY) {
            return ResponseEntity.notFound().build();
        }
        
        // Get client info for adaptive streaming
        String userAgent = request.getHeader("User-Agent");
        String clientIp = getClientIp(request);
        
        // Generate adaptive master playlist
        String masterPlaylist = generateAdaptiveMasterPlaylist(video, userAgent, clientIp);
        
        // Track streaming start
        analyticsService.trackStreamingStart(videoId, clientIp, userAgent);
        
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/vnd.apple.mpegurl"))
            .header("Cache-Control", "max-age=300")
            .body(masterPlaylist);
    }
    
    @GetMapping("/{videoId}/{quality}/playlist.m3u8")
    public ResponseEntity<String> getQualityPlaylist(@PathVariable Long videoId,
                                                    @PathVariable String quality,
                                                    HttpServletRequest request) {
        
        Video video = videoService.findById(videoId);
        VideoQuality videoQuality = VideoQuality.fromString(quality);
        
        // Get playlist from CDN or storage
        String playlist = cdnService.getPlaylist(videoId, videoQuality);
        
        if (playlist == null) {
            return ResponseEntity.notFound().build();
        }
        
        // Track quality selection
        analyticsService.trackQualitySelection(videoId, videoQuality, getClientIp(request));
        
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/vnd.apple.mpegurl"))
            .header("Cache-Control", "max-age=60")
            .body(playlist);
    }
    
    @GetMapping("/{videoId}/{quality}/{segment}")
    public ResponseEntity<Resource> getSegment(@PathVariable Long videoId,
                                             @PathVariable String quality,
                                             @PathVariable String segment,
                                             HttpServletRequest request) {
        
        // Get segment from CDN
        Resource segmentResource = cdnService.getSegment(videoId, quality, segment);
        
        if (segmentResource == null || !segmentResource.exists()) {
            return ResponseEntity.notFound().build();
        }
        
        // Track segment download
        analyticsService.trackSegmentDownload(videoId, quality, segment, getClientIp(request));
        
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("video/mp2t"))
            .header("Cache-Control", "max-age=86400") // 24 hours
            .body(segmentResource);
    }
    
    private String generateAdaptiveMasterPlaylist(Video video, String userAgent, String clientIp) {
        StringBuilder playlist = new StringBuilder();
        playlist.append("#EXTM3U\n");
        playlist.append("#EXT-X-VERSION:3\n");
        
        // Determine optimal qualities based on client
        List<VideoQuality> qualities = selectOptimalQualities(video.getAvailableQualities(), 
                                                             userAgent, clientIp);
        
        for (VideoQuality quality : qualities) {
            playlist.append(String.format("#EXT-X-STREAM-INF:BANDWIDTH=%d,RESOLUTION=%dx%d\n",
                quality.getBitrate(), quality.getWidth(), quality.getHeight()));
            playlist.append(String.format("%s/playlist.m3u8\n", quality.getName()));
        }
        
        return playlist.toString();
    }
}
```

### Real-time Analytics Service

```java
@Service
public class VideoAnalyticsService {
    
    private final AnalyticsEventRepository eventRepository;
    private final KafkaTemplate<String, AnalyticsEvent> kafkaTemplate;
    private final RedisTemplate<String, Object> redisTemplate;
    
    public void trackStreamingStart(Long videoId, String clientIp, String userAgent) {
        AnalyticsEvent event = AnalyticsEvent.builder()
            .eventType(EventType.STREAMING_START)
            .videoId(videoId)
            .clientIp(clientIp)
            .userAgent(userAgent)
            .timestamp(Instant.now())
            .build();
        
        // Send to Kafka for real-time processing
        kafkaTemplate.send("video-analytics", event);
        
        // Update real-time counters
        updateRealTimeMetrics(videoId, "streaming_starts", 1);
    }
    
    public void trackQualitySelection(Long videoId, VideoQuality quality, String clientIp) {
        AnalyticsEvent event = AnalyticsEvent.builder()
            .eventType(EventType.QUALITY_SELECTION)
            .videoId(videoId)
            .quality(quality.getName())
            .clientIp(clientIp)
            .timestamp(Instant.now())
            .build();
        
        kafkaTemplate.send("video-analytics", event);
        
        // Update quality distribution metrics
        String key = String.format("quality_distribution:%d", videoId);
        redisTemplate.opsForHash().increment(key, quality.getName(), 1);
        redisTemplate.expire(key, Duration.ofDays(1));
    }
    
    public void trackBufferingEvent(Long videoId, String clientIp, int bufferDuration) {
        AnalyticsEvent event = AnalyticsEvent.builder()
            .eventType(EventType.BUFFERING)
            .videoId(videoId)
            .clientIp(clientIp)
            .bufferDuration(bufferDuration)
            .timestamp(Instant.now())
            .build();
        
        kafkaTemplate.send("video-analytics", event);
        
        // Track buffering ratio
        updateBufferingMetrics(videoId, clientIp, bufferDuration);
    }
    
    @KafkaListener(topics = "video-analytics", groupId = "analytics-processor")
    public void processAnalyticsEvent(AnalyticsEvent event) {
        try {
            // Store in database for historical analysis
            eventRepository.save(event);
            
            // Update aggregated metrics
            updateAggregatedMetrics(event);
            
            // Check for quality issues
            checkQualityIssues(event);
            
        } catch (Exception e) {
            log.error("Failed to process analytics event: {}", e.getMessage());
        }
    }
    
    public VideoAnalytics getVideoAnalytics(Long videoId, Duration period) {
        Instant startTime = Instant.now().minus(period);
        
        // Get metrics from database
        List<AnalyticsEvent> events = eventRepository.findByVideoIdAndTimestampAfter(videoId, startTime);
        
        // Calculate metrics
        long totalViews = events.stream()
            .filter(e -> e.getEventType() == EventType.STREAMING_START)
            .count();
        
        Map<String, Long> qualityDistribution = events.stream()
            .filter(e -> e.getEventType() == EventType.QUALITY_SELECTION)
            .collect(Collectors.groupingBy(
                AnalyticsEvent::getQuality,
                Collectors.counting()
            ));
        
        double avgBufferingRatio = events.stream()
            .filter(e -> e.getEventType() == EventType.BUFFERING)
            .mapToInt(AnalyticsEvent::getBufferDuration)
            .average()
            .orElse(0.0);
        
        return VideoAnalytics.builder()
            .videoId(videoId)
            .period(period)
            .totalViews(totalViews)
            .qualityDistribution(qualityDistribution)
            .avgBufferingRatio(avgBufferingRatio)
            .build();
    }
}
```

### CDN Integration Service

```java
@Service
public class CDNService {
    
    private final AmazonCloudFront cloudFront;
    private final StorageService storageService;
    private final CDNConfigRepository configRepository;
    
    public void distributeVideo(Long videoId, List<VideoQuality> qualities) {
        Video video = videoRepository.findById(videoId)
            .orElseThrow(() -> new VideoNotFoundException(videoId));
        
        for (VideoQuality quality : qualities) {
            // Upload playlist and segments to CDN
            uploadToEdgeLocations(videoId, quality);
        }
        
        // Invalidate CDN cache for master playlist
        invalidateCDNCache(videoId, "master.m3u8");
    }
    
    public String getPlaylist(Long videoId, VideoQuality quality) {
        String cacheKey = String.format("playlist:%d:%s", videoId, quality.getName());
        
        // Try CDN first
        String playlist = getCachedPlaylist(cacheKey);
        
        if (playlist == null) {
            // Fallback to origin storage
            playlist = storageService.getPlaylist(videoId, quality);
            
            if (playlist != null) {
                // Cache for future requests
                cachePlaylist(cacheKey, playlist);
            }
        }
        
        return playlist;
    }
    
    public Resource getSegment(Long videoId, String quality, String segment) {
        String segmentPath = String.format("videos/%d/%s/%s", videoId, quality, segment);
        
        // Try CDN edge cache
        Resource resource = getFromEdgeCache(segmentPath);
        
        if (resource == null || !resource.exists()) {
            // Fetch from origin and cache
            resource = storageService.getSegment(segmentPath);
            
            if (resource != null && resource.exists()) {
                cacheAtEdge(segmentPath, resource);
            }
        }
        
        return resource;
    }
    
    public void preloadPopularContent() {
        // Get popular videos from analytics
        List<Long> popularVideoIds = analyticsService.getPopularVideos(Duration.ofDays(1), 100);
        
        for (Long videoId : popularVideoIds) {
            // Preload to edge locations
            preloadVideoToEdge(videoId);
        }
    }
    
    private void preloadVideoToEdge(Long videoId) {
        Video video = videoRepository.findById(videoId)
            .orElseThrow(() -> new VideoNotFoundException(videoId));
        
        // Preload master playlist and high-quality segments
        for (VideoQuality quality : video.getAvailableQualities()) {
            if (quality.getBitrate() >= 2_000_000) { // 2 Mbps and above
                preloadQualityToEdge(videoId, quality);
            }
        }
    }
}
```

## 🎯 Mini-Tasks (30 min)

1. **Implement Live Streaming**: Real-time RTMP ingestion
2. **Add Subtitle Support**: Multiple language tracks
3. **Create Recommendation Engine**: ML-based suggestions
4. **Build Admin Dashboard**: Content management interface

## 🏆 Success Criteria
- [ ] Stream to 1M+ concurrent viewers
- [ ] Achieve <2 second startup time
- [ ] Support 10+ video qualities
- [ ] Maintain 99.9% streaming uptime
- [ ] Process 1TB+ video uploads daily