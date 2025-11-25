# Day 21: Realtime Chat System Project (Weekly Capstone)

## 🎯 Project Goal
Build a complete WhatsApp-like realtime chat system with message delivery guarantees, scaling, and global distribution.

## 📋 Project Requirements

### Functional Requirements
- [ ] Real-time 1:1 and group messaging
- [ ] Message delivery status (sent, delivered, read)
- [ ] Online presence tracking
- [ ] Message history and search
- [ ] File and media sharing
- [ ] Push notifications
- [ ] Multi-device synchronization

### Non-Functional Requirements
- [ ] **Scale**: 2B users, 100B messages/day
- [ ] **Latency**: <100ms message delivery (P95)
- [ ] **Availability**: 99.99% uptime
- [ ] **Consistency**: Message ordering per chat
- [ ] **Reliability**: At-least-once delivery guarantee

## 🏗️ System Architecture

### High-Level Design
```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│   Mobile Apps   │    │   Web Clients   │    │  Desktop Apps   │
└─────────────────┘    └─────────────────┘    └─────────────────┘
         │                       │                       │
         └───────────────────────┼───────────────────────┘
                                 │
                    ┌─────────────────┐
                    │  Load Balancer  │
                    │    (nginx)      │
                    └─────────────────┘
                                 │
                    ┌─────────────────┐
                    │  API Gateway    │
                    │ (Rate Limiting) │
                    └─────────────────┘
                                 │
        ┌────────────────────────┼────────────────────────┐
        │                       │                        │
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│  Chat Service   │    │ Presence Service│    │ Notification    │
│  (WebSocket)    │    │   (Redis)       │    │   Service       │
└─────────────────┘    └─────────────────┘    └─────────────────┘
        │                       │                        │
        └───────────────────────┼────────────────────────┘
                                │
                    ┌─────────────────┐
                    │ Message Queue   │
                    │    (Kafka)      │
                    └─────────────────┘
                                 │
        ┌────────────────────────┼────────────────────────┐
        │                       │                        │
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│   PostgreSQL    │    │     Redis       │    │   Elasticsearch │
│ (User/Chat DB)  │    │    (Cache)      │    │   (Search)      │
└─────────────────┘    └─────────────────┘    └─────────────────┘
```

## 💻 Implementation (120 min)

### WebSocket Chat Service

