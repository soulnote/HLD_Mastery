# Day 5: Network Protocols

## 🎯 Learning Goal
Master network protocols (TCP/UDP, HTTP versions, WebSockets, gRPC) and choose the right protocol for different use cases.

## 📖 Theory (30 min)

### TCP vs UDP

| Feature | TCP | UDP |
|---------|-----|-----|
| **Reliability** | Guaranteed delivery | Best effort |
| **Ordering** | Ordered packets | No ordering |
| **Connection** | Connection-oriented | Connectionless |
| **Overhead** | Higher (headers, ACK) | Lower |
| **Use Cases** | Web, Email, File transfer | Gaming, Video streaming, DNS |
| **Latency** | Higher (handshake) | Lower |

### HTTP Evolution

#### HTTP/1.1 (1997)
- **Persistent connections**: Keep-alive
- **Pipelining**: Multiple requests per connection
- **Limitations**: Head-of-line blocking, text-based

#### HTTP/2 (2015)
- **Multiplexing**: Multiple streams per connection
- **Server push**: Proactive resource delivery
- **Binary protocol**: More efficient parsing
- **Header compression**: HPACK algorithm

#### HTTP/3 (2022)
- **QUIC protocol**: Built on UDP
- **No head-of-line blocking**: Independent streams
- **Faster handshake**: 0-RTT connection establishment
- **Better mobile**: Connection migration

### WebSockets
- **Full-duplex**: Bidirectional communication
- **Low latency**: No HTTP overhead after handshake
- **Persistent**: Long-lived connections
- **Use cases**: Real-time chat, gaming, live updates

### gRPC
- **Protocol Buffers**: Binary serialization
- **HTTP/2 based**: Multiplexing, streaming
- **Type safety**: Strong contracts
- **Performance**: 7-10x faster than REST

## 💻 Java Implementation (45 min)

### HTTP Client Comparison

```java
// HttpClientComparison.java
@Service
public class HttpClientComparison {
    
    // HTTP/1.1 with RestTemplate
    private final RestTemplate restTemplate;
    
    // HTTP/2 with WebClient
    private final WebClient webClient;
    
    public HttpClientComparison() {
        this.restTemplate = new RestTemplate();
        
        this.webClient = WebClient.builder()
            .clientConnector(new ReactorClientHttpConnector(
                HttpClient.create()
                    .protocol(HttpProtocol.H2C) // HTTP/2
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 5000)
            ))
            .build();
    }
    
    // HTTP/1.1 - Sequential requests
    public List<String> fetchDataHttp1(List<String> urls) {
        List<String> results = new ArrayList<>();
        
        for (String url : urls) {
            String response = restTemplate.getForObject(url, String.class);
            results.add(response);
        }
        
        return results; // Total time: sum of all requests
    }
    
    // HTTP/2 - Parallel multiplexed requests
    public List<String> fetchDataHttp2(List<String> urls) {
        List<Mono<String>> requests = urls.stream()
            .map(url -> webClient.get().uri(url).retrieve().bodyToMono(String.class))
            .collect(Collectors.toList());
        
        return Mono.zip(requests, objects -> 
            Arrays.stream(objects).map(String::valueOf).collect(Collectors.toList())
        ).block(); // Total time: max of all requests
    }
}
```

### WebSocket Implementation

```java
// WebSocketConfig.java
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(new LiveCricketHandler(), "/cricket")
                .setAllowedOrigins("*");
    }
}

// LiveCricketHandler.java
@Component
public class LiveCricketHandler extends TextWebSocketHandler {
    
    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
    
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.add(session);
        
        // Send live updates every 5 seconds
        scheduler.scheduleAtFixedRate(() -> {
            CricketUpdate update = getCurrentScore();
            broadcastUpdate(update);
        }, 0, 5, TimeUnit.SECONDS);
    }
    
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
    }
    
    private void broadcastUpdate(CricketUpdate update) {
        String message = convertToJson(update);
        
        sessions.parallelStream().forEach(session -> {
            try {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(message));
                }
            } catch (IOException e) {
                sessions.remove(session);
            }
        });
    }
    
    private CricketUpdate getCurrentScore() {
        // Simulate live cricket data
        return new CricketUpdate(
            "IND vs AUS",
            "IND: 245/4 (45.2 overs)",
            "Kohli 89*, Pant 23*",
            "Run rate: 5.43"
        );
    }
}
```

### gRPC Service

```java
// cricket.proto
syntax = "proto3";

package cricket;

service CricketService {
  rpc GetLiveScore(ScoreRequest) returns (ScoreResponse);
  rpc StreamLiveUpdates(ScoreRequest) returns (stream ScoreUpdate);
}

message ScoreRequest {
  string match_id = 1;
}

message ScoreResponse {
  string match_id = 1;
  string team1_score = 2;
  string team2_score = 3;
  string current_over = 4;
}

message ScoreUpdate {
  string match_id = 1;
  string update_type = 2; // SCORE, WICKET, OVER
  string description = 3;
  int64 timestamp = 4;
}
```

