# SDE2 System Design - WEEK 3: Communication & Scaling (Days 15-21)

## Day 15: Service Discovery with Failure Detection

### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 8**: "The Trouble with Distributed Systems" - Network partitions and failure detection
- **Consul Documentation**: "Service Discovery and Health Checking" - Production service mesh
- **Netflix Eureka Blog**: "Eureka! Why You Shouldn't Use ZooKeeper for Service Discovery"
- **Kubernetes Documentation**: "Service Discovery and DNS" - Container orchestration patterns

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Service discovery sirf service location find karne ke liye nahi hai - yeh failure detection aur load balancing ka foundation hai.** Netflix Eureka mein agar service 3 consecutive health checks fail kare, toh automatically traffic routing band ho jaati hai. **Trade-off**: Fast failure detection (frequent health checks) vs network overhead vs false positives during GC pauses.

**Key Trade-offs:**
- **Push vs Pull model**: Real-time updates vs polling overhead
- **Centralized vs Decentralized**: Consistency vs availability during partitions
- **Health check frequency**: Failure detection speed vs network load
- **Service mesh vs Library-based**: Infrastructure complexity vs application control

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design service discovery for Uber's microservices architecture:
- 2000+ microservices across 15 data centers
- Services scale up/down every 30 seconds based on demand
- Network partitions between data centers happen weekly
- 99.99% availability requirement for core services (ride matching)
- Health checks should detect failures within 10 seconds
- Support gradual rollouts (canary deployments)

**Challenge**: Handle network partitions while maintaining service availability.

### ✅ **Solution Sketch & Key Takeaways:**
**Service Discovery Architecture:**
```
Multi-Level Service Discovery:
1. Local Registry (per data center): Consul cluster
2. Global Registry: Cross-DC replication with eventual consistency
3. Client-side Load Balancing: Ribbon/Envoy with local cache
4. Health Checking: Multi-dimensional health (app + infrastructure)

Failure Detection Strategy:
- Application Health: HTTP endpoint every 10 seconds
- Infrastructure Health: CPU/Memory/Disk monitoring
- Dependency Health: Circuit breaker status
- Network Health: Inter-service connectivity checks
```

**Partition Tolerance:**
```
During Network Partition:
- Local services continue using cached registry
- Cross-DC calls fail fast with circuit breakers
- Gradual degradation instead of complete failure
- Manual override capability for critical services
```

**Canary Deployment Support:**
- **Traffic Splitting**: Route 5% traffic to canary instances
- **Health Monitoring**: Enhanced monitoring for canary services
- **Automatic Rollback**: Rollback if error rate >1%
- **Gradual Promotion**: Increase traffic gradually (5% → 25% → 50% → 100%)

---

## Day 16: CDN and Video Streaming Protocols

### 📚 **Curated High-Quality Resources:**
- **Netflix Tech Blog**: "Netflix's Approach to Content Delivery" - Global streaming architecture
- **YouTube Engineering Blog**: "YouTube's Road to HTTPS" - Video delivery optimization
- **Cloudflare Blog**: "HTTP/3 and QUIC: Past, Present, and Future" - Next-gen protocols
- **Apple HLS Specification**: "HTTP Live Streaming" - Adaptive bitrate streaming

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Video streaming protocol choice user experience define karta hai.** YouTube ne DASH choose kiya over HLS because DASH supports multiple codecs (VP9, AV1) while HLS was limited to H.264. **Trade-off**: Protocol flexibility vs client compatibility. DASH gives better compression but HLS has universal support (especially iOS).

**Key Trade-offs:**
- **HLS vs DASH**: iOS compatibility vs codec flexibility
- **WebRTC vs HLS**: Real-time latency vs scalability
- **Adaptive bitrate**: Quality vs bandwidth efficiency
- **Segment size**: Startup latency vs adaptation granularity

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design video delivery for Disney+ Hotstar during World Cup:
- 50M concurrent viewers expected globally
- Live streaming with <5 second latency requirement
- Support 4K, 1080p, 720p, 480p quality levels
- Adaptive bitrate based on network conditions
- Multi-language audio tracks (10+ languages)
- Geographic content restrictions (some matches India-only)
- 99.9% streaming availability during peak events

