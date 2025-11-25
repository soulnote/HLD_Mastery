# Day 10: Queue Systems

## 🎯 Learning Goal
Master message queues, implement async workflows, and handle backpressure in distributed systems.

## 📖 Theory (30 min)

### Why Queues in Distributed Systems?
- **Decoupling**: Producers and consumers work independently
- **Reliability**: Messages persist until processed
- **Scalability**: Handle traffic spikes with buffering
- **Fault Tolerance**: Retry failed messages

### Queue vs Topic
| Queue (Point-to-Point) | Topic (Pub/Sub) |
|------------------------|-----------------|
| One consumer per message | Multiple consumers per message |
| Load balancing | Broadcasting |
| Order processing | Event notifications |

### Backpressure Handling
- **Producer Throttling**: Slow down when queue is full
- **Consumer Scaling**: Add more workers when queue grows
- **Circuit Breaker**: Stop producing when system overloaded
- **Dead Letter Queue**: Handle poison messages

## 💻 Java Implementation (60 min)

### RabbitMQ Order Processing System

```java
// OrderProcessingConfig.java
@Configuration
@EnableRabbit
public class OrderProcessingConfig {
    
    @Bean
    public Queue orderQueue() {
        return QueueBuilder.durable("order.processing")
            .withArgument("x-max-length", 10000)
            .withArgument("x-message-ttl", 300000) // 5 minutes
            .withArgument("x-dead-letter-exchange", "order.dlx")
            .build();
    }
    
    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable("order.processing.dlq").build();
    }
    
    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange("order.dlx");
    }
    
    @Bean
    public Binding deadLetterBinding() {
        return BindingBuilder.bind(deadLetterQueue())
            .to(deadLetterExchange())
            .with("order.processing");
    }
}
```

### Async Order Producer with Backpressure

```java
// OrderProducer.java
@Service
public class OrderProducer {
    
    private final RabbitTemplate rabbitTemplate;
    private final Semaphore backpressureSemaphore;
    private final MeterRegistry meterRegistry;
    
    public OrderProducer(RabbitTemplate rabbitTemplate, MeterRegistry meterRegistry) {
        this.rabbitTemplate = rabbitTemplate;
        this.meterRegistry = meterRegistry;
        this.backpressureSemaphore = new Semaphore(1000); // Max 1000 pending messages
        
        // Configure publisher confirms
        rabbitTemplate.setConfirmCallback(this::handleConfirm);
        rabbitTemplate.setReturnsCallback(this::handleReturn);
    }
    
    public CompletableFuture<Boolean> sendOrderAsync(Order order) {
        // Apply backpressure
        if (!backpressureSemaphore.tryAcquire()) {
            meterRegistry.counter("order.producer.backpressure").increment();
            return CompletableFuture.completedFuture(false);
        }
        
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        
        try {
            // Send with correlation data for tracking
            CorrelationData correlationData = new CorrelationData(order.getId());
            correlationData.getFuture().whenComplete((confirm, ex) -> {
                backpressureSemaphore.release();
                if (ex != null) {
                    future.completeExceptionally(ex);
                } else {
                    future.complete(confirm.isAck());
                }
            });
            
            rabbitTemplate.convertAndSend("order.processing", order, correlationData);
            meterRegistry.counter("order.producer.sent").increment();
            
        } catch (Exception e) {
            backpressureSemaphore.release();
            future.completeExceptionally(e);
        }
        
        return future;
    }
    
    private void handleConfirm(CorrelationData correlationData, boolean ack, String cause) {
        if (!ack) {
            meterRegistry.counter("order.producer.nack").increment();
            log.error("Message not acknowledged: {}, cause: {}", correlationData.getId(), cause);
        }
    }
    
    private void handleReturn(ReturnedMessage returned) {
        meterRegistry.counter("order.producer.returned").increment();
        log.error("Message returned: {}", returned.getReplyText());
    }
}
```

### Order Consumer with Retry Logic

