# SDE2 System Design - WEEK 2: Performance & Data Stores (Days 8-14)

## Day 8: Caching with Cache Coherence Problems

### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 3**: "Storage and Retrieval" - Cache hierarchies and trade-offs
- **Redis Documentation**: "Redis Persistence" - RDB vs AOF trade-offs
- **Facebook Engineering Blog**: "Scaling Memcache at Facebook" - Multi-level caching at scale
- **Netflix Tech Blog**: "EVCache: Distributed In-Memory Datastore" - Global cache distribution

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Caching sirf performance improvement nahi hai - yeh consistency nightmare ban sakta hai.** Facebook ke cache invalidation problem: Agar user ne profile update kiya, but cache mein purana data hai, toh friends ko inconsistent data dikhega. **Trade-off**: Cache hit ratio vs data freshness. Facebook uses **write-through for critical data** (profile updates) but **write-behind for analytics** (page views).

**Key Trade-offs:**
- **Cache-aside vs Write-through**: Application complexity vs consistency
- **TTL-based vs Event-based invalidation**: Simplicity vs accuracy
- **Local vs Distributed cache**: Latency vs memory efficiency
- **Cache warming vs Cold start**: Startup time vs user experience

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design caching strategy for Flipkart during Big Billion Days sale:
- 100M product catalog
- 50M concurrent users during flash sales
- Product prices change every 5 minutes
- Inventory updates in real-time
- User cart data must be consistent
- 99.99% cache availability required
- <10ms cache response time

**Challenge**: Handle cache invalidation when product goes out of stock during flash sale.

### ✅ **Solution Sketch & Key Takeaways:**
**Multi-Level Caching Architecture:**
```
Browser Cache (5 min TTL) → CDN (1 min TTL) → Application Cache (30 sec TTL) → Database

Cache Strategy by Data Type:
- Product Catalog: Write-through with 5-minute TTL
- Inventory: Write-around with event-based invalidation
- User Cart: Write-through with session-based TTL
- Flash Sale Items: No caching (real-time consistency)
```

**Cache Invalidation Strategy:**
- **Product Updates**: Publish event to invalidate all cache layers
- **Inventory Updates**: Use cache tags for bulk invalidation
- **Flash Sales**: Bypass cache entirely for stock-sensitive items
- **Fallback**: Circuit breaker to database when cache fails

**Interviewer looks for:**
- Understanding of cache coherence problems
- Proper TTL selection based on data characteristics
- Event-driven invalidation for critical data
- Fallback strategies for cache failures

---

## Day 9: Advanced Caching with CDN Edge Cases

### 📚 **Curated High-Quality Resources:**
- **Cloudflare Blog**: "How Cloudflare's Architecture Scales to Handle 10+ Million Requests per Second"
- **Netflix Tech Blog**: "Netflix's Approach to Content Delivery" - Global CDN strategy
- **Akamai Whitepaper**: "State of the Internet" - CDN performance analysis
- **AWS CloudFront Documentation**: "Cache Behaviors and TTLs" - Real-world CDN configuration

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**CDN sirf static content serve karne ke liye nahi hai - yeh dynamic content optimization ka powerful tool hai.** Netflix ka 95% traffic CDN se serve hota hai, including personalized recommendations. **Trade-off**: Edge caching reduces latency but increases complexity in cache invalidation across 200+ edge locations.

**Key Trade-offs:**
- **Static vs Dynamic caching**: Performance vs personalization
- **Geographic distribution**: Latency vs cache hit ratio
- **Cache purging**: Consistency vs propagation delay
- **Edge computing**: Processing power vs network bandwidth

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design CDN strategy for Hotstar streaming IPL matches:
- 50M concurrent viewers globally
- Live video streaming with <3 second latency
- Personalized video quality based on device/network
- Real-time score overlays on video
- Multiple language audio tracks
- Geographic content restrictions (India-only matches)

**Challenge**: How to cache personalized content at edge while maintaining low latency?

### ✅ **Solution Sketch & Key Takeaways:**
**CDN Architecture:**
```
Origin Servers (Mumbai) → Regional CDN (5 regions) → Edge Locations (50+ cities)

Content Strategy:
- Base Video Stream: Cached at all edges (public content)
- Audio Tracks: Cached based on regional language preferences
- Score Overlays: Generated at regional CDN (semi-dynamic)
- Personalized Quality: Edge-side adaptation based on client headers
```

**Caching Rules:**
- **Video Segments**: 24-hour TTL, pre-warmed before match
- **Audio Tracks**: 1-hour TTL, lazy-loaded based on demand
- **Score Data**: 10-second TTL, fetched from origin
- **Geo-restricted Content**: IP-based routing at edge

