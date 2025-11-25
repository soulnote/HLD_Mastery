# Week 3 Exercises - Communication & Scaling 🚀

## 🎯 What You Have
Complete Java implementations for Week 3 communication and scaling concepts with production-ready code examples.

## 🏃♂️ Quick Start

### 1. Start Infrastructure
```bash
cd /Users/prateeksingh/HLD_Mastery/week3-scaling/exercises
docker-compose up -d
```

### 2. Run the Application
```bash
mvn spring-boot:run
```

### 3. Test WebSocket Chat
```bash
# Connect to WebSocket endpoint
wscat -c ws://localhost:8080/chat
```

## 📁 Code Structure

### **Day 15: Efficient Communication** ✅
- Netflix Eureka service discovery implementation
- Push vs Pull communication patterns
- Stock price system with adaptive protocols
- Load balancing and service mesh patterns

### **Day 16: Protocol Selection** ✅
- CDN edge server with range request support
- HLS video streaming with adaptive bitrate
- WebRTC live streaming implementation
- Protocol performance comparison framework

### **Day 17: Reliability (Part 1)** ✅
- Resilience4j circuit breaker patterns
- Exponential backoff with jitter
- Timeout management system
- Bulkhead pattern for resource isolation

### **Day 18: Reliability (Part 2)** ✅
- Kafka exactly-once semantics implementation
- Idempotent message processing
- Message delivery guarantees (at-most, at-least, exactly-once)
- Duplicate detection and deduplication

### **Day 19: Fast Data Delivery** ✅
- High-throughput Kafka producer optimization
- Smart batching with adaptive sizing
- Compression algorithm comparison
- Performance benchmarking framework

### **Day 20: Scaling Data Delivery** ✅
- Consistent hash ring implementation
- Chat message partitioning strategy
- Dynamic partition rebalancing
- Load distribution optimization

### **Day 21: Realtime Chat System** ✅
- Complete WhatsApp-like chat implementation
- WebSocket scaling with message routing
- Message delivery guarantees
- Presence tracking and online status

## 🛠️ Available Endpoints

### Chat System
- `ws://localhost:8080/chat` - WebSocket chat endpoint
- `GET /api/chats/{chatId}/messages` - Get chat messages
- `POST /api/chats` - Create new chat
- `GET /api/presence/{userId}` - Get user presence

### Video Streaming
- `GET /video/{videoId}/manifest.m3u8` - HLS playlist
- `GET /cdn/content/{contentId}` - CDN content delivery
- `GET /video/{videoId}/segment_{n}_{quality}.ts` - Video segments

### Service Discovery
- `GET /eureka/apps` - Service registry
- `GET /api/stocks/{symbol}` - Stock price with load balancing

## 📊 Performance Benchmarks

### Communication Patterns
```bash
# Test push vs pull performance
mvn test -Dtest=CommunicationBenchmark

# Test protocol selection
mvn test -Dtest=ProtocolBenchmark

# Test service discovery
mvn test -Dtest=ServiceDiscoveryBenchmark
```

### Reliability Patterns
```bash
# Test circuit breaker performance
mvn test -Dtest=ReliabilityBenchmark

# Test retry strategies
mvn test -Dtest=RetryBenchmark

# Test delivery guarantees
mvn test -Dtest=DeliveryGuaranteeBenchmark
```

### Scaling Performance
```bash
# Test consistent hashing
mvn test -Dtest=PartitioningBenchmark

# Test batching optimization
mvn test -Dtest=DataDeliveryBenchmark

# Test chat system scaling
mvn test -Dtest=ChatSystemBenchmark
```

## 🎯 Learning Exercises

### Exercise 1: Optimize Communication Patterns
Compare and implement:
- Push vs Pull for different use cases
- Service discovery with health checking
- Protocol selection for video streaming
- Load balancing strategies

### Exercise 2: Build Resilient Systems
Implement and test:
- Circuit breaker with different failure modes
- Retry strategies with exponential backoff
- Timeout management for distributed calls
- Bulkhead pattern for resource isolation

### Exercise 3: Achieve Delivery Guarantees
Build and verify:
- At-most-once delivery (fire-and-forget)
- At-least-once delivery (with retries)
- Exactly-once delivery (idempotent processing)
- Message deduplication strategies

