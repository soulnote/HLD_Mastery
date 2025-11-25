# Day 27: Complete Authentication & Authorization Service

## 🎯 Learning Goal
Build a comprehensive OAuth2/JWT authentication service with multi-factor authentication, session management, and security controls.

## 📖 Theory (30 min)

### Authentication vs Authorization
- **Authentication**: Who are you? (Identity verification)
- **Authorization**: What can you do? (Permission checking)

### OAuth2 Flow Types
1. **Authorization Code**: Web applications
2. **Client Credentials**: Service-to-service
3. **Resource Owner Password**: Trusted applications
4. **Implicit**: Single-page applications (deprecated)

## 💻 Java Implementation (60 min)

### OAuth2 Authorization Server

```java
@Configuration
@EnableAuthorizationServer
public class AuthorizationServerConfig {
    
    @Bean
    public RegisteredClientRepository registeredClientRepository() {
        RegisteredClient client = RegisteredClient.withId(UUID.randomUUID().toString())
            .clientId("web-client")
            .clientSecret("{bcrypt}$2a$10$...")
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
            .redirectUri("http://localhost:8080/callback")
            .scope("read")
            .scope("write")
            .clientSettings(ClientSettings.builder()
                .requireAuthorizationConsent(true)
                .requireProofKey(true)
                .build())
            .tokenSettings(TokenSettings.builder()
                .accessTokenTimeToLive(Duration.ofMinutes(30))
                .refreshTokenTimeToLive(Duration.ofDays(7))
                .reuseRefreshTokens(false)
                .build())
            .build();
            
        return new InMemoryRegisteredClientRepository(client);
    }
    
    @Bean
    public JWKSource<SecurityContext> jwkSource() {
        RSAKey rsaKey = generateRSAKey();
        JWKSet jwkSet = new JWKSet(rsaKey);
        return (jwkSelector, securityContext) -> jwkSelector.select(jwkSet);
    }
    
    @Bean
    public JwtDecoder jwtDecoder(JWKSource<SecurityContext> jwkSource) {
        return OAuth2AuthorizationServerConfiguration.jwtDecoder(jwkSource);
    }
}
```

### JWT Token Service

```java
@Service
public class JwtTokenService {
    
    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final UserService userService;
    private final TokenBlacklistService blacklistService;
    
    public TokenResponse generateTokens(User user, Set<String> scopes) {
        Instant now = Instant.now();
        
        // Generate access token
        JwtClaimsSet accessTokenClaims = JwtClaimsSet.builder()
            .issuer("https://auth.example.com")
            .subject(user.getId().toString())
            .audience(List.of("api"))
            .issuedAt(now)
            .expiresAt(now.plus(30, ChronoUnit.MINUTES))
            .claim("scope", String.join(" ", scopes))
            .claim("username", user.getUsername())
            .claim("email", user.getEmail())
            .claim("roles", user.getRoles().stream()
                .map(Role::getName)
                .collect(Collectors.toList()))
            .build();
        
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(accessTokenClaims)).getTokenValue();
        
        // Generate refresh token
        String refreshToken = generateRefreshToken(user.getId());
        
        return TokenResponse.builder()
            .accessToken(accessToken)
            .refreshToken(refreshToken)
            .tokenType("Bearer")
            .expiresIn(1800) // 30 minutes
            .scope(String.join(" ", scopes))
            .build();
    }
    
    public TokenResponse refreshToken(String refreshToken) {
        // Validate refresh token
        RefreshTokenInfo tokenInfo = validateRefreshToken(refreshToken);
        
        if (tokenInfo == null || tokenInfo.isExpired()) {
            throw new InvalidTokenException("Invalid or expired refresh token");
        }
        
        // Get user and generate new tokens
        User user = userService.findById(tokenInfo.getUserId());
        Set<String> scopes = tokenInfo.getScopes();
        
        // Revoke old refresh token
        revokeRefreshToken(refreshToken);
        
        return generateTokens(user, scopes);
    }
    
    public boolean validateToken(String token) {
        try {
            // Check if token is blacklisted
            if (blacklistService.isBlacklisted(token)) {
                return false;
            }
            
            // Decode and validate JWT
            Jwt jwt = jwtDecoder.decode(token);
            
            // Additional validation
            return jwt.getExpiresAt().isAfter(Instant.now());
            
        } catch (Exception e) {
            return false;
        }
    }
    
    public void revokeToken(String token) {
        // Add to blacklist
        blacklistService.blacklist(token);
        
        // If it's a refresh token, remove from storage
        if (isRefreshToken(token)) {
            revokeRefreshToken(token);
        }
    }
}
```

### Multi-Factor Authentication

