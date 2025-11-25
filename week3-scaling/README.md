# Week 3: Communication & Scaling 📡

## 🎯 Learning Objectives
Master service discovery, delivery guarantees, partitioning, and scaling strategies.

## 🗓️ Week Schedule

| Day | Topic | Focus | Java Implementation |
|-----|-------|-------|-------------------|
| 15 | Efficient Communication | Push/Pull, Service Discovery | Eureka, Consul, Load Balancing |
| 16 | Protocol Selection | CDN, Video Streaming | HTTP/2, gRPC streaming |
| 17 | Reliability (Part 1) | Timeouts, Retries, Backoff | Resilience4j, Circuit Breaker |
| 18 | Reliability (Part 2) | Message Delivery Guarantees | Kafka exactly-once semantics |
| 19 | Fast Data Delivery | Batching, Compression | Kafka batching, gzip/snappy |
| 20 | Scaling Data Delivery | Partitioning, Consistent Hashing | Custom partitioner, hash ring |
| 21 | Weekly Project | Realtime Chat System | WebSocket scaling, message routing |

## 🛠️ Tech Stack
- **Service Discovery**: Netflix Eureka, HashiCorp Consul
- **Load Balancing**: Spring Cloud LoadBalancer, Ribbon
- **Resilience**: Resilience4j, Hystrix
- **Streaming**: Kafka Streams, Apache Pulsar
- **Compression**: LZ4, Snappy, Gzip

## 📈 Scaling Targets
- **Service Discovery**: <10ms lookup time
- **Message Throughput**: >1M messages/sec
- **Partition Rebalancing**: <30s
- **Cross-region Latency**: <200ms

## 🎯 Week 3 Project
**WhatsApp-like Chat System**
- Real-time message delivery
- Group chat scaling
- Message ordering guarantees
- Global message routing