```java
// OrderConsumer.java
@Component
public class OrderConsumer {
    
    private final OrderService orderService;
    private final MeterRegistry meterRegistry;
    
    @RabbitListener(
        queues = "order.processing",
        concurrency = "5-10", // Dynamic scaling
        ackMode = "MANUAL"
    )
    public void processOrder(Order order, Channel channel, @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            // Process the order
            orderService.processOrder(order);
            
            // Manual acknowledgment
            channel.basicAck(deliveryTag, false);
            meterRegistry.counter("order.consumer.success").increment();
            
        } catch (RetryableException e) {
            // Temporary failure - reject and requeue with delay
            handleRetryableError(order, channel, deliveryTag, e);
            
        } catch (Exception e) {
            // Permanent failure - send to dead letter queue
            handlePermanentError(order, channel, deliveryTag, e);
            
        } finally {
            sample.stop(Timer.builder("order.processing.time")
                .description("Order processing time")
                .register(meterRegistry));
        }
    }
    
    private void handleRetryableError(Order order, Channel channel, long deliveryTag, Exception e) {
        try {
            int retryCount = getRetryCount(order);
            
            if (retryCount < 3) {
                // Reject and requeue with exponential backoff
                scheduleRetry(order, retryCount + 1);
                channel.basicNack(deliveryTag, false, false); // Don't requeue immediately
            } else {
                // Max retries exceeded - send to DLQ
                channel.basicNack(deliveryTag, false, false);
            }
            
            meterRegistry.counter("order.consumer.retry").increment();
            
        } catch (IOException ioException) {
            log.error("Failed to handle retryable error", ioException);
        }
    }
    
    private void handlePermanentError(Order order, Channel channel, long deliveryTag, Exception e) {
        try {
            channel.basicNack(deliveryTag, false, false); // Send to DLQ
            meterRegistry.counter("order.consumer.failed").increment();
            log.error("Permanent failure processing order: {}", order.getId(), e);
        } catch (IOException ioException) {
            log.error("Failed to handle permanent error", ioException);
        }
    }
}
```

### Kafka High-Throughput Event Processing

```java
// EventProducer.java
@Service
public class EventProducer {
    
    private final KafkaTemplate<String, Object> kafkaTemplate;
    
    public EventProducer(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
        
        // Configure for high throughput
        kafkaTemplate.setProducerFactory(createHighThroughputProducerFactory());
    }
    
    public void publishEvent(String topic, String key, Object event) {
        kafkaTemplate.send(topic, key, event)
            .addCallback(
                result -> log.debug("Event sent successfully: {}", key),
                failure -> log.error("Failed to send event: {}", key, failure)
            );
    }
    
    @Async
    public CompletableFuture<SendResult<String, Object>> publishEventAsync(String topic, String key, Object event) {
        return kafkaTemplate.send(topic, key, event);
    }
    
    private ProducerFactory<String, Object> createHighThroughputProducerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        
        // High throughput optimizations
        props.put(ProducerConfig.BATCH_SIZE_CONFIG, 32768); // 32KB batches
        props.put(ProducerConfig.LINGER_MS_CONFIG, 10); // Wait 10ms for batching
        props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "snappy");
        props.put(ProducerConfig.BUFFER_MEMORY_CONFIG, 67108864); // 64MB buffer
        
        return new DefaultKafkaProducerFactory<>(props);
    }
}
```

## 🎯 Mini Task: Order Processing Queue

### Scenario
E-commerce system processing 10,000 orders/minute during Black Friday:
- Order validation: 100ms
- Payment processing: 200ms  
- Inventory update: 50ms
- Email notification: 150ms

### Your Implementation

Design a queue-based system to handle this load:

