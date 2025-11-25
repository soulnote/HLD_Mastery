# Day 24: Autoscaling & Resource Management

## 🎯 Learning Goal
Build intelligent autoscaling systems, implement resource optimization, and create self-healing infrastructure.

## 📖 Theory (30 min)

### Autoscaling Types
1. **Horizontal Scaling**: Add/remove instances
2. **Vertical Scaling**: Increase/decrease resources
3. **Predictive Scaling**: ML-based forecasting
4. **Reactive Scaling**: Metric-based triggers

### Scaling Metrics
- **CPU Utilization**: Most common trigger
- **Memory Usage**: Prevent OOM errors
- **Request Rate**: Handle traffic spikes
- **Response Time**: Maintain SLA
- **Queue Depth**: Process backlogs

## 💻 Java Implementation (60 min)

### Kubernetes Autoscaler Controller

```java
@Component
public class KubernetesAutoscaler {
    
    private final KubernetesClient kubernetesClient;
    private final MetricsCollector metricsCollector;
    
    public KubernetesAutoscaler(KubernetesClient kubernetesClient, MetricsCollector metricsCollector) {
        this.kubernetesClient = kubernetesClient;
        this.metricsCollector = metricsCollector;
    }
    
    @Scheduled(fixedRate = 30000) // Check every 30 seconds
    public void checkAndScale() {
        List<String> deployments = getMonitoredDeployments();
        
        for (String deployment : deployments) {
            ScalingDecision decision = makeScalingDecision(deployment);
            
            if (decision.shouldScale()) {
                executeScaling(deployment, decision);
            }
        }
    }
    
    private ScalingDecision makeScalingDecision(String deployment) {
        DeploymentMetrics metrics = metricsCollector.getMetrics(deployment);
        ScalingConfig config = getScalingConfig(deployment);
        
        int currentReplicas = getCurrentReplicas(deployment);
        int desiredReplicas = calculateDesiredReplicas(metrics, config, currentReplicas);
        
        return ScalingDecision.builder()
            .deployment(deployment)
            .currentReplicas(currentReplicas)
            .desiredReplicas(desiredReplicas)
            .reason(buildScalingReason(metrics, config))
            .build();
    }
    
    private int calculateDesiredReplicas(DeploymentMetrics metrics, ScalingConfig config, int current) {
        double cpuUtilization = metrics.getCpuUtilization();
        double memoryUtilization = metrics.getMemoryUtilization();
        double requestRate = metrics.getRequestRate();
        
        // CPU-based scaling
        int cpuBasedReplicas = (int) Math.ceil(current * cpuUtilization / config.getTargetCpuUtilization());
        
        // Memory-based scaling
        int memoryBasedReplicas = (int) Math.ceil(current * memoryUtilization / config.getTargetMemoryUtilization());
        
        // Request-based scaling
        int requestBasedReplicas = (int) Math.ceil(requestRate / config.getTargetRequestsPerReplica());
        
        // Take the maximum to ensure all constraints are met
        int desired = Math.max(Math.max(cpuBasedReplicas, memoryBasedReplicas), requestBasedReplicas);
        
        // Apply min/max constraints
        return Math.max(config.getMinReplicas(), Math.min(config.getMaxReplicas(), desired));
    }
    
    private void executeScaling(String deployment, ScalingDecision decision) {
        if (decision.getDesiredReplicas() == decision.getCurrentReplicas()) {
            return;
        }
        
        try {
            kubernetesClient.apps().deployments()
                .inNamespace("default")
                .withName(deployment)
                .scale(decision.getDesiredReplicas());
            
            logScalingEvent(decision);
            
        } catch (Exception e) {
            log.error("Failed to scale deployment {}: {}", deployment, e.getMessage());
        }
    }
}
```

### Predictive Scaling with ML

```java
@Service
public class PredictiveScalingService {
    
    private final TimeSeriesPredictor predictor;
    private final MetricsRepository metricsRepository;
    
    public PredictiveScalingService(TimeSeriesPredictor predictor, MetricsRepository metricsRepository) {
        this.predictor = predictor;
        this.metricsRepository = metricsRepository;
    }
    
    public ScalingPrediction predictScaling(String service, Duration horizon) {
        // Get historical metrics
        List<MetricPoint> historicalData = metricsRepository.getMetrics(
            service, 
            LocalDateTime.now().minusDays(7), 
            LocalDateTime.now()
        );
        
        // Prepare features
        List<double[]> features = prepareFeatures(historicalData);
        
        // Predict future load
        List<Double> predictions = predictor.predict(features, (int) horizon.toMinutes());
        
        // Calculate required capacity
        List<Integer> requiredReplicas = predictions.stream()
            .map(load -> calculateReplicasForLoad(load))
            .collect(Collectors.toList());
        
        return ScalingPrediction.builder()
            .service(service)
            .horizon(horizon)
            .predictions(predictions)
            .requiredReplicas(requiredReplicas)
            .confidence(predictor.getConfidence())
            .build();
    }
    
    private List<double[]> prepareFeatures(List<MetricPoint> data) {
        return data.stream()
            .map(point -> new double[]{
                point.getCpuUtilization(),
                point.getMemoryUtilization(),
                point.getRequestRate(),
                point.getResponseTime(),
                getHourOfDay(point.getTimestamp()),
                getDayOfWeek(point.getTimestamp()),
                isWeekend(point.getTimestamp()) ? 1.0 : 0.0
            })
            .collect(Collectors.toList());
    }
}
```

