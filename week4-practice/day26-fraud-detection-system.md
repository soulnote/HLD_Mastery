# Day 26: Complete Fraud Detection System

## 🎯 Learning Goal
Build an end-to-end fraud detection platform with real-time ML, rule engines, and case management.

## 📖 Theory (30 min)

### Fraud Detection Architecture
```
Transactions → Feature Engineering → ML Models → Rule Engine → Decision → Action
     ↓              ↓                   ↓           ↓          ↓        ↓
  Real-time     Extract Features    Score Risk   Apply Rules  Block/Allow  Notify
```

### Detection Strategies
1. **Rule-based**: Predefined business rules
2. **ML-based**: Statistical anomaly detection
3. **Graph-based**: Network analysis
4. **Behavioral**: User pattern analysis

## 💻 Java Implementation (60 min)

### Real-time Transaction Processor

```java
@Service
public class RealTimeFraudDetector {
    
    private final FeatureExtractor featureExtractor;
    private final MLModelService mlModelService;
    private final RuleEngine ruleEngine;
    private final FraudCaseService caseService;
    
    @KafkaListener(topics = "transactions", groupId = "fraud-detection")
    public void processTransaction(Transaction transaction) {
        try {
            FraudDetectionResult result = detectFraud(transaction);
            
            // Take action based on result
            handleFraudResult(transaction, result);
            
        } catch (Exception e) {
            log.error("Failed to process transaction {}: {}", transaction.getId(), e.getMessage());
            // Fail safe - allow transaction but create alert
            handleProcessingFailure(transaction, e);
        }
    }
    
    public FraudDetectionResult detectFraud(Transaction transaction) {
        // Extract features
        FraudFeatures features = featureExtractor.extract(transaction);
        
        // Get ML model score
        double mlScore = mlModelService.scoreTransaction(features);
        
        // Apply business rules
        List<RuleViolation> ruleViolations = ruleEngine.evaluate(transaction, features);
        
        // Calculate final risk score
        double finalScore = calculateFinalScore(mlScore, ruleViolations);
        
        // Make decision
        FraudDecision decision = makeDecision(finalScore, ruleViolations);
        
        return FraudDetectionResult.builder()
            .transactionId(transaction.getId())
            .mlScore(mlScore)
            .finalScore(finalScore)
            .decision(decision)
            .ruleViolations(ruleViolations)
            .features(features)
            .processedAt(Instant.now())
            .build();
    }
    
    private void handleFraudResult(Transaction transaction, FraudDetectionResult result) {
        switch (result.getDecision()) {
            case APPROVE:
                approveTransaction(transaction);
                break;
                
            case DECLINE:
                declineTransaction(transaction, result);
                break;
                
            case REVIEW:
                sendForManualReview(transaction, result);
                break;
                
            case CHALLENGE:
                requestAdditionalAuth(transaction, result);
                break;
        }
        
        // Store result for analysis
        storeFraudResult(result);
    }
}
```

### Feature Engineering Pipeline