```java
// BlackFridayOrderProcessor.java
@Service
public class BlackFridayOrderProcessor {
    
    private final OrderProducer orderProducer;
    private final ExecutorService executorService;
    
    public BlackFridayOrderProcessor(OrderProducer orderProducer) {
        this.orderProducer = orderProducer;
        this.executorService = Executors.newFixedThreadPool(50);
    }
    
    public void handleOrderBurst(List<Order> orders) {
        // TODO: Implement burst handling
        // 1. Apply rate limiting
        // 2. Use queue for buffering
        // 3. Process orders asynchronously
        // 4. Handle backpressure
        // 5. Monitor queue depth
    }
    
    public QueueMetrics getQueueMetrics() {
        // TODO: Return queue statistics
        // - Queue depth
        // - Processing rate
        // - Error rate
        // - Average processing time
        return null;
    }
}
```

### Performance Analysis

Fill in your queue design:

**Queue Configuration:**
- Queue type: ___ (RabbitMQ/Kafka)
- Max queue size: ___
- Consumer threads: ___
- Batch size: ___

**Performance Targets:**
- Throughput: ___ orders/second
- Max latency: ___ seconds
- Queue depth limit: ___
- Error rate: < ___%

**Backpressure Strategy:**
- Trigger threshold: ___ messages
- Action: ___
- Recovery time: ___ seconds

## 🔧 Performance Lab (30 min)

### Queue Performance Benchmark

```java
// QueueBenchmark.java
@Component
public class QueueBenchmark {
    
    public void benchmarkQueuePerformance() {
        // Test different scenarios
        benchmarkThroughput();
        benchmarkLatency();
        benchmarkBackpressure();
    }
    
    private void benchmarkThroughput() {
        int messageCount = 10000;
        long startTime = System.currentTimeMillis();
        
        // Send messages as fast as possible
        for (int i = 0; i < messageCount; i++) {
            Order order = createTestOrder(i);
            orderProducer.sendOrderAsync(order);
        }
        
        long endTime = System.currentTimeMillis();
        double throughput = messageCount / ((endTime - startTime) / 1000.0);
        
        System.out.printf("Throughput: %.1f messages/second%n", throughput);
    }
    
    private void benchmarkLatency() {
        List<Long> latencies = new ArrayList<>();
        
        for (int i = 0; i < 1000; i++) {
            long start = System.nanoTime();
            
            Order order = createTestOrder(i);
            orderProducer.sendOrderAsync(order).join(); // Wait for completion
            
            long latency = (System.nanoTime() - start) / 1_000_000; // Convert to ms
            latencies.add(latency);
        }
        
        // Calculate percentiles
        Collections.sort(latencies);
        long p50 = latencies.get(latencies.size() / 2);
        long p95 = latencies.get((int) (latencies.size() * 0.95));
        long p99 = latencies.get((int) (latencies.size() * 0.99));
        
        System.out.printf("Latency P50: %dms, P95: %dms, P99: %dms%n", p50, p95, p99);
    }
    
    private Order createTestOrder(int id) {
        return Order.builder()
            .id("order-" + id)
            .customerId("customer-" + (id % 1000))
            .amount(BigDecimal.valueOf(99.99))
            .items(List.of("item1", "item2"))
            .build();
    }
}
```

### Your Benchmark Results

**Throughput Test:**
- Messages sent: 10,000
- Time taken: ___ms
- Throughput: ___ messages/second
- Memory usage: ___MB

**Latency Test:**
- P50 latency: ___ms
- P95 latency: ___ms  
- P99 latency: ___ms
- Max latency: ___ms

**Backpressure Test:**
- Queue full threshold: ___
- Backpressure triggered: Yes/No
- Recovery time: ___seconds

## 📚 Resources (15 min)
- [RabbitMQ Performance Tuning](https://www.rabbitmq.com/performance.html)
- [Kafka Performance Optimization](https://kafka.apache.org/documentation/#producerconfigs)
- [Enterprise Integration Patterns](https://www.enterpriseintegrationpatterns.com/)

## ✅ Success Criteria
- [ ] Implement reliable message processing
- [ ] Handle backpressure gracefully
- [ ] Achieve >1000 messages/second throughput
- [ ] Configure dead letter queues
- [ ] Monitor queue metrics and health

**Next**: Day 11 - Thread Pools & Worker Patterns