```java
@Service
public class MfaService {
    
    private final TotpGenerator totpGenerator;
    private final SmsService smsService;
    private final EmailService emailService;
    private final MfaTokenRepository mfaTokenRepository;
    
    public MfaSetupResponse setupTotp(Long userId) {
        User user = userService.findById(userId);
        
        // Generate secret key
        String secretKey = totpGenerator.generateSecretKey();
        
        // Save to user profile
        user.setTotpSecret(secretKey);
        user.setMfaEnabled(false); // Will be enabled after verification
        userService.save(user);
        
        // Generate QR code URL
        String qrCodeUrl = totpGenerator.generateQrCodeUrl(user.getEmail(), secretKey);
        
        return MfaSetupResponse.builder()
            .secretKey(secretKey)
            .qrCodeUrl(qrCodeUrl)
            .backupCodes(generateBackupCodes(userId))
            .build();
    }
    
    public boolean verifyTotp(Long userId, String code) {
        User user = userService.findById(userId);
        
        if (user.getTotpSecret() == null) {
            throw new MfaNotSetupException("TOTP not set up for user");
        }
        
        boolean isValid = totpGenerator.verifyCode(user.getTotpSecret(), code);
        
        if (isValid && !user.isMfaEnabled()) {
            // First successful verification - enable MFA
            user.setMfaEnabled(true);
            userService.save(user);
        }
        
        return isValid;
    }
    
    public void sendSmsCode(Long userId, String phoneNumber) {
        // Generate 6-digit code
        String code = generateSmsCode();
        
        // Store with expiration
        MfaToken token = MfaToken.builder()
            .userId(userId)
            .code(code)
            .type(MfaType.SMS)
            .expiresAt(Instant.now().plus(5, ChronoUnit.MINUTES))
            .build();
        
        mfaTokenRepository.save(token);
        
        // Send SMS
        smsService.sendMessage(phoneNumber, "Your verification code is: " + code);
    }
    
    public boolean verifySmsCode(Long userId, String code) {
        Optional<MfaToken> tokenOpt = mfaTokenRepository.findByUserIdAndCodeAndType(
            userId, code, MfaType.SMS);
        
        if (tokenOpt.isEmpty()) {
            return false;
        }
        
        MfaToken token = tokenOpt.get();
        
        if (token.isExpired()) {
            mfaTokenRepository.delete(token);
            return false;
        }
        
        // Mark as used
        token.setUsed(true);
        mfaTokenRepository.save(token);
        
        return true;
    }
}
```

### Session Management

```java
@Service
public class SessionManagementService {
    
    private final SessionRepository sessionRepository;
    private final RedisTemplate<String, Object> redisTemplate;
    
    public UserSession createSession(User user, String userAgent, String ipAddress) {
        UserSession session = UserSession.builder()
            .sessionId(UUID.randomUUID().toString())
            .userId(user.getId())
            .userAgent(userAgent)
            .ipAddress(ipAddress)
            .createdAt(Instant.now())
            .lastAccessedAt(Instant.now())
            .active(true)
            .build();
        
        // Save to database
        sessionRepository.save(session);
        
        // Cache in Redis with TTL
        String cacheKey = "session:" + session.getSessionId();
        redisTemplate.opsForValue().set(cacheKey, session, Duration.ofHours(24));
        
        return session;
    }
    
    public void updateSessionActivity(String sessionId) {
        String cacheKey = "session:" + sessionId;
        UserSession session = (UserSession) redisTemplate.opsForValue().get(cacheKey);
        
        if (session != null) {
            session.setLastAccessedAt(Instant.now());
            redisTemplate.opsForValue().set(cacheKey, session, Duration.ofHours(24));
            
            // Async update to database
            CompletableFuture.runAsync(() -> {
                sessionRepository.updateLastAccessed(sessionId, Instant.now());
            });
        }
    }
    
    public void terminateSession(String sessionId) {
        // Remove from cache
        redisTemplate.delete("session:" + sessionId);
        
        // Mark as inactive in database
        sessionRepository.deactivateSession(sessionId);
    }
    
    public List<UserSession> getUserActiveSessions(Long userId) {
        return sessionRepository.findActiveSessionsByUserId(userId);
    }
    
    public void terminateAllUserSessions(Long userId) {
        List<UserSession> sessions = getUserActiveSessions(userId);
        
        for (UserSession session : sessions) {
            terminateSession(session.getSessionId());
        }
    }
    
    @Scheduled(fixedRate = 3600000) // Every hour
    public void cleanupExpiredSessions() {
        Instant cutoff = Instant.now().minus(24, ChronoUnit.HOURS);
        sessionRepository.deleteInactiveSessionsOlderThan(cutoff);
    }
}
```

### Permission-based Authorization

