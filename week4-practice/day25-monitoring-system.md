# Day 25: Complete Monitoring & Observability System

## 🎯 Learning Goal
Build a comprehensive monitoring platform with metrics, logging, tracing, and alerting for production systems.

## 📖 Theory (30 min)

### Three Pillars of Observability
1. **Metrics**: Numerical measurements over time
2. **Logs**: Discrete events with context
3. **Traces**: Request flow across services

### Monitoring Architecture
```
Applications → Agents → Collectors → Storage → Visualization → Alerting
     ↓           ↓         ↓          ↓           ↓            ↓
  Instrument  Gather    Process    Store      Display      Notify
```

## 💻 Java Implementation (60 min)

### Metrics Collection Service

```java
@RestController
@RequestMapping("/api/metrics")
public class MetricsController {
    
    private final MeterRegistry meterRegistry;
    private final MetricsAggregator aggregator;
    
    public MetricsController(MeterRegistry meterRegistry, MetricsAggregator aggregator) {
        this.meterRegistry = meterRegistry;
        this.aggregator = aggregator;
    }
    
    @PostMapping("/custom")
    public ResponseEntity<Void> recordCustomMetric(@RequestBody CustomMetric metric) {
        switch (metric.getType()) {
            case COUNTER:
                Counter.builder(metric.getName())
                    .tags(metric.getTags())
                    .register(meterRegistry)
                    .increment(metric.getValue());
                break;
                
            case GAUGE:
                Gauge.builder(metric.getName())
                    .tags(metric.getTags())
                    .register(meterRegistry, metric, CustomMetric::getValue);
                break;
                
            case TIMER:
                Timer.builder(metric.getName())
                    .tags(metric.getTags())
                    .register(meterRegistry)
                    .record(Duration.ofMillis(metric.getValue().longValue()));
                break;
        }
        
        return ResponseEntity.ok().build();
    }
    
    @GetMapping("/aggregated")
    public ResponseEntity<Map<String, Object>> getAggregatedMetrics(
            @RequestParam String service,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end) {
        
        Map<String, Object> metrics = aggregator.aggregate(service, start, end);
        return ResponseEntity.ok(metrics);
    }
}
```

### Distributed Tracing Implementation

```java
@Component
public class DistributedTracingService {
    
    private final Tracer tracer;
    private final SpanRepository spanRepository;
    
    public DistributedTracingService(Tracer tracer, SpanRepository spanRepository) {
        this.tracer = tracer;
        this.spanRepository = spanRepository;
    }
    
    public <T> T traceOperation(String operationName, Supplier<T> operation) {
        Span span = tracer.nextSpan()
            .name(operationName)
            .tag("service.name", getServiceName())
            .start();
        
        try (Tracer.SpanInScope ws = tracer.withSpanInScope(span)) {
            T result = operation.get();
            span.tag("operation.result", "success");
            return result;
            
        } catch (Exception e) {
            span.tag("operation.result", "error");
            span.tag("error.message", e.getMessage());
            throw e;
            
        } finally {
            span.end();
            
            // Store span for analysis
            TraceSpan traceSpan = convertToTraceSpan(span);
            spanRepository.save(traceSpan);
        }
    }
    
    public TraceAnalysis analyzeTrace(String traceId) {
        List<TraceSpan> spans = spanRepository.findByTraceId(traceId);
        
        // Build trace tree
        TraceTree tree = buildTraceTree(spans);
        
        // Calculate metrics
        Duration totalDuration = calculateTotalDuration(tree);
        Duration criticalPath = calculateCriticalPath(tree);
        List<String> bottlenecks = identifyBottlenecks(tree);
        
        return TraceAnalysis.builder()
            .traceId(traceId)
            .totalDuration(totalDuration)
            .criticalPath(criticalPath)
            .bottlenecks(bottlenecks)
            .spanCount(spans.size())
            .serviceCount(getUniqueServices(spans).size())
            .build();
    }
}
```

### Log Aggregation System

```java
@Service
public class LogAggregationService {
    
    private final ElasticsearchClient elasticsearchClient;
    private final KafkaTemplate<String, LogEvent> kafkaTemplate;
    
    @EventListener
    public void handleLogEvent(LogEvent event) {
        // Enrich log event
        enrichLogEvent(event);
        
        // Send to Kafka for processing
        kafkaTemplate.send("logs", event.getServiceName(), event);
    }
    
    @KafkaListener(topics = "logs", groupId = "log-processor")
    public void processLogEvent(LogEvent event) {
        try {
            // Index in Elasticsearch
            indexLogEvent(event);
            
            // Check for alerts
            checkAlertConditions(event);
            
        } catch (Exception e) {
            log.error("Failed to process log event: {}", e.getMessage());
        }
    }
    
    private void enrichLogEvent(LogEvent event) {
        // Add trace context
        Span currentSpan = tracer.currentSpan();
        if (currentSpan != null) {
            event.setTraceId(currentSpan.context().traceId());
            event.setSpanId(currentSpan.context().spanId());
        }
        
        // Add service metadata
        event.setServiceName(getServiceName());
        event.setServiceVersion(getServiceVersion());
        event.setHostname(getHostname());
        
        // Add structured fields
        if (event.getMessage().contains("ERROR")) {
            event.setSeverity("ERROR");
            extractErrorDetails(event);
        }
    }
    
    public List<LogEvent> searchLogs(LogSearchQuery query) {
        SearchRequest request = SearchRequest.of(s -> s
            .index("logs-*")
            .query(q -> q
                .bool(b -> {
                    if (query.getServiceName() != null) {
                        b.must(m -> m.term(t -> t.field("serviceName").value(query.getServiceName())));
                    }
                    if (query.getLevel() != null) {
                        b.must(m -> m.term(t -> t.field("level").value(query.getLevel())));
                    }
                    if (query.getStartTime() != null && query.getEndTime() != null) {
                        b.must(m -> m.range(r -> r
                            .field("timestamp")
                            .gte(JsonData.of(query.getStartTime()))
                            .lte(JsonData.of(query.getEndTime()))
                        ));
                    }
                    return b;
                })
            )
            .size(query.getLimit())
            .sort(so -> so.field(f -> f.field("timestamp").order(SortOrder.Desc)))
        );
        
        try {
            SearchResponse<LogEvent> response = elasticsearchClient.search(request, LogEvent.class);
            return response.hits().hits().stream()
                .map(hit -> hit.source())
                .collect(Collectors.toList());
                
        } catch (Exception e) {
            log.error("Failed to search logs: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
}
```

