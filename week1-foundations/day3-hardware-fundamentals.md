# Day 3: Hardware Fundamentals & Deployment

## 🎯 Learning Goal
Understand physical infrastructure, cloud deployment models, and design a 3-tier application deployment.

## 📖 Theory (30 min)

### Infrastructure Hierarchy
```
Region (us-east-1)
├── Availability Zone A (us-east-1a)
│   ├── Data Center 1
│   │   ├── Rack 1 (Servers 1-40)
│   │   └── Rack 2 (Servers 41-80)
│   └── Data Center 2
└── Availability Zone B (us-east-1b)
    └── Data Center 3
```

### Deployment Evolution
1. **Physical Server**: Dedicated hardware, high cost, low utilization
2. **Virtual Machine**: Hypervisor, better utilization, OS overhead
3. **Container**: Shared OS kernel, lightweight, fast startup
4. **Serverless**: Function-as-a-Service, auto-scaling, pay-per-use

### 3-Tier Architecture
- **Presentation Tier**: Web servers, load balancers
- **Application Tier**: Business logic, APIs
- **Data Tier**: Databases, caches, storage

## 💻 Java Implementation (45 min)

### Spring Boot Multi-Tier Deployment

```java
// application.yml - Environment-specific configs
spring:
  profiles:
    active: ${ENVIRONMENT:dev}
    
---
spring:
  profiles: dev
  datasource:
    url: jdbc:h2:mem:testdb
server:
  port: 8080

---
spring:
  profiles: prod
  datasource:
    url: jdbc:postgresql://${DB_HOST:localhost}:5432/${DB_NAME:chatapp}
    username: ${DB_USER:postgres}
    password: ${DB_PASSWORD:secret}
server:
  port: 8080
```

### Health Checks & Deployment Readiness

```java
// DeploymentHealthIndicator.java
@Component
public class DeploymentHealthIndicator implements HealthIndicator {
    
    @Autowired
    private DataSource dataSource;
    
    @Override
    public Health health() {
        try {
            // Check database connectivity
            dataSource.getConnection().close();
            
            // Check external dependencies
            boolean redisHealthy = checkRedis();
            boolean kafkaHealthy = checkKafka();
            
            if (redisHealthy && kafkaHealthy) {
                return Health.up()
                    .withDetail("database", "Connected")
                    .withDetail("redis", "Connected")
                    .withDetail("kafka", "Connected")
                    .build();
            }
            
            return Health.down()
                .withDetail("redis", redisHealthy ? "UP" : "DOWN")
                .withDetail("kafka", kafkaHealthy ? "UP" : "DOWN")
                .build();
                
        } catch (Exception e) {
            return Health.down()
                .withDetail("database", "Connection failed")
                .withException(e)
                .build();
        }
    }
    
    private boolean checkRedis() {
        // Redis health check implementation
        return true;
    }
    
    private boolean checkKafka() {
        // Kafka health check implementation  
        return true;
    }
}
```

### Container Configuration

```dockerfile
# Dockerfile
FROM openjdk:17-jre-slim

# Create app user
RUN groupadd -r appuser && useradd -r -g appuser appuser

# Set working directory
WORKDIR /app

# Copy application jar
COPY target/chat-app-*.jar app.jar

# Change ownership
RUN chown -R appuser:appuser /app
USER appuser

# Health check
HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --retries=3 \
  CMD curl -f http://localhost:8080/actuator/health || exit 1

# Expose port
EXPOSE 8080

# Run application
ENTRYPOINT ["java", "-jar", "app.jar"]
```

## 🎯 Mini Task: 3-Tier Chat App Deployment

### Architecture Design
Design a 3-tier deployment for your chat application:

```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│  Presentation   │    │   Application   │    │      Data       │
│      Tier       │    │      Tier       │    │      Tier       │
├─────────────────┤    ├─────────────────┤    ├─────────────────┤
│ Load Balancer   │───▶│ Chat API        │───▶│ PostgreSQL      │
│ (nginx/ALB)     │    │ (Spring Boot)   │    │ (User data)     │
│                 │    │                 │    │                 │
│ Web Server      │    │ Message Service │    │ Redis           │
│ (Static files)  │    │ (WebSocket)     │    │ (Sessions)      │
│                 │    │                 │    │                 │
│ CDN             │    │ Notification    │    │ Kafka           │
│ (Images/Media)  │    │ Service         │    │ (Messages)      │
└─────────────────┘    └─────────────────┘    └─────────────────┘
```