### Exercise 4: Scale Data Delivery
Design and implement:
- Consistent hashing for partitioning
- Dynamic rebalancing algorithms
- Batching optimization for throughput
- Compression for network efficiency

## 🚀 Week 3 Project: WhatsApp-like Chat System

### Project Components
1. **Real-time Messaging**
   - WebSocket connections for instant delivery
   - Message ordering per chat
   - Delivery status tracking (sent, delivered, read)

2. **Scaling Architecture**
   - Consistent hashing for chat partitioning
   - Horizontal scaling with Kubernetes
   - Load balancing across chat servers

3. **Reliability Features**
   - Message delivery guarantees
   - Presence tracking with Redis
   - Offline message queuing
   - Push notifications for offline users

4. **Performance Optimization**
   - Batching for high-throughput messaging
   - Compression for network efficiency
   - Caching for frequently accessed data
   - Connection pooling and resource management

### Performance Targets
- **Concurrent Users**: 1M+ WebSocket connections
- **Message Throughput**: 100K+ messages/second
- **Delivery Latency**: P95 < 100ms, P99 < 200ms
- **Availability**: 99.99% uptime
- **Scalability**: Linear scaling with server count

## 📚 Key Technologies Mastered

### **Communication & Protocols**
- **Service Discovery**: Netflix Eureka, health checking
- **Video Streaming**: HLS, DASH, WebRTC protocols
- **CDN**: Edge caching, range requests
- **WebSocket**: Real-time bidirectional communication

### **Reliability Patterns**
- **Circuit Breaker**: Resilience4j implementation
- **Retry Logic**: Exponential backoff with jitter
- **Timeout Management**: Distributed timeout handling
- **Bulkhead**: Resource isolation patterns

### **Message Delivery**
- **Kafka**: Exactly-once semantics, transactions
- **Idempotency**: Duplicate detection and handling
- **Delivery Guarantees**: At-most, at-least, exactly-once
- **Deduplication**: Content-based and ID-based

### **Scaling Strategies**
- **Consistent Hashing**: Minimal data movement
- **Partitioning**: Chat-based and user-based strategies
- **Batching**: Smart batching with adaptive sizing
- **Compression**: Algorithm selection and optimization

## 📈 Performance Results Expected

### **Communication Performance**
- **Service Discovery**: <10ms lookup time
- **Video Streaming**: <2s startup time, adaptive bitrate
- **WebSocket**: 1M+ concurrent connections per server
- **CDN**: >95% cache hit rate, <50ms edge latency

### **Reliability Performance**
- **Circuit Breaker**: <1ms overhead, 99.9% availability
- **Retry Success**: >95% success rate with 3 retries
- **Timeout Accuracy**: ±10ms timeout precision
- **Bulkhead Isolation**: 0% failure propagation

### **Delivery Performance**
- **Exactly-Once**: 99.99% success rate
- **Message Ordering**: 100% ordering guarantee per partition
- **Deduplication**: <0.01% duplicate rate
- **Idempotency**: 100% safe retry operations

### **Scaling Performance**
- **Consistent Hashing**: <5% load imbalance
- **Rebalancing**: <30s rebalancing time
- **Batching**: 10x throughput improvement
- **Compression**: 60-80% bandwidth savings

## 🏆 Week 3 Achievements

After completing Week 3, you'll have:

### **Technical Skills**
- ✅ Built scalable communication systems
- ✅ Implemented production-grade reliability patterns
- ✅ Mastered message delivery guarantees
- ✅ Designed efficient data delivery systems

### **System Design Knowledge**
- ✅ Protocol selection for different use cases
- ✅ Service discovery and load balancing
- ✅ Fault tolerance and resilience patterns
- ✅ Partitioning and consistent hashing strategies

### **Production Experience**
- ✅ Real-time chat system implementation
- ✅ Video streaming service architecture
- ✅ Distributed system reliability patterns
- ✅ Performance optimization techniques

## 🚀 Next Steps
1. **Complete all Week 3 exercises**
2. **Build WhatsApp-like chat system**
3. **Run comprehensive scaling tests**
4. **Move to Week 4: Protection & Practice**

You now have production-ready implementations of communication and scaling systems that can handle millions of users!