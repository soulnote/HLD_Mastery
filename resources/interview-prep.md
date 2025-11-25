# System Design Interview Preparation 🎯

## 🎪 Interview Framework (RADIO Method)

### **R** - Requirements Clarification (5-10 min)
**Functional Requirements:**
- What are the core features?
- Who are the users and how many?
- What are the main use cases?

**Non-Functional Requirements:**
- What's the expected scale (users, data, requests)?
- What are the performance requirements?
- What's the availability requirement?

**Example Questions:**
```
"For a URL shortener like bit.ly:
- Should we support custom aliases?
- What's the expected read/write ratio?
- How long should URLs be stored?
- Do we need analytics?"
```

### **A** - Architecture Design (15-20 min)
**High-Level Components:**
- Load balancers
- Application servers  
- Databases
- Caches
- Message queues

**Data Flow:**
- Request flow (read path)
- Write path
- Critical user journeys

### **D** - Deep Dive (10-15 min)
**Choose 2-3 components to elaborate:**
- Database schema design
- API design
- Caching strategy
- Scaling approach

### **I** - Identify Bottlenecks (5-10 min)
**Common Bottlenecks:**
- Database becomes read/write bottleneck
- Single points of failure
- Network bandwidth limits
- Memory constraints

### **O** - Optimize & Scale (5-10 min)
**Scaling Strategies:**
- Horizontal vs vertical scaling
- Database sharding/partitioning
- Caching layers
- CDN usage
- Microservices decomposition

## 🏢 Company-Specific Patterns

### **FAANG Interview Styles**

#### **Meta (Facebook)**
- Focus on scale (billions of users)
- Real-time features (messaging, feeds)
- Global distribution challenges
- **Common Questions**: Design Facebook Messenger, Instagram, WhatsApp

#### **Amazon**
- Emphasis on reliability and availability
- Cost optimization
- Microservices architecture
- **Common Questions**: Design Amazon Prime Video, Alexa, AWS services

#### **Apple**
- Privacy and security focus
- Mobile-first design
- Offline capabilities
- **Common Questions**: Design iMessage, App Store, iCloud

#### **Netflix**
- Content delivery and streaming
- Recommendation systems
- A/B testing infrastructure
- **Common Questions**: Design Netflix, recommendation engine

#### **Google**
- Search and indexing at scale
- Machine learning integration
- Global infrastructure
- **Common Questions**: Design Google Search, YouTube, Google Drive

## 📚 Essential System Design Patterns

### **1. Load Balancing Patterns**
```java
// Round Robin Load Balancer
public class RoundRobinLoadBalancer {
    private List<Server> servers;
    private AtomicInteger currentIndex = new AtomicInteger(0);
    
    public Server getNextServer() {
        int index = currentIndex.getAndIncrement() % servers.size();
        return servers.get(index);
    }
}
```

### **2. Caching Patterns**
- **Cache-Aside**: Application manages cache
- **Write-Through**: Write to cache and DB simultaneously  
- **Write-Behind**: Write to cache first, DB later
- **Refresh-Ahead**: Proactively refresh before expiry

### **3. Database Patterns**
- **Master-Slave Replication**: Read replicas
- **Sharding**: Horizontal partitioning
- **Federation**: Split databases by function
- **Denormalization**: Trade storage for performance

### **4. Messaging Patterns**
- **Pub/Sub**: Event-driven architecture
- **Message Queues**: Async processing
- **Event Sourcing**: Store events, not state
- **CQRS**: Separate read/write models

## 🎯 Top 20 System Design Questions

### **Beginner Level**
1. Design a URL shortener (bit.ly)
2. Design a pastebin (pastebin.com)
3. Design a simple key-value store
4. Design a basic calculator service
5. Design a parking lot system

### **Intermediate Level**
6. Design Instagram
7. Design Twitter
8. Design a chat system (WhatsApp)
9. Design a notification system
10. Design a web crawler
11. Design a search autocomplete system
12. Design a rate limiter
13. Design a distributed cache
14. Design a file storage system (Dropbox)
15. Design a video streaming service (YouTube)

### **Advanced Level**
16. Design a ride-sharing service (Uber)
17. Design a food delivery system (DoorDash)
18. Design a distributed message queue (Kafka)
19. Design a monitoring system (Datadog)
20. Design a recommendation system (Netflix)

## 🔧 Java Implementation Templates

