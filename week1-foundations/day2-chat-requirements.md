# Day 2: Chat Application Requirements

## 🎯 Learning Goal
Master requirement gathering and translate business goals into system requirements with SLAs/SLOs.

## 📖 Theory (30 min)

### Requirement Gathering Process
1. **Stakeholder Interviews**: Users, Product, Business
2. **Use Case Analysis**: Primary and secondary flows
3. **Constraint Identification**: Scale, budget, timeline
4. **Success Metrics**: Business KPIs → Technical SLIs

### SLA vs SLO vs SLI
- **SLI** (Service Level Indicator): Actual measurement
- **SLO** (Service Level Objective): Target threshold
- **SLA** (Service Level Agreement): Contract with consequences

## 💻 Java Implementation (45 min)

### SLA Monitoring with Spring Boot

```java
// SLAMonitor.java
@Component
public class SLAMonitor {
    private final MeterRegistry meterRegistry;
    private final Timer responseTimer;
    
    public SLAMonitor(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.responseTimer = Timer.builder("chat.message.response.time")
            .description("Message delivery response time")
            .register(meterRegistry);
    }
    
    public void recordMessageDelivery(Duration responseTime) {
        responseTimer.record(responseTime);
        
        // SLO: 95% of messages delivered within 100ms
        if (responseTime.toMillis() > 100) {
            meterRegistry.counter("chat.slo.violation", "type", "latency").increment();
        }
    }
}
```

### Requirements Model

```java
// ChatRequirements.java
public class ChatRequirements {
    
    // Functional Requirements
    public static class Functional {
        public static final int MAX_MESSAGE_LENGTH = 4096;
        public static final int MAX_GROUP_SIZE = 256;
        public static final Duration MESSAGE_RETENTION = Duration.ofDays(365);
    }
    
    // Non-Functional Requirements  
    public static class NonFunctional {
        public static final double AVAILABILITY_SLA = 99.9; // %
        public static final Duration MAX_MESSAGE_LATENCY = Duration.ofMillis(100);
        public static final long MAX_CONCURRENT_USERS = 10_000_000L;
        public static final double READ_WRITE_RATIO = 10.0; // 10:1
    }
    
    // SLOs
    public static class SLO {
        public static final double MESSAGE_DELIVERY_SUCCESS = 99.95; // %
        public static final Duration P95_RESPONSE_TIME = Duration.ofMillis(50);
        public static final Duration P99_RESPONSE_TIME = Duration.ofMillis(100);
    }
}
```

## 🎯 Mini Task: Chat Application Analysis

### Business Requirements
**Primary Use Cases:**
- Send/receive real-time messages
- Create group chats
- Share media files
- Message history/search

**Business Goals:**
- Increase user engagement by 40%
- Support 10M concurrent users
- 99.9% uptime during peak hours

### Your Task: Complete the Analysis

#### Functional Requirements
```
Core Features:
- [ ] User authentication & profiles
- [ ] 1:1 messaging
- [ ] Group messaging (up to 256 users)
- [ ] Media sharing (images, videos, files)
- [ ] Message status (sent, delivered, read)
- [ ] Push notifications
- [ ] Message search & history
- [ ] Online/offline status

Advanced Features:
- [ ] Message encryption
- [ ] Voice/video calls
- [ ] Message reactions
- [ ] File sharing with preview
```

#### Non-Functional Requirements
Fill in the metrics:

**Scale:**
- Concurrent users: ___M
- Messages per day: ___M  
- Peak messages per second: ___K
- Storage growth: ___TB/month

**Performance SLOs:**
- Message delivery: P95 < ___ms, P99 < ___ms
- Group message fanout: < ___ms for 100 users
- Search response: P95 < ___ms
- File upload: < ___s for 10MB

**Availability:**
- Uptime SLA: 99.___% 
- Recovery time: < ___minutes
- Data durability: 99.____%

#### Technical Constraints
- Budget: $___K/month infrastructure
- Team size: ___ engineers
- Timeline: ___ months to MVP
- Compliance: GDPR, SOC2

## 🔧 Java Exercise: SLA Calculator

```java
// SLACalculator.java - Implement this
public class SLACalculator {
    
    public double calculateUptime(Duration totalTime, Duration downtime) {
        // TODO: Calculate uptime percentage
    }
    
    public Duration maxAllowedDowntime(Duration period, double slaPercent) {
        // TODO: Calculate max downtime for SLA
    }
    
    public boolean isSLOViolation(Duration responseTime, Duration sloThreshold) {
        // TODO: Check if response violates SLO
    }
}

// Write unit tests
@Test
void testUptimeCalculation() {
    // 99.9% uptime = 43.2 minutes downtime per month
}
```

## 📚 Resources (15 min)
- [Google SRE Book - SLI/SLO/SLA](https://sre.google/sre-book/service-level-objectives/)
- [WhatsApp Architecture](https://www.youtube.com/watch?v=vvhC64hQZMk)
- [Spring Boot Actuator Metrics](https://docs.spring.io/spring-boot/docs/current/reference/html/actuator.html)

## ✅ Success Criteria
- [ ] Complete chat requirements analysis
- [ ] Implement SLA monitoring code
- [ ] Calculate realistic SLOs for chat system
- [ ] Understand business → technical requirement translation

**Next**: Day 3 - Hardware Fundamentals & Deployment