**Challenge**: Minimize buffering while maintaining quality across diverse network conditions.

### ✅ **Solution Sketch & Key Takeaways:**
**Video Delivery Architecture:**
```
Content Flow:
Live Feed → Transcoding (multiple bitrates) → CDN Distribution → Client Players

Protocol Selection:
- Primary: HLS for broad compatibility
- Fallback: DASH for advanced clients
- Real-time: WebRTC for interactive features (live chat)
- API: HTTP/2 for metadata and control

CDN Strategy:
- Origin Servers: Mumbai, Singapore (live transcoding)
- Regional CDN: 15 regions with 2-second cache TTL
- Edge Locations: 100+ cities with 10-second cache TTL
```

**Adaptive Streaming Logic:**
```javascript
// Client-side adaptation algorithm
function selectBitrate(bandwidth, bufferLevel, screenSize) {
    if (bufferLevel < 5 seconds) {
        return lowestBitrate; // Prioritize buffer health
    }
    
    if (bandwidth > 10 Mbps && screenSize >= 1080p) {
        return highestBitrate;
    }
    
    // Conservative approach: use 70% of available bandwidth
    return findOptimalBitrate(bandwidth * 0.7, screenSize);
}
```

**Geographic Restrictions:**
- **Edge-level Filtering**: IP geolocation at CDN edge
- **Token-based Access**: Signed URLs with geographic claims
- **Fallback Content**: Alternative streams for restricted regions

---

## Day 17: Reliability Patterns with Cascading Failures

### 📚 **Curated High-Quality Resources:**
- **Netflix Hystrix Documentation**: "Circuit Breaker Pattern" - Production implementation
- **Google SRE Book Chapter 22**: "Addressing Cascading Failures" - Real incident analysis
- **AWS Architecture Blog**: "Implementing the Retry Pattern" - Exponential backoff strategies
- **Uber Engineering Blog**: "Designing Resilient Systems Beyond Retries" - Advanced patterns

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Reliability patterns sirf individual service failures handle karne ke liye nahi hain - yeh cascading failures prevent karte hain.** 2016 mein AWS S3 outage ne half of internet down kar diya because services had tight coupling. **Trade-off**: System resilience vs complexity. Circuit breakers add latency (health checks) but prevent cascading failures.

**Key Trade-offs:**
- **Fail-fast vs Retry**: Resource conservation vs success probability
- **Circuit breaker sensitivity**: False positives vs failure detection speed
- **Bulkhead isolation**: Resource utilization vs fault isolation
- **Graceful degradation**: Feature completeness vs system stability

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design reliability patterns for Paytm's payment processing:
- 10M transactions per day during festivals
- Payment gateway has 99.5% availability
- Bank APIs have variable latency (100ms - 5 seconds)
- UPI payments must complete within 30 seconds
- Wallet payments should never fail due to external dependencies
- Fraud detection service occasionally becomes slow (>2 seconds)

**Challenge**: Ensure payment success while preventing cascading failures from external dependencies.

### ✅ **Solution Sketch & Key Takeaways:**
**Reliability Architecture:**
```
Payment Flow with Resilience:
User Request → API Gateway → Payment Service
                          ├── Circuit Breaker → Bank API
                          ├── Circuit Breaker → Fraud Service
                          └── Fallback → Wallet Service

Resilience Patterns:
1. Circuit Breaker: Fail fast when external services are down
2. Bulkhead: Separate thread pools for different payment methods
3. Timeout: 30s for UPI, 5s for wallet, 10s for fraud check
4. Retry: Exponential backoff with jitter for transient failures
```