```java
// ChatWebSocketHandler.java
@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {
    
    private final ChatService chatService;
    private final PresenceService presenceService;
    private final MessageDeliveryService deliveryService;
    private final Map<String, WebSocketSession> userSessions;
    private final Map<String, Set<String>> chatSubscriptions;
    
    public ChatWebSocketHandler(ChatService chatService, 
                               PresenceService presenceService,
                               MessageDeliveryService deliveryService) {
        this.chatService = chatService;
        this.presenceService = presenceService;
        this.deliveryService = deliveryService;
        this.userSessions = new ConcurrentHashMap<>();
        this.chatSubscriptions = new ConcurrentHashMap<>();
    }
    
    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String userId = extractUserId(session);
        if (userId != null) {
            userSessions.put(userId, session);
            presenceService.setUserOnline(userId);
            
            // Send pending messages
            deliveryService.deliverPendingMessages(userId);
            
            log.info("User {} connected via WebSocket", userId);
        }
    }
    
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        String userId = extractUserId(session);
        if (userId != null) {
            userSessions.remove(userId);
            presenceService.setUserOffline(userId);
            
            // Clean up subscriptions
            chatSubscriptions.entrySet().removeIf(entry -> entry.getValue().contains(userId));
            
            log.info("User {} disconnected from WebSocket", userId);
        }
    }
    
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        try {
            ChatMessage chatMessage = parseMessage(message.getPayload());
            String userId = extractUserId(session);
            
            switch (chatMessage.getType()) {
                case SEND_MESSAGE -> handleSendMessage(userId, chatMessage);
                case JOIN_CHAT -> handleJoinChat(userId, chatMessage.getChatId());
                case LEAVE_CHAT -> handleLeaveChat(userId, chatMessage.getChatId());
                case TYPING_START -> handleTypingStart(userId, chatMessage.getChatId());
                case TYPING_STOP -> handleTypingStop(userId, chatMessage.getChatId());
                case MESSAGE_READ -> handleMessageRead(userId, chatMessage);
            }
            
        } catch (Exception e) {
            log.error("Error handling WebSocket message", e);
            sendErrorMessage(session, "Failed to process message");
        }
    }
    
    private void handleSendMessage(String senderId, ChatMessage message) {
        // Validate message
        if (!chatService.canUserSendMessage(senderId, message.getChatId())) {
            return;
        }
        
        // Save message to database
        Message savedMessage = chatService.saveMessage(
            message.getChatId(), senderId, message.getContent(), message.getMessageType());
        
        // Get chat participants
        List<String> participants = chatService.getChatParticipants(message.getChatId());
        
        // Deliver message to online participants
        ChatMessageEvent event = ChatMessageEvent.builder()
            .messageId(savedMessage.getId())
            .chatId(message.getChatId())
            .senderId(senderId)
            .content(message.getContent())
            .timestamp(savedMessage.getCreatedAt())
            .messageType(message.getMessageType())
            .build();
        
        for (String participantId : participants) {
            if (!participantId.equals(senderId)) {
                deliverMessageToUser(participantId, event);
            }
        }
        
        // Send delivery confirmation to sender
        sendDeliveryConfirmation(senderId, savedMessage.getId(), DeliveryStatus.SENT);
    }
    
    private void deliverMessageToUser(String userId, ChatMessageEvent event) {
        WebSocketSession session = userSessions.get(userId);
        
        if (session != null && session.isOpen()) {
            // User is online - deliver immediately
            try {
                String messageJson = objectMapper.writeValueAsString(event);
                session.sendMessage(new TextMessage(messageJson));
                
                // Mark as delivered
                deliveryService.markMessageDelivered(event.getMessageId(), userId);
                
            } catch (IOException e) {
                log.error("Failed to send message to user {}", userId, e);
                // Queue for later delivery
                deliveryService.queueMessageForDelivery(userId, event);
            }
        } else {
            // User is offline - queue for later delivery
            deliveryService.queueMessageForDelivery(userId, event);
            
            // Send push notification
            notificationService.sendPushNotification(userId, event);
        }
    }
    
    private void handleJoinChat(String userId, String chatId) {
        chatSubscriptions.computeIfAbsent(chatId, k -> ConcurrentHashMap.newKeySet()).add(userId);
        
        // Notify other participants
        broadcastToChatParticipants(chatId, userId, 
            new PresenceEvent(userId, PresenceStatus.JOINED_CHAT, chatId));
    }
    
    private void handleTypingStart(String userId, String chatId) {
        broadcastToChatParticipants(chatId, userId,
            new TypingEvent(userId, chatId, TypingStatus.STARTED));
    }
    
    private void handleMessageRead(String userId, ChatMessage message) {
        deliveryService.markMessageRead(message.getMessageId(), userId);
        
        // Notify sender about read receipt
        String senderId = chatService.getMessageSender(message.getMessageId());
        if (senderId != null) {
            sendReadReceipt(senderId, message.getMessageId(), userId);
        }
    }
    
    private void broadcastToChatParticipants(String chatId, String excludeUserId, Object event) {
        Set<String> participants = chatSubscriptions.get(chatId);
        if (participants != null) {
            participants.stream()
                .filter(participantId -> !participantId.equals(excludeUserId))
                .forEach(participantId -> {
                    WebSocketSession session = userSessions.get(participantId);
                    if (session != null && session.isOpen()) {
                        try {
                            String eventJson = objectMapper.writeValueAsString(event);
                            session.sendMessage(new TextMessage(eventJson));
                        } catch (IOException e) {
                            log.error("Failed to broadcast to participant {}", participantId, e);
                        }
                    }
                });
        }
    }
}
```

### Message Delivery Service