```java
// CricketServiceImpl.java
@GrpcService
public class CricketServiceImpl extends CricketServiceGrpc.CricketServiceImplBase {
    
    @Override
    public void getLiveScore(ScoreRequest request, StreamObserver<ScoreResponse> responseObserver) {
        ScoreResponse response = ScoreResponse.newBuilder()
            .setMatchId(request.getMatchId())
            .setTeam1Score("IND: 245/4")
            .setTeam2Score("AUS: 0/0")
            .setCurrentOver("45.2")
            .build();
            
        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }
    
    @Override
    public void streamLiveUpdates(ScoreRequest request, StreamObserver<ScoreUpdate> responseObserver) {
        // Server-side streaming
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        
        scheduler.scheduleAtFixedRate(() -> {
            ScoreUpdate update = ScoreUpdate.newBuilder()
                .setMatchId(request.getMatchId())
                .setUpdateType("SCORE")
                .setDescription("Kohli hits a boundary! 4 runs")
                .setTimestamp(System.currentTimeMillis())
                .build();
                
            responseObserver.onNext(update);
        }, 0, 10, TimeUnit.SECONDS);
    }
}
```

## 🎯 Mini Task: Live Cricket App Protocol Selection

### Requirements Analysis
Design a live cricket scoring app with these features:

1. **Live Score Updates**: Real-time score changes
2. **Ball-by-Ball Commentary**: Detailed play description  
3. **User Interactions**: Comments, reactions
4. **Match Statistics**: Historical data, player stats
5. **Push Notifications**: Important events (wickets, boundaries)

### Your Task: Choose Best Protocols

For each feature, select the optimal protocol and justify:

#### Feature Analysis

**1. Live Score Updates**
- **Options**: HTTP polling, WebSocket, Server-Sent Events, gRPC streaming
- **Your Choice**: ___________
- **Justification**: ___________
- **Expected Latency**: ___________
- **Bandwidth Usage**: ___________

**2. Ball-by-Ball Commentary**
- **Options**: HTTP polling, WebSocket, Server-Sent Events
- **Your Choice**: ___________
- **Justification**: ___________
- **Update Frequency**: ___________

**3. User Comments/Reactions**
- **Options**: HTTP POST, WebSocket, gRPC
- **Your Choice**: ___________
- **Justification**: ___________
- **Consistency Requirements**: ___________

**4. Match Statistics API**
- **Options**: REST/HTTP, GraphQL, gRPC
- **Your Choice**: ___________
- **Justification**: ___________
- **Caching Strategy**: ___________

**5. Push Notifications**
- **Options**: WebSocket, Server-Sent Events, FCM/APNS
- **Your Choice**: ___________
- **Justification**: ___________
- **Delivery Guarantee**: ___________

### Performance Comparison

Calculate expected performance for 1M concurrent users:

**WebSocket Approach:**
- Concurrent connections: ___________
- Memory per connection: ___________
- Total memory usage: ___________
- Network bandwidth: ___________

**HTTP Polling Approach:**
- Polling frequency: ___________
- Requests per second: ___________
- Server load: ___________
- Network bandwidth: ___________

**Hybrid Approach:**
- Critical updates: ___________
- Non-critical updates: ___________
- Resource optimization: ___________

## 🔧 Java Exercise: Protocol Performance Test

```java
// ProtocolBenchmark.java
@Component
public class ProtocolBenchmark {
    
    public void benchmarkProtocols() {
        int clientCount = 1000;
        int messageCount = 100;
        
        // Test HTTP polling
        long httpTime = benchmarkHttpPolling(clientCount, messageCount);
        
        // Test WebSocket
        long wsTime = benchmarkWebSocket(clientCount, messageCount);
        
        // Test gRPC streaming  
        long grpcTime = benchmarkGrpcStreaming(clientCount, messageCount);
        
        // TODO: Implement benchmark methods
        // Measure: latency, throughput, resource usage
    }
    
    private long benchmarkHttpPolling(int clients, int messages) {
        // TODO: Implement HTTP polling benchmark
        // - Create multiple threads
        // - Poll server every 1 second
        // - Measure total time and resource usage
        return 0;
    }
    
    private long benchmarkWebSocket(int clients, int messages) {
        // TODO: Implement WebSocket benchmark
        // - Establish WebSocket connections
        // - Send/receive messages
        // - Measure latency and throughput
        return 0;
    }
    
    private long benchmarkGrpcStreaming(int clients, int messages) {
        // TODO: Implement gRPC streaming benchmark
        // - Create gRPC clients
        // - Use server-side streaming
        // - Measure performance metrics
        return 0;
    }
}
```

### Protocol Selection Matrix

Create a decision matrix for your cricket app:

| Feature | Latency Req | Throughput Req | Consistency | Protocol Choice | Reason |
|---------|-------------|----------------|-------------|-----------------|---------|
| Live Score | < 100ms | High | Eventual | | |
| Commentary | < 500ms | Medium | Eventual | | |
| User Comments | < 1s | Low | Strong | | |
| Statistics | < 2s | Low | Strong | | |
| Notifications | < 200ms | Medium | At-least-once | | |

## 📚 Resources (15 min)
- [HTTP/3 Explained](https://http3-explained.haxx.se/)
- [WebSocket vs Server-Sent Events](https://ably.com/blog/websockets-vs-sse/)
- [gRPC Java Tutorial](https://grpc.io/docs/languages/java/quickstart/)
- [Spring WebSocket Documentation](https://docs.spring.io/spring-framework/docs/current/reference/html/web.html#websocket)

## ✅ Success Criteria
- [ ] Understand TCP vs UDP trade-offs
- [ ] Compare HTTP/1.1, HTTP/2, HTTP/3 features
- [ ] Implement WebSocket real-time communication
- [ ] Build gRPC service with streaming
- [ ] Choose optimal protocols for cricket app
- [ ] Measure protocol performance differences

**Next**: Day 6 - Asynchronous Messaging Internals