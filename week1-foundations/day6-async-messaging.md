# Day 6: Asynchronous Messaging Internals

## 🎯 Learning Goal
Master messaging patterns, data encoding formats, and understand when to choose JSON vs Protocol Buffers vs Avro.

## 📖 Theory (30 min)

### Messaging Patterns

#### 1. Point-to-Point (Queue)
- **One producer → One consumer**
- **Message consumed once**
- **Use case**: Task processing, load balancing

#### 2. Publish-Subscribe (Topic)
- **One producer → Multiple consumers**
- **Message broadcast to all subscribers**
- **Use case**: Event notifications, real-time updates

#### 3. Request-Reply
- **Synchronous over async transport**
- **Correlation ID for matching**
- **Use case**: RPC over messaging

### Message Acknowledgment

#### Auto-Acknowledge
- **Fast**: No network round-trip
- **Risk**: Message loss on consumer failure
- **Use case**: Non-critical data, high throughput

#### Manual Acknowledge
- **Reliable**: Guaranteed processing
- **Slower**: Network overhead
- **Use case**: Critical business data

### Blocking vs Non-Blocking I/O

#### Blocking I/O
```
Thread 1: [Send] ----wait---- [Response] [Continue]
Thread 2: [Send] ----wait---- [Response] [Continue]
```

#### Non-Blocking I/O (NIO)
```
Thread 1: [Send] [Other Work] [Handle Response]
Thread 2: [Send] [Other Work] [Handle Response]
```

### Data Encoding Comparison

| Format | Size | Speed | Schema Evolution | Human Readable |
|--------|------|-------|------------------|----------------|
| **JSON** | Large | Slow | Limited | Yes |
| **Protocol Buffers** | Small | Fast | Excellent | No |
| **Avro** | Small | Fast | Excellent | No |
| **MessagePack** | Medium | Medium | Limited | No |

## 💻 Java Implementation (45 min)

### Messaging Patterns with RabbitMQ

```java
// MessagingConfig.java
@Configuration
@EnableRabbit
public class MessagingConfig {
    
    // Point-to-Point Queue
    @Bean
    public Queue taskQueue() {
        return QueueBuilder.durable("task.queue")
            .withArgument("x-max-length", 10000)
            .withArgument("x-message-ttl", 300000) // 5 minutes
            .build();
    }
    
    // Publish-Subscribe Exchange
    @Bean
    public TopicExchange notificationExchange() {
        return new TopicExchange("notification.exchange");
    }
    
    @Bean
    public Queue emailQueue() {
        return QueueBuilder.durable("notification.email").build();
    }
    
    @Bean
    public Queue smsQueue() {
        return QueueBuilder.durable("notification.sms").build();
    }
    
    @Bean
    public Binding emailBinding() {
        return BindingBuilder.bind(emailQueue())
            .to(notificationExchange())
            .with("notification.email.*");
    }
    
    @Bean
    public Binding smsBinding() {
        return BindingBuilder.bind(smsQueue())
            .to(notificationExchange())
            .with("notification.sms.*");
    }
}
```

### Producer with Different Acknowledgment Modes

```java
// MessageProducer.java
@Service
public class MessageProducer {
    
    private final RabbitTemplate rabbitTemplate;
    
    public MessageProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
        
        // Configure for reliability
        rabbitTemplate.setConfirmCallback((correlationData, ack, cause) -> {
            if (!ack) {
                log.error("Message not delivered: {}", cause);
                // Implement retry logic
            }
        });
        
        rabbitTemplate.setReturnsCallback(returned -> {
            log.error("Message returned: {}", returned.getReplyText());
            // Handle unroutable messages
        });
    }
    
    // Fire-and-forget (fast, unreliable)
    public void sendTaskAsync(Task task) {
        rabbitTemplate.convertAndSend("task.queue", task);
    }
    
    // With publisher confirmation (reliable)
    public boolean sendTaskReliable(Task task) {
        try {
            rabbitTemplate.convertAndSend("task.queue", task);
            return rabbitTemplate.waitForConfirms(5000); // 5 second timeout
        } catch (Exception e) {
            log.error("Failed to send task", e);
            return false;
        }
    }
    
    // Publish-Subscribe pattern
    public void publishNotification(String type, Object notification) {
        String routingKey = "notification." + type + ".sent";
        rabbitTemplate.convertAndSend("notification.exchange", routingKey, notification);
    }
}
```

### Consumer with Manual Acknowledgment