```java
// MessageDeliveryService.java
@Service
public class MessageDeliveryService {
    
    private final MessageRepository messageRepository;
    private final DeliveryStatusRepository deliveryStatusRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final RedisTemplate<String, Object> redisTemplate;
    private final MeterRegistry meterRegistry;
    
    public MessageDeliveryService(MessageRepository messageRepository,
                                DeliveryStatusRepository deliveryStatusRepository,
                                KafkaTemplate<String, Object> kafkaTemplate,
                                RedisTemplate<String, Object> redisTemplate,
                                MeterRegistry meterRegistry) {
        this.messageRepository = messageRepository;
        this.deliveryStatusRepository = deliveryStatusRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.redisTemplate = redisTemplate;
        this.meterRegistry = meterRegistry;
    }
    
    public void queueMessageForDelivery(String userId, ChatMessageEvent event) {
        // Store in Redis for immediate delivery when user comes online
        String queueKey = "pending_messages:" + userId;
        redisTemplate.opsForList().leftPush(queueKey, event);
        redisTemplate.expire(queueKey, Duration.ofDays(7)); // Keep for 7 days
        
        // Also send to Kafka for reliable processing
        MessageDeliveryTask task = MessageDeliveryTask.builder()
            .userId(userId)
            .messageId(event.getMessageId())
            .chatId(event.getChatId())
            .priority(calculatePriority(event))
            .createdAt(Instant.now())
            .build();
        
        kafkaTemplate.send("message-delivery", userId, task);
        
        meterRegistry.counter("message.queued", "user", userId).increment();
    }
    
    public void deliverPendingMessages(String userId) {
        String queueKey = "pending_messages:" + userId;
        
        // Get all pending messages
        List<Object> pendingMessages = redisTemplate.opsForList().range(queueKey, 0, -1);
        
        if (pendingMessages != null && !pendingMessages.isEmpty()) {
            // Clear the queue
            redisTemplate.delete(queueKey);
            
            // Deliver messages in order
            for (Object messageObj : pendingMessages) {
                if (messageObj instanceof ChatMessageEvent event) {
                    deliverMessageToOnlineUser(userId, event);
                }
            }
            
            meterRegistry.counter("message.pending.delivered", 
                "user", userId, "count", String.valueOf(pendingMessages.size())).increment();
        }
    }
    
    public void markMessageDelivered(String messageId, String userId) {
        DeliveryStatus status = DeliveryStatus.builder()
            .messageId(messageId)
            .userId(userId)
            .status(MessageStatus.DELIVERED)
            .deliveredAt(Instant.now())
            .build();
        
        deliveryStatusRepository.save(status);
        
        // Update message delivery count
        messageRepository.incrementDeliveryCount(messageId);
        
        meterRegistry.counter("message.delivered", "user", userId).increment();
    }
    
    public void markMessageRead(String messageId, String userId) {
        DeliveryStatus status = deliveryStatusRepository
            .findByMessageIdAndUserId(messageId, userId)
            .orElse(DeliveryStatus.builder()
                .messageId(messageId)
                .userId(userId)
                .build());
        
        status.setStatus(MessageStatus.READ);
        status.setReadAt(Instant.now());
        
        deliveryStatusRepository.save(status);
        
        // Update message read count
        messageRepository.incrementReadCount(messageId);
        
        meterRegistry.counter("message.read", "user", userId).increment();
    }
    
    @KafkaListener(topics = "message-delivery")
    public void processMessageDelivery(MessageDeliveryTask task) {
        try {
            // Check if user is now online
            if (presenceService.isUserOnline(task.getUserId())) {
                // Try to deliver immediately
                ChatMessageEvent event = reconstructMessageEvent(task);
                if (event != null) {
                    deliverMessageToOnlineUser(task.getUserId(), event);
                }
            } else {
                // Reschedule for later if high priority
                if (task.getPriority() > 5) {
                    scheduleRetryDelivery(task);
                }
            }
            
        } catch (Exception e) {
            log.error("Failed to process message delivery task", e);
            meterRegistry.counter("message.delivery.error").increment();
        }
    }
    
    private void deliverMessageToOnlineUser(String userId, ChatMessageEvent event) {
        // This would integrate with the WebSocket handler
        // For now, we'll simulate the delivery
        
        WebSocketSession session = getWebSocketSession(userId);
        if (session != null && session.isOpen()) {
            try {
                String messageJson = objectMapper.writeValueAsString(event);
                session.sendMessage(new TextMessage(messageJson));
                
                markMessageDelivered(event.getMessageId(), userId);
                
            } catch (IOException e) {
                log.error("Failed to deliver message to online user {}", userId, e);
                // Re-queue for retry
                queueMessageForDelivery(userId, event);
            }
        }
    }
    
    private int calculatePriority(ChatMessageEvent event) {
        // Higher priority for direct messages, lower for group messages
        if (event.getMessageType() == MessageType.DIRECT) {
            return 8;
        } else if (event.getMessageType() == MessageType.GROUP) {
            return 5;
        }
        return 3;
    }
}
```