```java
@Service
public class AuthorizationService {
    
    private final PermissionRepository permissionRepository;
    private final RoleRepository roleRepository;
    private final RedisTemplate<String, Object> redisTemplate;
    
    public boolean hasPermission(Long userId, String resource, String action) {
        String cacheKey = String.format("permissions:%d:%s:%s", userId, resource, action);
        
        Boolean cached = (Boolean) redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            return cached;
        }
        
        boolean hasPermission = checkPermission(userId, resource, action);
        
        // Cache for 5 minutes
        redisTemplate.opsForValue().set(cacheKey, hasPermission, Duration.ofMinutes(5));
        
        return hasPermission;
    }
    
    private boolean checkPermission(Long userId, String resource, String action) {
        // Get user roles
        List<Role> userRoles = roleRepository.findByUserId(userId);
        
        // Check direct permissions
        for (Role role : userRoles) {
            List<Permission> permissions = permissionRepository.findByRoleId(role.getId());
            
            for (Permission permission : permissions) {
                if (matchesPermission(permission, resource, action)) {
                    return true;
                }
            }
        }
        
        return false;
    }
    
    private boolean matchesPermission(Permission permission, String resource, String action) {
        // Support wildcards
        String permResource = permission.getResource();
        String permAction = permission.getAction();
        
        boolean resourceMatch = "*".equals(permResource) || resource.equals(permResource) ||
            resource.matches(permResource.replace("*", ".*"));
            
        boolean actionMatch = "*".equals(permAction) || action.equals(permAction) ||
            action.matches(permAction.replace("*", ".*"));
            
        return resourceMatch && actionMatch;
    }
    
    @EventListener
    public void handleRoleChange(RoleChangeEvent event) {
        // Clear permission cache for affected user
        String pattern = "permissions:" + event.getUserId() + ":*";
        Set<String> keys = redisTemplate.keys(pattern);
        
        if (!keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }
}
```

### Security Event Monitoring

```java
@Service
public class SecurityEventService {
    
    private final SecurityEventRepository eventRepository;
    private final AlertService alertService;
    
    @EventListener
    public void handleLoginAttempt(LoginAttemptEvent event) {
        SecurityEvent securityEvent = SecurityEvent.builder()
            .eventType(SecurityEventType.LOGIN_ATTEMPT)
            .userId(event.getUserId())
            .ipAddress(event.getIpAddress())
            .userAgent(event.getUserAgent())
            .success(event.isSuccess())
            .timestamp(Instant.now())
            .details(Map.of(
                "username", event.getUsername(),
                "mfa_used", event.isMfaUsed()
            ))
            .build();
        
        eventRepository.save(securityEvent);
        
        // Check for suspicious activity
        checkSuspiciousActivity(event);
    }
    
    private void checkSuspiciousActivity(LoginAttemptEvent event) {
        if (!event.isSuccess()) {
            // Check for brute force attempts
            long failedAttempts = eventRepository.countFailedLoginAttempts(
                event.getIpAddress(), 
                Instant.now().minus(15, ChronoUnit.MINUTES)
            );
            
            if (failedAttempts >= 5) {
                alertService.sendAlert(SecurityAlert.builder()
                    .type(AlertType.BRUTE_FORCE_ATTEMPT)
                    .severity(AlertSeverity.HIGH)
                    .message("Multiple failed login attempts from IP: " + event.getIpAddress())
                    .build());
                
                // Temporarily block IP
                blockIpAddress(event.getIpAddress(), Duration.ofMinutes(30));
            }
        } else {
            // Check for impossible travel
            checkImpossibleTravel(event);
        }
    }
    
    private void checkImpossibleTravel(LoginAttemptEvent event) {
        Optional<SecurityEvent> lastLogin = eventRepository.findLastSuccessfulLogin(event.getUserId());
        
        if (lastLogin.isPresent()) {
            SecurityEvent last = lastLogin.get();
            
            if (!last.getIpAddress().equals(event.getIpAddress())) {
                // Calculate distance and time
                double distance = calculateDistance(last.getIpAddress(), event.getIpAddress());
                long timeDiff = Duration.between(last.getTimestamp(), Instant.now()).toMinutes();
                
                // Check if travel speed is humanly possible (500 mph max)
                double maxDistance = (timeDiff / 60.0) * 500; // miles
                
                if (distance > maxDistance) {
                    alertService.sendAlert(SecurityAlert.builder()
                        .type(AlertType.IMPOSSIBLE_TRAVEL)
                        .severity(AlertSeverity.MEDIUM)
                        .userId(event.getUserId())
                        .message(String.format("Impossible travel detected: %.2f miles in %d minutes", 
                            distance, timeDiff))
                        .build());
                }
            }
        }
    }
}
```

## 🎯 Mini-Tasks (30 min)

1. **Implement Social Login**: OAuth with Google, GitHub
2. **Add Device Trust**: Remember trusted devices
3. **Create Admin Dashboard**: User management interface
4. **Build Audit Logs**: Comprehensive security logging

## 🏆 Success Criteria
- [ ] Handle 50K+ authentications per second
- [ ] Support 10+ OAuth2 clients
- [ ] Achieve <100ms token validation
- [ ] Implement 5+ MFA methods
- [ ] Maintain 99.99% auth service uptime