# Day 18: Reliability (Part 2)

## 🎯 Learning Goal
Master message delivery guarantees (at-most-once, at-least-once, exactly-once) and implement Kafka exactly-once semantics.

## 📖 Theory (30 min)

### Message Delivery Guarantees

#### At-Most-Once Delivery
```
Producer → Message → Consumer
    ↓         ↓         ↓
  Send     Deliver   Process
           (may be lost)
```
- **Guarantee**: Message delivered 0 or 1 times
- **Use Case**: Metrics, logs where loss is acceptable
- **Implementation**: Fire-and-forget, no acknowledgments

#### At-Least-Once Delivery  
```
Producer → Message → Consumer → ACK
    ↓         ↓         ↓        ↓
  Send     Deliver   Process  Confirm
  Retry    (may duplicate)
```
- **Guarantee**: Message delivered 1 or more times
- **Use Case**: Critical data where duplicates can be handled
- **Implementation**: Acknowledgments with retries

#### Exactly-Once Delivery
```
Producer → [Idempotent] → Consumer → [Deduplication]
    ↓           ↓             ↓            ↓
  Send    Unique ID      Process      Track Processed
```
- **Guarantee**: Message delivered exactly 1 time
- **Use Case**: Financial transactions, critical state changes
- **Implementation**: Idempotency + deduplication

### Kafka Delivery Semantics

| Configuration | Producer | Consumer | Guarantee |
|---------------|----------|----------|-----------|
| **At-Most-Once** | acks=0 | auto-commit | May lose messages |
| **At-Least-Once** | acks=all, retries>0 | manual-commit | May duplicate |
| **Exactly-Once** | idempotent=true | transactional | No loss, no duplicates |

## 💻 Java Implementation (60 min)

### Exactly-Once Kafka Producer

```java
// ExactlyOnceKafkaProducer.java
@Service
public class ExactlyOnceKafkaProducer {
    
    private final KafkaTransactionManager transactionManager;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final MeterRegistry meterRegistry;
    
    public ExactlyOnceKafkaProducer(KafkaTransactionManager transactionManager,
                                   KafkaTemplate<String, Object> kafkaTemplate,
                                   MeterRegistry meterRegistry) {
        this.transactionManager = transactionManager;
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
        
        // Configure for exactly-once semantics
        configureExactlyOnce();
    }
    
    private void configureExactlyOnce() {
        ProducerFactory<String, Object> producerFactory = kafkaTemplate.getProducerFactory();
        
        // Enable idempotent producer
        producerFactory.getConfigurationProperties().put(
            ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        
        // Ensure all replicas acknowledge
        producerFactory.getConfigurationProperties().put(
            ProducerConfig.ACKS_CONFIG, "all");
        
        // Set retries for reliability
        producerFactory.getConfigurationProperties().put(
            ProducerConfig.RETRIES_CONFIG, Integer.MAX_VALUE);
        
        // Limit in-flight requests to maintain ordering
        producerFactory.getConfigurationProperties().put(
            ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1);
    }
    
    @Transactional("kafkaTransactionManager")
    public void sendExactlyOnce(String topic, String key, Object message) {
        Timer.Sample sample = Timer.start(meterRegistry);
        
        try {
            // Generate idempotency key
            String idempotencyKey = generateIdempotencyKey(key, message);
            
            // Add idempotency header
            ProducerRecord<String, Object> record = new ProducerRecord<>(topic, key, message);
            record.headers().add("idempotency-key", idempotencyKey.getBytes());
            record.headers().add("timestamp", String.valueOf(System.currentTimeMillis()).getBytes());
            
            // Send within transaction
            SendResult<String, Object> result = kafkaTemplate.send(record).get();
            
            meterRegistry.counter("kafka.producer.exactly.once.success",
                "topic", topic).increment();
            
            log.info("Message sent exactly-once: topic={}, partition={}, offset={}", 
                topic, result.getRecordMetadata().partition(), 
                result.getRecordMetadata().offset());
                
        } catch (Exception e) {
            meterRegistry.counter("kafka.producer.exactly.once.error",
                "topic", topic, "error", e.getClass().getSimpleName()).increment();
            throw new MessageDeliveryException("Failed to send message exactly-once", e);
            
        } finally {
            sample.stop(Timer.builder("kafka.producer.exactly.once.time")
                .description("Exactly-once producer time")
                .tag("topic", topic)
                .register(meterRegistry));
        }
    }
    
    @Transactional("kafkaTransactionManager")
    public void sendBatchExactlyOnce(String topic, List<MessageBatch.Entry> messages) {
        try {
            for (MessageBatch.Entry entry : messages) {
                ProducerRecord<String, Object> record = new ProducerRecord<>(
                    topic, entry.getKey(), entry.getMessage());
                
                String idempotencyKey = generateIdempotencyKey(entry.getKey(), entry.getMessage());
                record.headers().add("idempotency-key", idempotencyKey.getBytes());
                
                kafkaTemplate.send(record);
            }
            
            // Transaction commits automatically at method end
            meterRegistry.counter("kafka.producer.batch.exactly.once.success",
                "topic", topic, "size", String.valueOf(messages.size())).increment();
                
        } catch (Exception e) {
            // Transaction rolls back automatically
            meterRegistry.counter("kafka.producer.batch.exactly.once.error",
                "topic", topic).increment();
            throw new MessageDeliveryException("Failed to send batch exactly-once", e);
        }
    }
    
    private String generateIdempotencyKey(String key, Object message) {
        // Create deterministic hash from key and message content
        String content = key + ":" + message.toString();
        return DigestUtils.sha256Hex(content);
    }
}
```