**Circuit Breaker Configuration:**
```java
// Bank API Circuit Breaker
CircuitBreaker bankCircuitBreaker = CircuitBreaker.ofDefaults("bankAPI");
bankCircuitBreaker.getEventPublisher()
    .onFailureRateExceeded(event -> 
        // Switch to backup payment processor
        enableBackupProcessor()
    );

// Configuration
CircuitBreakerConfig config = CircuitBreakerConfig.custom()
    .failureRateThreshold(50)           // Open when 50% failures
    .waitDurationInOpenState(Duration.ofSeconds(30))
    .slidingWindowSize(10)              // Last 10 calls
    .minimumNumberOfCalls(5)            // Need 5 calls before calculation
    .build();
```

**Graceful Degradation Strategy:**
- **Fraud Service Down**: Use cached risk scores, allow low-value transactions
- **Bank API Slow**: Route to faster backup processor
- **Wallet Service Issues**: Fall back to UPI/card payments
- **Complete Outage**: Queue transactions for later processing

---

## Day 18: Message Delivery Guarantees in Practice

### 📚 **Curated High-Quality Resources:**
- **Apache Kafka Documentation**: "Kafka Exactly Once Semantics" - Transactional messaging
- **RabbitMQ Blog**: "Reliable Delivery with Publisher Confirms" - At-least-once guarantees
- **Google Cloud Pub/Sub**: "Message Delivery Guarantees" - Cloud messaging patterns
- **Uber Engineering Blog**: "Reliable Reprocessing and Dead Letter Queues"

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Message delivery guarantees business logic ko directly impact karte hain.** Banking system mein duplicate payment message process ho jaaye toh customer ka paisa double deduct ho jaayega. **Trade-off**: Exactly-once (expensive, complex) vs At-least-once (cheaper, needs idempotency). Most systems choose at-least-once with idempotent processing.

**Key Trade-offs:**
- **At-most-once vs At-least-once**: Data loss vs duplication
- **Exactly-once vs At-least-once**: Complexity vs performance
- **Synchronous vs Asynchronous acks**: Latency vs throughput
- **Message ordering vs Parallelism**: Consistency vs performance

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design messaging guarantees for Razorpay's payment processing:
- 50M payment events per day
- Payment notifications must reach merchants exactly once
- Refund processing requires strict ordering per transaction
- Webhook deliveries should retry failed attempts
- Audit logs must capture every event (no data loss)
- Settlement calculations need consistent event ordering

**Challenge**: Implement exactly-once delivery for critical financial events while maintaining high throughput.

### ✅ **Solution Sketch & Key Takeaways:**
**Message Guarantee Strategy:**
```
Event Types and Guarantees:
1. Payment Events: Exactly-once (financial accuracy)
2. Merchant Notifications: At-least-once with idempotency
3. Audit Logs: At-least-once with deduplication
4. Settlement Events: Exactly-once with ordering

Implementation Approach:
- Kafka Transactions for exactly-once semantics
- Idempotency keys for duplicate detection
- Outbox pattern for transactional messaging
- Dead letter queues for failed deliveries
```

**Exactly-Once Implementation:**
```java
// Transactional Producer for Payment Events
@Transactional
public void processPayment(PaymentEvent event) {
    // 1. Update database
    paymentRepository.save(event.getPayment());
    
    // 2. Send message in same transaction
    kafkaTransactionManager.executeInTransaction(() -> {
        kafkaTemplate.send("payment-events", event.getPaymentId(), event);
        return null;
    });
}

// Idempotent Consumer for Merchant Notifications
@KafkaListener(topics = "payment-events")
public void sendMerchantNotification(PaymentEvent event) {
    String idempotencyKey = event.getPaymentId() + "-" + event.getEventType();
    
    if (!processedEvents.contains(idempotencyKey)) {
        webhookService.sendNotification(event);
        processedEvents.add(idempotencyKey);
    }
}
```

**Ordering Guarantees:**
- **Per-Transaction Ordering**: Partition by transaction_id
- **Global Ordering**: Single partition for settlement events
- **Parallel Processing**: Use message timestamps for ordering

**Failure Handling:**
- **Transient Failures**: Exponential backoff retry
- **Permanent Failures**: Dead letter queue with manual intervention
- **Poison Messages**: Skip after 3 attempts, alert operations team

---

## Day 19: High-Throughput Data Delivery Optimization