**Edge Computing:**
- **Quality Adaptation**: Edge servers select appropriate bitrate
- **A/B Testing**: Edge-side feature flags for UI experiments
- **Analytics**: Edge-side event collection and batching

---

## Day 10: Message Queues with Ordering Guarantees

### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 11**: "Stream Processing" - Message ordering and partitioning
- **Apache Kafka Documentation**: "Kafka Guarantees" - Ordering and delivery semantics
- **RabbitMQ Blog**: "Message Ordering in RabbitMQ" - Queue-based ordering
- **AWS SQS Documentation**: "FIFO Queues" - Ordered message processing at scale

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Message ordering sirf technical requirement nahi hai - yeh business logic ko affect karta hai.** Banking system mein agar debit message credit se pehle process ho jaaye, toh account negative balance mein chala jaayega. **Trade-off**: Global ordering (single partition) vs parallelism (multiple partitions). Kafka uses **partition-level ordering** - same key messages go to same partition.

**Key Trade-offs:**
- **Global vs Partition-level ordering**: Consistency vs throughput
- **FIFO vs Priority queues**: Fairness vs business priority
- **At-least-once vs Exactly-once**: Performance vs correctness
- **Push vs Pull model**: Real-time delivery vs consumer control

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design message queue system for Zerodha's trading platform:
- 1M trades per second during market hours
- Order updates must be processed in sequence per user
- Risk management needs real-time position updates
- Audit trail requires exactly-once processing
- Market data broadcasts to 5M users simultaneously
- 99.99% message delivery guarantee

**Challenge**: Ensure trade execution order while maintaining high throughput.

### ✅ **Solution Sketch & Key Takeaways:**
**Queue Architecture:**
```
Trading Engine → Kafka Cluster (Partitioned by user_id)
├── Order Processing (Sequential per user)
├── Risk Management (Real-time aggregation)
├── Audit Service (Exactly-once processing)
└── Market Data Broadcast (Fan-out pattern)

Partitioning Strategy:
- User Orders: Partition by user_id (maintains order per user)
- Market Data: Single partition for global ordering
- Risk Updates: Partition by instrument_id
```

**Message Guarantees:**
- **Order Processing**: Exactly-once with idempotent consumers
- **Risk Management**: At-least-once with deduplication
- **Audit Trail**: Exactly-once with transactional outbox pattern
- **Market Data**: At-least-once with sequence numbers

**Performance Optimizations:**
- **Batch Processing**: Group messages for better throughput
- **Compression**: Reduce network bandwidth usage
- **Consumer Groups**: Parallel processing within partitions
- **Dead Letter Queues**: Handle poison messages

---

## Day 11: Thread Pools with Backpressure Handling

### 📚 **Curated High-Quality Resources:**
- **Java Concurrency in Practice** - Chapter 8: "Applying Thread Pools"
- **Uber Engineering Blog**: "Ringpop: Scalable, Fault-tolerant Application-layer Sharding"
- **Netflix Tech Blog**: "Hystrix: Latency and Fault Tolerance" - Thread pool isolation
- **Dropwizard Metrics**: "Thread Pool Monitoring" - Production thread pool metrics

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Thread pool sirf concurrency ke liye nahi hai - yeh resource isolation aur backpressure handling ka tool hai.** Netflix Hystrix mein har external service ke liye separate thread pool hai. Agar payment service slow hai, toh sirf payment threads block honge, search functionality unaffected rahegi. **Trade-off**: Thread isolation vs resource utilization.

**Key Trade-offs:**
- **Fixed vs Dynamic thread pools**: Predictability vs resource efficiency
- **Bounded vs Unbounded queues**: Memory usage vs request dropping
- **Caller-runs vs Reject policy**: Backpressure vs system overload
- **Thread-per-request vs Event-driven**: Simplicity vs scalability

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design thread pool strategy for Ola's ride matching system:
- 100K ride requests per minute during peak hours
- Driver location updates every 5 seconds
- Ride matching algorithm takes 200ms average
- Payment processing takes 500ms average
- Push notifications to 1M drivers
- System should degrade gracefully under load

**Challenge**: Prevent slow payment processing from affecting ride matching performance.

### ✅ **Solution Sketch & Key Takeaways:**
**Thread Pool Architecture:**
```
Request Processing:
├── Ride Matching Pool (50 threads, bounded queue)
├── Payment Processing Pool (20 threads, separate isolation)
├── Notification Pool (10 threads, async processing)
└── Driver Updates Pool (30 threads, high priority)

Backpressure Handling:
- Ride Matching: Circuit breaker + fallback to cached results
- Payment: Retry with exponential backoff
- Notifications: Drop non-critical notifications under load
- Driver Updates: Always process (critical for matching)
```