### Exactly-Once Kafka Consumer

```java
// ExactlyOnceKafkaConsumer.java
@Component
public class ExactlyOnceKafkaConsumer {
    
    private final ProcessedMessageRepository processedMessageRepo;
    private final OrderService orderService;
    private final MeterRegistry meterRegistry;
    private final Cache<String, Boolean> recentlyProcessed;
    
    public ExactlyOnceKafkaConsumer(ProcessedMessageRepository processedMessageRepo,
                                   OrderService orderService,
                                   MeterRegistry meterRegistry) {
        this.processedMessageRepo = processedMessageRepo;
        this.orderService = orderService;
        this.meterRegistry = meterRegistry;
        this.recentlyProcessed = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(Duration.ofMinutes(30))
            .build();
    }
    
    @KafkaListener(topics = "order-events", 
                  containerFactory = "exactlyOnceKafkaListenerContainerFactory")
    @Transactional
    public void handleOrderEvent(ConsumerRecord<String, OrderEvent> record) {
        Timer.Sample sample = Timer.start(meterRegistry);
        String idempotencyKey = extractIdempotencyKey(record);
        
        try {
            // Check if already processed (fast path - cache)
            if (recentlyProcessed.getIfPresent(idempotencyKey) != null) {
                meterRegistry.counter("kafka.consumer.duplicate.cache.hit").increment();
                return;
            }
            
            // Check if already processed (slow path - database)
            if (processedMessageRepo.existsByIdempotencyKey(idempotencyKey)) {
                meterRegistry.counter("kafka.consumer.duplicate.db.hit").increment();
                recentlyProcessed.put(idempotencyKey, true);
                return;
            }
            
            // Process message idempotently
            OrderEvent event = record.value();
            processOrderEventIdempotently(event, idempotencyKey);
            
            // Mark as processed
            ProcessedMessage processedMessage = ProcessedMessage.builder()
                .idempotencyKey(idempotencyKey)
                .topic(record.topic())
                .partition(record.partition())
                .offset(record.offset())
                .processedAt(Instant.now())
                .build();
            
            processedMessageRepo.save(processedMessage);
            recentlyProcessed.put(idempotencyKey, true);
            
            meterRegistry.counter("kafka.consumer.exactly.once.success",
                "topic", record.topic()).increment();
                
        } catch (Exception e) {
            meterRegistry.counter("kafka.consumer.exactly.once.error",
                "topic", record.topic(),
                "error", e.getClass().getSimpleName()).increment();
            throw new MessageProcessingException("Failed to process message exactly-once", e);
            
        } finally {
            sample.stop(Timer.builder("kafka.consumer.exactly.once.time")
                .description("Exactly-once consumer processing time")
                .tag("topic", record.topic())
                .register(meterRegistry));
        }
    }
    
    private void processOrderEventIdempotently(OrderEvent event, String idempotencyKey) {
        switch (event.getType()) {
            case ORDER_CREATED -> {
                // Idempotent order creation
                if (!orderService.orderExists(event.getOrderId())) {
                    orderService.createOrder(event.getOrderData());
                }
            }
            case ORDER_UPDATED -> {
                // Idempotent order update with version check
                orderService.updateOrderIfNewer(event.getOrderId(), 
                    event.getOrderData(), event.getVersion());
            }
            case ORDER_CANCELLED -> {
                // Idempotent cancellation
                orderService.cancelOrderIfExists(event.getOrderId());
            }
            case PAYMENT_PROCESSED -> {
                // Idempotent payment processing
                orderService.markPaymentProcessedIfNotAlready(
                    event.getOrderId(), event.getPaymentId());
            }
        }
    }
    
    private String extractIdempotencyKey(ConsumerRecord<String, OrderEvent> record) {
        Header idempotencyHeader = record.headers().lastHeader("idempotency-key");
        if (idempotencyHeader != null) {
            return new String(idempotencyHeader.value());
        }
        
        // Fallback: generate from record metadata
        return String.format("%s-%d-%d", record.topic(), record.partition(), record.offset());
    }
}
```