### Presence Service

```java
// PresenceService.java
@Service
public class PresenceService {
    
    private final RedisTemplate<String, Object> redisTemplate;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final MeterRegistry meterRegistry;
    
    public PresenceService(RedisTemplate<String, Object> redisTemplate,
                          KafkaTemplate<String, Object> kafkaTemplate,
                          MeterRegistry meterRegistry) {
        this.redisTemplate = redisTemplate;
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
    }
    
    public void setUserOnline(String userId) {
        String presenceKey = "presence:" + userId;
        
        UserPresence presence = UserPresence.builder()
            .userId(userId)
            .status(PresenceStatus.ONLINE)
            .lastSeen(Instant.now())
            .deviceInfo(getCurrentDeviceInfo())
            .build();
        
        redisTemplate.opsForValue().set(presenceKey, presence, Duration.ofMinutes(5));
        
        // Publish presence change event
        PresenceChangeEvent event = PresenceChangeEvent.builder()
            .userId(userId)
            .status(PresenceStatus.ONLINE)
            .timestamp(Instant.now())
            .build();
        
        kafkaTemplate.send("presence-changes", userId, event);
        
        meterRegistry.counter("presence.online", "user", userId).increment();
    }
    
    public void setUserOffline(String userId) {
        String presenceKey = "presence:" + userId;
        
        UserPresence presence = (UserPresence) redisTemplate.opsForValue().get(presenceKey);
        if (presence != null) {
            presence.setStatus(PresenceStatus.OFFLINE);
            presence.setLastSeen(Instant.now());
            
            // Keep offline presence for 24 hours
            redisTemplate.opsForValue().set(presenceKey, presence, Duration.ofHours(24));
        }
        
        // Publish presence change event
        PresenceChangeEvent event = PresenceChangeEvent.builder()
            .userId(userId)
            .status(PresenceStatus.OFFLINE)
            .timestamp(Instant.now())
            .build();
        
        kafkaTemplate.send("presence-changes", userId, event);
        
        meterRegistry.counter("presence.offline", "user", userId).increment();
    }
    
    public boolean isUserOnline(String userId) {
        String presenceKey = "presence:" + userId;
        UserPresence presence = (UserPresence) redisTemplate.opsForValue().get(presenceKey);
        
        return presence != null && presence.getStatus() == PresenceStatus.ONLINE;
    }
    
    public UserPresence getUserPresence(String userId) {
        String presenceKey = "presence:" + userId;
        return (UserPresence) redisTemplate.opsForValue().get(presenceKey);
    }
    
    public List<UserPresence> getBulkPresence(List<String> userIds) {
        List<String> keys = userIds.stream()
            .map(userId -> "presence:" + userId)
            .collect(Collectors.toList());
        
        List<Object> presences = redisTemplate.opsForValue().multiGet(keys);
        
        return presences.stream()
            .filter(Objects::nonNull)
            .map(UserPresence.class::cast)
            .collect(Collectors.toList());
    }
    
    @Scheduled(fixedRate = 60000) // Every minute
    public void cleanupStalePresence() {
        // This would scan for stale presence entries and clean them up
        // In a real implementation, you'd use Redis SCAN to iterate through keys
        
        meterRegistry.counter("presence.cleanup.executed").increment();
    }
}
```

