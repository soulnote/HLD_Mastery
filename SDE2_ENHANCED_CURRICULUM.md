# SDE2 System Design Mastery - Enhanced 30-Day Curriculum

## WEEK 1: Foundations with Trade-off Analysis (Days 1-7)

### Day 1: System Requirements with Business Impact

#### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 1**: "Reliable, Scalable, and Maintainable Applications" - Focus on quantifying these properties
- **Google SRE Book Chapter 4**: "Service Level Objectives" - Real SLO examples from Google services
- **Meta Engineering Blog**: "Scaling Instagram Infrastructure" - How they handle 2B+ users
- **High Scalability**: "Instagram Architecture: 14 Million Users, Terabytes Of Photos"

#### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
Instagram jaise system mein sirf "users can upload photos" kehna kaafi nahi hai. **Trade-off yeh hai**: Agar aap strict consistency chahte hain (CP in CAP), toh availability compromise hogi during network partitions. Instagram ne **eventual consistency** choose kiya because user experience (availability) zyada important hai than perfect consistency.

**Key Trade-offs:**
- **Consistency vs Availability**: Instagram chooses AP - users can still upload even if some data centers are down
- **Storage vs Compute**: Pre-computed feeds (more storage) vs real-time generation (more compute)
- **Latency vs Throughput**: Caching popular content vs serving all content equally

#### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design requirements for Zomato that handles:
- 10M daily active users
- 1M orders per day
- 99.9% availability SLA
- <3 second order placement latency
- Support for 100K restaurants across India

Define functional and non-functional requirements with specific numbers. Consider peak traffic (lunch/dinner rush), geographic distribution, and payment processing constraints.

#### ✅ **Solution Sketch & Key Takeaways:**
**Functional Requirements:**
- User registration/login, restaurant browsing, order placement, payment processing, order tracking, delivery management

**Non-Functional Requirements:**
- **Availability**: 99.9% (8.76 hours downtime/year)
- **Latency**: Order placement <3s, search <1s, tracking updates <500ms
- **Throughput**: 12 orders/second average, 50 orders/second peak
- **Consistency**: Eventual consistency for restaurant listings, strong consistency for payments
- **Scalability**: Handle 10x traffic during festivals

**Interviewer looks for:**
- Quantified requirements with business justification
- Understanding of trade-offs (why eventual consistency for some features)
- Consideration of edge cases (payment failures, restaurant unavailability)

---

### Day 2: SLA/SLO/SLI with Real Business Impact

#### 📚 **Curated High-Quality Resources:**
- **Google SRE Book Chapter 2**: "The Production Environment at Google" - Real SLI/SLO examples
- **Uber Engineering Blog**: "Monitoring Cassandra at Scale" - How Uber defines SLOs for database systems
- **Netflix Tech Blog**: "Chaos Engineering" - How they use SLOs to measure system resilience
- **AWS Well-Architected Framework**: "Reliability Pillar" - Industry standard SLA definitions

#### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
SLA/SLO/SLI sirf numbers nahi hain - yeh business decisions hain. **WhatsApp ka 99.999% availability SLO** (5.26 minutes downtime/year) Google Search ke 99.9% se zyada strict kyun hai? Because messaging is **synchronous communication** - agar down hai toh users immediately notice karte hain.

**Trade-offs:**
- **Tighter SLOs = Higher Costs**: 99.9% to 99.99% jaane mein cost 10x badh jaati hai
- **User Experience vs Engineering Complexity**: Better SLOs need redundancy, monitoring, automation
- **Global vs Regional SLOs**: Global 99.9% might mean some regions get 99.5%

#### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design SLOs for WhatsApp that supports:
- 2B monthly active users
- 100B messages per day
- Global deployment across 15 regions
- End-to-end encryption requirement
- Support for media messages (images, videos)

Define specific SLIs and SLOs for: Message delivery success rate, message delivery latency, login success rate, media upload success rate, and system availability.