### Message Delivery Guarantee Configuration

```java
// MessageDeliveryConfig.java
@Configuration
public class MessageDeliveryConfig {
    
    @Bean
    public KafkaTransactionManager kafkaTransactionManager(ProducerFactory<String, Object> producerFactory) {
        return new KafkaTransactionManager(producerFactory);
    }
    
    @Bean
    public ProducerFactory<String, Object> exactlyOnceProducerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        
        // Exactly-once configuration
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.RETRIES_CONFIG, Integer.MAX_VALUE);
        props.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1);
        props.put(ProducerConfig.TRANSACTIONAL_ID_CONFIG, "exactly-once-producer");
        
        return new DefaultKafkaProducerFactory<>(props);
    }
    
    @Bean
    public ConsumerFactory<String, OrderEvent> exactlyOnceConsumerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "exactly-once-consumer-group");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JsonDeserializer.class);
        
        // Exactly-once configuration
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        
        return new DefaultKafkaConsumerFactory<>(props);
    }
    
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, OrderEvent> exactlyOnceKafkaListenerContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, OrderEvent> factory = 
            new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(exactlyOnceConsumerFactory());
        
        // Configure for exactly-once
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.getContainerProperties().setSyncCommits(true);
        factory.getContainerProperties().setCommitCallback((offsets, exception) -> {
            if (exception != null) {
                log.error("Commit failed for offsets: {}", offsets, exception);
            }
        });
        
        return factory;
    }
}
```

### Idempotent Service Implementation

