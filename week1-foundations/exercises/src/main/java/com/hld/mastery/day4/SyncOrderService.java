package com.hld.mastery.day4;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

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