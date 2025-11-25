# Week 1 Exercises - Ready to Run! 🚀

## 🎯 What You Have
Complete Java implementations for all Week 1 concepts with runnable code examples.

## 🏃‍♂️ Quick Start

### 1. Start Infrastructure
```bash
cd /Users/prateeksingh/HLD_Mastery/week1-foundations/exercises
docker-compose up -d
```

### 2. Run the Application
```bash
mvn spring-boot:run
```

### 3. Run Tests
```bash
mvn test
```

## 📁 Code Structure

### **Day 2: SLA Monitoring**
- `SLAMonitor.java` - Metrics collection with Micrometer
- `SLAMonitorTest.java` - Unit tests for uptime calculations

### **Day 4: Communication Patterns**
- `SyncOrderService.java` - Synchronous REST calls (450ms latency)
- `AsyncOrderService.java` - Async with CompletableFuture (300ms latency)

### **Day 5: WebSocket Implementation**
- `LiveCricketHandler.java` - Real-time cricket score updates
- WebSocket endpoint: `ws://localhost:8080/cricket`

### **Day 7: URL Shortener**
- `UrlShortenerService.java` - Complete shortening logic
- `Base62Encoder.java` - Custom encoding algorithm
- Redis caching integration

## 🔧 Available Endpoints

### Health & Metrics
- `GET /actuator/health` - Application health
- `GET /actuator/metrics` - Performance metrics
- `GET /actuator/prometheus` - Prometheus metrics

### WebSocket
- `ws://localhost:8080/cricket` - Live cricket updates

## 📊 Performance Benchmarks

Run these to measure your implementations:

```bash
# Test Base62 encoding performance
mvn test -Dtest=Base62EncoderTest

# Test SLA monitoring
mvn test -Dtest=SLAMonitorTest

# Load test WebSocket connections
# (Use external tool like Artillery or JMeter)
```

## 🎯 Learning Exercises

### Exercise 1: Extend SLA Monitor
Add monitoring for:
- Database query times
- Cache hit rates
- API response codes

### Exercise 2: Optimize Communication
Compare performance:
- Sync vs Async order processing
- HTTP/1.1 vs HTTP/2
- JSON vs Protocol Buffers

### Exercise 3: Scale WebSocket
Test with:
- 1000 concurrent connections
- Message broadcasting
- Connection cleanup

## 🚀 Next Steps
1. Complete all exercises
2. Run performance benchmarks
3. Deploy to cloud (AWS/GCP)
4. Move to Week 2: Performance & Data Stores

## 📚 Key Learnings
- **Metrics**: Micrometer integration for SLA monitoring
- **Async**: CompletableFuture for parallel processing
- **WebSocket**: Real-time bidirectional communication
- **Caching**: Redis integration with Spring Boot
- **Testing**: Unit tests with JUnit 5

You now have production-ready code examples for all Week 1 concepts!