### Your Task: Complete the Deployment Plan

#### Infrastructure Requirements
```yaml
# deployment-plan.yml
regions:
  primary: us-east-1
  secondary: us-west-2

availability_zones:
  - us-east-1a
  - us-east-1b  
  - us-east-1c

tiers:
  presentation:
    components:
      - load_balancer: # Fill in specs
      - web_servers: # Fill in specs
      - cdn: # Fill in specs
    
  application:
    components:
      - api_servers: # Fill in specs
      - websocket_servers: # Fill in specs
      - background_workers: # Fill in specs
    
  data:
    components:
      - primary_db: # Fill in specs
      - cache: # Fill in specs
      - message_queue: # Fill in specs
```

#### Scaling Strategy
Fill in your scaling approach:

**Horizontal Scaling:**
- Presentation tier: ___
- Application tier: ___
- Data tier: ___

**Vertical Scaling:**
- When to scale up: ___
- Resource limits: ___

**Auto-scaling Triggers:**
- CPU utilization: > ___%
- Memory utilization: > ___%
- Request queue depth: > ___

## 🔧 Java Exercise: Deployment Configuration

```java
// DeploymentConfig.java
@Configuration
@Profile("prod")
public class ProductionDeploymentConfig {
    
    @Bean
    @Primary
    public DataSource primaryDataSource() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(System.getenv("PRIMARY_DB_URL"));
        config.setUsername(System.getenv("DB_USER"));
        config.setPassword(System.getenv("DB_PASSWORD"));
        
        // Production optimizations
        config.setMaximumPoolSize(20);
        config.setMinimumIdle(5);
        config.setConnectionTimeout(30000);
        config.setIdleTimeout(600000);
        config.setMaxLifetime(1800000);
        
        return new HikariDataSource(config);
    }
    
    @Bean
    public RedisConnectionFactory redisConnectionFactory() {
        // TODO: Configure Redis for production
        // - Connection pooling
        // - Cluster mode
        // - Failover settings
    }
    
    @Bean
    public KafkaProducerFactory<String, Object> kafkaProducerFactory() {
        // TODO: Configure Kafka for production
        // - Batch settings
        // - Compression
        // - Retry policy
    }
}
```

### Docker Compose for Local Development

```yaml
# docker-compose.yml
version: '3.8'
services:
  # Presentation Tier
  nginx:
    image: nginx:alpine
    ports:
      - "80:80"
    volumes:
      - ./nginx.conf:/etc/nginx/nginx.conf
    depends_on:
      - chat-app
  
  # Application Tier  
  chat-app:
    build: .
    ports:
      - "8080:8080"
    environment:
      - SPRING_PROFILES_ACTIVE=docker
      - DB_HOST=postgres
      - REDIS_HOST=redis
      - KAFKA_BOOTSTRAP_SERVERS=kafka:9092
    depends_on:
      - postgres
      - redis
      - kafka
  
  # Data Tier
  postgres:
    image: postgres:15
    environment:
      POSTGRES_DB: chatapp
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD: secret
    volumes:
      - postgres_data:/var/lib/postgresql/data
  
  redis:
    image: redis:7-alpine
    command: redis-server --appendonly yes
    volumes:
      - redis_data:/data
  
  kafka:
    image: confluentinc/cp-kafka:latest
    environment:
      KAFKA_ZOOKEEPER_CONNECT: zookeeper:2181
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://kafka:9092
    depends_on:
      - zookeeper
  
  zookeeper:
    image: confluentinc/cp-zookeeper:latest
    environment:
      ZOOKEEPER_CLIENT_PORT: 2181

volumes:
  postgres_data:
  redis_data:
```

## 📚 Resources (15 min)
- [AWS Well-Architected Framework](https://aws.amazon.com/architecture/well-architected/)
- [Spring Boot Production Deployment](https://docs.spring.io/spring-boot/docs/current/reference/html/deployment.html)
- [Docker Best Practices](https://docs.docker.com/develop/dev-best-practices/)

## ✅ Success Criteria
- [ ] Understand infrastructure hierarchy (Region → AZ → DC → Rack)
- [ ] Design 3-tier deployment architecture
- [ ] Configure Spring Boot for multiple environments
- [ ] Create Docker deployment setup
- [ ] Implement health checks and monitoring

**Next**: Day 4 - Communication Basics (Sync vs Async)