### Alerting Engine

```java
@Service
public class AlertingEngine {
    
    private final AlertRuleRepository ruleRepository;
    private final NotificationService notificationService;
    private final MetricsCollector metricsCollector;
    
    @Scheduled(fixedRate = 30000) // Check every 30 seconds
    public void evaluateAlerts() {
        List<AlertRule> rules = ruleRepository.findActiveRules();
        
        for (AlertRule rule : rules) {
            try {
                evaluateRule(rule);
            } catch (Exception e) {
                log.error("Failed to evaluate alert rule {}: {}", rule.getId(), e.getMessage());
            }
        }
    }
    
    private void evaluateRule(AlertRule rule) {
        // Get current metric value
        double currentValue = metricsCollector.getCurrentValue(rule.getMetricName(), rule.getTags());
        
        // Check threshold
        boolean shouldAlert = checkThreshold(currentValue, rule.getThreshold(), rule.getComparator());
        
        if (shouldAlert) {
            // Check if already alerting (avoid spam)
            if (!isCurrentlyAlerting(rule.getId())) {
                triggerAlert(rule, currentValue);
            }
        } else {
            // Check if we should resolve existing alert
            if (isCurrentlyAlerting(rule.getId())) {
                resolveAlert(rule.getId());
            }
        }
    }
    
    private void triggerAlert(AlertRule rule, double currentValue) {
        Alert alert = Alert.builder()
            .ruleId(rule.getId())
            .ruleName(rule.getName())
            .severity(rule.getSeverity())
            .message(formatAlertMessage(rule, currentValue))
            .triggeredAt(LocalDateTime.now())
            .status(AlertStatus.FIRING)
            .build();
        
        // Save alert
        alertRepository.save(alert);
        
        // Send notifications
        sendNotifications(alert, rule.getNotificationChannels());
        
        // Mark as currently alerting
        markAsAlerting(rule.getId());
    }
    
    private void sendNotifications(Alert alert, List<NotificationChannel> channels) {
        for (NotificationChannel channel : channels) {
            switch (channel.getType()) {
                case EMAIL:
                    notificationService.sendEmail(channel.getAddress(), alert);
                    break;
                case SLACK:
                    notificationService.sendSlack(channel.getWebhookUrl(), alert);
                    break;
                case PAGERDUTY:
                    notificationService.sendPagerDuty(channel.getServiceKey(), alert);
                    break;
            }
        }
    }
}
```

### Health Check System

```java
@RestController
@RequestMapping("/health")
public class HealthCheckController {
    
    private final List<HealthIndicator> healthIndicators;
    private final HealthCheckCache cache;
    
    @GetMapping
    public ResponseEntity<HealthStatus> getHealth() {
        HealthStatus status = cache.get("overall", this::performHealthCheck);
        
        HttpStatus httpStatus = status.getStatus() == Status.UP ? 
            HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
            
        return ResponseEntity.status(httpStatus).body(status);
    }
    
    @GetMapping("/detailed")
    public ResponseEntity<DetailedHealthStatus> getDetailedHealth() {
        Map<String, HealthStatus> componentHealth = new HashMap<>();
        
        for (HealthIndicator indicator : healthIndicators) {
            String component = indicator.getName();
            HealthStatus status = cache.get(component, indicator::check);
            componentHealth.put(component, status);
        }
        
        Status overallStatus = determineOverallStatus(componentHealth.values());
        
        DetailedHealthStatus detailed = DetailedHealthStatus.builder()
            .status(overallStatus)
            .components(componentHealth)
            .timestamp(LocalDateTime.now())
            .build();
            
        return ResponseEntity.ok(detailed);
    }
    
    private HealthStatus performHealthCheck() {
        List<HealthStatus> results = healthIndicators.parallelStream()
            .map(indicator -> {
                try {
                    return indicator.check();
                } catch (Exception e) {
                    return HealthStatus.builder()
                        .status(Status.DOWN)
                        .details(Map.of("error", e.getMessage()))
                        .build();
                }
            })
            .collect(Collectors.toList());
        
        Status overallStatus = determineOverallStatus(results);
        
        return HealthStatus.builder()
            .status(overallStatus)
            .details(Map.of("checks", results.size()))
            .build();
    }
}
```

## 🎯 Mini-Tasks (30 min)

1. **Create Custom Dashboards**: Service-specific monitoring views
2. **Implement SLI/SLO Tracking**: Measure service reliability
3. **Add Anomaly Detection**: ML-based alerting
4. **Build Status Page**: Public service status dashboard

## 🏆 Success Criteria
- [ ] Collect 1M+ metrics per minute
- [ ] Process 100K+ log events per second
- [ ] Trace requests across 50+ services
- [ ] Alert within 30 seconds of issues
- [ ] Achieve 99.99% monitoring uptime