### Circuit Breaker with Autoscaling

```java
@Component
public class AdaptiveCircuitBreaker {
    
    private final Map<String, CircuitBreakerState> circuitBreakers = new ConcurrentHashMap<>();
    private final KubernetesAutoscaler autoscaler;
    
    public AdaptiveCircuitBreaker(KubernetesAutoscaler autoscaler) {
        this.autoscaler = autoscaler;
    }
    
    public <T> T execute(String service, Supplier<T> operation, Supplier<T> fallback) {
        CircuitBreakerState state = circuitBreakers.computeIfAbsent(service, 
            k -> new CircuitBreakerState());
        
        if (state.isOpen()) {
            // Circuit is open, try fallback
            return fallback.get();
        }
        
        try {
            T result = operation.get();
            state.recordSuccess();
            return result;
            
        } catch (Exception e) {
            state.recordFailure();
            
            // If failure rate is high, trigger scaling
            if (state.getFailureRate() > 0.5 && state.getRequestCount() > 10) {
                triggerEmergencyScaling(service);
            }
            
            if (state.shouldOpen()) {
                return fallback.get();
            }
            
            throw e;
        }
    }
    
    private void triggerEmergencyScaling(String service) {
        // Immediately scale up by 50%
        int currentReplicas = autoscaler.getCurrentReplicas(service);
        int targetReplicas = (int) Math.ceil(currentReplicas * 1.5);
        
        autoscaler.scaleImmediate(service, targetReplicas, "Emergency scaling due to high failure rate");
    }
}
```

### Resource Optimization Engine

```java
@Service
public class ResourceOptimizationEngine {
    
    private final MetricsCollector metricsCollector;
    private final CostCalculator costCalculator;
    
    @Scheduled(cron = "0 0 2 * * ?") // Run at 2 AM daily
    public void optimizeResources() {
        List<String> services = getAllServices();
        
        for (String service : services) {
            ResourceOptimization optimization = analyzeService(service);
            
            if (optimization.hasSavings()) {
                applyOptimization(service, optimization);
            }
        }
    }
    
    private ResourceOptimization analyzeService(String service) {
        // Get 7 days of metrics
        ServiceMetrics metrics = metricsCollector.getServiceMetrics(service, Duration.ofDays(7));
        
        // Analyze resource utilization patterns
        ResourceUsagePattern pattern = analyzeUsagePattern(metrics);
        
        // Calculate optimal resource allocation
        ResourceAllocation optimal = calculateOptimalAllocation(pattern);
        
        // Calculate cost savings
        double currentCost = costCalculator.calculateCost(metrics.getCurrentAllocation());
        double optimizedCost = costCalculator.calculateCost(optimal);
        
        return ResourceOptimization.builder()
            .service(service)
            .currentAllocation(metrics.getCurrentAllocation())
            .optimalAllocation(optimal)
            .potentialSavings(currentCost - optimizedCost)
            .confidence(pattern.getConfidence())
            .build();
    }
    
    private ResourceUsagePattern analyzeUsagePattern(ServiceMetrics metrics) {
        // Analyze CPU usage patterns
        double avgCpuUtilization = metrics.getAvgCpuUtilization();
        double p95CpuUtilization = metrics.getP95CpuUtilization();
        
        // Analyze memory usage patterns
        double avgMemoryUtilization = metrics.getAvgMemoryUtilization();
        double p95MemoryUtilization = metrics.getP95MemoryUtilization();
        
        // Detect usage patterns
        boolean hasTrafficSpikes = detectTrafficSpikes(metrics);
        boolean hasPeriodicPattern = detectPeriodicPattern(metrics);
        
        return ResourceUsagePattern.builder()
            .avgCpuUtilization(avgCpuUtilization)
            .p95CpuUtilization(p95CpuUtilization)
            .avgMemoryUtilization(avgMemoryUtilization)
            .p95MemoryUtilization(p95MemoryUtilization)
            .hasTrafficSpikes(hasTrafficSpikes)
            .hasPeriodicPattern(hasPeriodicPattern)
            .confidence(calculateConfidence(metrics))
            .build();
    }
}
```

## 🎯 Mini-Tasks (30 min)

1. **Implement Custom Metrics**: Business-specific scaling triggers
2. **Add Scaling Policies**: Different strategies per service
3. **Create Cost Optimization**: Right-size resources automatically
4. **Build Scaling Dashboard**: Visualize scaling decisions

## 🏆 Success Criteria
- [ ] Achieve 99.9% uptime during traffic spikes
- [ ] Reduce infrastructure costs by 30%
- [ ] Scale from 10 to 1000 instances in <2 minutes
- [ ] Implement predictive scaling with 85% accuracy