### Chat Service with Partitioning

```java
// ChatService.java
@Service
@Transactional
public class ChatService {
    
    private final ChatRepository chatRepository;
    private final MessageRepository messageRepository;
    private final ChatPartitioningService partitioningService;
    private final MeterRegistry meterRegistry;
    
    public ChatService(ChatRepository chatRepository,
                      MessageRepository messageRepository,
                      ChatPartitioningService partitioningService,
                      MeterRegistry meterRegistry) {
        this.chatRepository = chatRepository;
        this.messageRepository = messageRepository;
        this.partitioningService = partitioningService;
        this.meterRegistry = meterRegistry;
    }
    
    public Chat createChat(CreateChatRequest request) {
        Chat chat = Chat.builder()
            .id(UUID.randomUUID().toString())
            .name(request.getName())
            .type(request.getType())
            .createdBy(request.getCreatedBy())
            .createdAt(Instant.now())
            .participants(new HashSet<>(request.getParticipants()))
            .build();
        
        // Determine partition for this chat
        String partition = partitioningService.getPartitionForChat(chat.getId());
        chat.setPartition(partition);
        
        Chat saved = chatRepository.save(chat);
        
        meterRegistry.counter("chat.created", 
            "type", request.getType().name(),
            "partition", partition).increment();
        
        return saved;
    }
    
    public Message saveMessage(String chatId, String senderId, String content, MessageType messageType) {
        // Validate chat exists and user can send
        Chat chat = chatRepository.findById(chatId)
            .orElseThrow(() -> new ChatNotFoundException("Chat not found: " + chatId));
        
        if (!chat.getParticipants().contains(senderId)) {
            throw new UnauthorizedException("User not authorized to send message to this chat");
        }
        
        Message message = Message.builder()
            .id(UUID.randomUUID().toString())
            .chatId(chatId)
            .senderId(senderId)
            .content(content)
            .messageType(messageType)
            .createdAt(Instant.now())
            .partition(chat.getPartition()) // Same partition as chat
            .build();
        
        Message saved = messageRepository.save(message);
        
        // Update chat's last message info
        chat.setLastMessageId(saved.getId());
        chat.setLastMessageAt(saved.getCreatedAt());
        chatRepository.save(chat);
        
        meterRegistry.counter("message.sent",
            "chat_type", chat.getType().name(),
            "message_type", messageType.name(),
            "partition", chat.getPartition()).increment();
        
        return saved;
    }
    
    public List<Message> getChatMessages(String chatId, String userId, Pageable pageable) {
        // Verify user has access to chat
        Chat chat = chatRepository.findById(chatId)
            .orElseThrow(() -> new ChatNotFoundException("Chat not found: " + chatId));
        
        if (!chat.getParticipants().contains(userId)) {
            throw new UnauthorizedException("User not authorized to access this chat");
        }
        
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            List<Message> messages = messageRepository.findByChatIdOrderByCreatedAtDesc(chatId, pageable);
            
            meterRegistry.counter("message.retrieved",
                "chat_id", chatId,
                "partition", chat.getPartition()).increment();
            
            return messages;
            
        } finally {
            sample.stop(Timer.builder("message.retrieval.time")
                .description("Message retrieval time")
                .tag("partition", chat.getPartition())
                .register(meterRegistry));
        }
    }
    
    public List<String> getChatParticipants(String chatId) {
        Chat chat = chatRepository.findById(chatId)
            .orElseThrow(() -> new ChatNotFoundException("Chat not found: " + chatId));
        
        return new ArrayList<>(chat.getParticipants());
    }
    
    public boolean canUserSendMessage(String userId, String chatId) {
        Chat chat = chatRepository.findById(chatId).orElse(null);
        return chat != null && chat.getParticipants().contains(userId);
    }
    
    public String getMessageSender(String messageId) {
        Message message = messageRepository.findById(messageId).orElse(null);
        return message != null ? message.getSenderId() : null;
    }
}
```