```java
// TaskConsumer.java
@Component
public class TaskConsumer {
    
    @RabbitListener(queues = "task.queue", ackMode = "MANUAL")
    public void processTask(Task task, Channel channel, @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) {
        try {
            // Process the task
            processBusinessLogic(task);
            
            // Manual acknowledgment - message successfully processed
            channel.basicAck(deliveryTag, false);
            
        } catch (RecoverableException e) {
            // Temporary failure - reject and requeue
            log.warn("Temporary failure processing task: {}", e.getMessage());
            channel.basicNack(deliveryTag, false, true); // requeue = true
            
        } catch (Exception e) {
            // Permanent failure - reject without requeue
            log.error("Permanent failure processing task", e);
            channel.basicNack(deliveryTag, false, false); // requeue = false
            
            // Send to dead letter queue for manual inspection
        }
    }
    
    private void processBusinessLogic(Task task) throws Exception {
        // Simulate processing time
        Thread.sleep(1000);
        
        // Simulate random failures for demo
        if (Math.random() < 0.1) {
            throw new RecoverableException("Database temporarily unavailable");
        }
        if (Math.random() < 0.05) {
            throw new RuntimeException("Invalid task data");
        }
        
        log.info("Task processed successfully: {}", task.getId());
    }
}
```

### Data Encoding Comparison

```java
// EncodingComparison.java
@Component
public class EncodingComparison {
    
    private final ObjectMapper jsonMapper = new ObjectMapper();
    private final MessagePack messagePack = new MessagePack();
    
    public void compareEncodingFormats() {
        User user = new User("john.doe@example.com", "John Doe", 30, 
            Arrays.asList("reading", "coding", "traveling"));
        
        // JSON encoding
        byte[] jsonBytes = encodeJson(user);
        User jsonUser = decodeJson(jsonBytes);
        
        // Protocol Buffers encoding
        byte[] protobufBytes = encodeProtobuf(user);
        UserProto.User protobufUser = decodeProtobuf(protobufBytes);
        
        // MessagePack encoding
        byte[] msgpackBytes = encodeMessagePack(user);
        User msgpackUser = decodeMessagePack(msgpackBytes);
        
        // Compare sizes and performance
        log.info("JSON size: {} bytes", jsonBytes.length);
        log.info("Protobuf size: {} bytes", protobufBytes.length);
        log.info("MessagePack size: {} bytes", msgpackBytes.length);
        
        // Benchmark serialization speed
        benchmarkSerialization(user, 10000);
    }
    
    private byte[] encodeJson(User user) {
        try {
            return jsonMapper.writeValueAsBytes(user);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
    
    private byte[] encodeProtobuf(User user) {
        UserProto.User protoUser = UserProto.User.newBuilder()
            .setEmail(user.getEmail())
            .setName(user.getName())
            .setAge(user.getAge())
            .addAllHobbies(user.getHobbies())
            .build();
        return protoUser.toByteArray();
    }
    
    private byte[] encodeMessagePack(User user) {
        try {
            return messagePack.write(user);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
    
    private void benchmarkSerialization(User user, int iterations) {
        // JSON benchmark
        long jsonStart = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            encodeJson(user);
        }
        long jsonTime = System.nanoTime() - jsonStart;
        
        // Protobuf benchmark
        long protobufStart = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            encodeProtobuf(user);
        }
        long protobufTime = System.nanoTime() - protobufStart;
        
        log.info("JSON serialization: {} ns/op", jsonTime / iterations);
        log.info("Protobuf serialization: {} ns/op", protobufTime / iterations);
        log.info("Protobuf is {}x faster", (double) jsonTime / protobufTime);
    }
}
```

### Protocol Buffers Schema

```protobuf
// user.proto
syntax = "proto3";

package user;

option java_package = "com.example.proto";
option java_outer_classname = "UserProto";

message User {
  string email = 1;
  string name = 2;
  int32 age = 3;
  repeated string hobbies = 4;
  
  // Schema evolution examples
  string phone = 5;           // New optional field
  bool is_premium = 6;        // New field with default
  reserved 7;                 // Reserved for future use
  reserved "old_field_name";  // Reserved field name
}

message UserList {
  repeated User users = 1;
  int32 total_count = 2;
  string next_page_token = 3;
}
```

## 🎯 Mini Task: JSON vs Protocol Buffers Decision

### Scenario
You're building a high-throughput notification system that processes 1M messages/minute.

### Message Types