```java
// IdempotentOrderService.java
@Service
@Transactional
public class IdempotentOrderService {
    
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final MeterRegistry meterRegistry;
    
    public IdempotentOrderService(OrderRepository orderRepository,
                                PaymentRepository paymentRepository,
                                MeterRegistry meterRegistry) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.meterRegistry = meterRegistry;
    }
    
    public Order createOrderIdempotent(String idempotencyKey, CreateOrderRequest request) {
        // Check if order already exists with this idempotency key
        Optional<Order> existing = orderRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            meterRegistry.counter("order.create.idempotent.duplicate").increment();
            return existing.get();
        }
        
        // Create new order
        Order order = Order.builder()
            .id(UUID.randomUUID().toString())
            .idempotencyKey(idempotencyKey)
            .customerId(request.getCustomerId())
            .items(request.getItems())
            .totalAmount(calculateTotal(request.getItems()))
            .status(OrderStatus.CREATED)
            .createdAt(Instant.now())
            .version(1L)
            .build();
        
        Order saved = orderRepository.save(order);
        meterRegistry.counter("order.create.idempotent.success").increment();
        
        return saved;
    }
    
    public Order updateOrderIdempotent(String orderId, UpdateOrderRequest request, Long expectedVersion) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new OrderNotFoundException("Order not found: " + orderId));
        
        // Optimistic locking - check version
        if (!order.getVersion().equals(expectedVersion)) {
            meterRegistry.counter("order.update.version.conflict").increment();
            throw new OptimisticLockException("Order version conflict. Expected: " + 
                expectedVersion + ", Actual: " + order.getVersion());
        }
        
        // Apply updates idempotently
        boolean changed = false;
        
        if (request.getStatus() != null && !request.getStatus().equals(order.getStatus())) {
            order.setStatus(request.getStatus());
            changed = true;
        }
        
        if (request.getItems() != null && !request.getItems().equals(order.getItems())) {
            order.setItems(request.getItems());
            order.setTotalAmount(calculateTotal(request.getItems()));
            changed = true;
        }
        
        if (changed) {
            order.setVersion(order.getVersion() + 1);
            order.setUpdatedAt(Instant.now());
            order = orderRepository.save(order);
            meterRegistry.counter("order.update.idempotent.success").increment();
        } else {
            meterRegistry.counter("order.update.idempotent.noop").increment();
        }
        
        return order;
    }
    
    public void processPaymentIdempotent(String orderId, String paymentId, BigDecimal amount) {
        // Check if payment already processed
        if (paymentRepository.existsByOrderIdAndPaymentId(orderId, paymentId)) {
            meterRegistry.counter("payment.process.idempotent.duplicate").increment();
            return;
        }
        
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new OrderNotFoundException("Order not found: " + orderId));
        
        // Validate payment amount matches order total
        if (amount.compareTo(order.getTotalAmount()) != 0) {
            throw new PaymentValidationException("Payment amount mismatch");
        }
        
        // Process payment idempotently
        Payment payment = Payment.builder()
            .id(paymentId)
            .orderId(orderId)
            .amount(amount)
            .status(PaymentStatus.COMPLETED)
            .processedAt(Instant.now())
            .build();
        
        paymentRepository.save(payment);
        
        // Update order status
        order.setStatus(OrderStatus.PAID);
        order.setVersion(order.getVersion() + 1);
        orderRepository.save(order);
        
        meterRegistry.counter("payment.process.idempotent.success").increment();
    }
    
    private BigDecimal calculateTotal(List<OrderItem> items) {
        return items.stream()
            .map(item -> item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
```

## 🎯 Mini Task: Choose Delivery Guarantees

### Scenario Analysis

For each use case, choose the appropriate delivery guarantee and justify:

#### Use Case 1: Payment Processing
- **System**: E-commerce payment gateway
- **Requirement**: No duplicate charges, no lost payments
- **Your Choice**: ___________
- **Justification**: ___________
- **Implementation Strategy**: ___________

#### Use Case 2: User Activity Tracking
- **System**: Analytics platform collecting user clicks
- **Requirement**: High throughput, some data loss acceptable
- **Your Choice**: ___________
- **Justification**: ___________
- **Implementation Strategy**: ___________

#### Use Case 3: Chat Message Delivery
- **System**: Real-time messaging application
- **Requirement**: All messages delivered, duplicates acceptable
- **Your Choice**: ___________
- **Justification**: ___________
- **Implementation Strategy**: ___________

#### Use Case 4: Inventory Updates
- **System**: Warehouse management system
- **Requirement**: Accurate inventory counts, no double-counting
- **Your Choice**: ___________
- **Justification**: ___________
- **Implementation Strategy**: ___________

### Implementation Comparison

Fill in the trade-offs for each guarantee:

