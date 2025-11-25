# Day 15: Efficient Communication in Distributed Systems

## 🎯 Learning Goal
Master push vs pull patterns, implement service discovery, and choose optimal communication models for stock price systems.

## 📖 Theory (30 min)

### Push vs Pull Communication

#### Push Model (Server-Initiated)
```
Server → Actively sends data → Client
```
- **Pros**: Low latency, real-time updates
- **Cons**: Server overhead, connection management
- **Use Cases**: Live feeds, notifications, alerts

#### Pull Model (Client-Initiated)
```
Client → Requests data → Server → Responds
```
- **Pros**: Simple, stateless, client controls rate
- **Cons**: Higher latency, polling overhead
- **Use Cases**: REST APIs, batch processing

### Service Discovery Patterns
- **Client-Side Discovery**: Client queries registry directly
- **Server-Side Discovery**: Load balancer queries registry
- **Service Registry**: Centralized service location database
- **Health Checking**: Monitor service availability

## 💻 Java Implementation (60 min)

### Netflix Eureka Service Discovery

```java
// ServiceDiscoveryConfig.java
@Configuration
@EnableEurekaClient
public class ServiceDiscoveryConfig {
    
    @Bean
    public DiscoveryClient discoveryClient() {
        return new EurekaDiscoveryClient();
    }
    
    @Bean
    @LoadBalanced
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }
}

// StockPriceService.java
@Service
public class StockPriceService {
    
    private final DiscoveryClient discoveryClient;
    private final RestTemplate restTemplate;
    private final LoadBalancer loadBalancer;
    
    public StockPriceService(DiscoveryClient discoveryClient, RestTemplate restTemplate) {
        this.discoveryClient = discoveryClient;
        this.restTemplate = restTemplate;
        this.loadBalancer = new RoundRobinLoadBalancer();
    }
    
    public StockPrice getStockPrice(String symbol) {
        // Discover available price services
        List<ServiceInstance> instances = discoveryClient.getInstances("stock-price-service");
        
        if (instances.isEmpty()) {
            throw new ServiceUnavailableException("No stock price services available");
        }
        
        // Load balance across instances
        ServiceInstance instance = loadBalancer.choose(instances);
        String url = String.format("http://%s:%d/api/stocks/%s", 
            instance.getHost(), instance.getPort(), symbol);
        
        return restTemplate.getForObject(url, StockPrice.class);
    }
}
```

### Push-Based Stock Price Updates

```java
// StockPricePushService.java
@Service
public class StockPricePushService {
    
    private final Set<WebSocketSession> subscribers = ConcurrentHashMap.newKeySet();
    private final Map<String, StockPrice> currentPrices = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    
    @PostConstruct
    public void startPriceUpdates() {
        // Simulate real-time price updates
        scheduler.scheduleAtFixedRate(this::updatePrices, 0, 100, TimeUnit.MILLISECONDS);
        scheduler.scheduleAtFixedRate(this::broadcastUpdates, 0, 50, TimeUnit.MILLISECONDS);
    }
    
    public void subscribe(WebSocketSession session, Set<String> symbols) {
        subscribers.add(session);
        
        // Send current prices immediately
        symbols.forEach(symbol -> {
            StockPrice currentPrice = currentPrices.get(symbol);
            if (currentPrice != null) {
                sendPriceUpdate(session, currentPrice);
            }
        });
    }
    
    public void unsubscribe(WebSocketSession session) {
        subscribers.remove(session);
    }
    
    private void updatePrices() {
        // Simulate price changes for popular stocks
        String[] symbols = {"AAPL", "GOOGL", "MSFT", "AMZN", "TSLA"};
        
        for (String symbol : symbols) {
            StockPrice current = currentPrices.get(symbol);
            if (current == null) {
                current = new StockPrice(symbol, 100.0, Instant.now());
            }
            
            // Random price movement (-2% to +2%)
            double change = (Math.random() - 0.5) * 0.04;
            double newPrice = current.getPrice() * (1 + change);
            
            StockPrice updated = new StockPrice(symbol, newPrice, Instant.now());
            currentPrices.put(symbol, updated);
        }
    }
    
    private void broadcastUpdates() {
        if (subscribers.isEmpty()) return;
        
        currentPrices.values().forEach(price -> {
            subscribers.parallelStream().forEach(session -> {
                if (session.isOpen()) {
                    sendPriceUpdate(session, price);
                }
            });
        });
    }
    
    private void sendPriceUpdate(WebSocketSession session, StockPrice price) {
        try {
            String message = String.format(
                "{\"symbol\":\"%s\",\"price\":%.2f,\"timestamp\":\"%s\"}",
                price.getSymbol(), price.getPrice(), price.getTimestamp()
            );
            session.sendMessage(new TextMessage(message));
        } catch (IOException e) {
            subscribers.remove(session);
        }
    }
}
```

