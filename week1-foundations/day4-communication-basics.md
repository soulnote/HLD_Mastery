# Day 4: Communication Basics

## 🎯 Learning Goal
Master synchronous vs asynchronous communication patterns and understand latency vs throughput trade-offs.

## 📖 Theory (30 min)

### Communication Patterns

#### Synchronous Communication
- **Request-Response**: Client waits for server response
- **Blocking**: Thread blocked until response received
- **Use Cases**: User-facing APIs, real-time queries
- **Pros**: Simple, immediate feedback, strong consistency
- **Cons**: Higher latency, resource blocking, cascading failures

#### Asynchronous Communication  
- **Fire-and-Forget**: Client doesn't wait for response
- **Non-blocking**: Thread continues processing
- **Use Cases**: Background processing, event notifications
- **Pros**: Better throughput, fault isolation, scalability
- **Cons**: Complex error handling, eventual consistency

### Latency vs Throughput
- **Latency**: Time to process single request (milliseconds)
- **Throughput**: Requests processed per unit time (RPS)
- **Trade-off**: Optimizing for one often hurts the other

### RPC vs REST
| Aspect | RPC | REST |
|--------|-----|------|
| Style | Function calls | Resource-based |
| Protocol | Binary (gRPC) | HTTP/JSON |
| Performance | Faster | Slower |
| Caching | Limited | HTTP caching |
| Discoverability | Poor | Self-descriptive |

## 💻 Java Implementation (45 min)

### Synchronous Communication with RestTemplate

```java
// SyncOrderService.java
@Service
public class SyncOrderService {
    
    private final RestTemplate restTemplate;
    
    public SyncOrderService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }
    
    public OrderResponse processOrder(OrderRequest request) {
        // Synchronous calls - each blocks until response
        
        // 1. Validate payment (200ms)
        PaymentResponse payment = restTemplate.postForObject(
            "/payment/validate", request.getPayment(), PaymentResponse.class);
        
        if (!payment.isValid()) {
            throw new PaymentException("Invalid payment");
        }
        
        // 2. Check inventory (150ms)  
        InventoryResponse inventory = restTemplate.postForObject(
            "/inventory/check", request.getItems(), InventoryResponse.class);
        
        if (!inventory.isAvailable()) {
            throw new InventoryException("Items not available");
        }
        
        // 3. Create order (100ms)
        Order order = restTemplate.postForObject(
            "/orders/create", request, Order.class);
        
        // Total latency: 200 + 150 + 100 = 450ms
        return new OrderResponse(order.getId(), "SUCCESS");
    }
}
```

### Asynchronous Communication with CompletableFuture

```java
// AsyncOrderService.java
@Service
public class AsyncOrderService {
    
    private final WebClient webClient;
    private final ExecutorService executorService;
    
    public AsyncOrderService(WebClient webClient) {
        this.webClient = webClient;
        this.executorService = Executors.newFixedThreadPool(10);
    }
    
    public CompletableFuture<OrderResponse> processOrderAsync(OrderRequest request) {
        
        // Parallel async calls
        CompletableFuture<PaymentResponse> paymentFuture = 
            webClient.post()
                .uri("/payment/validate")
                .bodyValue(request.getPayment())
                .retrieve()
                .bodyToMono(PaymentResponse.class)
                .toFuture();
        
        CompletableFuture<InventoryResponse> inventoryFuture = 
            webClient.post()
                .uri("/inventory/check")
                .bodyValue(request.getItems())
                .retrieve()
                .bodyToMono(InventoryResponse.class)
                .toFuture();
        
        // Combine results when both complete
        return paymentFuture.thenCombine(inventoryFuture, (payment, inventory) -> {
            if (!payment.isValid()) {
                throw new PaymentException("Invalid payment");
            }
            if (!inventory.isAvailable()) {
                throw new InventoryException("Items not available");
            }
            
            // Create order after validation
            return webClient.post()
                .uri("/orders/create")
                .bodyValue(request)
                .retrieve()
                .bodyToMono(Order.class)
                .map(order -> new OrderResponse(order.getId(), "SUCCESS"))
                .block(); // Only block at the end
        });
        
        // Total latency: max(200, 150) + 100 = 300ms (33% improvement)
    }
}
```

### Event-Driven Async with Kafka