```java
@Component
public class FeatureExtractor {
    
    private final UserProfileService userProfileService;
    private final TransactionHistoryService historyService;
    private final GeolocationService geolocationService;
    private final DeviceFingerprintService deviceService;
    
    public FraudFeatures extract(Transaction transaction) {
        // Get user profile and history
        UserProfile profile = userProfileService.getProfile(transaction.getUserId());
        TransactionHistory history = historyService.getHistory(transaction.getUserId(), Duration.ofDays(30));
        
        // Calculate velocity features
        VelocityFeatures velocity = calculateVelocityFeatures(transaction, history);
        
        // Calculate behavioral features
        BehavioralFeatures behavioral = calculateBehavioralFeatures(transaction, profile, history);
        
        // Calculate network features
        NetworkFeatures network = calculateNetworkFeatures(transaction);
        
        return FraudFeatures.builder()
            .transactionAmount(transaction.getAmount())
            .velocity(velocity)
            .behavioral(behavioral)
            .network(network)
            .build();
    }
    
    private VelocityFeatures calculateVelocityFeatures(Transaction transaction, TransactionHistory history) {
        LocalDateTime now = transaction.getTimestamp();
        
        // Count transactions in different time windows
        int count1h = history.countTransactions(now.minusHours(1), now);
        int count24h = history.countTransactions(now.minusDays(1), now);
        int count7d = history.countTransactions(now.minusDays(7), now);
        
        // Sum amounts in different time windows
        BigDecimal amount1h = history.sumAmounts(now.minusHours(1), now);
        BigDecimal amount24h = history.sumAmounts(now.minusDays(1), now);
        BigDecimal amount7d = history.sumAmounts(now.minusDays(7), now);
        
        // Count unique merchants
        int uniqueMerchants24h = history.countUniqueMerchants(now.minusDays(1), now);
        
        // Count unique locations
        int uniqueLocations24h = history.countUniqueLocations(now.minusDays(1), now);
        
        return VelocityFeatures.builder()
            .transactionCount1h(count1h)
            .transactionCount24h(count24h)
            .transactionCount7d(count7d)
            .transactionAmount1h(amount1h)
            .transactionAmount24h(amount24h)
            .transactionAmount7d(amount7d)
            .uniqueMerchants24h(uniqueMerchants24h)
            .uniqueLocations24h(uniqueLocations24h)
            .build();
    }
    
    private BehavioralFeatures calculateBehavioralFeatures(Transaction transaction, 
                                                          UserProfile profile, 
                                                          TransactionHistory history) {
        
        // Calculate deviations from normal behavior
        double amountDeviation = calculateAmountDeviation(transaction.getAmount(), history);
        double timeDeviation = calculateTimeDeviation(transaction.getTimestamp(), history);
        double locationDeviation = calculateLocationDeviation(transaction.getLocation(), history);
        
        // Check if merchant is new for user
        boolean isNewMerchant = !history.hasTransactedWith(transaction.getMerchantId());
        
        // Check if transaction type is unusual
        boolean isUnusualCategory = isUnusualCategory(transaction.getCategory(), history);
        
        return BehavioralFeatures.builder()
            .amountDeviation(amountDeviation)
            .timeDeviation(timeDeviation)
            .locationDeviation(locationDeviation)
            .isNewMerchant(isNewMerchant)
            .isUnusualCategory(isUnusualCategory)
            .daysSinceLastTransaction(profile.getDaysSinceLastTransaction())
            .build();
    }
}
```

### ML Model Service

```java
@Service
public class MLModelService {
    
    private final ModelRepository modelRepository;
    private final FeatureScaler featureScaler;
    private final ModelEvaluator modelEvaluator;
    
    public double scoreTransaction(FraudFeatures features) {
        // Get the current active model
        MLModel model = modelRepository.getActiveModel();
        
        // Scale features
        double[] scaledFeatures = featureScaler.scale(features.toArray());
        
        // Get prediction
        double score = model.predict(scaledFeatures);
        
        // Log prediction for monitoring
        logPrediction(features, score, model.getVersion());
        
        return score;
    }
    
    @Scheduled(cron = "0 0 2 * * ?") // Daily at 2 AM
    public void retrainModel() {
        try {
            // Get training data from last 30 days
            List<TrainingExample> trainingData = getTrainingData(Duration.ofDays(30));
            
            // Train new model
            MLModel newModel = trainModel(trainingData);
            
            // Evaluate model performance
            ModelPerformance performance = modelEvaluator.evaluate(newModel, getTestData());
            
            // Deploy if performance is better
            if (shouldDeployModel(performance)) {
                deployModel(newModel);
            }
            
        } catch (Exception e) {
            log.error("Failed to retrain model: {}", e.getMessage());
        }
    }
    
    private MLModel trainModel(List<TrainingExample> trainingData) {
        // Prepare features and labels
        double[][] features = trainingData.stream()
            .map(example -> example.getFeatures().toArray())
            .toArray(double[][]::new);
            
        double[] labels = trainingData.stream()
            .mapToDouble(example -> example.isFraud() ? 1.0 : 0.0)
            .toArray();
        
        // Train gradient boosting model
        GradientBoostingClassifier classifier = new GradientBoostingClassifier();
        classifier.fit(features, labels);
        
        return MLModel.builder()
            .classifier(classifier)
            .version(generateModelVersion())
            .trainedAt(Instant.now())
            .trainingDataSize(trainingData.size())
            .build();
    }
}
```

### Rule Engine Implementation