### Pull-Based Stock Price API

```java
// StockPricePullController.java
@RestController
@RequestMapping("/api/stocks")
public class StockPricePullController {
    
    private final StockPriceService stockPriceService;
    private final Cache<String, StockPrice> priceCache;
    
    public StockPricePullController(StockPriceService stockPriceService) {
        this.stockPriceService = stockPriceService;
        this.priceCache = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(Duration.ofSeconds(1)) // 1-second cache
            .build();
    }
    
    @GetMapping("/{symbol}")
    public ResponseEntity<StockPrice> getStockPrice(@PathVariable String symbol) {
        // Check cache first
        StockPrice cached = priceCache.getIfPresent(symbol);
        if (cached != null) {
            return ResponseEntity.ok()
                .header("X-Cache", "HIT")
                .body(cached);
        }
        
        // Fetch from service
        StockPrice price = stockPriceService.getStockPrice(symbol);
        priceCache.put(symbol, price);
        
        return ResponseEntity.ok()
            .header("X-Cache", "MISS")
            .body(price);
    }
    
    @GetMapping("/batch")
    public ResponseEntity<Map<String, StockPrice>> getBatchPrices(
            @RequestParam List<String> symbols) {
        
        Map<String, StockPrice> prices = symbols.parallelStream()
            .collect(Collectors.toConcurrentMap(
                symbol -> symbol,
                this::getStockPriceInternal
            ));
        
        return ResponseEntity.ok(prices);
    }
    
    @GetMapping("/{symbol}/history")
    public ResponseEntity<List<StockPrice>> getPriceHistory(
            @PathVariable String symbol,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        
        List<StockPrice> history = stockPriceService.getPriceHistory(symbol, from, to);
        return ResponseEntity.ok(history);
    }
    
    private StockPrice getStockPriceInternal(String symbol) {
        return priceCache.get(symbol, key -> stockPriceService.getStockPrice(key));
    }
}
```

### Hybrid Push-Pull Architecture

```java
// HybridStockPriceService.java
@Service
public class HybridStockPriceService {
    
    private final StockPricePushService pushService;
    private final StockPricePullController pullController;
    private final Set<String> highVolumeSymbols;
    
    public HybridStockPriceService(StockPricePushService pushService, 
                                  StockPricePullController pullController) {
        this.pushService = pushService;
        this.pullController = pullController;
        this.highVolumeSymbols = Set.of("AAPL", "GOOGL", "MSFT", "AMZN", "TSLA");
    }
    
    public void subscribeToUpdates(WebSocketSession session, Set<String> symbols) {
        // Separate high-volume and low-volume symbols
        Set<String> pushSymbols = symbols.stream()
            .filter(highVolumeSymbols::contains)
            .collect(Collectors.toSet());
        
        Set<String> pullSymbols = symbols.stream()
            .filter(symbol -> !highVolumeSymbols.contains(symbol))
            .collect(Collectors.toSet());
        
        // Use push for high-volume stocks
        if (!pushSymbols.isEmpty()) {
            pushService.subscribe(session, pushSymbols);
        }
        
        // Use pull for low-volume stocks (polling every 5 seconds)
        if (!pullSymbols.isEmpty()) {
            startPollingForSymbols(session, pullSymbols);
        }
    }
    
    private void startPollingForSymbols(WebSocketSession session, Set<String> symbols) {
        ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor();
        
        poller.scheduleAtFixedRate(() -> {
            if (!session.isOpen()) {
                poller.shutdown();
                return;
            }
            
            symbols.forEach(symbol -> {
                try {
                    StockPrice price = pullController.getStockPriceInternal(symbol);
                    sendPriceUpdate(session, price);
                } catch (Exception e) {
                    log.error("Failed to poll price for symbol: {}", symbol, e);
                }
            });
        }, 0, 5, TimeUnit.SECONDS);
    }
}
```

## 🎯 Mini Task: Stock Price System Communication

### Scenario
Design communication patterns for a stock trading platform:
- 10,000 stocks tracked
- 100,000 concurrent users
- High-frequency trading (microsecond latency)
- Market data updates: 1000/second

### Your Analysis

For each use case, choose **Push** or **Pull** and justify:

#### Use Case Analysis

**1. Real-time Price Updates for Active Traders**
- **Pattern Choice**: ___________
- **Justification**: ___________
- **Expected Latency**: ___________
- **Bandwidth Usage**: ___________