**Thread Pool Configuration:**
```java
// Ride Matching - High throughput, low latency
ThreadPoolExecutor rideMatchingPool = new ThreadPoolExecutor(
    50, 50, 60L, TimeUnit.SECONDS,
    new ArrayBlockingQueue<>(1000),
    new ThreadPoolExecutor.CallerRunsPolicy()
);

// Payment Processing - Isolated, fault-tolerant
ThreadPoolExecutor paymentPool = new ThreadPoolExecutor(
    20, 20, 60L, TimeUnit.SECONDS,
    new LinkedBlockingQueue<>(500),
    new ThreadPoolExecutor.AbortPolicy()
);
```

**Monitoring & Alerting:**
- **Queue Size**: Alert when >80% full
- **Thread Utilization**: Scale when >70% busy
- **Rejection Rate**: Circuit breaker when >5%
- **Latency**: P99 latency monitoring per pool

---

## Day 12: Big Compute with Fault Tolerance

### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 10**: "Batch Processing" - MapReduce and distributed computing
- **Google MapReduce Paper**: "MapReduce: Simplified Data Processing on Large Clusters"
- **Spark Documentation**: "Fault Tolerance in Apache Spark" - RDD lineage and recovery
- **Netflix Tech Blog**: "Data Pipeline and ETL Best Practices" - Production batch processing

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Big compute sirf large datasets process karne ke liye nahi hai - yeh fault tolerance aur resource optimization ka challenge hai.** Google MapReduce mein agar ek worker fail ho jaaye, toh master automatically task ko dusre worker pe reschedule kar deta hai. **Trade-off**: Fault tolerance (checkpointing) vs performance (overhead).

**Key Trade-offs:**
- **Batch vs Stream processing**: Latency vs throughput
- **Checkpointing frequency**: Recovery time vs performance overhead
- **Data locality**: Network bandwidth vs load balancing
- **Speculative execution**: Faster completion vs resource waste

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design batch processing system for Paytm's fraud detection:
- Process 100M transactions daily
- ML model training on 1TB historical data
- Feature extraction takes 2 hours for full dataset
- Model retraining every 6 hours
- Handle node failures gracefully
- Results needed within 4-hour SLA

**Challenge**: Optimize for both fault tolerance and processing speed.

### ✅ **Solution Sketch & Key Takeaways:**
**Batch Processing Architecture:**
```
Data Pipeline:
Raw Transactions → Feature Extraction → ML Training → Model Deployment

Processing Framework:
- Apache Spark for distributed processing
- HDFS for fault-tolerant storage
- Kubernetes for container orchestration
- Airflow for workflow management
```

**Fault Tolerance Strategy:**
```
Checkpointing:
- Feature extraction: Checkpoint every 15 minutes
- ML training: Save model state every epoch
- Data partitioning: 1000 partitions for parallel recovery

Recovery Mechanisms:
- RDD lineage for automatic recomputation
- Speculative execution for slow tasks
- Dynamic resource allocation based on load
```

**Performance Optimizations:**
- **Data Locality**: Co-locate compute with data storage
- **Caching**: Cache intermediate results in memory
- **Compression**: Use Snappy compression for I/O
- **Partitioning**: Optimize partition size (128MB blocks)

---

## Day 13: Data Store Internals - Storage Engines

### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 3**: "Storage and Retrieval" - B-trees vs LSM-trees deep dive
- **RocksDB Wiki**: "RocksDB Basics" - LSM-tree implementation details
- **MySQL Documentation**: "InnoDB Storage Engine" - B-tree index implementation
- **Cassandra Documentation**: "How Cassandra Stores Data" - SSTable and compaction

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Storage engine choice system ki performance characteristics define karta hai.** MySQL (B-trees) random reads mein fast hai but writes expensive hain because of page splits. Cassandra (LSM-trees) writes mein fast hai but reads expensive ho sakte hain due to multiple SSTables. **Trade-off**: Read performance vs Write performance.

**Key Trade-offs:**
- **B-trees vs LSM-trees**: Read optimization vs Write optimization
- **Page size**: Memory usage vs I/O efficiency
- **Compaction strategy**: Write amplification vs read amplification
- **Indexing**: Query performance vs storage overhead

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Choose storage engine for Swiggy's order tracking system:
- 1M orders per day with frequent status updates
- Each order has 10-15 status changes on average
- 95% queries are recent order lookups (last 24 hours)
- 5% queries are historical analysis (last 30 days)
- Write-heavy during peak hours (12-2 PM, 7-10 PM)
- Read latency should be <50ms for recent orders