**At-Most-Once:**
- Throughput: ___ messages/second
- Latency: ___ms
- Resource usage: ___% CPU
- Use cases: ___________

**At-Least-Once:**
- Throughput: ___ messages/second  
- Latency: ___ms
- Resource usage: ___% CPU
- Duplicate handling: ___________

**Exactly-Once:**
- Throughput: ___ messages/second
- Latency: ___ms
- Resource usage: ___% CPU
- Complexity overhead: ___________

## 🔧 Performance Lab (30 min)

### Delivery Guarantee Benchmark

```java
// DeliveryGuaranteeBenchmark.java
@Component
public class DeliveryGuaranteeBenchmark {
    
    public void benchmarkDeliveryGuarantees() {
        int messageCount = 10000;
        
        benchmarkAtMostOnce(messageCount);
        benchmarkAtLeastOnce(messageCount);
        benchmarkExactlyOnce(messageCount);
    }
    
    private void benchmarkAtMostOnce(int messageCount) {
        // Configure for at-most-once
        KafkaTemplate<String, Object> producer = createAtMostOnceProducer();
        
        long startTime = System.currentTimeMillis();
        
        for (int i = 0; i < messageCount; i++) {
            producer.send("at-most-once-topic", "key" + i, "message" + i);
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("At-Most-Once: %d messages, %dms, %.1f msg/sec%n",
            messageCount, endTime - startTime,
            messageCount / ((endTime - startTime) / 1000.0));
    }
    
    private void benchmarkAtLeastOnce(int messageCount) {
        KafkaTemplate<String, Object> producer = createAtLeastOnceProducer();
        
        long startTime = System.currentTimeMillis();
        
        List<CompletableFuture<SendResult<String, Object>>> futures = new ArrayList<>();
        
        for (int i = 0; i < messageCount; i++) {
            CompletableFuture<SendResult<String, Object>> future = 
                producer.send("at-least-once-topic", "key" + i, "message" + i);
            futures.add(future);
        }
        
        // Wait for all acknowledgments
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("At-Least-Once: %d messages, %dms, %.1f msg/sec%n",
            messageCount, endTime - startTime,
            messageCount / ((endTime - startTime) / 1000.0));
    }
    
    private void benchmarkExactlyOnce(int messageCount) {
        ExactlyOnceKafkaProducer producer = new ExactlyOnceKafkaProducer(
            kafkaTransactionManager, kafkaTemplate, meterRegistry);
        
        long startTime = System.currentTimeMillis();
        
        for (int i = 0; i < messageCount; i++) {
            producer.sendExactlyOnce("exactly-once-topic", "key" + i, "message" + i);
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("Exactly-Once: %d messages, %dms, %.1f msg/sec%n",
            messageCount, endTime - startTime,
            messageCount / ((endTime - startTime) / 1000.0));
    }
}
```

### Your Performance Results

**At-Most-Once Performance:**
- Throughput: ___ messages/second
- Latency: ___ms (average)
- Message loss rate: ___%
- Resource usage: ___% CPU

**At-Least-Once Performance:**
- Throughput: ___ messages/second
- Latency: ___ms (average)
- Duplicate rate: ___%
- Resource usage: ___% CPU

**Exactly-Once Performance:**
- Throughput: ___ messages/second
- Latency: ___ms (average)
- Success rate: ___%
- Resource usage: ___% CPU

## 📚 Resources (15 min)
- [Kafka Exactly-Once Semantics](https://kafka.apache.org/documentation/#semantics)
- [Idempotency Patterns](https://microservices.io/patterns/data/idempotent-consumer.html)
- [Message Delivery Guarantees](https://bravenewgeek.com/you-cannot-have-exactly-once-delivery/)

## ✅ Success Criteria
- [ ] Understand all three delivery guarantee types
- [ ] Implement Kafka exactly-once semantics
- [ ] Build idempotent message processing
- [ ] Handle duplicate detection and deduplication
- [ ] Choose appropriate guarantees for different use cases

**Next**: Day 19 - Fast Data Delivery