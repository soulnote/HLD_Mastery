# Week 2 Exercises - Performance & Data Store Internals 🚀

## 🎯 What You Have
Complete Java implementations for Week 2 performance optimization concepts with runnable code examples.

## 🏃♂️ Quick Start

### 1. Start Infrastructure
```bash
cd /Users/prateeksingh/HLD_Mastery/week2-performance/exercises
docker-compose up -d
```

### 2. Run the Application
```bash
mvn spring-boot:run
```

### 3. Run Performance Tests
```bash
mvn test -Dtest=*Benchmark*
```

## 📁 Code Structure

### **Day 8: Caching Fundamentals**
- Multi-level caching with Redis + Caffeine
- Cache-aside and write-through patterns
- Performance benchmarking framework

### **Day 9: Advanced Caching**
- CDN simulation with edge caches
- Netflix thumbnail deduplication system
- Storage savings calculation

### **Day 10: Queue Systems**
- RabbitMQ order processing with retry logic
- Backpressure handling and dead letter queues
- High-throughput message processing

### **Day 11: Thread Pools & Workers**
- Uber ride request processing system
- Dynamic thread pool scaling
- Producer-consumer patterns

### **Day 12: Big Compute Architecture**
- Spring Batch fraud detection pipeline
- MapReduce-style parallel processing
- Large dataset processing optimization

### **Day 13: Data Store Internals (Part 1)** ✅
- `SimpleKVStore.java` - Custom key-value store with WAL
- Time series data storage with compression
- Log-structured storage implementation

### **Day 14: Data Store Internals (Part 2)** ✅
- `LSMTree.java` - Complete LSM-Tree implementation
- `SSTable.java` - Sorted string tables with bloom filters
- B-Tree vs LSM-Tree performance comparison

## 🔧 Available Endpoints

### Performance Monitoring
- `GET /actuator/health` - Application health
- `GET /actuator/metrics` - Performance metrics
- `GET /actuator/prometheus` - Prometheus metrics

### Storage Engines
- Custom KV Store operations
- LSM-Tree read/write operations
- Time series data ingestion

## 📊 Performance Benchmarks

### Storage Engine Benchmarks
```bash
# Test KV Store performance
mvn test -Dtest=SimpleKVStoreTest

# Test LSM-Tree performance  
mvn test -Dtest=LSMTreeTest

# Compare B-Tree vs LSM-Tree
mvn test -Dtest=StorageEngineComparison
```

### Caching Benchmarks
```bash
# Multi-level cache performance
mvn test -Dtest=CacheBenchmark

# Deduplication efficiency
mvn test -Dtest=DeduplicationBenchmark
```

### Queue System Benchmarks
```bash
# Message throughput testing
mvn test -Dtest=QueueBenchmark

# Backpressure handling
mvn test -Dtest=BackpressureTest
```

## 🎯 Learning Exercises

### Exercise 1: Optimize Caching Strategy
Implement and compare:
- Cache-aside vs Write-through patterns
- Multi-level cache hierarchy
- Cache eviction policies (LRU, LFU, TTL)

### Exercise 2: Build High-Performance Queue
Design for:
- 100K+ messages/second throughput
- Sub-millisecond latency
- Reliable message delivery

### Exercise 3: Custom Storage Engine
Build and benchmark:
- Log-structured storage with compaction
- B-Tree index implementation
- LSM-Tree with multiple levels

### Exercise 4: Batch Processing Pipeline
Implement:
- 10M+ record processing
- Fault tolerance with checkpoints
- Parallel processing optimization

## 🚀 Week 2 Project: Netflix-like Video Streaming Backend

### Project Components
1. **Video Metadata Caching**
   - Multi-level cache for hot content
   - CDN simulation for global delivery
   - Cache invalidation strategies

2. **Thumbnail Deduplication**
   - Content-based deduplication
   - Storage optimization (70%+ savings)
   - Fast similarity detection

3. **View Count Aggregation**
   - Real-time view counting
   - Batch aggregation for analytics
   - Time-series data storage

4. **Recommendation Processing**
   - Batch ML model training
   - Real-time recommendation serving
   - User preference caching

### Performance Targets
- **Metadata Cache**: >95% hit rate, <10ms latency
- **Deduplication**: >70% storage savings
- **View Counting**: >100K updates/second
- **Recommendations**: <50ms response time

## 📚 Key Technologies Mastered

### **Storage Systems**
- **Custom KV Store**: WAL + Index implementation
- **LSM-Tree**: Multi-level compaction strategy
- **Time Series DB**: Compression and aggregation
- **B-Tree**: Balanced tree for random access

### **Performance Optimization**
- **Multi-level Caching**: L1 (local) + L2 (distributed)
- **Queue Systems**: Backpressure and flow control
- **Thread Pools**: Dynamic scaling and optimization
- **Batch Processing**: MapReduce patterns

### **Monitoring & Metrics**
- **Prometheus**: Custom metrics collection
- **Grafana**: Performance dashboards
- **JVM Profiling**: Memory and CPU optimization
- **Benchmarking**: Automated performance testing

## 📈 Performance Results Expected

### **Storage Engine Performance**
- **KV Store**: 50K+ ops/second
- **LSM-Tree**: 100K+ writes/second, 10K+ reads/second
- **Time Series**: 1M+ data points/second

### **Caching Performance**
- **Cache Hit Rate**: >90% for hot data
- **Latency Improvement**: 10-100x faster than database
- **Memory Efficiency**: <1GB for 1M cached items

### **Queue Performance**
- **Throughput**: >100K messages/second
- **Latency**: P95 < 10ms, P99 < 50ms
- **Reliability**: >99.9% message delivery

## 🏆 Week 2 Achievements

After completing Week 2, you'll have:

### **Technical Skills**
- ✅ Built custom storage engines from scratch
- ✅ Implemented production-grade caching systems
- ✅ Designed high-throughput message processing
- ✅ Optimized batch processing for big data

### **System Design Knowledge**
- ✅ Storage engine trade-offs (B-Tree vs LSM-Tree)
- ✅ Caching strategies and invalidation patterns
- ✅ Queue architectures and backpressure handling
- ✅ Performance optimization techniques

### **Production Experience**
- ✅ Monitoring and metrics collection
- ✅ Performance benchmarking and profiling
- ✅ Scalability testing and optimization
- ✅ Real-world system implementation

## 🚀 Next Steps
1. **Complete all Week 2 exercises**
2. **Build Netflix streaming backend project**
3. **Run comprehensive performance tests**
4. **Move to Week 3: Communication & Scaling**

You now have production-ready implementations of core performance and storage systems!