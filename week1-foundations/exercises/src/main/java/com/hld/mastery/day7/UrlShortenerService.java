package com.hld.mastery.day7;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Service
@Transactional
public class UrlShortenerService {
    
    private final UrlRepository urlRepository;
    private final RedisTemplate<String, String> redisTemplate;
    private final Base62Encoder encoder;
    
    private static final String CACHE_PREFIX = "url:";
    private static final Duration CACHE_TTL = Duration.ofHours(24);
    
    public UrlShortenerService(UrlRepository urlRepository, 
                              RedisTemplate<String, String> redisTemplate) {
        this.urlRepository = urlRepository;
        this.redisTemplate = redisTemplate;
        this.encoder = new Base62Encoder();
    }
    
    public ShortenResponse shortenUrl(ShortenRequest request) {
        if (!isValidUrl(request.getOriginalUrl())) {
            throw new InvalidUrlException("Invalid URL format");
        }
        
        Optional<Url> existing = urlRepository.findByOriginalUrlAndUserId(
            request.getOriginalUrl(), request.getUserId());
        
        if (existing.isPresent() && existing.get().isActive()) {
            return new ShortenResponse(existing.get().getShortCode(), 
                                     existing.get().getOriginalUrl());
        }
        
        String shortCode = request.getCustomAlias() != null ? 
            request.getCustomAlias() : generateShortCode();
        
        if (urlRepository.existsByShortCode(shortCode)) {
            if (request.getCustomAlias() != null) {
                throw new AliasAlreadyExistsException("Custom alias already exists");
            }
            shortCode = generateShortCode();
        }
        
        Url url = new Url();
        url.setShortCode(shortCode);
        url.setOriginalUrl(request.getOriginalUrl());
        url.setUserId(request.getUserId());
        url.setExpiresAt(request.getExpiresAt());
        
        url = urlRepository.save(url);
        cacheUrlMapping(shortCode, request.getOriginalUrl());
        
        return new ShortenResponse(shortCode, request.getOriginalUrl());
    }
    
    private String generateShortCode() {
        long timestamp = System.currentTimeMillis();
        int random = ThreadLocalRandom.current().nextInt(1000, 9999);
        long combined = timestamp * 10000 + random;
        
        return encoder.encode(combined).substring(0, 6);
    }
    
    private void cacheUrlMapping(String shortCode, String originalUrl) {
        String cacheKey = CACHE_PREFIX + shortCode;
        redisTemplate.opsForValue().set(cacheKey, originalUrl, CACHE_TTL);
    }
    
    private boolean isValidUrl(String url) {
        return url != null && (url.startsWith("http://") || url.startsWith("https://"));
    }
}