### 📚 **Curated High-Quality Resources:**
- **LinkedIn Engineering Blog**: "Running Kafka at Scale" - Production optimization techniques
- **Confluent Blog**: "Kafka Performance Tuning" - Throughput optimization strategies
- **Netflix Tech Blog**: "Kafka Inside Keystone Pipeline" - Real-time data processing at scale
- **Uber Engineering Blog**: "uReplicator: Uber Engineering's Robust Apache Kafka Replicator"

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**High throughput sirf messages per second nahi hai - yeh end-to-end latency aur resource utilization ka optimization hai.** LinkedIn Kafka cluster 7 million messages per second handle karta hai with <10ms latency. **Trade-off**: Batching increases throughput but adds latency. Compression reduces network usage but increases CPU load.

**Key Trade-offs:**
- **Batching vs Latency**: Throughput optimization vs real-time delivery
- **Compression vs CPU**: Network bandwidth vs processing overhead
- **Replication vs Performance**: Durability vs write throughput
- **Memory vs Disk**: Speed vs cost and durability

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Optimize data pipeline for Flipkart's real-time analytics:
- 100M user events per day (clicks, views, purchases)
- Peak traffic: 50K events per second during sales
- Analytics dashboard needs <1 second data freshness
- Machine learning models need batch processing every hour
- Data retention: 90 days for hot data, 2 years for cold data
- 99.9% data delivery guarantee with <100ms P95 latency

**Challenge**: Balance real-time processing with batch efficiency while maintaining data durability.

### ✅ **Solution Sketch & Key Takeaways:**
**High-Throughput Architecture:**
```
Data Flow:
User Events → Kafka (partitioned) → Stream Processing → Multiple Sinks
                                  ├── Real-time Dashboard (Elasticsearch)
                                  ├── ML Pipeline (HDFS)
                                  └── Data Warehouse (S3 + Parquet)

Optimization Strategies:
1. Producer Batching: 100KB batches or 10ms timeout
2. Compression: LZ4 for speed, Snappy for balance
3. Partitioning: Hash by user_id for even distribution
4. Consumer Groups: Parallel processing per partition
```

**Kafka Configuration for Throughput:**
```properties
# Producer Configuration
batch.size=100000                    # 100KB batches
linger.ms=10                        # Max 10ms wait
compression.type=lz4                # Fast compression
acks=1                              # Leader acknowledgment only

# Broker Configuration  
num.network.threads=8               # Network I/O threads
num.io.threads=16                   # Disk I/O threads
socket.send.buffer.bytes=102400     # 100KB socket buffer
socket.receive.buffer.bytes=102400  # 100KB receive buffer

# Consumer Configuration
fetch.min.bytes=50000               # Minimum fetch size
fetch.max.wait.ms=500               # Max wait for batch
max.partition.fetch.bytes=1048576   # 1MB max per partition
```

**Stream Processing Optimization:**
```java
// Kafka Streams with optimization
StreamsBuilder builder = new StreamsBuilder();
KStream<String, UserEvent> events = builder.stream("user-events");

// Parallel processing with custom partitioner
events
    .selectKey((key, event) -> event.getUserId())  // Repartition by user
    .groupByKey()
    .windowedBy(TimeWindows.of(Duration.ofMinutes(1)))
    .aggregate(
        UserSessionAggregate::new,
        (key, event, aggregate) -> aggregate.add(event),
        Materialized.with(Serdes.String(), userSessionSerde)
    )
    .toStream()
    .to("user-sessions");
```

**Performance Monitoring:**
- **Throughput Metrics**: Messages/second, bytes/second
- **Latency Metrics**: End-to-end processing time
- **Resource Metrics**: CPU, memory, disk I/O, network
- **Consumer Lag**: Real-time monitoring and alerting

---

## Day 20: Data Partitioning and Consistent Hashing

### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 6**: "Partitioning" - Comprehensive partitioning strategies
- **Amazon DynamoDB Paper**: "Dynamo: Amazon's Highly Available Key-value Store"
- **Cassandra Documentation**: "Data Distribution and Replication" - Ring-based partitioning
- **Discord Engineering Blog**: "How Discord Stores Billions of Messages" - Partitioning at scale

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Partitioning sirf data distribution nahi hai - yeh hotspot prevention aur linear scalability ka foundation hai.** WhatsApp messages ko user_id se partition karte hain, not chat_id, because popular group chats would create hotspots. **Trade-off**: Even distribution vs query locality. Consistent hashing solves this but adds complexity in range queries.

**Key Trade-offs:**
- **Hash vs Range partitioning**: Even distribution vs range queries
- **Hot partitions vs Load balancing**: Data locality vs even load
- **Rebalancing frequency**: System stability vs load distribution
- **Cross-partition queries**: Performance vs data consistency

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design partitioning strategy for Instagram's photo storage:
- 100B photos stored globally
- 500M new photos uploaded daily
- Users typically view recent photos (80% queries for last 30 days)
- Celebrity accounts create hotspots (1M followers viewing same photo)
- Geographic distribution: 40% US, 30% Europe, 20% Asia, 10% Others
- Support for both user timeline and photo discovery feeds

**Challenge**: Prevent hotspots while maintaining query performance for both user-specific and global feeds.

### ✅ **Solution Sketch & Key Takeaways:**
**Partitioning Strategy:**
```
Multi-Level Partitioning:
1. Geographic Partitioning: Route by user location
2. Temporal Partitioning: Separate hot (recent) vs cold (old) data
3. Hash Partitioning: Within each region, hash by user_id
4. Replication: 3x replication with cross-AZ distribution

Partition Key Design:
- Primary: hash(user_id) for even distribution
- Secondary: timestamp for temporal locality
- Composite: (region, time_bucket, hash(user_id))
```

**Consistent Hashing Implementation:**
```java
public class ConsistentHashRing {
    private final TreeMap<Long, String> ring = new TreeMap<>();
    private final int virtualNodes = 150; // Virtual nodes per physical node
    
    public void addNode(String node) {
        for (int i = 0; i < virtualNodes; i++) {
            long hash = hash(node + ":" + i);
            ring.put(hash, node);
        }
    }
    
    public String getNode(String key) {
        if (ring.isEmpty()) return null;
        
        long hash = hash(key);
        Map.Entry<Long, String> entry = ring.ceilingEntry(hash);
        
        // Wrap around if no ceiling entry
        return entry != null ? entry.getValue() : ring.firstEntry().getValue();
    }
}
```

**Hotspot Prevention:**
```
Celebrity Photo Handling:
1. Detect viral content (>10K views in 1 hour)
2. Replicate to multiple shards automatically
3. Use CDN for popular content delivery
4. Load balance reads across replicas

Rebalancing Strategy:
- Monitor partition load every 5 minutes
- Trigger rebalancing if load skew >20%
- Use virtual nodes for smooth migration
- Gradual migration to avoid service disruption
```

**Query Optimization:**
- **User Timeline**: Single partition lookup (user_id based)
- **Discovery Feed**: Scatter-gather across multiple partitions
- **Photo Search**: Use secondary indexes with partition pruning
- **Analytics**: Map-reduce across all partitions

---

## Day 21: Real-time Chat System Architecture

### 📚 **Curated High-Quality Resources:**
- **WhatsApp Engineering Blog**: "The Technology Behind WhatsApp" - Real-world messaging architecture
- **Discord Engineering Blog**: "How Discord Stores Billions of Messages" - Message storage at scale
- **Slack Engineering Blog**: "Scaling Slack's Job Queue" - Real-time message processing
- **Signal Technical Blog**: "Technology Preview: Sealed Sender" - Privacy-preserving messaging

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Real-time chat sirf WebSocket connection nahi hai - yeh message ordering, delivery guarantees, aur presence management ka complex system hai.** WhatsApp mein message delivery ka guarantee hai but ordering guarantee sirf per-sender basis pe hai, not global. **Trade-off**: Global ordering (single partition) vs scalability (multiple partitions).