**Challenge**: Optimize for both high write throughput and fast recent data reads.

### ✅ **Solution Sketch & Key Takeaways:**
**Storage Engine Selection:**
```
Hybrid Approach:
- Recent Data (24 hours): LSM-tree based (Cassandra/RocksDB)
  - Optimized for high write throughput
  - Time-based partitioning for fast recent reads
  
- Historical Data (30+ days): B-tree based (PostgreSQL)
  - Optimized for complex analytical queries
  - Compressed storage for cost efficiency
```

**Data Architecture:**
```sql
-- Hot Storage (Cassandra)
CREATE TABLE recent_orders (
    order_id uuid,
    status text,
    timestamp timestamp,
    details text,
    PRIMARY KEY (order_id, timestamp)
) WITH CLUSTERING ORDER BY (timestamp DESC);

-- Cold Storage (PostgreSQL)
CREATE TABLE historical_orders (
    order_id uuid PRIMARY KEY,
    final_status text,
    created_at timestamp,
    completed_at timestamp,
    details jsonb
);
CREATE INDEX idx_created_at ON historical_orders(created_at);
```

**Data Lifecycle:**
- **Real-time Writes**: Direct to Cassandra (LSM-tree)
- **Data Aging**: Daily job moves 24+ hour data to PostgreSQL
- **Query Routing**: Application routes based on timestamp
- **Compaction**: Cassandra auto-compaction for write optimization

---

## Day 14: LSM-trees vs B-trees Production Decision

### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 3**: "Storage and Retrieval" - Detailed comparison with benchmarks
- **Facebook RocksDB Paper**: "MyRocks: LSM-Tree Database Storage Engine"
- **Google Bigtable Paper**: "Bigtable: A Distributed Storage System for Structured Data"
- **ScyllaDB Blog**: "LSM-trees vs B-trees: Which is Better?" - Performance analysis

### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**LSM vs B-tree choice production mein business impact create karta hai.** Facebook ne MySQL se RocksDB (LSM) mein migrate kiya because their workload 90% writes tha. Storage cost 50% kam ho gaya but read latency 20% badh gaya. **Trade-off analysis**: Write amplification vs Read amplification vs Space amplification.

**Key Trade-offs:**
- **Write Amplification**: B-trees (high) vs LSM-trees (medium)
- **Read Amplification**: B-trees (low) vs LSM-trees (high)
- **Space Amplification**: B-trees (medium) vs LSM-trees (low)
- **Compaction Impact**: LSM-trees have periodic performance dips

### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design storage strategy for PhonePe's transaction ledger:
- 500M transactions per day
- Each transaction creates 3-4 ledger entries
- 99.9% queries are balance lookups (recent data)
- 0.1% queries are transaction history (range scans)
- Regulatory requirement: 7-year data retention
- Balance queries must complete in <10ms
- Strong consistency required for financial data

**Challenge**: Balance write performance with read consistency and regulatory compliance.

### ✅ **Solution Sketch & Key Takeaways:**
**Hybrid Storage Strategy:**
```
Tiered Architecture:
1. Hot Tier (Last 30 days): RocksDB (LSM-tree)
   - Optimized for high write throughput
   - In-memory caching for balance lookups
   
2. Warm Tier (1-12 months): PostgreSQL (B-tree)
   - Balanced read/write performance
   - Partitioned by month for efficient queries
   
3. Cold Tier (1-7 years): S3 + Parquet
   - Compressed columnar storage
   - Query via Athena for compliance reports
```

**Data Flow:**
```
Transaction → RocksDB (immediate write)
           → PostgreSQL (daily batch transfer)
           → S3 (monthly archival)

Balance Lookup:
1. Check RocksDB cache (99% hit rate)
2. Fallback to PostgreSQL if needed
3. Aggregate across tiers for complete view
```

**Performance Optimizations:**
- **Write Path**: LSM-tree with write-ahead log for durability
- **Read Path**: Multi-level caching (Redis → RocksDB → PostgreSQL)
- **Compaction**: Scheduled during low-traffic hours
- **Consistency**: Synchronous replication for financial accuracy

**Interviewer looks for:**
- Understanding of workload characteristics (read/write ratio)
- Proper storage engine selection based on access patterns
- Data lifecycle management for cost optimization
- Consistency guarantees for financial systems