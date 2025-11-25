# Day 29: Complete Social Media System

## 🎯 Learning Goal
Build a Twitter/Instagram-like social media platform with feeds, notifications, content moderation, and real-time features.

## 📖 Theory (30 min)

### Social Media Architecture
```
Users → Posts → Feed Generation → Content Delivery → Engagement → Analytics
  ↓       ↓           ↓               ↓              ↓           ↓
Profile  Media    Timeline Algo    Push/Pull      Likes/      Metrics
 Data   Storage   Fan-out Model    Strategies    Comments    Collection
```

### Feed Generation Strategies
1. **Push Model**: Pre-compute feeds (write-heavy)
2. **Pull Model**: Compute on-demand (read-heavy)
3. **Hybrid Model**: Push for active users, pull for others

## 💻 Java Implementation (60 min)

### Post Creation Service

```java
@RestController
@RequestMapping("/api/posts")
public class PostController {
    
    private final PostService postService;
    private final MediaService mediaService;
    private final FeedService feedService;
    private final ContentModerationService moderationService;
    
    @PostMapping
    public ResponseEntity<PostResponse> createPost(@RequestBody CreatePostRequest request,
                                                  Authentication auth) {
        
        Long userId = getUserId(auth);
        
        try {
            // Validate content
            validatePostContent(request);
            
            // Process media attachments
            List<MediaAttachment> attachments = processMediaAttachments(request.getMediaIds());
            
            // Create post
            Post post = Post.builder()
                .userId(userId)
                .content(request.getContent())
                .mediaAttachments(attachments)
                .visibility(request.getVisibility())
                .createdAt(Instant.now())
                .status(PostStatus.PENDING_MODERATION)
                .build();
            
            post = postService.save(post);
            
            // Async content moderation
            moderationService.moderateContent(post.getId());
            
            return ResponseEntity.ok(PostResponse.from(post));
            
        } catch (Exception e) {
            return ResponseEntity.badRequest()
                .body(PostResponse.error(e.getMessage()));
        }
    }
    
    @PostMapping("/{postId}/like")
    public ResponseEntity<Void> likePost(@PathVariable Long postId, Authentication auth) {
        Long userId = getUserId(auth);
        
        try {
            postService.likePost(postId, userId);
            
            // Send notification to post author
            notificationService.sendLikeNotification(postId, userId);
            
            return ResponseEntity.ok().build();
            
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }
    
    @PostMapping("/{postId}/comments")
    public ResponseEntity<CommentResponse> addComment(@PathVariable Long postId,
                                                     @RequestBody CreateCommentRequest request,
                                                     Authentication auth) {
        
        Long userId = getUserId(auth);
        
        Comment comment = Comment.builder()
            .postId(postId)
            .userId(userId)
            .content(request.getContent())
            .createdAt(Instant.now())
            .build();
        
        comment = commentService.save(comment);
        
        // Send notification to post author
        notificationService.sendCommentNotification(postId, userId, comment.getId());
        
        return ResponseEntity.ok(CommentResponse.from(comment));
    }
}
```

### Feed Generation Service