**Key Trade-offs:**
- **WebSocket vs HTTP polling**: Real-time delivery vs connection overhead
- **Message ordering**: Per-sender vs global ordering
- **Delivery guarantees**: At-least-once vs exactly-once
- **Presence tracking**: Real-time updates vs privacy concerns
- **Message storage**: Hot vs cold data separation

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design WhatsApp-like messaging system that supports:
- 2B monthly active users globally
- 100B messages per day
- Group chats up to 256 members
- Message delivery within 100ms globally
- End-to-end encryption for all messages
- Offline message delivery when users come online
- Read receipts and typing indicators
- Media sharing (images, videos, documents)

**Challenge**: Ensure message ordering and delivery guarantees while maintaining global scale and low latency.

### ✅ **Solution Sketch & Key Takeaways:**
**Chat System Architecture:**
```
Client Layer:
Mobile Apps ↔ WebSocket Gateway ↔ Message Router ↔ Chat Service
                                                  ├── Message Store
                                                  ├── User Presence
                                                  ├── Push Notifications
                                                  └── Media Service

Message Flow:
1. Client sends message via WebSocket
2. Gateway authenticates and routes to Chat Service
3. Chat Service stores message and determines recipients
4. For online users: Real-time delivery via WebSocket
5. For offline users: Push notification + store for later delivery
```

**Message Storage Design:**
```sql
-- Message Storage (Cassandra)
CREATE TABLE messages (
    chat_id uuid,
    message_id timeuuid,
    sender_id uuid,
    content text,
    message_type text,
    created_at timestamp,
    PRIMARY KEY (chat_id, message_id)
) WITH CLUSTERING ORDER BY (message_id DESC);

-- User Inbox (for offline delivery)
CREATE TABLE user_inbox (
    user_id uuid,
    chat_id uuid,
    last_message_id timeuuid,
    unread_count int,
    PRIMARY KEY (user_id, chat_id)
);
```

**Real-time Delivery:**
```java
@Component
public class MessageDeliveryService {
    
    @Autowired
    private WebSocketSessionManager sessionManager;
    
    @Autowired
    private PushNotificationService pushService;
    
    public void deliverMessage(Message message, List<String> recipients) {
        for (String userId : recipients) {
            if (sessionManager.isUserOnline(userId)) {
                // Real-time delivery via WebSocket
                sessionManager.sendMessage(userId, message);
            } else {
                // Store for offline delivery
                userInboxService.addMessage(userId, message);
                
                // Send push notification
                pushService.sendNotification(userId, message.getPreview());
            }
        }
    }
}
```

**Message Ordering Strategy:**
```
Ordering Guarantees:
1. Per-chat ordering: Use chat_id as partition key
2. Message IDs: TimeUUID for natural ordering
3. Conflict resolution: Server timestamp wins
4. Group messages: Single partition per group chat

Delivery Guarantees:
1. At-least-once delivery with deduplication
2. Acknowledgment-based delivery confirmation
3. Retry mechanism for failed deliveries
4. Dead letter queue for persistent failures
```

**Presence and Typing Indicators:**
```java
// Presence Management
@Service
public class PresenceService {
    private final RedisTemplate<String, String> redis;
    
    public void updatePresence(String userId, PresenceStatus status) {
        String key = "presence:" + userId;
        redis.opsForValue().set(key, status.toString(), Duration.ofMinutes(5));
        
        // Notify contacts about presence change
        List<String> contacts = contactService.getContacts(userId);
        for (String contactId : contacts) {
            if (sessionManager.isUserOnline(contactId)) {
                sessionManager.sendPresenceUpdate(contactId, userId, status);
            }
        }
    }
}
```

**Scalability Considerations:**
- **Connection Management**: Connection pooling with sticky sessions
- **Message Routing**: Consistent hashing for chat distribution
- **Database Sharding**: Partition by chat_id for locality
- **CDN Integration**: Media files served via CDN
- **Caching Strategy**: Recent messages cached in Redis

**Interviewer looks for:**
- Understanding of real-time communication challenges
- Proper message ordering and delivery guarantees
- Scalability planning for billions of users
- Trade-offs between consistency and performance
- Integration of multiple components (WebSocket, storage, push notifications)