**2. Portfolio Value Calculation**
- **Pattern Choice**: ___________
- **Justification**: ___________
- **Update Frequency**: ___________
- **Caching Strategy**: ___________

**3. Historical Price Charts**
- **Pattern Choice**: ___________
- **Justification**: ___________
- **Data Volume**: ___________
- **Cache Duration**: ___________

**4. Price Alerts and Notifications**
- **Pattern Choice**: ___________
- **Justification**: ___________
- **Delivery Guarantee**: ___________

### Performance Comparison

Calculate the resource usage for different approaches:

**Push Model (WebSocket):**
- Concurrent connections: 100,000
- Memory per connection: ___KB
- Total memory: ___GB
- Network bandwidth: ___Mbps

**Pull Model (HTTP Polling):**
- Polling frequency: every ___seconds
- Requests per second: ___
- Server load: ___% CPU
- Network bandwidth: ___Mbps

**Hybrid Model:**
- Push connections: ___
- Pull requests: ___/second
- Total bandwidth: ___Mbps
- Cost optimization: ___%

## 🔧 Performance Lab (30 min)

### Communication Pattern Benchmark

```java
// CommunicationBenchmark.java
@Component
public class CommunicationBenchmark {
    
    public void benchmarkCommunicationPatterns() {
        benchmarkPushModel();
        benchmarkPullModel();
        benchmarkHybridModel();
    }
    
    private void benchmarkPushModel() {
        int clientCount = 1000;
        int updateFrequency = 10; // Updates per second
        
        long startTime = System.currentTimeMillis();
        
        // Simulate WebSocket connections
        List<MockWebSocketSession> sessions = createMockSessions(clientCount);
        
        // Send updates for 10 seconds
        for (int i = 0; i < 100; i++) { // 10 seconds * 10 updates/sec
            sessions.parallelStream().forEach(session -> {
                sendMockUpdate(session, "AAPL", 150.0 + Math.random());
            });
            
            try {
                Thread.sleep(100); // 100ms between updates
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("Push Model: %d clients, %dms total time%n", 
            clientCount, endTime - startTime);
        System.out.printf("Updates sent: %d, Rate: %.1f updates/sec%n",
            clientCount * 100, (clientCount * 100) / ((endTime - startTime) / 1000.0));
    }
    
    private void benchmarkPullModel() {
        int clientCount = 1000;
        int pollInterval = 1000; // 1 second
        
        long startTime = System.currentTimeMillis();
        
        // Simulate HTTP polling for 10 seconds
        ExecutorService executor = Executors.newFixedThreadPool(50);
        CountDownLatch latch = new CountDownLatch(clientCount * 10); // 10 polls per client
        
        for (int client = 0; client < clientCount; client++) {
            executor.submit(() -> {
                for (int poll = 0; poll < 10; poll++) {
                    try {
                        // Simulate HTTP request
                        simulateHttpRequest();
                        Thread.sleep(pollInterval);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    } finally {
                        latch.countDown();
                    }
                }
            });
        }
        
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        long endTime = System.currentTimeMillis();
        
        System.out.printf("Pull Model: %d clients, %dms total time%n", 
            clientCount, endTime - startTime);
        
        executor.shutdown();
    }
    
    private void simulateHttpRequest() {
        // Simulate HTTP request processing time
        try {
            Thread.sleep(10); // 10ms request processing
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
```

### Your Benchmark Results

**Push Model Performance:**
- Clients supported: ___
- Updates per second: ___
- Memory usage: ___MB
- CPU utilization: ___%

**Pull Model Performance:**
- Requests per second: ___
- Average response time: ___ms
- Server throughput: ___
- Resource efficiency: ___%

**Optimal Strategy:**
- High-frequency stocks: ___ (Push/Pull)
- Low-frequency stocks: ___ (Push/Pull)
- Bandwidth savings: ___%
- Latency improvement: ___ms

## 📚 Resources (15 min)
- [Netflix Eureka Documentation](https://github.com/Netflix/eureka)
- [WebSocket vs HTTP Polling](https://ably.com/blog/websockets-vs-long-polling/)
- [Service Discovery Patterns](https://microservices.io/patterns/service-registry.html)

## ✅ Success Criteria
- [ ] Implement service discovery with Eureka
- [ ] Build push-based real-time updates
- [ ] Create efficient pull-based APIs
- [ ] Design hybrid communication strategy
- [ ] Optimize for 100K+ concurrent users

**Next**: Day 16 - Protocol Selection for Video Streaming