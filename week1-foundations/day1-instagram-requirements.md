# Day 1: Instagram Requirements Analysis

## Task
Define Instagram's functional and non-functional requirements with specific metrics.

## Functional Requirements
**Core Features:**
- [ ] User registration/authentication
- [ ] Photo/video upload and sharing
- [ ] News feed generation
- [ ] Follow/unfollow users
- [ ] Like and comment on posts
- [ ] Direct messaging
- [ ] Stories (24h expiry)
- [ ] Search functionality

## Non-Functional Requirements
**Scale:**
- Users: 2000 million active users
- Posts: 100 million posts per day
- Read/Write ratio: 100:1

**Performance:**
- Feed load time: < 800 ms
- Image upload time: < 10 seconds
- Search response time: < 200 ms

**Availability:**
- Uptime: 99.9% 
- Downtime: < 43 minutes/month

## Your Solution

### Functional Requirements Analysis

**Core User Journey:**
1. **Authentication**: OAuth, email/phone verification
2. **Content Creation**: Photo/video upload (max 10MB), filters, captions
3. **Social Graph**: Follow/unfollow, friend suggestions
4. **Feed Algorithm**: Chronological + ML-based ranking
5. **Engagement**: Likes, comments, shares, saves
6. **Messaging**: Direct messages, group chats, media sharing
7. **Stories**: 24h auto-expiry, view analytics
8. **Discovery**: Hashtag search, user search, explore page

**Additional Features:**
- Push notifications
- Content moderation
- Analytics dashboard
- Live streaming

### Non-Functional Requirements Analysis

**Scalability:**
- Handle 2B users globally
- Support traffic spikes (holidays, events)
- Auto-scaling infrastructure

**Reliability:**
- 99.9% uptime (8.77 hours downtime/year)
- Data replication across regions
- Graceful degradation during failures

**Performance:**
- Feed: P95 < 800ms, P99 < 1.5s
- Image upload: P95 < 10s for 5MB
- Search: P95 < 200ms
- CDN for global content delivery

**Security:**
- End-to-end encryption for DMs
- Content moderation (AI + human)
- Privacy controls (private accounts)
- Rate limiting to prevent abuse

**Consistency:**
- Eventual consistency for feeds (acceptable)
- Strong consistency for financial data (ads)
- Weak consistency for likes/views count

### Key Design Decisions

**Data Storage:**
- User data: SQL (PostgreSQL) for ACID properties
- Posts/Media: NoSQL (Cassandra) for horizontal scaling
- Media files: Object storage (S3) + CDN
- Cache: Redis for hot data (feeds, user sessions)

**Architecture Patterns:**
- Microservices for independent scaling
- Event-driven architecture for real-time updates
- CQRS for read/write separation
- API Gateway for request routing

**Feed Generation:**
- Pre-computed feeds for active users
- On-demand generation for inactive users
- ML ranking based on engagement patterns

### Estimated Scale

**Users & Traffic:**
- Daily Active Users: 500M
- Monthly Active Users: 2B
- Peak concurrent users: 50M
- Requests per second: 100K (read), 1K (write)

**Content & Storage:**
- Posts per day: 100M
- Photos per day: 80M (avg 2MB each = 160TB/day)
- Videos per day: 20M (avg 50MB each = 1PB/day)
- Total storage growth: ~1.2PB/day

**Network & Bandwidth:**
- Ingress: 15 Gbps (uploads)
- Egress: 1.5 Tbps (downloads via CDN)
- Database queries: 10M QPS (read), 100K QPS (write)

**Infrastructure:**
- Servers: 100K+ across multiple regions
- Databases: 1000+ sharded instances
- CDN: 500+ edge locations globally 