```java
@Service
public class FeedService {
    
    private final FollowService followService;
    private final PostRepository postRepository;
    private final FeedRepository feedRepository;
    private final RedisTemplate<String, Object> redisTemplate;
    
    @EventListener
    public void handleNewPost(PostCreatedEvent event) {
        Post post = event.getPost();
        
        // Get followers
        List<Long> followers = followService.getFollowers(post.getUserId());
        
        if (followers.size() <= 1000) {
            // Push model for users with few followers
            pushToFollowerFeeds(post, followers);
        } else {
            // Hybrid approach for popular users
            pushToActiveFollowers(post, followers);
        }
    }
    
    private void pushToFollowerFeeds(Post post, List<Long> followers) {
        for (Long followerId : followers) {
            FeedItem feedItem = FeedItem.builder()
                .userId(followerId)
                .postId(post.getId())
                .authorId(post.getUserId())
                .createdAt(post.getCreatedAt())
                .score(calculateFeedScore(post, followerId))
                .build();
            
            // Add to database feed
            feedRepository.save(feedItem);
            
            // Add to Redis cache for fast access
            String cacheKey = "feed:" + followerId;
            redisTemplate.opsForZSet().add(cacheKey, feedItem, feedItem.getScore());
            
            // Keep only recent 1000 items in cache
            redisTemplate.opsForZSet().removeRange(cacheKey, 0, -1001);
        }
    }
    
    public FeedResponse getUserFeed(Long userId, int page, int size) {
        String cacheKey = "feed:" + userId;
        
        // Try Redis cache first
        Set<Object> cachedItems = redisTemplate.opsForZSet()
            .reverseRange(cacheKey, page * size, (page + 1) * size - 1);
        
        if (!cachedItems.isEmpty()) {
            List<FeedItem> feedItems = cachedItems.stream()
                .map(item -> (FeedItem) item)
                .collect(Collectors.toList());
            
            return buildFeedResponse(feedItems);
        }
        
        // Fallback to database
        Pageable pageable = PageRequest.of(page, size);
        Page<FeedItem> feedPage = feedRepository.findByUserIdOrderByScoreDesc(userId, pageable);
        
        // Cache the results
        cacheFeedItems(userId, feedPage.getContent());
        
        return buildFeedResponse(feedPage.getContent());
    }
    
    private double calculateFeedScore(Post post, Long viewerId) {
        double score = 0.0;
        
        // Time decay (newer posts score higher)
        long ageInHours = Duration.between(post.getCreatedAt(), Instant.now()).toHours();
        score += Math.max(0, 100 - ageInHours);
        
        // Engagement score
        score += post.getLikeCount() * 0.5;
        score += post.getCommentCount() * 1.0;
        score += post.getShareCount() * 2.0;
        
        // Author relationship score
        FollowRelationship relationship = followService.getRelationship(viewerId, post.getUserId());
        if (relationship != null) {
            score += relationship.getInteractionScore();
        }
        
        // Content type bonus
        if (post.hasMedia()) {
            score += 10.0;
        }
        
        return score;
    }
}
```

### Real-time Notification Service

```java
@Service
public class NotificationService {
    
    private final NotificationRepository notificationRepository;
    private final WebSocketService webSocketService;
    private final PushNotificationService pushService;
    private final EmailService emailService;
    
    public void sendLikeNotification(Long postId, Long likerId) {
        Post post = postRepository.findById(postId)
            .orElseThrow(() -> new PostNotFoundException(postId));
        
        if (post.getUserId().equals(likerId)) {
            return; // Don't notify self-likes
        }
        
        Notification notification = Notification.builder()
            .userId(post.getUserId())
            .type(NotificationType.LIKE)
            .actorId(likerId)
            .entityType(EntityType.POST)
            .entityId(postId)
            .createdAt(Instant.now())
            .read(false)
            .build();
        
        notification = notificationRepository.save(notification);
        
        // Send real-time notification
        sendRealTimeNotification(notification);
    }
    
    public void sendFollowNotification(Long followerId, Long followeeId) {
        Notification notification = Notification.builder()
            .userId(followeeId)
            .type(NotificationType.FOLLOW)
            .actorId(followerId)
            .entityType(EntityType.USER)
            .entityId(followerId)
            .createdAt(Instant.now())
            .read(false)
            .build();
        
        notification = notificationRepository.save(notification);
        
        sendRealTimeNotification(notification);
    }
    
    private void sendRealTimeNotification(Notification notification) {
        // WebSocket for real-time updates
        if (webSocketService.isUserOnline(notification.getUserId())) {
            webSocketService.sendNotification(notification.getUserId(), notification);
        }
        
        // Push notification for mobile
        UserPreferences prefs = userPreferencesService.getPreferences(notification.getUserId());
        if (prefs.isPushNotificationsEnabled()) {
            pushService.sendPushNotification(notification);
        }
        
        // Email for important notifications
        if (shouldSendEmail(notification)) {
            emailService.sendNotificationEmail(notification);
        }
    }
    
    @GetMapping("/api/notifications")
    public ResponseEntity<NotificationResponse> getNotifications(Authentication auth,
                                                               @RequestParam(defaultValue = "0") int page,
                                                               @RequestParam(defaultValue = "20") int size) {
        
        Long userId = getUserId(auth);
        
        Pageable pageable = PageRequest.of(page, size);
        Page<Notification> notifications = notificationRepository
            .findByUserIdOrderByCreatedAtDesc(userId, pageable);
        
        // Mark as read
        markNotificationsAsRead(notifications.getContent());
        
        return ResponseEntity.ok(NotificationResponse.from(notifications));
    }
}
```