## 🎯 Performance Targets

### Scalability Metrics
- **Concurrent Users**: 50M online users
- **Messages per Second**: 1M+ messages/second
- **Chat Rooms**: 500M active chats
- **Message History**: 100B+ messages stored

### Performance Metrics
- **Message Delivery**: P95 < 100ms, P99 < 200ms
- **Presence Updates**: P95 < 50ms
- **Message Search**: P95 < 500ms
- **File Upload**: P95 < 5s for 10MB

### Reliability Metrics
- **Message Delivery**: 99.99% success rate
- **Uptime**: 99.99% availability
- **Data Durability**: 99.999999999% (11 9's)
- **Cross-Region Failover**: < 30s

## 🔧 Deployment Configuration

### Kubernetes Deployment

```yaml
# chat-service-deployment.yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: chat-service
spec:
  replicas: 20
  selector:
    matchLabels:
      app: chat-service
  template:
    metadata:
      labels:
        app: chat-service
    spec:
      containers:
      - name: chat-service
        image: chat-service:latest
        ports:
        - containerPort: 8080
        env:
        - name: KAFKA_BOOTSTRAP_SERVERS
          value: "kafka-cluster:9092"
        - name: REDIS_CLUSTER_NODES
          value: "redis-cluster:7000"
        - name: DATABASE_URL
          valueFrom:
            secretKeyRef:
              name: db-secret
              key: url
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
        readinessProbe:
          httpGet:
            path: /actuator/health/readiness
            port: 8080
          initialDelaySeconds: 30

---
apiVersion: v1
kind: Service
metadata:
  name: chat-service
spec:
  selector:
    app: chat-service
  ports:
  - port: 80
    targetPort: 8080
  type: LoadBalancer

---
apiVersion: autoscaling/v2
kind: HorizontalPodAutoscaler
metadata:
  name: chat-service-hpa
spec:
  scaleTargetRef:
    apiVersion: apps/v1
    kind: Deployment
    name: chat-service
  minReplicas: 20
  maxReplicas: 100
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
        name: websocket_connections
      target:
        type: AverageValue
        averageValue: "1000"
```

## ✅ Success Criteria

### Functional Requirements
- [ ] Real-time message delivery working
- [ ] Group chat with 1000+ participants
- [ ] Message delivery status tracking
- [ ] Online presence system
- [ ] Message search functionality
- [ ] File sharing capability

### Performance Requirements
- [ ] Handle 1M+ concurrent WebSocket connections
- [ ] Process 1M+ messages per second
- [ ] Achieve <100ms message delivery latency
- [ ] Support 500M+ chat rooms
- [ ] Maintain 99.99% uptime

### Scalability Requirements
- [ ] Horizontal scaling with Kubernetes
- [ ] Consistent hashing for chat partitioning
- [ ] Cross-region message replication
- [ ] Auto-scaling based on load
- [ ] Graceful handling of server failures

## 🏆 Week 3 Completion

Congratulations! You've completed Week 3 and built a production-ready realtime chat system. You've applied:

- ✅ Service discovery and efficient communication
- ✅ Protocol selection for video streaming
- ✅ Reliability patterns with retries and circuit breakers
- ✅ Message delivery guarantees (exactly-once semantics)
- ✅ Fast data delivery with batching and compression
- ✅ Scaling with partitioning and consistent hashing
- ✅ Complete realtime chat system implementation

**Next Week**: Protection & Practice - We'll focus on rate limiting, autoscaling, and complete system implementations for production deployment!

## 📚 Resources
- [WebSocket Scaling Patterns](https://socket.io/docs/v4/scaling-up/)
- [Kafka Streams for Real-time Processing](https://kafka.apache.org/documentation/streams/)
- [Redis Pub/Sub for Real-time Features](https://redis.io/topics/pubsub)