#### ✅ **Solution Sketch & Key Takeaways:**
**Key SLIs/SLOs:**
- **Message Delivery**: 99.95% of messages delivered within 1 second
- **Availability**: 99.99% uptime (52.6 minutes downtime/year)
- **Login Success**: 99.9% of login attempts succeed within 3 seconds
- **Media Upload**: 99.5% of media uploads complete within 30 seconds
- **Cross-Region Latency**: 95% of cross-region messages delivered within 500ms

**Architecture Implications:**
- Need multi-region deployment with data replication
- Message queuing system for reliability
- CDN for media content
- Circuit breakers for graceful degradation

---

### Day 3: Hardware & Infrastructure Trade-offs

#### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 2**: "Data Models and Query Languages" - How hardware affects data model choices
- **AWS Architecture Center**: "Multi-Region Application Architecture" - Real deployment patterns
- **Google Cloud Blog**: "Understanding Zones and Regions" - Network latency between zones
- **Netflix Tech Blog**: "Active-Active for Multi-Regional Resilience" - How Netflix handles region failures

#### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Hardware placement sirf cost optimization nahi hai - yeh availability aur latency ka trade-off hai.** AWS mein same AZ mein deployment karne se network latency <1ms milti hai, but single point of failure ban jaata hai. Multi-AZ deployment mein 2-5ms latency increase hoti hai but availability badh jaati hai.

**Key Trade-offs:**
- **Single AZ**: Lower latency, lower cost, higher risk
- **Multi-AZ**: Higher availability, higher latency, higher cost
- **Multi-Region**: Global reach, disaster recovery, complexity in data consistency
- **Edge Locations**: Faster content delivery, cache invalidation challenges

#### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design infrastructure for PUBG Mobile that needs:
- <50ms latency for gameplay in India
- Support for 10M concurrent players
- 99.99% availability during peak hours (7-11 PM)
- Real-time matchmaking across regions
- Game state synchronization between players

Consider AWS regions in Mumbai, Singapore, Tokyo. Player distribution: 60% India, 25% Southeast Asia, 15% East Asia.

#### ✅ **Solution Sketch & Key Takeaways:**
**Infrastructure Design:**
- **Primary Region**: Mumbai (ap-south-1) for Indian players
- **Secondary Regions**: Singapore (ap-southeast-1), Tokyo (ap-northeast-1)
- **Multi-AZ Deployment**: Each region spans 3 AZs for 99.99% availability
- **Edge Locations**: CloudFront for game assets, static content
- **Cross-Region Replication**: Player profiles, leaderboards (eventual consistency)
- **Regional Game Servers**: Real-time gameplay stays within region

**Network Architecture:**
- **Load Balancers**: Application Load Balancer in each AZ
- **Auto Scaling**: Based on concurrent players per region
- **Database**: RDS Multi-AZ for player data, ElastiCache for session data
- **Real-time Communication**: WebSocket connections with sticky sessions

---

### Day 4: Communication Patterns with Failure Scenarios

#### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 4**: "Encoding and Evolution" - How communication protocols evolve
- **Uber Engineering Blog**: "Introducing Domain-Oriented Microservice Architecture" - Service communication patterns
- **Netflix Tech Blog**: "Zuul 2: The Netflix Journey to Asynchronous, Non-Blocking Systems"
- **Martin Fowler's Blog**: "Microservices" - Communication anti-patterns and solutions

#### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Synchronous vs Asynchronous communication ka choice system ki fate decide karta hai.** Zomato mein order placement synchronous hai (user wait karta hai confirmation ke liye), but delivery tracking asynchronous hai (push notifications). **Trade-off**: Sync gives immediate feedback but creates tight coupling; Async gives better scalability but complex error handling.

**Key Trade-offs:**
- **Sync Communication**: Immediate consistency, simple error handling, but cascading failures
- **Async Communication**: Better fault tolerance, scalability, but eventual consistency challenges
- **Request-Response vs Event-Driven**: RPC for immediate results, events for loose coupling
- **Protocol Choice**: HTTP/REST (simple), gRPC (performance), Message Queues (reliability)

#### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design communication strategy for Swiggy's order processing:
- Order placement must confirm within 2 seconds
- Restaurant notification should be immediate
- Delivery partner assignment can be asynchronous
- Payment processing needs strong consistency
- Order tracking updates should reach user within 5 seconds
- Handle 1000 orders/second during peak hours

Services: User Service, Restaurant Service, Payment Service, Delivery Service, Notification Service

#### ✅ **Solution Sketch & Key Takeaways:**
**Communication Design:**
```
Order Placement Flow:
User → API Gateway → Order Service (sync)
Order Service → Payment Service (sync, 2PC)
Order Service → Restaurant Queue (async)
Order Service → Delivery Queue (async)
Order Service → User (sync response)

Tracking Updates:
Delivery Service → Event Bus → Notification Service → User (async)
```

**Protocol Selection:**
- **Sync**: gRPC for internal service calls (Order→Payment)
- **Async**: Kafka for event streaming (order events, tracking updates)
- **Real-time**: WebSocket for live order tracking
- **External**: REST APIs for mobile apps

---

### Day 5: Network Protocols with Performance Analysis

#### 📚 **Curated High-Quality Resources:**
- **High Performance Browser Networking** by Ilya Grigorik - Chapters on HTTP/2 and WebSocket
- **Cloudflare Blog**: "HTTP/3: the past, the present, and the future" - Protocol evolution
- **Discord Engineering Blog**: "How Discord Handles Two and Half Million Concurrent Voice Users" - WebRTC at scale
- **WhatsApp Engineering Blog**: "The Technology Behind WhatsApp" - Protocol choices for messaging

#### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Protocol selection sirf technical decision nahi hai - yeh user experience define karta hai.** Hotstar ne HTTP/2 choose kiya video streaming ke liye because multiplexing allows multiple video chunks over single connection, reducing latency. But gaming apps use UDP because **low latency > reliability** for real-time gameplay.

**Key Trade-offs:**
- **HTTP/1.1 vs HTTP/2**: Head-of-line blocking vs multiplexing complexity
- **TCP vs UDP**: Reliability vs latency (gaming uses UDP, banking uses TCP)
- **WebSocket vs Server-Sent Events**: Bidirectional vs unidirectional communication
- **HTTP/3 (QUIC)**: Better performance but limited browser support

#### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design protocol strategy for Hotstar during IPL:
- 50M concurrent viewers expected
- Live video streaming with <3 second latency
- Real-time chat during matches
- Live score updates every ball
- Video quality adaptation based on network
- Support for mobile, web, smart TV platforms

Choose protocols for video streaming, chat, live updates, and API communication.

#### ✅ **Solution Sketch & Key Takeaways:**
**Protocol Architecture:**
```
Video Streaming: HLS over HTTP/2
- Adaptive bitrate streaming
- CDN distribution with HTTP/2 multiplexing
- Fallback to HTTP/1.1 for older devices

Real-time Chat: WebSocket
- Bidirectional communication for chat
- Connection pooling for scalability
- Fallback to Server-Sent Events

Live Updates: Server-Sent Events
- Unidirectional score updates
- Automatic reconnection
- Lower overhead than WebSocket

API Communication: HTTP/2 + gRPC
- Mobile apps use HTTP/2 REST APIs
- Internal services use gRPC
- Connection reuse for better performance
```

---

### Day 6: Async Messaging with Delivery Guarantees

#### 📚 **Curated High-Quality Resources:**
- **DDIA Chapter 11**: "Stream Processing" - Event-driven architectures
- **Confluent Blog**: "Apache Kafka vs RabbitMQ" - Message broker comparison
- **Uber Engineering Blog**: "Reliable Reprocessing and Dead Letter Queues with Apache Kafka"
- **LinkedIn Engineering Blog**: "Running Kafka at Scale" - Production Kafka deployment

#### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**Message encoding ka choice system evolution determine karta hai.** JSON human-readable hai but 3x larger than Protobuf. Netflix ne Protobuf choose kiya because **bandwidth cost > developer productivity** at their scale (200+ countries). But startups often choose JSON because **development speed > optimization**.

**Key Trade-offs:**
- **JSON vs Protobuf vs Avro**: Readability vs size vs schema evolution
- **At-least-once vs Exactly-once**: Performance vs correctness
- **Push vs Pull**: Real-time delivery vs consumer control
- **Ordering vs Parallelism**: Message order vs processing speed

#### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design messaging system for PhonePe's payment processing:
- 100M transactions per day
- Payment events must be processed exactly once
- Fraud detection needs real-time event stream
- Accounting system needs ordered transaction events
- Notification service can handle duplicate messages
- Audit logs must capture all events permanently

Services: Payment Service, Fraud Detection, Accounting, Notifications, Audit

#### ✅ **Solution Sketch & Key Takeaways:**
**Messaging Architecture:**
```
Event Flow:
Payment Service → Kafka Topic (payment-events)
├── Fraud Detection (real-time, at-least-once)
├── Accounting (ordered, exactly-once)
├── Notifications (async, at-least-once)
└── Audit (persistent, exactly-once)

Encoding Strategy:
- Protobuf for internal services (performance)
- JSON for external APIs (compatibility)
- Avro for audit logs (schema evolution)
```

---

### Day 7: URL Shortener with Scale Analysis

#### 📚 **Curated High-Quality Resources:**
- **System Design Interview Book** by Alex Xu - URL Shortener chapter
- **TinyURL Engineering Blog**: "How TinyURL Works" - Real implementation details
- **Bitly Engineering Blog**: "Lessons Learned Building Distributed Systems at Bitly"
- **DDIA Chapter 6**: "Partitioning" - Sharding strategies for URL shorteners

#### 🧠 **SDE2 Deep-Dive Concept (The "Why"):**
**URL Shortener simple lagta hai but scale pe complex ho jaata hai.** bit.ly generates 600M+ links per month. **Key trade-off**: Custom aliases (user-friendly) vs auto-generated (scalable). Custom aliases need global uniqueness check, auto-generated can be distributed easily.

**Architecture Trade-offs:**
- **SQL vs NoSQL**: ACID for analytics vs scale for redirects
- **Cache Strategy**: Write-through (consistency) vs write-behind (performance)
- **Encoding**: Base62 (readable) vs Base64 (compact)
- **Sharding**: Range-based (hot spots) vs hash-based (even distribution)

#### 🛠️ **Practical Exercise with Constraints:**
**Scenario**: Design URL shortener like bit.ly with:
- 100M URLs shortened per day
- 10:1 read-to-write ratio (1B redirects per day)
- 99.9% availability
- <100ms redirect latency
- Support custom aliases
- Analytics on click patterns
- 5-year data retention

Scale: 1150 writes/sec, 11,500 reads/sec, 100TB storage over 5 years

#### ✅ **Solution Sketch & Key Takeaways:**
**High-Level Architecture:**
```
Client → Load Balancer → API Gateway → URL Service
                                    ├── Cache (Redis)
                                    ├── Database (Cassandra)
                                    └── Analytics Service → Data Warehouse

URL Generation:
- Base62 encoding (a-z, A-Z, 0-9)
- 7-character URLs = 62^7 = 3.5 trillion combinations
- Counter-based generation with multiple ranges per server
```

**Database Design:**
```sql
-- URL Mapping (Cassandra)
CREATE TABLE urls (
    short_url text PRIMARY KEY,
    long_url text,
    user_id uuid,
    created_at timestamp,
    expires_at timestamp
);
```

**Caching Strategy:**
- **L1 Cache**: Application-level cache for hot URLs
- **L2 Cache**: Redis cluster for distributed caching
- **Cache Policy**: LRU eviction, 24-hour TTL
- **Cache Warming**: Pre-load popular URLs