### Content Moderation Service

```java
@Service
public class ContentModerationService {
    
    private final MLModerationService mlService;
    private final ModerationRuleEngine ruleEngine;
    private final ModerationQueueService queueService;
    
    @Async
    public void moderateContent(Long postId) {
        try {
            Post post = postRepository.findById(postId)
                .orElseThrow(() -> new PostNotFoundException(postId));
            
            ModerationResult result = performModeration(post);
            
            switch (result.getDecision()) {
                case APPROVE:
                    approvePost(post);
                    break;
                    
                case REJECT:
                    rejectPost(post, result.getReason());
                    break;
                    
                case REVIEW:
                    sendForHumanReview(post, result);
                    break;
            }
            
        } catch (Exception e) {
            log.error("Failed to moderate post {}: {}", postId, e.getMessage());
            // Fail safe - send for human review
            sendForHumanReview(postRepository.findById(postId).orElse(null), null);
        }
    }
    
    private ModerationResult performModeration(Post post) {
        // Text content moderation
        TextModerationResult textResult = mlService.moderateText(post.getContent());
        
        // Image moderation (if applicable)
        List<ImageModerationResult> imageResults = new ArrayList<>();
        for (MediaAttachment attachment : post.getMediaAttachments()) {
            if (attachment.getType() == MediaType.IMAGE) {
                ImageModerationResult imageResult = mlService.moderateImage(attachment.getUrl());
                imageResults.add(imageResult);
            }
        }
        
        // Apply business rules
        List<RuleViolation> ruleViolations = ruleEngine.checkRules(post, textResult, imageResults);
        
        // Calculate final decision
        ModerationDecision decision = calculateDecision(textResult, imageResults, ruleViolations);
        
        return ModerationResult.builder()
            .postId(post.getId())
            .decision(decision)
            .textResult(textResult)
            .imageResults(imageResults)
            .ruleViolations(ruleViolations)
            .confidence(calculateConfidence(textResult, imageResults))
            .build();
    }
    
    private void approvePost(Post post) {
        post.setStatus(PostStatus.PUBLISHED);
        post.setPublishedAt(Instant.now());
        postRepository.save(post);
        
        // Trigger feed generation
        eventPublisher.publishEvent(new PostCreatedEvent(post));
        
        // Notify user
        notificationService.sendPostApprovedNotification(post.getUserId(), post.getId());
    }
    
    private void rejectPost(Post post, String reason) {
        post.setStatus(PostStatus.REJECTED);
        post.setRejectionReason(reason);
        postRepository.save(post);
        
        // Notify user
        notificationService.sendPostRejectedNotification(post.getUserId(), post.getId(), reason);
    }
}
```

### User Relationship Service