### **Basic System Template**
```java
// System Design Template
@RestController
public class SystemController {
    
    @Autowired
    private CacheService cacheService;
    
    @Autowired
    private DatabaseService databaseService;
    
    @Autowired
    private MessageQueueService messageQueueService;
    
    @GetMapping("/api/v1/resource/{id}")
    public ResponseEntity<Resource> getResource(@PathVariable String id) {
        // 1. Check cache first
        Resource cached = cacheService.get(id);
        if (cached != null) {
            return ResponseEntity.ok(cached);
        }
        
        // 2. Query database
        Resource resource = databaseService.findById(id);
        if (resource == null) {
            return ResponseEntity.notFound().build();
        }
        
        // 3. Update cache
        cacheService.put(id, resource);
        
        return ResponseEntity.ok(resource);
    }
    
    @PostMapping("/api/v1/resource")
    public ResponseEntity<Resource> createResource(@RequestBody CreateResourceRequest request) {
        // 1. Validate request
        if (!isValid(request)) {
            return ResponseEntity.badRequest().build();
        }
        
        // 2. Save to database
        Resource resource = databaseService.save(request);
        
        // 3. Invalidate cache
        cacheService.evict(resource.getId());
        
        // 4. Publish event for async processing
        messageQueueService.publish("resource.created", resource);
        
        return ResponseEntity.ok(resource);
    }
}
```

## 📊 Estimation Cheat Sheet

### **Storage Calculations**
```
1 KB = 1,000 bytes
1 MB = 1,000 KB = 1,000,000 bytes
1 GB = 1,000 MB = 1,000,000,000 bytes
1 TB = 1,000 GB = 1,000,000,000,000 bytes
1 PB = 1,000 TB

Text: ~1 byte per character
Image: 200KB - 2MB average
Video: 1GB per hour (compressed)
```

### **Performance Numbers**
```
L1 cache reference: 0.5 ns
L2 cache reference: 7 ns
RAM access: 100 ns
SSD random read: 150,000 ns
Network within datacenter: 500,000 ns
Disk seek: 10,000,000 ns
Network intercontinental: 150,000,000 ns
```

### **Capacity Planning**
```
Daily Active Users (DAU): 100M
Peak QPS = DAU * 2 / 86400 = ~2,300 QPS
Peak QPS with 3x factor = ~7,000 QPS

Storage per user per day: 1KB
Daily storage: 100M * 1KB = 100GB
Annual storage: 100GB * 365 = 36.5TB
```

## 🎭 Mock Interview Scenarios

### **Scenario 1: URL Shortener (45 min)**
**Interviewer Prompts:**
- "How would you handle 100M URLs per day?"
- "What if we need custom aliases?"
- "How do you prevent spam and abuse?"
- "Design the database schema"
- "How would you implement analytics?"

### **Scenario 2: Chat System (45 min)**
**Interviewer Prompts:**
- "How do you handle real-time messaging?"
- "What about group chats with 1000+ members?"
- "How do you ensure message ordering?"
- "Design for global users across continents"
- "How do you handle offline users?"

### **Scenario 3: Video Streaming (45 min)**
**Interviewer Prompts:**
- "How do you store and serve videos globally?"
- "What about different video qualities?"
- "How do you handle peak traffic during popular shows?"
- "Design the recommendation system"
- "How do you measure and improve video quality?"

## 🏆 Success Criteria

### **Technical Depth**
- [ ] Explain trade-offs clearly
- [ ] Provide specific numbers and calculations
- [ ] Discuss multiple solution approaches
- [ ] Address scalability proactively
- [ ] Consider failure scenarios

### **Communication Skills**
- [ ] Ask clarifying questions
- [ ] Think out loud
- [ ] Draw clear diagrams
- [ ] Explain technical concepts simply
- [ ] Handle follow-up questions confidently

### **Problem-Solving Approach**
- [ ] Start with simple solution
- [ ] Identify bottlenecks systematically
- [ ] Propose optimizations with reasoning
- [ ] Consider operational aspects
- [ ] Discuss monitoring and alerting

## 📝 Interview Checklist

### **Before the Interview**
- [ ] Practice drawing on whiteboard/online tools
- [ ] Review common system design patterns
- [ ] Prepare questions about company's systems
- [ ] Practice explaining technical concepts
- [ ] Review recent system design trends

### **During the Interview**
- [ ] Clarify requirements thoroughly
- [ ] Start with high-level architecture
- [ ] Dive deep into 2-3 components
- [ ] Discuss trade-offs explicitly
- [ ] Address scalability and reliability
- [ ] Ask for feedback and iterate

### **After the Interview**
- [ ] Reflect on what went well
- [ ] Identify areas for improvement
- [ ] Practice weak areas
- [ ] Update preparation materials
- [ ] Schedule follow-up practice sessions