```java
// EventDrivenOrderService.java
@Service
public class EventDrivenOrderService {
    
    private final KafkaTemplate<String, Object> kafkaTemplate;
    
    public EventDrivenOrderService(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }
    
    public OrderResponse processOrderEventDriven(OrderRequest request) {
        // 1. Create order immediately (optimistic)
        String orderId = UUID.randomUUID().toString();
        Order order = new Order(orderId, request, OrderStatus.PENDING);
        
        // 2. Publish events for async processing
        kafkaTemplate.send("payment-validation", new PaymentValidationEvent(orderId, request.getPayment()));
        kafkaTemplate.send("inventory-check", new InventoryCheckEvent(orderId, request.getItems()));
        
        // 3. Return immediately (eventual consistency)
        return new OrderResponse(orderId, "PROCESSING");
        // Total latency: ~50ms (90% improvement)
    }
    
    @KafkaListener(topics = "payment-validated")
    public void handlePaymentValidated(PaymentValidatedEvent event) {
        // Update order status based on payment result
        if (event.isValid()) {
            orderRepository.updateStatus(event.getOrderId(), OrderStatus.PAYMENT_CONFIRMED);
        } else {
            orderRepository.updateStatus(event.getOrderId(), OrderStatus.PAYMENT_FAILED);
        }
    }
    
    @KafkaListener(topics = "inventory-checked")  
    public void handleInventoryChecked(InventoryCheckedEvent event) {
        // Update order status based on inventory result
        if (event.isAvailable()) {
            orderRepository.updateStatus(event.getOrderId(), OrderStatus.INVENTORY_CONFIRMED);
        } else {
            orderRepository.updateStatus(event.getOrderId(), OrderStatus.INVENTORY_FAILED);
        }
    }
}
```

## 🎯 Mini Task: Food Delivery System Analysis

### Scenario
Design communication patterns for a food delivery system like Uber Eats.

### System Components
- **Customer App**: Order placement, tracking
- **Restaurant App**: Order management, preparation
- **Delivery App**: Driver assignment, navigation
- **Payment Service**: Transaction processing
- **Notification Service**: SMS, push notifications

### Your Task: Choose Communication Patterns

For each interaction, choose **Synchronous** or **Asynchronous** and justify:

#### Customer Interactions
1. **Place Order**
   - Pattern: ___________
   - Justification: ___________
   - Expected Latency: ___________

2. **Payment Processing**
   - Pattern: ___________
   - Justification: ___________
   - Expected Latency: ___________

3. **Order Status Updates**
   - Pattern: ___________
   - Justification: ___________
   - Expected Latency: ___________

#### Restaurant Interactions
4. **Receive New Order**
   - Pattern: ___________
   - Justification: ___________
   - Expected Latency: ___________

5. **Update Preparation Status**
   - Pattern: ___________
   - Justification: ___________
   - Expected Latency: ___________

#### Driver Interactions
6. **Driver Assignment**
   - Pattern: ___________
   - Justification: ___________
   - Expected Latency: ___________

7. **Location Updates**
   - Pattern: ___________
   - Justification: ___________
   - Expected Latency: ___________

### Performance Analysis
Calculate the impact of your choices:

**Synchronous Approach:**
- Order placement latency: ___ms
- System throughput: ___orders/second
- Resource utilization: ___%

**Asynchronous Approach:**  
- Order placement latency: ___ms
- System throughput: ___orders/second
- Resource utilization: ___%

## 🔧 Java Exercise: Performance Comparison

```java
// CommunicationBenchmark.java
@Component
public class CommunicationBenchmark {
    
    private final SyncOrderService syncService;
    private final AsyncOrderService asyncService;
    private final EventDrivenOrderService eventService;
    
    public void benchmarkCommunicationPatterns() {
        int requestCount = 1000;
        
        // Benchmark synchronous
        long syncStart = System.currentTimeMillis();
        for (int i = 0; i < requestCount; i++) {
            syncService.processOrder(createTestOrder());
        }
        long syncTime = System.currentTimeMillis() - syncStart;
        
        // Benchmark asynchronous
        long asyncStart = System.currentTimeMillis();
        List<CompletableFuture<OrderResponse>> futures = new ArrayList<>();
        for (int i = 0; i < requestCount; i++) {
            futures.add(asyncService.processOrderAsync(createTestOrder()));
        }
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        long asyncTime = System.currentTimeMillis() - asyncStart;
        
        // Benchmark event-driven
        long eventStart = System.currentTimeMillis();
        for (int i = 0; i < requestCount; i++) {
            eventService.processOrderEventDriven(createTestOrder());
        }
        long eventTime = System.currentTimeMillis() - eventStart;
        
        // TODO: Calculate and log results
        // - Throughput (requests/second)
        // - Average latency
        // - Resource utilization
    }
    
    private OrderRequest createTestOrder() {
        // Create test order data
        return new OrderRequest();
    }
}
```

## 📚 Resources (15 min)
- [Reactive Programming with Spring WebFlux](https://docs.spring.io/spring-framework/docs/current/reference/html/web-reactive.html)
- [Apache Kafka Documentation](https://kafka.apache.org/documentation/)
- [Microservices Communication Patterns](https://microservices.io/patterns/communication-style/)

## ✅ Success Criteria
- [ ] Understand sync vs async trade-offs
- [ ] Implement both communication patterns in Java
- [ ] Analyze food delivery system communication needs
- [ ] Measure performance differences
- [ ] Choose appropriate patterns for different use cases

**Next**: Day 5 - Network Protocols (TCP, UDP, HTTP, WebSockets)