```java
@Service
public class FollowService {
    
    private final FollowRepository followRepository;
    private final GraphService graphService;
    private final RecommendationService recommendationService;
    
    public void followUser(Long followerId, Long followeeId) {
        if (followerId.equals(followeeId)) {
            throw new IllegalArgumentException("Cannot follow yourself");
        }
        
        // Check if already following
        if (isFollowing(followerId, followeeId)) {
            throw new AlreadyFollowingException();
        }
        
        // Create follow relationship
        Follow follow = Follow.builder()
            .followerId(followerId)
            .followeeId(followeeId)
            .createdAt(Instant.now())
            .build();
        
        followRepository.save(follow);
        
        // Update graph database for recommendations
        graphService.addFollowRelationship(followerId, followeeId);
        
        // Update counters
        updateFollowCounts(followerId, followeeId);
        
        // Send notification
        notificationService.sendFollowNotification(followerId, followeeId);
        
        // Trigger recommendation updates
        recommendationService.updateRecommendations(followerId);
    }
    
    public void unfollowUser(Long followerId, Long followeeId) {
        Follow follow = followRepository.findByFollowerIdAndFolloweeId(followerId, followeeId)
            .orElseThrow(() -> new NotFollowingException());
        
        followRepository.delete(follow);
        
        // Update graph database
        graphService.removeFollowRelationship(followerId, followeeId);
        
        // Update counters
        updateFollowCounts(followerId, followeeId);
    }
    
    public List<Long> getFollowers(Long userId) {
        return followRepository.findFollowersByUserId(userId);
    }
    
    public List<Long> getFollowing(Long userId) {
        return followRepository.findFollowingByUserId(userId);
    }
    
    public List<UserRecommendation> getFollowRecommendations(Long userId, int limit) {
        // Get mutual connections
        List<UserRecommendation> mutualConnections = getMutualConnections(userId, limit / 2);
        
        // Get interest-based recommendations
        List<UserRecommendation> interestBased = getInterestBasedRecommendations(userId, limit / 2);
        
        // Combine and sort by score
        List<UserRecommendation> combined = new ArrayList<>();
        combined.addAll(mutualConnections);
        combined.addAll(interestBased);
        
        return combined.stream()
            .sorted(Comparator.comparing(UserRecommendation::getScore).reversed())
            .limit(limit)
            .collect(Collectors.toList());
    }
    
    private List<UserRecommendation> getMutualConnections(Long userId, int limit) {
        // Find users followed by people you follow
        List<Long> following = getFollowing(userId);
        
        Map<Long, Integer> mutualCounts = new HashMap<>();
        
        for (Long followedUserId : following) {
            List<Long> theirFollowing = getFollowing(followedUserId);
            
            for (Long candidate : theirFollowing) {
                if (!candidate.equals(userId) && !isFollowing(userId, candidate)) {
                    mutualCounts.merge(candidate, 1, Integer::sum);
                }
            }
        }
        
        return mutualCounts.entrySet().stream()
            .map(entry -> UserRecommendation.builder()
                .userId(entry.getKey())
                .score(entry.getValue() * 10.0) // Weight mutual connections highly
                .reason("Followed by " + entry.getValue() + " people you follow")
                .build())
            .sorted(Comparator.comparing(UserRecommendation::getScore).reversed())
            .limit(limit)
            .collect(Collectors.toList());
    }
}
```

### Real-time Activity Feed

```java
@Component
public class ActivityStreamService {
    
    private final KafkaTemplate<String, ActivityEvent> kafkaTemplate;
    private final WebSocketService webSocketService;
    
    @EventListener
    public void handlePostLike(PostLikedEvent event) {
        ActivityEvent activity = ActivityEvent.builder()
            .type(ActivityType.POST_LIKED)
            .actorId(event.getUserId())
            .targetId(event.getPostId())
            .timestamp(Instant.now())
            .build();
        
        publishActivity(activity);
    }
    
    @EventListener
    public void handleNewFollow(UserFollowedEvent event) {
        ActivityEvent activity = ActivityEvent.builder()
            .type(ActivityType.USER_FOLLOWED)
            .actorId(event.getFollowerId())
            .targetId(event.getFolloweeId())
            .timestamp(Instant.now())
            .build();
        
        publishActivity(activity);
    }
    
    private void publishActivity(ActivityEvent activity) {
        // Send to Kafka for processing
        kafkaTemplate.send("activity-stream", activity);
    }
    
    @KafkaListener(topics = "activity-stream", groupId = "activity-processor")
    public void processActivity(ActivityEvent activity) {
        // Get relevant users (followers, friends, etc.)
        List<Long> relevantUsers = getRelevantUsers(activity);
        
        // Send real-time updates
        for (Long userId : relevantUsers) {
            if (webSocketService.isUserOnline(userId)) {
                webSocketService.sendActivity(userId, activity);
            }
        }
        
        // Store for activity feed
        storeActivity(activity, relevantUsers);
    }
}
```

## 🎯 Mini-Tasks (30 min)

1. **Implement Stories Feature**: Temporary content with 24h expiry
2. **Add Direct Messaging**: Real-time chat between users
3. **Create Trending Algorithm**: Identify viral content
4. **Build Analytics Dashboard**: User engagement metrics

## 🏆 Success Criteria
- [ ] Support 10M+ active users
- [ ] Generate feeds in <100ms
- [ ] Handle 1M+ posts per day
- [ ] Achieve 99.9% notification delivery
- [ ] Moderate content in <30 seconds