#### 1. User Notification
```json
{
  "userId": "user123",
  "type": "ORDER_UPDATE", 
  "title": "Order Shipped",
  "message": "Your order #12345 has been shipped",
  "timestamp": 1640995200000,
  "metadata": {
    "orderId": "12345",
    "trackingNumber": "TRK789",
    "estimatedDelivery": "2024-01-15"
  }
}
```

#### 2. System Event
```json
{
  "eventId": "evt_456",
  "source": "payment-service",
  "eventType": "PAYMENT_COMPLETED",
  "aggregateId": "payment_789",
  "version": 1,
  "data": {
    "amount": 99.99,
    "currency": "USD",
    "paymentMethod": "CREDIT_CARD"
  },
  "timestamp": 1640995200000
}
```

### Your Analysis

For each message type, choose **JSON** or **Protocol Buffers** and justify:

#### User Notification Analysis
- **Format Choice**: ___________
- **Size Estimation**: JSON: ___bytes, Protobuf: ___bytes
- **Performance Impact**: ___________
- **Schema Evolution Needs**: ___________
- **Debugging Requirements**: ___________
- **Final Decision**: ___________

#### System Event Analysis  
- **Format Choice**: ___________
- **Size Estimation**: JSON: ___bytes, Protobuf: ___bytes
- **Performance Impact**: ___________
- **Schema Evolution Needs**: ___________
- **Debugging Requirements**: ___________
- **Final Decision**: ___________

### Performance Calculation

**System Load:**
- Messages per minute: 1,000,000
- Messages per second: ___________
- Peak load (3x): ___________

**JSON Approach:**
- Average message size: ___bytes
- Bandwidth usage: ___MB/s
- Serialization CPU: ___%
- Memory usage: ___MB

**Protocol Buffers Approach:**
- Average message size: ___bytes  
- Bandwidth usage: ___MB/s
- Serialization CPU: ___%
- Memory usage: ___MB

**Cost Impact:**
- Network cost savings: $___/month
- CPU cost savings: $___/month
- Total savings: $___/month

## 🔧 Java Exercise: Messaging Performance Test

```java
// MessagingBenchmark.java
@Component
public class MessagingBenchmark {
    
    public void benchmarkMessagingPatterns() {
        int messageCount = 10000;
        
        // Test different acknowledgment modes
        benchmarkAckModes(messageCount);
        
        // Test different encoding formats
        benchmarkEncodingFormats(messageCount);
        
        // Test blocking vs non-blocking I/O
        benchmarkIOPatterns(messageCount);
    }
    
    private void benchmarkAckModes(int messageCount) {
        // TODO: Implement acknowledgment mode benchmark
        // - Auto-ack vs Manual-ack
        // - Measure throughput and reliability
        // - Test failure scenarios
    }
    
    private void benchmarkEncodingFormats(int messageCount) {
        // TODO: Implement encoding benchmark
        // - JSON vs Protobuf vs Avro
        // - Measure serialization/deserialization time
        // - Compare message sizes
        // - Test schema evolution scenarios
    }
    
    private void benchmarkIOPatterns(int messageCount) {
        // TODO: Implement I/O pattern benchmark
        // - Blocking vs Non-blocking
        // - Measure resource utilization
        // - Test under different load conditions
    }
}
```

### Decision Matrix Template

Create a decision matrix for your notification system:

| Criteria | Weight | JSON Score | Protobuf Score | Winner |
|----------|--------|------------|----------------|---------|
| Performance | 30% | | | |
| Size Efficiency | 25% | | | |
| Development Speed | 20% | | | |
| Debugging Ease | 15% | | | |
| Schema Evolution | 10% | | | |
| **Total** | 100% | | | |

**Scoring**: 1-5 (1=Poor, 5=Excellent)

## 📚 Resources (15 min)
- [RabbitMQ Tutorials](https://www.rabbitmq.com/getstarted.html)
- [Protocol Buffers Guide](https://developers.google.com/protocol-buffers/docs/javatutorial)
- [Apache Avro Documentation](https://avro.apache.org/docs/current/)
- [Spring AMQP Reference](https://docs.spring.io/spring-amqp/docs/current/reference/html/)

## ✅ Success Criteria
- [ ] Understand messaging patterns (P2P, Pub/Sub, Request-Reply)
- [ ] Implement reliable message processing with acknowledgments
- [ ] Compare data encoding formats (JSON, Protobuf, Avro)
- [ ] Measure performance differences in real scenarios
- [ ] Make informed decisions based on requirements
- [ ] Handle message failures and retries

**Next**: Day 7 - Weekly Project (URL Shortener Design)