```java
@Component
public class FraudRuleEngine {
    
    private final RuleRepository ruleRepository;
    private final RuleEvaluator ruleEvaluator;
    
    public List<RuleViolation> evaluate(Transaction transaction, FraudFeatures features) {
        List<FraudRule> rules = ruleRepository.getActiveRules();
        List<RuleViolation> violations = new ArrayList<>();
        
        for (FraudRule rule : rules) {
            try {
                if (ruleEvaluator.evaluate(rule, transaction, features)) {
                    violations.add(RuleViolation.builder()
                        .ruleId(rule.getId())
                        .ruleName(rule.getName())
                        .severity(rule.getSeverity())
                        .description(rule.getDescription())
                        .build());
                }
            } catch (Exception e) {
                log.error("Failed to evaluate rule {}: {}", rule.getId(), e.getMessage());
            }
        }
        
        return violations;
    }
}

@Component
public class RuleEvaluator {
    
    public boolean evaluate(FraudRule rule, Transaction transaction, FraudFeatures features) {
        switch (rule.getType()) {
            case AMOUNT_THRESHOLD:
                return evaluateAmountThreshold(rule, transaction);
                
            case VELOCITY_CHECK:
                return evaluateVelocityCheck(rule, features);
                
            case LOCATION_CHECK:
                return evaluateLocationCheck(rule, transaction, features);
                
            case TIME_BASED:
                return evaluateTimeBasedCheck(rule, transaction);
                
            case MERCHANT_RISK:
                return evaluateMerchantRisk(rule, transaction);
                
            default:
                return false;
        }
    }
    
    private boolean evaluateAmountThreshold(FraudRule rule, Transaction transaction) {
        BigDecimal threshold = new BigDecimal(rule.getParameter("threshold"));
        return transaction.getAmount().compareTo(threshold) > 0;
    }
    
    private boolean evaluateVelocityCheck(FraudRule rule, FraudFeatures features) {
        int maxTransactions = Integer.parseInt(rule.getParameter("max_transactions"));
        String timeWindow = rule.getParameter("time_window");
        
        switch (timeWindow) {
            case "1h":
                return features.getVelocity().getTransactionCount1h() > maxTransactions;
            case "24h":
                return features.getVelocity().getTransactionCount24h() > maxTransactions;
            default:
                return false;
        }
    }
}
```

### Case Management System

```java
@Service
public class FraudCaseService {
    
    private final CaseRepository caseRepository;
    private final NotificationService notificationService;
    private final WorkflowEngine workflowEngine;
    
    public FraudCase createCase(Transaction transaction, FraudDetectionResult result) {
        FraudCase fraudCase = FraudCase.builder()
            .transactionId(transaction.getId())
            .userId(transaction.getUserId())
            .amount(transaction.getAmount())
            .riskScore(result.getFinalScore())
            .status(CaseStatus.OPEN)
            .priority(calculatePriority(result))
            .createdAt(Instant.now())
            .ruleViolations(result.getRuleViolations())
            .build();
        
        fraudCase = caseRepository.save(fraudCase);
        
        // Assign to analyst
        assignCase(fraudCase);
        
        // Start workflow
        workflowEngine.startCaseWorkflow(fraudCase.getId());
        
        return fraudCase;
    }
    
    public void resolveCase(Long caseId, CaseResolution resolution) {
        FraudCase fraudCase = caseRepository.findById(caseId)
            .orElseThrow(() -> new CaseNotFoundException(caseId));
        
        fraudCase.setStatus(CaseStatus.RESOLVED);
        fraudCase.setResolution(resolution);
        fraudCase.setResolvedAt(Instant.now());
        
        caseRepository.save(fraudCase);
        
        // Update ML model with feedback
        updateModelFeedback(fraudCase, resolution);
        
        // Notify stakeholders
        notificationService.notifyCaseResolution(fraudCase);
    }
    
    private CasePriority calculatePriority(FraudDetectionResult result) {
        double score = result.getFinalScore();
        int violationCount = result.getRuleViolations().size();
        
        if (score > 0.9 || violationCount > 3) {
            return CasePriority.HIGH;
        } else if (score > 0.7 || violationCount > 1) {
            return CasePriority.MEDIUM;
        } else {
            return CasePriority.LOW;
        }
    }
}
```

## 🎯 Mini-Tasks (30 min)

1. **Implement Graph Analysis**: Detect fraud rings
2. **Add Device Fingerprinting**: Track device patterns
3. **Create Fraud Dashboard**: Real-time monitoring
4. **Build A/B Testing**: Test rule changes safely

## 🏆 Success Criteria
- [ ] Process 100K+ transactions per second
- [ ] Achieve <50ms detection latency
- [ ] Maintain 99.5% precision, 95% recall
- [ ] Handle 10K+ concurrent fraud cases
- [ ] Reduce false positives by 40%